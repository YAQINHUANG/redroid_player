#include "archive_volume_transaction.h"

#include "archive_utf8.h"

#include <algorithm>
#include <cstdio>

namespace archive {
namespace {

bool path_component_safe(const std::string& value) {
    if (value.empty() || value == "." || value == ".." || value.size() > 255) return false;
    if (value.find_first_of("\\:") != std::string::npos) return false;
    return archive_utf8_component_is_safe(value) && value.back() != '.' && value.back() != ' ';
}

bool same_transaction_stat(const ArchiveRemoteStat& actual, const ArchiveRemoteStat& expected) {
    return actual.exists && actual.type == ARCHIVE_REMOTE_REGULAR_FILE &&
        expected.type == ARCHIVE_REMOTE_REGULAR_FILE && actual.size == expected.size &&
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

ArchiveVolumeTransaction::ArchiveVolumeTransaction(
        ArchiveRemoteFileOps& ops,
        const std::vector<std::string>& destination_paths,
        const std::string& token,
        ArchiveCommitMode mode,
        const ArchiveCancellationToken* cancellation)
    : ops_(ops), destination_paths_(destination_paths), temporary_paths_(), backup_paths_(),
      destination_existed_(destination_paths.size(), false),
      backup_created_(destination_paths.size(), false),
      destination_stats_(destination_paths.size()),
      destination_handles_(destination_paths.size(), kArchiveRemoteInvalidHandle),
      temporary_handles_(destination_paths.size(), kArchiveRemoteInvalidHandle),
      temporary_renamed_(destination_paths.size(), false),
      mode_(mode), cancellation_(cancellation), keep_backups_(false), state_(STATE_IDLE) {
    if (is_safe_token(token)) {
        const bool numbered = destination_paths_.size() > 1;
        for (size_t index = 0; index < destination_paths_.size(); ++index) {
            temporary_paths_.push_back(sibling_path(
                destination_paths_[index], token, ".tmp.7z", index, numbered));
            backup_paths_.push_back(sibling_path(
                destination_paths_[index], token, ".bak", index, numbered));
        }
    }
}

ArchiveVolumeTransaction::~ArchiveVolumeTransaction() {
    if (state_ == STATE_PREPARED || state_ == STATE_COMMITTING)
        abort(ARCHIVE_REMOTE_CANCELED);
    if (state_ == STATE_COMMITTED) close_handles();
}

void ArchiveVolumeTransaction::close_handles() {
    for (size_t index = 0; index < destination_handles_.size(); ++index) {
        if (destination_handles_[index] != kArchiveRemoteInvalidHandle)
            ops_.close(&destination_handles_[index]);
        if (temporary_handles_[index] != kArchiveRemoteInvalidHandle)
            ops_.close(&temporary_handles_[index]);
    }
}

bool ArchiveVolumeTransaction::is_safe_path(const std::string& path) {
    if (path.empty() || path.size() > 4095 || path.front() == '\\' || path.back() == '/' ||
            path.find('\0') != std::string::npos) return false;
    size_t start = path.front() == '/' ? 1 : 0;
    if (start == path.size()) return false;
    while (start < path.size()) {
        const size_t slash = path.find('/', start);
        const std::string part = path.substr(start, slash == std::string::npos
            ? std::string::npos : slash - start);
        if (!path_component_safe(part)) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return true;
}

bool ArchiveVolumeTransaction::is_safe_token(const std::string& token) {
    if (token.empty() || token.size() > 128) return false;
    for (std::string::const_iterator it = token.begin(); it != token.end(); ++it) {
        const char value = *it;
        const bool alpha = (value >= 'a' && value <= 'z') || (value >= 'A' && value <= 'Z');
        const bool digit = value >= '0' && value <= '9';
        if (!alpha && !digit && value != '-' && value != '_') return false;
    }
    return true;
}

std::string ArchiveVolumeTransaction::sibling_path(
        const std::string& path, const std::string& token, const char* suffix,
        size_t volume_index, bool numbered) {
    const size_t slash = path.find_last_of('/');
    const std::string parent = slash == std::string::npos ? "" : path.substr(0, slash + 1);
    const std::string name = slash == std::string::npos ? path : path.substr(slash + 1);
    std::string result = parent + "." + token + suffix;
    if (numbered) {
        char volume[8];
        snprintf(volume, sizeof(volume), ".%03u", static_cast<unsigned>(volume_index + 1));
        result += volume;
    }
    if (std::string(suffix) == ".bak") {
        result = parent + "." + token + ".backup-" + name;
        if (numbered) {
            char volume[8];
            snprintf(volume, sizeof(volume), ".%03u", static_cast<unsigned>(volume_index + 1));
            result += volume;
        }
    }
    return result;
}

std::vector<size_t> ArchiveVolumeTransaction::reverse_volume_order(size_t count) {
    std::vector<size_t> order;
    order.reserve(count);
    for (size_t index = count; index > 0; --index) order.push_back(index - 1);
    return order;
}

void ArchiveVolumeTransaction::add_residual(
        ArchiveVolumeTransactionResult* result, const std::string& path) const {
    if (!result) return;
    if (std::find(result->residual_paths.begin(), result->residual_paths.end(), path) ==
            result->residual_paths.end())
        result->residual_paths.push_back(path);
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::begin() {
    ArchiveVolumeTransactionResult result;
    if (state_ != STATE_IDLE || destination_paths_.empty() ||
            destination_paths_.size() > kArchiveMaxVolumes ||
            destination_paths_.size() != temporary_paths_.size() ||
            destination_paths_.size() != backup_paths_.size())
        return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (cancellation_ && cancellation_->is_canceled()) {
        close_handles();
        return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_CANCELED);
    }
    for (size_t index = 0; index < destination_paths_.size(); ++index) {
        if (!is_safe_path(destination_paths_[index]) || !is_safe_path(temporary_paths_[index]) ||
                !is_safe_path(backup_paths_[index])) {
            close_handles();
            return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
        }
        ArchiveRemoteStat stat;
        const ArchiveRemoteStatus status = ops_.stat(destination_paths_[index], &stat);
        if (status.ok()) {
            if (stat.type != ARCHIVE_REMOTE_REGULAR_FILE) {
                close_handles();
                return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
            }
            if (!stat.identity_available || stat.storage_identity.empty()) {
                close_handles();
                return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
            }
            destination_existed_[index] = true;
            destination_stats_[index] = stat;
            if (mode_ == ARCHIVE_COMMIT_CREATE) {
                close_handles();
                return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_ALREADY_EXISTS);
            }
            const ArchiveRemoteStatus open_status = ops_.open(
                destination_paths_[index], ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_DELETE,
                &destination_handles_[index]);
            if (!open_status.ok()) {
                close_handles();
                return ArchiveVolumeTransactionResult(open_status.code);
            }
            ArchiveRemoteStat handle_stat;
            const ArchiveRemoteStatus handle_status = ops_.stat_handle(
                destination_handles_[index], &handle_stat);
            if (!handle_status.ok() || !same_transaction_stat(handle_stat, stat)) {
                close_handles();
                return ArchiveVolumeTransactionResult(handle_status.ok()
                    ? ARCHIVE_REMOTE_REMOTE_CHANGED : handle_status.code);
            }
        } else if (status.code != ARCHIVE_REMOTE_NOT_FOUND) {
            close_handles();
            return ArchiveVolumeTransactionResult(status.code);
        }
    }
    state_ = STATE_PREPARED;
    return result;
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::cleanup_temporary(int code) {
    ArchiveVolumeTransactionResult result(code);
    close_handles();
    const std::vector<size_t> order = reverse_volume_order(temporary_paths_.size());
    for (std::vector<size_t>::const_iterator it = order.begin(); it != order.end(); ++it) {
        const size_t index = *it;
        const ArchiveRemoteStatus status = ops_.unlink(temporary_paths_[index]);
        if (!status.ok() && status.code != ARCHIVE_REMOTE_NOT_FOUND)
            add_residual(&result, temporary_paths_[index]);
    }
    state_ = STATE_ABORTED;
    return result;
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::rollback_backups(int code) {
    ArchiveVolumeTransactionResult result(code);
    const std::vector<size_t> order = reverse_volume_order(destination_paths_.size());
    for (std::vector<size_t>::const_iterator it = order.begin(); it != order.end(); ++it) {
        const size_t index = *it;
        if (temporary_renamed_[index]) {
            const ArchiveRemoteStatus status = ops_.rename_handle_no_replace(
                temporary_handles_[index], temporary_paths_[index]);
            if (status.ok()) {
                temporary_renamed_[index] = false;
            } else {
                add_residual(&result, destination_paths_[index]);
                add_residual(&result, temporary_paths_[index]);
            }
        }
        if (!backup_created_[index]) continue;
        const ArchiveRemoteStatus status = ops_.rename_handle_no_replace(
            destination_handles_[index], destination_paths_[index]);
        if (status.ok()) {
            backup_created_[index] = false;
        } else {
            add_residual(&result, backup_paths_[index]);
            add_residual(&result, destination_paths_[index]);
        }
    }
    ArchiveVolumeTransactionResult temporary = cleanup_temporary(result.code);
    result.residual_paths.insert(result.residual_paths.end(),
        temporary.residual_paths.begin(), temporary.residual_paths.end());
    return result;
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::commit(
        const std::vector<std::string>& temporary_paths,
        bool keep_backups) {
    if (state_ != STATE_PREPARED || temporary_paths.empty() ||
            temporary_paths.size() > destination_paths_.size())
        return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    if (temporary_paths.size() < destination_paths_.size()) {
        for (size_t index = temporary_paths.size(); index < destination_handles_.size(); ++index) {
            if (destination_handles_[index] != kArchiveRemoteInvalidHandle)
                ops_.close(&destination_handles_[index]);
            if (temporary_handles_[index] != kArchiveRemoteInvalidHandle)
                ops_.close(&temporary_handles_[index]);
        }
        destination_paths_.resize(temporary_paths.size());
        temporary_paths_.resize(temporary_paths.size());
        backup_paths_.resize(temporary_paths.size());
        destination_existed_.resize(temporary_paths.size());
        backup_created_.resize(temporary_paths.size());
        destination_stats_.resize(temporary_paths.size());
        destination_handles_.resize(temporary_paths.size(), kArchiveRemoteInvalidHandle);
        temporary_handles_.resize(temporary_paths.size(), kArchiveRemoteInvalidHandle);
        temporary_renamed_.resize(temporary_paths.size(), false);
    }
    keep_backups_ = keep_backups;
    if (cancellation_ && cancellation_->is_canceled())
        return cleanup_temporary(ARCHIVE_REMOTE_CANCELED);
    for (size_t index = 0; index < temporary_paths.size(); ++index) {
        if (temporary_paths[index] != temporary_paths_[index] || !is_safe_path(temporary_paths[index]))
            return cleanup_temporary(ARCHIVE_REMOTE_PROTOCOL);
        ArchiveRemoteStat stat;
        const ArchiveRemoteStatus status = ops_.stat(temporary_paths[index], &stat);
        if (!status.ok()) return cleanup_temporary(status.code);
        if (!stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
                !stat.identity_available || stat.storage_identity.empty())
            return cleanup_temporary(ARCHIVE_REMOTE_PROTOCOL);
        const ArchiveRemoteStatus open_status = ops_.open(
            temporary_paths[index], ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_DELETE,
            &temporary_handles_[index]);
        if (!open_status.ok()) return cleanup_temporary(open_status.code);
        ArchiveRemoteStat handle_stat;
        const ArchiveRemoteStatus handle_status = ops_.stat_handle(
            temporary_handles_[index], &handle_stat);
        if (!handle_status.ok() || !same_transaction_stat(handle_stat, stat))
            return cleanup_temporary(handle_status.ok()
                ? ARCHIVE_REMOTE_REMOTE_CHANGED : handle_status.code);
    }
    for (size_t index = 0; index < destination_paths_.size(); ++index) {
        if (destination_existed_[index]) {
            ArchiveRemoteStat current;
            const ArchiveRemoteStatus current_status = ops_.stat_handle(
                destination_handles_[index], &current);
            if (!current_status.ok() || !same_transaction_stat(current, destination_stats_[index]))
                return cleanup_temporary(current_status.ok()
                    ? ARCHIVE_REMOTE_REMOTE_CHANGED : current_status.code);
        } else {
            ArchiveRemoteStat current;
            const ArchiveRemoteStatus current_status = ops_.stat(destination_paths_[index], &current);
            if (current_status.ok()) return cleanup_temporary(ARCHIVE_REMOTE_ALREADY_EXISTS);
            if (current_status.code != ARCHIVE_REMOTE_NOT_FOUND)
                return cleanup_temporary(current_status.code);
        }
    }
    state_ = STATE_COMMITTING;
    const std::vector<size_t> order = reverse_volume_order(destination_paths_.size());
    if (mode_ == ARCHIVE_COMMIT_OVERWRITE) {
        for (std::vector<size_t>::const_iterator it = order.begin(); it != order.end(); ++it) {
            const size_t index = *it;
            if (!destination_existed_[index]) continue;
            ArchiveRemoteStatus status = ops_.rename_handle_no_replace(
                destination_handles_[index], backup_paths_[index]);
            if (!status.ok()) return rollback_backups(status.code);
            backup_created_[index] = true;
        }
    }
    for (std::vector<size_t>::const_iterator it = order.begin(); it != order.end(); ++it) {
        const size_t index = *it;
        ArchiveRemoteStatus status = ops_.rename_handle_no_replace(
            temporary_handles_[index], destination_paths_[index]);
        if (!status.ok()) return rollback_backups(status.code);
        temporary_renamed_[index] = true;
    }
    ArchiveVolumeTransactionResult result;
    result.committed = true;
    state_ = STATE_COMMITTED;
    for (size_t index = 0; index < temporary_handles_.size(); ++index) {
        if (temporary_handles_[index] == kArchiveRemoteInvalidHandle) continue;
        const ArchiveRemoteStatus close_status = ops_.close(&temporary_handles_[index]);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    for (std::vector<size_t>::const_iterator it = order.begin(); it != order.end(); ++it) {
        const size_t index = *it;
        if (!backup_created_[index]) continue;
        if (keep_backups_) continue;
        const ArchiveRemoteStatus status = destination_handles_[index] !=
                kArchiveRemoteInvalidHandle
            ? ops_.unlink_handle(destination_handles_[index])
            : ops_.unlink(backup_paths_[index]);
        if (!status.ok() && status.code != ARCHIVE_REMOTE_NOT_FOUND) {
            result.code = status.code;
            add_residual(&result, backup_paths_[index]);
        } else {
            backup_created_[index] = false;
        }
        if (destination_handles_[index] != kArchiveRemoteInvalidHandle) {
            const ArchiveRemoteStatus close_status = ops_.close(&destination_handles_[index]);
            if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
                result.code = close_status.code;
        }
    }
    if (!keep_backups_) close_handles();
    else {
        for (size_t index = 0; index < destination_handles_.size(); ++index) {
            if (!backup_created_[index] &&
                    destination_handles_[index] != kArchiveRemoteInvalidHandle)
                ops_.close(&destination_handles_[index]);
        }
    }
    return result;
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::cleanup_backups() {
    ArchiveVolumeTransactionResult result;
    if (state_ != STATE_COMMITTED) return ArchiveVolumeTransactionResult(ARCHIVE_REMOTE_PROTOCOL);
    for (size_t index = 0; index < backup_paths_.size(); ++index) {
        if (!backup_created_[index]) continue;
        if (destination_handles_[index] == kArchiveRemoteInvalidHandle) {
            result.code = ARCHIVE_REMOTE_PROTOCOL;
            add_residual(&result, backup_paths_[index]);
            continue;
        }
        const ArchiveRemoteStatus status = ops_.unlink_handle(destination_handles_[index]);
        if (status.ok() || status.code == ARCHIVE_REMOTE_NOT_FOUND) {
            backup_created_[index] = false;
        } else {
            result.code = status.code;
            add_residual(&result, backup_paths_[index]);
        }
        const ArchiveRemoteStatus close_status = ops_.close(&destination_handles_[index]);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    return result;
}

ArchiveVolumeTransactionResult ArchiveVolumeTransaction::abort(int reason_code) {
    if (state_ == STATE_COMMITTED) {
        ArchiveVolumeTransactionResult result;
        result.committed = true;
        return result;
    }
    if (state_ == STATE_ABORTED) return ArchiveVolumeTransactionResult(reason_code);
    if (state_ == STATE_COMMITTING) return rollback_backups(reason_code);
    return cleanup_temporary(reason_code);
}

}  // namespace archive
