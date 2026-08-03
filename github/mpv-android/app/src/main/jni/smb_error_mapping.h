#pragma once

#include <stdint.h>

enum SmbNativeErrorCode {
    SMB_ERROR_OK = 0,
    SMB_ERROR_AUTH_FAILED = 1,
    SMB_ERROR_PERMISSION_DENIED = 2,
    SMB_ERROR_NOT_FOUND = 3,
    SMB_ERROR_ALREADY_EXISTS = 4,
    SMB_ERROR_NOT_EMPTY = 5,
    SMB_ERROR_TIMEOUT = 6,
    SMB_ERROR_NETWORK = 7,
    SMB_ERROR_PROTOCOL = 8,
    SMB_ERROR_TRASH_VERIFY_FAILED = 9,
    SMB_ERROR_FILE_IN_USE = 10,
    SMB_ERROR_NATIVE_UNAVAILABLE = 11,
    SMB_ERROR_CANCELED = 12,
    SMB_ERROR_UNKNOWN = 99,
};

int smb_error_from_failure(int rc, uint32_t nterror);
