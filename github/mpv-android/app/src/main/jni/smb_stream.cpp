#include "smb_stream.h"
#include "log.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <cstdarg>
#include <cctype>
#include <cerrno>
#include <atomic>
#include <pthread.h>
#include <string>
#include <unordered_map>
#include <vector>
#include <ctime>

#include <fcntl.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>
#include <smb2/smb2.h>
#include <smb2/libsmb2.h>

#define SMB_MAX_READ_SIZE (1024 * 1024)
#define SMB_ERR_BUF_SIZE 512
#define SMB_SESSION_IDLE_TIMEOUT 300  // 浏览会话空闲超时 5 分钟（秒）
#define SMB_OPERATION_TIMEOUT_SECONDS 10  // SMB 同步操作的最长等待时间（秒）
#define PLAYBACK_THROTTLE_US 50000    // 播放优先限流：每块后让出 50ms（H2/§3.8）

#ifndef ALOGW
#define ALOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#endif
#ifndef ALOGI
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#endif

static char g_smb_last_error[SMB_ERR_BUF_SIZE] = {0};
static pthread_mutex_t g_smb_error_mutex = PTHREAD_MUTEX_INITIALIZER;
static thread_local char g_smb_last_error_snapshot[SMB_ERR_BUF_SIZE] = {0};

/* P0 兼容：单全局配置（deprecated，V1 主路径走 smb_add_root） */
static struct {
    std::string host;
    int port;
    std::string user;
    std::string pass;
    std::string share;
    pthread_mutex_t mutex;
    bool configured;
} g_smb_config = {
    .host = "",
    .port = 445,
    .user = "",
    .pass = "",
    .share = "",
    .mutex = PTHREAD_MUTEX_INITIALIZER,
    .configured = false,
};

/* V1 多根配置 */
struct SmbRootConfig {
    std::string host;
    int port;
    std::string user;
    std::string pass;
    std::string share;
    std::string subpath;
};

/* V1 浏览会话缓存（rootId 级，mutex 序列化 libsmb2 调用） */
struct SmbBrowseSession {
    struct smb2_context *smb2;
    bool connected;
    time_t last_access;
    pthread_mutex_t mutex;  // 序列化该 session 的所有 libsmb2 调用
};

static std::unordered_map<long, SmbRootConfig> g_roots;
static pthread_mutex_t g_roots_mutex = PTHREAD_MUTEX_INITIALIZER;

static std::unordered_map<long, SmbBrowseSession*> g_browse_sessions;
static pthread_mutex_t g_sessions_mutex = PTHREAD_MUTEX_INITIALIZER;

/* B7 防护：当前正在播放的 SMB URI */
static std::string g_active_play_uri;
static long long g_active_play_owner = 0;
static pthread_mutex_t g_active_mutex = PTHREAD_MUTEX_INITIALIZER;

struct SmbCookie {
    bool is_local;
    FILE *local_fp;
    struct smb2_context *smb2;
    struct smb2fh *smb2_fh;
    int64_t file_size;
    int64_t offset;
    std::atomic<bool> cancelled;
    pthread_mutex_t mutex;
};

static void set_smb_error(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    pthread_mutex_lock(&g_smb_error_mutex);
    vsnprintf(g_smb_last_error, SMB_ERR_BUF_SIZE, fmt, ap);
    pthread_mutex_unlock(&g_smb_error_mutex);
    va_end(ap);
}

/* 设置带错误码的错误信息（格式: "CODE:消息"，Kotlin 侧解析 CODE） */
static void set_smb_error_code(int code, const char *fmt, ...) {
    char msg[SMB_ERR_BUF_SIZE - 16];
    va_list ap;
    va_start(ap, fmt);
    vsnprintf(msg, sizeof(msg), fmt, ap);
    va_end(ap);
    pthread_mutex_lock(&g_smb_error_mutex);
    snprintf(g_smb_last_error, SMB_ERR_BUF_SIZE, "%d:%s", code, msg);
    pthread_mutex_unlock(&g_smb_error_mutex);
}

/* 浏览和文件操作共用 libsmb2 返回值到稳定错误码的映射。 */
static int errno_to_smb_error(int rc);

static bool url_decode(char *dst, size_t dst_capacity, const char *src) {
    if (!dst || dst_capacity == 0 || !src) {
        return false;
    }

    char *out = dst;
    size_t remaining = dst_capacity - 1;
    char a, b;
    while (*src) {
        if (remaining == 0) {
            *out = '\0';
            return false;
        }
        if (*src == '%' && ((a = src[1]) && (b = src[2])) && isxdigit(a) && isxdigit(b)) {
            if (a >= 'a') a -= 'a'-'A';
            if (a >= 'A') a -= ('A' - 10);
            else a -= '0';
            if (b >= 'a') b -= 'a'-'A';
            if (b >= 'A') b -= ('A' - 10);
            else b -= '0';
            const char decoded = 16*a+b;
            if (decoded == '\0') {
                *out = '\0';
                return false;
            }
            *out++ = decoded;
            src+=3;
        } else if (*src == '+') {
            *out++ = ' ';
            src++;
        } else {
            *out++ = *src++;
        }
        remaining--;
    }
    *out = '\0';
    return true;
}

static std::string make_server_str(const char *host, int port) {
    char buf[256];
    if (port == 445) {
        snprintf(buf, sizeof(buf), "%s", host);
    } else {
        snprintf(buf, sizeof(buf), "%s:%d", host, port);
    }
    return std::string(buf);
}

/* JSON 字符串转义（处理 " \ / \n \r \t 等） */
static std::string json_escape(const char *s) {
    std::string out;
    out.reserve(strlen(s) + 8);
    for (const char *p = s; *p; p++) {
        switch (*p) {
            case '"':  out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if ((unsigned char)*p < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", (unsigned char)*p);
                    out += buf;
                } else {
                    out += *p;
                }
        }
    }
    return out;
}

/* 解析 URI 路径中的 r<rootId>/ 前缀
 * 输入: path 指向 URI 中 "nassmb://smb/" 之后的部分，如 "r1/Movies/test.mkv" 或 "Movies/test.mkv"
 * 输出: rootId（若解析到），remaining 指向 rootId 之后的路径
 * 返回: true=解析到 rootId，false=无 r 前缀（降级）
 */
static bool parse_root_prefix(const char *path, long *outRootId, const char **outRemaining) {
    if (path[0] != 'r' || !isdigit((unsigned char)path[1])) {
        *outRootId = -1;
        *outRemaining = path;
        return false;
    }
    /* 解析 r 后的数字 */
    const char *p = path + 1;
    long id = 0;
    while (isdigit((unsigned char)*p)) {
        id = id * 10 + (*p - '0');
        p++;
    }
    if (*p != '/') {
        /* r 后数字但无 /，视为无效前缀，降级 */
        *outRootId = -1;
        *outRemaining = path;
        return false;
    }
    *outRootId = id;
    *outRemaining = p + 1;
    return true;
}

static bool is_safe_smb_relative_path(const char *path) {
    if (!path || strnlen(path, 4096) >= 4096)
        return false;
    const char *segment = path;
    for (const char *cursor = path; ; cursor++) {
        if (*cursor == '\\')
            return false;
        if (*cursor == '\0' || *cursor == '/') {
            size_t length = (size_t)(cursor - segment);
            if ((length == 1 && segment[0] == '.') ||
                (length == 2 && segment[0] == '.' && segment[1] == '.')) {
                return false;
            }
            if (*cursor == '\0')
                return true;
            segment = cursor + 1;
        }
    }
}

static bool validate_operation_path(const char *path) {
    if (is_safe_smb_relative_path(path))
        return true;
    set_smb_error_code(8, "unsafe SMB operation path");
    return false;
}

static int smb_connect_and_open(struct smb2_context *smb2, const char *server, int port,
                                 const char *share, const char *user, const char *pass,
                                 const char *path, struct smb2fh **out_fh, int64_t *out_size) {
    if (user && user[0]) {
        smb2_set_user(smb2, user);
    }
    if (pass && pass[0]) {
        smb2_set_password(smb2, pass);
    }

    std::string srv = make_server_str(server, port);

    int rc = smb2_connect_share(smb2, srv.c_str(), share, user ? user : NULL);
    if (rc != 0) {
        /* P0 教训：destroy 前立即抓取错误信息，避免被 EBADF 覆盖 */
        const char *err = smb2_get_error(smb2);
        set_smb_error("connect_share failed: %s", err ? err : "unknown");
        return MPV_ERROR_LOADING_FAILED;
    }

    struct smb2fh *fh = smb2_open(smb2, path, O_RDONLY);
    if (!fh) {
        const char *err = smb2_get_error(smb2);
        set_smb_error("open file '%s' failed: %s", path, err ? err : "unknown");
        smb2_disconnect_share(smb2);
        return MPV_ERROR_LOADING_FAILED;
    }

    struct smb2_stat_64 st;
    rc = smb2_fstat(smb2, fh, &st);
    if (rc != 0) {
        const char *err = smb2_get_error(smb2);
        set_smb_error("fstat failed: %s", err ? err : "unknown");
        smb2_close(smb2, fh);
        smb2_disconnect_share(smb2);
        return MPV_ERROR_LOADING_FAILED;
    }

    *out_fh = fh;
    *out_size = (int64_t)st.smb2_size;
    return 0;
}

static int64_t smb_read_cb(void *cookie, char *buf, uint64_t nbytes) {
    SmbCookie *c = (SmbCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->cancelled.load()) {
        pthread_mutex_unlock(&c->mutex);
        return -1;
    }
    if (c->is_local) {
        if (!c->local_fp) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }
        size_t to_read = (size_t)nbytes;
        if (to_read > SMB_MAX_READ_SIZE) to_read = SMB_MAX_READ_SIZE;
        size_t n = fread(buf, 1, to_read, c->local_fp);
        if (c->cancelled.load()) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }

        if (n == 0) {
            bool eof = feof(c->local_fp);
            pthread_mutex_unlock(&c->mutex);
            if (eof) return 0;
            return -1;
        }
        pthread_mutex_unlock(&c->mutex);
        return (int64_t)n;
    } else {
        if (!c->smb2 || !c->smb2_fh) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }
        uint32_t to_read = (uint32_t)nbytes;
        if (to_read > SMB_MAX_READ_SIZE) to_read = SMB_MAX_READ_SIZE;

        int64_t offset = c->offset;
        int n = smb2_pread(
            c->smb2,
            c->smb2_fh,
            (uint8_t*)buf,
            to_read,
            (uint64_t)offset
        );
        if (c->cancelled.load()) {
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }

        if (n == 0) {
            pthread_mutex_unlock(&c->mutex);
            return 0;
        }
        if (n < 0) {
            ALOGE(
                "smb_stream: smb2_pread failed at offset %lld: %s",
                (long long)offset,
                smb2_get_error(c->smb2)
            );
            pthread_mutex_unlock(&c->mutex);
            return -1;
        }

        c->offset += n;
        pthread_mutex_unlock(&c->mutex);

        return (int64_t)n;
    }
}

static int64_t smb_seek_cb(void *cookie, int64_t offset) {
    SmbCookie *c = (SmbCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->is_local) {
        if (!c->local_fp) {
            pthread_mutex_unlock(&c->mutex);
            return MPV_ERROR_UNSUPPORTED;
        }
        if (fseeko(c->local_fp, (off_t)offset, SEEK_SET) != 0) {
            pthread_mutex_unlock(&c->mutex);
            return MPV_ERROR_GENERIC;
        }
        pthread_mutex_unlock(&c->mutex);
        return offset;
    } else {
        c->offset = offset;
        pthread_mutex_unlock(&c->mutex);
        return offset;
    }
}

static int64_t smb_size_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    return c->file_size;
}

static void smb_close_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    pthread_mutex_lock(&c->mutex);
    if (c->is_local) {
        if (c->local_fp) {
            fclose(c->local_fp);
            c->local_fp = nullptr;
        }
    } else {
        if (c->smb2_fh && c->smb2) {
            smb2_close(c->smb2, c->smb2_fh);
            c->smb2_fh = nullptr;
        }
        if (c->smb2) {
            smb2_disconnect_share(c->smb2);
            smb2_destroy_context(c->smb2);
            c->smb2 = nullptr;
        }
    }
    pthread_mutex_unlock(&c->mutex);
    pthread_mutex_destroy(&c->mutex);
    delete c;
}

static void smb_cancel_cb(void *cookie) {
    SmbCookie *c = (SmbCookie*)cookie;
    c->cancelled.store(true);
}

static int local_open(SmbCookie *c, const char *path) {
    ALOGV("smb_stream: opening local file: %s", path);

    FILE *fp = fopen(path, "rb");
    if (!fp) {
        ALOGE("smb_stream: failed to open local file %s", path);
        return MPV_ERROR_LOADING_FAILED;
    }

    if (fseeko(fp, 0, SEEK_END) != 0) {
        fclose(fp);
        return MPV_ERROR_LOADING_FAILED;
    }
    int64_t size = (int64_t)ftello(fp);
    fseeko(fp, 0, SEEK_SET);

    c->is_local = true;
    c->local_fp = fp;
    c->file_size = size;
    c->offset = 0;
    return 0;
}

/* V1: 从 rootId 映射表或 P0 全局配置解析连接参数和文件路径
 * path 指向 "nassmb://smb/" 之后的部分（已跳过前导 /）
 * 返回: 0=成功（out 参数填充），非 0=mpv 错误码
 */
static int resolve_smb_target(const char *path,
                              std::string &out_host, int &out_port,
                              std::string &out_user, std::string &out_pass,
                              std::string &out_share, std::string &out_file_path) {
    long rootId = -1;
    const char *remaining = path;
    bool has_root = parse_root_prefix(path, &rootId, &remaining);
    if (!is_safe_smb_relative_path(remaining)) {
        set_smb_error("unsafe SMB path");
        ALOGE("smb_stream: unsafe SMB path rejected");
        return MPV_ERROR_INVALID_PARAMETER;
    }

    if (has_root) {
        /* V1 主路径：从映射表查找 root 配置 */
        pthread_mutex_lock(&g_roots_mutex);
        auto it = g_roots.find(rootId);
        if (it == g_roots.end()) {
            pthread_mutex_unlock(&g_roots_mutex);
            set_smb_error("rootId %ld not found in mapping", rootId);
            ALOGE("smb_stream: rootId %ld not configured", rootId);
            return MPV_ERROR_LOADING_FAILED;
        }
        SmbRootConfig cfg = it->second;
        pthread_mutex_unlock(&g_roots_mutex);

        out_host = cfg.host;
        out_port = cfg.port;
        out_user = cfg.user;
        out_pass = cfg.pass;
        out_share = cfg.share;
        /* subpath 非空时前缀到文件路径 */
        if (!cfg.subpath.empty()) {
            if (!is_safe_smb_relative_path(cfg.subpath.c_str())) {
                set_smb_error("unsafe SMB root subpath");
                return MPV_ERROR_INVALID_PARAMETER;
            }
            out_file_path = cfg.subpath + "/" + remaining;
        } else {
            out_file_path = remaining;
        }
        return 0;
    }

    /* P0 降级：无 r 前缀，使用全局配置 */
    ALOGW("smb_stream: no r<rootId> prefix in URI, falling back to P0 global config: %s", path);
    pthread_mutex_lock(&g_smb_config.mutex);
    if (!g_smb_config.configured) {
        pthread_mutex_unlock(&g_smb_config.mutex);
        set_smb_error("SMB not configured - please set credentials in SMB Config");
        ALOGE("smb_stream: SMB not configured (P0 fallback)");
        return MPV_ERROR_LOADING_FAILED;
    }
    out_host = g_smb_config.host;
    out_port = g_smb_config.port;
    out_user = g_smb_config.user;
    out_pass = g_smb_config.pass;
    out_share = g_smb_config.share;
    pthread_mutex_unlock(&g_smb_config.mutex);
    out_file_path = remaining;
    return 0;
}

static int smb_open_real(SmbCookie *c, const char *uri_path) {
    /* uri_path 指向 "nassmb://smb/" 之后的路径，如 "/r1/Movies/test.mkv" */
    const char *path = uri_path;
    if (*path == '/') path++;
    /* path 现在为 "r1/Movies/test.mkv" 或 "Movies/test.mkv" */

    std::string host, user, pass, share, file_path;
    int port;
    int rc = resolve_smb_target(path, host, port, user, pass, share, file_path);
    if (rc != 0) return rc;

    ALOGI("smb_stream: opening SMB file: %s:%d/%s/%s", host.c_str(), port, share.c_str(), file_path.c_str());

    struct smb2_context *smb2 = smb2_init_context();
    if (!smb2) {
        set_smb_error("smb2_init_context failed");
        ALOGE("smb_stream: smb2_init_context failed");
        return MPV_ERROR_LOADING_FAILED;
    }

    /* P0: 不强制签名，让 libsmb2 与服务器自动协商 */

    struct smb2fh *fh = nullptr;
    int64_t file_size = 0;
    rc = smb_connect_and_open(smb2, host.c_str(), port, share.c_str(),
                               user.empty() ? NULL : user.c_str(),
                               pass.empty() ? NULL : pass.c_str(),
                               file_path.c_str(), &fh, &file_size);
    if (rc != 0) {
        smb2_destroy_context(smb2);
        return rc;
    }

    c->is_local = false;
    c->smb2 = smb2;
    c->smb2_fh = fh;
    c->file_size = file_size;
    c->offset = 0;

    ALOGI("smb_stream: opened SMB file size=%lld", (long long)file_size);
    return 0;
}

static int smb_open_cb(void *user_data, char *uri, mpv_stream_cb_info *info) {
    static const size_t MAX_ENCODED_URI_BYTES = 4095 * 3;
    const size_t encoded_length = strnlen(uri, MAX_ENCODED_URI_BYTES + 1);
    if (encoded_length > MAX_ENCODED_URI_BYTES) {
        set_smb_error("SMB URI too long");
        ALOGE("smb_stream: rejected overlong URI");
        return MPV_ERROR_INVALID_PARAMETER;
    }
    ALOGV("smb_stream: open request length=%zu", encoded_length);

    char decoded_uri[4096];
    if (!url_decode(decoded_uri, sizeof(decoded_uri), uri)) {
        set_smb_error("Invalid or overlong SMB URI");
        ALOGE("smb_stream: rejected invalid or overlong decoded URI");
        return MPV_ERROR_INVALID_PARAMETER;
    }
    ALOGV("smb_stream: decoded uri=%s", decoded_uri);

    /* P0 教训：不用 memset，显式初始化（std::atomic/mutex 内部状态会被破坏） */
    SmbCookie *c = new SmbCookie();
    c->is_local = false;
    c->local_fp = nullptr;
    c->smb2 = nullptr;
    c->smb2_fh = nullptr;
    c->file_size = 0;
    c->offset = 0;
    c->cancelled.store(false);
    pthread_mutex_init(&c->mutex, nullptr);
    int ret;

    if (strncmp(decoded_uri, "nassmb://local", 14) == 0) {
        const char *path = decoded_uri + 14;
        if (*path != '/' || !is_safe_smb_relative_path(path)) {
            ALOGE("smb_stream: invalid nassmb uri (expected / after local): %s", decoded_uri);
            pthread_mutex_destroy(&c->mutex);
            delete c;
            return MPV_ERROR_LOADING_FAILED;
        }
        ret = local_open(c, path);
    } else if (strncmp(decoded_uri, "nassmb://smb/", 13) == 0) {
        ret = smb_open_real(c, decoded_uri + 12);
    } else {
        ALOGE("smb_stream: unsupported uri prefix: %s", decoded_uri);
        pthread_mutex_destroy(&c->mutex);
        delete c;
        return MPV_ERROR_LOADING_FAILED;
    }

    if (ret != 0) {
        pthread_mutex_destroy(&c->mutex);
        delete c;
        return ret;
    }

    info->cookie = c;
    info->read_fn = smb_read_cb;
    info->seek_fn = smb_seek_cb;
    info->size_fn = smb_size_cb;
    info->close_fn = smb_close_cb;
    info->cancel_fn = smb_cancel_cb;

    ALOGI("smb_stream: opened uri=%s size=%lld is_local=%d", decoded_uri, (long long)c->file_size, c->is_local ? 1 : 0);
    return 0;
}

int smb_stream_register(mpv_handle *mpv) {
    int ret = mpv_stream_cb_add_ro(mpv, "nassmb", nullptr, smb_open_cb);
    if (ret < 0) {
        ALOGE("smb_stream: failed to register nassmb protocol: %d", ret);
        return ret;
    }
    ALOGI("smb_stream: nassmb protocol registered OK (local + SMB multi-root)");
    return 0;
}

void smb_set_config(const char *host, int port, const char *user, const char *pass, const char *share) {
    pthread_mutex_lock(&g_smb_config.mutex);
    g_smb_config.host = host ? host : "";
    g_smb_config.port = port > 0 ? port : 445;
    g_smb_config.user = user ? user : "";
    g_smb_config.pass = pass ? pass : "";
    g_smb_config.share = share ? share : "";
    g_smb_config.configured = !g_smb_config.host.empty() && !g_smb_config.share.empty();
    pthread_mutex_unlock(&g_smb_config.mutex);
    ALOGI("smb_stream: SMB config set: host=%s port=%d share=%s configured=%d",
          host ? host : "", port, share ? share : "", g_smb_config.configured ? 1 : 0);
}

int smb_test_connection(const char *host, int port, const char *user, const char *pass, const char *share) {
    if (!host || !host[0] || !share || !share[0]) {
        set_smb_error("host and share are required");
        return 0;
    }

    struct smb2_context *smb2 = smb2_init_context();
    if (!smb2) {
        set_smb_error("smb2_init_context failed");
        return 0;
    }

    if (user && user[0]) {
        smb2_set_user(smb2, user);
    }
    if (pass && pass[0]) {
        smb2_set_password(smb2, pass);
    }

    std::string srv = make_server_str(host, port > 0 ? port : 445);

    ALOGI("smb_stream: test connecting to server='%s' share='%s'",
          srv.c_str(), share);

    int rc = smb2_connect_share(smb2, srv.c_str(), share, user && user[0] ? user : NULL);
    if (rc != 0) {
        /* P0 教训：destroy 前立即抓取错误信息，避免被 EBADF 覆盖 */
        const char *err = smb2_get_error(smb2);
        set_smb_error("connect failed: %s", err ? err : "unknown");
        ALOGE("smb_stream: test connect failed: rc=%d err='%s'", rc, err ? err : "unknown");
        smb2_destroy_context(smb2);
        return 0;
    }

    ALOGI("smb_stream: test connection OK: %s:%d/%s", host, port, share);

    smb2_disconnect_share(smb2);
    smb2_destroy_context(smb2);

    return 1;
}

const char *smb_get_last_error(void) {
    pthread_mutex_lock(&g_smb_error_mutex);
    memcpy(g_smb_last_error_snapshot, g_smb_last_error, SMB_ERR_BUF_SIZE);
    pthread_mutex_unlock(&g_smb_error_mutex);
    return g_smb_last_error_snapshot[0] ? g_smb_last_error_snapshot : NULL;
}

/* ============ V1 多根管理 ============ */

static void invalidate_browse_session(long rootId) {
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    if (it != g_browse_sessions.end()) {
        SmbBrowseSession *sess = it->second;
        pthread_mutex_lock(&sess->mutex);
        if (sess->smb2) {
            if (sess->connected) {
                smb2_disconnect_share(sess->smb2);
            }
            smb2_destroy_context(sess->smb2);
            sess->smb2 = nullptr;
        }
        sess->connected = false;
        sess->last_access = 0;
        pthread_mutex_unlock(&sess->mutex);
    }
    pthread_mutex_unlock(&g_sessions_mutex);
}

static bool same_root_config(const SmbRootConfig &left, const SmbRootConfig &right) {
    return left.host == right.host &&
           left.port == right.port &&
           left.user == right.user &&
           left.pass == right.pass &&
           left.share == right.share &&
           left.subpath == right.subpath;
}

int smb_add_root(long rootId, const char *host, int port,
                 const char *user, const char *pass,
                 const char *share, const char *subpath) {
    if (!host || !host[0] || !share || !share[0]) {
        set_smb_error_code(7, "host and share are required");
        return 7;  // NETWORK
    }
    if (subpath && !is_safe_smb_relative_path(subpath)) {
        set_smb_error_code(8, "unsafe SMB root subpath");
        return 8;  // PROTOCOL
    }

    SmbRootConfig cfg;
    cfg.host = host;
    cfg.port = port > 0 ? port : 445;
    cfg.user = user ? user : "";
    cfg.pass = pass ? pass : "";
    cfg.share = share;
    cfg.subpath = subpath ? subpath : "";

    bool config_changed = false;
    pthread_mutex_lock(&g_roots_mutex);
    auto existing = g_roots.find(rootId);
    if (existing == g_roots.end() || !same_root_config(existing->second, cfg)) {
        g_roots[rootId] = cfg;
        config_changed = true;
    }
    pthread_mutex_unlock(&g_roots_mutex);
    if (config_changed) {
        invalidate_browse_session(rootId);
    }

    ALOGI(
        "smb_stream: root configured: rootId=%ld host=%s port=%d share=%s subpath=%s changed=%d",
        rootId, host, cfg.port, share, subpath ? subpath : "", config_changed ? 1 : 0
    );
    return 0;
}

void smb_remove_root(long rootId) {
    pthread_mutex_lock(&g_roots_mutex);
    g_roots.erase(rootId);
    pthread_mutex_unlock(&g_roots_mutex);

    /* 销毁对应的浏览会话 */
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    if (it != g_browse_sessions.end()) {
        SmbBrowseSession *sess = it->second;
        pthread_mutex_lock(&sess->mutex);
        if (sess->smb2) {
            if (sess->connected) {
                smb2_disconnect_share(sess->smb2);
            }
            smb2_destroy_context(sess->smb2);
            sess->smb2 = nullptr;
        }
        sess->connected = false;
        pthread_mutex_unlock(&sess->mutex);
        pthread_mutex_destroy(&sess->mutex);
        delete sess;
        g_browse_sessions.erase(it);
    }
    pthread_mutex_unlock(&g_sessions_mutex);

    ALOGI("smb_stream: root removed: rootId=%ld", rootId);
}

void smb_clear_roots(void) {
    pthread_mutex_lock(&g_roots_mutex);
    g_roots.clear();
    pthread_mutex_unlock(&g_roots_mutex);

    /* 销毁所有浏览会话 */
    pthread_mutex_lock(&g_sessions_mutex);
    for (auto &pair : g_browse_sessions) {
        SmbBrowseSession *sess = pair.second;
        if (sess->smb2) {
            if (sess->connected) {
                smb2_disconnect_share(sess->smb2);
            }
            smb2_destroy_context(sess->smb2);
        }
        pthread_mutex_destroy(&sess->mutex);
        delete sess;
    }
    g_browse_sessions.clear();
    pthread_mutex_unlock(&g_sessions_mutex);

    ALOGI("smb_stream: all roots cleared");
}

/* 获取或创建浏览会话（rootId 级连接缓存）
 * 调用方持有返回 session 的 mutex 后进行 libsmb2 操作
 * 返回: session 指针或 NULL（失败，错误码见 smb_get_last_error）
 */
static SmbBrowseSession *get_or_create_browse_session(long rootId) {
    /* 查找 root 配置 */
    pthread_mutex_lock(&g_roots_mutex);
    auto root_it = g_roots.find(rootId);
    if (root_it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return NULL;
    }
    SmbRootConfig cfg = root_it->second;
    /* 查找或创建浏览会话 */
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    SmbBrowseSession *sess = NULL;
    if (it != g_browse_sessions.end()) {
        sess = it->second;
    } else {
        sess = new SmbBrowseSession();
        sess->smb2 = nullptr;
        sess->connected = false;
        sess->last_access = 0;
        pthread_mutex_init(&sess->mutex, nullptr);
        g_browse_sessions[rootId] = sess;
    }
    /* 锁定 session 进行连接 */
    pthread_mutex_lock(&sess->mutex);
    pthread_mutex_unlock(&g_sessions_mutex);
    pthread_mutex_unlock(&g_roots_mutex);

    /* 检查空闲超时：超过 5 分钟未使用则重连 */
    time_t now = time(NULL);
    if (sess->connected && (now - sess->last_access) > SMB_SESSION_IDLE_TIMEOUT) {
        ALOGI("smb_stream: browse session idle timeout, reconnecting rootId=%ld", rootId);
        smb2_disconnect_share(sess->smb2);
        smb2_destroy_context(sess->smb2);
        sess->smb2 = nullptr;
        sess->connected = false;
    }

    if (!sess->connected) {
        sess->smb2 = smb2_init_context();
        if (!sess->smb2) {
            pthread_mutex_unlock(&sess->mutex);
            set_smb_error_code(99, "smb2_init_context failed");
            return NULL;
        }
        smb2_set_timeout(sess->smb2, SMB_OPERATION_TIMEOUT_SECONDS);

        if (!cfg.user.empty()) {
            smb2_set_user(sess->smb2, cfg.user.c_str());
        }
        if (!cfg.pass.empty()) {
            smb2_set_password(sess->smb2, cfg.pass.c_str());
        }

        std::string srv = make_server_str(cfg.host.c_str(), cfg.port);
        int rc = smb2_connect_share(sess->smb2, srv.c_str(), cfg.share.c_str(),
                                     cfg.user.empty() ? NULL : cfg.user.c_str());
        if (rc != 0) {
            const char *err = smb2_get_error(sess->smb2);
            /* P0 教训：destroy 前立即抓取错误 */
            int code = (rc == -EACCES || rc == -ECONNREFUSED) ? 1 : 7;  // AUTH_FAILED 或 NETWORK
            set_smb_error_code(code, "connect failed: %s", err ? err : "unknown");
            ALOGE("smb_stream: browse connect failed rootId=%ld rc=%d err='%s'", rootId, rc, err ? err : "unknown");
            smb2_destroy_context(sess->smb2);
            sess->smb2 = nullptr;
            pthread_mutex_unlock(&sess->mutex);
            return NULL;
        }
        sess->connected = true;
        ALOGI("smb_stream: browse session connected rootId=%ld", rootId);
    }

    sess->last_access = now;
    /* 调用方负责 unlock sess->mutex */
    return sess;
}

/* ============ 目录枚举与属性 ============ */

/* 拼接 share 相对路径：subpath + path。
 * libsmb2 在 connect_share 之后路径相对于 share 根：
 *   根目录 = ""（空串）；子目录 = "a/b"（禁止前导 /）。
 * 飞牛等 NAS 对 "/" 会返回 STATUS_INVALID_PARAMETER (0xc000000d)。 */
static std::string build_full_path(const SmbRootConfig &cfg, const char *path) {
    std::string p = path ? path : "";
    while (!p.empty() && p[0] == '/') p = p.substr(1);
    while (!p.empty() && p.back() == '/') p.pop_back();

    std::string sub = cfg.subpath;
    while (!sub.empty() && sub[0] == '/') sub = sub.substr(1);
    while (!sub.empty() && sub.back() == '/') sub.pop_back();

    if (sub.empty()) return p;
    if (p.empty()) return sub;
    return sub + "/" + p;
}

char *smb_list_dir(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return NULL;
    /* 查找 root 配置 */
    pthread_mutex_lock(&g_roots_mutex);
    auto root_it = g_roots.find(rootId);
    if (root_it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return NULL;
    }
    SmbRootConfig cfg = root_it->second;
    pthread_mutex_unlock(&g_roots_mutex);

    std::string dir_path = build_full_path(cfg, path);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) {
        return NULL;  // 错误码已设置
    }

    ALOGI("smb_stream: list_dir rootId=%ld path='%s' full='%s'", rootId, path ? path : "", dir_path.c_str());

    struct smb2dir *dir = smb2_opendir(sess->smb2, dir_path.c_str());
    if (!dir) {
        const char *err = smb2_get_error(sess->smb2);
        int code = 8;  // PROTOCOL
        set_smb_error_code(code, "opendir '%s' failed: %s", dir_path.c_str(), err ? err : "unknown");
        ALOGE("smb_stream: opendir failed rootId=%ld path='%s': %s", rootId, dir_path.c_str(), err ? err : "unknown");
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        return NULL;
    }

    /* 构建 JSON 数组 */
    std::string json = "[";
    bool first = true;
    struct smb2dirent *ent;
    while ((ent = smb2_readdir(sess->smb2, dir)) != NULL) {
        /* 跳过 . 和 .. */
        if (strcmp(ent->name, ".") == 0 || strcmp(ent->name, "..") == 0) {
            continue;
        }
        if (!first) json += ",";
        first = false;
        int is_dir = (ent->st.smb2_type == SMB2_TYPE_DIRECTORY) ? 1 : 0;
        long long size = (long long)ent->st.smb2_size;
        long long mtime = (long long)ent->st.smb2_mtime;
        char entry[512];
        snprintf(entry, sizeof(entry),
                 "{\"name\":\"%s\",\"isDirectory\":%d,\"size\":%lld,\"mtime\":%lld}",
                 json_escape(ent->name).c_str(), is_dir, size, mtime);
        json += entry;
    }
    json += "]";

    smb2_closedir(sess->smb2, dir);
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);

    ALOGI("smb_stream: list_dir OK rootId=%ld entries=%s", rootId, first ? "empty" : "non-empty");

    /* 返回 JSON 字符串副本（调用方负责 smb_free_string 释放） */
    char *result = strdup(json.c_str());
    if (!result) {
        set_smb_error_code(99, "strdup failed (out of memory)");
        return NULL;
    }
    return result;
}

char *smb_stat(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return NULL;
    /* 查找 root 配置 */
    pthread_mutex_lock(&g_roots_mutex);
    auto root_it = g_roots.find(rootId);
    if (root_it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return NULL;
    }
    SmbRootConfig cfg = root_it->second;
    pthread_mutex_unlock(&g_roots_mutex);

    std::string stat_path = build_full_path(cfg, path);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) {
        return NULL;
    }

    ALOGI("smb_stream: stat rootId=%ld path='%s' full='%s'", rootId, path ? path : "", stat_path.c_str());

    struct smb2_stat_64 st;
    int rc = smb2_stat(sess->smb2, stat_path.c_str(), &st);
    if (rc != 0) {
        const char *err = smb2_get_error(sess->smb2);
        int code = errno_to_smb_error(rc);
        set_smb_error_code(code, "stat '%s' failed: %s", stat_path.c_str(), err ? err : "unknown");
        ALOGE("smb_stream: stat failed rootId=%ld path='%s': %s", rootId, stat_path.c_str(), err ? err : "unknown");
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        return NULL;
    }

    int is_dir = (st.smb2_type == SMB2_TYPE_DIRECTORY) ? 1 : 0;
    long long size = (long long)st.smb2_size;
    long long mtime = (long long)st.smb2_mtime;

    /* 从路径提取文件名 */
    const char *name = path ? strrchr(path, '/') : NULL;
    name = name ? name + 1 : (path ? path : "");

    char json[512];
    snprintf(json, sizeof(json),
             "{\"name\":\"%s\",\"isDirectory\":%d,\"size\":%lld,\"mtime\":%lld}",
             json_escape(name).c_str(), is_dir, size, mtime);

    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);

    char *result = strdup(json);
    if (!result) {
        set_smb_error_code(99, "strdup failed (out of memory)");
        return NULL;
    }
    return result;
}

void smb_free_string(char *str) {
    free(str);
}

const char *smb_get_active_play_path(void) {
    static thread_local std::string active_copy;
    pthread_mutex_lock(&g_active_mutex);
    active_copy = g_active_play_uri;
    pthread_mutex_unlock(&g_active_mutex);
    return active_copy.empty() ? NULL : active_copy.c_str();
}

void smb_set_active_play_path(long long ownerId, const char *uri) {
    pthread_mutex_lock(&g_active_mutex);
    if (uri && strncmp(uri, "nassmb://smb/", 13) == 0) {
        g_active_play_owner = ownerId;
        g_active_play_uri = uri;
    } else if (g_active_play_owner == ownerId) {
        g_active_play_owner = 0;
        g_active_play_uri.clear();
    }
    pthread_mutex_unlock(&g_active_mutex);
}

/* ============ V1 文件操作 ============ */

/* errno → SmbErrorCode 映射 */
static int errno_to_smb_error(int rc) {
    if (rc == 0) return 0;  // OK
    switch (-rc) {
        case EACCES:  return 2;  // PERMISSION_DENIED
        case ENOENT:  return 3;  // NOT_FOUND
        case EEXIST:  return 4;  // ALREADY_EXISTS
        case ENOTEMPTY: return 5; // NOT_EMPTY
        case ETIMEDOUT: return 6; // TIMEOUT
        case ECONNREFUSED:
        case ECONNRESET:
        case ENETUNREACH: return 7; // NETWORK
        default: return 99; // UNKNOWN
    }
}

/* B7 防护：检查文件是否正在播放（Native 层 defense-in-depth）
 * 在持有 g_active_mutex 期间完成 URI 比对，避免 c_str() 指针失效
 */
static int check_file_in_use(long rootId, const char *path) {
    pthread_mutex_lock(&g_active_mutex);
    if (g_active_play_uri.empty()) {
        pthread_mutex_unlock(&g_active_mutex);
        return 0;
    }
    char uri[4096];
    const char *p = path;
    if (*p == '/') p++;
    snprintf(uri, sizeof(uri), "nassmb://smb/r%ld/%s", rootId, p);
    int result = (strcmp(g_active_play_uri.c_str(), uri) == 0) ? 10 : 0;
    pthread_mutex_unlock(&g_active_mutex);
    return result;
}

/* 获取 root 配置的辅助函数（不加锁拷贝） */
static bool get_root_config(long rootId, SmbRootConfig &outCfg) {
    pthread_mutex_lock(&g_roots_mutex);
    auto it = g_roots.find(rootId);
    if (it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        return false;
    }
    outCfg = it->second;
    pthread_mutex_unlock(&g_roots_mutex);
    return true;
}

int smb_rename(long rootId, const char *oldPath, const char *newPath) {
    if (!validate_operation_path(oldPath) || !validate_operation_path(newPath))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string old_smb = build_full_path(cfg, oldPath);
    std::string new_smb = build_full_path(cfg, newPath);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_rename(sess->smb2, old_smb.c_str(), new_smb.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "rename '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: rename failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_unlink(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    /* B7 防护：文件正在播放时禁止删除 */
    int b7 = check_file_in_use(rootId, path);
    if (b7 != 0) {
        set_smb_error_code(b7, "file is currently being played");
        return b7;
    }

    std::string smb_path = build_full_path(cfg, path);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_unlink(sess->smb2, smb_path.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "unlink '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: unlink failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_rmdir(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string smb_path = build_full_path(cfg, path);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_rmdir(sess->smb2, smb_path.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "rmdir '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: rmdir failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_mkdir(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string smb_path = build_full_path(cfg, path);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_mkdir(sess->smb2, smb_path.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "mkdir '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: mkdir failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_move_to_trash(long rootId, const char *path, const char *trashRelPath) {
    if (!validate_operation_path(path) || !validate_operation_path(trashRelPath))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    /* B7 防护：文件正在播放时禁止移动到回收站 */
    int b7 = check_file_in_use(rootId, path);
    if (b7 != 0) {
        set_smb_error_code(b7, "file is currently being played");
        return b7;
    }

    /* 构建回收站内目标路径: trashRelPath/<原文件名> */
    std::string old_smb = build_full_path(cfg, path);
    const char *basename = strrchr(path, '/');
    basename = basename ? basename + 1 : path;

    std::string trash_rel = trashRelPath ? trashRelPath : ".trash";
    while (!trash_rel.empty() && trash_rel[0] == '/') trash_rel = trash_rel.substr(1);
    std::string trash_dir = trash_rel;
    std::string new_smb = trash_rel + "/" + basename;

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    /* 确保回收站目录存在（尝试 mkdir，已存在则忽略错误） */
    smb2_mkdir(sess->smb2, trash_dir.c_str());

    int rc = smb2_rename(sess->smb2, old_smb.c_str(), new_smb.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "move_to_trash '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: move_to_trash failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_restore_from_trash(long rootId, const char *trashPath, const char *origPath) {
    if (!validate_operation_path(trashPath) || !validate_operation_path(origPath))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string old_smb = build_full_path(cfg, trashPath);
    std::string new_smb = build_full_path(cfg, origPath);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_rename(sess->smb2, old_smb.c_str(), new_smb.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "restore '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: restore failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_purge_from_trash(long rootId, const char *trashPath) {
    if (!validate_operation_path(trashPath))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string smb_path = build_full_path(cfg, trashPath);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    int rc = smb2_unlink(sess->smb2, smb_path.c_str());
    int err = errno_to_smb_error(rc);
    if (err != 0) {
        const char *emsg = smb2_get_error(sess->smb2);
        set_smb_error_code(err, "purge '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: purge failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_verify_trash(long rootId, const char *trashRelPath) {
    if (!validate_operation_path(trashRelPath))
        return 8;
    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "rootId %ld not found", rootId);
        return 3;
    }

    std::string trash_dir = trashRelPath ? trashRelPath : ".trash";
    while (!trash_dir.empty() && trash_dir[0] == '/') trash_dir = trash_dir.substr(1);

    SmbBrowseSession *sess = get_or_create_browse_session(rootId);
    if (!sess) return 7;

    /* 步骤1: 尝试 opendir 回收路径，检查是否已存在 */
    struct smb2dir *dir = smb2_opendir(sess->smb2, trash_dir.c_str());
    if (dir) {
        /* 回收路径已存在且可读 */
        smb2_closedir(sess->smb2, dir);
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        ALOGI("smb_stream: verify_trash OK (path exists) rootId=%ld", rootId);
        return 0;  // OK
    }

    /* 步骤2: opendir 失败，尝试 mkdir 创建回收路径 */
    int rc = smb2_mkdir(sess->smb2, trash_dir.c_str());
    if (rc == 0) {
        /* 创建成功，再次 opendir 验证可读 */
        dir = smb2_opendir(sess->smb2, trash_dir.c_str());
        if (dir) {
            smb2_closedir(sess->smb2, dir);
            sess->last_access = time(NULL);
            pthread_mutex_unlock(&sess->mutex);
            ALOGI("smb_stream: verify_trash OK (path created) rootId=%ld", rootId);
            return 0;  // OK
        }
        /* mkdir 成功但 opendir 失败 → 权限问题 */
        set_smb_error_code(2, "trash path created but not readable");
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        return 2;  // PERMISSION_DENIED
    }

    /* mkdir 失败 → 权限不足或路径冲突 */
    const char *emsg = smb2_get_error(sess->smb2);
    int err = errno_to_smb_error(rc);
    if (err == 4) err = 9;  /* EEXIST → TRASH_VERIFY_FAILED（路径存在但 opendir 失败） */
    set_smb_error_code(err, "verify_trash mkdir '%s' failed: %s", trash_dir.c_str(), emsg ? emsg : "unknown");
    ALOGE("smb_stream: verify_trash failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

/* ============ V1.5 文件复制 ============ */

#define SMB_COPY_CHUNK_SIZE (256 * 1024)   /* 256KB 分块，兼容协商 max_read/write 较小的 NAS */
#define SMB_COPY_TMP_SUFFIX ".nasplayer.tmp"
#define SMB_COPY_BAK_SUFFIX ".nasplayer.bak."
#define SMB_ERR_CANCELED 12
#define SMB_COPY_IO_TIMEOUT_SECONDS SMB_OPERATION_TIMEOUT_SECONDS
#define SMB_COPY_IO_STALL_TIMEOUT_MS (SMB_COPY_IO_TIMEOUT_SECONDS * 1000LL)
#define SMB_COPY_CLEANUP_RETRY_COUNT 20
#define SMB_COPY_CLEANUP_RETRY_DELAY_US (500 * 1000)

enum CopyPhase {
    COPY_PHASE_IDLE = 0,
    COPY_PHASE_TRANSFER = 1,
    COPY_PHASE_CANCEL_REQUESTED = 2,
    COPY_PHASE_COMMIT = 3,
};

/* 拷贝进度/取消全局量（同一时刻仅一个拷贝在执行，由 Kotlin 串行队列保证） */
static std::atomic<long long> g_copy_transferred(0);
static std::atomic<long long> g_copy_total(0);
static std::atomic<bool> g_copy_canceled(false);
static std::atomic<int> g_copy_phase(COPY_PHASE_IDLE);
static std::atomic<int> g_copy_src_fd(-1);
static std::atomic<int> g_copy_dst_fd(-1);
static std::atomic<bool> g_copy_watchdog_stop(true);
static std::atomic<unsigned long long> g_copy_backup_sequence(0);
static std::atomic<unsigned long long> g_copy_sequence(0);
/* 取消令牌独立于当前 phase；在 Kotlin/Room→JNI 启动窗口也不能丢失。 */
static std::atomic<unsigned long long> g_active_copy_token(0);
static std::atomic<unsigned long long> g_canceled_copy_token(0);

static void clear_copy_token(unsigned long long copy_token) {
    unsigned long long expected = copy_token;
    g_active_copy_token.compare_exchange_strong(expected, 0);
    expected = copy_token;
    g_canceled_copy_token.compare_exchange_strong(expected, 0);
}

static long long monotonic_millis(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

static void shutdown_active_copy_sockets(void) {
    int src_fd = g_copy_src_fd.exchange(-1);
    int dst_fd = g_copy_dst_fd.exchange(-1);
    if (src_fd >= 0) shutdown(src_fd, SHUT_RDWR);
    if (dst_fd >= 0 && dst_fd != src_fd) shutdown(dst_fd, SHUT_RDWR);
}

static bool interrupt_copy_transfer(void) {
    int expected = COPY_PHASE_TRANSFER;
    if (!g_copy_phase.compare_exchange_strong(
            expected,
            COPY_PHASE_CANCEL_REQUESTED
        )) {
        return false;
    }
    g_copy_canceled.store(true);
    shutdown_active_copy_sockets();
    return true;
}

static void *copy_io_watchdog(void *) {
    long long observed_bytes = g_copy_transferred.load();
    long long last_progress_ms = monotonic_millis();
    while (!g_copy_watchdog_stop.load()) {
        if (g_copy_canceled.load()) {
            interrupt_copy_transfer();
            return NULL;
        }
        long long current_bytes = g_copy_transferred.load();
        if (current_bytes != observed_bytes) {
            observed_bytes = current_bytes;
            last_progress_ms = monotonic_millis();
        } else if (monotonic_millis() - last_progress_ms >=
                   SMB_COPY_IO_STALL_TIMEOUT_MS) {
            ALOGW(
                "smb_stream: copy I/O watchdog stalled after seconds=%d",
                SMB_COPY_IO_TIMEOUT_SECONDS
            );
            interrupt_copy_transfer();
            return NULL;
        }
        usleep(100 * 1000);
    }
    return NULL;
}

static void stop_copy_watchdog(pthread_t watchdog, bool *started) {
    g_copy_watchdog_stop.store(true);
    if (started && *started) {
        pthread_join(watchdog, NULL);
        *started = false;
    }
}

/* H-1 播放优先限流（§3.8）：检查当前是否有 SMB 文件正在播放 */
static bool is_playback_active(void) {
    pthread_mutex_lock(&g_active_mutex);
    bool active = !g_active_play_uri.empty();
    pthread_mutex_unlock(&g_active_mutex);
    return active;
}

void smb_cancel_copy(unsigned long long copy_token) {
    if (copy_token == 0) return;
    unsigned long long observed = g_canceled_copy_token.load();
    while (observed < copy_token &&
           !g_canceled_copy_token.compare_exchange_weak(observed, copy_token)) {
    }
    bool interrupted = false;
    if (g_active_copy_token.load() == copy_token) {
        interrupted = interrupt_copy_transfer();
    }
    ALOGI(
        "smb_stream: copy cancel requested token=%llu phase=%d interrupted=%d",
        copy_token,
        g_copy_phase.load(),
        interrupted ? 1 : 0
    );
}

long long smb_get_copy_progress(void) {
    return g_copy_transferred.load();
}

long long smb_get_copy_total(void) {
    return g_copy_total.load();
}

/* 为拷贝建立独立 SMB 连接（不复用浏览会话，避免大文件拷贝阻塞浏览/跨根锁序问题）
 * 返回已连接的 smb2_context 或 NULL（错误码已设置） */
/* SHA-256 实现只服务于只读完整性校验，不依赖未打包的系统加密库。 */
struct Sha256State {
    uint32_t state[8];
    uint64_t bit_length;
    uint8_t block[64];
    size_t block_length;
};

static const uint32_t SHA256_K[64] = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5,
    0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3,
    0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc,
    0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7,
    0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13,
    0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3,
    0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5,
    0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
    0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
};

static uint32_t sha256_rotr(uint32_t value, uint32_t bits) {
    return (value >> bits) | (value << (32 - bits));
}

static void sha256_transform(Sha256State &ctx, const uint8_t block[64]) {
    uint32_t words[64];
    for (size_t i = 0; i < 16; ++i) {
        const size_t offset = i * 4;
        words[i] = (static_cast<uint32_t>(block[offset]) << 24) |
                   (static_cast<uint32_t>(block[offset + 1]) << 16) |
                   (static_cast<uint32_t>(block[offset + 2]) << 8) |
                   static_cast<uint32_t>(block[offset + 3]);
    }
    for (size_t i = 16; i < 64; ++i) {
        const uint32_t s0 = sha256_rotr(words[i - 15], 7) ^
                            sha256_rotr(words[i - 15], 18) ^
                            (words[i - 15] >> 3);
        const uint32_t s1 = sha256_rotr(words[i - 2], 17) ^
                            sha256_rotr(words[i - 2], 19) ^
                            (words[i - 2] >> 10);
        words[i] = words[i - 16] + s0 + words[i - 7] + s1;
    }

    uint32_t a = ctx.state[0];
    uint32_t b = ctx.state[1];
    uint32_t c = ctx.state[2];
    uint32_t d = ctx.state[3];
    uint32_t e = ctx.state[4];
    uint32_t f = ctx.state[5];
    uint32_t g = ctx.state[6];
    uint32_t h = ctx.state[7];
    for (size_t i = 0; i < 64; ++i) {
        const uint32_t s1 = sha256_rotr(e, 6) ^ sha256_rotr(e, 11) ^ sha256_rotr(e, 25);
        const uint32_t choice = (e & f) ^ ((~e) & g);
        const uint32_t temp1 = h + s1 + choice + SHA256_K[i] + words[i];
        const uint32_t s0 = sha256_rotr(a, 2) ^ sha256_rotr(a, 13) ^ sha256_rotr(a, 22);
        const uint32_t majority = (a & b) ^ (a & c) ^ (b & c);
        const uint32_t temp2 = s0 + majority;
        h = g;
        g = f;
        f = e;
        e = d + temp1;
        d = c;
        c = b;
        b = a;
        a = temp1 + temp2;
    }

    ctx.state[0] += a;
    ctx.state[1] += b;
    ctx.state[2] += c;
    ctx.state[3] += d;
    ctx.state[4] += e;
    ctx.state[5] += f;
    ctx.state[6] += g;
    ctx.state[7] += h;
}

static void sha256_init(Sha256State &ctx) {
    ctx.state[0] = 0x6a09e667;
    ctx.state[1] = 0xbb67ae85;
    ctx.state[2] = 0x3c6ef372;
    ctx.state[3] = 0xa54ff53a;
    ctx.state[4] = 0x510e527f;
    ctx.state[5] = 0x9b05688c;
    ctx.state[6] = 0x1f83d9ab;
    ctx.state[7] = 0x5be0cd19;
    ctx.bit_length = 0;
    ctx.block_length = 0;
}

static void sha256_update(Sha256State &ctx, const uint8_t *data, size_t length) {
    if (ctx.block_length != 0) {
        const size_t needed = 64 - ctx.block_length;
        const size_t take = length < needed ? length : needed;
        memcpy(ctx.block + ctx.block_length, data, take);
        ctx.block_length += take;
        data += take;
        length -= take;
        if (ctx.block_length == 64) {
            sha256_transform(ctx, ctx.block);
            ctx.bit_length += 512;
            ctx.block_length = 0;
        }
    }

    while (length >= 64) {
        sha256_transform(ctx, data);
        ctx.bit_length += 512;
        data += 64;
        length -= 64;
    }
    if (length != 0) {
        memcpy(ctx.block, data, length);
        ctx.block_length = length;
    }
}

static void sha256_final(Sha256State &ctx, uint8_t digest[32]) {
    ctx.bit_length += static_cast<uint64_t>(ctx.block_length) * 8;
    size_t offset = ctx.block_length;
    ctx.block[offset++] = 0x80;
    if (offset > 56) {
        memset(ctx.block + offset, 0, 64 - offset);
        sha256_transform(ctx, ctx.block);
        offset = 0;
    }
    memset(ctx.block + offset, 0, 56 - offset);
    for (size_t i = 0; i < 8; ++i) {
        ctx.block[63 - i] = static_cast<uint8_t>(ctx.bit_length >> (i * 8));
    }
    sha256_transform(ctx, ctx.block);
    for (size_t i = 0; i < 8; ++i) {
        digest[i * 4] = static_cast<uint8_t>(ctx.state[i] >> 24);
        digest[i * 4 + 1] = static_cast<uint8_t>(ctx.state[i] >> 16);
        digest[i * 4 + 2] = static_cast<uint8_t>(ctx.state[i] >> 8);
        digest[i * 4 + 3] = static_cast<uint8_t>(ctx.state[i]);
    }
}

static bool sha256_self_test(void) {
    static const uint8_t input[] = {'a', 'b', 'c'};
    static const uint8_t expected[32] = {
        0xba, 0x78, 0x16, 0xbf, 0x8f, 0x01, 0xcf, 0xea,
        0x41, 0x41, 0x40, 0xde, 0x5d, 0xae, 0x22, 0x23,
        0xb0, 0x03, 0x61, 0xa3, 0x96, 0x17, 0x7a, 0x9c,
        0xb4, 0x10, 0xff, 0x61, 0xf2, 0x00, 0x15, 0xad
    };
    Sha256State ctx;
    uint8_t digest[32];
    sha256_init(ctx);
    sha256_update(ctx, input, sizeof(input));
    sha256_final(ctx, digest);
    return memcmp(digest, expected, sizeof(expected)) == 0;
}

static void sha256_to_hex(const uint8_t digest[32], char output[65]) {
    static const char digits[] = "0123456789abcdef";
    for (size_t i = 0; i < 32; ++i) {
        output[i * 2] = digits[digest[i] >> 4];
        output[i * 2 + 1] = digits[digest[i] & 0x0f];
    }
    output[64] = '\0';
}

struct CopyConnectState {
    bool completed;
    int status;
};

static void copy_connect_callback(
    struct smb2_context *,
    int status,
    void *,
    void *cb_data
) {
    CopyConnectState *state = static_cast<CopyConnectState *>(cb_data);
    state->status = status;
    state->completed = true;
}

/* 独立复制建连必须自行驱动异步事件循环，避免内核建连重试绕过 PDU 超时。 */
static struct smb2_context *copy_connect(
    const SmbRootConfig &cfg,
    long rootId,
    bool cancelable = false,
    long long timeout_ms = SMB_COPY_IO_STALL_TIMEOUT_MS
) {
    struct smb2_context *smb2 = smb2_init_context();
    if (!smb2) {
        set_smb_error_code(99, "smb2_init_context failed");
        return NULL;
    }
    const long long effective_timeout_ms = timeout_ms > 0 ? timeout_ms : 1;
    const int timeout_seconds = static_cast<int>(
        (effective_timeout_ms + 999) / 1000
    );
    smb2_set_timeout(smb2, timeout_seconds);
    ALOGI(
        "smb_stream: copy I/O timeout rootId=%ld seconds=%d",
        rootId,
        timeout_seconds
    );
    if (!cfg.user.empty()) smb2_set_user(smb2, cfg.user.c_str());
    if (!cfg.pass.empty()) smb2_set_password(smb2, cfg.pass.c_str());

    std::string srv = make_server_str(cfg.host.c_str(), cfg.port);
    CopyConnectState state{false, 0};
    int rc = smb2_connect_share_async(
        smb2,
        srv.c_str(),
        cfg.share.c_str(),
        cfg.user.empty() ? NULL : cfg.user.c_str(),
        copy_connect_callback,
        &state
    );
    if (rc != 0) {
        /* P0 教训：destroy 前立即抓取错误信息 */
        const char *err = smb2_get_error(smb2);
        int code = (rc == -EACCES || rc == -ECONNREFUSED) ? 1 : 7;
        set_smb_error_code(code, "copy connect failed: %s", err ? err : "unknown");
        ALOGE("smb_stream: copy connect failed rootId=%ld rc=%d err='%s'", rootId, rc, err ? err : "unknown");
        smb2_destroy_context(smb2);
        return NULL;
    }

    const long long deadline = monotonic_millis() + effective_timeout_ms;
    while (!state.completed) {
        if (cancelable && g_copy_phase.load() != COPY_PHASE_TRANSFER) {
            set_smb_error_code(SMB_ERR_CANCELED, "copy canceled during connection");
            smb2_destroy_context(smb2);
            return NULL;
        }
        const long long remaining = deadline - monotonic_millis();
        if (remaining <= 0) {
            set_smb_error_code(7, "copy connect timed out after seconds=%d",
                               timeout_seconds);
            ALOGE("smb_stream: copy connect timed out rootId=%ld seconds=%d",
                  rootId, timeout_seconds);
            smb2_destroy_context(smb2);
            return NULL;
        }
        struct pollfd pfd{};
        pfd.fd = smb2_get_fd(smb2);
        pfd.events = smb2_which_events(smb2);
        const int wait_ms = remaining > 1000 ? 1000 : static_cast<int>(remaining);
        const int poll_rc = poll(&pfd, 1, wait_ms);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            set_smb_error_code(7, "copy connect poll failed: %s", strerror(errno));
            smb2_destroy_context(smb2);
            return NULL;
        }
        const int service_rc = smb2_service(smb2, poll_rc == 0 ? 0 : pfd.revents);
        if (service_rc < 0 && !state.completed) {
            const char *err = smb2_get_error(smb2);
            set_smb_error_code(7, "copy connect service failed: %s",
                               err ? err : "unknown");
            smb2_destroy_context(smb2);
            return NULL;
        }
    }
    if (state.status != 0) {
        const char *err = smb2_get_error(smb2);
        int code = (state.status == -EACCES || state.status == -ECONNREFUSED) ? 1 : 7;
        set_smb_error_code(code, "copy connect failed: %s", err ? err : "unknown");
        ALOGE("smb_stream: copy connect failed rootId=%ld rc=%d err='%s'",
              rootId, state.status, err ? err : "unknown");
        smb2_destroy_context(smb2);
        return NULL;
    }
    return smb2;
}

static bool cleanup_copy_temp(
    const SmbRootConfig &dst_cfg,
    long dst_root_id,
    const std::string &tmp_path,
    int original_err,
    std::vector<std::string> &residual_paths
) {
    int cleanup_rc = -ETXTBSY;
    int cleanup_err = 99;
    std::string cleanup_message;
    const long long cleanup_deadline =
        monotonic_millis() + SMB_COPY_IO_STALL_TIMEOUT_MS;
    for (int attempt = 0; attempt < SMB_COPY_CLEANUP_RETRY_COUNT; ++attempt) {
        const long long remaining_ms = cleanup_deadline - monotonic_millis();
        if (remaining_ms <= 0) {
            cleanup_message = "cleanup retry budget exhausted";
            break;
        }
        struct smb2_context *cleanup_ctx =
            copy_connect(dst_cfg, dst_root_id, false, remaining_ms);
        if (!cleanup_ctx) {
            cleanup_rc = -ENETUNREACH;
            cleanup_err = errno_to_smb_error(cleanup_rc);
            cleanup_message = "reconnect failed";
            if ((original_err == SMB_ERR_CANCELED || original_err == 7) &&
                attempt + 1 < SMB_COPY_CLEANUP_RETRY_COUNT) {
                ALOGW(
                    "smb_stream: copy cleanup reconnect retry path='%s' attempt=%d",
                    tmp_path.c_str(),
                    attempt + 1
                );
                usleep(SMB_COPY_CLEANUP_RETRY_DELAY_US);
                continue;
            }
            break;
        }

        cleanup_rc = smb2_unlink(cleanup_ctx, tmp_path.c_str());
        cleanup_err = errno_to_smb_error(cleanup_rc);
        if (cleanup_rc != 0 && cleanup_err != 3) {
            const char *emsg = smb2_get_error(cleanup_ctx);
            cleanup_message = emsg ? emsg : "unknown";
        }
        smb2_disconnect_share(cleanup_ctx);
        smb2_destroy_context(cleanup_ctx);

        if (cleanup_rc == 0 || cleanup_err == 3) return true;
        if (cleanup_rc != -ETXTBSY || attempt + 1 == SMB_COPY_CLEANUP_RETRY_COUNT)
            break;
        ALOGW(
            "smb_stream: copy temp cleanup retry path='%s' attempt=%d",
            tmp_path.c_str(),
            attempt + 1
        );
        usleep(SMB_COPY_CLEANUP_RETRY_DELAY_US);
    }

    if (cleanup_rc != 0 && cleanup_err != 3) {
        residual_paths.push_back(tmp_path);
        ALOGE(
            "smb_stream: copy temp cleanup failed path='%s' err=%d: %s",
            tmp_path.c_str(),
            cleanup_rc,
            cleanup_message.c_str()
        );
        set_smb_error_code(
            original_err,
            "copy failed err=%d; TEMP_CLEANUP_FAILED path='%s': %s",
            original_err,
            tmp_path.c_str(),
            cleanup_message.c_str()
        );
        return false;
    }
    return true;
}

static bool rollback_copy_backup(
    const SmbRootConfig &dst_cfg,
    long dst_root_id,
    const std::string &bak_path,
    const std::string &dst_path,
    std::vector<std::string> &residual_paths
) {
    struct smb2_context *rollback_ctx = copy_connect(dst_cfg, dst_root_id);
    if (!rollback_ctx) {
        residual_paths.push_back(bak_path);
        return false;
    }
    int rollback_rc = smb2_rename(
        rollback_ctx,
        bak_path.c_str(),
        dst_path.c_str()
    );
    std::string rollback_message;
    if (rollback_rc != 0) {
        const char *emsg = smb2_get_error(rollback_ctx);
        rollback_message = emsg ? emsg : "unknown";
    }
    smb2_disconnect_share(rollback_ctx);
    smb2_destroy_context(rollback_ctx);
    if (rollback_rc == 0) return true;
    residual_paths.push_back(bak_path);
    ALOGE(
        "smb_stream: fresh backup rollback failed path='%s': %s",
        bak_path.c_str(),
        rollback_message.c_str()
    );
    return false;
}

static bool cleanup_copy_backup(
    const SmbRootConfig &dst_cfg,
    long dst_root_id,
    const std::string &bak_path,
    std::vector<std::string> &residual_paths
) {
    struct smb2_context *cleanup_ctx = copy_connect(dst_cfg, dst_root_id);
    if (!cleanup_ctx) {
        residual_paths.push_back(bak_path);
        return false;
    }
    int cleanup_rc = smb2_unlink(cleanup_ctx, bak_path.c_str());
    int cleanup_err = errno_to_smb_error(cleanup_rc);
    std::string cleanup_message;
    if (cleanup_rc != 0 && cleanup_err != 3) {
        const char *emsg = smb2_get_error(cleanup_ctx);
        cleanup_message = emsg ? emsg : "unknown";
    }
    smb2_disconnect_share(cleanup_ctx);
    smb2_destroy_context(cleanup_ctx);
    if (cleanup_rc == 0 || cleanup_err == 3) return true;
    residual_paths.push_back(bak_path);
    ALOGE(
        "smb_stream: fresh backup cleanup failed path='%s': %s",
        bak_path.c_str(),
        cleanup_message.c_str()
    );
    return false;
}

char *smb_sha256(long rootId, const char *path) {
    if (!validate_operation_path(path))
        return NULL;

    SmbRootConfig cfg;
    if (!get_root_config(rootId, cfg)) {
        set_smb_error_code(3, "sha256 rootId %ld not found", rootId);
        return NULL;
    }
    if (!sha256_self_test()) {
        set_smb_error_code(99, "sha256 self-test failed");
        return NULL;
    }

    std::string full_path = build_full_path(cfg, path);
    struct smb2_context *smb2 = copy_connect(cfg, rootId);
    if (!smb2)
        return NULL;

    struct smb2fh *fh = NULL;
    uint8_t *buffer = NULL;
    char hash_hex[65] = {0};
    bool success = false;

    do {
        struct smb2_stat_64 before;
        int rc = smb2_stat(smb2, full_path.c_str(), &before);
        if (rc != 0) {
            const char *err = smb2_get_error(smb2);
            set_smb_error_code(7, "sha256 stat '%s' failed: %s",
                               full_path.c_str(), err ? err : "unknown");
            break;
        }
        if (before.smb2_type == SMB2_TYPE_DIRECTORY) {
            set_smb_error_code(8, "sha256 path '%s' is a directory", full_path.c_str());
            break;
        }
        if (before.smb2_size < 0) {
            set_smb_error_code(8, "sha256 path '%s' has invalid size", full_path.c_str());
            break;
        }

        fh = smb2_open(smb2, full_path.c_str(), O_RDONLY);
        if (!fh) {
            const char *err = smb2_get_error(smb2);
            set_smb_error_code(7, "sha256 open '%s' failed: %s",
                               full_path.c_str(), err ? err : "unknown");
            break;
        }
        buffer = static_cast<uint8_t *>(malloc(SMB_MAX_READ_SIZE));
        if (!buffer) {
            set_smb_error_code(99, "sha256: out of memory");
            break;
        }

        Sha256State state;
        sha256_init(state);
        uint64_t remaining = static_cast<uint64_t>(before.smb2_size);
        while (remaining > 0) {
            const uint32_t request = remaining > SMB_MAX_READ_SIZE
                ? SMB_MAX_READ_SIZE
                : static_cast<uint32_t>(remaining);
            const int n = smb2_read(smb2, fh, buffer, request);
            if (n <= 0) {
                const char *err = smb2_get_error(smb2);
                set_smb_error_code(7, "sha256 read '%s' failed: %s",
                                   full_path.c_str(), err ? err : "unexpected EOF");
                break;
            }
            sha256_update(state, buffer, static_cast<size_t>(n));
            remaining -= static_cast<uint64_t>(n);
        }
        if (remaining != 0)
            break;

        uint8_t digest[32];
        sha256_final(state, digest);
        const int close_rc = smb2_close(smb2, fh);
        fh = NULL;
        if (close_rc != 0) {
            const char *err = smb2_get_error(smb2);
            set_smb_error_code(7, "sha256 close '%s' failed: %s",
                               full_path.c_str(), err ? err : "unknown");
            break;
        }

        struct smb2_stat_64 after;
        rc = smb2_stat(smb2, full_path.c_str(), &after);
        if (rc != 0 ||
            after.smb2_size != before.smb2_size ||
            after.smb2_ino != before.smb2_ino ||
            after.smb2_mtime != before.smb2_mtime ||
            after.smb2_mtime_nsec != before.smb2_mtime_nsec ||
            after.smb2_ctime != before.smb2_ctime ||
            after.smb2_ctime_nsec != before.smb2_ctime_nsec) {
            set_smb_error_code(8, "sha256 file changed during read: '%s'", full_path.c_str());
            break;
        }
        sha256_to_hex(digest, hash_hex);
        success = true;
    } while (0);

    if (fh)
        smb2_close(smb2, fh);
    if (buffer)
        free(buffer);
    smb2_disconnect_share(smb2);
    smb2_destroy_context(smb2);

    if (!success)
        return NULL;
    char *result = strdup(hash_hex);
    if (!result)
        set_smb_error_code(99, "sha256: strdup failed");
    return result;
}

static int smb_copy_file_impl(
    long srcRootId,
    const char *srcPath,
    long dstRootId,
    const char *dstPath,
    int overwrite,
    unsigned long long copy_token,
    bool &committed,
    std::vector<std::string> &residual_paths
) {
    committed = false;
    residual_paths.clear();
    if (!validate_operation_path(srcPath) || !validate_operation_path(dstPath))
        return 8;

    SmbRootConfig srcCfg, dstCfg;
    if (!get_root_config(srcRootId, srcCfg)) {
        set_smb_error_code(3, "src rootId %ld not found", srcRootId);
        return 3;
    }
    if (!get_root_config(dstRootId, dstCfg)) {
        set_smb_error_code(3, "dst rootId %ld not found", dstRootId);
        return 3;
    }

    std::string src_smb = build_full_path(srcCfg, srcPath);
    std::string dst_smb = build_full_path(dstCfg, dstPath);
    std::string tmp_smb = dst_smb + SMB_COPY_TMP_SUFFIX;
    std::string bak_smb = dst_smb + SMB_COPY_BAK_SUFFIX +
        std::to_string(g_copy_backup_sequence.fetch_add(1) + 1);
    unsigned long long copy_id = g_copy_sequence.fetch_add(1) + 1;
    const unsigned long long active_copy_token = copy_token != 0 ? copy_token : copy_id;
    long long start_ms = monotonic_millis();

    /* 重置进度/取消状态 */
    g_copy_transferred.store(0);
    g_copy_total.store(0);
    g_copy_canceled.store(false);
    g_copy_phase.store(COPY_PHASE_TRANSFER);
    g_active_copy_token.store(active_copy_token);
    g_copy_src_fd.store(-1);
    g_copy_dst_fd.store(-1);
    g_copy_watchdog_stop.store(true);

    if (g_canceled_copy_token.load() == active_copy_token) {
        interrupt_copy_transfer();
    }
    if (g_copy_phase.load() != COPY_PHASE_TRANSFER) {
        set_smb_error_code(SMB_ERR_CANCELED, "copy canceled before connection");
        g_copy_phase.store(COPY_PHASE_IDLE);
        clear_copy_token(active_copy_token);
        ALOGI("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), SMB_ERR_CANCELED);
        return SMB_ERR_CANCELED;
    }

    ALOGI(
        "smb_stream: copy start id=%llu start_ms=%lld r%ld:'%s' -> r%ld:'%s'",
        copy_id, start_ms, srcRootId, src_smb.c_str(), dstRootId, dst_smb.c_str()
    );

    /* 独立连接：同根复用一条，跨根各建一条 */
    struct smb2_context *src_ctx = copy_connect(srcCfg, srcRootId, true);
    if (!src_ctx) {
        const int connection_err = g_copy_phase.load() != COPY_PHASE_TRANSFER ? SMB_ERR_CANCELED : 7;
        if (connection_err == SMB_ERR_CANCELED) {
            set_smb_error_code(connection_err, "copy canceled during source connection");
        }
        g_copy_phase.store(COPY_PHASE_IDLE);
        clear_copy_token(active_copy_token);
        ALOGE("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), connection_err);
        return connection_err;
    }
    if (g_copy_phase.load() != COPY_PHASE_TRANSFER) {
        smb2_disconnect_share(src_ctx);
        smb2_destroy_context(src_ctx);
        set_smb_error_code(SMB_ERR_CANCELED, "copy canceled during source connection");
        g_copy_phase.store(COPY_PHASE_IDLE);
        clear_copy_token(active_copy_token);
        ALOGI("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), SMB_ERR_CANCELED);
        return SMB_ERR_CANCELED;
    }
    struct smb2_context *dst_ctx = src_ctx;
    bool same_root = (srcRootId == dstRootId);
    if (!same_root) {
        dst_ctx = copy_connect(dstCfg, dstRootId, true);
        if (!dst_ctx) {
            const int connection_err = g_copy_phase.load() != COPY_PHASE_TRANSFER ? SMB_ERR_CANCELED : 7;
            smb2_disconnect_share(src_ctx);
            smb2_destroy_context(src_ctx);
            if (connection_err == SMB_ERR_CANCELED) {
                set_smb_error_code(connection_err, "copy canceled during destination connection");
            }
            g_copy_phase.store(COPY_PHASE_IDLE);
            clear_copy_token(active_copy_token);
            ALOGE("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), connection_err);
            return connection_err;
        }
    }

    if (g_copy_phase.load() != COPY_PHASE_TRANSFER) {
        smb2_disconnect_share(src_ctx);
        smb2_destroy_context(src_ctx);
        if (!same_root) {
            smb2_disconnect_share(dst_ctx);
            smb2_destroy_context(dst_ctx);
        }
        set_smb_error_code(SMB_ERR_CANCELED, "copy canceled during destination connection");
        g_copy_phase.store(COPY_PHASE_IDLE);
        clear_copy_token(active_copy_token);
        ALOGI("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), SMB_ERR_CANCELED);
        return SMB_ERR_CANCELED;
    }

    g_copy_src_fd.store(smb2_get_fd(src_ctx));
    if (!same_root) g_copy_dst_fd.store(smb2_get_fd(dst_ctx));
    /* 取消可恰好发生在 phase 检查与 fd 发布之间；此处补一次关闭，避免新 fd 漏过。 */
    if (g_copy_phase.load() != COPY_PHASE_TRANSFER) {
        shutdown_active_copy_sockets();
        smb2_disconnect_share(src_ctx);
        smb2_destroy_context(src_ctx);
        if (!same_root) {
            smb2_disconnect_share(dst_ctx);
            smb2_destroy_context(dst_ctx);
        }
        set_smb_error_code(SMB_ERR_CANCELED, "copy canceled before transfer I/O");
        g_copy_phase.store(COPY_PHASE_IDLE);
        clear_copy_token(active_copy_token);
        ALOGI("smb_stream: copy end id=%llu end_ms=%lld err=%d", copy_id, monotonic_millis(), SMB_ERR_CANCELED);
        return SMB_ERR_CANCELED;
    }
    pthread_t copy_watchdog{};
    bool copy_watchdog_started = false;
    g_copy_watchdog_stop.store(false);
    if (pthread_create(&copy_watchdog, NULL, copy_io_watchdog, NULL) == 0) {
        copy_watchdog_started = true;
    } else {
        g_copy_watchdog_stop.store(true);
        ALOGW("smb_stream: copy I/O watchdog unavailable");
    }

    int err = 0;
    struct smb2fh *src_fh = NULL;
    struct smb2fh *dst_fh = NULL;
    uint8_t *buf = NULL;
    bool backup_created = false;

    do {
        /* 源文件属性（总字节数） */
        struct smb2_stat_64 st;
        int rc = smb2_stat(src_ctx, src_smb.c_str(), &st);
        if (rc != 0) {
            const char *emsg = smb2_get_error(src_ctx);
            err = errno_to_smb_error(rc);
            if (err == 99) err = 3;  /* stat 失败大概率不存在 */
            set_smb_error_code(err, "copy stat src '%s' failed: %s", src_smb.c_str(), emsg ? emsg : "unknown");
            break;
        }
        if (st.smb2_type == SMB2_TYPE_DIRECTORY) {
            err = 8;
            set_smb_error_code(err, "copy src '%s' is a directory", src_smb.c_str());
            break;
        }
        long long total = (long long)st.smb2_size;
        g_copy_total.store(total);

        /* 打开源文件 */
        src_fh = smb2_open(src_ctx, src_smb.c_str(), O_RDONLY);
        if (!src_fh) {
            const char *emsg = smb2_get_error(src_ctx);
            err = 7;
            set_smb_error_code(err, "copy open src '%s' failed: %s", src_smb.c_str(), emsg ? emsg : "unknown");
            break;
        }

        /* 预清理残留临时文件；无法确认删除时禁止覆盖未知残留。 */
        rc = smb2_unlink(dst_ctx, tmp_smb.c_str());
        if (rc != 0 && errno_to_smb_error(rc) != 3) {
            const char *emsg = smb2_get_error(dst_ctx);
            err = errno_to_smb_error(rc);
            set_smb_error_code(
                err,
                "copy cleanup stale tmp '%s' failed: %s",
                tmp_smb.c_str(),
                emsg ? emsg : "unknown"
            );
            break;
        }
        dst_fh = smb2_open(dst_ctx, tmp_smb.c_str(), O_WRONLY | O_CREAT | O_TRUNC);
        if (!dst_fh) {
            const char *emsg = smb2_get_error(dst_ctx);
            err = 2;
            set_smb_error_code(err, "copy create tmp '%s' failed: %s", tmp_smb.c_str(), emsg ? emsg : "unknown");
            break;
        }

        buf = (uint8_t*)malloc(SMB_COPY_CHUNK_SIZE);
        if (!buf) {
            err = 99;
            set_smb_error_code(err, "copy: out of memory");
            break;
        }

        /* 分块循环：pread → pwrite（pwrite 处理部分写） */
        long long offset = 0;
        while (offset < total) {
            if (g_copy_canceled.load()) {
                err = SMB_ERR_CANCELED;
                set_smb_error_code(err, "copy canceled by user");
                break;
            }
            uint32_t to_read = SMB_COPY_CHUNK_SIZE;
            if ((long long)to_read > total - offset) to_read = (uint32_t)(total - offset);

            int n = smb2_pread(src_ctx, src_fh, buf, to_read, (uint64_t)offset);
            if (n <= 0) {
                const char *emsg = smb2_get_error(src_ctx);
                err = g_copy_canceled.load() ? SMB_ERR_CANCELED : 7;
                set_smb_error_code(err, "copy pread at %lld failed: %s", offset, emsg ? emsg : "unknown");
                break;
            }

            int written = 0;
            while (written < n) {
                if (g_copy_canceled.load()) break;
                int w = smb2_pwrite(dst_ctx, dst_fh, buf + written, (uint32_t)(n - written),
                                    (uint64_t)(offset + written));
                if (w <= 0) {
                    const char *emsg = smb2_get_error(dst_ctx);
                    err = g_copy_canceled.load() ? SMB_ERR_CANCELED : 7;
                    set_smb_error_code(err, "copy pwrite at %lld failed: %s", offset + (long long)written, emsg ? emsg : "unknown");
                    break;
                }
                written += w;
            }
            if (err != 0) break;
            if (g_copy_canceled.load()) {
                err = SMB_ERR_CANCELED;
                set_smb_error_code(err, "copy canceled by user");
                break;
            }

            offset += n;
            g_copy_transferred.store(offset);

            /* H-1 播放优先限流（§3.8）：播放中每块后让出 50ms，避免抢占 SMB 带宽导致播放卡顿 */
            if (is_playback_active()) {
                usleep(PLAYBACK_THROTTLE_US);
            }
        }
        stop_copy_watchdog(copy_watchdog, &copy_watchdog_started);
        if (err != 0) break;

        /*
         * 传输与提交的原子分界：
         * - 取消先赢：phase=取消，禁止进入重命名事务；
         * - 提交先赢：phase=提交，后续取消只记录请求，不再关闭事务连接。
         */
        int expected_phase = COPY_PHASE_TRANSFER;
        if (!g_copy_phase.compare_exchange_strong(
                expected_phase,
                COPY_PHASE_COMMIT
            )) {
            err = g_copy_canceled.load() ? SMB_ERR_CANCELED : 6;
            set_smb_error_code(
                err,
                g_copy_canceled.load()
                    ? "copy canceled before commit"
                    : "copy transfer watchdog interrupted before commit"
            );
            break;
        }

        /* 完整性校验：已传输字节数必须等于源文件大小 */
        if (offset != total) {
            err = 8;
            set_smb_error_code(err, "copy incomplete: %lld/%lld bytes", offset, total);
            break;
        }

        /* 关闭临时文件后原子落位。覆盖时先保全旧目标，任何落位失败都尝试回滚。 */
        rc = smb2_close(dst_ctx, dst_fh);
        dst_fh = NULL;
        if (rc != 0) {
            const char *emsg = smb2_get_error(dst_ctx);
            err = 7;
            set_smb_error_code(
                err,
                "copy close tmp '%s' failed: %s",
                tmp_smb.c_str(),
                emsg ? emsg : "unknown"
            );
            break;
        }
        if (overwrite) {
            rc = smb2_rename(dst_ctx, dst_smb.c_str(), bak_smb.c_str());
            if (rc == 0) {
                backup_created = true;
            } else {
                int mapped = errno_to_smb_error(rc);
                if (mapped != 3) {
                    const char *emsg = smb2_get_error(dst_ctx);
                    err = mapped;
                    set_smb_error_code(
                        err,
                        "copy backup dst '%s' failed: %s",
                        dst_smb.c_str(),
                        emsg ? emsg : "unknown"
                    );
                    break;
                }
                /* 目标在冲突检查后被其他客户端删除，按无目标场景继续落位。 */
            }
        }
        rc = smb2_rename(dst_ctx, tmp_smb.c_str(), dst_smb.c_str());
        if (rc != 0) {
            const char *rename_error = smb2_get_error(dst_ctx);
            std::string rename_error_copy = rename_error ? rename_error : "unknown";
            int mapped = errno_to_smb_error(rc);
            bool rollback_failed = false;
            if (backup_created) {
                int rollback_rc = smb2_rename(dst_ctx, bak_smb.c_str(), dst_smb.c_str());
                if (rollback_rc == 0) {
                    backup_created = false;
                } else {
                    rollback_failed = !rollback_copy_backup(
                        dstCfg,
                        dstRootId,
                        bak_smb,
                        dst_smb,
                        residual_paths
                    );
                    if (!rollback_failed) backup_created = false;
                }
            }
            if (!overwrite && mapped == 4) {
                err = 4;
                set_smb_error_code(err, "copy rename tmp->dst '%s' race: target exists", dst_smb.c_str());
            } else if (rollback_failed) {
                err = mapped == 0 ? 99 : mapped;
                set_smb_error_code(
                    err,
                    "copy rename tmp->dst '%s' failed: %s; original preserved at '%s'",
                    dst_smb.c_str(),
                    rename_error_copy.c_str(),
                    bak_smb.c_str()
                );
            } else {
                err = mapped;
                set_smb_error_code(
                    err,
                    "copy rename tmp->dst '%s' failed: %s",
                    dst_smb.c_str(),
                    rename_error_copy.c_str()
                );
            }
            break;
        }
        committed = true;
        if (backup_created) {
            rc = smb2_unlink(dst_ctx, bak_smb.c_str());
            if (rc != 0) {
                if (!cleanup_copy_backup(
                        dstCfg,
                        dstRootId,
                        bak_smb,
                        residual_paths
                    )) {
                    ALOGW(
                        "smb_stream: copy committed with backup residual path='%s'",
                        bak_smb.c_str()
                    );
                } else {
                    backup_created = false;
                }
            } else {
                backup_created = false;
            }
        }

        ALOGI("smb_stream: copy OK r%ld:'%s' -> r%ld:'%s' bytes=%lld",
              srcRootId, src_smb.c_str(), dstRootId, dst_smb.c_str(), total);
    } while (0);

    stop_copy_watchdog(copy_watchdog, &copy_watchdog_started);
    g_copy_src_fd.store(-1);
    g_copy_dst_fd.store(-1);

    /* 清理：失败/取消时删除临时文件 */
    if (buf) free(buf);
    if (src_fh) smb2_close(src_ctx, src_fh);
    if (dst_fh) smb2_close(dst_ctx, dst_fh);

    smb2_disconnect_share(src_ctx);
    smb2_destroy_context(src_ctx);
    if (!same_root) {
        smb2_disconnect_share(dst_ctx);
        smb2_destroy_context(dst_ctx);
    }
    if (err != 0) {
        cleanup_copy_temp(
            dstCfg,
            dstRootId,
            tmp_smb,
            err,
            residual_paths
        );
        ALOGE("smb_stream: copy failed err=%d r%ld:'%s' -> r%ld:'%s'",
              err, srcRootId, src_smb.c_str(), dstRootId, dst_smb.c_str());
    }
    g_copy_phase.store(COPY_PHASE_IDLE);
    clear_copy_token(active_copy_token);
    ALOGI(
        "smb_stream: copy end id=%llu end_ms=%lld err=%d bytes=%lld",
        copy_id, monotonic_millis(), err, g_copy_transferred.load()
    );
    return err;
}

char *smb_copy_file_result(
    long srcRootId,
    const char *srcPath,
    long dstRootId,
    const char *dstPath,
    int overwrite,
    unsigned long long copy_token
) {
    bool committed = false;
    std::vector<std::string> residual_paths;
    int code = smb_copy_file_impl(
        srcRootId,
        srcPath,
        dstRootId,
        dstPath,
        overwrite,
        copy_token,
        committed,
        residual_paths
    );
    std::string json = "{\"code\":" + std::to_string(code);
    json += R"(,"committed":)";
    json += committed ? "true" : "false";
    json += R"(,"residualPaths":[)";
    for (size_t index = 0; index < residual_paths.size(); ++index) {
        if (index > 0) json += ",";
        json += "\"";
        json += json_escape(residual_paths[index].c_str());
        json += "\"";
    }
    json += "]}";
    return strdup(json.c_str());
}
