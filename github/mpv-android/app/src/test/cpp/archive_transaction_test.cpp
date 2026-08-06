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
    std::map<std::string, std::vector<uint8_t> > files;
    std::set<std::string> directories;
    std::map<archive::ArchiveRemoteHandle, std::string> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    std::map<std::string, int> rename_errors;
    std::map<std::string, int> unlink_errors;
    std::map<std::string, int> rmdir_errors;
    std::vector<std::string> rename_history;
    std::vector<archive::ArchiveRemoteHandle> unlink_handle_history;
    int write_error = archive::ARCHIVE_REMOTE_OK;
    size_t max_write = static_cast<size_t>(-1);
    uint64_t last_write_offset = 0;
    bool sparse_write = false;
    bool cancel_during_commit = false;
    archive::ArchiveCancellationToken* cancellation = nullptr;

    archive::ArchiveRemoteStatus open(
            const std::string& path,
            int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.find(path) != files.end();
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) files[path] = std::vector<uint8_t>();
        *handle = next_handle++;
        handles[*handle] = path;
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
        std::vector<uint8_t>& file = files[handles[handle]];
        last_write_offset = offset;
        if (offset > file.size() && !sparse_write)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = std::min(count, max_write);
        if (sparse_write) return archive::ArchiveRemoteStatus();
        if (offset + *actual > file.size()) file.resize(static_cast<size_t>(offset + *actual));
        for (size_t i = 0; i < *actual; ++i) file[static_cast<size_t>(offset) + i] = bytes[i];
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handles.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle,
            archive::ArchiveRemoteStat* stat) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        return this->stat(it->second, stat);
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle,
            const std::string& destination) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        const archive::ArchiveRemoteStatus status = rename(it->second, destination);
        if (status.ok()) handles[handle] = destination;
        return status;
    }

    archive::ArchiveRemoteStatus stat(const std::string& path, archive::ArchiveRemoteStat* stat) override {
        if (!stat) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (files.find(path) != files.end()) {
            stat->exists = true;
            stat->is_directory = false;
            stat->type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
            stat->size = files[path].size();
            stat->identity_available = true;
            stat->index_number = 42;
            stat->storage_identity = std::string(64, 'a');
            return archive::ArchiveRemoteStatus();
        }
        if (directories.find(path) != directories.end()) {
            stat->exists = true;
            stat->is_directory = true;
            stat->type = archive::ARCHIVE_REMOTE_DIRECTORY;
            stat->size = 0;
            return archive::ArchiveRemoteStatus();
        }
        stat->exists = false;
        stat->is_directory = false;
        stat->size = 0;
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& path) override {
        if (directories.find(path) != directories.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        directories.insert(path);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) override {
        rename_history.push_back(source + "->" + destination);
        const std::string key = source + "->" + destination;
        const std::map<std::string, int>::const_iterator injected = rename_errors.find(key);
        if (injected != rename_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        const std::map<std::string, std::vector<uint8_t> >::iterator file = files.find(source);
        if (file == files.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = file->second;
        files.erase(file);
        if (cancel_during_commit && cancellation) cancellation->cancel();
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        const std::map<std::string, int>::const_iterator injected = unlink_errors.find(path);
        if (injected != unlink_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        if (files.erase(path) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        unlink_handle_history.push_back(handle);
        return unlink(it->second);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& path) override {
        const std::map<std::string, int>::const_iterator injected = rmdir_errors.find(path);
        if (injected != rmdir_errors.end())
            return archive::ArchiveRemoteStatus(injected->second);
        if (directories.erase(path) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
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
    ops.files["out/movie.mkv"] = {9};
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_CREATE);
    const archive::ArchiveTransactionResult result = transaction.begin();
    assert(result.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
}

static void test_unsafe_token_cannot_escape_destination_directory() {
    FakeArchiveRemoteFileOps ops;
    archive::ArchiveSingleFileTransaction transaction(
        ops, "out/movie.mkv", "../outside", archive::ARCHIVE_COMMIT_CREATE);
    const archive::ArchiveTransactionResult result = transaction.begin();
    assert(result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.files.empty());
}

static void test_overwrite_commits_via_backup_then_temp() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2, 3};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.ok());
    assert(result.committed);
    assert(ops.files["out/movie.mkv"] == std::vector<uint8_t>({2, 3}));
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.bak") == ops.files.end());
    assert(ops.rename_history[0] == "out/movie.mkv->out/.movie.mkv.mpv-extract-token-1.bak");
    assert(ops.rename_history[1] == "out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv");
}

static void test_backup_rename_failure_keeps_old_destination_and_cleans_temp() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
    ops.rename_errors["out/movie.mkv->out/.movie.mkv.mpv-extract-token-1.bak"] = archive::ARCHIVE_REMOTE_NETWORK;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(ops.files["out/movie.mkv"] == std::vector<uint8_t>({1}));
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
}

static void test_temp_rename_failure_rolls_back_old_destination() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
    ops.rename_errors["out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv"] = archive::ARCHIVE_REMOTE_NETWORK;
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!result.committed);
    assert(ops.files["out/movie.mkv"] == std::vector<uint8_t>({1}));
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.bak") == ops.files.end());
}

static void test_bound_destination_rollback_uses_original_handle() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
    archive::ArchiveRemoteStat expected;
    assert(ops.stat("out/movie.mkv", &expected).ok());
    ops.rename_errors["out/.movie.mkv.mpv-extract-token-1.tmp->out/movie.mkv"] =
        archive::ARCHIVE_REMOTE_NETWORK;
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
    assert(ops.files["out/movie.mkv"] == std::vector<uint8_t>({1}));
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.bak") == ops.files.end());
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
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());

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
    assert(commit_ops.files["out/movie.mkv"] == std::vector<uint8_t>({2}));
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
    assert(ops.files.find("out/movie.mkv") == ops.files.end());
    assert(ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == ops.files.end());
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
    assert(ops.files.find("out/movie.mkv") == ops.files.end());
}

static void test_committed_file_reports_backup_cleanup_failure() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
    archive::ArchiveSingleFileTransaction transaction = make_transaction(ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().ok());
    const uint8_t bytes[] = {2};
    assert(transaction.write(bytes, sizeof(bytes)).ok());
    ops.unlink_errors["out/.movie.mkv.mpv-extract-token-1.bak"] = archive::ARCHIVE_REMOTE_NETWORK;
    const archive::ArchiveTransactionResult result = transaction.commit();
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(result.committed);
    assert(ops.files["out/movie.mkv"] == std::vector<uint8_t>({2}));
    assert(result.residual_paths.size() == 1);
    assert(result.residual_paths[0] == "out/.movie.mkv.mpv-extract-token-1.bak");
}

static void test_bound_backup_cleanup_uses_original_destination_handle() {
    FakeArchiveRemoteFileOps ops;
    ops.files["out/movie.mkv"] = {1};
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
    assert(ops.files.find(transaction.backup_path()) != ops.files.end());
    const archive::ArchiveTransactionResult cleaned = transaction.cleanup_backup();
    assert(cleaned.ok());
    assert(ops.files.find(transaction.backup_path()) == ops.files.end());
    assert(ops.unlink_handle_history.size() == 1);
    assert(ops.handles.empty());
}

static void test_write_failure_blocks_commit_and_preserves_old_destination() {
    const uint8_t bytes[] = {2, 3};

    FakeArchiveRemoteFileOps network_ops;
    network_ops.files["out/movie.mkv"] = {1};
    archive::ArchiveSingleFileTransaction network_transaction = make_transaction(
        network_ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(network_transaction.begin().ok());
    network_ops.write_error = archive::ARCHIVE_REMOTE_NETWORK;
    assert(network_transaction.write(bytes, sizeof(bytes)).code == archive::ARCHIVE_REMOTE_NETWORK);
    const archive::ArchiveTransactionResult network_result = network_transaction.commit();
    assert(network_result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(!network_result.committed);
    assert(network_ops.files["out/movie.mkv"] == std::vector<uint8_t>({1}));
    assert(network_ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == network_ops.files.end());

    FakeArchiveRemoteFileOps zero_write_ops;
    zero_write_ops.files["out/movie.mkv"] = {1};
    archive::ArchiveSingleFileTransaction zero_write_transaction = make_transaction(
        zero_write_ops, archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(zero_write_transaction.begin().ok());
    zero_write_ops.max_write = 0;
    assert(zero_write_transaction.write(bytes, sizeof(bytes)).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    const archive::ArchiveTransactionResult zero_write_result = zero_write_transaction.commit();
    assert(zero_write_result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(!zero_write_result.committed);
    assert(zero_write_ops.files["out/movie.mkv"] == std::vector<uint8_t>({1}));
    assert(zero_write_ops.files.find("out/.movie.mkv.mpv-extract-token-1.tmp") == zero_write_ops.files.end());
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

static void test_directory_cleanup_only_removes_task_created_empty_directories() {
    FakeArchiveRemoteFileOps ops;
    ops.directories.insert("out/existing");
    archive::ArchiveTaskDirectoryTracker directories(ops);
    assert(directories.ensure_directory("out/existing").ok());
    assert(directories.ensure_directory("out/new").ok());
    const archive::ArchiveTransactionResult result = directories.cleanup_empty_created_directories();
    assert(result.ok());
    assert(ops.directories.find("out/existing") != ops.directories.end());
    assert(ops.directories.find("out/new") == ops.directories.end());
}

}  // namespace

int main() {
    test_create_rejects_existing_destination_without_overwrite();
    test_unsafe_token_cannot_escape_destination_directory();
    test_overwrite_commits_via_backup_then_temp();
    test_backup_rename_failure_keeps_old_destination_and_cleans_temp();
    test_temp_rename_failure_rolls_back_old_destination();
    test_bound_destination_rollback_uses_original_handle();
    test_cancel_during_write_cleans_temp_but_cancel_during_commit_does_not_interrupt();
    test_temp_handle_is_reverified_before_commit();
    test_crc_failure_and_cleanup_failure_report_only_own_residual_path();
    test_committed_file_reports_backup_cleanup_failure();
    test_bound_backup_cleanup_uses_original_destination_handle();
    test_write_failure_blocks_commit_and_preserves_old_destination();
    test_transaction_preserves_64_bit_write_offset();
    test_directory_cleanup_only_removes_task_created_empty_directories();
    return 0;
}
