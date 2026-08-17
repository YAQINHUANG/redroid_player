#ifndef SMB_TRASH_DELETE_H
#define SMB_TRASH_DELETE_H

enum SmbTrashDeleteOperation {
    SMB_TRASH_DELETE_FILE = 0,
    SMB_TRASH_DELETE_DIRECTORY = 1
};

SmbTrashDeleteOperation smb_trash_delete_operation(int isDirectory);

#endif
