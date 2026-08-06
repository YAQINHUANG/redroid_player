#include "archive_transaction.h"

#include "archive_sha256.h"

#include <algorithm>
#include <limits>

namespace archive {

namespace {

bool same_expected_stat(const ArchiveRemoteStat& actual, const ArchiveRemoteStat& expected) {
    return actual.exists && actual.type == expected.type && actual.size == expected.size &&
        actual.identity_available && expected.identity_available &&
        actual.index_number == expected.index_number &&
        actual.storage_identity == expected.storage_identity &&
        actual.mtime_available == expected.mtime_available &&
        (!expected.mtime_available ||
            actual.mtime_ticks_since_1601 == expected.mtime_ticks_since_1601) &&
        actual.change_time_available == expected.change_time_available &&
        (!expected.change_time_available ||
            actual.change_time_ticks_since_1601 == expected.change_time_ticks_since_1601);
}

}  // namespace

ArchiveSingleFileTransaction::ArchiveSingleFileTransaction(
        ArchiveRemoteFileOps& ops,
        const std::string& destination_path,
        const std::string& token,
        ArchiveCommitMode mode,
        const ArchiveCancellationToken* cancellation,
        const ArchiveRemoteStat* expected_destination,
        const std::string& expected_sha256)
    : ops_(ops),
      destination_path_(destination_path),
      temp_path_(hidden_sibling_path(destination_path, token, ".tmp")),
      backup_path_(hidden_sibling_path(destination_path, token, ".bak")),
      mode_(mode),
      cancellation_(cancellation),
      handle_(kArchiveRemoteInvalidHandle),
      destination_handle_(kArchiveRemoteInvalidHandle),
      destination_existed_(false),
      bind_destination_handle_(expected_destination != nullptr),
      expected_destination_(expected_destination ? *expected_destination : ArchiveRemoteStat()),
      expected_sha256_(expected_sha256),
      token_safe_(is_safe_token(token)),
      backup_created_(false),
      bytes_written_(0),
      write_failure_code_(ARCHIVE_REMOTE_OK),
      state_(STATE_IDLE) {}

ArchiveSingleFileTransaction::~ArchiveSingleFileTransaction() {
    if (state_ == STATE_WRITING) abort(ARCHIVE_REMOTE_CANCELED);
    if (handle_ != kArchiveRemoteInvalidHandle) ops_.close(&handle_);
    if (destination_handle_ != kArchiveRemoteInvalidHandle) ops_.close(&destination_handle_);
}

std::string ArchiveSingleFileTransaction::hidden_sibling_path(
        const std::string& destination_path,
        const std::string& token,
        const char* suffix) {
    const std::string::size_type slash = destination_path.find_last_of('/');
    const std::string parent = slash == std::string::npos ? "" : destination_path.substr(0, slash + 1);
    const std::string name = slash == std::string::npos ? destination_path : destination_path.substr(slash + 1);
    return parent + "." + name + ".mpv-extract-" + token + suffix;
}

bool ArchiveSingleFileTransaction::is_safe_token(const std::string& token) {
    if (token.empty() || token.size() > 128) return false;
    for (std::string::const_iterator it = token.begin(); it != token.end(); ++it) {
        const char value = *it;
        const bool alpha = (value >= 'a' && value <= 'z') ||
            (value >= 'A' && value <= 'Z');
        const bool digit = value >= '0' && value <= '9';
        if (!alpha && !digit && value != '-' && value != '_') return false;
    }
    return true;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::begin() {
    ArchiveTransactionResult result;
    if (state_ != STATE_IDLE) return ArchiveTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (!token_safe_) return ArchiveTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (cancellation_ && cancellation_->is_canceled())
        return ArchiveTransactionResult(ARCHIVE_REMOTE_CANCELED);

    ArchiveRemoteStat destination;
    ArchiveRemoteStatus stat_status = ops_.stat(destination_path_, &destination);
    if (stat_status.ok()) {
        if (destination.type != ARCHIVE_REMOTE_REGULAR_FILE)
            return ArchiveTransactionResult(ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        if (!destination.identity_available || destination.storage_identity.empty())
            return ArchiveTransactionResult(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        if (bind_destination_handle_ &&
                !same_expected_stat(destination, expected_destination_))
            return ArchiveTransactionResult(ARCHIVE_REMOTE_REMOTE_CHANGED);
        destination_existed_ = true;
        if (mode_ == ARCHIVE_COMMIT_CREATE)
            return ArchiveTransactionResult(ARCHIVE_REMOTE_ALREADY_EXISTS);
    } else if (stat_status.code != ARCHIVE_REMOTE_NOT_FOUND) {
        return ArchiveTransactionResult(stat_status.code);
    } else if (bind_destination_handle_) {
        return ArchiveTransactionResult(ARCHIVE_REMOTE_REMOTE_CHANGED);
    }

    if (bind_destination_handle_ && destination_existed_) {
        ArchiveRemoteStatus destination_open_status = ops_.open(
            destination_path_, ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_DELETE,
            &destination_handle_);
        if (!destination_open_status.ok())
            return ArchiveTransactionResult(destination_open_status.code);
        ArchiveRemoteStat handle_stat;
        ArchiveRemoteStatus handle_stat_status = ops_.stat_handle(
            destination_handle_, &handle_stat);
        if (!handle_stat_status.ok() || !same_expected_stat(handle_stat, expected_destination_)) {
            ops_.close(&destination_handle_);
            return ArchiveTransactionResult(handle_stat_status.ok()
                ? ARCHIVE_REMOTE_REMOTE_CHANGED : handle_stat_status.code);
        }
        if (!expected_sha256_.empty()) {
            if (expected_sha256_.size() != 64 ||
                    expected_sha256_.find_first_not_of("0123456789abcdef") != std::string::npos) {
                ops_.close(&destination_handle_);
                return ArchiveTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
            }
            std::string actual_sha256;
            const ArchiveRemoteStatus sha_status = archive_sha256_handle(
                ops_, destination_handle_, handle_stat.size, &actual_sha256);
            if (!sha_status.ok()) {
                ops_.close(&destination_handle_);
                return ArchiveTransactionResult(sha_status.code);
            }
            if (actual_sha256 != expected_sha256_) {
                ops_.close(&destination_handle_);
                return ArchiveTransactionResult(ARCHIVE_REMOTE_REMOTE_CHANGED);
            }
        }
    }

    const int temp_flags = ARCHIVE_REMOTE_OPEN_WRITE | ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE |
        (bind_destination_handle_ ? ARCHIVE_REMOTE_OPEN_DELETE : 0);
    ArchiveRemoteStatus open_status = ops_.open(
        temp_path_, temp_flags, &handle_);
    if (!open_status.ok()) {
        if (destination_handle_ != kArchiveRemoteInvalidHandle)
            ops_.close(&destination_handle_);
        return ArchiveTransactionResult(open_status.code);
    }
    state_ = STATE_WRITING;
    return result;
}

ArchiveRemoteStatus ArchiveSingleFileTransaction::write(const uint8_t* bytes, size_t count) {
    if (state_ != STATE_WRITING || handle_ == kArchiveRemoteInvalidHandle)
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    if (write_failure_code_ != ARCHIVE_REMOTE_OK)
        return ArchiveRemoteStatus(write_failure_code_);
    if (!bytes && count != 0) {
        write_failure_code_ = ARCHIVE_REMOTE_PROTOCOL;
        return ArchiveRemoteStatus(write_failure_code_);
    }
    if (cancellation_ && cancellation_->is_canceled())
        write_failure_code_ = ARCHIVE_REMOTE_CANCELED;
    if (write_failure_code_ != ARCHIVE_REMOTE_OK)
        return ArchiveRemoteStatus(write_failure_code_);

    size_t completed = 0;
    while (completed < count) {
        if (cancellation_ && cancellation_->is_canceled())
            write_failure_code_ = ARCHIVE_REMOTE_CANCELED;
        if (write_failure_code_ != ARCHIVE_REMOTE_OK)
            return ArchiveRemoteStatus(write_failure_code_);
        const size_t chunk = std::min(kArchiveRemoteWriteChunkBytes, count - completed);
        if (bytes_written_ > std::numeric_limits<uint64_t>::max() - completed) {
            write_failure_code_ = ARCHIVE_REMOTE_PROTOCOL;
            return ArchiveRemoteStatus(write_failure_code_);
        }
        size_t actual = 0;
        ArchiveRemoteStatus status = ops_.write(
            handle_, bytes + completed, chunk, bytes_written_ + completed, &actual);
        if (!status.ok()) {
            write_failure_code_ = status.code;
            return status;
        }
        if (actual == 0 || actual > chunk) {
            write_failure_code_ = ARCHIVE_REMOTE_PROTOCOL;
            return ArchiveRemoteStatus(write_failure_code_);
        }
        completed += actual;
    }
    bytes_written_ += completed;
    return ArchiveRemoteStatus();
}

ArchiveTransactionResult ArchiveSingleFileTransaction::cleanup_temp(
        int result_code,
        bool close_destination_handle) {
    ArchiveTransactionResult result(result_code);
    if (handle_ != kArchiveRemoteInvalidHandle) {
        ArchiveRemoteStatus close_status = ops_.close(&handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    if (close_destination_handle && destination_handle_ != kArchiveRemoteInvalidHandle) {
        ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    ArchiveRemoteStatus unlink_status = ops_.unlink(temp_path_);
    if (!unlink_status.ok() && unlink_status.code != ARCHIVE_REMOTE_NOT_FOUND)
        result.residual_paths.push_back(temp_path_);
    state_ = STATE_ABORTED;
    return result;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::fail_after_backup(
        int result_code,
        bool backup_created) {
    const bool keep_destination_handle = backup_created && bind_destination_handle_ &&
        destination_handle_ != kArchiveRemoteInvalidHandle;
    ArchiveTransactionResult result = cleanup_temp(result_code, !keep_destination_handle);
    if (!backup_created) return result;
    ArchiveRemoteStatus rollback_status = keep_destination_handle
        ? ops_.rename_handle_no_replace(destination_handle_, destination_path_)
        : ops_.rename_no_replace(backup_path_, destination_path_);
    if (!rollback_status.ok()) {
        result.residual_paths.push_back(backup_path_);
    } else if (keep_destination_handle) {
        ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    return result;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::commit(bool keep_backup) {
    if (state_ != STATE_WRITING) return ArchiveTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (write_failure_code_ != ARCHIVE_REMOTE_OK)
        return cleanup_temp(write_failure_code_);
    if (cancellation_ && cancellation_->is_canceled())
        return cleanup_temp(ARCHIVE_REMOTE_CANCELED);

    ArchiveRemoteStat temporary;
    const ArchiveRemoteStatus temporary_status = ops_.stat_handle(handle_, &temporary);
    if (!temporary_status.ok() || !temporary.exists ||
            temporary.type != ARCHIVE_REMOTE_REGULAR_FILE ||
            !temporary.identity_available || temporary.index_number == 0 ||
            temporary.storage_identity.empty() || temporary.size != bytes_written_) {
        return cleanup_temp(temporary_status.ok()
            ? ARCHIVE_REMOTE_PROTOCOL : temporary_status.code);
    }

    /* 进入提交态后不再读取取消信号，避免打断 rename 事务。 */
    state_ = STATE_COMMITTING;
    if (bind_destination_handle_ && destination_existed_) {
        ArchiveRemoteStat current_destination;
        ArchiveRemoteStatus current_status = ops_.stat_handle(
            destination_handle_, &current_destination);
        if (!current_status.ok() || !same_expected_stat(current_destination, expected_destination_))
            return cleanup_temp(current_status.ok()
                ? ARCHIVE_REMOTE_REMOTE_CHANGED : current_status.code);
    }
    if (!bind_destination_handle_) {
        ArchiveRemoteStatus close_status = ops_.close(&handle_);
        if (!close_status.ok()) return cleanup_temp(close_status.code);
    }

    bool backup_created = false;
    if (mode_ == ARCHIVE_COMMIT_OVERWRITE && destination_existed_) {
        ArchiveRemoteStatus backup_status = bind_destination_handle_
            ? ops_.rename_handle_no_replace(destination_handle_, backup_path_)
            : ops_.rename_no_replace(destination_path_, backup_path_);
        if (!backup_status.ok()) return cleanup_temp(backup_status.code);
        backup_created = true;
    }

    ArchiveRemoteStatus commit_status = bind_destination_handle_
        ? ops_.rename_handle_no_replace(handle_, destination_path_)
        : ops_.rename_no_replace(temp_path_, destination_path_);
    if (!commit_status.ok()) return fail_after_backup(commit_status.code, backup_created);
    backup_created_ = backup_created;
    if (bind_destination_handle_) {
        ArchiveRemoteStatus close_temp_status = ops_.close(&handle_);
        if (!close_temp_status.ok()) {
            ArchiveTransactionResult result;
            result.committed = true;
            result.code = close_temp_status.code;
            if (backup_created) result.residual_paths.push_back(backup_path_);
            state_ = STATE_COMMITTED;
            return result;
        }
    }

    ArchiveTransactionResult result;
    result.committed = true;
    state_ = STATE_COMMITTED;
    if (backup_created && !keep_backup) {
        ArchiveRemoteStatus cleanup_status;
        if (bind_destination_handle_ && destination_handle_ != kArchiveRemoteInvalidHandle)
            cleanup_status = ops_.unlink_handle(destination_handle_);
        else
            cleanup_status = ops_.unlink(backup_path_);
        if (cleanup_status.ok() || cleanup_status.code == ARCHIVE_REMOTE_NOT_FOUND) {
            backup_created_ = false;
        } else {
            result.residual_paths.push_back(backup_path_);
            result.code = cleanup_status.code;
        }
        if (destination_handle_ != kArchiveRemoteInvalidHandle) {
            ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
            if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
                result.code = close_status.code;
        }
    } else if (destination_handle_ != kArchiveRemoteInvalidHandle &&
            !(backup_created && keep_backup)) {
        ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    return result;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::cleanup_backup() {
    ArchiveTransactionResult result;
    result.committed = state_ == STATE_COMMITTED;
    if (state_ != STATE_COMMITTED) return ArchiveTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (!backup_created_) return result;

    ArchiveRemoteStatus cleanup_status;
    if (destination_handle_ != kArchiveRemoteInvalidHandle)
        cleanup_status = ops_.unlink_handle(destination_handle_);
    else
        cleanup_status = ops_.unlink(backup_path_);
    if (cleanup_status.ok() || cleanup_status.code == ARCHIVE_REMOTE_NOT_FOUND) {
        backup_created_ = false;
    } else {
        result.code = cleanup_status.code;
        result.residual_paths.push_back(backup_path_);
    }
    if (destination_handle_ != kArchiveRemoteInvalidHandle) {
        ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    return result;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::abort(int reason_code) {
    if (state_ == STATE_COMMITTED) {
        ArchiveTransactionResult result;
        result.committed = true;
        return result;
    }
    if (state_ == STATE_ABORTED) return ArchiveTransactionResult(reason_code);
    return cleanup_temp(reason_code);
}

ArchiveTaskDirectoryTracker::ArchiveTaskDirectoryTracker(ArchiveRemoteFileOps& ops) : ops_(ops) {}

ArchiveRemoteStatus ArchiveTaskDirectoryTracker::ensure_directory(const std::string& path) {
    ArchiveRemoteStat stat;
    ArchiveRemoteStatus stat_status = ops_.stat(path, &stat);
    if (stat_status.ok())
        return stat.is_directory ? ArchiveRemoteStatus() : ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    if (stat_status.code != ARCHIVE_REMOTE_NOT_FOUND) return stat_status;

    ArchiveRemoteStatus mkdir_status = ops_.mkdir(path);
    if (mkdir_status.ok()) {
        created_directories_.push_back(path);
        return mkdir_status;
    }
    if (mkdir_status.code != ARCHIVE_REMOTE_ALREADY_EXISTS) return mkdir_status;

    stat_status = ops_.stat(path, &stat);
    if (stat_status.ok() && stat.is_directory) return ArchiveRemoteStatus();
    return stat_status.ok() ? ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL) : stat_status;
}

ArchiveTransactionResult ArchiveTaskDirectoryTracker::cleanup_empty_created_directories() {
    ArchiveTransactionResult result;
    for (std::vector<std::string>::reverse_iterator it = created_directories_.rbegin();
            it != created_directories_.rend(); ++it) {
        ArchiveRemoteStatus status = ops_.rmdir(*it);
        if (!status.ok() && status.code != ARCHIVE_REMOTE_NOT_FOUND) {
            result.residual_paths.push_back(*it);
            if (result.code == ARCHIVE_REMOTE_OK) result.code = status.code;
        }
    }
    created_directories_.clear();
    return result;
}

}  // namespace archive
