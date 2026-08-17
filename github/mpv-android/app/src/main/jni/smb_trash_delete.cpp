#include "smb_trash_delete.h"

SmbTrashDeleteOperation smb_trash_delete_operation(int isDirectory) {
    return isDirectory ? SMB_TRASH_DELETE_DIRECTORY : SMB_TRASH_DELETE_FILE;
}
