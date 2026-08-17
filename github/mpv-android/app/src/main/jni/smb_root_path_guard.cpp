#include "smb_root_path_guard.h"

#include "archive_utf8.h"

#include <cctype>
#include <climits>
#include <cstring>
#include <string>

SmbRootPathStatus smb_parse_root_path(
        const char *path, long *out_root_id, const char **out_remaining) {
    if (!path || !out_root_id || !out_remaining) return SMB_ROOT_PATH_MALFORMED;

    *out_root_id = -1;
    *out_remaining = path;
    if (path[0] != 'r') return SMB_ROOT_PATH_MISSING;

    const char *cursor = path + 1;
    if (!std::isdigit(static_cast<unsigned char>(*cursor))) {
        return SMB_ROOT_PATH_MALFORMED;
    }

    long root_id = 0;
    for (; std::isdigit(static_cast<unsigned char>(*cursor)); ++cursor) {
        const long digit = *cursor - '0';
        if (root_id > (LONG_MAX - digit) / 10) {
            return SMB_ROOT_PATH_MALFORMED;
        }
        root_id = root_id * 10 + digit;
    }
    if (*cursor != '/') return SMB_ROOT_PATH_MALFORMED;

    *out_root_id = root_id;
    *out_remaining = cursor + 1;
    return SMB_ROOT_PATH_VALID;
}

bool smb_is_safe_relative_path(const char *path) {
    if (!path || strnlen(path, 4096) >= 4096) return false;
    const size_t path_length = strlen(path);
    if (path_length == 0 || (path_length == 1 && path[0] == '/')) return true;

    const char *segment = path + (path[0] == '/' ? 1 : 0);
    const char *cursor = segment;
    for (;; ++cursor) {
        const unsigned char value = static_cast<unsigned char>(*cursor);
        (void)value;
        if (*cursor == '\\' || *cursor == ':') return false;
        if (*cursor == '\0' || *cursor == '/') {
            const size_t length = static_cast<size_t>(cursor - segment);
            if (length == 0 || length > 255 || segment[length - 1] == '.' ||
                    segment[length - 1] == ' ') {
                return false;
            }
            if (!archive::archive_utf8_component_is_safe(std::string(segment, length))) {
                return false;
            }
            if ((length == 1 && segment[0] == '.') ||
                    (length == 2 && segment[0] == '.' && segment[1] == '.')) {
                return false;
            }
            if (*cursor == '\0') return true;
            segment = cursor + 1;
        }
    }
}

bool smb_decode_uri(char *dst, size_t dst_capacity, const char *src) {
    if (!dst || dst_capacity == 0 || !src) return false;

    char *out = dst;
    size_t remaining = dst_capacity - 1;
    while (*src) {
        if (remaining == 0) {
            *out = '\0';
            return false;
        }
        if (*src == '%' && src[1] && src[2] && std::isxdigit(static_cast<unsigned char>(src[1])) &&
                std::isxdigit(static_cast<unsigned char>(src[2]))) {
            char a = src[1];
            char b = src[2];
            if (a >= 'a') a -= 'a' - 'A';
            if (a >= 'A') a -= 'A' - 10;
            else a -= '0';
            if (b >= 'a') b -= 'a' - 'A';
            if (b >= 'A') b -= 'A' - 10;
            else b -= '0';
            const char decoded = static_cast<char>(16 * a + b);
            if (decoded == '\0') {
                *out = '\0';
                return false;
            }
            *out++ = decoded;
            src += 3;
        } else if (*src == '+') {
            *out++ = ' ';
            ++src;
        } else {
            *out++ = *src++;
        }
        --remaining;
    }
    *out = '\0';
    return true;
}
