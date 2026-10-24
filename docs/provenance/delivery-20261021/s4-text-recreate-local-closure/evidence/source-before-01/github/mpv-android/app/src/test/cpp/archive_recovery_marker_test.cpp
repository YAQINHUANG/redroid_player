#include "archive_recovery_marker.h"
#include "archive_sha256.h"

#include <algorithm>
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
#include <sys/stat.h>
#include <unistd.h>
#include <vector>

namespace {

class MarkerRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    std::map<std::string, std::vector<uint8_t> > files;
    std::map<archive::ArchiveRemoteHandle, std::string> handles;
    archive::ArchiveRemoteHandle next_handle = 1;

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.find(path) != files.end();
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) files[path] = std::vector<uint8_t>();
        if (flags & archive::ARCHIVE_REMOTE_OPEN_TRUNCATE) files[path].clear();
        *handle = next_handle++;
        handles[*handle] = path;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!buffer || !actual || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::vector<uint8_t>& value = files[handles[handle]];
        if (offset >= value.size()) {
            *actual = 0;
            return archive::ArchiveRemoteStatus();
        }
        *actual = std::min(requested, value.size() - static_cast<size_t>(offset));
        std::memcpy(buffer, value.data() + offset, *actual);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!buffer || !actual || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::vector<uint8_t>& value = files[handles[handle]];
        if (offset > value.size()) value.resize(static_cast<size_t>(offset));
        if (offset + requested > value.size()) value.resize(static_cast<size_t>(offset + requested));
        std::memcpy(value.data() + offset, buffer, requested);
        *actual = requested;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handles.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& path, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (files.find(path) == files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        result->exists = true;
        result->type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        result->size = files[path].size();
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        if (files.find(source) == files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = files[source];
        files.erase(source);
        return archive::ArchiveRemoteStatus();
    }
    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        return files.erase(path) == 1
            ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }
    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
};

class RecoveryRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct Item {
        Item() : bytes(), identity(0), mtime(1), change_time(2) {}
        std::vector<uint8_t> bytes;
        uint64_t identity;
        uint64_t mtime;
        uint64_t change_time;
    };

    std::map<std::string, Item> files;
    std::map<archive::ArchiveRemoteHandle, std::string> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    uint64_t next_identity = 100;

    void put(const std::string& path, const std::vector<uint8_t>& bytes) {
        Item item;
        item.bytes = bytes;
        item.identity = next_identity++;
        files[path] = item;
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files.find(path) != files.end();
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) && exists)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (!exists && !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (!exists) {
            Item item;
            item.identity = next_identity++;
            files[path] = item;
        }
        if (flags & archive::ARCHIVE_REMOTE_OPEN_TRUNCATE) files[path].bytes.clear();
        *handle = next_handle++;
        handles[*handle] = path;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles.find(handle);
        if (!buffer || !actual || found == handles.end() || files.find(found->second) == files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::vector<uint8_t>& value = files[found->second].bytes;
        if (offset >= value.size()) {
            *actual = 0;
            return archive::ArchiveRemoteStatus();
        }
        *actual = std::min(requested, value.size() - static_cast<size_t>(offset));
        std::memcpy(buffer, value.data() + offset, *actual);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles.find(handle);
        if (!buffer || !actual || found == handles.end() || files.find(found->second) == files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::vector<uint8_t>& value = files[found->second].bytes;
        if (offset + requested > value.size()) value.resize(static_cast<size_t>(offset + requested));
        std::memcpy(value.data() + offset, buffer, requested);
        *actual = requested;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handles.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& path, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::map<std::string, Item>::const_iterator found = files.find(path);
        if (found == files.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(found->second, result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles.find(handle);
        if (found == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        return stat(found->second, result);
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle, const std::string& destination) override {
        std::map<archive::ArchiveRemoteHandle, std::string>::iterator found = handles.find(handle);
        if (found == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        std::map<std::string, Item>::iterator source = files.find(found->second);
        if (source == files.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        files[destination] = source->second;
        files.erase(source);
        found->second = destination;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles.find(handle);
        if (found == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        return files.erase(found->second) == 1
            ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        if (files.find(source) == files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files.find(destination) != files.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files[destination] = files[source];
        files.erase(source);
        for (std::map<archive::ArchiveRemoteHandle, std::string>::iterator it = handles.begin();
                it != handles.end(); ++it) {
            if (it->second == source) it->second = destination;
        }
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        return files.erase(path) == 1
            ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

private:
    static void fill_stat(const Item& item, archive::ArchiveRemoteStat* result) {
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        result->size = item.bytes.size();
        result->identity_available = true;
        result->index_number = item.identity;
        result->mtime_available = true;
        result->mtime_ticks_since_1601 = item.mtime;
        result->change_time_available = true;
        result->change_time_ticks_since_1601 = item.change_time;
        result->storage_identity = std::string(64, 'a');
    }
};

std::string recovery_sha256(RecoveryRemoteFileOps& ops, const std::string& path) {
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
        RecoveryRemoteFileOps& ops,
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

}  // namespace

int main() {
    const char* temp_root = std::getenv("TMPDIR");
    struct stat temp_stat;
    if (!temp_root || temp_root[0] != '/' || ::stat(temp_root, &temp_stat) != 0 || !S_ISDIR(temp_stat.st_mode)) {
        std::fprintf(stderr, "Invalid or missing TMPDIR\n");
        return EXIT_FAILURE;
    }
    const std::string pattern = std::string(temp_root) + "/v19-recovery-key-XXXXXX";
    std::vector<char> key_path_storage(pattern.begin(), pattern.end());
    key_path_storage.push_back('\0');
    char* key_path = key_path_storage.data();
    const int descriptor = mkstemp(key_path);
    if (descriptor < 0) { std::perror("mkstemp"); return EXIT_FAILURE; }
    const uint8_t key[32] = {
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
        17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32};
    assert(write(descriptor, key, sizeof(key)) == static_cast<ssize_t>(sizeof(key)));
    close(descriptor);

    archive::ArchiveRecoveryMarkerRequest request;
    request.root_id = 1;
    request.directory = "Movies";
    request.token = "0123456789abcdef0123456789abcdef";
    request.session_epoch = 2;
    request.generation = 3;
    request.phase = 1;
    request.kind = 2;
    request.storage_identity = std::string(64, 'a');
    archive::ArchiveRecoveryMarkerMapping mapping;
    mapping.temporary_path = "Movies/.0123456789abcdef0123456789abcdef.mpv-extract-note.tmp";
    mapping.final_path = "Movies/note.txt";
    mapping.backup_path = "Movies/.0123456789abcdef0123456789abcdef.mpv-extract-note.bak";
    mapping.wire_type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
    mapping.complete = true;
    mapping.had_original = true;
    mapping.size = 7;
    mapping.mtime_ticks = 8;
    mapping.change_time_ticks = 9;
    mapping.index_number = 10;
    mapping.sha256 = std::string(64, 'b');
    mapping.original_size = 5;
    mapping.original_mtime_ticks = 6;
    mapping.original_change_time_ticks = 7;
    mapping.original_index_number = 11;
    mapping.original_sha256 = std::string(64, 'c');
    request.mappings.push_back(mapping);

    MarkerRemoteFileOps ops;
    const archive::ArchiveRecoveryMarkerResult written =
        archive::ArchiveRecoveryMarker::write(ops, key_path, request);
    assert(written.code == archive::ARCHIVE_REMOTE_OK);
    assert(written.created);
    assert(written.marker_sha256 ==
        "32c4443f92075958f6a6e798183733c39cbbb2f2246ff310f5aca2417bc7e390");
    assert(ops.files.find(written.marker_path) != ops.files.end());
    request.phase = 2;
    const std::string pending_path =
        archive::ArchiveRecoveryMarker::phase_path_for(
            request.directory, request.token, request.phase) + ".pending";
    ops.files[pending_path] = std::vector<uint8_t>(1, 0x5a);
    const archive::ArchiveRecoveryMarkerResult pending_exists =
        archive::ArchiveRecoveryMarker::write(ops, key_path, request);
    assert(pending_exists.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(ops.files[pending_path].size() == 1 && ops.files[pending_path][0] == 0x5a);
    ops.files.erase(pending_path);
    const archive::ArchiveRecoveryMarkerResult prepared =
        archive::ArchiveRecoveryMarker::write(ops, key_path, request);
    assert(prepared.code == archive::ARCHIVE_REMOTE_OK);
    assert(prepared.marker_sha256.size() == 64);
    assert(prepared.marker_sha256 != written.marker_sha256);
    assert(archive::ArchiveRecoveryMarker::remove(ops, request).ok());
    assert(ops.files.find(written.marker_path) == ops.files.end());

    RecoveryRemoteFileOps writing_ops;
    const std::string writing_token = "11111111111111111111111111111111";
    const std::string writing_temp = "Movies/." + writing_token + ".writing.tmp";
    writing_ops.put(writing_temp, std::vector<uint8_t>{1, 2, 3});
    const archive::ArchiveRecoveryMarkerRequest writing_request = recovery_request(
        1, writing_token,
        recovery_mapping(writing_ops, writing_temp, "Movies/writing.txt",
            "Movies/.writing.bak", false, writing_temp));
    const archive::ArchiveRecoveryMarkerResult writing_marker =
        archive::ArchiveRecoveryMarker::write(writing_ops, key_path, writing_request);
    assert(writing_marker.code == archive::ARCHIVE_REMOTE_OK);
    const archive::ArchiveRecoveryOutcome writing_recovery =
        archive::ArchiveRecoveryMarker::recover(
            writing_ops, key_path, writing_request, writing_marker.marker_sha256);
    assert(writing_recovery.code == archive::ARCHIVE_REMOTE_OK);
    assert(writing_recovery.residual_paths.empty());
    assert(writing_ops.files.find(writing_temp) == writing_ops.files.end());

    RecoveryRemoteFileOps identity_writing_ops;
    const std::string identity_token = "44444444444444444444444444444444";
    const std::string identity_temp = "Movies/." + identity_token + ".writing.tmp";
    identity_writing_ops.put(identity_temp, std::vector<uint8_t>{7, 8, 9});
    archive::ArchiveRecoveryMarkerMapping identity_mapping = recovery_mapping(
        identity_writing_ops, identity_temp, "Movies/identity-writing.txt",
        "Movies/.identity-writing.bak", false, identity_temp);
    identity_mapping.complete = false;
    identity_mapping.size = 0;
    identity_mapping.mtime_ticks = 0;
    identity_mapping.change_time_ticks = 0;
    identity_mapping.sha256 = std::string(64, '0');
    const archive::ArchiveRecoveryMarkerRequest identity_request = recovery_request(
        1, identity_token, identity_mapping);
    const archive::ArchiveRecoveryMarkerResult identity_marker =
        archive::ArchiveRecoveryMarker::write(identity_writing_ops, key_path, identity_request);
    assert(identity_marker.code == archive::ARCHIVE_REMOTE_OK);
    const archive::ArchiveRecoveryOutcome identity_recovery =
        archive::ArchiveRecoveryMarker::recover(
            identity_writing_ops, key_path, identity_request, identity_marker.marker_sha256);
    assert(identity_recovery.code == archive::ARCHIVE_REMOTE_OK);
    assert(identity_recovery.residual_paths.empty());
    assert(identity_writing_ops.files.find(identity_temp) == identity_writing_ops.files.end());

    RecoveryRemoteFileOps prepared_ops;
    const std::string prepared_token = "22222222222222222222222222222222";
    const std::string prepared_temp = "Movies/." + prepared_token + ".prepared.tmp";
    const std::string prepared_final = "Movies/prepared.txt";
    const std::string prepared_backup = "Movies/." + prepared_token + ".prepared.bak";
    const std::vector<uint8_t> original_bytes{9, 8, 7};
    prepared_ops.put(prepared_temp, std::vector<uint8_t>{4, 5, 6});
    prepared_ops.put(prepared_backup, original_bytes);
    const archive::ArchiveRecoveryMarkerRequest prepared_request = recovery_request(
        2, prepared_token,
        recovery_mapping(prepared_ops, prepared_temp, prepared_final, prepared_backup,
            true, prepared_backup));
    const archive::ArchiveRecoveryMarkerResult prepared_marker =
        archive::ArchiveRecoveryMarker::write(prepared_ops, key_path, prepared_request);
    assert(prepared_marker.code == archive::ARCHIVE_REMOTE_OK);
    const archive::ArchiveRecoveryOutcome prepared_recovery =
        archive::ArchiveRecoveryMarker::recover(
            prepared_ops, key_path, prepared_request, prepared_marker.marker_sha256);
    assert(prepared_recovery.code == archive::ARCHIVE_REMOTE_OK);
    assert(prepared_recovery.residual_paths.empty());
    assert(prepared_ops.files[prepared_final].bytes == original_bytes);
    assert(prepared_ops.files.find(prepared_temp) == prepared_ops.files.end());
    assert(prepared_ops.files.find(prepared_backup) == prepared_ops.files.end());

    RecoveryRemoteFileOps committed_ops;
    const std::string committed_token = "33333333333333333333333333333333";
    const std::string committed_temp = "Movies/." + committed_token + ".committed.tmp";
    const std::string committed_final = "Movies/committed.txt";
    const std::string committed_backup = "Movies/." + committed_token + ".committed.bak";
    committed_ops.put(committed_temp, std::vector<uint8_t>{1, 3, 5});
    committed_ops.put(committed_backup, std::vector<uint8_t>{2, 4, 6});
    const archive::ArchiveRecoveryMarkerMapping committed_mapping = recovery_mapping(
        committed_ops, committed_temp, committed_final, committed_backup, true,
        committed_backup);
    assert(committed_ops.rename(committed_temp, committed_final).ok());
    const archive::ArchiveRecoveryMarkerRequest committed_request = recovery_request(
        3, committed_token, committed_mapping);
    const archive::ArchiveRecoveryMarkerResult committed_marker =
        archive::ArchiveRecoveryMarker::write(committed_ops, key_path, committed_request);
    assert(committed_marker.code == archive::ARCHIVE_REMOTE_OK);
    const archive::ArchiveRecoveryOutcome committed_recovery =
        archive::ArchiveRecoveryMarker::recover(
            committed_ops, key_path, committed_request, committed_marker.marker_sha256);
    assert(committed_recovery.code == archive::ARCHIVE_REMOTE_OK);
    assert(committed_recovery.residual_paths.empty());
    assert(committed_ops.files[committed_final].bytes == std::vector<uint8_t>({1, 3, 5}));
    assert(committed_ops.files.find(committed_backup) == committed_ops.files.end());

    std::remove(key_path);
    return 0;
}
