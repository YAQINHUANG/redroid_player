#include "smb_root_path_guard.h"

#include <cassert>
#include <string>

static void test_rooted_path_is_parsed() {
    long root_id = -1;
    const char *remaining = nullptr;
    assert(smb_parse_root_path("r7/Movies/a.mkv", &root_id, &remaining) ==
        SMB_ROOT_PATH_VALID);
    assert(root_id == 7);
    assert(std::string(remaining) == "Movies/a.mkv");
}

static void test_rootless_path_is_not_legacy_compatible() {
    long root_id = -1;
    const char *remaining = nullptr;
    assert(smb_parse_root_path("Movies/a.mkv", &root_id, &remaining) ==
        SMB_ROOT_PATH_MISSING);
    assert(root_id == -1);
    assert(std::string(remaining) == "Movies/a.mkv");
}

static void test_malformed_root_prefix_is_rejected() {
    const char *malformed[] = {"rXYZ/a.mkv", "r1", "r9223372036854775808/a.mkv"};
    for (const char *path : malformed) {
        long root_id = -1;
        const char *remaining = nullptr;
        assert(smb_parse_root_path(path, &root_id, &remaining) ==
            SMB_ROOT_PATH_MALFORMED);
    }
}

static void test_unknown_root_is_left_for_mapping_layer() {
    long root_id = -1;
    const char *remaining = nullptr;
    assert(smb_parse_root_path("r999/Movies/a.mkv", &root_id, &remaining) ==
        SMB_ROOT_PATH_VALID);
    assert(root_id == 999);
    assert(std::string(remaining) == "Movies/a.mkv");
}

static void test_traversal_guard_is_preserved() {
    assert(!smb_is_safe_relative_path("Movies/../a.mkv"));
    char decoded[128];
    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/%2e%2e/a.mkv"));
    assert(std::string(decoded) == "Movies/../a.mkv");
    assert(!smb_is_safe_relative_path(decoded));
    assert(smb_is_safe_relative_path("Movies/a.mkv"));
}

static void test_uri_decode_preserves_literal_plus() {
    char decoded[128];
    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/A+B.mkv"));
    assert(std::string(decoded) == "Movies/A+B.mkv");

    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/A%2BB%2bC.mkv"));
    assert(std::string(decoded) == "Movies/A+B+C.mkv");

    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/A%20B.mkv"));
    assert(std::string(decoded) == "Movies/A B.mkv");
}

static void test_decoded_unsafe_paths_fail_closed() {
    char decoded[128];
    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/%2E%2E/a.mkv"));
    assert(!smb_is_safe_relative_path(decoded));

    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/a%5cb.mkv"));
    assert(!smb_is_safe_relative_path(decoded));

    assert(smb_decode_uri(decoded, sizeof(decoded), "Movies/a%3ab.mkv"));
    assert(!smb_is_safe_relative_path(decoded));

    assert(!smb_decode_uri(decoded, sizeof(decoded), "Movies/a%00b.mkv"));

    char too_small[4];
    assert(!smb_decode_uri(too_small, sizeof(too_small), "abcd"));
}

int main() {
    test_rooted_path_is_parsed();
    test_rootless_path_is_not_legacy_compatible();
    test_malformed_root_prefix_is_rejected();
    test_unknown_root_is_left_for_mapping_layer();
    test_traversal_guard_is_preserved();
    test_uri_decode_preserves_literal_plus();
    test_decoded_unsafe_paths_fail_closed();
    return 0;
}
