#include "smb_error_mapping.h"

#include <cassert>
#include <cerrno>

#include <smb2/smb2-errors.h>

static void test_nt_status_precedes_errno() {
    assert(smb_error_from_failure(-EACCES, SMB2_STATUS_LOGON_FAILURE) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(-EACCES, SMB2_STATUS_ACCESS_DENIED) == SMB_ERROR_PERMISSION_DENIED);
    assert(smb_error_from_failure(-EIO, SMB2_STATUS_OBJECT_NAME_NOT_FOUND) == SMB_ERROR_NOT_FOUND);
}

static void test_nt_status_categories() {
    assert(smb_error_from_failure(0, SMB2_STATUS_ACCOUNT_LOCKED_OUT) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(0, SMB2_STATUS_ACCOUNT_EXPIRED) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(0, SMB2_STATUS_PASSWORD_RESTRICTION) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(0, SMB2_STATUS_LOGON_NOT_GRANTED) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(0, SMB2_STATUS_TRUST_FAILURE) == SMB_ERROR_AUTH_FAILED);
    assert(smb_error_from_failure(0, SMB2_STATUS_IO_TIMEOUT) == SMB_ERROR_TIMEOUT);
    assert(smb_error_from_failure(0, SMB2_STATUS_CONNECTION_RESET) == SMB_ERROR_NETWORK);
    assert(smb_error_from_failure(0, SMB2_STATUS_HOST_UNREACHABLE) == SMB_ERROR_NETWORK);
    assert(smb_error_from_failure(0, SMB2_STATUS_SHARING_VIOLATION) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(0, SMB2_STATUS_FILE_LOCK_CONFLICT) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(0, SMB2_STATUS_LOCK_NOT_GRANTED) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(0, SMB2_STATUS_OPLOCK_NOT_GRANTED) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(0, 0xC0000001) == SMB_ERROR_PROTOCOL);
    assert(smb_error_from_failure(0, SMB2_STATUS_NO_MEMORY) == SMB_ERROR_UNKNOWN);
}

static void test_errno_categories() {
    assert(smb_error_from_failure(-ENOENT, 0) == SMB_ERROR_NOT_FOUND);
    assert(smb_error_from_failure(-ETIMEDOUT, 0) == SMB_ERROR_TIMEOUT);
    assert(smb_error_from_failure(-ECONNREFUSED, 0) == SMB_ERROR_NETWORK);
    assert(smb_error_from_failure(-EPERM, 0) == SMB_ERROR_PERMISSION_DENIED);
    assert(smb_error_from_failure(-ENOMEM, 0) == SMB_ERROR_UNKNOWN);
    assert(smb_error_from_failure(-ETXTBSY, 0) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(-EDEADLK, 0) == SMB_ERROR_FILE_IN_USE);
    assert(smb_error_from_failure(-EIO, 0) == SMB_ERROR_PROTOCOL);
}

int main() {
    test_nt_status_precedes_errno();
    test_nt_status_categories();
    test_errno_categories();
    return 0;
}
