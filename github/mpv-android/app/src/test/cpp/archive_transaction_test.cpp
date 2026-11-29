#include "archive_transaction.h"

#include <cassert>
#include <cstdint>
#include <map>
#include <set>
#include <string>
#include <vector>

namespace {

class FakeArchiveRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct FileObject {
        std::vector<uint8_t> bytes;
        archive::ArchiveRemoteStat stat;
    };
    std::map<std::string, uint64_t> file_paths;
    std::map<uint64_t, FileObject> objects;
    std::set<std::string> directories;
    std::map<std::string, uint64_t> directory_paths;
    std::map<archive::ArchiveRemoteHandle, uint64_t> handles;
    std::map<archive::ArchiveRemoteHandle, int> handle_flags;
    std::vector<bool> rmdir_self_guard_held;
    std::vector<bool> rmdir_parent_guard_held;
    uint64_t next_object_id = 1;
    archive::ArchiveRemoteHandle next_handle = 1;
    std::map<std::string, int> stat_errors;
    std::map<std::string, archive::ArchiveRemoteStatus> rename_errors;
    std::map<std::string, int> unlink_errors;
    std::map<std::string, int> rmdir_errors;
    std::vector<std::string> rename_history;
    std::vector<archive::ArchiveRemoteHandle> unlink_handle_history;
    bool supports_handle_delete = true;
    bool create_without_handle = false;
    int create_code = archive::ARCHIVE_REMOTE_OK;
    int write_error = archive::ARCHIVE_REMOTE_OK;
    size_t max_write = static_cast<size_t>(-1);
    uint64_t last_write_offset = 0;
    bool sparse_write = false;
    bool cancel_during_commit = false;
    archive::ArchiveCancellationToken* cancellation = nullptr;

    void put_file(const std::string& path, const std::vector<uint8_t>& bytes) {
        const uint64_t object_id = next_object_id++;
        FileObject object;
        object.bytes = bytes;
        object.stat.exists = true;
        object.stat.type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        object.stat.size = bytes.size();
        object.stat.identity_available = true;
        object.stat.index_number = object_id;
        object.stat.storage_identity = std::string(64, 'a');
        objects[object_id] = object;
        file_paths[path] = object_id;
    }

    static std::string directory_path(const std::string& path) {
        const auto first = path.find_first_not_of('/');
        return first == std::string::npos ? "/" : path.substr(first);
    }

    void put_directory(const std::string& path) {
        const std::string normalized = directory_path(path);
        const uint64_t object_id = next_object_id++;
        FileObject object;
        object.stat.exists = true;
        object.stat.is_directory = true;
        object.stat.type = archive::ARCHIVE_REMOTE_DIRECTORY;
        object.stat.identity_available = true;
        object.stat.index_number = object_id;
        object.stat.storage_identity = std::string(64, 'a');
        objects[object_id] = object;
        directory_paths[normalized] = object_id;
        directories.insert(normalized);
    }

    bool directory_guard_is_held(const std::string& path) const {
        const auto directory = directory_paths.find(directory_path(path));
        if (directory == directory_paths.end()) return false;
        for (const auto& handle : handles) if (handle.second == directory->second &&
                (handle_flags.at(handle.first) & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY)) return true;
        return false;
    }

    void move_file_for_test(const std::string& source, const std::string& destination) {
        assert(file_paths.count(source) == 1 && file_paths.count(destination) == 0);
        file_paths[destination] = file_paths.at(source);
        file_paths.erase(source);
    }

    bool has_file(const std::string& path) const { return file_paths.count(path) == 1; }
    size_t file_count() const { return file_paths.size(); }
    const std::vector<uint8_t>& file(const std::string& path) const {
        return objects.at(file_paths.at(path)).bytes;
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path,
            int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) {
            if (!(flags & archive::ARCHIVE_REMOTE_OPEN_READ) || !(flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) ||
                    (flags & archive::ARCHIVE_REMOTE_OPEN_DELETE))
                return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
            const auto directory = directory_paths.find(directory_path(path));
            if (directory == directory_paths.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
            *handle = next_handle++;
            handles[*handle] = directory->second;
            handle_flags[*handle] = flags;
            return archive::ArchiveRemoteStatus();
        }
        const bool exists = has_file(path);
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) {
            put_file(path, std::vector<uint8_t>());
            if (create_without_handle) return archive::ArchiveRemoteStatus(create_code, true);
        }
        *handle = next_handle++;
        handles[*handle] = file_paths.at(path);
        handle_flags[*handle] = flags;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle,
            uint8_t*,
            size_t,
            uint64_t,
            size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle,
            const uint8_t* bytes,
            size_t count,
            uint64_t offset,
            size_t* actual) override {
        if (!actual || !bytes || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (write_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(write_error);
        FileObject& object = objects.at(handles.at(handle));
        std::vector<uint8_t>& file = object.bytes;
        last_write_offset = offset;
        if (offset > file.size() && !sparse_write)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = std::min(count, max_write);
        if (sparse_write) return archive::ArchiveRemoteStatus();
        if (offset + *actual > file.size()) file.resize(static_cast<size_t>(offset + *actual));
        for (size_t i = 0; i < *actual; ++i) file[static_cast<size_t>(offset) + i] = bytes[i];
        object.stat.size = file.size();
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handles.erase(*handle);
        handle_flags.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle,
            archive::ArchiveRemoteStat* stat) override {
        const std::map<archive::ArchiveRemoteHandle, uint64_t>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!stat) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *stat = objects.at(it->second).stat;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle,
            const std::string& destination) override {
        const std::map<archive::ArchiveRemoteHandle, uint64_t>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        for (const auto& path : file_paths) {
            if (path.second == it->second) return rename(path.first, destination);
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus stat(const std::string& path, archive::ArchiveRemoteStat* stat) override {
        if (!stat) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::map<std::string, int>::const_iterator injected = stat_errors.find(path);
        if (injected != stat_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        const std::map<std::string, uint64_t>::const_iterator found = file_paths.find(path);
        if (found != file_paths.end()) {
            *stat = objects.at(found->second).stat;
            return archive::ArchiveRemoteStatus();
        }
        const auto directory = directory_paths.find(directory_path(path));
        if (directory != directory_paths.end()) {
            *stat = objects.at(directory->second).stat;
            return archive::ArchiveRemoteStatus();
        }
        *stat = archive::ArchiveRemoteStat();
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& path) override {
        if (directories.find(directory_path(path)) != directories.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        put_directory(path);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) override {
        rename_history.push_back(source + "->" + destination);
        const std::string key = source + "->" + destination;
        const auto injected = rename_errors.find(key);
        if (injected != rename_errors.end()) return injected->second;
        const std::map<std::string, uint64_t>::iterator file = file_paths.find(source);
        if (file == file_paths.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (has_file(destination))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        file_paths[destination] = file->second;
        file_paths.erase(file);
        if (cancel_during_commit && cancellation) cancellation->cancel();
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        const std::map<std::string, int>::const_iterator injected = unlink_errors.find(path);
        if (injected != unlink_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        if (file_paths.erase(path) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        const std::map<archive::ArchiveRemoteHandle, uint64_t>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (!supports_handle_delete || !(handle_flags.at(handle) & archive::ARCHIVE_REMOTE_OPEN_DELETE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        unlink_handle_history.push_back(handle);
        for (const auto& path : file_paths) {
            if (path.second == it->second) return unlink(path.first);
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& path) override {
        const std::string normalized = directory_path(path);
        const auto slash = normalized.find_last_of('/');
        const std::string parent = slash == std::string::npos ? "/" : normalized.substr(0, slash);
        const bool self_held = directory_guard_is_held(normalized);
        rmdir_self_guard_held.push_back(self_held);
        rmdir_parent_guard_held.push_back(directory_guard_is_held(parent));
        const std::map<std::string, int>::const_iterator injected = rmdir_errors.find(path);
        if (injected != rmdir_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        if (directories.count(normalized) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (self_held) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        for (const auto& file : file_paths) if ((normalized == "/") ||
                file.first.compare(0, normalized.size() + 1, normalized + "/") == 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        for (const auto& directory : directory_paths) if ((normalized == "/" && directory.first != "/") ||
                directory.first.compare(0, normalized.size() + 1, normalized + "/") == 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        directories.erase(normalized);
        directory_paths.erase(normalized);
        return archive::ArchiveRemoteStatus();
    }

};

static archive::ArchiveSingleFileTransaction make_transaction(
        FakeArchiveRemoteFileOps& ops,
        archive::ArchiveCommitMode mode,
        archive::ArchiveCancellationToken* cancellation = nullptr) {
    return archive::ArchiveSingleFileTransaction(
        ops, "out/movie.mkv", "token-1", mode, cancellation);
}

static void test_create_rejects_existing_destination_without_overwrite() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {9});
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
    const archive::ArchiveTransactionResult result = transaction.begin();
    assert(result.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
}

static void test_unsafe_token_cannot_escape_destination_directory() {
    FakeArchiveRemoteFileOps ops;
    archive::ArchiveSingleFileTransaction transaction(
        ops, "out/movie.mkv", "../outside", archive::ARCHIVE_COMMIT_CREATE);
    const archive::ArchiveTransactionResult result = transaction.begin();
    assert(result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.file_count() == 0U);
}

static void test_overwrite_commits_via_backup_then_temp() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2, 3};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.ok());
    assert(result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({2, 3}));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.bak"));
    assert(ops.rename_history[0] == "out/movie.mkv->out/.movie.mkv.mpv-extract-token-1.bak");
    assert(ops.rename_history[1] == "out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv");
}

static void test_backup_rename_failure_keeps_old_destination_and_reports_closed_temp() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    ops.rename_errors["out/movie.mkv->out/.movie.mkv.mpv-extract-token-1.bak"] =
        archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_NETWORK);
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(result.residual_paths == std::vector<std::string>({transaction.temporary_path()}));
    assert(ops.file(transaction.temporary_path()) == std::vector<uint8_t>({2}));
}

static void test_backup_failure_reports_paths_only_if_unconfirmed() {
    using archive::ArchiveRemoteStatus;
    for (const auto status : {ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNKNOWN),
            ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_UNKNOWN)}) {
        FakeArchiveRemoteFileOps ops;
        const std::string original = "out/movie.mkv";
        ops.put_file(original, {1});
        archive::ArchiveRemoteStat expected;
        assert(ops.stat(original, &expected).ok());
        archive::ArchiveSingleFileTransaction transaction(
            ops, original, "token-1", archive::ARCHIVE_COMMIT_OVERWRITE, nullptr, &expected);
        const std::string backup_rename = original + "->" + transaction.backup_path();
        ops.rename_errors[backup_rename] = status;
        assert(transaction.begin().ok());
        const auto owned_temp = transaction.temporary_handle();
        const auto result = transaction.commit();
        assert(!result.committed && result.code == status.code);
        if (status.rename_unperformed) {
            assert(result.residual_paths.empty());
        } else {
            assert(result.residual_paths == std::vector<std::string>({original, transaction.backup_path()}));
        }
        assert(ops.rename_history == std::vector<std::string>({backup_rename}));
        assert(ops.unlink_handle_history == std::vector<archive::ArchiveRemoteHandle>({owned_temp}));
        assert(ops.file(original) == std::vector<uint8_t>({1}));
        assert(!ops.has_file(transaction.temporary_path()) && ops.handles.empty());
    }
}

static void test_temp_rename_failure_rolls_back_and_reports_closed_temp() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    ops.rename_errors["out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv"] =
        archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(result.residual_paths == std::vector<std::string>({transaction.temporary_path()}));
    assert(ops.file(transaction.temporary_path()) == std::vector<uint8_t>({2}));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.bak"));
}

static void test_bound_destination_rollback_uses_original_handle() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    ops.rename_errors["out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv"] =
        archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    archive::ArchiveSingleFileTransaction transaction(
        ops,
        "out/movie.mkv",
        "token-1",
        archive::ARCHIVE_COMMIT_OVERWRITE,
        nullptr,
        &expected);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(result.residual_paths == std::vector<std::string>({transaction.temporary_path()}));
    assert(ops.file(transaction.temporary_path()) == std::vector<uint8_t>({2}));
    assert(ops.unlink_handle_history.empty());
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.bak"));
    assert(ops.handles.empty());
}

static void test_bound_destination_rechecks_path_before_moving_backup() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    archive::ArchiveSingleFileTransaction transaction(
        ops,
        "out/movie.mkv",
        "token-1",
        archive::ARCHIVE_COMMIT_OVERWRITE,
        nullptr,
        &expected);
    assert(transaction.begin().ok());
    const uint8_t replacement[] = {2};
    assert(transaction.write(replacement, sizeof(replacement)).ok());

    // 旧句柄仍指向原对象；同路径现已被另一个对象占据。
    ops.move_file_for_test("out/movie.mkv", "out/original.mkv");
    ops.put_file("out/movie.mkv", {9});
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({9}));
    assert(ops.file("out/original.mkv") == std::vector<uint8_t>({1}));
    assert(ops.rename_history.empty());
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
    assert(ops.handles.empty());
}

static void test_bound_destination_rejects_missing_path_before_backup() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    archive::ArchiveSingleFileTransaction transaction(
        ops, "out/movie.mkv", "token-1", archive::ARCHIVE_COMMIT_OVERWRITE, nullptr, &expected);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());

    ops.move_file_for_test("out/movie.mkv", "out/original.mkv");
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!result.committed);
    assert(ops.file("out/original.mkv") == std::vector<uint8_t>({1}));
    assert(!ops.has_file("out/movie.mkv"));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
    assert(ops.rename_history.empty());
    assert(ops.handles.empty());
}

static void test_bound_destination_preserves_path_stat_error_and_own_residual() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    archive::ArchiveSingleFileTransaction transaction(
        ops, "out/movie.mkv", "token-1", archive::ARCHIVE_COMMIT_OVERWRITE, nullptr, &expected);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());

    const std::string temp_path = "out/.movie.mkv.mpv-extract-token-1.tmp";
    ops.stat_errors["out/movie.mkv"] = archive::ARCHIVE_REMOTE_NETWORK;
    ops.unlink_errors[temp_path] = archive::ARCHIVE_REMOTE_NETWORK;
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(result.residual_paths == std::vector<std::string>({temp_path}));
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(ops.file(temp_path) == std::vector<uint8_t>({2}));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.bak"));
    assert(ops.rename_history.empty());
    assert(ops.handles.empty());
}

static void test_cancel_during_write_cleans_temp_but_cancel_during_commit_does_not_interrupt() {
    FakeArchiveRemoteFileOps ops;
    archive::ArchiveCancellationToken cancellation;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(
        ops, archive::ARCHIVE_COMMIT_CREATE, &cancellation);
    assert(transaction.begin().ok());
    cancellation.cancel();
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).code == archive::ARCHIVE_REMOTE_CANCELED);
    const archive::ArchiveTransactionResult canceled = transaction.abort(archive::ARCHIVE_REMOTE_CANCELED);
    assert(canceled.code == archive::ARCHIVE_REMOTE_CANCELED);
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));

    FakeArchiveRemoteFileOps commit_ops;
    archive::ArchiveCancellationToken commit_cancellation;
    commit_ops.cancel_during_commit = true;
    commit_ops.cancellation = &commit_cancellation;
    archive::ArchiveSingleFileTransaction committing = make_transaction(
        commit_ops, archive::ARCHIVE_COMMIT_CREATE, &commit_cancellation);
    assert(committing.begin().ok());
    assert(committing.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult committed = committing.commit();
    assert(committed.ok());
    assert(committed.committed);
    assert(commit_ops.file("out/movie.mkv") == std::vector<uint8_t>({2}));
}

static void test_temp_handle_is_reverified_before_commit() {
    FakeArchiveRemoteFileOps ops;
    ops.sparse_write = true;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(
        ops, archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2, 3};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(!result.committed);
    assert(!ops.has_file("out/movie.mkv"));
    assert(!ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
}

static void test_crc_failure_and_cleanup_failure_report_only_own_residual_path() {
    FakeArchiveRemoteFileOps ops;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().ok());
    ops.unlink_errors["out/.movie.mkv.mpv-extract-token-1.tmp"] = archive::ARCHIVE_REMOTE_NETWORK;
    const archive::ArchiveTransactionResult result = transaction.abort(archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(result.residual_paths.size() == 1);
    assert(result.residual_paths[0] == "out/.movie.mkv.mpv-extract-token-1.tmp");
    assert(!ops.has_file("out/movie.mkv"));
}

static void test_create_without_a_handle_reports_residual() {
    for (int code : {archive::ARCHIVE_REMOTE_OK, archive::ARCHIVE_REMOTE_NETWORK}) {
        FakeArchiveRemoteFileOps ops;
        ops.create_without_handle = true;
        ops.create_code = code;
        archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
        const auto result = transaction.begin();
        assert(result.code == (code == archive::ARCHIVE_REMOTE_OK ? archive::ARCHIVE_REMOTE_PROTOCOL : code));
        assert(result.residual_paths == std::vector<std::string>({transaction.temporary_path()}));
        assert(ops.has_file(transaction.temporary_path()) && ops.handles.empty());
        assert(ops.unlink_handle_history.empty());
        assert(transaction.begin().code == archive::ARCHIVE_REMOTE_PROTOCOL);
    }
}

static void test_abort_uses_only_exclusive_create_handle() {
    FakeArchiveRemoteFileOps ops;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().ok());
    const auto owned = transaction.temporary_handle();
    const auto result = transaction.abort(archive::ARCHIVE_REMOTE_CANCELED);
    assert(result.code == archive::ARCHIVE_REMOTE_CANCELED);
    assert(result.residual_paths.empty());
    assert(ops.unlink_handle_history == std::vector<archive::ArchiveRemoteHandle>({owned}));
    assert(!ops.has_file(transaction.temporary_path()) && ops.handles.empty());
}

static void test_abort_without_ownership_or_delete_capability_leaves_files() {
    const std::string temporary = "out/.movie.mkv.mpv-extract-token-1.tmp";
    FakeArchiveRemoteFileOps unknown;
    unknown.put_file(temporary, {7});
    archive::ArchiveSingleFileTransaction unstarted = make_transaction(unknown, archive::ARCHIVE_COMMIT_CREATE);
    const auto collision = unstarted.begin();
    assert(collision.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(collision.residual_paths.empty());
    const auto rejected = unstarted.abort(archive::ARCHIVE_REMOTE_CANCELED);
    assert(rejected.residual_paths.empty());
    assert(unstarted.begin().code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(unknown.file(temporary) == std::vector<uint8_t>({7}));

    FakeArchiveRemoteFileOps unsupported;
    unsupported.supports_handle_delete = false;
    archive::ArchiveSingleFileTransaction started = make_transaction(unsupported, archive::ARCHIVE_COMMIT_CREATE);
    assert(started.begin().ok());
    const auto retained = started.abort(archive::ARCHIVE_REMOTE_CANCELED);
    assert(retained.code == archive::ARCHIVE_REMOTE_CANCELED);
    assert(retained.residual_paths == std::vector<std::string>({temporary}));
    assert(unsupported.has_file(temporary) && unsupported.handles.empty());
}

static void test_committed_file_reports_backup_cleanup_failure() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    ops.unlink_errors["out/.movie.mkv.mpv-extract-token-1.bak"] = archive::ARCHIVE_REMOTE_NETWORK;
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(result.committed);
    assert(ops.file("out/movie.mkv") == std::vector<uint8_t>({2}));
    assert(result.residual_paths.size() == 1);
    assert(result.residual_paths[0] == "out/.movie.mkv.mpv-extract-token-1.bak");
}

static void test_bound_backup_cleanup_uses_original_destination_handle() {
    FakeArchiveRemoteFileOps ops;
    ops.put_file("out/movie.mkv", {1});
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    archive::ArchiveSingleFileTransaction transaction(
        ops,
        "out/movie.mkv",
        "token-1",
        archive::ARCHIVE_COMMIT_OVERWRITE,
        nullptr,
        &expected);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult committed = transaction.commit(true);
    assert(committed.ok());
    assert(committed.committed);
    assert(ops.has_file(transaction.backup_path()));
    const archive::ArchiveTransactionResult cleaned = transaction.cleanup_backup();
    assert(cleaned.ok());
    assert(!ops.has_file(transaction.backup_path()));
    assert(ops.unlink_handle_history.size() == 1);
    assert(ops.handles.empty());
}

static void test_write_failure_blocks_commit_and_preserves_old_destination() {
    const uint8_t bytes[] = {2, 3};

    FakeArchiveRemoteFileOps network_ops;
    network_ops.put_file("out/movie.mkv", {1});
    archive::ArchiveSingleFileTransaction network_transaction = make_transaction(
        network_ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(network_transaction.begin().ok());
    network_ops.write_error = archive::ARCHIVE_REMOTE_NETWORK;
    assert(network_transaction.write(bytes, sizeof(bytes)).code == archive::ARCHIVE_REMOTE_NETWORK);
    const archive::ArchiveTransactionResult network_result = network_transaction.commit();
    assert(network_result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!network_result.committed);
    assert(network_ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(!network_ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));

    FakeArchiveRemoteFileOps zero_write_ops;
    zero_write_ops.put_file("out/movie.mkv", {1});
    archive::ArchiveSingleFileTransaction zero_write_transaction = make_transaction(
        zero_write_ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(zero_write_transaction.begin().ok());
    zero_write_ops.max_write = 0;
    assert(zero_write_transaction.write(bytes, sizeof(bytes)).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    const archive::ArchiveTransactionResult zero_write_result = zero_write_transaction.commit();
    assert(zero_write_result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(!zero_write_result.committed);
    assert(zero_write_ops.file("out/movie.mkv") == std::vector<uint8_t>({1}));
    assert(!zero_write_ops.has_file("out/.movie.mkv.mpv-extract-token-1.tmp"));
}

static void test_transaction_preserves_64_bit_write_offset() {
    FakeArchiveRemoteFileOps ops;
    ops.sparse_write = true;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().ok());
    const std::vector<uint8_t> block(archive::kArchiveRemoteWriteChunkBytes, 0x11);
    for (int i = 0; i < 16384; ++i)
        assert(transaction.write(block.data(), block.size()).ok());
    const uint8_t last_byte = 0x22;
    assert(transaction.write(&last_byte, 1).ok());
    assert(ops.last_write_offset == (static_cast<uint64_t>(1) << 32));
    assert(transaction.abort(archive::ARCHIVE_REMOTE_CANCELED).code == archive::ARCHIVE_REMOTE_CANCELED);
}

static archive::ArchivePathSnapshot tracker_snapshot(FakeArchiveRemoteFileOps& ops, const std::string& path) {
    archive::ArchivePathSnapshot snapshot;
    snapshot.path = path;
    const auto status = ops.stat(path, &snapshot.stat);
    assert(status.ok() || status.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    snapshot.presence = status.ok() ? archive::ARCHIVE_PATH_PRESENT : archive::ARCHIVE_PATH_ABSENT;
    return snapshot;
}

static void test_directory_cleanup_keeps_guarded_residual_and_existing_foreign_data() {
    FakeArchiveRemoteFileOps ops;
    ops.put_directory("/");
    ops.put_directory("out");
    ops.put_directory("out/existing");
    ops.put_file("out/existing/foreign.mkv", {9});
    const auto root = tracker_snapshot(ops, "/");
    const auto existing = tracker_snapshot(ops, "out/existing");
    const std::vector<archive::ArchivePathSnapshot> parents = {
        tracker_snapshot(ops, "out"), existing, tracker_snapshot(ops, "out/new")
    };
    assert(parents.back().presence == archive::ARCHIVE_PATH_ABSENT);
    archive::ArchiveRemoteStat created;
    {
        archive::ArchiveTaskDirectoryTracker directories(ops, root, parents);
        assert(directories.validate_before_write().ok());
        assert(directories.ensure_directory("out/existing").ok());
        assert(directories.ensure_directory("out/new").ok());
        assert(ops.stat("out/new", &created).ok());
        assert(created.identity_available && created.type == archive::ARCHIVE_REMOTE_DIRECTORY);
        assert(ops.directory_guard_is_held("out") && ops.directory_guard_is_held("out/new"));
        const archive::ArchiveTransactionResult result = directories.cleanup_empty_created_directories();
        // 真实服务器拒绝删除仍由非 DELETE guard 持有的目录，必须报告精确残留。
        assert(result.code == archive::ARCHIVE_REMOTE_FILE_IN_USE);
        assert(result.residual_paths == std::vector<std::string>({"out/new"}));
        assert(ops.rmdir_self_guard_held == std::vector<bool>({true}));
        assert(ops.rmdir_parent_guard_held == std::vector<bool>({true}));
        assert(ops.directory_guard_is_held("out") && ops.directory_guard_is_held("out/new"));
        archive::ArchiveRemoteStat residual;
        assert(ops.stat("out/new", &residual).ok());
        assert(residual.index_number == created.index_number && residual.storage_identity == created.storage_identity);
    }
    assert(ops.handles.empty() && ops.handle_flags.empty());
    assert(ops.directories.find("out/existing") != ops.directories.end());
    assert(ops.directories.find("out/new") != ops.directories.end());
    assert(tracker_snapshot(ops, "out/existing").stat.index_number == existing.stat.index_number);
    assert(ops.file("out/existing/foreign.mkv") == std::vector<uint8_t>({9}));
    assert(ops.rename_history.empty() && ops.unlink_handle_history.empty());
}

}  // namespace

int main() {
    test_create_without_a_handle_reports_residual();
    test_abort_uses_only_exclusive_create_handle();
    test_abort_without_ownership_or_delete_capability_leaves_files();
    test_create_rejects_existing_destination_without_overwrite();
    test_unsafe_token_cannot_escape_destination_directory();
    test_overwrite_commits_via_backup_then_temp();
    test_backup_failure_reports_paths_only_if_unconfirmed();
    test_backup_rename_failure_keeps_old_destination_and_reports_closed_temp();
    test_temp_rename_failure_rolls_back_and_reports_closed_temp();
    test_bound_destination_rollback_uses_original_handle();
    test_bound_destination_rechecks_path_before_moving_backup();
    test_bound_destination_rejects_missing_path_before_backup();
    test_bound_destination_preserves_path_stat_error_and_own_residual();
    test_cancel_during_write_cleans_temp_but_cancel_during_commit_does_not_interrupt();
    test_temp_handle_is_reverified_before_commit();
    test_crc_failure_and_cleanup_failure_report_only_own_residual_path();
    test_committed_file_reports_backup_cleanup_failure();
    test_bound_backup_cleanup_uses_original_destination_handle();
    test_write_failure_blocks_commit_and_preserves_old_destination();
    test_transaction_preserves_64_bit_write_offset();
    test_directory_cleanup_keeps_guarded_residual_and_existing_foreign_data();
    return 0;
}
