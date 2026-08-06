#ifndef ARCHIVE_UTF8_H
#define ARCHIVE_UTF8_H

#include <cstddef>
#include <cstdint>
#include <string>

namespace archive {

/* 按 Unicode 码点判断路径控制字符，不能把 UTF-8 续字节当作 C1 控制符。 */
inline bool archive_utf8_component_is_safe(const std::string& value) {
    size_t index = 0;
    while (index < value.size()) {
        const unsigned char first = static_cast<unsigned char>(value[index++]);
        uint32_t code = 0;
        size_t continuation = 0;
        if (first <= 0x7f) {
            code = first;
        } else if (first >= 0xc2 && first <= 0xdf) {
            code = first & 0x1f;
            continuation = 1;
        } else if (first >= 0xe0 && first <= 0xef) {
            code = first & 0x0f;
            continuation = 2;
        } else if (first >= 0xf0 && first <= 0xf4) {
            code = first & 0x07;
            continuation = 3;
        } else {
            return false;
        }
        if (index + continuation > value.size()) return false;
        if (continuation >= 2) {
            const unsigned char second = static_cast<unsigned char>(value[index]);
            if ((first == 0xe0 && second < 0xa0) ||
                    (first == 0xed && second >= 0xa0) ||
                    (first == 0xf0 && second < 0x90) ||
                    (first == 0xf4 && second >= 0x90)) return false;
        }
        for (size_t count = 0; count < continuation; ++count) {
            const unsigned char next = static_cast<unsigned char>(value[index++]);
            if ((next & 0xc0) != 0x80) return false;
            code = (code << 6) | (next & 0x3f);
        }
        if (code == 0 || code < 0x20 || code == 0x7f ||
                (code >= 0x80 && code <= 0x9f) ||
                (code >= 0xd800 && code <= 0xdfff) || code > 0x10ffff) return false;
    }
    return true;
}

}  // namespace archive

#endif
