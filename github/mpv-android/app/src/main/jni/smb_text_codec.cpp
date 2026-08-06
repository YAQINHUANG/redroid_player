#include "smb_text_codec.h"

#include <cstdio>
#include <cstring>
#include <iomanip>
#include <sstream>

static std::string json_escape_utf8(const char *text) {
    std::string escaped;
    if (!text) return escaped;
    for (const unsigned char *p = reinterpret_cast<const unsigned char *>(text); *p; ++p) {
        switch (*p) {
            case '"': escaped += "\\\""; break;
            case '\\': escaped += "\\\\"; break;
            case '\b': escaped += "\\b"; break;
            case '\f': escaped += "\\f"; break;
            case '\n': escaped += "\\n"; break;
            case '\r': escaped += "\\r"; break;
            case '\t': escaped += "\\t"; break;
            default:
                if (*p < 0x20) {
                    std::ostringstream code;
                    code << "\\u00" << std::hex << std::setw(2) << std::setfill('0')
                         << static_cast<unsigned int>(*p);
                    escaped += code.str();
                } else {
                    escaped.push_back(static_cast<char>(*p));
                }
                break;
        }
    }
    return escaped;
}

std::string smb_build_entry_json(
        const char *name,
        bool is_directory,
        long long size,
        long long mtime,
        int wire_type,
        uint64_t file_index,
        bool file_index_available,
        bool mtime_ticks_available,
        uint64_t mtime_ticks,
        bool change_time_ticks_available,
        uint64_t change_time_ticks,
        const char *storage_identity) {
    if (wire_type < 0) wire_type = is_directory ? 2 : 1;
    std::string json = "{\"name\":\"";
    json += json_escape_utf8(name);
    json += "\",\"type\":";
    json += std::to_string(wire_type);
    json += ",\"isDirectory\":";
    json += is_directory ? "1" : "0";
    json += ",\"size\":";
    json += std::to_string(size);
    json += ",\"mtime\":";
    json += std::to_string(mtime);
    json += ",\"mtimeTicksAvailable\":";
    json += mtime_ticks_available ? "1" : "0";
    json += ",\"mtimeTicks\":";
    json += std::to_string(mtime_ticks_available ? mtime_ticks : 0);
    json += ",\"changeTimeTicksAvailable\":";
    json += change_time_ticks_available ? "1" : "0";
    json += ",\"changeTimeTicks\":";
    json += std::to_string(change_time_ticks_available ? change_time_ticks : 0);
    json += ",\"fileIdentity\":";
    if (file_index_available && file_index != 0) {
        char index[17];
        snprintf(index, sizeof(index), "%016llx",
                 static_cast<unsigned long long>(file_index));
        json += "\"";
        json += index;
        json += "\"";
    } else {
        json += "null";
    }
    json += ",\"storageIdentity\":";
    bool valid_storage_identity = storage_identity && std::strlen(storage_identity) == 64;
    if (valid_storage_identity) {
        for (const char *value = storage_identity; *value; ++value) {
            if (!((*value >= '0' && *value <= '9') ||
                    (*value >= 'a' && *value <= 'f'))) {
                valid_storage_identity = false;
                break;
            }
        }
    }
    if (valid_storage_identity) {
        json += "\"";
        json += storage_identity;
        json += "\"";
    } else {
        json += "null";
    }
    json += "}";
    return json;
}

bool smb_utf8_to_utf16(const char *utf8, std::vector<uint16_t> &out) {
    out.clear();
    if (!utf8) return false;

    const unsigned char *p = reinterpret_cast<const unsigned char *>(utf8);
    while (*p) {
        uint32_t codepoint = 0;
        size_t length = 0;
        if (*p <= 0x7f) {
            codepoint = *p;
            length = 1;
        } else if (*p >= 0xc2 && *p <= 0xdf) {
            codepoint = *p & 0x1f;
            length = 2;
        } else if (*p >= 0xe0 && *p <= 0xef) {
            codepoint = *p & 0x0f;
            length = 3;
        } else if (*p >= 0xf0 && *p <= 0xf4) {
            codepoint = *p & 0x07;
            length = 4;
        } else {
            return false;
        }

        for (size_t i = 1; i < length; ++i) {
            if ((p[i] & 0xc0) != 0x80) return false;
            codepoint = (codepoint << 6) | (p[i] & 0x3f);
        }
        if ((length == 2 && codepoint < 0x80) ||
            (length == 3 && codepoint < 0x800) ||
            (length == 4 && codepoint < 0x10000) ||
            codepoint > 0x10ffff ||
            (codepoint >= 0xd800 && codepoint <= 0xdfff)) {
            return false;
        }

        if (codepoint <= 0xffff) {
            out.push_back(static_cast<uint16_t>(codepoint));
        } else {
            codepoint -= 0x10000;
            out.push_back(static_cast<uint16_t>(0xd800 | (codepoint >> 10)));
            out.push_back(static_cast<uint16_t>(0xdc00 | (codepoint & 0x3ff)));
        }
        p += length;
    }
    return true;
}

bool smb_utf16_to_utf8(
        const uint16_t *utf16,
        size_t length,
        std::string &out) {
    out.clear();
    if (!utf16 && length != 0) return false;

    for (size_t i = 0; i < length; ++i) {
        uint32_t codepoint = utf16[i];
        if (codepoint == 0) return false;
        if (codepoint >= 0xd800 && codepoint <= 0xdbff) {
            if (i + 1 >= length) return false;
            const uint32_t trail = utf16[++i];
            if (trail < 0xdc00 || trail > 0xdfff) return false;
            codepoint = 0x10000 +
                ((codepoint - 0xd800) << 10) + (trail - 0xdc00);
        } else if (codepoint >= 0xdc00 && codepoint <= 0xdfff) {
            return false;
        }

        if (codepoint <= 0x7f) {
            out.push_back(static_cast<char>(codepoint));
        } else if (codepoint <= 0x7ff) {
            out.push_back(static_cast<char>(0xc0 | (codepoint >> 6)));
            out.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
        } else if (codepoint <= 0xffff) {
            out.push_back(static_cast<char>(0xe0 | (codepoint >> 12)));
            out.push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3f)));
            out.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
        } else if (codepoint <= 0x10ffff) {
            out.push_back(static_cast<char>(0xf0 | (codepoint >> 18)));
            out.push_back(static_cast<char>(0x80 | ((codepoint >> 12) & 0x3f)));
            out.push_back(static_cast<char>(0x80 | ((codepoint >> 6) & 0x3f)));
            out.push_back(static_cast<char>(0x80 | (codepoint & 0x3f)));
        } else {
            return false;
        }
    }
    return true;
}
