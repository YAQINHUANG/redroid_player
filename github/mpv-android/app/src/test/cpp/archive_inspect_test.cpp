#include "archive_7zip_bridge.h"

#include <algorithm>
#include <assert.h>
#include <stdint.h>

#include <map>
#include <set>
#include <string>
#include <vector>

namespace {

class NoopRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    archive::ArchiveRemoteStatus open(
            const std::string&, int, archive::ArchiveRemoteHandle*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle,
            uint8_t*,
            size_t,
            uint64_t,
            size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle,
            const uint8_t*,
            size_t,
            uint64_t,
            size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle*) override {
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(const std::string&, archive::ArchiveRemoteStat*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(const std::string&, const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus unlink(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
};

class MemoryRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    MemoryRemoteFileOps() : bytes_("abc"), opened_(false) {}

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags, archive::ArchiveRemoteHandle* handle) override {
        if (!handle || path != "media/archive.zip" || flags != archive::ARCHIVE_REMOTE_OPEN_READ)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        opened_ = true;
        *handle = 1;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle,
            uint8_t* buffer,
            size_t requested,
            uint64_t offset,
            size_t* actual) override {
        if (!opened_ || handle != 1 || !actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = 0;
        if (offset >= bytes_.size()) return archive::ArchiveRemoteStatus();
        const size_t available = bytes_.size() - static_cast<size_t>(offset);
        *actual = available < requested ? available : requested;
        for (size_t index = 0; index < *actual; ++index)
            buffer[index] = static_cast<uint8_t>(bytes_[static_cast<size_t>(offset) + index]);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle,
            const uint8_t*,
            size_t,
            uint64_t,
            size_t*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle || *handle != 1) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        opened_ = false;
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(const std::string& path, archive::ArchiveRemoteStat* stat) override {
        if (!stat || path != "media/archive.zip")
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        stat->exists = true;
        stat->is_directory = false;
        stat->size = bytes_.size();
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rename(const std::string&, const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus unlink(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string&) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

private:
    std::string bytes_;
    bool opened_;
};

class ZipExtractRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    ZipExtractRemoteFileOps() : files_(), directories_(), handles_(), next_handle_(1) {
        static const uint8_t zip[] = {
            0x50, 0x4b, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x1a, 0x57, 0x07, 0x5d, 0x83, 0x16, 0xdc, 0x8c, 0x01, 0x00,
            0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x05, 0x00, 0x00, 0x00,
            0x61, 0x2e, 0x74, 0x78, 0x74, 0x78, 0x50, 0x4b, 0x01, 0x02,
            0x14, 0x00, 0x14, 0x00, 0x00, 0x00, 0x00, 0x00, 0x1a, 0x57,
            0x07, 0x5d, 0x83, 0x16, 0xdc, 0x8c, 0x01, 0x00, 0x00, 0x00,
            0x01, 0x00, 0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x80, 0x01, 0x00, 0x00,
            0x00, 0x00, 0x61, 0x2e, 0x74, 0x78, 0x74, 0x50, 0x4b, 0x05,
            0x06, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x33,
            0x00, 0x00, 0x00, 0x24, 0x00, 0x00, 0x00, 0x00, 0x00
        };
        files_["media/archive.zip"] = std::vector<uint8_t>(zip, zip + sizeof(zip));
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags, archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const bool exists = files_.find(path) != files_.end();
        if (flags == archive::ARCHIVE_REMOTE_OPEN_READ) {
            if (!exists) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        } else if ((flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) &&
                (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE)) {
            if (exists) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
            files_[path] = std::vector<uint8_t>();
        } else {
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        }
        *handle = next_handle_++;
        handles_[*handle] = path;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* bytes, size_t count,
            uint64_t offset, size_t* actual) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles_.find(handle);
        if (found == handles_.end() || !bytes || !actual)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::vector<uint8_t>& file = files_[found->second];
        *actual = 0;
        if (offset >= file.size()) return archive::ArchiveRemoteStatus();
        *actual = std::min(count, file.size() - static_cast<size_t>(offset));
        for (size_t index = 0; index < *actual; ++index)
            bytes[index] = file[static_cast<size_t>(offset) + index];
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* bytes, size_t count,
            uint64_t offset, size_t* actual) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles_.find(handle);
        if (found == handles_.end() || !bytes || !actual || offset > static_cast<uint64_t>(SIZE_MAX))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::vector<uint8_t>& file = files_[found->second];
        if (offset != file.size()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        file.insert(file.end(), bytes, bytes + count);
        *actual = count;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle || handles_.erase(*handle) != 1)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* stat) override {
        const std::map<archive::ArchiveRemoteHandle, std::string>::const_iterator found =
            handles_.find(handle);
        return found == handles_.end() ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND)
            : this->stat(found->second, stat);
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& path, archive::ArchiveRemoteStat* stat) override {
        if (!stat) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::map<std::string, std::vector<uint8_t> >::const_iterator file = files_.find(path);
        if (file != files_.end()) {
            stat->exists = true;
            stat->is_directory = false;
            stat->type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
            stat->size = file->second.size();
            stat->identity_available = true;
            stat->index_number = 1;
            stat->storage_identity = "memory";
            return archive::ArchiveRemoteStatus();
        }
        if (directories_.find(path) != directories_.end()) {
            stat->exists = true;
            stat->is_directory = true;
            stat->type = archive::ARCHIVE_REMOTE_DIRECTORY;
            return archive::ArchiveRemoteStatus();
        }
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& path) override {
        return directories_.insert(path).second ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    }

    archive::ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) override {
        const std::map<std::string, std::vector<uint8_t> >::iterator file = files_.find(source);
        if (file == files_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (files_.find(destination) != files_.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        files_[destination] = file->second;
        files_.erase(file);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        return files_.erase(path) == 1 ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& path) override {
        return directories_.erase(path) == 1 ? archive::ArchiveRemoteStatus()
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
    }

    const std::vector<uint8_t>& file(const std::string& path) const { return files_.find(path)->second; }

private:
    std::map<std::string, std::vector<uint8_t> > files_;
    std::set<std::string> directories_;
    std::map<archive::ArchiveRemoteHandle, std::string> handles_;
    archive::ArchiveRemoteHandle next_handle_;
};

void test_volume_resolver_rejects_escape_and_keeps_sibling() {
    archive::ArchiveVolumeResolver resolver("media/archive.7z.001");
    std::string path;

    assert(resolver.resolve("archive.7z.002", &path) == archive::ARCHIVE_EXTRACT_OK);
    assert(path == "media/archive.7z.002");
    assert(resolver.resolve("../escape.7z.002", &path) == archive::ARCHIVE_EXTRACT_INVALID_VOLUME_NAME);
    assert(resolver.resolve("nested/escape.7z.002", &path) == archive::ARCHIVE_EXTRACT_INVALID_VOLUME_NAME);
    assert(resolver.resolve("C:escape.7z.002", &path) == archive::ARCHIVE_EXTRACT_INVALID_VOLUME_NAME);
}

void test_password_scope_wipes_all_code_units() {
    const uint16_t raw_password[] = { 's', 'e', 'c', 'r', 'e', 't' };
    archive::ArchivePassword password(raw_password, sizeof(raw_password) / sizeof(raw_password[0]));
    assert(password.is_present());
    assert(password.size() == 6U);

    password.clear();
    assert(!password.is_present());
    assert(password.size() == 0U);
}

void test_input_stream_supports_random_read_and_seek_from_end() {
    MemoryRemoteFileOps ops;
    archive::Archive7zipInputStream stream(ops, "media/archive.zip");
    assert(stream.open().ok());

    uint8_t bytes[2] = { 0, 0 };
    archive::ArchiveReadResult result = stream.read(bytes, sizeof(bytes));
    assert(result.status.ok());
    assert(result.bytes_read == 2U);
    assert(bytes[0] == 'a' && bytes[1] == 'b');

    uint64_t position = 0;
    assert(stream.seek(-1, 2, &position) == archive::ARCHIVE_REMOTE_OK);
    assert(position == 2U);
    result = stream.read(bytes, 1);
    assert(result.status.ok());
    assert(result.bytes_read == 1U);
    assert(bytes[0] == 'c');
    assert(stream.close().ok());

    archive::ArchiveCancellationToken cancellation;
    archive::Archive7zipInputStream canceled_stream(ops, "media/archive.zip", &cancellation);
    cancellation.cancel();
    assert(canceled_stream.seek(0, 0, &position) == archive::ARCHIVE_REMOTE_CANCELED);
}

void test_bridge_preserves_remote_open_failure_after_full_7zip_linkage() {
    NoopRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveInspectRequest request;
    request.source_path = "media/archive.7z.001";

    const archive::ArchiveInspectResult result = bridge.inspect(request, nullptr);
    assert(result.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    assert(result.upstream_revision == archive::kArchive7zipUpstreamRevision);
    assert(result.entries.empty());

    archive::ArchiveExtractRequest extract_request;
    extract_request.source_path = request.source_path;
    const archive::ArchiveExtractResult extract_result = bridge.extract(
        extract_request, nullptr, nullptr);
    assert(extract_result.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    assert(extract_result.committed_items == 0U);
    assert(extract_result.committed_bytes == 0U);
}

void test_extract_contract_rejects_duplicate_indexes_and_unsafe_destination() {
    NoopRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveExtractRequest request;
    request.source_path = "media/archive.zip";
    request.entry_indexes.push_back(3);
    request.entry_indexes.push_back(3);
    request.destination_paths.push_back("output/one.bin");
    request.destination_paths.push_back("output/two.bin");
    request.conflict_modes.push_back(0);
    request.conflict_modes.push_back(0);
    assert(bridge.extract(request, nullptr, nullptr).code == archive::ARCHIVE_EXTRACT_INVALID_REQUEST);

    request.entry_indexes[1] = 4;
    request.destination_paths[1] = "../escape.bin";
    assert(bridge.extract(request, nullptr, nullptr).code == archive::ARCHIVE_EXTRACT_INVALID_REQUEST);
}

void test_bridge_extracts_a_real_zip_to_a_transactional_output() {
    ZipExtractRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveExtractRequest request;
    request.source_path = "media/archive.zip";
    request.destination_directory = "output";
    request.entry_indexes.push_back(0);
    request.destination_paths.push_back("output/a.txt");
    request.conflict_modes.push_back(0);
    request.operation_token = 8;

    const archive::ArchiveExtractResult result = bridge.extract(request, nullptr, nullptr);

    assert(result.code == archive::ARCHIVE_EXTRACT_OK);
    assert(result.committed_items == 1U);
    assert(result.committed_bytes == 1U);
    assert(ops.file("output/a.txt") == std::vector<uint8_t>(1, 'x'));
}

void test_extract_honors_pending_cancellation_before_remote_open() {
    NoopRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveExtractRequest request;
    request.source_path = "media/archive.7z.001";
    request.operation_token = 0x7a11ULL;

    archive::Archive7zipBridge::cancel(request.operation_token);
    const archive::ArchiveExtractResult result = bridge.extract(request, nullptr, nullptr);

    assert(result.code == archive::ARCHIVE_REMOTE_CANCELED);
}

}  // namespace

int main() {
    test_volume_resolver_rejects_escape_and_keeps_sibling();
    test_password_scope_wipes_all_code_units();
    test_input_stream_supports_random_read_and_seek_from_end();
    test_bridge_preserves_remote_open_failure_after_full_7zip_linkage();
    test_extract_contract_rejects_duplicate_indexes_and_unsafe_destination();
    test_bridge_extracts_a_real_zip_to_a_transactional_output();
    test_extract_honors_pending_cancellation_before_remote_open();
    return 0;
}
