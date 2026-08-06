#include "smb_text_file.h"

#include <algorithm>
#include <cassert>
#include <cstdint>
#include <map>
#include <string>
#include <vector>

namespace {

class FakeTextRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct File {
        File()
            : bytes(), index(1), mtime(100), change_time(200), storage(64, 'a'),
              type(archive::ARCHIVE_REMOTE_REGULAR_FILE), declared_size(0) {}

        std::vector<uint8_t> bytes;
        uint64_t index;
        uint64_t mtime;
        uint64_t change_time;
        std::string storage;
        int type;
        uint64_t declared_size;
    };

    std::map<std::string, File> files;
    std::map<archive::ArchiveRemoteHandle, std::string> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    int stat_error = archive::ARCHIVE_REMOTE_OK;
    int read_error = archive::ARCHIVE_REMOTE_OK;
    int write_error = archive::ARCHIVE_REMOTE_OK;
    size_t max_read = static_cast<size_t>(-1);
    bool return_zero_read = false;

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.find(path) != files.end();
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) files[path] = File();
        *handle = next_handle++;
        handles[*handle] = path;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || (!buffer && requested != 0) || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (read_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(read_error);
        if (return_zero_read) {
            return_zero_read = false;
            *actual = 0;
            return archive::ArchiveRemoteStatus();
        }
        const File& file = files[handles[handle]];
        const uint64_t size = file.declared_size == 0 ? file.bytes.size() : file.declared_size;
        if (offset >= size) {
            *actual = 0;
            return archive::ArchiveRemoteStatus();
        }
        const size_t available = static_cast<size_t>(std::min<uint64_t>(
            size - offset, file.bytes.size() - std::min<uint64_t>(offset, file.bytes.size())));
        *actual = std::min(std::min(requested, available), max_read);
        std::copy(file.bytes.begin() + static_cast<std::ptrdiff_t>(offset),
                  file.bytes.begin() + static_cast<std::ptrdiff_t>(offset + *actual), buffer);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || (!buffer && requested != 0) || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (write_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(write_error);
        File& file = files[handles[handle]];
        *actual = requested;
        if (offset > file.bytes.size()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (offset + *actual > file.bytes.size()) file.bytes.resize(static_cast<size_t>(offset + *actual));
        std::copy(buffer, buffer + *actual,
                  file.bytes.begin() + static_cast<std::ptrdiff_t>(offset));
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (*handle != archive::kArchiveRemoteInvalidHandle) handles.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& path, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (stat_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(stat_error);
        const std::map<std::string, File>::const_iterator it = files.find(path);
        if (it == files.end()) {
            *result = archive::ArchiveRemoteStat();
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        }
        fill_stat(it->second, result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        fill_stat(files[handles[handle]], result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        const std::map<std::string, File>::iterator source_it = files.find(source);
        if (source_it == files.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = source_it->second;
        files.erase(source_it);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle, const std::string& destination) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::iterator handle_it =
            handles.find(handle);
        if (handle_it == handles.end() || files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(
                files.find(destination) != files.end()
                    ? archive::ARCHIVE_REMOTE_ALREADY_EXISTS
                    : archive::ARCHIVE_REMOTE_NOT_FOUND);
        const std::string source = handle_it->second;
        const std::map<std::string, File>::iterator source_it = files.find(source);
        if (source_it == files.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        files[destination] = source_it->second;
        files.erase(source_it);
        handle_it->second = destination;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        if (files.erase(path) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        return unlink(it->second);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

private:
    static void fill_stat(const File& file, archive::ArchiveRemoteStat* result) {
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->type = file.type;
        result->is_directory = file.type == archive::ARCHIVE_REMOTE_DIRECTORY;
        result->size = file.declared_size == 0 ? file.bytes.size() : file.declared_size;
        result->identity_available = file.index != 0;
        result->index_number = file.index;
        result->mtime_available = true;
        result->mtime_ticks_since_1601 = file.mtime;
        result->change_time_available = true;
        result->change_time_ticks_since_1601 = file.change_time;
        result->storage_identity = file.storage;
    }
};

static FakeTextRemoteFileOps::File& document(FakeTextRemoteFileOps& ops) {
    FakeTextRemoteFileOps::File& file = ops.files["docs/readme.txt"];
    file.bytes.assign({'a', 'b', 'c'});
    return file;
}

static archive::SmbTextReadResult read_document(FakeTextRemoteFileOps& ops) {
    return archive::SmbTextFile(ops).read("docs/readme.txt");
}

static void test_read_short_chunks_and_fingerprint() {
    FakeTextRemoteFileOps ops;
    document(ops);
    ops.max_read = 1;
    const archive::SmbTextReadResult result = read_document(ops);
    assert(result.code == archive::ARCHIVE_REMOTE_OK);
    assert(result.bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
    assert(result.fingerprint.storage_identity == std::string(64, 'a'));
    assert(result.fingerprint.sha256 ==
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
}

static void test_zero_read_is_protocol_error() {
    FakeTextRemoteFileOps ops;
    document(ops);
    ops.return_zero_read = true;
    const archive::SmbTextReadResult result = read_document(ops);
    assert(result.code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(result.bytes.empty());
}

static void test_stable_network_error_is_preserved() {
    FakeTextRemoteFileOps ops;
    document(ops);
    ops.read_error = archive::ARCHIVE_REMOTE_NETWORK;
    assert(read_document(ops).code == archive::ARCHIVE_REMOTE_NETWORK);
}

static void test_save_rejects_changed_identity_without_mutation() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    FakeTextRemoteFileOps::File& changed = ops.files["docs/readme.txt"];
    changed.bytes.assign({'x', 'y', 'z'});
    changed.index = 2;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(request, 7);
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!result.committed);
    assert(ops.files["docs/readme.txt"].bytes == std::vector<uint8_t>({'x', 'y', 'z'}));
}

static void test_save_rejects_changed_change_time_without_mutation() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    ops.files["docs/readme.txt"].change_time = initial.fingerprint.change_time_ticks + 1;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(request, 71);
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!result.committed);
    assert(ops.files["docs/readme.txt"].bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
}

static void test_save_commits_through_transaction_and_clears_temp() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(request, 8);
    assert(result.code == archive::ARCHIVE_REMOTE_OK);
    assert(result.committed);
    assert(ops.files["docs/readme.txt"].bytes == std::vector<uint8_t>({'n', 'e', 'w'}));
    assert(ops.files.size() == 1);
}

static void test_save_authorizes_temp_identity_before_writing_body() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    std::vector<int> phases;
    std::vector<archive::ArchiveRecoveryMarkerMapping> mappings;
    request.recovery_phase_writer = [&ops, &phases, &mappings](
            int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) -> int {
        phases.push_back(phase);
        mappings.push_back(mapping);
        if (phase == 1) {
            assert(!mapping.complete);
            assert(mapping.index_number != 0);
            assert(mapping.sha256 == std::string(64, '0'));
            assert(ops.files[mapping.temporary_path].bytes.empty());
        }
        return archive::ARCHIVE_REMOTE_OK;
    };

    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(
        request, 81, "0123456789abcdef0123456789abcdef");

    assert(result.code == archive::ARCHIVE_REMOTE_OK);
    assert(result.committed);
    assert(phases == std::vector<int>({1, 2, 3}));
    assert(!mappings.front().complete);
    assert(mappings[1].complete);
}

static void test_save_failure_preserves_original_and_reports_stable_code() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    ops.write_error = archive::ARCHIVE_REMOTE_TIMEOUT;
    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(request, 9);
    assert(result.code == archive::ARCHIVE_REMOTE_TIMEOUT);
    assert(!result.committed);
    assert(ops.files["docs/readme.txt"].bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
    assert(ops.files.size() == 1);
}

static void test_read_rejects_oversized_and_non_regular_files() {
    FakeTextRemoteFileOps ops;
    document(ops).declared_size = 10ULL * 1024ULL * 1024ULL + 1;
    assert(read_document(ops).code == archive::ARCHIVE_REMOTE_TOO_LARGE);
    ops.files["docs/readme.txt"].declared_size = 0;
    ops.files["docs/readme.txt"].type = archive::ARCHIVE_REMOTE_SYMLINK;
    assert(read_document(ops).code == archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
}

}  // namespace

int main() {
    test_read_short_chunks_and_fingerprint();
    test_zero_read_is_protocol_error();
    test_stable_network_error_is_preserved();
    test_save_rejects_changed_identity_without_mutation();
    test_save_rejects_changed_change_time_without_mutation();
    test_save_commits_through_transaction_and_clears_temp();
    test_save_authorizes_temp_identity_before_writing_body();
    test_save_failure_preserves_original_and_reports_stable_code();
    test_read_rejects_oversized_and_non_regular_files();
    return 0;
}
