#pragma once

#include <cstdint>
#include <string>
#include <vector>

/* 构造不会因文件名长度而截断的 SMB 目录条目 JSON。 */
std::string smb_build_entry_json(
        const char *name,
        bool is_directory,
        long long size,
        long long mtime);

/* 将标准 UTF-8 解码为 JNI NewString 所需的 UTF-16 码元。 */
bool smb_utf8_to_utf16(const char *utf8, std::vector<uint16_t> &out);
