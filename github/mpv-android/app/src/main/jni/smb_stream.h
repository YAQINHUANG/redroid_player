#ifndef SMB_STREAM_H
#define SMB_STREAM_H

#include <mpv/client.h>
#include <mpv/stream_cb.h>

#ifdef __cplusplus
extern "C" {
#endif

int smb_stream_register(mpv_handle *mpv);

/* P0 兼容：单全局配置（deprecated，V1 主路径走 smb_add_root） */
void smb_set_config(const char *host, int port, const char *user, const char *pass, const char *share);

int smb_test_connection(const char *host, int port, const char *user, const char *pass, const char *share);

const char *smb_get_last_error(void);

/* V1 多根管理：rootId → SmbConfig 映射表（mutex 保护） */
int smb_add_root(long rootId, const char *host, int port,
                 const char *user, const char *pass,
                 const char *share, const char *subpath);
void smb_remove_root(long rootId);
void smb_clear_roots(void);

/* 目录枚举/属性：返回 JSON 字符串（调用方负责 smb_free_string 释放）。
 * 失败时通过 error_code 输出稳定码；错误文本仍可由 smb_get_last_error 查询。 */
/* list_dir JSON 格式: [{"name":"...","isDirectory":0|1,"size":N,"mtime":N}, ...] */
/* stat JSON 格式: {"name":"...","isDirectory":0|1,"size":N,"mtime":N} */
char *smb_list_dir(long rootId, const char *path, int *error_code);
char *smb_stat(long rootId, const char *path, int *error_code);
/* 只读计算单个文件的 SHA-256；成功返回 64 位小写十六进制，调用方以 smb_free_string 释放。 */
char *smb_sha256(long rootId, const char *path);
void smb_free_string(char *str);

/* B7 防护：获取当前正在播放的 SMB URI，删除前比对 */
const char *smb_get_active_play_path(void);
/* 仅主播放器按 Activity 所有者更新；空 URI 只清除同一所有者，避免旧 Activity 误清新会话。 */
void smb_set_active_play_path(long long ownerId, const char *uri);

/* V1 文件操作：返回 0 成功，非 0 为 SmbErrorCode */
int smb_rename(long rootId, const char *oldPath, const char *newPath);
int smb_unlink(long rootId, const char *path);
int smb_rmdir(long rootId, const char *path);
int smb_mkdir(long rootId, const char *path);
/* trashPath 是回收站内的精确唯一目标路径，不是回收站目录。 */
int smb_move_to_trash(long rootId, const char *path, const char *trashPath);
int smb_restore_from_trash(long rootId, const char *trashPath, const char *origPath);
int smb_purge_from_trash(long rootId, const char *trashPath, int isDirectory);
int smb_verify_trash(long rootId, const char *trashRelPath);

/* V1.5 文件复制：分块拷贝 src→dst（同根或跨根），临时文件 + 原子改名。
 * 使用独立 SMB 连接（不占用浏览会话锁），一次返回 code/committed/residualPaths JSON。
 * 同一时刻仅允许一个拷贝在执行（Kotlin FileOperationManager 串行队列保证）。
 * overwrite：1=OVERWRITE（备份旧目标后原子替换并支持失败回滚）；0=RENAME/无冲突（直接 rename，竞态 EEXIST 返回 ALREADY_EXISTS=4） */
char *smb_copy_file_result(long srcRootId, const char *srcPath, long dstRootId, const char *dstPath, int overwrite, unsigned long long copy_token);
/* 取消指定拷贝（线程安全；令牌可在 JNI 启动前到达，且仅传输态中断连接）。 */
void smb_cancel_copy(unsigned long long copy_token);
/* 当前拷贝进度（已传输字节 / 总字节），无拷贝进行时为上次结果 */
long long smb_get_copy_progress(void);
long long smb_get_copy_total(void);

#ifdef __cplusplus
}

namespace archive {
class ArchiveRemoteFileOps;
}

/* 归档任务使用独立 SMB 连接，避免占用浏览会话并支持随机读写。 */
archive::ArchiveRemoteFileOps *smb_create_archive_file_ops(long rootId);
#endif

#ifdef NASPLAYER_HOST_TEST
extern "C" {
struct SmbHostTestSessionSnapshot {
    unsigned long long root_generation;
    unsigned long long session_generation;
    int session_exists;
    int connected;
    int has_context;
};

int smb_host_test_get_root_generation(long rootId, unsigned long long *generation);
int smb_host_test_prepare_session(long rootId);
int smb_host_test_lock_session(long rootId);
int smb_host_test_unlock_session(long rootId);
int smb_host_test_get_session_snapshot(
        long rootId, SmbHostTestSessionSnapshot *snapshot);
void smb_host_test_reset_invalidation_probe(void);
int smb_host_test_invalidation_probe_entered(void);
int smb_host_test_start_blocking_read(void);
int smb_host_test_wait_read_started(int timeout_ms);
int smb_host_test_wait_read_finished(int timeout_ms);
int smb_host_test_read_result(void);
void smb_host_test_cancel_read(void);
int smb_host_test_read_quiescent(void);
void smb_host_test_release_read(void);
int smb_host_test_fake_pread(
        struct smb2_context *, struct smb2fh *, unsigned char *,
        unsigned int, unsigned long long);
}
#endif

#endif
