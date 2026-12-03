#include "smb_text_file.h"
#include "smb_directory_handle_guard.h"

#include <algorithm>
#include <cassert>
#include <cstdint>
#include <cstdio>
#include <map>
#include <memory>
#include <string>
#include <vector>

namespace {

class FakeTextRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct File {
        File()
            : bytes(), index(0), mtime(100), change_time(200), storage(64, 'a'),
              type(archive::ARCHIVE_REMOTE_REGULAR_FILE), declared_size(0) {}

        std::vector<uint8_t> bytes;
        uint64_t index;
        uint64_t mtime;
        uint64_t change_time;
        std::string storage;
        int type;
        uint64_t declared_size;
    };

    typedef std::shared_ptr<File> FileObject;
    std::map<std::string, FileObject> files;
    std::map<archive::ArchiveRemoteHandle, FileObject> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    uint64_t next_identity = 1;
    size_t create_calls = 0, write_calls = 0, rename_calls = 0, unlink_calls = 0;
    int stat_error = archive::ARCHIVE_REMOTE_OK;
    int read_error = archive::ARCHIVE_REMOTE_OK;
    int write_error = archive::ARCHIVE_REMOTE_OK;
    size_t max_read = static_cast<size_t>(-1);
    bool return_zero_read = false;
    std::string created_storage;
    std::string fault_destination;
    int install_failures = 0;
    bool create_result_uncertain = false;
    int unlink_error = archive::ARCHIVE_REMOTE_OK;
    std::function<void(const std::string&)> before_stat;
    std::function<void(const std::string&)> before_rename;

    File& file(const std::string& path) {
        FileObject& object = files[path];
        if (!object) {
            object = std::make_shared<File>();
            object->index = next_identity++;
        }
        return *object;
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.find(path) != files.end();
        if (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) ++create_calls;
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) {
            file(path);
            if (create_result_uncertain) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_TIMEOUT, true);
            if (!created_storage.empty()) files.at(path)->storage = created_storage;
        }
        *handle = next_handle++;
        handles[*handle] = files.at(path);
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
        const File& file = *handles.at(handle);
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
        ++write_calls;
        File& file = *handles.at(handle);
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
        if (before_stat) before_stat(path);
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (stat_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(stat_error);
        const std::map<std::string, FileObject>::const_iterator it = files.find(path);
        if (it == files.end()) {
            *result = archive::ArchiveRemoteStat();
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        }
        fill_stat(*it->second, result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        fill_stat(*handles.at(handle), result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        ++rename_calls;
        if (before_rename) before_rename(destination);
        if (destination == fault_destination && install_failures > 0) {
            --install_failures;
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        }
        const std::map<std::string, FileObject>::iterator source_it = files.find(source);
        if (source_it == files.end()) return archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (held_directory(source_it->second)) return archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = source_it->second;
        files.erase(source_it);
        return archive::ArchiveRemoteStatus();
    }

    bool supports_handle_rename() const override { return true; }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle, const std::string& destination) override {
        ++rename_calls;
        if (before_rename) before_rename(destination);
        if (destination == fault_destination && install_failures > 0) {
            --install_failures;
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        }
        const std::map<archive::ArchiveRemoteHandle, FileObject>::const_iterator handle_it =
            handles.find(handle);
        if (handle_it == handles.end() || files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus::rename_rejected(
                files.find(destination) != files.end()
                    ? archive::ARCHIVE_REMOTE_ALREADY_EXISTS
                    : archive::ARCHIVE_REMOTE_NOT_FOUND);
        for (auto source_it = files.begin(); source_it != files.end(); ++source_it) {
            if (source_it->second != handle_it->second) continue;
            if (held_directory(source_it->second)) return archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_FILE_IN_USE);
            files[destination] = source_it->second;
            files.erase(source_it);
            return archive::ArchiveRemoteStatus();
        }
        return archive::ArchiveRemoteStatus::rename_rejected(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        ++unlink_calls;
        if (unlink_error != archive::ARCHIVE_REMOTE_OK) return archive::ArchiveRemoteStatus(unlink_error);
        if (files.count(path) && held_directory(files.at(path))) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        if (files.erase(path) == 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        ++unlink_calls;
        if (unlink_error != archive::ARCHIVE_REMOTE_OK) return archive::ArchiveRemoteStatus(unlink_error);
        const std::map<archive::ArchiveRemoteHandle, FileObject>::const_iterator it =
            handles.find(handle);
        if (it == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        for (auto path = files.begin(); path != files.end(); ++path) {
            if (path->second != it->second) continue;
            if (held_directory(path->second)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
            files.erase(path);
            return archive::ArchiveRemoteStatus();
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

private:
    bool held_directory(const FileObject& object) const {
        if (object->type != archive::ARCHIVE_REMOTE_DIRECTORY) return false;
        for (const auto& handle : handles) if (handle.second == object) return true;
        return false;
    }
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
    FakeTextRemoteFileOps::File& file = ops.file("docs/readme.txt");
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
    FakeTextRemoteFileOps::File& changed = ops.file("docs/readme.txt");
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
    assert(ops.file("docs/readme.txt").bytes == std::vector<uint8_t>({'x', 'y', 'z'}));
}

static void test_save_rejects_changed_change_time_without_mutation() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const archive::SmbTextReadResult initial = read_document(ops);
    ops.file("docs/readme.txt").change_time = initial.fingerprint.change_time_ticks + 1;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    const archive::SmbTextSaveResult result = archive::SmbTextFile(ops).save(request, 71);
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
    assert(!result.committed);
    assert(ops.file("docs/readme.txt").bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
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
    assert(ops.file("docs/readme.txt").bytes == std::vector<uint8_t>({'n', 'e', 'w'}));
    assert(ops.files.size() == 1);
}

static void test_save_authorizes_temp_identity_before_writing_body() {
    FakeTextRemoteFileOps ops;
    document(ops);
    ops.file("docs").type = archive::ARCHIVE_REMOTE_DIRECTORY;
    archive::ArchiveRemoteStat owned_parent;
    assert(ops.stat("docs", &owned_parent).ok() && owned_parent.type == archive::ARCHIVE_REMOTE_DIRECTORY &&
        owned_parent.identity_available && owned_parent.index_number != 0);
    const archive::SmbTextReadResult initial = read_document(ops);
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes.assign({'n', 'e', 'w'});
    request.expected_present = true;
    request.expected = initial.fingerprint;
    request.parent_storage_identity = owned_parent.storage_identity;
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
            assert(ops.file(mapping.temporary_path).bytes.empty());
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
    assert(ops.file("docs/readme.txt").bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
    assert(ops.files.size() == 1);
}

static void test_read_rejects_oversized_and_non_regular_files() {
    FakeTextRemoteFileOps ops;
    document(ops).declared_size = 10ULL * 1024ULL * 1024ULL + 1;
    assert(read_document(ops).code == archive::ARCHIVE_REMOTE_TOO_LARGE);
    ops.file("docs/readme.txt").declared_size = 0;
    ops.file("docs/readme.txt").type = archive::ARCHIVE_REMOTE_SYMLINK;
    assert(read_document(ops).code == archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
}

static void test_handles_remain_bound_to_the_opened_object() {
    FakeTextRemoteFileOps ops;
    document(ops);
    archive::ArchiveRemoteHandle held = archive::kArchiveRemoteInvalidHandle;
    assert(ops.open("docs/readme.txt", archive::ARCHIVE_REMOTE_OPEN_READ, &held).ok());
    archive::ArchiveRemoteStat original;
    assert(ops.stat_handle(held, &original).ok());
    ops.files.erase("docs/readme.txt");
    ops.file("docs/readme.txt").bytes = {'x', 'y', 'z'};
    archive::ArchiveRemoteStat replacement, still_held;
    assert(ops.stat("docs/readme.txt", &replacement).ok());
    assert(ops.stat_handle(held, &still_held).ok());
    assert(original.index_number != replacement.index_number && original.index_number == still_held.index_number);
    uint8_t bytes[3] = {0, 0, 0};
    size_t actual = 0;
    assert(ops.pread(held, bytes, 3, 0, &actual).ok() && actual == 3);
    assert(std::vector<uint8_t>(bytes, bytes + 3) == std::vector<uint8_t>({'a', 'b', 'c'}));
    assert(ops.unlink_handle(held).code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    assert(ops.file("docs/readme.txt").bytes == std::vector<uint8_t>({'x', 'y', 'z'}));
    assert(ops.close(&held).ok() && ops.handles.empty());
    std::printf("S4_NATIVE_FIXTURE status=PASS unique_identity=1 object_bound=1 handles=0\n");
    std::fflush(stdout);
}

static void test_confirmed_absence_rejects_original_a_reappearing() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const auto initial = read_document(ops);
    assert(initial.code == archive::ARCHIVE_REMOTE_OK);
    const auto original = ops.files.at("docs/readme.txt");
    ops.files.erase("docs/readme.txt");
    // 原对象本身重现：不是只造一份相同内容、却换了身份的新对象。
    ops.files["docs/readme.txt"] = original;
    const auto before_bytes = original->bytes;
    const uint64_t before_identity = original->index;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes = {'n', 'e', 'w'};
    request.expected_present = true;
    request.expected = initial.fingerprint;
    request.force = true;
    request.force_expected = archive::SmbTextFingerprint();
    const auto result = archive::SmbTextFile(ops).save(request, 901);
    const auto current = ops.files.find(request.path);
    const bool exists = current != ops.files.end();
    std::printf("S4_NATIVE_RESULT id=N02 code=%d committed=%d create=%zu write=%zu rename=%zu unlink=%zu handles=%zu before_size=%zu current_exists=%d current_size=%zu bytes_equal=%d before_identity=%llu current_identity=%llu\n",
        result.code, result.committed, ops.create_calls, ops.write_calls, ops.rename_calls, ops.unlink_calls, ops.handles.size(),
        before_bytes.size(), exists, exists ? current->second->bytes.size() : 0,
        exists && current->second->bytes == before_bytes, static_cast<unsigned long long>(before_identity),
        static_cast<unsigned long long>(exists ? current->second->index : 0));
    std::fflush(stdout);
    assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED && !result.committed);
    assert(ops.files.at(request.path)->bytes == before_bytes && ops.files.at(request.path)->index == before_identity);
    assert(ops.create_calls == 0 && ops.write_calls == 0 && ops.rename_calls == 0 && ops.unlink_calls == 0);
    assert(result.residual_paths.empty() && ops.handles.empty());
}

static void test_confirmed_absence_creates_when_still_missing() {
    FakeTextRemoteFileOps ops;
    document(ops);
    const auto initial = read_document(ops);
    assert(initial.code == archive::ARCHIVE_REMOTE_OK);
    ops.files.erase("docs/readme.txt");
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes = {'n', 'e', 'w'};
    request.expected_present = true;
    request.expected = initial.fingerprint;
    request.force = true;
    request.force_expected = archive::SmbTextFingerprint();
    const auto result = archive::SmbTextFile(ops).save(request, 902);
    std::printf("S4_NATIVE_RESULT id=N01 code=%d committed=%d create=%zu rename=%zu handles=%zu\n",
        result.code, result.committed, ops.create_calls, ops.rename_calls, ops.handles.size());
    std::fflush(stdout);
    assert(result.code == archive::ARCHIVE_REMOTE_OK && result.committed);
    assert(ops.files.size() == 1 && ops.files.count(request.path) == 1);
    assert(ops.files.at(request.path)->bytes == request.bytes && ops.files.at(request.path)->index != initial.fingerprint.index_number);
    assert(result.residual_paths.empty() && ops.handles.empty());
}

static void test_effective_authorization_rejects_other_versions() {
    for (int kind = 0; kind < 3; ++kind) {
        FakeTextRemoteFileOps ops;
        document(ops);
        const auto baseline = read_document(ops);
        const auto original = ops.files.at("docs/readme.txt");
        ops.files.erase("docs/readme.txt");
        ops.file("docs/readme.txt").bytes = kind == 0 ? std::vector<uint8_t>({'a', 'b', 'c'}) : std::vector<uint8_t>({'x', 'y', 'z'});
        const auto confirmed = read_document(ops);
        assert(confirmed.fingerprint.index_number != baseline.fingerprint.index_number);
        if (kind == 2) ops.files["docs/readme.txt"] = original;
        const auto before = ops.files.at("docs/readme.txt");
        const auto bytes = before->bytes;
        const auto index = before->index;
        archive::SmbTextSaveRequest request;
        request.path = "docs/readme.txt"; request.bytes = {'n', 'e', 'w'};
        request.expected_present = true; request.expected = baseline.fingerprint;
        request.force = true;
        if (kind == 2) request.force_expected = confirmed.fingerprint;
        const auto result = archive::SmbTextFile(ops).save(request, 950 + kind);
        std::printf("S4_N02_EXTRA kind=%d code=%d committed=%d handles=%zu\n", kind, result.code, result.committed, ops.handles.size());
        std::fflush(stdout);
        assert(result.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED && !result.committed);
        assert(ops.files.at(request.path) == before && before->bytes == bytes && before->index == index);
        assert(ops.create_calls == 0 && ops.write_calls == 0 && ops.rename_calls == 0 && ops.unlink_calls == 0);
        assert(result.residual_paths.empty() && ops.handles.empty());
    }
}

static void test_create_recovery_mapping_for_initial_and_confirmed_absence() {
    for (int kind = 0; kind < 2; ++kind) {
        FakeTextRemoteFileOps ops;
        ops.file("/").type = archive::ARCHIVE_REMOTE_DIRECTORY;
        ops.file("/docs").type = archive::ARCHIVE_REMOTE_DIRECTORY;
        archive::SmbTextSaveRequest request;
        request.path = "/docs/readme.txt"; request.bytes = {'n', 'e', 'w'};
        if (kind == 1) {
            ops.file(request.path).bytes = {'a', 'b', 'c'};
            const auto initial = archive::SmbTextFile(ops).read(request.path);
            assert(initial.code == archive::ARCHIVE_REMOTE_OK);
            request.expected_present = true; request.expected = initial.fingerprint; request.force = true;
            ops.files.erase(request.path);
        }
        archive::ArchiveRemoteStat parent;
        assert(ops.stat("/docs", &parent).ok());
        archive::SmbDirectoryGuardExpectation expected;
        expected.index_available = true; expected.index_number = parent.index_number; expected.storage_identity = parent.storage_identity;
        archive::SmbDirectoryHandleGuard guard(ops);
        assert(guard.acquire("/", "docs", expected, false).code == archive::ARCHIVE_REMOTE_OK);
        archive::ArchiveRemoteStat held;
        assert(ops.stat_handle(guard.handles().back(), &held).ok());
        request.parent_storage_identity = held.storage_identity;
        std::vector<int> phases;
        request.recovery_phase_writer = [&](int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) {
            phases.push_back(phase);
            assert(!mapping.had_original && mapping.original_size == 0 && mapping.original_index_number == 0 &&
                mapping.original_mtime_ticks == 0 && mapping.original_change_time_ticks == 0 && mapping.original_sha256 == std::string(64, '0'));
            archive::ArchiveRemoteStat current;
            assert(ops.stat(phase == 3 ? mapping.final_path : mapping.temporary_path, &current).ok());
            assert(current.storage_identity == held.storage_identity && current.index_number == mapping.index_number);
            return archive::ARCHIVE_REMOTE_OK;
        };
        const auto result = archive::SmbTextFile(ops).save(request, 960 + kind);
        std::printf("S4_N01_EXTRA kind=%d code=%d committed=%d phases=%zu\n", kind, result.code, result.committed, phases.size());
        std::fflush(stdout);
        assert(result.code == archive::ARCHIVE_REMOTE_OK && result.committed);
        assert(phases == std::vector<int>({1, 2, 3}));
        assert(ops.files.size() == 3 && ops.file(request.path).bytes == request.bytes && result.residual_paths.empty());
        guard.release(); assert(ops.handles.empty());
    }
}

static void bind_owned_parent(FakeTextRemoteFileOps& ops, archive::SmbTextSaveRequest& request) {
    ops.file("docs").type = archive::ARCHIVE_REMOTE_DIRECTORY;
    archive::ArchiveRemoteStat parent;
    assert(ops.stat("docs", &parent).ok() && parent.type == archive::ARCHIVE_REMOTE_DIRECTORY && parent.index_number != 0);
    request.parent_storage_identity = parent.storage_identity;
}

static void test_parent_guard_and_temporary_storage() {
    for (int kind = 0; kind < 4; ++kind) {
        FakeTextRemoteFileOps ops;
        ops.file("/").type = archive::ARCHIVE_REMOTE_DIRECTORY;
        ops.file("/docs").type = archive::ARCHIVE_REMOTE_DIRECTORY;
        archive::ArchiveRemoteStat parent;
        assert(ops.stat("/docs", &parent).ok());
        archive::SmbDirectoryGuardExpectation expected;
        expected.index_available = true;
        expected.index_number = parent.index_number;
        expected.storage_identity = parent.storage_identity;
        if (kind == 0) ++ops.file("/docs").index;
        if (kind == 1) ops.file("/docs").storage = std::string(64, 'b');
        archive::SmbDirectoryHandleGuard guard(ops);
        const auto acquired = guard.acquire("/", "docs", expected, false);
        if (kind < 2) {
            assert(acquired.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED && !guard.held());
            assert(ops.create_calls == 0 && ops.write_calls == 0 && ops.rename_calls == 0 && ops.unlink_calls == 0 && ops.handles.empty());
            continue;
        }
        assert(acquired.code == archive::ARCHIVE_REMOTE_OK && guard.held());
        archive::ArchiveRemoteStat held;
        assert(ops.stat_handle(guard.handles().back(), &held).ok());
        assert(ops.rename("/docs", "/moved").code == archive::ARCHIVE_REMOTE_FILE_IN_USE);
        assert(ops.unlink("/docs").code == archive::ARCHIVE_REMOTE_FILE_IN_USE);
        archive::SmbTextSaveRequest request;
        request.path = "/docs/readme.txt";
        request.bytes = {'n', 'e', 'w'};
        request.parent_storage_identity = held.storage_identity;
        request.recovery_phase_writer = [](int, const archive::ArchiveRecoveryMarkerMapping&) { return archive::ARCHIVE_REMOTE_OK; };
        if (kind == 3) ops.created_storage = std::string(64, 'b');
        const auto result = archive::SmbTextFile(ops).save(request, 910 + kind);
        std::printf("S4_N03 kind=%d code=%d committed=%d residuals=%zu\n", kind, result.code, result.committed, result.residual_paths.size());
        std::fflush(stdout);
        assert(result.code == (kind == 3 ? archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED : archive::ARCHIVE_REMOTE_OK));
        assert(result.committed == (kind == 2));
        assert((ops.files.count(request.path) == 1) == (kind == 2));
        assert(result.residual_paths.empty());
        guard.release();
        assert(ops.handles.empty());
    }
}

static void test_create_install_races_preserve_foreign_target() {
    for (int kind = 0; kind < 2; ++kind) {
        FakeTextRemoteFileOps ops;
        archive::SmbTextSaveRequest request;
        request.path = "docs/readme.txt";
        request.bytes = {'n', 'e', 'w'};
        FakeTextRemoteFileOps::FileObject foreign;
        auto appear = [&]() {
            ops.file(request.path).bytes = {'B', 'B', 'B'};
            foreign = ops.files.at(request.path);
        };
        size_t stats = 0;
        if (kind == 0) ops.before_rename = [&](const std::string& destination) {
            if (destination == request.path && !foreign) appear();
        };
        else ops.before_stat = [&](const std::string& path) {
            if (path == request.path && ++stats == 2) appear();
        };
        const auto result = archive::SmbTextFile(ops).save(request, 920 + kind);
        std::printf("S4_N04 kind=%d code=%d committed=%d residuals=%zu\n", kind, result.code, result.committed, result.residual_paths.size());
        std::fflush(stdout);
        assert(result.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS && !result.committed);
        assert(foreign && ops.files.at(request.path) == foreign && foreign->bytes == std::vector<uint8_t>({'B', 'B', 'B'}));
        assert(ops.files.size() == 1 && result.residual_paths.empty() && ops.handles.empty());
    }
}

static void test_text_create_reports_possible_residual() {
    FakeTextRemoteFileOps ops;
    ops.create_result_uncertain = true;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes = {'n', 'e', 'w'};
    const auto result = archive::SmbTextFile(ops).save(request, 929);
    const std::string temporary = "docs/.readme.txt.mpv-extract-929.tmp";
    assert(result.code == archive::ARCHIVE_REMOTE_TIMEOUT && !result.committed);
    assert(result.residual_paths == std::vector<std::string>({temporary}));
    assert(ops.files.count(temporary) == 1 && ops.files.count(request.path) == 0);
    assert(ops.write_calls == 0 && ops.unlink_calls == 0 && ops.handles.empty());
}

static void test_text_backup_unconfirmed_reports_paths_and_keeps_prepared_phase() {
    FakeTextRemoteFileOps ops;
    const auto original = document(ops).bytes;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt";
    request.bytes = {'n', 'e', 'w'};
    request.expected_present = true;
    request.expected = read_document(ops).fingerprint;
    bind_owned_parent(ops, request);
    const std::string backup = "docs/.readme.txt.mpv-extract-928.bak";
    std::vector<int> phases;
    request.recovery_phase_writer = [&](int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) {
        assert(mapping.backup_path == backup);
        phases.push_back(phase);
        return archive::ARCHIVE_REMOTE_OK;
    };
    ops.fault_destination = backup;
    ops.install_failures = 1;
    const auto result = archive::SmbTextFile(ops).save(request, 928);
    assert(!result.committed && result.code == archive::ARCHIVE_REMOTE_NETWORK);
    assert(result.residual_paths == std::vector<std::string>({request.path, backup}));
    assert(phases == std::vector<int>({1, 2}));
    assert(ops.files.at(request.path)->bytes == original && ops.handles.empty());
    assert(ops.rename_calls == 1 && ops.unlink_calls == 1);
}

static void test_create_failures_and_update_rollback() {
    for (int kind = 0; kind < 5; ++kind) {
        FakeTextRemoteFileOps ops;
        archive::SmbTextSaveRequest request;
        request.path = "docs/readme.txt";
        request.bytes = {'n', 'e', 'w'};
        bind_owned_parent(ops, request);
        std::vector<int> phases;
        std::string temporary;
        request.recovery_phase_writer = [&](int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) {
            phases.push_back(phase); temporary = mapping.temporary_path;
            assert(!mapping.had_original && mapping.original_size == 0 && mapping.original_index_number == 0 &&
                mapping.original_mtime_ticks == 0 && mapping.original_change_time_ticks == 0 && mapping.original_sha256 == std::string(64, '0'));
            return (kind == 1 && phase == 1) || (kind == 2 && phase == 2) ? archive::ARCHIVE_REMOTE_NETWORK : archive::ARCHIVE_REMOTE_OK;
        };
        if (kind == 0 || kind == 4) ops.write_error = archive::ARCHIVE_REMOTE_TIMEOUT;
        if (kind == 3) { ops.fault_destination = request.path; ops.install_failures = 1; }
        if (kind == 4) ops.unlink_error = archive::ARCHIVE_REMOTE_NETWORK;
        const auto result = archive::SmbTextFile(ops).save(request, 930 + kind);
        std::printf("S4_N05 kind=%d code=%d committed=%d residuals=%zu\n", kind, result.code, result.committed, result.residual_paths.size());
        std::fflush(stdout);
        assert(result.code == ((kind == 0 || kind == 4) ? archive::ARCHIVE_REMOTE_TIMEOUT : archive::ARCHIVE_REMOTE_NETWORK));
        assert(!result.committed && ops.files.count(request.path) == 0 && ops.handles.empty());
        assert(phases == ((kind == 2 || kind == 3) ? std::vector<int>({1, 2}) : std::vector<int>({1})));
        if (kind == 3 || kind == 4) {
            assert(result.residual_paths == std::vector<std::string>({temporary}) && ops.files.count(temporary) == 1);
        } else assert(result.residual_paths.empty() && ops.files.size() == 1);
    }
    FakeTextRemoteFileOps ops;
    const auto original = document(ops).bytes;
    const auto initial = read_document(ops);
    const auto identity = ops.files.at("docs/readme.txt")->index;
    archive::SmbTextSaveRequest request;
    request.path = "docs/readme.txt"; request.bytes = {'n', 'e', 'w'};
    request.expected_present = true; request.expected = initial.fingerprint;
    ops.fault_destination = request.path; ops.install_failures = 1;
    const auto result = archive::SmbTextFile(ops).save(request, 939);
    assert(result.code == archive::ARCHIVE_REMOTE_NETWORK && !result.committed);
    assert(ops.files.size() == 2 && ops.files.at(request.path)->bytes == original && ops.files.at(request.path)->index == identity);
    const std::string temporary = "docs/.readme.txt.mpv-extract-939.tmp";
    assert(result.residual_paths == std::vector<std::string>({temporary}) &&
           ops.files.at(temporary)->bytes == request.bytes && ops.handles.empty());
}

static void test_committed_failures_preserve_commit_and_real_residuals() {
    for (int kind = 0; kind < 4; ++kind) {
        FakeTextRemoteFileOps ops;
        archive::SmbTextSaveRequest request;
        request.path = "docs/readme.txt"; request.bytes = {'n', 'e', 'w'};
        if (kind == 1 || kind == 2) {
            document(ops); request.expected_present = true; request.expected = read_document(ops).fingerprint;
        }
        bind_owned_parent(ops, request);
        std::string backup;
        std::vector<int> phases;
        request.recovery_phase_writer = [&](int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) {
            phases.push_back(phase); backup = mapping.backup_path;
            if (phase == 3 && kind == 2) ops.unlink_error = archive::ARCHIVE_REMOTE_NETWORK;
            if (phase == 3 && kind == 3) ops.read_error = archive::ARCHIVE_REMOTE_NETWORK;
            return phase == 3 && kind < 2 ? archive::ARCHIVE_REMOTE_NETWORK : archive::ARCHIVE_REMOTE_OK;
        };
        const auto result = archive::SmbTextFile(ops).save(request, 940 + kind);
        std::printf("S4_N06 kind=%d code=%d committed=%d residuals=%zu\n", kind, result.code, result.committed, result.residual_paths.size());
        std::fflush(stdout);
        assert(result.code == archive::ARCHIVE_REMOTE_NETWORK && result.committed);
        assert(phases == std::vector<int>({1, 2, 3}) && ops.files.at(request.path)->bytes == request.bytes && ops.handles.empty());
        if (kind == 1 || kind == 2) {
            assert(result.residual_paths == std::vector<std::string>({backup}) && ops.files.count(backup) == 1);
            assert(ops.files.at(backup)->bytes == std::vector<uint8_t>({'a', 'b', 'c'}));
        } else assert(result.residual_paths.empty() && ops.files.count(backup) == 0);
        assert(result.fingerprint.type == (kind == 3 ? archive::ARCHIVE_REMOTE_OTHER : archive::ARCHIVE_REMOTE_REGULAR_FILE));
    }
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
    std::printf("S4_NATIVE_LEGACY status=PASS cases=9\n");
    test_handles_remain_bound_to_the_opened_object();
    std::printf("S4_NATIVE_CASE id=N02 status=START\n");
    std::fflush(stdout);
    test_confirmed_absence_rejects_original_a_reappearing();
    std::printf("S4_NATIVE_CASE id=N02 status=PASS\n");
    std::printf("S4_NATIVE_CASE id=N01 status=START\n");
    std::fflush(stdout);
    test_confirmed_absence_creates_when_still_missing();
    std::printf("S4_NATIVE_CASE id=N01 status=PASS\n");
    test_effective_authorization_rejects_other_versions();
    test_create_recovery_mapping_for_initial_and_confirmed_absence();
    test_parent_guard_and_temporary_storage();
    std::printf("S4_NATIVE_CASE id=N03 status=PASS\n");
    test_create_install_races_preserve_foreign_target();
    std::printf("S4_NATIVE_CASE id=N04 status=PASS\n");
    test_text_create_reports_possible_residual();
    test_text_backup_unconfirmed_reports_paths_and_keeps_prepared_phase();
    test_create_failures_and_update_rollback();
    std::printf("S4_NATIVE_CASE id=N05 status=PASS\n");
    test_committed_failures_preserve_commit_and_real_residuals();
    std::printf("S4_NATIVE_CASE id=N06 status=PASS\n");
    return 0;
}
