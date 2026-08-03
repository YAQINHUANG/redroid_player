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

static void test_invalid_utf8_is_rejected() {
    const char invalid[] = {'a', static_cast<char>(0xF0), static_cast<char>(0x28), '\0'};
    std::vector<uint16_t> utf16;
    assert(!smb_utf8_to_utf16(invalid, utf16));
}

int main() {
    test_dynamic_json_preserves_long_escaped_name();
    test_utf8_to_utf16_preserves_supplementary_plane();
    test_invalid_utf8_is_rejected();
    return 0;
}
