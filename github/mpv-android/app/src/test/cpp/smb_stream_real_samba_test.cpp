#include "smb_stream.h"

#include "smb_error_mapping.h"

#include <mpv/stream_cb.h>

#include <cstdlib>
#include <cstring>
#include <iostream>

extern "C" int mpv_stream_cb_add_ro(
        mpv_handle *, const char *, void *, mpv_stream_cb_open_ro_fn) {
    return 0;
}

namespace {

void require(bool condition, const char *message) {
    if (!condition) {
        std::cerr << "HOST_FAIL smb_real_samba: " << message << std::endl;
        std::exit(1);
    }
}

void require_stat(long root_id, const char *path, int expected_error, bool expected_exists) {
    int error = SMB_ERROR_UNKNOWN;
    char *json = smb_stat(root_id, path, &error);
    if (expected_exists) {
        require(json != nullptr, "expected SMB stat success");
        require(error == SMB_ERROR_OK, "successful SMB stat must return OK");
        smb_free_string(json);
    } else {
        require(json == nullptr, "expected SMB stat failure");
        require(error == expected_error, "SMB stat returned an unexpected stable error");
    }
}

}  // namespace

int main(int argc, char **argv) {
    require(argc == 4, "usage: <host> <port> <share>");
    const char *host = argv[1];
    const int port = std::atoi(argv[2]);
    const char *share = argv[3];
    const long root_id = 301;

    smb_clear_roots();
    require(smb_add_root(root_id, host, port, "", "", share, "media") == SMB_ERROR_OK,
            "real Samba root must be accepted");

    int error = SMB_ERROR_UNKNOWN;
    char *listing = smb_list_dir(root_id, "", &error);
    require(listing != nullptr && error == SMB_ERROR_OK, "real Samba root listing must succeed");
    require(std::strstr(listing, "file.txt") != nullptr, "root listing must contain fixture file");
    smb_free_string(listing);

    require_stat(root_id, "file.txt", SMB_ERROR_UNKNOWN, true);
    const int mkdir_error = smb_mkdir(root_id, "trash");
    if (mkdir_error != SMB_ERROR_OK) {
        std::cerr << "HOST_FAIL smb_real_samba: mkdir error=" << mkdir_error
                  << " detail=" << (smb_get_last_error() ? smb_get_last_error() : "")
                  << std::endl;
        return 1;
    }

    require(smb_move_to_trash(root_id, "file.txt", "trash/op-one/file.txt") == SMB_ERROR_OK,
            "file move must use the authoritative unique trash path");
    require_stat(root_id, "file.txt", SMB_ERROR_NOT_FOUND, false);
    require_stat(root_id, "trash/op-one/file.txt", SMB_ERROR_UNKNOWN, true);

    require(smb_restore_from_trash(root_id, "trash/op-one/file.txt", "file.txt") == SMB_ERROR_OK,
            "file restore must use the authoritative original path");
    require_stat(root_id, "file.txt", SMB_ERROR_UNKNOWN, true);

    require(smb_move_to_trash(root_id, "file.txt", "trash/op-two/file.txt") == SMB_ERROR_OK,
            "second same-name file move must use a distinct trash operation");
    require(smb_purge_from_trash(root_id, "trash/op-two/file.txt", 0) == SMB_ERROR_OK,
            "file purge must use unlink semantics");
    require_stat(root_id, "trash/op-two/file.txt", SMB_ERROR_NOT_FOUND, false);

    require(smb_move_to_trash(root_id, "empty-dir", "trash/op-empty/empty-dir") == SMB_ERROR_OK,
            "empty directory move must succeed");
    require(smb_purge_from_trash(root_id, "trash/op-empty/empty-dir", 1) == SMB_ERROR_OK,
            "empty directory purge must use rmdir semantics");

    require(smb_move_to_trash(root_id, "nonempty-dir", "trash/op-nonempty/nonempty-dir") == SMB_ERROR_OK,
            "non-empty directory move must succeed");
    const int nonempty_purge_error = smb_purge_from_trash(
        root_id, "trash/op-nonempty/nonempty-dir", 1);
    std::cerr << "TRACE nonempty purge error=" << nonempty_purge_error
              << " detail=" << (smb_get_last_error() ? smb_get_last_error() : "")
              << std::endl;
    require(nonempty_purge_error == SMB_ERROR_NOT_EMPTY,
            "non-empty directory purge must reject without recursive deletion");
    int child_stat_error = SMB_ERROR_UNKNOWN;
    char *child_stat = smb_stat(
        root_id, "trash/op-nonempty/nonempty-dir/child.txt", &child_stat_error);
    std::cerr << "TRACE nonempty child exists=" << (child_stat ? 1 : 0)
              << " stat_error=" << child_stat_error << std::endl;
    require(child_stat != nullptr, "non-empty directory child must remain");
    smb_free_string(child_stat);
    require_stat(root_id, "trash/op-nonempty/nonempty-dir/child.txt", SMB_ERROR_UNKNOWN, true);

    require(smb_move_to_trash(root_id, "../outside", "trash/escape/outside") == SMB_ERROR_PROTOCOL,
            "traversal mutation must remain fail-closed");

    smb_clear_roots();
    std::cout << "HOST_PASS smb_real_samba" << std::endl;
    return 0;
}
