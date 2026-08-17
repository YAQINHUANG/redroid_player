#ifndef SMB_ROOT_PATH_GUARD_H
#define SMB_ROOT_PATH_GUARD_H

#include <cstddef>

enum SmbRootPathStatus {
    SMB_ROOT_PATH_VALID = 0,
    SMB_ROOT_PATH_MISSING = 1,
    SMB_ROOT_PATH_MALFORMED = 2,
};

/* 解析已解码 nassmb://smb/ 路径中的 r<rootId>/ 前缀。 */
SmbRootPathStatus smb_parse_root_path(
        const char *path, long *out_root_id, const char **out_remaining);

/* 保留 SMB 相对路径的遍历、控制字符和长度防护。 */
bool smb_is_safe_relative_path(const char *path);

/* 统一执行 Native 侧 URI 百分号解码，解码后再交给路径防护。 */
bool smb_decode_uri(char *dst, size_t dst_capacity, const char *src);

#endif
