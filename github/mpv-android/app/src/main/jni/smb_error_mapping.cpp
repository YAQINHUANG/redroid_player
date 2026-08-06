#include "smb_error_mapping.h"

#include <cerrno>

#include <smb2/smb2-errors.h>

static int map_nt_error(uint32_t nterror) {
    switch (nterror) {
        case SMB2_STATUS_LOGON_FAILURE:
        case SMB2_STATUS_WRONG_PASSWORD:
        case SMB2_STATUS_WRONG_PASSWORD_CORE:
        case SMB2_STATUS_ACCOUNT_RESTRICTION:
        case SMB2_STATUS_INVALID_LOGON_HOURS:
        case SMB2_STATUS_PASSWORD_EXPIRED:
        case SMB2_STATUS_ACCOUNT_DISABLED:
        case SMB2_STATUS_INVALID_ACCOUNT_NAME:
        case SMB2_STATUS_NO_SUCH_USER:
        case SMB2_STATUS_INVALID_WORKSTATION:
        case SMB2_STATUS_LOGON_TYPE_NOT_GRANTED:
        case SMB2_STATUS_PASSWORD_MUST_CHANGE:
        case SMB2_STATUS_ILL_FORMED_PASSWORD:
        case SMB2_STATUS_PASSWORD_RESTRICTION:
        case SMB2_STATUS_LOGON_NOT_GRANTED:
        case SMB2_STATUS_NO_TRUST_LSA_SECRET:
        case SMB2_STATUS_NO_TRUST_SAM_ACCOUNT:
        case SMB2_STATUS_TRUSTED_DOMAIN_FAILURE:
        case SMB2_STATUS_TRUSTED_RELATIONSHIP_FAILURE:
        case SMB2_STATUS_TRUST_FAILURE:
        case SMB2_STATUS_ACCOUNT_EXPIRED:
        case SMB2_STATUS_NETWORK_CREDENTIAL_CONFLICT:
        case SMB2_STATUS_NOLOGON_INTERDOMAIN_TRUST_ACCOUNT:
        case SMB2_STATUS_NOLOGON_WORKSTATION_TRUST_ACCOUNT:
        case SMB2_STATUS_NOLOGON_SERVER_TRUST_ACCOUNT:
        case SMB2_STATUS_DOMAIN_TRUST_INCONSISTENT:
        case SMB2_STATUS_ACCOUNT_LOCKED_OUT:
        case SMB2_STATUS_INSUFFICIENT_LOGON_INFO:
            return SMB_ERROR_AUTH_FAILED;

        case SMB2_STATUS_ACCESS_DENIED:
        case SMB2_STATUS_NETWORK_ACCESS_DENIED:
        case SMB2_STATUS_PRIVILEGE_NOT_HELD:
            return SMB_ERROR_PERMISSION_DENIED;

        case SMB2_STATUS_NO_SUCH_FILE:
        case SMB2_STATUS_NO_SUCH_DEVICE:
        case SMB2_STATUS_BAD_NETWORK_NAME:
        case SMB2_STATUS_OBJECT_NAME_NOT_FOUND:
        case SMB2_STATUS_OBJECT_PATH_INVALID:
        case SMB2_STATUS_OBJECT_PATH_NOT_FOUND:
        case SMB2_STATUS_OBJECT_PATH_SYNTAX_BAD:
        case SMB2_STATUS_DELETE_PENDING:
        case SMB2_STATUS_NOT_FOUND:
            return SMB_ERROR_NOT_FOUND;

        case SMB2_STATUS_OBJECT_NAME_COLLISION:
            return SMB_ERROR_ALREADY_EXISTS;

        case SMB2_STATUS_DIRECTORY_NOT_EMPTY:
            return SMB_ERROR_NOT_EMPTY;

        case SMB2_STATUS_DISK_FULL:
        case SMB2_STATUS_QUOTA_EXCEEDED:
        case SMB2_STATUS_PAGEFILE_QUOTA:
            return SMB_ERROR_NO_SPACE;

        case SMB2_STATUS_SHARING_VIOLATION:
        case SMB2_STATUS_FILE_LOCK_CONFLICT:
        case SMB2_STATUS_LOCK_NOT_GRANTED:
        case SMB2_STATUS_OPLOCK_NOT_GRANTED:
            return SMB_ERROR_FILE_IN_USE;

        case SMB2_STATUS_IO_TIMEOUT:
        case SMB2_STATUS_LINK_TIMEOUT:
            return SMB_ERROR_TIMEOUT;

        case SMB2_STATUS_CONNECTION_DISCONNECTED:
        case SMB2_STATUS_CONNECTION_RESET:
        case SMB2_STATUS_CONNECTION_INVALID:
        case SMB2_STATUS_CONNECTION_ABORTED:
        case SMB2_STATUS_CONNECTION_REFUSED:
        case SMB2_STATUS_NETWORK_UNREACHABLE:
        case SMB2_STATUS_HOST_UNREACHABLE:
        case SMB2_STATUS_PROTOCOL_UNREACHABLE:
        case SMB2_STATUS_PORT_UNREACHABLE:
        case SMB2_STATUS_BAD_NETWORK_PATH:
        case SMB2_STATUS_NETWORK_BUSY:
        case SMB2_STATUS_UNEXPECTED_NETWORK_ERROR:
        case SMB2_STATUS_NETWORK_NAME_DELETED:
        case SMB2_STATUS_INVALID_NETWORK_RESPONSE:
        case SMB2_STATUS_SERVER_UNAVAILABLE:
            return SMB_ERROR_NETWORK;

        case SMB2_STATUS_NO_MEMORY:
        case SMB2_STATUS_INSUFFICIENT_RESOURCES:
        case SMB2_STATUS_INSUFF_SERVER_RESOURCES:
        case SMB2_STATUS_INTERNAL_ERROR:
            return SMB_ERROR_UNKNOWN;

        default:
            return SMB_ERROR_PROTOCOL;
    }
}

int smb_error_from_failure(int rc, uint32_t nterror) {
    if (rc == 0 && nterror == 0) {
        return SMB_ERROR_OK;
    }
    if (nterror != 0) {
        return map_nt_error(nterror);
    }

    switch (-rc) {
        case EACCES:
        case EPERM:
            return SMB_ERROR_PERMISSION_DENIED;
        case ENOENT:
            return SMB_ERROR_NOT_FOUND;
        case EEXIST:
            return SMB_ERROR_ALREADY_EXISTS;
        case ENOTEMPTY:
            return SMB_ERROR_NOT_EMPTY;
        case ENOSPC:
            return SMB_ERROR_NO_SPACE;
#ifdef EDQUOT
        case EDQUOT:
            return SMB_ERROR_NO_SPACE;
#endif
        case ETIMEDOUT:
            return SMB_ERROR_TIMEOUT;
        case ECONNREFUSED:
        case ECONNRESET:
        case ECONNABORTED:
        case ENETRESET:
        case ENETDOWN:
        case ENETUNREACH:
        case EHOSTUNREACH:
        case ENOTCONN:
        case EPIPE:
            return SMB_ERROR_NETWORK;
        case ENOMEM:
        case EBUSY:
            return SMB_ERROR_UNKNOWN;
        case ETXTBSY:
        case EDEADLK:
            return SMB_ERROR_FILE_IN_USE;
        case ECANCELED:
            return SMB_ERROR_CANCELED;
        default:
            return SMB_ERROR_PROTOCOL;
    }
}
