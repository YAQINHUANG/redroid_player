#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

/* 构造不会因文件名长度而截断的 SMB 目录条目 JSON。 */
std::string smb_build_entry_json(
        const char *name,
        bool is_directory,
        long long size,
        long long mtime,
        int wire_type = -1,
        uint64_t file_index = 0,
        bool file_index_available = false,
        bool mtime_ticks_available = false,
        uint64_t mtime_ticks = 0,
        bool change_time_ticks_available = false,
        uint64_t change_time_ticks = 0,
        const char *storage_identity = nullptr);

/* 将标准 UTF-8 解码为 JNI NewString 所需的 UTF-16 码元。 */
bool smb_utf8_to_utf16(const char *utf8, std::vector<uint16_t> &out);

/* 将 JNI UTF-16 码元编码为标准 UTF-8，供 JNI 输入桥接使用。 */
bool smb_utf16_to_utf8(
        const uint16_t *utf16,
        size_t length,
        std::string &out);
