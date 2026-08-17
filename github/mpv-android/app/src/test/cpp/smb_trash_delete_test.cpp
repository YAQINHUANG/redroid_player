#include "smb_trash_delete.h"

#include <cassert>

int main() {
    assert(smb_trash_delete_operation(0) == SMB_TRASH_DELETE_FILE);
    assert(smb_trash_delete_operation(1) == SMB_TRASH_DELETE_DIRECTORY);
    assert(smb_trash_delete_operation(2) == SMB_TRASH_DELETE_DIRECTORY);
    return 0;
}
