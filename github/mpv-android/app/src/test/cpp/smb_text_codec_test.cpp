#include "smb_text_codec.h"

#include <cassert>
#include <cstdint>
#include <string>
#include <vector>

static void test_dynamic_json_preserves_long_escaped_name() {
    const std::string name = std::string(255, '"');
    const std::string json = smb_build_entry_json(name.c_str(), true, 42, 7);

    assert(json.size() > 512);
    assert(json.find("\\\"") != std::string::npos);
    assert(json.find("\"isDirectory\":1") != std::string::npos);
}

static void test_utf8_to_utf16_preserves_supplementary_plane() {
    const std::string text = u8"电影🎬.mkv";
    std::vector<uint16_t> utf16;

    assert(smb_utf8_to_utf16(text.c_str(), utf16));
    assert(utf16.size() == 8);
    assert(utf16[2] >= 0xD800 && utf16[2] <= 0xDBFF);
    assert(utf16[3] >= 0xDC00 && utf16[3] <= 0xDFFF);
}

static void test_utf16_to_utf8_preserves_supplementary_plane() {
    const std::vector<uint16_t> utf16 = {
        0x7535, 0x5F71, 0xD83C, 0xDFAC, 0x002E, 0x006D, 0x006B, 0x0076
    };
    std::string utf8;

    assert(smb_utf16_to_utf8(utf16.data(), utf16.size(), utf8));
    assert(utf8 == u8"电影🎬.mkv");
}

static void test_utf16_to_utf8_rejects_embedded_nul() {
    const std::vector<uint16_t> utf16 = {
        0x0073, 0x0061, 0x0066, 0x0065, 0x0000, 0x0078
    };
    std::string utf8;

    assert(!smb_utf16_to_utf8(utf16.data(), utf16.size(), utf8));
}

static void test_invalid_utf8_is_rejected() {
    const char invalid[] = {'a', static_cast<char>(0xF0), static_cast<char>(0x28), '\0'};
    std::vector<uint16_t> utf16;
    assert(!smb_utf8_to_utf16(invalid, utf16));
}

int main() {
    test_dynamic_json_preserves_long_escaped_name();
    test_utf8_to_utf16_preserves_supplementary_plane();
    test_utf16_to_utf8_preserves_supplementary_plane();
    test_utf16_to_utf8_rejects_embedded_nul();
    test_invalid_utf8_is_rejected();
    return 0;
}
