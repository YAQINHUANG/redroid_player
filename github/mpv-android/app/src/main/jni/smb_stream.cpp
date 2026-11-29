#include "smb_stream.h"

#include "archive_utf8.h"
#include "smb_root_path_guard.h"
#include "smb_trash_delete.h"
#include "smb_error_mapping.h"
#include "smb_text_codec.h"
#include "log.h"
#include "archive_smb_io.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <cstdarg>
#include <cctype>
#include <cerrno>
#include <atomic>
#include <algorithm>
#include <pthread.h>
#ifdef NASPLAYER_HOST_TEST
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <thread>
#endif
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
#include <smb2/libsmb2-raw.h>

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
    uint64_t generation;
};

static std::string smb_storage_identity(
        struct smb2_context *smb2, long root_id, const std::string &path);

/* V1 浏览会话缓存（rootId 级，mutex 序列化 libsmb2 调用） */
struct SmbBrowseSession {
    struct smb2_context *smb2;
    bool connected;
    time_t last_access;
    uint64_t config_generation;
    pthread_mutex_t mutex;  // 序列化该 session 的所有 libsmb2 调用
};

/* 调用方必须已持有 session mutex；清理后 session 可安全重连。 */
static void destroy_browse_session_locked(
        SmbBrowseSession *sess,
        bool disconnect = true) {
    if (!sess) return;
    if (sess->smb2) {
        if (disconnect && sess->connected) {
            smb2_disconnect_share(sess->smb2);
        }
        smb2_destroy_context(sess->smb2);
    }
    sess->smb2 = nullptr;
    sess->connected = false;
    sess->last_access = 0;
}

struct SmbAsyncResult {
    bool finished;
    int status;
    void *command_data;
    uint32_t nterror;
};

static void smb_async_status_cb(
        struct smb2_context *smb2,
        int status,
        void *command_data,
        void *private_data) {
    SmbAsyncResult *result = static_cast<SmbAsyncResult *>(private_data);
    result->status = status;
    result->command_data = command_data;
    const bool local_construction_error = status == -ENOMEM || status == -EINVAL;
    const uint32_t status_as_nt = static_cast<uint32_t>(status);
    const bool timeout_status = status_as_nt == SMB2_STATUS_IO_TIMEOUT;
    result->nterror = status == 0 || !smb2 || local_construction_error
        ? 0
        : timeout_status
            ? SMB2_STATUS_IO_TIMEOUT
            : static_cast<uint32_t>(smb2_get_nterror(smb2));
    result->finished = true;
}

static long long smb_monotonic_millis(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000LL + ts.tv_nsec / 1000000LL;
}

/* 所有浏览操作统一使用栈上回调状态；错误码来自回调/轮询状态，不解析英文错误文本。 */
template <typename Start>
static int smb_wait_for_async(
        SmbBrowseSession *sess,
        Start start,
        void **command_data,
        uint32_t *nterror) {
    if (!sess || !sess->smb2) return -ECONNRESET;
    SmbAsyncResult result = {false, -EIO, nullptr, 0};
    const int start_rc = start(smb_async_status_cb, &result);
    if (start_rc != 0) {
        /* libsmb2 的部分高层构造失败返回裸 -1，不把它误作 EPERM。 */
        return start_rc == -1 ? -ENOMEM : start_rc;
    }

    const long long deadline = smb_monotonic_millis() +
        SMB_OPERATION_TIMEOUT_SECONDS * 1000LL;
    while (!result.finished) {
        const long long remaining_ms = deadline - smb_monotonic_millis();
        if (remaining_ms <= 0) {
            destroy_browse_session_locked(sess, false);
            return -ETIMEDOUT;
        }

        struct pollfd pfd = {};
        pfd.fd = smb2_get_fd(sess->smb2);
        if (pfd.fd < 0) {
            destroy_browse_session_locked(sess, false);
            return -ECONNRESET;
        }
        pfd.events = smb2_which_events(sess->smb2);
        const int poll_timeout = remaining_ms < 1000
            ? static_cast<int>(remaining_ms)
            : 1000;
        const int poll_rc = poll(&pfd, 1, poll_timeout);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            destroy_browse_session_locked(sess, false);
            return -ECONNRESET;
        }
        const int service_rc = smb2_service(
            sess->smb2,
            poll_rc > 0 ? pfd.revents : 0
        );
        if (service_rc < 0) {
            const int callback_status = result.finished ? result.status : -ECONNRESET;
            if (nterror) *nterror = result.nterror;
            destroy_browse_session_locked(sess, false);
            return callback_status == 0 ? -ECONNRESET : callback_status;
        }
    }

    if (command_data) *command_data = result.command_data;
    if (nterror) *nterror = result.nterror;
    return result.status;
}

static int smb_browse_error(int rc, uint32_t nterror = 0) {
    return smb_error_from_failure(rc, nterror);
}

static int smb_connect_error(int rc, uint32_t nterror) {
    return smb_error_from_failure(rc, nterror);
}

/* opendir 的同步 API 丢弃实际 rc；异步回调保留状态并让 libsmb2 管理 PDU。 */
static struct smb2dir *smb2_opendir_with_status(
        SmbBrowseSession *sess,
        const char *path,
        int &status,
        uint32_t &nterror) {
    void *command_data = nullptr;
    nterror = 0;
    status = smb_wait_for_async(
        sess,
        [sess, path](smb2_command_cb cb, void *cb_data) {
            return smb2_opendir_async(sess->smb2, path, cb, cb_data);
        },
        &command_data,
        &nterror
    );
    return status == 0
        ? static_cast<struct smb2dir *>(command_data)
        : nullptr;
}

struct SmbRawCompoundResult {
    bool finished;
    int rc;
    uint32_t nterror;
    struct smb2_stat_64 *stat;
};

static void record_raw_status(
        struct smb2_context *smb2,
        SmbRawCompoundResult *result,
        int status,
        bool final_step) {
    if (status != SMB2_STATUS_SUCCESS && result->nterror == 0) {
        result->rc = -EIO;
        result->nterror = static_cast<uint32_t>(status);
        if (smb2) {
            smb2_set_error(
                smb2,
                "SMB request failed (0x%08x): %s",
                result->nterror,
                nterror_to_str(result->nterror)
            );
        }
    }
    /* 普通链首/链中错误仍等待 CLOSE，避免尾回调在栈状态离开后到达。 */
    if (final_step || status == static_cast<int>(SMB2_STATUS_IO_TIMEOUT)) {
        result->finished = true;
    }
}

static void smb_raw_step_cb(
        struct smb2_context *smb2,
        int status,
        void *,
        void *private_data) {
    record_raw_status(
        smb2,
        static_cast<SmbRawCompoundResult *>(private_data),
        status,
        false
    );
}

static void smb_raw_final_cb(
        struct smb2_context *smb2,
        int status,
        void *,
        void *private_data) {
    record_raw_status(
        smb2,
        static_cast<SmbRawCompoundResult *>(private_data),
        status,
        true
    );
}

static void smb_raw_stat_cb(
        struct smb2_context *smb2,
        int status,
        void *command_data,
        void *private_data) {
    SmbRawCompoundResult *result =
        static_cast<SmbRawCompoundResult *>(private_data);
    if (status != SMB2_STATUS_SUCCESS) {
        record_raw_status(smb2, result, status, false);
        return;
    }

    struct smb2_query_info_reply *reply =
        static_cast<struct smb2_query_info_reply *>(command_data);
    if (!reply || !reply->output_buffer || !result->stat) {
        result->rc = -EIO;
        smb2_set_error(smb2, "SMB stat returned empty output");
        return;
    }

    struct smb2_file_all_info *info =
        static_cast<struct smb2_file_all_info *>(reply->output_buffer);
    if (result->nterror == 0) {
        struct smb2_stat_64 *stat = result->stat;
        memset(stat, 0, sizeof(*stat));
        stat->smb2_type = SMB2_TYPE_FILE;
        if (info->basic.file_attributes & SMB2_FILE_ATTRIBUTE_DIRECTORY) {
            stat->smb2_type = SMB2_TYPE_DIRECTORY;
        }
        if (info->basic.file_attributes & SMB2_FILE_ATTRIBUTE_REPARSE_POINT) {
            stat->smb2_type = SMB2_TYPE_LINK;
        }
        stat->smb2_nlink = info->standard.number_of_links;
        stat->smb2_ino = info->index_number;
        stat->smb2_size = info->standard.end_of_file;
        stat->smb2_atime = info->basic.last_access_time.tv_sec;
        stat->smb2_atime_nsec = info->basic.last_access_time.tv_usec * 1000;
        stat->smb2_mtime = info->basic.last_write_time.tv_sec;
        stat->smb2_mtime_nsec = info->basic.last_write_time.tv_usec * 1000;
        stat->smb2_ctime = info->basic.change_time.tv_sec;
        stat->smb2_ctime_nsec = info->basic.change_time.tv_usec * 1000;
        stat->smb2_btime = info->basic.creation_time.tv_sec;
        stat->smb2_btime_nsec = info->basic.creation_time.tv_usec * 1000;
    }
    smb2_free_data(smb2, reply->output_buffer);
}

/*
 * 复合 PDU 的回调状态全部位于调用栈；超时销毁上下文时不依赖
 * libsmb2 高层包装在链尾释放的堆状态，避免链首中止造成泄漏。
 */
template <typename Start>
static int smb_wait_for_raw_compound(
        SmbBrowseSession *sess,
        Start start,
        struct smb2_stat_64 *stat,
        uint32_t &nterror) {
    if (!sess || !sess->smb2) return -ECONNRESET;
    nterror = 0;
    SmbRawCompoundResult result = {false, 0, 0, stat};
    const int start_rc = start(&result);
    if (start_rc != 0) return start_rc;

    const long long deadline = smb_monotonic_millis() +
        SMB_OPERATION_TIMEOUT_SECONDS * 1000LL;
    while (!result.finished) {
        const long long remaining_ms = deadline - smb_monotonic_millis();
        if (remaining_ms <= 0) {
            destroy_browse_session_locked(sess, false);
            return -ETIMEDOUT;
        }

        struct pollfd pfd = {};
        pfd.fd = smb2_get_fd(sess->smb2);
        if (pfd.fd < 0) {
            destroy_browse_session_locked(sess, false);
            return -ECONNRESET;
        }
        pfd.events = smb2_which_events(sess->smb2);
        const int poll_timeout = remaining_ms < 1000
            ? static_cast<int>(remaining_ms)
            : 1000;
        const int poll_rc = poll(&pfd, 1, poll_timeout);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            destroy_browse_session_locked(sess, false);
            return -ECONNRESET;
        }
        const int service_rc = smb2_service(
            sess->smb2,
            poll_rc > 0 ? pfd.revents : 0
        );
        if (service_rc < 0) {
            destroy_browse_session_locked(sess, false);
            return -ECONNRESET;
        }
    }

    nterror = result.nterror;
    return result.rc;
}

static int queue_raw_stat(
        struct smb2_context *smb2,
        const char *path,
        SmbRawCompoundResult *result) {
    struct smb2_create_request create_request = {};
    create_request.requested_oplock_level = SMB2_OPLOCK_LEVEL_NONE;
    create_request.impersonation_level = SMB2_IMPERSONATION_IMPERSONATION;
    create_request.desired_access = SMB2_FILE_READ_ATTRIBUTES | SMB2_FILE_READ_EA;
    create_request.share_access = SMB2_FILE_SHARE_READ | SMB2_FILE_SHARE_WRITE;
    create_request.create_disposition = SMB2_FILE_OPEN;
    create_request.name = path;

    struct smb2_pdu *pdu = smb2_cmd_create_async(
        smb2,
        &create_request,
        smb_raw_step_cb,
        result
    );
    if (!pdu) return -ENOMEM;

    struct smb2_query_info_request query_request = {};
    query_request.info_type = SMB2_0_INFO_FILE;
    query_request.file_info_class = SMB2_FILE_ALL_INFORMATION;
    query_request.output_buffer_length = 0xffff;
    memcpy(query_request.file_id, compound_file_id, SMB2_FD_SIZE);
    struct smb2_pdu *next_pdu = smb2_cmd_query_info_async(
        smb2,
        &query_request,
        smb_raw_stat_cb,
        result
    );
    if (!next_pdu) {
        smb2_free_pdu(smb2, pdu);
        return -ENOMEM;
    }
    smb2_add_compound_pdu(smb2, pdu, next_pdu);

    struct smb2_close_request close_request = {};
    close_request.flags = SMB2_CLOSE_FLAG_POSTQUERY_ATTRIB;
    memcpy(close_request.file_id, compound_file_id, SMB2_FD_SIZE);
    next_pdu = smb2_cmd_close_async(
        smb2,
        &close_request,
        smb_raw_final_cb,
        result
    );
    if (!next_pdu) {
        smb2_free_pdu(smb2, pdu);
        return -ENOMEM;
    }
    smb2_add_compound_pdu(smb2, pdu, next_pdu);
    smb2_queue_pdu(smb2, pdu);
    return 0;
}

static int smb_stat_with_status(
        SmbBrowseSession *sess,
        const char *path,
        struct smb2_stat_64 *st,
        uint32_t &nterror) {
    return smb_wait_for_raw_compound(
        sess,
        [sess, path](SmbRawCompoundResult *result) {
            return queue_raw_stat(sess->smb2, path, result);
        },
        st,
        nterror
    );
}

static int queue_raw_rename(
        struct smb2_context *smb2,
        const char *old_path,
        const char *new_path,
        SmbRawCompoundResult *result) {
    struct smb2_create_request create_request = {};
    create_request.requested_oplock_level = SMB2_OPLOCK_LEVEL_NONE;
    create_request.impersonation_level = SMB2_IMPERSONATION_IMPERSONATION;
    create_request.desired_access =
        SMB2_GENERIC_READ | SMB2_FILE_READ_ATTRIBUTES | SMB2_DELETE;
    create_request.share_access = SMB2_FILE_SHARE_READ |
        SMB2_FILE_SHARE_WRITE | SMB2_FILE_SHARE_DELETE;
    create_request.create_disposition = SMB2_FILE_OPEN;
    create_request.name = old_path;

    struct smb2_pdu *pdu = smb2_cmd_create_async(
        smb2,
        &create_request,
        smb_raw_step_cb,
        result
    );
    if (!pdu) return -ENOMEM;

    std::string normalized_new_path(new_path);
    for (char &ch : normalized_new_path) {
        if (ch == '/') ch = '\\';
    }
    struct smb2_file_rename_info rename_info = {};
    rename_info.replace_if_exist = 0;
    rename_info.file_name = reinterpret_cast<const uint8_t *>(
        normalized_new_path.c_str()
    );
    struct smb2_set_info_request set_request = {};
    set_request.info_type = SMB2_0_INFO_FILE;
    set_request.file_info_class = SMB2_FILE_RENAME_INFORMATION;
    memcpy(set_request.file_id, compound_file_id, SMB2_FD_SIZE);
    set_request.input_data = &rename_info;
    struct smb2_pdu *next_pdu = smb2_cmd_set_info_async(
        smb2,
        &set_request,
        smb_raw_step_cb,
        result
    );
    if (!next_pdu) {
        smb2_free_pdu(smb2, pdu);
        return -ENOMEM;
    }
    smb2_add_compound_pdu(smb2, pdu, next_pdu);

    struct smb2_close_request close_request = {};
    close_request.flags = SMB2_CLOSE_FLAG_POSTQUERY_ATTRIB;
    memcpy(close_request.file_id, compound_file_id, SMB2_FD_SIZE);
    next_pdu = smb2_cmd_close_async(
        smb2,
        &close_request,
        smb_raw_final_cb,
        result
    );
    if (!next_pdu) {
        smb2_free_pdu(smb2, pdu);
        return -ENOMEM;
    }
    smb2_add_compound_pdu(smb2, pdu, next_pdu);
    smb2_queue_pdu(smb2, pdu);
    return 0;
}

static int smb_rename_with_status(
        SmbBrowseSession *sess,
        const char *old_path,
        const char *new_path,
        uint32_t &nterror) {
    return smb_wait_for_raw_compound(
        sess,
        [sess, old_path, new_path](SmbRawCompoundResult *result) {
            return queue_raw_rename(
                sess->smb2,
                old_path,
                new_path,
                result
            );
        },
        nullptr,
        nterror
    );
}

/*
 * 目录删除不能依赖服务端对 DELETE_ON_CLOSE 的返回值：部分服务端会对非空
 * 目录返回成功，但关闭句柄后仍保留目录。删除前后都检查目录内容，确保
 * 非空目录稳定返回 ENOTEMPTY，且不会递归删除子项。
 * 返回值：0=目录为空，1=路径不存在，负数=SMB/本地错误。
 */
static int smb_check_directory_state(
        SmbBrowseSession *sess,
        const char *path,
        uint32_t &nterror) {
    int open_rc = -EIO;
    uint32_t open_nterror = 0;
    struct smb2dir *dir = smb2_opendir_with_status(
        sess,
        path,
        open_rc,
        open_nterror
    );
    if (!dir) {
        const int open_error = smb_browse_error(open_rc, open_nterror);
        if (open_error == SMB_ERROR_NOT_FOUND) {
            nterror = 0;
            return 1;
        }
        nterror = open_nterror;
        return open_rc;
    }

    bool has_child = false;
    struct smb2dirent *ent;
    while ((ent = smb2_readdir(sess->smb2, dir)) != nullptr) {
        if (strcmp(ent->name, ".") == 0 || strcmp(ent->name, "..") == 0) {
            continue;
        }
        has_child = true;
        break;
    }
    smb2_closedir(sess->smb2, dir);
    nterror = 0;
    if (has_child) {
        smb2_set_error(sess->smb2, "directory is not empty");
        return -ENOTEMPTY;
    }
    return 0;
}

static int queue_raw_create_close(
        struct smb2_context *smb2,
        const char *path,
        uint32_t desired_access,
        uint32_t file_attributes,
        uint32_t share_access,
        uint32_t create_disposition,
        uint32_t create_options,
        SmbRawCompoundResult *result) {
    struct smb2_create_request create_request = {};
    create_request.requested_oplock_level = SMB2_OPLOCK_LEVEL_NONE;
    create_request.impersonation_level = SMB2_IMPERSONATION_IMPERSONATION;
    create_request.desired_access = desired_access;
    create_request.file_attributes = file_attributes;
    create_request.share_access = share_access;
    create_request.create_disposition = create_disposition;
    create_request.create_options = create_options;
    create_request.name = path;
    struct smb2_pdu *pdu = smb2_cmd_create_async(
        smb2,
        &create_request,
        smb_raw_step_cb,
        result
    );
    if (!pdu) return -ENOMEM;

    struct smb2_close_request close_request = {};
    close_request.flags = SMB2_CLOSE_FLAG_POSTQUERY_ATTRIB;
    memcpy(close_request.file_id, compound_file_id, SMB2_FD_SIZE);
    struct smb2_pdu *next_pdu = smb2_cmd_close_async(
        smb2,
        &close_request,
        smb_raw_final_cb,
        result
    );
    if (!next_pdu) {
        smb2_free_pdu(smb2, pdu);
        return -ENOMEM;
    }
    smb2_add_compound_pdu(smb2, pdu, next_pdu);
    smb2_queue_pdu(smb2, pdu);
    return 0;
}

static int smb_remove_with_status(
        SmbBrowseSession *sess,
        const char *path,
        bool directory,
        uint32_t &nterror) {
    if (directory) {
        const int state = smb_check_directory_state(sess, path, nterror);
        if (state != 0) {
            return state == 1 ? -ENOENT : state;
        }
    }

    const int delete_rc = smb_wait_for_raw_compound(
        sess,
        [sess, path, directory](SmbRawCompoundResult *result) {
            return queue_raw_create_close(
                sess->smb2,
                path,
                SMB2_DELETE,
                directory
                    ? SMB2_FILE_ATTRIBUTE_DIRECTORY
                    : SMB2_FILE_ATTRIBUTE_NORMAL,
                SMB2_FILE_SHARE_READ |
                    SMB2_FILE_SHARE_WRITE |
                    SMB2_FILE_SHARE_DELETE,
                SMB2_FILE_OPEN,
                SMB2_FILE_DELETE_ON_CLOSE,
                result
            );
        },
        nullptr,
        nterror
    );
    if (!directory || delete_rc != 0) {
        return delete_rc;
    }

    const int state_after_delete = smb_check_directory_state(
        sess, path, nterror);
    if (state_after_delete == 1) {
        return 0;
    }
    if (state_after_delete == 0) {
        return -EIO;
    }
    return state_after_delete;
}

static int smb_unlink_with_status(
        SmbBrowseSession *sess,
        const char *path,
        uint32_t &nterror) {
    return smb_remove_with_status(sess, path, false, nterror);
}

static int smb_rmdir_with_status(
        SmbBrowseSession *sess,
        const char *path,
        uint32_t &nterror) {
    return smb_remove_with_status(sess, path, true, nterror);
}

static int smb_mkdir_with_status(
        SmbBrowseSession *sess,
        const char *path,
        uint32_t &nterror) {
    return smb_wait_for_raw_compound(
        sess,
        [sess, path](SmbRawCompoundResult *result) {
            return queue_raw_create_close(
                sess->smb2,
                path,
                SMB2_FILE_READ_ATTRIBUTES,
                SMB2_FILE_ATTRIBUTE_DIRECTORY,
                SMB2_FILE_SHARE_READ | SMB2_FILE_SHARE_WRITE,
                SMB2_FILE_CREATE,
                SMB2_FILE_DIRECTORY_FILE,
                result
            );
        },
        nullptr,
        nterror
    );
}

static void reset_browse_session_after_failure(SmbBrowseSession *sess, int code) {
    if (!sess) return;
    if (code == SMB_ERROR_NETWORK || code == SMB_ERROR_TIMEOUT) {
        if (sess->smb2) destroy_browse_session_locked(sess, false);
    } else if (sess->smb2) {
        sess->last_access = time(NULL);
    }
}

static void write_operation_error(int *error_code, int code) {
    if (error_code) *error_code = code;
}

static std::unordered_map<long, SmbRootConfig> g_roots;
static pthread_mutex_t g_roots_mutex = PTHREAD_MUTEX_INITIALIZER;
static uint64_t g_next_root_generation = 0;

static std::unordered_map<long, SmbBrowseSession*> g_browse_sessions;
static pthread_mutex_t g_sessions_mutex = PTHREAD_MUTEX_INITIALIZER;
#ifdef NASPLAYER_HOST_TEST
static std::atomic<bool> g_host_test_invalidation_probe(false);
static SmbBrowseSession *g_host_test_locked_session = nullptr;
#endif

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
    std::atomic<int> smb_fd;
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

static bool validate_operation_path(const char *path) {
    if (smb_is_safe_relative_path(path))
        return true;
    set_smb_error_code(8, "unsafe SMB operation path");
    return false;
}

static bool validate_mutation_path(const char *path) {
    if (!validate_operation_path(path)) return false;
    std::string normalized = path ? path : "";
    while (!normalized.empty() && normalized.front() == '/') {
        normalized.erase(normalized.begin());
    }
    while (!normalized.empty() && normalized.back() == '/') {
        normalized.pop_back();
    }
    if (!normalized.empty()) return true;
    set_smb_error_code(SMB_ERROR_PROTOCOL, "SMB mutation path must not target root");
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
    (void)c->smb_fd.exchange(-1);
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
    const int fd = c->smb_fd.exchange(-1);
    if (fd >= 0) shutdown(fd, SHUT_RDWR);
}

#ifdef NASPLAYER_HOST_TEST
extern "C" {
static std::mutex g_host_test_read_mutex;
static std::condition_variable g_host_test_read_condition;
static SmbCookie *g_host_test_read_cookie = nullptr;
static std::thread g_host_test_read_thread;
static bool g_host_test_read_started = false;
static bool g_host_test_read_finished = false;
static bool g_host_test_read_cancel_requested = false;
static int g_host_test_read_result = 0;

int smb_host_test_start_blocking_read(void) {
    std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
    if (g_host_test_read_cookie || g_host_test_read_thread.joinable()) return -1;
    SmbCookie *cookie = new SmbCookie();
    cookie->is_local = false;
    cookie->local_fp = nullptr;
    cookie->smb2 = reinterpret_cast<struct smb2_context *>(1);
    cookie->smb2_fh = reinterpret_cast<struct smb2fh *>(1);
    cookie->file_size = 1;
    cookie->offset = 0;
    cookie->cancelled.store(false, std::memory_order_release);
    cookie->smb_fd.store(-1, std::memory_order_release);
    pthread_mutex_init(&cookie->mutex, nullptr);
    g_host_test_read_cookie = cookie;
    g_host_test_read_started = false;
    g_host_test_read_finished = false;
    g_host_test_read_cancel_requested = false;
    g_host_test_read_result = 0;
    g_host_test_read_thread = std::thread([cookie]() {
        char byte = 0;
        const int64_t result = smb_read_cb(cookie, &byte, 1);
        {
            std::lock_guard<std::mutex> result_lock(g_host_test_read_mutex);
            g_host_test_read_result = static_cast<int>(result);
            g_host_test_read_finished = true;
        }
        g_host_test_read_condition.notify_all();
    });
    return 0;
}

int smb_host_test_wait_read_started(int timeout_ms) {
    std::unique_lock<std::mutex> lock(g_host_test_read_mutex);
    return g_host_test_read_condition.wait_for(
               lock,
               std::chrono::milliseconds(timeout_ms),
               []() { return g_host_test_read_started; })
        ? 0
        : -1;
}

int smb_host_test_wait_read_finished(int timeout_ms) {
    std::unique_lock<std::mutex> lock(g_host_test_read_mutex);
    return g_host_test_read_condition.wait_for(
               lock,
               std::chrono::milliseconds(timeout_ms),
               []() { return g_host_test_read_finished; })
        ? 0
        : -1;
}

int smb_host_test_read_result(void) {
    std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
    return g_host_test_read_result;
}

void smb_host_test_cancel_read(void) {
    SmbCookie *cookie = nullptr;
    {
        std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
        cookie = g_host_test_read_cookie;
    }
    if (!cookie) return;
    smb_cancel_cb(cookie);
    {
        std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
        g_host_test_read_cancel_requested = true;
    }
    g_host_test_read_condition.notify_all();
}

int smb_host_test_read_quiescent(void) {
    std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
    return g_host_test_read_finished ? 1 : 0;
}

void smb_host_test_release_read(void) {
    if (g_host_test_read_thread.joinable()) g_host_test_read_thread.join();
    std::lock_guard<std::mutex> lock(g_host_test_read_mutex);
    if (g_host_test_read_cookie) {
        pthread_mutex_destroy(&g_host_test_read_cookie->mutex);
        delete g_host_test_read_cookie;
        g_host_test_read_cookie = nullptr;
    }
    g_host_test_read_started = false;
    g_host_test_read_finished = false;
    g_host_test_read_cancel_requested = false;
    g_host_test_read_result = 0;
}

int smb_host_test_fake_pread(
        struct smb2_context *, struct smb2fh *, unsigned char *,
        unsigned int, unsigned long long) {
    std::unique_lock<std::mutex> lock(g_host_test_read_mutex);
    g_host_test_read_started = true;
    g_host_test_read_condition.notify_all();
    g_host_test_read_condition.wait(
        lock, []() { return g_host_test_read_cancel_requested; });
    return -1;
}
}
#endif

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

/* V1: 从 rootId 映射表解析连接参数和文件路径
 * path 指向 "nassmb://smb/" 之后的部分（已跳过前导 /）
 * 返回: 0=成功（out 参数填充），非 0=mpv 错误码
 */
static int resolve_smb_target(const char *path,
                              std::string &out_host, int &out_port,
                              std::string &out_user, std::string &out_pass,
                              std::string &out_share, std::string &out_file_path) {
    long rootId = -1;
    const char *remaining = path;
    const SmbRootPathStatus root_status =
        smb_parse_root_path(path, &rootId, &remaining);
    if (root_status != SMB_ROOT_PATH_VALID) {
        set_smb_error("SMB URI requires a valid root prefix");
        ALOGE("smb_stream: rejected nassmb path without a valid root prefix");
        return MPV_ERROR_INVALID_PARAMETER;
    }
    if (!smb_is_safe_relative_path(remaining)) {
        set_smb_error("unsafe SMB path");
        ALOGE("smb_stream: unsafe SMB path rejected");
        return MPV_ERROR_INVALID_PARAMETER;
    }

    /* V1 主路径：从映射表查找 root 配置；不再回落到 P0 全局配置。 */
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
        if (!smb_is_safe_relative_path(cfg.subpath.c_str())) {
            set_smb_error("unsafe SMB root subpath");
            return MPV_ERROR_INVALID_PARAMETER;
        }
        out_file_path = cfg.subpath + "/" + remaining;
    } else {
        out_file_path = remaining;
    }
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
    smb2_set_timeout(smb2, SMB_OPERATION_TIMEOUT_SECONDS);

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
    c->smb_fd.store(smb2_get_fd(smb2));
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
    if (!smb_decode_uri(decoded_uri, sizeof(decoded_uri), uri)) {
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
    c->smb_fd.store(-1);
    pthread_mutex_init(&c->mutex, nullptr);
    int ret;

    if (strncmp(decoded_uri, "nassmb://local", 14) == 0) {
        const char *path = decoded_uri + 14;
        if (*path != '/' || !smb_is_safe_relative_path(path)) {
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

static void invalidate_browse_session(long rootId, uint64_t generation) {
#ifdef NASPLAYER_HOST_TEST
    g_host_test_invalidation_probe.store(true, std::memory_order_release);
#endif
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    if (it != g_browse_sessions.end()) {
        SmbBrowseSession *sess = it->second;
        pthread_mutex_lock(&sess->mutex);
        if (sess->config_generation != generation) {
            /* 配置切换期间不得再发同步 disconnect，直接关闭旧上下文。 */
            destroy_browse_session_locked(sess, false);
            sess->config_generation = generation;
        }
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
    if (subpath && !smb_is_safe_relative_path(subpath)) {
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
    uint64_t config_generation = 0;
    pthread_mutex_lock(&g_roots_mutex);
    auto existing = g_roots.find(rootId);
    if (existing == g_roots.end() || !same_root_config(existing->second, cfg)) {
        cfg.generation = ++g_next_root_generation;
        g_roots[rootId] = cfg;
        config_changed = true;
        config_generation = cfg.generation;
    } else {
        cfg.generation = existing->second.generation;
    }
    pthread_mutex_unlock(&g_roots_mutex);

    /* 会话失效可能等待正在进行的 SMB 操作，不能持有根配置锁。 */
    if (config_changed) invalidate_browse_session(rootId, config_generation);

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
        destroy_browse_session_locked(sess);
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
        pthread_mutex_lock(&sess->mutex);
        destroy_browse_session_locked(sess);
        pthread_mutex_unlock(&sess->mutex);
        pthread_mutex_destroy(&sess->mutex);
        delete sess;
    }
    g_browse_sessions.clear();
    pthread_mutex_unlock(&g_sessions_mutex);

    ALOGI("smb_stream: all roots cleared");
}

/* 获取或创建浏览会话（rootId 级连接缓存）
 * 调用方持有返回 session 的 mutex 后进行 libsmb2 操作
 * 返回: session 指针或 NULL（失败，error_code 返回稳定错误码）
 */
static SmbBrowseSession *get_or_create_browse_session(
        long rootId,
        int &error_code,
        SmbRootConfig &cfg) {
    error_code = SMB_ERROR_UNKNOWN;
    /* 查找 root 配置 */
    pthread_mutex_lock(&g_roots_mutex);
    auto root_it = g_roots.find(rootId);
    if (root_it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        error_code = SMB_ERROR_NOT_FOUND;
        set_smb_error_code(error_code, "rootId %ld not found", rootId);
        return NULL;
    }
    cfg = root_it->second;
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
        sess->config_generation = 0;
        pthread_mutex_init(&sess->mutex, nullptr);
        g_browse_sessions[rootId] = sess;
    }
    /* 锁定 session 进行连接 */
    pthread_mutex_lock(&sess->mutex);
    pthread_mutex_unlock(&g_sessions_mutex);
    pthread_mutex_unlock(&g_roots_mutex);

    if (sess->config_generation != cfg.generation) {
        /* 根配置已换代，旧连接不能被新路径快照复用。 */
        destroy_browse_session_locked(sess, false);
        sess->config_generation = cfg.generation;
    }

    /* 检查空闲超时：超过 5 分钟未使用则重连 */
    time_t now = time(NULL);
    if (sess->connected && (now - sess->last_access) > SMB_SESSION_IDLE_TIMEOUT) {
        ALOGI("smb_stream: browse session idle timeout, reconnecting rootId=%ld", rootId);
        destroy_browse_session_locked(sess);
    }

    if (!sess->connected) {
        sess->smb2 = smb2_init_context();
        if (!sess->smb2) {
            error_code = SMB_ERROR_UNKNOWN;
            pthread_mutex_unlock(&sess->mutex);
            set_smb_error_code(error_code, "smb2_init_context failed");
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
        uint32_t nterror = 0;
        void *command_data = nullptr;
        int rc = smb_wait_for_async(
            sess,
            [sess, &srv, &cfg](smb2_command_cb cb, void *cb_data) {
                return smb2_connect_share_async(
                    sess->smb2,
                    srv.c_str(),
                    cfg.share.c_str(),
                    cfg.user.empty() ? NULL : cfg.user.c_str(),
                    cb,
                    cb_data
                );
            },
            &command_data,
            &nterror
        );
        if (rc != 0) {
            const int code = smb_connect_error(rc, nterror);
            const char *err = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
            /* P0 教训：destroy 前立即抓取错误 */
            error_code = code;
            set_smb_error_code(code, "connect failed: %s", err ? err : "unknown");
            ALOGE("smb_stream: browse connect failed rootId=%ld rc=%d err='%s'", rootId, rc, err ? err : "unknown");
            destroy_browse_session_locked(sess, false);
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

static int smb_wire_file_type(int smb_type) {
    if (smb_type == SMB2_TYPE_DIRECTORY) return 2;
    if (smb_type == SMB2_TYPE_LINK) return 3;
    if (smb_type == SMB2_TYPE_FILE) return 1;
    return 0;
}

char *smb_list_dir(long rootId, const char *path, int *error_code) {
    write_operation_error(error_code, SMB_ERROR_UNKNOWN);
    if (!validate_operation_path(path)) {
        write_operation_error(error_code, SMB_ERROR_PROTOCOL);
        return NULL;
    }
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) {
        write_operation_error(error_code, session_error);
        return NULL;  // 错误码已设置
    }

    std::string dir_path = build_full_path(cfg, path);
    ALOGI("smb_stream: list_dir rootId=%ld path='%s' full='%s'", rootId, path ? path : "", dir_path.c_str());

    int open_rc = -EIO;
    uint32_t open_nterror = 0;
    struct smb2dir *dir = smb2_opendir_with_status(
        sess,
        dir_path.c_str(),
        open_rc,
        open_nterror
    );
    if (!dir) {
        const int code = smb_browse_error(open_rc, open_nterror);
        const char *err = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        write_operation_error(error_code, code);
        set_smb_error_code(code, "opendir '%s' failed: %s", dir_path.c_str(), err ? err : "unknown");
        ALOGE("smb_stream: opendir failed rootId=%ld path='%s': %s", rootId, dir_path.c_str(), err ? err : "unknown");
        reset_browse_session_after_failure(sess, code);
        pthread_mutex_unlock(&sess->mutex);
        return NULL;
    }

    /* 构建 JSON 数组 */
    std::string json = "[";
    const std::string storage_identity = smb_storage_identity(sess->smb2, rootId, dir_path);
    const uint64_t epoch_offset = 11644473600ULL;
    bool first = true;
    struct smb2dirent *ent;
    while ((ent = smb2_readdir(sess->smb2, dir)) != NULL) {
        /* 跳过 . 和 .. */
        if (strcmp(ent->name, ".") == 0 || strcmp(ent->name, "..") == 0) {
            continue;
        }
        if (!first) json += ",";
        first = false;
        const int wire_type = smb_wire_file_type(ent->st.smb2_type);
        int is_dir = wire_type == 2 ? 1 : 0;
        long long size = (long long)ent->st.smb2_size;
        long long mtime = (long long)ent->st.smb2_mtime;
        const bool mtime_available = ent->st.smb2_mtime >= epoch_offset &&
            ent->st.smb2_mtime_nsec < 1000000000ULL;
        const bool change_time_available = ent->st.smb2_ctime >= epoch_offset &&
            ent->st.smb2_ctime_nsec < 1000000000ULL;
        json += smb_build_entry_json(
            ent->name, is_dir != 0, size, mtime, wire_type,
            ent->st.smb2_ino, ent->st.smb2_ino != 0,
            mtime_available,
            mtime_available ? ent->st.smb2_mtime * 10000000ULL +
                ent->st.smb2_mtime_nsec / 100ULL : 0,
            change_time_available,
            change_time_available ? ent->st.smb2_ctime * 10000000ULL +
                ent->st.smb2_ctime_nsec / 100ULL : 0,
            storage_identity.empty() ? nullptr : storage_identity.c_str());
    }
    json += "]";

    smb2_closedir(sess->smb2, dir);
    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);

    ALOGI("smb_stream: list_dir OK rootId=%ld entries=%s", rootId, first ? "empty" : "non-empty");

    /* 返回 JSON 字符串副本（调用方负责 smb_free_string 释放） */
    char *result = strdup(json.c_str());
    if (!result) {
        write_operation_error(error_code, SMB_ERROR_UNKNOWN);
        set_smb_error_code(SMB_ERROR_UNKNOWN, "strdup failed (out of memory)");
        return NULL;
    }
    write_operation_error(error_code, SMB_ERROR_OK);
    return result;
}

char *smb_stat(long rootId, const char *path, int *error_code) {
    write_operation_error(error_code, SMB_ERROR_UNKNOWN);
    if (!validate_operation_path(path)) {
        write_operation_error(error_code, SMB_ERROR_PROTOCOL);
        return NULL;
    }
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) {
        write_operation_error(error_code, session_error);
        return NULL;
    }

    std::string stat_path = build_full_path(cfg, path);
    ALOGI("smb_stream: stat rootId=%ld path='%s' full='%s'", rootId, path ? path : "", stat_path.c_str());

    struct smb2_stat_64 st;
    uint32_t nterror = 0;
    int rc = smb_stat_with_status(sess, stat_path.c_str(), &st, nterror);
    if (rc != 0) {
        const int code = smb_browse_error(rc, nterror);
        const char *err = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        write_operation_error(error_code, code);
        set_smb_error_code(code, "stat '%s' failed: %s", stat_path.c_str(), err ? err : "unknown");
        ALOGE("smb_stream: stat failed rootId=%ld path='%s': %s", rootId, stat_path.c_str(), err ? err : "unknown");
        reset_browse_session_after_failure(sess, code);
        pthread_mutex_unlock(&sess->mutex);
        return NULL;
    }

    const int wire_type = smb_wire_file_type(st.smb2_type);
    int is_dir = wire_type == 2 ? 1 : 0;
    long long size = (long long)st.smb2_size;
    long long mtime = (long long)st.smb2_mtime;

    /* 从路径提取文件名 */
    const char *name = path ? strrchr(path, '/') : NULL;
    name = name ? name + 1 : (path ? path : "");
    const uint64_t epoch_offset = 11644473600ULL;
    const bool mtime_available = st.smb2_mtime >= epoch_offset &&
        st.smb2_mtime_nsec < 1000000000ULL;
    const bool change_time_available = st.smb2_ctime >= epoch_offset &&
        st.smb2_ctime_nsec < 1000000000ULL;
    const std::string storage_identity = smb_storage_identity(sess->smb2, rootId, stat_path);

    const std::string json = smb_build_entry_json(
        name, is_dir != 0, size, mtime, wire_type,
        st.smb2_ino, st.smb2_ino != 0,
        mtime_available,
        mtime_available ? st.smb2_mtime * 10000000ULL + st.smb2_mtime_nsec / 100ULL : 0,
        change_time_available,
        change_time_available ? st.smb2_ctime * 10000000ULL + st.smb2_ctime_nsec / 100ULL : 0,
        storage_identity.empty() ? nullptr : storage_identity.c_str());

    sess->last_access = time(NULL);
    pthread_mutex_unlock(&sess->mutex);

    char *result = strdup(json.c_str());
    if (!result) {
        write_operation_error(error_code, SMB_ERROR_UNKNOWN);
        set_smb_error_code(SMB_ERROR_UNKNOWN, "strdup failed (out of memory)");
        return NULL;
    }
    write_operation_error(error_code, SMB_ERROR_OK);
    return result;
}

#ifdef NASPLAYER_HOST_TEST
int smb_host_test_get_root_generation(long rootId, unsigned long long *generation) {
    if (!generation) return -1;
    pthread_mutex_lock(&g_roots_mutex);
    auto it = g_roots.find(rootId);
    if (it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        return -1;
    }
    *generation = static_cast<unsigned long long>(it->second.generation);
    pthread_mutex_unlock(&g_roots_mutex);
    return 0;
}

int smb_host_test_prepare_session(long rootId) {
    uint64_t generation = 0;
    pthread_mutex_lock(&g_roots_mutex);
    auto root_it = g_roots.find(rootId);
    if (root_it == g_roots.end()) {
        pthread_mutex_unlock(&g_roots_mutex);
        return -1;
    }
    generation = root_it->second.generation;
    pthread_mutex_unlock(&g_roots_mutex);

    pthread_mutex_lock(&g_sessions_mutex);
    if (g_browse_sessions.find(rootId) != g_browse_sessions.end()) {
        pthread_mutex_unlock(&g_sessions_mutex);
        return -1;
    }
    SmbBrowseSession *sess = new SmbBrowseSession();
    sess->smb2 = smb2_init_context();
    if (!sess->smb2) {
        delete sess;
        pthread_mutex_unlock(&g_sessions_mutex);
        return -1;
    }
    sess->connected = true;
    sess->last_access = time(NULL);
    sess->config_generation = generation;
    pthread_mutex_init(&sess->mutex, nullptr);
    g_browse_sessions[rootId] = sess;
    pthread_mutex_unlock(&g_sessions_mutex);
    return 0;
}

int smb_host_test_lock_session(long rootId) {
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    SmbBrowseSession *sess = it == g_browse_sessions.end() ? nullptr : it->second;
    pthread_mutex_unlock(&g_sessions_mutex);
    if (!sess) return -1;
    g_host_test_locked_session = sess;
    pthread_mutex_lock(&sess->mutex);
    return 0;
}

int smb_host_test_unlock_session(long rootId) {
    (void)rootId;
    SmbBrowseSession *sess = g_host_test_locked_session;
    g_host_test_locked_session = nullptr;
    if (!sess) return -1;
    pthread_mutex_unlock(&sess->mutex);
    return 0;
}

int smb_host_test_get_session_snapshot(
        long rootId, SmbHostTestSessionSnapshot *snapshot) {
    if (!snapshot) return -1;
    pthread_mutex_lock(&g_sessions_mutex);
    auto it = g_browse_sessions.find(rootId);
    SmbBrowseSession *sess = it == g_browse_sessions.end() ? nullptr : it->second;
    if (sess) pthread_mutex_lock(&sess->mutex);
    pthread_mutex_unlock(&g_sessions_mutex);
    if (!sess) {
        snapshot->root_generation = 0;
        snapshot->session_generation = 0;
        snapshot->session_exists = 0;
        snapshot->connected = 0;
        snapshot->has_context = 0;
        return -1;
    }
    snapshot->session_generation =
        static_cast<unsigned long long>(sess->config_generation);
    snapshot->connected = sess->connected ? 1 : 0;
    snapshot->has_context = sess->smb2 ? 1 : 0;
    snapshot->session_exists = 1;
    pthread_mutex_unlock(&sess->mutex);
    return smb_host_test_get_root_generation(rootId, &snapshot->root_generation);
}

void smb_host_test_reset_invalidation_probe(void) {
    g_host_test_invalidation_probe.store(false, std::memory_order_release);
}

int smb_host_test_invalidation_probe_entered(void) {
    return g_host_test_invalidation_probe.load(std::memory_order_acquire) ? 1 : 0;
}
#endif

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

/* 独立复制会话仍使用同步 API，必须保留 wait_for_reply 的来源判定。 */
static int smb_copy_error_from_sync_result(struct smb2_context *smb2, int rc) {
    const uint32_t nterror = smb2
        ? static_cast<uint32_t>(smb2_get_nterror(smb2))
        : 0;
    if (rc == -1 && nterror == 0) return SMB_ERROR_NETWORK;
    return smb_error_from_failure(rc, nterror);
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
    if (!validate_mutation_path(oldPath) || !validate_mutation_path(newPath))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string old_smb = build_full_path(cfg, oldPath);
    std::string new_smb = build_full_path(cfg, newPath);
    uint32_t nterror = 0;
    int rc = smb_rename_with_status(sess, old_smb.c_str(), new_smb.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "rename '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: rename failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_unlink(long rootId, const char *path) {
    if (!validate_mutation_path(path))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    /* B7 防护：文件正在播放时禁止删除 */
    int b7 = check_file_in_use(rootId, path);
    if (b7 != 0) {
        set_smb_error_code(b7, "file is currently being played");
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        return b7;
    }

    std::string smb_path = build_full_path(cfg, path);
    uint32_t nterror = 0;
    int rc = smb_unlink_with_status(sess, smb_path.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "unlink '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: unlink failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_rmdir(long rootId, const char *path) {
    if (!validate_mutation_path(path))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string smb_path = build_full_path(cfg, path);
    uint32_t nterror = 0;
    int rc = smb_rmdir_with_status(sess, smb_path.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "rmdir '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: rmdir failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_mkdir(long rootId, const char *path) {
    if (!validate_mutation_path(path))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string smb_path = build_full_path(cfg, path);
    uint32_t nterror = 0;
    int rc = smb_mkdir_with_status(sess, smb_path.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "mkdir '%s' failed: %s", smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: mkdir failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_move_to_trash(long rootId, const char *path, const char *trashPath) {
    if (!validate_mutation_path(path) || !validate_mutation_path(trashPath))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    /* B7 防护：文件正在播放时禁止移动到回收站 */
    int b7 = check_file_in_use(rootId, path);
    if (b7 != 0) {
        set_smb_error_code(b7, "file is currently being played");
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        return b7;
    }

    /* 事务层已生成唯一目标；Native 只负责按权威路径完成 rename。 */
    std::string old_smb = build_full_path(cfg, path);
    std::string trash_relative_path = trashPath ? trashPath : "";
    const size_t slash = trash_relative_path.find_last_of('/');
    const std::string trash_dir_relative = slash == std::string::npos
        ? std::string()
        : trash_relative_path.substr(0, slash);
    std::string trash_dir = build_full_path(cfg, trash_dir_relative.c_str());
    std::string new_smb = build_full_path(cfg, trashPath);

    /* 确保回收站目录存在（尝试 mkdir，已存在则忽略错误） */
    uint32_t mkdir_nterror = 0;
    if (!trash_dir.empty()) {
        const int mkdir_rc = smb_mkdir_with_status(sess, trash_dir.c_str(), mkdir_nterror);
        const int mkdir_error = smb_browse_error(mkdir_rc, mkdir_nterror);
        const bool trash_exists = mkdir_error == SMB_ERROR_ALREADY_EXISTS;
        if (mkdir_rc != 0 && !trash_exists) {
            const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
            set_smb_error_code(mkdir_error, "mkdir trash '%s' failed: %s", trash_dir.c_str(), emsg ? emsg : "unknown");
            reset_browse_session_after_failure(sess, mkdir_error);
            pthread_mutex_unlock(&sess->mutex);
            return mkdir_error;
        }
    }

    uint32_t nterror = 0;
    int rc = smb_rename_with_status(sess, old_smb.c_str(), new_smb.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "move_to_trash '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: move_to_trash failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_restore_from_trash(long rootId, const char *trashPath, const char *origPath) {
    if (!validate_mutation_path(trashPath) || !validate_mutation_path(origPath))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string old_smb = build_full_path(cfg, trashPath);
    std::string new_smb = build_full_path(cfg, origPath);
    uint32_t nterror = 0;
    int rc = smb_rename_with_status(sess, old_smb.c_str(), new_smb.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "restore '%s'->'%s' failed: %s", old_smb.c_str(), new_smb.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: restore failed rootId=%ld: %s", rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_purge_from_trash(long rootId, const char *trashPath, int isDirectory) {
    if (!validate_mutation_path(trashPath))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string smb_path = build_full_path(cfg, trashPath);
    uint32_t nterror = 0;
    const bool delete_directory =
        smb_trash_delete_operation(isDirectory) == SMB_TRASH_DELETE_DIRECTORY;
    int rc = delete_directory
        ? smb_rmdir_with_status(sess, smb_path.c_str(), nterror)
        : smb_unlink_with_status(sess, smb_path.c_str(), nterror);
    int err = smb_browse_error(rc, nterror);
    if (err != 0) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(err, "%s '%s' failed: %s", delete_directory ? "rmdir" : "unlink",
                           smb_path.c_str(), emsg ? emsg : "unknown");
        ALOGE("smb_stream: purge %s failed rootId=%ld: %s", delete_directory ? "rmdir" : "unlink",
              rootId, emsg ? emsg : "unknown");
    }
    reset_browse_session_after_failure(sess, err);
    pthread_mutex_unlock(&sess->mutex);
    return err;
}

int smb_verify_trash(long rootId, const char *trashRelPath) {
    if (!validate_mutation_path(trashRelPath))
        return 8;
    SmbRootConfig cfg;
    int session_error = SMB_ERROR_UNKNOWN;
    SmbBrowseSession *sess =
        get_or_create_browse_session(rootId, session_error, cfg);
    if (!sess) return session_error;

    std::string trash_dir = build_full_path(cfg, trashRelPath);
    /* 步骤1: 尝试 opendir 回收路径，检查是否已存在 */
    int open_rc = -EIO;
    uint32_t open_nterror = 0;
    struct smb2dir *dir = smb2_opendir_with_status(
        sess,
        trash_dir.c_str(),
        open_rc,
        open_nterror
    );
    if (dir) {
        /* 回收路径已存在且可读 */
        smb2_closedir(sess->smb2, dir);
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        ALOGI("smb_stream: verify_trash OK (path exists) rootId=%ld", rootId);
        return 0;  // OK
    }

    const int open_error = smb_browse_error(open_rc, open_nterror);
    if (open_error != SMB_ERROR_NOT_FOUND) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(open_error, "verify_trash opendir '%s' failed: %s", trash_dir.c_str(), emsg ? emsg : "unknown");
        reset_browse_session_after_failure(sess, open_error);
        pthread_mutex_unlock(&sess->mutex);
        return open_error;
    }

    /* 步骤2: 创建回收路径；已存在也继续执行可读性复验。 */
    uint32_t mkdir_nterror = 0;
    const int mkdir_rc = smb_mkdir_with_status(sess, trash_dir.c_str(), mkdir_nterror);
    const int mkdir_error = smb_browse_error(mkdir_rc, mkdir_nterror);
    const bool trash_exists = mkdir_error == SMB_ERROR_ALREADY_EXISTS;
    if (mkdir_rc != 0 && !trash_exists) {
        const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
        set_smb_error_code(mkdir_error, "verify_trash mkdir '%s' failed: %s", trash_dir.c_str(), emsg ? emsg : "unknown");
        reset_browse_session_after_failure(sess, mkdir_error);
        pthread_mutex_unlock(&sess->mutex);
        return mkdir_error;
    }

    int verify_rc = -EIO;
    uint32_t verify_nterror = 0;
    dir = smb2_opendir_with_status(
        sess,
        trash_dir.c_str(),
        verify_rc,
        verify_nterror
    );
    if (dir) {
        smb2_closedir(sess->smb2, dir);
        sess->last_access = time(NULL);
        pthread_mutex_unlock(&sess->mutex);
        ALOGI("smb_stream: verify_trash OK rootId=%ld", rootId);
        return SMB_ERROR_OK;
    }

    const int verify_error = smb_browse_error(verify_rc, verify_nterror);
    const char *emsg = sess->smb2 ? smb2_get_error(sess->smb2) : nullptr;
    set_smb_error_code(verify_error, "trash path is not readable: %s", emsg ? emsg : "unknown");
    reset_browse_session_after_failure(sess, verify_error);
    pthread_mutex_unlock(&sess->mutex);
    return verify_error;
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

/* 不含用户名/密码的安装内对象身份：端点、share、配置根、卷 fsid 和根目录 inode。 */
static std::string smb_storage_identity(
        struct smb2_context *smb2, long root_id, const std::string &path) {
    if (!smb2) return std::string();
    SmbRootConfig cfg;
    if (!get_root_config(root_id, cfg)) return std::string();
    const std::string root_path = cfg.subpath;
    struct smb2_stat_64 root_stat = {};
    struct smb2_statvfs volume_stat = {};
    const int root_rc = smb2_stat(smb2, root_path.c_str(), &root_stat);
    if (root_rc != 0 || root_stat.smb2_ino == 0) {
        ALOGW("smb_stream: storage identity root unavailable rootId=%ld rc=%d ntstatus=%u inode=%llu",
              root_id, root_rc, static_cast<unsigned int>(smb2_get_nterror(smb2)),
              static_cast<unsigned long long>(root_stat.smb2_ino));
        return std::string();
    }
    const std::string volume_path = path.empty() ? root_path : path;
    const int volume_rc = smb2_statvfs(smb2, volume_path.c_str(), &volume_stat);
    if (volume_rc != 0) {
        ALOGW("smb_stream: storage identity volume unavailable rootId=%ld rc=%d ntstatus=%u",
              root_id, volume_rc, static_cast<unsigned int>(smb2_get_nterror(smb2)));
        return std::string();
    }
    ALOGI("smb_stream: storage identity ready rootId=%ld inode=%llu fsid=%u",
          root_id, static_cast<unsigned long long>(root_stat.smb2_ino), volume_stat.f_fsid);
    const std::string canonical = cfg.host + "\n" + std::to_string(cfg.port) + "\n" +
        cfg.share + "\n" + cfg.subpath + "\n" + std::to_string(volume_stat.f_fsid) +
        "\n" + std::to_string(root_stat.smb2_ino);
    Sha256State state;
    sha256_init(state);
    sha256_update(state, reinterpret_cast<const uint8_t *>(canonical.data()), canonical.size());
    uint8_t digest[32] = {};
    sha256_final(state, digest);
    char output[65] = {};
    sha256_to_hex(digest, output);
    std::fill(digest, digest + sizeof(digest), 0);
    return std::string(output);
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

static void write_copy_connect_error(int *error_code, int code) {
    if (error_code) *error_code = code;
}

/* 独立复制建连必须自行驱动异步事件循环，避免内核建连重试绕过 PDU 超时。 */
static struct smb2_context *copy_connect(
    const SmbRootConfig &cfg,
    long rootId,
    bool cancelable = false,
    long long timeout_ms = SMB_COPY_IO_STALL_TIMEOUT_MS,
    int *error_code = nullptr
) {
    write_copy_connect_error(error_code, SMB_ERROR_UNKNOWN);
    struct smb2_context *smb2 = smb2_init_context();
    if (!smb2) {
        write_copy_connect_error(error_code, SMB_ERROR_UNKNOWN);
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
    const auto map_connect_error = [smb2](int failure_rc) -> int {
        uint32_t nterror = static_cast<uint32_t>(smb2_get_nterror(smb2));
        if (static_cast<uint32_t>(failure_rc) == SMB2_STATUS_IO_TIMEOUT) {
            nterror = SMB2_STATUS_IO_TIMEOUT;
        }
        if (failure_rc == -1 && nterror == 0) return SMB_ERROR_NETWORK;
        return smb_error_from_failure(failure_rc, nterror);
    };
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
        const int code = map_connect_error(rc);
        write_copy_connect_error(error_code, code);
        set_smb_error_code(code, "copy connect failed: %s", err ? err : "unknown");
        ALOGE("smb_stream: copy connect failed rootId=%ld rc=%d err='%s'", rootId, rc, err ? err : "unknown");
        smb2_destroy_context(smb2);
        return NULL;
    }

    const long long deadline = monotonic_millis() + effective_timeout_ms;
    while (!state.completed) {
        if (cancelable && g_copy_phase.load() != COPY_PHASE_TRANSFER) {
            write_copy_connect_error(error_code, SMB_ERR_CANCELED);
            set_smb_error_code(SMB_ERR_CANCELED, "copy canceled during connection");
            smb2_destroy_context(smb2);
            return NULL;
        }
        const long long remaining = deadline - monotonic_millis();
        if (remaining <= 0) {
            write_copy_connect_error(error_code, SMB_ERROR_TIMEOUT);
            set_smb_error_code(SMB_ERROR_TIMEOUT, "copy connect timed out after seconds=%d",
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
            const int code = map_connect_error(-errno);
            write_copy_connect_error(error_code, code);
            set_smb_error_code(code, "copy connect poll failed: %s", strerror(errno));
            smb2_destroy_context(smb2);
            return NULL;
        }
        const int service_rc = smb2_service(smb2, poll_rc == 0 ? 0 : pfd.revents);
        if (service_rc < 0 && !state.completed) {
            const char *err = smb2_get_error(smb2);
            const int code = map_connect_error(service_rc);
            write_copy_connect_error(error_code, code);
            set_smb_error_code(code, "copy connect service failed: %s",
                               err ? err : "unknown");
            smb2_destroy_context(smb2);
            return NULL;
        }
    }
    if (state.status != 0) {
        const char *err = smb2_get_error(smb2);
        const int code = map_connect_error(state.status);
        write_copy_connect_error(error_code, code);
        set_smb_error_code(code, "copy connect failed: %s", err ? err : "unknown");
        ALOGE("smb_stream: copy connect failed rootId=%ld rc=%d err='%s'",
              rootId, state.status, err ? err : "unknown");
        smb2_destroy_context(smb2);
        return NULL;
    }
    write_copy_connect_error(error_code, SMB_ERROR_OK);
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
            cleanup_err = smb_copy_error_from_sync_result(nullptr, cleanup_rc);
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
        cleanup_err = smb_copy_error_from_sync_result(cleanup_ctx, cleanup_rc);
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
    int cleanup_err = smb_copy_error_from_sync_result(cleanup_ctx, cleanup_rc);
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
            const int code = smb_copy_error_from_sync_result(smb2, rc);
            set_smb_error_code(code, "sha256 stat '%s' failed: %s",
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
            const int code = smb_copy_error_from_sync_result(smb2, -1);
            set_smb_error_code(code, "sha256 open '%s' failed: %s",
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
                const int code = smb_copy_error_from_sync_result(smb2, n < 0 ? n : -EIO);
                set_smb_error_code(code, "sha256 read '%s' failed: %s",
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
            const int code = smb_copy_error_from_sync_result(smb2, close_rc);
            set_smb_error_code(code, "sha256 close '%s' failed: %s",
                               full_path.c_str(), err ? err : "unknown");
            break;
        }

        struct smb2_stat_64 after;
        rc = smb2_stat(smb2, full_path.c_str(), &after);
        if (rc != 0) {
            const char *err = smb2_get_error(smb2);
            const int code = smb_copy_error_from_sync_result(smb2, rc);
            set_smb_error_code(code, "sha256 stat after read '%s' failed: %s",
                               full_path.c_str(), err ? err : "unknown");
            break;
        }
        if (after.smb2_size != before.smb2_size ||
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
    if (!validate_mutation_path(srcPath) || !validate_mutation_path(dstPath))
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
    int source_connect_error = SMB_ERROR_UNKNOWN;
    struct smb2_context *src_ctx = copy_connect(
        srcCfg,
        srcRootId,
        true,
        SMB_COPY_IO_STALL_TIMEOUT_MS,
        &source_connect_error
    );
    if (!src_ctx) {
        const int connection_err = g_copy_phase.load() != COPY_PHASE_TRANSFER
            ? SMB_ERR_CANCELED
            : source_connect_error;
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
        int destination_connect_error = SMB_ERROR_UNKNOWN;
        dst_ctx = copy_connect(
            dstCfg,
            dstRootId,
            true,
            SMB_COPY_IO_STALL_TIMEOUT_MS,
            &destination_connect_error
        );
        if (!dst_ctx) {
            const int connection_err = g_copy_phase.load() != COPY_PHASE_TRANSFER
                ? SMB_ERR_CANCELED
                : destination_connect_error;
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
            err = smb_copy_error_from_sync_result(src_ctx, rc);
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
            err = smb_copy_error_from_sync_result(src_ctx, -1);
            set_smb_error_code(err, "copy open src '%s' failed: %s", src_smb.c_str(), emsg ? emsg : "unknown");
            break;
        }

        /* 预清理残留临时文件；无法确认删除时禁止覆盖未知残留。 */
        rc = smb2_unlink(dst_ctx, tmp_smb.c_str());
        if (rc != 0 && smb_copy_error_from_sync_result(dst_ctx, rc) != 3) {
            const char *emsg = smb2_get_error(dst_ctx);
            err = smb_copy_error_from_sync_result(dst_ctx, rc);
            set_smb_error_code(
                err,
                "copy cleanup stale tmp '%s' failed: %s",
                tmp_smb.c_str(),
                emsg ? emsg : "unknown"
            );
            break;
        }
        // 预期的临时文件不存在也会更新 libsmb2 的 NT 状态，继续操作前必须清除。
        smb2_set_error(dst_ctx, "");
        dst_fh = smb2_open(dst_ctx, tmp_smb.c_str(), O_WRONLY | O_CREAT | O_TRUNC);
        if (!dst_fh) {
            const char *emsg = smb2_get_error(dst_ctx);
            err = smb_copy_error_from_sync_result(dst_ctx, -1);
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
                err = g_copy_canceled.load()
                    ? SMB_ERR_CANCELED
                    : smb_copy_error_from_sync_result(src_ctx, n < 0 ? n : -EIO);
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
                    err = g_copy_canceled.load()
                        ? SMB_ERR_CANCELED
                        : smb_copy_error_from_sync_result(dst_ctx, w < 0 ? w : -EIO);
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
            err = smb_copy_error_from_sync_result(dst_ctx, rc);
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
                int mapped = smb_copy_error_from_sync_result(dst_ctx, rc);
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
        // 目标并发删除是允许继续的分支，不能把旧 NT 状态带到最终落位操作。
        smb2_set_error(dst_ctx, "");
        rc = smb2_rename(dst_ctx, tmp_smb.c_str(), dst_smb.c_str());
        if (rc != 0) {
            const char *rename_error = smb2_get_error(dst_ctx);
            std::string rename_error_copy = rename_error ? rename_error : "unknown";
            int mapped = smb_copy_error_from_sync_result(dst_ctx, rc);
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

/* ============ V1.8 归档独立 SMB 随机读写 ============ */

namespace {

struct ArchiveSetInfoWaitResult {
    bool finished;
    int status;
};

struct SmbArchiveHandle {
    SmbArchiveHandle(
            struct smb2_context *context,
            struct smb2fh *file,
            long root_id,
            const std::string &path)
        : smb2(context), fh(file), root_id(root_id), path(path), mutex(), rename{true, -EIO}, deletion{true, -EIO} {}

    struct smb2_context *smb2;
    struct smb2fh *fh;
    long root_id;
    std::string path;
    pthread_mutex_t mutex;
    // Queued SET_INFO callbacks can complete while closing the SMB context.
    ArchiveSetInfoWaitResult rename;
    ArchiveSetInfoWaitResult deletion;
};

struct ArchiveCreateWaitResult {
    bool queued;
    bool finished;
    uint32_t status;
    bool file_id_available;
    smb2_file_id file_id;
};

static void archive_create_callback(
        struct smb2_context *, int status, void *command_data, void *private_data) {
    ArchiveCreateWaitResult *result = static_cast<ArchiveCreateWaitResult *>(private_data);
    if (!result) return;
    result->status = static_cast<uint32_t>(status);
    result->file_id_available = result->status == SMB2_STATUS_SUCCESS && command_data;
    if (result->file_id_available) {
        const struct smb2_create_reply *reply =
            static_cast<const struct smb2_create_reply *>(command_data);
        memcpy(result->file_id, reply->file_id, SMB2_FD_SIZE);
    }
    result->finished = true;
}

static int archive_open_with_share(
        struct smb2_context *smb2,
        const char *path,
        int flags,
        struct smb2fh **fh,
        ArchiveCreateWaitResult &result) {
    if (!smb2 || !path || !fh) return SMB_ERROR_PROTOCOL;
    *fh = nullptr;
    struct smb2_create_request request = {};
    request.requested_oplock_level = SMB2_OPLOCK_LEVEL_NONE;
    request.impersonation_level = SMB2_IMPERSONATION_IMPERSONATION;
    request.desired_access = (flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) != 0 &&
        (flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) == 0
        ? SMB2_FILE_WRITE_DATA | SMB2_FILE_WRITE_EA | SMB2_FILE_WRITE_ATTRIBUTES |
            SMB2_FILE_READ_ATTRIBUTES
        : ((flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) != 0
            ? SMB2_FILE_LIST_DIRECTORY | SMB2_FILE_READ_ATTRIBUTES
            : SMB2_FILE_READ_DATA | SMB2_FILE_READ_EA | SMB2_FILE_READ_ATTRIBUTES);
#ifdef NASPLAYER_TEST_SEAMS
    if ((flags & (archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_WRITE)) ==
            (archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_WRITE) &&
            (flags & (archive::ARCHIVE_REMOTE_OPEN_DIRECTORY | archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE |
                archive::ARCHIVE_REMOTE_OPEN_TRUNCATE)) == 0) {
        request.desired_access |= SMB2_FILE_READ_DATA | SMB2_FILE_READ_EA;
    }
#endif
    if ((flags & archive::ARCHIVE_REMOTE_OPEN_DELETE) != 0)
        request.desired_access |= SMB2_DELETE;
    request.file_attributes = 0;
    request.share_access = SMB2_FILE_SHARE_READ |
        ((flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) != 0
            ? SMB2_FILE_SHARE_WRITE : 0);
    request.create_disposition =
        (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) != 0
            ? SMB2_FILE_CREATE
            : ((flags & archive::ARCHIVE_REMOTE_OPEN_TRUNCATE) != 0
                ? SMB2_FILE_OVERWRITE : SMB2_FILE_OPEN);
    request.create_options =
        (flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) != 0
            ? SMB2_FILE_DIRECTORY_FILE : SMB2_FILE_NON_DIRECTORY_FILE;
    request.name = path;

    struct smb2_pdu *pdu = smb2_cmd_create_async(
        smb2, &request, archive_create_callback, &result);
    if (!pdu) return smb_error_from_failure(-EIO, static_cast<uint32_t>(smb2_get_nterror(smb2)));
    result.queued = true;
    smb2_queue_pdu(smb2, pdu);
    const long long deadline = monotonic_millis() + SMB_OPERATION_TIMEOUT_SECONDS * 1000LL;
    while (!result.finished) {
        const long long remaining = deadline - monotonic_millis();
        if (remaining <= 0) return SMB_ERROR_TIMEOUT;
        struct pollfd poll_data = {};
        poll_data.fd = smb2_get_fd(smb2);
        poll_data.events = smb2_which_events(smb2);
        if (poll_data.fd < 0) return SMB_ERROR_NETWORK;
        const int wait_ms = remaining > 1000 ? 1000 : static_cast<int>(remaining);
        const int poll_rc = poll(&poll_data, 1, wait_ms);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            return smb_error_from_failure(-errno,
                static_cast<uint32_t>(smb2_get_nterror(smb2)));
        }
        const int service_rc = smb2_service(
            smb2, poll_rc > 0 ? poll_data.revents : 0);
        if (service_rc < 0 && !result.finished) {
            return smb_error_from_failure(service_rc,
                static_cast<uint32_t>(smb2_get_nterror(smb2)));
        }
    }
    if (result.status != SMB2_STATUS_SUCCESS) {
        return smb_error_from_failure(-EIO, result.status);
    }
    if (!result.file_id_available) return SMB_ERROR_PROTOCOL;
    *fh = smb2_fh_from_file_id(smb2, &result.file_id);
    return *fh ? SMB_ERROR_OK : SMB_ERROR_UNKNOWN;
}

static void archive_set_info_callback(
        struct smb2_context *, int status, void *, void *private_data) {
    ArchiveSetInfoWaitResult *result =
        static_cast<ArchiveSetInfoWaitResult *>(private_data);
    if (!result) return;
    result->status = status;
    result->finished = true;
}

static archive::ArchiveRemoteStatus archive_rename_handle_no_replace(
        SmbArchiveHandle *state, const std::string &destination) {
    using archive::ArchiveRemoteStatus;
    if (!state || !state->smb2 || !state->fh || destination.empty())
        return ArchiveRemoteStatus::rename_rejected(SMB_ERROR_PROTOCOL);
    smb2_file_id *file_id = smb2_get_file_id(state->fh);
    if (!file_id) return ArchiveRemoteStatus::rename_rejected(SMB_ERROR_PROTOCOL);

    SmbRootConfig cfg;
    if (!get_root_config(state->root_id, cfg))
        return ArchiveRemoteStatus::rename_rejected(SMB_ERROR_NOT_FOUND);
    const std::string full_destination = build_full_path(cfg, destination.c_str());
    std::string normalized_destination(full_destination);
    for (char &ch : normalized_destination) {
        if (ch == '/') ch = '\\';
    }
    struct smb2_file_rename_info rename_info = {};
    rename_info.replace_if_exist = 0;
    rename_info.file_name = reinterpret_cast<const uint8_t *>(normalized_destination.c_str());
    struct smb2_set_info_request request = {};
    request.info_type = SMB2_0_INFO_FILE;
    request.file_info_class = SMB2_FILE_RENAME_INFORMATION;
    memcpy(request.file_id, *file_id, SMB2_FD_SIZE);
    request.input_data = &rename_info;

    ArchiveSetInfoWaitResult &result = state->rename;
    if (!result.finished) return ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
    struct smb2_pdu *pdu = smb2_cmd_set_info_async(
        state->smb2, &request, archive_set_info_callback, &result);
    if (!pdu) return ArchiveRemoteStatus::rename_rejected(smb_error_from_failure(
        -EIO, static_cast<uint32_t>(smb2_get_nterror(state->smb2))));
    result.finished = false;
    smb2_queue_pdu(state->smb2, pdu);
    const long long deadline = monotonic_millis() + SMB_OPERATION_TIMEOUT_SECONDS * 1000LL;
    while (!result.finished) {
        const long long remaining = deadline - monotonic_millis();
        if (remaining <= 0) return ArchiveRemoteStatus(SMB_ERROR_TIMEOUT);
        struct pollfd poll_data = {};
        poll_data.fd = smb2_get_fd(state->smb2);
        poll_data.events = smb2_which_events(state->smb2);
        if (poll_data.fd < 0) return ArchiveRemoteStatus(SMB_ERROR_NETWORK);
        const int wait_ms = remaining > 1000 ? 1000 : static_cast<int>(remaining);
        const int poll_rc = poll(&poll_data, 1, wait_ms);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            return ArchiveRemoteStatus(smb_error_from_failure(
                -errno, static_cast<uint32_t>(smb2_get_nterror(state->smb2))));
        }
        const int service_rc = smb2_service(
            state->smb2, poll_rc > 0 ? poll_data.revents : 0);
        if (service_rc < 0 && !result.finished) {
            return ArchiveRemoteStatus(smb_error_from_failure(
                service_rc, static_cast<uint32_t>(smb2_get_nterror(state->smb2))));
        }
    }
    const uint32_t status = static_cast<uint32_t>(result.status);
    const int code = status == SMB2_STATUS_SUCCESS ? SMB_ERROR_OK : smb_error_from_failure(-EIO, status);
    // Only explicit SET_INFO rejections prove that this rename was not performed.
    switch (status) {
        case SMB2_STATUS_OBJECT_NAME_COLLISION:
        case SMB2_STATUS_ACCESS_DENIED:
        case SMB2_STATUS_SHARING_VIOLATION:
        case SMB2_STATUS_INVALID_PARAMETER:
        case SMB2_STATUS_OBJECT_NAME_NOT_FOUND:
        case SMB2_STATUS_OBJECT_PATH_NOT_FOUND:
            return ArchiveRemoteStatus::rename_rejected(code);
        default:
            return ArchiveRemoteStatus(code);
    }
}

static int archive_unlink_handle(SmbArchiveHandle *state) {
    if (!state || !state->smb2 || !state->fh)
        return SMB_ERROR_PROTOCOL;
    smb2_file_id *file_id = smb2_get_file_id(state->fh);
    if (!file_id) return SMB_ERROR_PROTOCOL;
    struct smb2_file_disposition_info disposition = {};
    disposition.delete_pending = 1;
    struct smb2_set_info_request request = {};
    request.info_type = SMB2_0_INFO_FILE;
    request.file_info_class = SMB2_FILE_DISPOSITION_INFORMATION;
    memcpy(request.file_id, *file_id, SMB2_FD_SIZE);
    request.input_data = &disposition;

    ArchiveSetInfoWaitResult &result = state->deletion;
    if (!result.finished) return SMB_ERROR_PROTOCOL;
    struct smb2_pdu *pdu = smb2_cmd_set_info_async(
        state->smb2, &request, archive_set_info_callback, &result);
    if (!pdu) return smb_error_from_failure(-EIO,
        static_cast<uint32_t>(smb2_get_nterror(state->smb2)));
    result.finished = false;
    smb2_queue_pdu(state->smb2, pdu);
    const long long deadline = monotonic_millis() + SMB_OPERATION_TIMEOUT_SECONDS * 1000LL;
    while (!result.finished) {
        const long long remaining = deadline - monotonic_millis();
        if (remaining <= 0) return SMB_ERROR_TIMEOUT;
        struct pollfd poll_data = {};
        poll_data.fd = smb2_get_fd(state->smb2);
        poll_data.events = smb2_which_events(state->smb2);
        if (poll_data.fd < 0) return SMB_ERROR_NETWORK;
        const int wait_ms = remaining > 1000 ? 1000 : static_cast<int>(remaining);
        const int poll_rc = poll(&poll_data, 1, wait_ms);
        if (poll_rc < 0) {
            if (errno == EINTR) continue;
            return smb_error_from_failure(-errno,
                static_cast<uint32_t>(smb2_get_nterror(state->smb2)));
        }
        const int service_rc = smb2_service(
            state->smb2, poll_rc > 0 ? poll_data.revents : 0);
        if (service_rc < 0 && !result.finished) {
            return smb_error_from_failure(service_rc,
                static_cast<uint32_t>(smb2_get_nterror(state->smb2)));
        }
    }
    return result.status == SMB2_STATUS_SUCCESS
        ? SMB_ERROR_OK
        : smb_error_from_failure(-EIO, static_cast<uint32_t>(result.status));
}

class SmbArchiveFileOps final : public archive::ArchiveRemoteFileOps {
public:
    explicit SmbArchiveFileOps(long root_id) : root_id_(root_id) {}

    ~SmbArchiveFileOps() override {}

    archive::ArchiveRemoteStatus open(
            const std::string &path,
            int flags,
            archive::ArchiveRemoteHandle *handle) override {
        if (!handle || !validate_operation_path(path.c_str()))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        *handle = archive::kArchiveRemoteInvalidHandle;
        SmbRootConfig cfg;
        if (!get_root_config(root_id_, cfg))
            return archive::ArchiveRemoteStatus(SMB_ERROR_NOT_FOUND);
        int connect_code = SMB_ERROR_UNKNOWN;
        struct smb2_context *smb2 = copy_connect(
            cfg, root_id_, false, SMB_COPY_IO_STALL_TIMEOUT_MS, &connect_code);
        if (!smb2) {
            ALOGE("smb_stream: archive open connect failed rootId=%ld code=%d",
                  root_id_, connect_code);
            return archive::ArchiveRemoteStatus(connect_code);
        }
        const std::string full_path = build_full_path(cfg, path.c_str());
        struct smb2fh *fh = nullptr;
        // Keep the callback data alive through any context teardown.
        ArchiveCreateWaitResult create = {};
        const int open_code = archive_open_with_share(
            smb2, full_path.c_str(), flags, &fh, create);
        if (open_code != SMB_ERROR_OK || !fh) {
            const bool creation_uncertain = (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) &&
                create.queued && (!create.finished || create.status == SMB2_STATUS_SUCCESS ||
                    open_code == SMB_ERROR_NETWORK || open_code == SMB_ERROR_TIMEOUT ||
                    open_code == SMB_ERROR_PROTOCOL || open_code == SMB_ERROR_UNKNOWN);
            ALOGE("smb_stream: archive open failed rootId=%ld code=%d ntstatus=%u",
                  root_id_, open_code,
                  static_cast<unsigned int>(smb2_get_nterror(smb2)));
            smb2_disconnect_share(smb2);
            smb2_destroy_context(smb2);
            return archive::ArchiveRemoteStatus(open_code, creation_uncertain);
        }
        SmbArchiveHandle *state = new SmbArchiveHandle(smb2, fh, root_id_, full_path);
        pthread_mutex_init(&state->mutex, nullptr);
        *handle = static_cast<archive::ArchiveRemoteHandle>(
            reinterpret_cast<uintptr_t>(state));
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle,
            uint8_t *buffer,
            size_t requested,
            uint64_t offset,
            size_t *actual) override {
        if (!actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        *actual = 0;
        SmbArchiveHandle *state = decode(handle);
        if (!state || requested > UINT32_MAX)
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        pthread_mutex_lock(&state->mutex);
        const int n = smb2_pread(state->smb2, state->fh, buffer,
                                 static_cast<uint32_t>(requested), offset);
        const int code = n < 0 ? map_sync_error(state->smb2, n) : SMB_ERROR_OK;
        if (code != SMB_ERROR_OK) {
            ALOGE("smb_stream: archive pread failed rootId=%ld code=%d ntstatus=%u offset=%llu requested=%zu",
                  state->root_id, code,
                  static_cast<unsigned int>(smb2_get_nterror(state->smb2)),
                  static_cast<unsigned long long>(offset), requested);
        }
        if (n > 0) *actual = static_cast<size_t>(n);
        pthread_mutex_unlock(&state->mutex);
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle,
            const uint8_t *buffer,
            size_t requested,
            uint64_t offset,
            size_t *actual) override {
        if (!actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        *actual = 0;
        SmbArchiveHandle *state = decode(handle);
        if (!state || requested > UINT32_MAX)
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        pthread_mutex_lock(&state->mutex);
        const int n = smb2_pwrite(state->smb2, state->fh, buffer,
                                  static_cast<uint32_t>(requested), offset);
        const int code = n < 0 ? map_sync_error(state->smb2, n) : SMB_ERROR_OK;
        if (code != SMB_ERROR_OK) {
            ALOGE("smb_stream: archive pwrite failed rootId=%ld code=%d ntstatus=%u offset=%llu requested=%zu",
                  state->root_id, code,
                  static_cast<unsigned int>(smb2_get_nterror(state->smb2)),
                  static_cast<unsigned long long>(offset), requested);
        }
        if (n > 0) *actual = static_cast<size_t>(n);
        pthread_mutex_unlock(&state->mutex);
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus close(
            archive::ArchiveRemoteHandle *handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        SmbArchiveHandle *state = decode(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        if (!state) return archive::ArchiveRemoteStatus();
        pthread_mutex_lock(&state->mutex);
        const int rc = smb2_close(state->smb2, state->fh);
        const int code = rc == 0 ? SMB_ERROR_OK : map_sync_error(state->smb2, rc);
        if (code != SMB_ERROR_OK) {
            ALOGE("smb_stream: archive close failed rootId=%ld code=%d ntstatus=%u",
                  state->root_id, code,
                  static_cast<unsigned int>(smb2_get_nterror(state->smb2)));
        }
        smb2_disconnect_share(state->smb2);
        smb2_destroy_context(state->smb2);
        state->fh = nullptr;
        state->smb2 = nullptr;
        pthread_mutex_unlock(&state->mutex);
        pthread_mutex_destroy(&state->mutex);
        delete state;
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus stat(
            const std::string &path,
            archive::ArchiveRemoteStat *result) override {
        if (!result || !validate_operation_path(path.c_str()))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        *result = archive::ArchiveRemoteStat();
        return with_context(path, [this](struct smb2_context *smb2,
                                          const std::string &full,
                                          archive::ArchiveRemoteStat *out) -> int {
            struct smb2_stat_64 st = {};
            const int rc = smb2_stat(smb2, full.c_str(), &st);
            if (rc != 0) return map_sync_error(smb2, rc);
            out->exists = true;
            out->type = st.smb2_type == SMB2_TYPE_DIRECTORY
                ? archive::ARCHIVE_REMOTE_DIRECTORY
                : (st.smb2_type == SMB2_TYPE_LINK
                    ? archive::ARCHIVE_REMOTE_SYMLINK
                    : (st.smb2_type == SMB2_TYPE_FILE
                        ? archive::ARCHIVE_REMOTE_REGULAR_FILE
                        : archive::ARCHIVE_REMOTE_OTHER));
            out->is_directory = out->type == archive::ARCHIVE_REMOTE_DIRECTORY;
            out->size = st.smb2_size < 0 ? 0 : static_cast<uint64_t>(st.smb2_size);
            out->identity_available = st.smb2_ino != 0;
            out->index_number = st.smb2_ino;
            const uint64_t epoch_offset = 11644473600ULL;
            if (st.smb2_mtime >= epoch_offset && st.smb2_mtime_nsec < 1000000000ULL) {
                out->mtime_available = true;
                out->mtime_ticks_since_1601 =
                    (st.smb2_mtime * 10000000ULL) + (st.smb2_mtime_nsec / 100ULL);
            }
            if (st.smb2_ctime >= epoch_offset && st.smb2_ctime_nsec < 1000000000ULL) {
                out->change_time_available = true;
                out->change_time_ticks_since_1601 =
                    (st.smb2_ctime * 10000000ULL) + (st.smb2_ctime_nsec / 100ULL);
            }
            out->storage_identity = smb_storage_identity(smb2, root_id_, full);
            return SMB_ERROR_OK;
        }, result);
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle,
            archive::ArchiveRemoteStat *result) override {
        if (!result) return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        *result = archive::ArchiveRemoteStat();
        SmbArchiveHandle *state = decode(handle);
        if (!state) return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        pthread_mutex_lock(&state->mutex);
        struct smb2_stat_64 st = {};
        const int rc = smb2_fstat(state->smb2, state->fh, &st);
        const int code = rc == 0 ? SMB_ERROR_OK : map_sync_error(state->smb2, rc);
        if (code != SMB_ERROR_OK) {
            ALOGE("smb_stream: archive stat_handle failed rootId=%ld code=%d ntstatus=%u",
                  state->root_id, code,
                  static_cast<unsigned int>(smb2_get_nterror(state->smb2)));
        }
        if (code == SMB_ERROR_OK) {
            result->exists = true;
            result->type = st.smb2_type == SMB2_TYPE_DIRECTORY
                ? archive::ARCHIVE_REMOTE_DIRECTORY
                : (st.smb2_type == SMB2_TYPE_LINK
                    ? archive::ARCHIVE_REMOTE_SYMLINK
                    : (st.smb2_type == SMB2_TYPE_FILE
                        ? archive::ARCHIVE_REMOTE_REGULAR_FILE
                        : archive::ARCHIVE_REMOTE_OTHER));
            result->is_directory = result->type == archive::ARCHIVE_REMOTE_DIRECTORY;
            result->size = st.smb2_size;
            result->identity_available = st.smb2_ino != 0;
            result->index_number = st.smb2_ino;
            const uint64_t epoch_offset = 11644473600ULL;
            if (st.smb2_mtime >= epoch_offset && st.smb2_mtime_nsec < 1000000000ULL) {
                result->mtime_available = true;
                result->mtime_ticks_since_1601 =
                    st.smb2_mtime * 10000000ULL + st.smb2_mtime_nsec / 100ULL;
            }
            if (st.smb2_ctime >= epoch_offset && st.smb2_ctime_nsec < 1000000000ULL) {
                result->change_time_available = true;
                result->change_time_ticks_since_1601 =
                    st.smb2_ctime * 10000000ULL + st.smb2_ctime_nsec / 100ULL;
            }
            result->storage_identity = smb_storage_identity(
                state->smb2, state->root_id, state->path);
        }
        pthread_mutex_unlock(&state->mutex);
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus rename_no_replace(
            const std::string &source,
            const std::string &destination) override {
        if (!validate_mutation_path(source.c_str()) ||
                !validate_mutation_path(destination.c_str()))
            return archive::ArchiveRemoteStatus::rename_rejected(SMB_ERROR_PROTOCOL);
        archive::ArchiveRemoteHandle handle = archive::kArchiveRemoteInvalidHandle;
        const archive::ArchiveRemoteStatus open_status = open(
            source, archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_DELETE,
            &handle);
        if (!open_status.ok()) return archive::ArchiveRemoteStatus::rename_rejected(open_status.code);
        archive::ArchiveRemoteStatus result = rename_handle_no_replace(handle, destination);
        const archive::ArchiveRemoteStatus close_status = close(&handle);
        if (result.ok() && !close_status.ok()) result = close_status;
        return result;
    }

    bool supports_handle_rename() const override { return true; }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle,
            const std::string &destination) override {
        if (!validate_mutation_path(destination.c_str()))
            return archive::ArchiveRemoteStatus::rename_rejected(SMB_ERROR_PROTOCOL);
        SmbArchiveHandle *state = decode(handle);
        if (!state) return archive::ArchiveRemoteStatus::rename_rejected(SMB_ERROR_PROTOCOL);
        pthread_mutex_lock(&state->mutex);
        const auto result = archive_rename_handle_no_replace(state, destination);
        pthread_mutex_unlock(&state->mutex);
        return result;
    }

    archive::ArchiveRemoteStatus unlink_handle(
            archive::ArchiveRemoteHandle handle) override {
        SmbArchiveHandle *state = decode(handle);
        if (!state) return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        pthread_mutex_lock(&state->mutex);
        const int code = archive_unlink_handle(state);
        pthread_mutex_unlock(&state->mutex);
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string &path) override {
        return mutate(path, [](struct smb2_context *smb2, const std::string &full) -> int {
            const int rc = smb2_mkdir(smb2, full.c_str());
            return rc == 0 ? SMB_ERROR_OK : map_sync_error(smb2, rc);
        });
    }

    archive::ArchiveRemoteStatus rename(
            const std::string &source,
            const std::string &destination) override {
        if (!validate_mutation_path(source.c_str()) ||
                !validate_mutation_path(destination.c_str()))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        SmbRootConfig cfg;
        if (!get_root_config(root_id_, cfg))
            return archive::ArchiveRemoteStatus(SMB_ERROR_NOT_FOUND);
        int connect_code = SMB_ERROR_UNKNOWN;
        struct smb2_context *smb2 = copy_connect(
            cfg, root_id_, false, SMB_COPY_IO_STALL_TIMEOUT_MS, &connect_code);
        if (!smb2) return archive::ArchiveRemoteStatus(connect_code);
        const int rc = smb2_rename(smb2, build_full_path(cfg, source.c_str()).c_str(),
                                   build_full_path(cfg, destination.c_str()).c_str());
        const int code = rc == 0 ? SMB_ERROR_OK : map_sync_error(smb2, rc);
        smb2_disconnect_share(smb2);
        smb2_destroy_context(smb2);
        return archive::ArchiveRemoteStatus(code);
    }

    archive::ArchiveRemoteStatus unlink(const std::string &path) override {
        return mutate(path, [](struct smb2_context *smb2, const std::string &full) -> int {
            const int rc = smb2_unlink(smb2, full.c_str());
            return rc == 0 ? SMB_ERROR_OK : map_sync_error(smb2, rc);
        });
    }

    archive::ArchiveRemoteStatus rmdir(const std::string &path) override {
        return mutate(path, [](struct smb2_context *smb2, const std::string &full) -> int {
            const int rc = smb2_rmdir(smb2, full.c_str());
            return rc == 0 ? SMB_ERROR_OK : map_sync_error(smb2, rc);
        });
    }

private:
    typedef int (*ContextOperation)(struct smb2_context *, const std::string &);

    static SmbArchiveHandle *decode(archive::ArchiveRemoteHandle handle) {
        return reinterpret_cast<SmbArchiveHandle *>(static_cast<uintptr_t>(handle));
    }

    static int map_sync_error(struct smb2_context *smb2, int rc) {
        const uint32_t nterror = smb2 ? static_cast<uint32_t>(smb2_get_nterror(smb2)) : 0;
        return smb_error_from_failure(rc, nterror);
    }

    static int map_last_error(struct smb2_context *smb2) {
        return smb2 ? map_sync_error(smb2, -EIO) : SMB_ERROR_NETWORK;
    }

    template <typename Operation>
    archive::ArchiveRemoteStatus with_context(
            const std::string &path,
            Operation operation,
            archive::ArchiveRemoteStat *out) {
        if (!validate_operation_path(path.c_str()))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        SmbRootConfig cfg;
        if (!get_root_config(root_id_, cfg))
            return archive::ArchiveRemoteStatus(SMB_ERROR_NOT_FOUND);
        int connect_code = SMB_ERROR_UNKNOWN;
        struct smb2_context *smb2 = copy_connect(
            cfg, root_id_, false, SMB_COPY_IO_STALL_TIMEOUT_MS, &connect_code);
        if (!smb2) return archive::ArchiveRemoteStatus(connect_code);
        const int code = operation(smb2, build_full_path(cfg, path.c_str()), out);
        smb2_disconnect_share(smb2);
        smb2_destroy_context(smb2);
        return archive::ArchiveRemoteStatus(code);
    }

    template <typename Operation>
    archive::ArchiveRemoteStatus mutate(const std::string &path, Operation operation) {
        if (!validate_mutation_path(path.c_str()))
            return archive::ArchiveRemoteStatus(SMB_ERROR_PROTOCOL);
        SmbRootConfig cfg;
        if (!get_root_config(root_id_, cfg))
            return archive::ArchiveRemoteStatus(SMB_ERROR_NOT_FOUND);
        int connect_code = SMB_ERROR_UNKNOWN;
        struct smb2_context *smb2 = copy_connect(
            cfg, root_id_, false, SMB_COPY_IO_STALL_TIMEOUT_MS, &connect_code);
        if (!smb2) return archive::ArchiveRemoteStatus(connect_code);
        const int code = operation(smb2, build_full_path(cfg, path.c_str()));
        smb2_disconnect_share(smb2);
        smb2_destroy_context(smb2);
        return archive::ArchiveRemoteStatus(code);
    }

    long root_id_;
};

}  // namespace

archive::ArchiveRemoteFileOps *smb_create_archive_file_ops(long rootId) {
    return new SmbArchiveFileOps(rootId);
}
