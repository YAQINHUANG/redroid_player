#include "qa_seam.h"
#include "archive_recovery_marker.h"
#include "archive_sha256.h"
#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <memory>
#include <functional>
#include <chrono>
#include <thread>
#include <string>
#include <tuple>
#include <vector>
#include <sys/stat.h>
#include <unistd.h>
namespace {
class QaRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct Item {
        Item() : bytes(), identity(0), mtime(1), change_time(2), storage(64, 'a') {}
        std::vector<uint8_t> bytes;
        uint64_t identity, mtime, change_time;
        std::string storage;
    };
    typedef std::shared_ptr<Item> ItemObject;
    std::map<std::string, ItemObject> files;
    std::map<archive::ArchiveRemoteHandle, ItemObject> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    uint64_t next_identity = 100;
    int unlink_error = archive::ARCHIVE_REMOTE_OK;
    int rename_error = archive::ARCHIVE_REMOTE_OK;
    std::vector<std::string> deleted_paths;

    void put(const std::string& path, const std::vector<uint8_t>& bytes) {
        ItemObject object = std::make_shared<Item>();
        object->bytes = bytes; object->identity = next_identity++;
        files[path] = object;
    }
    Item& item(const std::string& path) { return *files.at(path); }
    archive::ArchiveRemoteStatus open(const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.count(path) != 0;
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) put(path, {});
        if (flags & archive::ARCHIVE_REMOTE_OPEN_TRUNCATE) item(path).bytes.clear();
        *handle = next_handle++; handles[*handle] = files.at(path);
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus pread(archive::ArchiveRemoteHandle handle, uint8_t* bytes,
            size_t requested, uint64_t offset, size_t* actual) override {
        if (!bytes || !actual || !handles.count(handle)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const auto& value = handles.at(handle)->bytes;
        *actual = offset >= value.size() ? 0 : std::min(requested, value.size() - static_cast<size_t>(offset));
        if (*actual) std::memcpy(bytes, value.data() + offset, *actual);
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus write(archive::ArchiveRemoteHandle handle, const uint8_t* bytes,
            size_t requested, uint64_t offset, size_t* actual) override {
        if (!bytes || !actual || !handles.count(handle)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        auto& value = handles.at(handle)->bytes;
        if (offset + requested > value.size()) value.resize(static_cast<size_t>(offset + requested));
        std::memcpy(value.data() + offset, bytes, requested); *actual = requested;
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handles.erase(*handle); *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus stat(const std::string& path, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (!files.count(path)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(item(path), result); return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus stat_handle(archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result || !handles.count(handle)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        fill_stat(*handles.at(handle), result); return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus rename_handle_no_replace(archive::ArchiveRemoteHandle handle, const std::string& destination) override {
        if (!handles.count(handle)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (rename_error != archive::ARCHIVE_REMOTE_OK) return archive::ArchiveRemoteStatus(rename_error);
        if (files.count(destination)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        for (auto source = files.begin(); source != files.end(); ++source) {
            if (source->second != handles.at(handle)) continue;
            files[destination] = source->second; files.erase(source); return archive::ArchiveRemoteStatus();
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }
    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        if (!handles.count(handle)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        for (auto path = files.begin(); path != files.end(); ++path) {
            if (path->second != handles.at(handle)) continue;
            return unlink(path->first);
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }
    archive::ArchiveRemoteStatus mkdir(const std::string&) override { return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL); }
    archive::ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) override {
        if (rename_error != archive::ARCHIVE_REMOTE_OK) return archive::ArchiveRemoteStatus(rename_error);
        if (!files.count(source)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files.count(destination)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = files.at(source); files.erase(source); return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        if (unlink_error != archive::ARCHIVE_REMOTE_OK) return archive::ArchiveRemoteStatus(unlink_error);
        if (!files.count(path)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        deleted_paths.push_back(path); files.erase(path); return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus rmdir(const std::string&) override { return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL); }
private:
    static void fill_stat(const Item& item, archive::ArchiveRemoteStat* result) {
        *result = archive::ArchiveRemoteStat(); result->exists = true;
        result->type = archive::ARCHIVE_REMOTE_REGULAR_FILE; result->size = item.bytes.size();
        result->identity_available = true; result->index_number = item.identity;
        result->mtime_available = true; result->mtime_ticks_since_1601 = item.mtime;
        result->change_time_available = true; result->change_time_ticks_since_1601 = item.change_time;
        result->storage_identity = item.storage;
    }
};
std::string recovery_sha256(QaRemoteFileOps& ops, const std::string& path) {
    archive::ArchiveRemoteHandle handle = archive::kArchiveRemoteInvalidHandle;
    assert(ops.open(path, archive::ARCHIVE_REMOTE_OPEN_READ, &handle).ok());
    archive::ArchiveRemoteStat stat;
    assert(ops.stat_handle(handle, &stat).ok());
    std::string result;
    assert(archive::archive_sha256_handle(ops, handle, stat.size, &result).ok());
    assert(ops.close(&handle).ok());
    return result;
}

archive::ArchiveRecoveryMarkerMapping recovery_mapping(
        QaRemoteFileOps& ops,
        const std::string& temporary,
        const std::string& final_path,
        const std::string& backup,
        bool had_original,
        const std::string& original_path) {
    archive::ArchiveRecoveryMarkerMapping mapping;
    mapping.temporary_path = temporary;
    mapping.final_path = final_path;
    mapping.backup_path = backup;
    mapping.wire_type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
    mapping.complete = true;
    mapping.had_original = had_original;
    archive::ArchiveRemoteStat temporary_stat;
    assert(ops.stat(temporary, &temporary_stat).ok());
    mapping.size = temporary_stat.size;
    mapping.mtime_ticks = temporary_stat.mtime_ticks_since_1601;
    mapping.change_time_ticks = temporary_stat.change_time_ticks_since_1601;
    mapping.index_number = temporary_stat.index_number;
    mapping.sha256 = recovery_sha256(ops, temporary);
    mapping.original_size = 0;
    mapping.original_mtime_ticks = 0;
    mapping.original_change_time_ticks = 0;
    mapping.original_index_number = 0;
    mapping.original_sha256 = std::string(64, '0');
    if (had_original) {
        archive::ArchiveRemoteStat original_stat;
        assert(ops.stat(original_path, &original_stat).ok());
        mapping.original_size = original_stat.size;
        mapping.original_mtime_ticks = original_stat.mtime_ticks_since_1601;
        mapping.original_change_time_ticks = original_stat.change_time_ticks_since_1601;
        mapping.original_index_number = original_stat.index_number;
        mapping.original_sha256 = recovery_sha256(ops, original_path);
    }
    return mapping;
}

archive::ArchiveRecoveryMarkerRequest recovery_request(
        int phase,
        const std::string& token,
        const archive::ArchiveRecoveryMarkerMapping& mapping) {
    archive::ArchiveRecoveryMarkerRequest request;
    request.root_id = 9;
    request.directory = "Movies";
    request.token = token;
    request.session_epoch = 10;
    request.generation = 11;
    request.phase = phase;
    request.kind = 2;
    request.storage_identity = std::string(64, 'a');
    request.mappings.push_back(mapping);
    return request;
}


class GuardedOps : public QaRemoteFileOps {
public:
    std::map<archive::ArchiveRemoteHandle, std::string> directories;
    std::map<archive::ArchiveRemoteHandle, int> flags;
    unsigned writes = 0;
    unsigned renames = 0, unlinks = 0;
    uint64_t directory_index = 42;
    std::string directory_storage = std::string(64, 'a');
    bool deny_read_write = false;
    bool marker_is_directory = false;
    bool fail_read = false, fail_write = false, short_write = false, fail_close = false;
    bool fail_readback = false, tail_written = false;
    std::function<void()> after_read;
    std::vector<int> file_open_flags;
    archive::ArchiveRemoteStatus open(const std::string& path, int mode, archive::ArchiveRemoteHandle* out) override {
        if (mode & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) {
            assert(path == "/" || path == "/g1-owned");
            *out = next_handle++; directories[*out] = path;
            return archive::ArchiveRemoteStatus();
        }
        file_open_flags.push_back(mode);
        if (deny_read_write && (mode & archive::ARCHIVE_REMOTE_OPEN_READ) && (mode & archive::ARCHIVE_REMOTE_OPEN_WRITE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PERMISSION_DENIED);
        const auto status = QaRemoteFileOps::open(path, mode, out);
        if (status.ok()) flags[*out] = mode;
        return status;
    }
    archive::ArchiveRemoteStatus stat_handle(archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* out) override {
        if (!directories.count(handle)) {
            const auto status = QaRemoteFileOps::stat_handle(handle, out);
            if (status.ok() && marker_is_directory) { out->is_directory = true; out->type = archive::ARCHIVE_REMOTE_DIRECTORY; }
            return status;
        }
        *out = archive::ArchiveRemoteStat(); out->exists = true; out->is_directory = true;
        out->type = archive::ARCHIVE_REMOTE_DIRECTORY; out->identity_available = true;
        out->index_number = directories.at(handle) == "/" ? 1 : directory_index;
        out->storage_identity = directory_storage;
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus pread(archive::ArchiveRemoteHandle h, uint8_t* bytes, size_t size, uint64_t offset, size_t* actual) override {
        assert(flags.at(h) & archive::ARCHIVE_REMOTE_OPEN_READ);
        if (fail_read || (fail_readback && tail_written)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        const auto status = QaRemoteFileOps::pread(h, bytes, size, offset, actual);
        if (after_read) { const auto callback = after_read; after_read = nullptr; callback(); }
        return status;
    }
    archive::ArchiveRemoteStatus write(archive::ArchiveRemoteHandle h, const uint8_t* bytes, size_t size, uint64_t offset, size_t* actual) override {
        assert(flags.at(h) & archive::ARCHIVE_REMOTE_OPEN_WRITE);
        ++writes;
        if (fail_write) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        if (short_write) { *actual = 0; return archive::ArchiveRemoteStatus(); }
        const auto status = QaRemoteFileOps::write(h, bytes, size, offset, actual);
        if (status.ok() && size == 1) tail_written = true;
        return status;
    }
    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* h) override {
        flags.erase(*h);
        if (directories.erase(*h)) { *h = archive::kArchiveRemoteInvalidHandle; return archive::ArchiveRemoteStatus(); }
        const auto status = QaRemoteFileOps::close(h);
        return fail_close ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK) : status;
    }
    archive::ArchiveRemoteStatus rename(const std::string& from, const std::string& to) override {
        ++renames; return QaRemoteFileOps::rename(from, to);
    }
    archive::ArchiveRemoteStatus rename_handle_no_replace(archive::ArchiveRemoteHandle h, const std::string& to) override {
        ++renames; return QaRemoteFileOps::rename_handle_no_replace(h, to);
    }
    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        ++unlinks; return QaRemoteFileOps::unlink(path);
    }
    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle h) override {
        ++unlinks; return QaRemoteFileOps::unlink_handle(h);
    }
};
using Snapshot = std::map<std::string, std::tuple<std::vector<uint8_t>, uint64_t, uint64_t, uint64_t, std::string> >;
Snapshot snapshot(const GuardedOps& ops) {
    Snapshot result;
    result["/"] = std::make_tuple(std::vector<uint8_t>(), uint64_t(1), uint64_t(0), uint64_t(0), ops.directory_storage);
    result["/g1-owned"] = std::make_tuple(std::vector<uint8_t>(), ops.directory_index, uint64_t(0), uint64_t(0), ops.directory_storage);
    for (const auto& pair : ops.files) {
        const auto& object = *pair.second;
        result[pair.first] = std::make_tuple(object.bytes, object.identity, object.mtime, object.change_time, object.storage);
    }
    return result;
}
struct Fixture {
    GuardedOps ops;
    archive::ArchiveRecoveryMarkerRequest request;
    archive::ArchiveRecoveryMarkerResult written;
    archive::qa::MarkerTamperBinding binding;
    std::string owner = std::string(32, 'a');
    explicit Fixture(const std::string& key) {
        const std::string token(32, '5'), temp = "g1-owned/." + token + ".tmp";
        ops.put(temp, {1, 2, 3}); ops.put("g1-owned/foreign.keep", {9, 8, 7});
        request = recovery_request(2, token, recovery_mapping(ops, temp, "g1-owned/new.txt", "g1-owned/." + token + ".bak", false, temp));
        request.directory = "g1-owned";
        written = archive::ArchiveRecoveryMarker::write(ops, key, request);
        assert(written.code == archive::ARCHIVE_REMOTE_OK);
        binding.expected = request; binding.directory.index_available = true;
        binding.directory.index_number = 42; binding.directory.storage_identity = request.storage_identity;
        assert(ops.stat(written.marker_path, &binding.marker).ok());
        binding.marker_sha256 = written.marker_sha256;
    }
};
void test_legal_marker_recovery(const std::string& key) {
    Fixture f(key);
    const auto foreign = f.ops.item("g1-owned/foreign.keep");
    const auto result = archive::ArchiveRecoveryMarker::recover(f.ops, key, f.request, f.written.marker_sha256);
    assert(result.code == 0 && result.residual_paths.empty());
    assert(f.ops.files.size() == 1 && f.ops.item("g1-owned/foreign.keep").bytes == foreign.bytes);
    assert(f.ops.handles.empty() && f.ops.directories.empty());
    std::puts("G1_CASE legal_marker_recovery PASS"); std::fflush(stdout);
}
void test_armed_marker_mutation(const std::string& key) {
    Fixture f(key);
    assert(archive::qa::begin_session(f.owner, f.request.directory, true));
    const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
    assert(!cap.empty() && archive::qa::is_armed(f.owner, cap));
    archive::SmbDirectoryHandleGuard guard(f.ops);
    assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0 && guard.held());
    const auto original = snapshot(f.ops);
    const auto old_marker = f.ops.item(f.written.marker_path).bytes;
    const int hook = archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256);
    const auto mutated = snapshot(f.ops);
    const auto result = archive::ArchiveRecoveryMarker::recover(f.ops, key, f.request, f.written.marker_sha256);
    std::printf("G1_OBSERVATION hook=%d recovery=%d changed=%d armed=%d\n", hook, result.code, original != mutated, archive::qa::is_armed(f.owner, cap));
    std::fflush(stdout);
    // 合法授权摘要必须保持原值；真实恢复负责拒绝被改写的 marker。
    assert(result.code == archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    assert(!archive::qa::is_armed(f.owner, cap));
    auto expected = old_marker; expected.back() ^= 1;
    assert(f.ops.item(f.written.marker_path).bytes == expected && snapshot(f.ops) == mutated);
    auto expected_snapshot = original;
    std::get<0>(expected_snapshot.at(f.written.marker_path)) = expected;
    assert(mutated == expected_snapshot);
    const unsigned baseline = f.ops.writes;
    assert(archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256) == 0);
    assert(f.ops.writes == baseline && snapshot(f.ops) == mutated);
    archive::qa::end_session(f.owner); guard.release();
    assert(f.ops.handles.empty() && f.ops.directories.empty());
    std::puts("G1_CASE armed_marker_mutation PASS");
}
void test_binding_mismatch_has_no_mutation(const std::string& key) {
    for (int kind = 0; kind < 14; ++kind) {
        Fixture f(key);
        assert(archive::qa::begin_session(f.owner, f.request.directory, true));
        const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
        assert(!cap.empty());
        archive::SmbDirectoryHandleGuard guard(f.ops);
        assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0);
        auto request = f.request; auto directory = f.binding.directory;
        std::string sha = f.written.marker_sha256;
        switch (kind) {
            case 0: ++request.root_id; break;
            case 1: request.token = std::string(32, '6'); break;
            case 2: request.directory = "foreign"; break;
            case 3: ++request.session_epoch; break;
            case 4: ++request.generation; break;
            case 5: request.kind = 1; break;
            case 6: request.phase = 3; break;
            case 7: request.storage_identity = std::string(64, 'b'); break;
            case 8: ++directory.index_number; break;
            case 9: directory.storage_identity = std::string(64, 'b'); break;
            case 10: sha = std::string(64, 'b'); break;
            case 11: guard.release(); break;
            case 12: ++f.ops.directory_index; break;
            case 13: f.ops.directory_storage = std::string(64, 'b'); break;
        }
        const auto before = snapshot(f.ops); const auto writes = f.ops.writes;
        archive::qa::before_recover(f.ops, guard, request, directory, sha);
        assert(snapshot(f.ops) == before && f.ops.writes == writes && f.ops.deleted_paths.empty());
        assert(f.ops.renames == 1 && f.ops.unlinks == 0);
        assert(archive::qa::is_armed(f.owner, cap));
        archive::qa::end_session(f.owner); guard.release();
        assert(f.ops.handles.empty() && f.ops.directories.empty());
        std::printf("G1_CASE binding_mismatch_%d PASS\n", kind);
    }
}
void test_remote_identity_and_permission_rejection(const std::string& key) {
    for (int kind = 0; kind < 6; ++kind) {
        Fixture f(key);
        assert(archive::qa::begin_session(f.owner, f.request.directory, true));
        const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
        archive::SmbDirectoryHandleGuard guard(f.ops);
        assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0);
        switch (kind) {
            case 0: ++f.ops.item(f.written.marker_path).identity; break;
            case 1: f.ops.item(f.written.marker_path).storage = std::string(64, 'b'); break;
            case 2: f.ops.item(f.written.marker_path).bytes.push_back(1); break;
            case 3: f.ops.item(f.written.marker_path).bytes.back() ^= 2; break;
            case 4: f.ops.marker_is_directory = true; break;
            case 5: f.ops.deny_read_write = true; break;
        }
        const auto before = snapshot(f.ops); const auto writes = f.ops.writes;
        f.ops.file_open_flags.clear();
        assert(archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256) != 0);
        assert(snapshot(f.ops) == before && f.ops.writes == writes && f.ops.deleted_paths.empty());
        assert(f.ops.renames == 1 && f.ops.unlinks == 0);
        assert(!archive::qa::is_armed(f.owner, cap));
        assert(f.ops.file_open_flags.size() == 1);
        assert(f.ops.file_open_flags[0] == (archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_WRITE));
        archive::qa::end_session(f.owner); guard.release();
        assert(f.ops.handles.empty() && f.ops.directories.empty());
        std::printf("G1_CASE remote_rejection_%d PASS\n", kind);
    }
}
void test_capability_lifecycle_and_arm_validation(const std::string& key) {
    Fixture f(key);
    for (const auto& path : std::vector<std::string>({"", "/", "../g1-owned", "g1-owned/../x", "g1-owned//x", "g1-owned\\x"}))
        assert(!archive::qa::begin_session(f.owner, path, true));
    assert(!archive::qa::begin_session(f.owner, f.request.directory, false));
    assert(archive::qa::begin_session(f.owner, f.request.directory, true));
    assert(archive::qa::arm_marker_tamper(f.owner, f.binding, 0).empty());
    assert(archive::qa::arm_marker_tamper(f.owner, f.binding, 5001).empty());
    auto invalid = f.binding; invalid.expected.directory = "foreign";
    assert(archive::qa::arm_marker_tamper(f.owner, invalid, 2000).empty());
    invalid = f.binding; invalid.marker.identity_available = false;
    assert(archive::qa::arm_marker_tamper(f.owner, invalid, 2000).empty());
    invalid = f.binding; invalid.marker_sha256 = std::string(64, '0');
    assert(archive::qa::arm_marker_tamper(f.owner, invalid, 2000).empty());
    const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
    assert(cap.size() == 32 && cap.find_first_not_of("0123456789abcdef") == std::string::npos);
    archive::qa::revoke(std::string(32, 'b'), cap);
    assert(archive::qa::is_armed(f.owner, cap));
    archive::qa::revoke(f.owner, cap); assert(!archive::qa::is_armed(f.owner, cap));
    const auto expired = archive::qa::arm_marker_tamper(f.owner, f.binding, 1);
    assert(!expired.empty()); std::this_thread::sleep_for(std::chrono::milliseconds(5));
    assert(!archive::qa::is_armed(f.owner, expired));
    archive::SmbDirectoryHandleGuard guard(f.ops);
    assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0);
    const auto before = snapshot(f.ops); const auto writes = f.ops.writes;
    archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256);
    assert(snapshot(f.ops) == before && f.ops.writes == writes && f.ops.unlinks == 0 && f.ops.renames == 1);
    guard.release();
    const auto old = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
    const auto fresh = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
    assert(old != fresh && !archive::qa::is_armed(f.owner, old) && archive::qa::is_armed(f.owner, fresh));
    assert(archive::qa::begin_session(std::string(32, 'b'), f.request.directory, true));
    assert(!archive::qa::is_armed(f.owner, fresh));
    archive::qa::end_session(f.owner);
    const auto current = archive::qa::arm_marker_tamper(std::string(32, 'b'), f.binding, 2000);
    assert(!current.empty()); archive::qa::end_session(std::string(32, 'b'));
    assert(!archive::qa::is_armed(std::string(32, 'b'), current));
    assert(f.ops.handles.empty() && f.ops.directories.empty());
    std::puts("G1_CASE capability_lifecycle PASS");
}
void test_io_errors_preserve_exact_state_and_close_handles(const std::string& key) {
    for (int kind = 0; kind < 5; ++kind) {
        Fixture f(key);
        assert(archive::qa::begin_session(f.owner, f.request.directory, true));
        const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, 2000);
        archive::SmbDirectoryHandleGuard guard(f.ops);
        assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0);
        const auto before = snapshot(f.ops);
        f.ops.fail_read = kind == 0; f.ops.fail_write = kind == 1;
        f.ops.short_write = kind == 2; f.ops.fail_close = kind == 3; f.ops.fail_readback = kind == 4;
        assert(archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256) != 0);
        assert(!archive::qa::is_armed(f.owner, cap) && f.ops.handles.empty());
        auto expected = before;
        if (kind >= 3) std::get<0>(expected.at(f.written.marker_path)).back() ^= 1;
        assert(snapshot(f.ops) == expected);
        assert(f.ops.unlinks == 0 && f.ops.renames == 1);
        f.ops.fail_close = false; guard.release(); archive::qa::end_session(f.owner);
        assert(f.ops.handles.empty() && f.ops.directories.empty());
        std::printf("G1_CASE io_error_%d PASS\n", kind);
    }
}
void test_revoke_new_session_and_expiry_during_read_cancel_the_write(const std::string& key) {
    for (int kind = 0; kind < 3; ++kind) {
        Fixture f(key);
        assert(archive::qa::begin_session(f.owner, f.request.directory, true));
        const auto cap = archive::qa::arm_marker_tamper(f.owner, f.binding, kind == 2 ? 100 : 2000);
        archive::SmbDirectoryHandleGuard guard(f.ops);
        assert(guard.acquire("/", f.request.directory, f.binding.directory, true).code == 0);
        bool callback_ran = false;
        f.ops.after_read = [&] {
            callback_ran = true;
            if (kind == 0) archive::qa::revoke(f.owner, cap);
            if (kind == 1) assert(archive::qa::begin_session(std::string(32, 'b'), f.request.directory, true));
            if (kind == 2) std::this_thread::sleep_for(std::chrono::milliseconds(150));
        };
        const auto before = snapshot(f.ops); const auto writes = f.ops.writes;
        assert(archive::qa::before_recover(f.ops, guard, f.request, f.binding.directory, f.written.marker_sha256) == archive::ARCHIVE_REMOTE_CANCELED);
        assert(callback_ran && snapshot(f.ops) == before && f.ops.writes == writes);
        assert(!archive::qa::is_armed(f.owner, cap));
        assert(f.ops.unlinks == 0 && f.ops.renames == 1);
        archive::qa::end_session(kind == 1 ? std::string(32, 'b') : f.owner); guard.release();
        assert(f.ops.handles.empty() && f.ops.directories.empty());
        std::printf("G1_CASE cancellation_during_read_%d PASS\n", kind);
    }
}
} // namespace
int main() {
    const char* tmp = std::getenv("TMPDIR"); assert(tmp && tmp[0] == '/');
    std::string pattern = std::string(tmp) + "/g1-key-XXXXXX";
    std::vector<char> path(pattern.begin(), pattern.end()); path.push_back(0);
    const int fd = mkstemp(path.data()); assert(fd >= 0);
    const uint8_t key[32] = {1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30,31,32};
    assert(::write(fd, key, sizeof(key)) == static_cast<ssize_t>(sizeof(key))); assert(::close(fd) == 0);
    test_legal_marker_recovery(path.data()); test_armed_marker_mutation(path.data());
    if (!std::getenv("NASPLAYER_G1_CORE_ONLY")) {
        test_binding_mismatch_has_no_mutation(path.data());
        test_remote_identity_and_permission_rejection(path.data());
        test_capability_lifecycle_and_arm_validation(path.data());
        test_io_errors_preserve_exact_state_and_close_handles(path.data());
        test_revoke_new_session_and_expiry_during_read_cancel_the_write(path.data());
    }
    assert(::unlink(path.data()) == 0); return 0;
}
