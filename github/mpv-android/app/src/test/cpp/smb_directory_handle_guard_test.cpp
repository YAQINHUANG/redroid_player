#include "smb_directory_handle_guard.h"

#include <cassert>
#include <map>
#include <string>
#include <vector>

namespace {

class FakeDirectoryOps : public archive::ArchiveRemoteFileOps {
public:
    struct HandleInfo {
        std::string path;
        int flags;
    };

    std::map<archive::ArchiveRemoteHandle, HandleInfo> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    std::vector<std::string> opened_paths;
    std::vector<int> opened_flags;
    std::vector<std::string> closed_paths;
    int stat_error = archive::ARCHIVE_REMOTE_OK;
    std::string mismatch_path;

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (path != "/" && path.find("/missing") == 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        *handle = next_handle++;
        handles[*handle] = HandleInfo{path, flags};
        opened_paths.push_back(path);
        opened_flags.push_back(flags);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle, uint8_t*, size_t, uint64_t, size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle, const uint8_t*, size_t, uint64_t, size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::map<archive::ArchiveRemoteHandle, HandleInfo>::const_iterator it =
            handles.find(*handle);
        if (it != handles.end()) {
            closed_paths.push_back(it->second.path);
            handles.erase(it);
        }
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(
            const std::string&, archive::ArchiveRemoteStat*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::map<archive::ArchiveRemoteHandle, HandleInfo>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (stat_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(stat_error);
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->is_directory = true;
        result->type = archive::ARCHIVE_REMOTE_DIRECTORY;
        result->identity_available = true;
        result->index_number = it->second.path == mismatch_path ? 999 : 42;
        result->storage_identity = std::string(64, 'a');
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(
            const std::string&, const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus unlink(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
};

static archive::SmbDirectoryGuardExpectation expected_directory() {
    archive::SmbDirectoryGuardExpectation expected;
    expected.index_available = true;
    expected.index_number = 42;
    expected.storage_identity = std::string(64, 'a');
    return expected;
}

static void test_root_handle_chain_uses_non_delete_directory_opens() {
    FakeDirectoryOps ops;
    archive::SmbDirectoryHandleGuard guard(ops);
    assert(guard.acquire("/", "alpha/beta", expected_directory(), false).code ==
        archive::ARCHIVE_REMOTE_OK);
    assert(ops.opened_paths == std::vector<std::string>({"/", "/alpha", "/alpha/beta"}));
    for (std::vector<int>::const_iterator it = ops.opened_flags.begin();
            it != ops.opened_flags.end(); ++it) {
        assert((*it & archive::ARCHIVE_REMOTE_OPEN_READ) != 0);
        assert((*it & archive::ARCHIVE_REMOTE_OPEN_WRITE) != 0);
        assert((*it & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) != 0);
        assert((*it & archive::ARCHIVE_REMOTE_OPEN_DELETE) == 0);
    }
    guard.release();
    assert(ops.closed_paths == std::vector<std::string>({"/alpha/beta", "/alpha", "/"}));
}

static void test_non_root_configuration_path_is_not_dropped() {
    FakeDirectoryOps ops;
    archive::SmbDirectoryHandleGuard guard(ops);
    assert(guard.acquire("root", "child", expected_directory(), false).code ==
        archive::ARCHIVE_REMOTE_OK);
    assert(ops.opened_paths == std::vector<std::string>({"/root", "/root/child"}));
}

static void test_identity_mismatch_fails_closed_and_recovery_is_untrusted() {
    FakeDirectoryOps ops;
    ops.mismatch_path = "/alpha/beta";
    archive::SmbDirectoryHandleGuard guard(ops);
    assert(guard.acquire("/", "alpha/beta", expected_directory(), false).code ==
        archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!guard.held());
    assert(ops.closed_paths == std::vector<std::string>({"/alpha/beta", "/alpha", "/"}));

    ops.opened_paths.clear();
    ops.closed_paths.clear();
    assert(guard.acquire("/", "alpha/beta", expected_directory(), true).code ==
        archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    assert(!guard.held());
}

static void test_invalid_component_has_no_remote_effect() {
    FakeDirectoryOps ops;
    archive::SmbDirectoryHandleGuard guard(ops);
    assert(guard.acquire("/", "alpha/../beta", expected_directory(), false).code ==
        archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.opened_paths.empty());
}

}  // namespace

int main() {
    test_root_handle_chain_uses_non_delete_directory_opens();
    test_non_root_configuration_path_is_not_dropped();
    test_identity_mismatch_fails_closed_and_recovery_is_untrusted();
    test_invalid_component_has_no_remote_effect();
    return 0;
}
