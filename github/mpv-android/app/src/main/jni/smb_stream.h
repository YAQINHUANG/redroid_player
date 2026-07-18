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

/* 目录枚举/属性：返回 JSON 字符串（调用方负责 smb_free_string 释放），NULL 表示失败（错误码见 smb_get_last_error） */
/* list_dir JSON 格式: [{"name":"...","isDirectory":0|1,"size":N,"mtime":N}, ...] */
/* stat JSON 格式: {"name":"...","isDirectory":0|1,"size":N,"mtime":N} */
char *smb_list_dir(long rootId, const char *path);
char *smb_stat(long rootId, const char *path);
void smb_free_string(char *str);

/* B7 防护：获取当前正在播放的 SMB URI，删除前比对 */
const char *smb_get_active_play_path(void);

/* V1 文件操作：返回 0 成功，非 0 为 SmbErrorCode */
int smb_rename(long rootId, const char *oldPath, const char *newPath);
int smb_unlink(long rootId, const char *path);
int smb_rmdir(long rootId, const char *path);
int smb_mkdir(long rootId, const char *path);
int smb_move_to_trash(long rootId, const char *path, const char *trashRelPath);
int smb_restore_from_trash(long rootId, const char *trashPath, const char *origPath);
int smb_purge_from_trash(long rootId, const char *trashPath);
int smb_verify_trash(long rootId, const char *trashRelPath);

#ifdef __cplusplus
}
#endif

#endif
