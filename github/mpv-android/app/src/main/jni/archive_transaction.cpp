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

std::string directory_key(const std::string& path) {
    const size_t first = path.find_first_not_of('/');
    return first == std::string::npos ? "/" : path.substr(first);
}

bool same_directory_identity(const ArchiveRemoteStat& actual, const ArchiveRemoteStat& expected) {
    return actual.exists && actual.type == ARCHIVE_REMOTE_DIRECTORY && actual.is_directory &&
        actual.identity_available && expected.identity_available && actual.index_number != 0 &&
        actual.index_number == expected.index_number && actual.storage_identity == expected.storage_identity;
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
        ARCHIVE_REMOTE_OPEN_DELETE;
    ArchiveRemoteStatus open_status = ops_.open(
        temp_path_, temp_flags, &handle_);
    if (!open_status.ok() || handle_ == kArchiveRemoteInvalidHandle) {
        if (destination_handle_ != kArchiveRemoteInvalidHandle)
            ops_.close(&destination_handle_);
        result.code = open_status.ok() ? ARCHIVE_REMOTE_PROTOCOL : open_status.code;
        if (open_status.creation_uncertain || open_status.ok()) {
            result.residual_paths.push_back(temp_path_);
            state_ = STATE_ABORTED;
        }
        return result;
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
        bool close_destination_handle,
        bool temp_may_be_published) {
    ArchiveTransactionResult result(result_code);
    bool removed = false;
    if (handle_ != kArchiveRemoteInvalidHandle) {
        // Exclusive creation binds ownership to this handle for its lifetime.
        const bool marked = !temp_may_be_published && ops_.unlink_handle(handle_).ok();
        const ArchiveRemoteStatus close_status = ops_.close(&handle_);
        removed = marked && close_status.ok();
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    if (!removed) result.residual_paths.push_back(temp_path_);
    if (close_destination_handle && destination_handle_ != kArchiveRemoteInvalidHandle) {
        ArchiveRemoteStatus close_status = ops_.close(&destination_handle_);
        if (!close_status.ok() && result.code == ARCHIVE_REMOTE_OK)
            result.code = close_status.code;
    }
    state_ = STATE_ABORTED;
    return result;
}

ArchiveTransactionResult ArchiveSingleFileTransaction::fail_after_backup(
        ArchiveRemoteStatus publication,
        bool backup_created) {
    const bool keep_destination_handle = backup_created && bind_destination_handle_ &&
        destination_handle_ != kArchiveRemoteInvalidHandle;
    // A failed final rename may have reached the server despite the error.
    ArchiveTransactionResult result = cleanup_temp(
        publication.code, !keep_destination_handle, !publication.rename_unperformed);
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
    if (bind_destination_handle_ && temporary.storage_identity != expected_destination_.storage_identity)
        return cleanup_temp(ARCHIVE_REMOTE_REMOTE_CHANGED);

    /* 进入提交态后不再读取取消信号，避免打断 rename 事务。 */
    state_ = STATE_COMMITTING;
    if (bind_destination_handle_ && destination_existed_) {
        ArchiveRemoteStat current_destination;
        ArchiveRemoteStatus current_status = ops_.stat_handle(
            destination_handle_, &current_destination);
        if (!current_status.ok() || !same_expected_stat(current_destination, expected_destination_))
            return cleanup_temp(current_status.ok()
                ? ARCHIVE_REMOTE_REMOTE_CHANGED : current_status.code);
        // 旧句柄仍有效时，路径也可能已换成另一个对象；搬备份前必须核对授权目标。
        ArchiveRemoteStat path_destination;
        const ArchiveRemoteStatus path_status = ops_.stat(destination_path_, &path_destination);
        if (!path_status.ok() || !same_expected_stat(path_destination, expected_destination_))
            return cleanup_temp(path_status.code == ARCHIVE_REMOTE_NOT_FOUND || path_status.ok()
                ? ARCHIVE_REMOTE_REMOTE_CHANGED : path_status.code);
    }
    const bool use_temp_handle = bind_destination_handle_ || ops_.supports_handle_rename();
    if (!use_temp_handle) {
        ArchiveRemoteStatus close_status = ops_.close(&handle_);
        if (!close_status.ok()) return cleanup_temp(close_status.code);
    }

    bool backup_created = false;
    if (mode_ == ARCHIVE_COMMIT_OVERWRITE && destination_existed_) {
        ArchiveRemoteStatus backup_status = bind_destination_handle_
            ? ops_.rename_handle_no_replace(destination_handle_, backup_path_)
            : ops_.rename_no_replace(destination_path_, backup_path_);
        if (!backup_status.ok()) {
            ArchiveTransactionResult result = cleanup_temp(backup_status.code);
            if (!backup_status.rename_unperformed) {
                // The original may still be at either path. Neither is safe to mutate here.
                result.residual_paths.push_back(destination_path_);
                result.residual_paths.push_back(backup_path_);
            }
            return result;
        }
        backup_created = true;
    }

    ArchiveRemoteStatus commit_status = use_temp_handle
        ? ops_.rename_handle_no_replace(handle_, destination_path_)
        : ops_.rename_no_replace(temp_path_, destination_path_);
    if (!commit_status.ok()) return fail_after_backup(commit_status, backup_created);
    backup_created_ = backup_created;
    if (use_temp_handle) {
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
    if (state_ == STATE_WRITING || state_ == STATE_COMMITTING) return cleanup_temp(reason_code);
    state_ = STATE_ABORTED;
    return ArchiveTransactionResult(reason_code);
}

ArchiveTaskDirectoryTracker::ArchiveTaskDirectoryTracker(ArchiveRemoteFileOps& ops,
        const ArchivePathSnapshot& root, const std::vector<ArchivePathSnapshot>& parents)
    : ops_(ops), expectations_(), guards_(), created_identities_(), created_directories_() {
    expectations_["/"] = root;
    for (const ArchivePathSnapshot& parent : parents) expectations_[directory_key(parent.path)] = parent;
}

ArchiveRemoteStatus ArchiveTaskDirectoryTracker::hold_directory(
        const std::string& path, const ArchiveRemoteStat& expected) {
    SmbDirectoryGuardExpectation identity;
    identity.index_available = true;
    identity.index_number = expected.index_number;
    identity.storage_identity = expected.storage_identity;
    std::shared_ptr<SmbDirectoryHandleGuard> guard(new SmbDirectoryHandleGuard(ops_));
    const SmbDirectoryHandleGuardResult acquired = guard->acquire("/", path, identity, false);
    if (acquired.code != ARCHIVE_REMOTE_OK) return ArchiveRemoteStatus(acquired.code);
    // acquire("/", path) 的首 handle 是配置根，其余 handle 与每级相对前缀对应。
    const std::vector<ArchiveRemoteHandle>& handles = guard->handles();
    std::vector<std::string> prefixes(1, "/");
    const std::string key = directory_key(path);
    if (key != "/") {
        size_t slash = key.find('/');
        while (slash != std::string::npos) {
            prefixes.push_back(key.substr(0, slash));
            slash = key.find('/', slash + 1);
        }
        prefixes.push_back(key);
    }
    if (handles.size() != prefixes.size()) return ArchiveRemoteStatus(ARCHIVE_EXTRACT_INVALID_REQUEST);
    std::map<std::string, DirectoryBinding> bindings;
    for (size_t index = 0; index < prefixes.size(); ++index) {
        const auto frozen = expectations_.find(prefixes[index]);
        const auto created = created_identities_.find(prefixes[index]);
        const ArchiveRemoteStat* wanted = created != created_identities_.end() ? &created->second :
            frozen != expectations_.end() && frozen->second.presence == ARCHIVE_PATH_PRESENT
                ? &frozen->second.stat : nullptr;
        if (!wanted) return ArchiveRemoteStatus(ARCHIVE_EXTRACT_INVALID_REQUEST);
        ArchiveRemoteStat actual;
        const ArchiveRemoteStatus status = ops_.stat_handle(handles[index], &actual);
        if (!status.ok()) return status;
        if (!same_directory_identity(actual, *wanted)) return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
        bindings[prefixes[index]] = DirectoryBinding{guard, handles[index]};
    }
    // 新链全部取得并验证后才替换绑定；旧链的最后一个引用消失前，新链已持续持有所有前缀。
    for (const auto& binding : bindings) guards_[binding.first] = binding.second;
    return ArchiveRemoteStatus();
}

ArchiveRemoteStatus ArchiveTaskDirectoryTracker::validate_before_write() {
    std::vector<std::string> present_paths;
    for (const auto& expected : expectations_) {
        ArchiveRemoteStat actual;
        const ArchiveRemoteStatus status = ops_.stat(expected.first, &actual);
        if (expected.second.presence == ARCHIVE_PATH_ABSENT) {
            if (status.ok()) return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
            if (status.code != ARCHIVE_REMOTE_NOT_FOUND) return status;
        } else if (expected.second.presence == ARCHIVE_PATH_PRESENT) {
            if (!status.ok()) return status.code == ARCHIVE_REMOTE_NOT_FOUND
                ? ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED) : status;
            if (!same_directory_identity(actual, expected.second.stat))
                return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
            present_paths.push_back(expected.first);
        } else {
            return ArchiveRemoteStatus(ARCHIVE_EXTRACT_INVALID_REQUEST);
        }
    }
    // 从最深路径取得整条链，祖先直接复用准确前缀 handle，避免逐级重复打开同一条链。
    std::sort(present_paths.begin(), present_paths.end(), [](const std::string& left, const std::string& right) {
        const size_t left_depth = left == "/" ? 0 : 1 + std::count(left.begin(), left.end(), '/');
        const size_t right_depth = right == "/" ? 0 : 1 + std::count(right.begin(), right.end(), '/');
        return left_depth != right_depth ? left_depth > right_depth : left < right;
    });
    for (const std::string& path : present_paths) {
        if (guards_.find(path) != guards_.end()) continue;
        const ArchiveRemoteStatus held = hold_directory(path, expectations_.at(path).stat);
        if (!held.ok()) return held;
    }
    return ArchiveRemoteStatus();
}

ArchiveRemoteStatus ArchiveTaskDirectoryTracker::ensure_directory(const std::string& path) {
    const std::string key = directory_key(path);
    if (guards_.find(key) != guards_.end()) return ArchiveRemoteStatus();
    const auto expected = expectations_.find(key);
    if (expected == expectations_.end() || expected->second.presence != ARCHIVE_PATH_ABSENT)
        return ArchiveRemoteStatus(ARCHIVE_EXTRACT_INVALID_REQUEST);
    const size_t slash = key.find_last_of('/');
    const std::string parent = slash == std::string::npos ? "/" : key.substr(0, slash);
    if (guards_.find(parent) == guards_.end()) {
        const ArchiveRemoteStatus parent_status = ensure_directory(parent);
        if (!parent_status.ok()) return parent_status;
    }
    ArchiveRemoteStat stat;
    ArchiveRemoteStatus stat_status = ops_.stat(key, &stat);
    if (stat_status.ok()) return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
    if (stat_status.code != ARCHIVE_REMOTE_NOT_FOUND) return stat_status;

    const ArchiveRemoteStatus mkdir_status = ops_.mkdir(key);
    if (!mkdir_status.ok()) return mkdir_status.code == ARCHIVE_REMOTE_ALREADY_EXISTS
        ? ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED) : mkdir_status;
    // mkdir 已产生副作用，即使随后身份查询或 guard 失败也必须保留残留账本。
    created_directories_.push_back(key);
    stat_status = ops_.stat(key, &stat);
    if (!stat_status.ok()) return stat_status;
    if (!stat.exists || stat.type != ARCHIVE_REMOTE_DIRECTORY || !stat.identity_available ||
            stat.index_number == 0 || stat.storage_identity != expectations_.at("/").stat.storage_identity)
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
    created_identities_[key] = stat;
    return hold_directory(key, stat);
}

ArchiveTransactionResult ArchiveTaskDirectoryTracker::cleanup_empty_created_directories() {
    ArchiveTransactionResult result;
    for (std::vector<std::string>::reverse_iterator it = created_directories_.rbegin();
            it != created_directories_.rend(); ++it) {
        const auto identity = created_identities_.find(*it);
        const auto guard = guards_.find(*it);
        ArchiveRemoteStat actual;
        ArchiveRemoteStatus status(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        if (identity != created_identities_.end() && guard != guards_.end()) {
            status = ops_.stat(*it, &actual);
            if (status.ok()) {
                ArchiveRemoteStat held;
                status = ops_.stat_handle(guard->second.handle, &held);
                if (status.ok()) {
                    status = same_directory_identity(actual, identity->second) &&
                        same_directory_identity(held, identity->second)
                        ? ops_.rmdir(*it) : ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
                }
            }
        }
        if (!status.ok() && status.code != ARCHIVE_REMOTE_NOT_FOUND) {
            result.residual_paths.push_back(*it);
            if (result.code == ARCHIVE_REMOTE_OK) result.code = status.code;
        }
    }
    created_directories_.clear();
    return result;
}

}  // namespace archive
