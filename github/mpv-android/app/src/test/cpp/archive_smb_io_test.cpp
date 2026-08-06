#include "archive_smb_io.h"
#include "archive_utf8.h"

#include <algorithm>
#include <atomic>
#include <cassert>
#include <cstdint>
#include <map>
#include <string>
#include <thread>
#include <vector>

namespace {

class FakeArchiveRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    struct File {
        std::vector<uint8_t> bytes;
        uint64_t sparse_offset = 0;
        std::vector<uint8_t> sparse_bytes;
    };

    std::map<std::string, File> files;
    std::map<archive::ArchiveRemoteHandle, std::string> handles;
    archive::ArchiveRemoteHandle next_handle = 1;
    int read_error = archive::ARCHIVE_REMOTE_OK;
    int write_error = archive::ARCHIVE_REMOTE_OK;
    size_t max_read = static_cast<size_t>(-1);
    size_t max_write = static_cast<size_t>(-1);
    uint64_t last_read_offset = 0;
    uint64_t last_write_offset = 0;
    size_t largest_write_request = 0;
    bool sparse_write = false;
    std::atomic<int> close_calls{0};

    archive::ArchiveRemoteStatus open(
            const std::string& path,
            int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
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
            archive::ArchiveRemoteHandle handle,
            uint8_t* buffer,
            size_t requested,
            uint64_t offset,
            size_t* actual) override {
        if (!actual || !buffer || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        last_read_offset = offset;
        if (read_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(read_error);
        const File& file = files[handles[handle]];
        const std::vector<uint8_t>* source = &file.bytes;
        uint64_t source_offset = offset;
        if (!file.sparse_bytes.empty() && offset == file.sparse_offset) {
            source = &file.sparse_bytes;
            source_offset = 0;
        }
        if (source_offset >= source->size()) {
            *actual = 0;
            return archive::ArchiveRemoteStatus();
        }
        const size_t available = source->size() - static_cast<size_t>(source_offset);
        *actual = std::min(std::min(requested, available), max_read);
        std::copy(source->begin() + static_cast<std::ptrdiff_t>(source_offset),
                  source->begin() + static_cast<std::ptrdiff_t>(source_offset + *actual),
                  buffer);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle,
            const uint8_t* bytes,
            size_t requested,
            uint64_t offset,
            size_t* actual) override {
        if (!actual || !bytes || handles.find(handle) == handles.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (write_error != archive::ARCHIVE_REMOTE_OK)
            return archive::ArchiveRemoteStatus(write_error);
        largest_write_request = std::max(largest_write_request, requested);
        File& file = files[handles[handle]];
        last_write_offset = offset;
        if (offset > file.bytes.size() && !sparse_write)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = std::min(requested, max_write);
        if (sparse_write) return archive::ArchiveRemoteStatus();
        if (offset + *actual > file.bytes.size())
            file.bytes.resize(static_cast<size_t>(offset + *actual));
        std::copy(bytes, bytes + *actual, file.bytes.begin() + static_cast<std::ptrdiff_t>(offset));
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        if (*handle == archive::kArchiveRemoteInvalidHandle)
            return archive::ArchiveRemoteStatus();
        handles.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        ++close_calls;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(const std::string&, archive::ArchiveRemoteStat*) override {
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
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

static void test_random_read_short_read_and_eof() {
    FakeArchiveRemoteFileOps ops;
    ops.files["set/archive.7z.001"].bytes = {1, 2, 3, 4};
    ops.max_read = 2;
    archive::ArchiveRemoteInputStream stream(ops, "set/archive.7z.001");
    assert(stream.open().ok());

    uint8_t bytes[4] = {};
    archive::ArchiveReadResult result = stream.read_at(1, bytes, sizeof(bytes));
    assert(result.status.ok());
    assert(result.bytes_read == 2);
    assert(!result.eof);
    assert(bytes[0] == 2 && bytes[1] == 3);

    result = stream.read_at(4, bytes, sizeof(bytes));
    assert(result.status.ok());
    assert(result.bytes_read == 0);
    assert(result.eof);
}

static void test_each_volume_uses_an_independent_handle() {
    FakeArchiveRemoteFileOps ops;
    ops.files["set/archive.7z.001"].bytes = {1};
    ops.files["set/archive.7z.002"].bytes = {2};
    archive::ArchiveRemoteInputStream first(ops, "set/archive.7z.001");
    archive::ArchiveRemoteInputStream second(ops, "set/archive.7z.002");
    assert(first.open().ok());
    assert(second.open().ok());
    assert(first.handle() != second.handle());
}

static void test_read_uses_64_bit_offset_without_truncation() {
    FakeArchiveRemoteFileOps ops;
    FakeArchiveRemoteFileOps::File file;
    file.sparse_offset = (static_cast<uint64_t>(1) << 33) + 17;
    file.sparse_bytes = {0x7F};
    ops.files["set/large.part"] = file;
    archive::ArchiveRemoteInputStream stream(ops, "set/large.part");
    assert(stream.open().ok());

    uint8_t byte = 0;
    const archive::ArchiveReadResult result = stream.read_at(file.sparse_offset, &byte, 1);
    assert(result.status.ok());
    assert(result.bytes_read == 1);
    assert(byte == 0x7F);
    assert(ops.last_read_offset == file.sparse_offset);
}

static void test_network_timeout_and_cancel_are_stable_codes() {
    FakeArchiveRemoteFileOps ops;
    ops.files["set/archive.zip"].bytes = {1};
    archive::ArchiveRemoteInputStream stream(ops, "set/archive.zip");
    assert(stream.open().ok());
    uint8_t byte = 0;
    const int expected[] = {
        archive::ARCHIVE_REMOTE_NETWORK,
        archive::ARCHIVE_REMOTE_TIMEOUT,
        archive::ARCHIVE_REMOTE_CANCELED,
    };
    for (int code : expected) {
        ops.read_error = code;
        const archive::ArchiveReadResult result = stream.read_at(0, &byte, 1);
        assert(result.status.code == code);
        assert(result.bytes_read == 0);
    }
}

static void test_close_is_idempotent_under_concurrent_calls() {
    FakeArchiveRemoteFileOps ops;
    ops.files["set/archive.rar"].bytes = {1};
    archive::ArchiveRemoteInputStream stream(ops, "set/archive.rar");
    assert(stream.open().ok());
    std::thread first([&stream]() { assert(stream.close().ok()); });
    std::thread second([&stream]() { assert(stream.close().ok()); });
    first.join();
    second.join();
    assert(stream.close().ok());
    assert(ops.close_calls.load() == 1);
}

static void test_output_retries_short_writes_and_rejects_zero_write() {
    FakeArchiveRemoteFileOps ops;
    ops.max_write = 2;
    archive::ArchiveRemoteOutputStream output(ops, "set/output.bin");
    assert(output.open_exclusive().ok());
    const uint8_t bytes[] = {1, 2, 3, 4, 5};
    assert(output.write_all(bytes, sizeof(bytes), 0).ok());
    assert(ops.files["set/output.bin"].bytes == std::vector<uint8_t>({1, 2, 3, 4, 5}));
    assert(ops.largest_write_request <= archive::kArchiveRemoteWriteChunkBytes);

    FakeArchiveRemoteFileOps zero_ops;
    zero_ops.max_write = 0;
    archive::ArchiveRemoteOutputStream zero_output(zero_ops, "set/zero.bin");
    assert(zero_output.open_exclusive().ok());
    assert(zero_output.write_all(bytes, sizeof(bytes), 0).code == archive::ARCHIVE_REMOTE_PROTOCOL);
}

static void test_output_preserves_64_bit_write_offset() {
    FakeArchiveRemoteFileOps ops;
    ops.sparse_write = true;
    archive::ArchiveRemoteOutputStream output(ops, "set/sparse.bin");
    assert(output.open_exclusive().ok());
    const uint8_t byte = 0x5A;
    const uint64_t offset = (static_cast<uint64_t>(1) << 32) + 9;
    assert(output.write_all(&byte, 1, offset).ok());
    assert(ops.last_write_offset == offset);
}

static void test_input_and_output_honor_direct_cancellation() {
    FakeArchiveRemoteFileOps input_ops;
    input_ops.files["set/input.bin"].bytes = {1};
    archive::ArchiveCancellationToken input_open_cancel;
    input_open_cancel.cancel();
    archive::ArchiveRemoteInputStream canceled_input_open(
        input_ops, "set/input.bin", &input_open_cancel);
    assert(canceled_input_open.open().code == archive::ARCHIVE_REMOTE_CANCELED);

    archive::ArchiveCancellationToken input_read_cancel;
    archive::ArchiveRemoteInputStream canceled_input_read(
        input_ops, "set/input.bin", &input_read_cancel);
    assert(canceled_input_read.open().ok());
    input_read_cancel.cancel();
    uint8_t byte = 0;
    assert(canceled_input_read.read_at(0, &byte, 1).status.code == archive::ARCHIVE_REMOTE_CANCELED);

    FakeArchiveRemoteFileOps output_ops;
    archive::ArchiveCancellationToken output_open_cancel;
    output_open_cancel.cancel();
    archive::ArchiveRemoteOutputStream canceled_output_open(
        output_ops, "set/output.bin", &output_open_cancel);
    assert(canceled_output_open.open_exclusive().code == archive::ARCHIVE_REMOTE_CANCELED);

    archive::ArchiveCancellationToken output_write_cancel;
    archive::ArchiveRemoteOutputStream canceled_output_write(
        output_ops, "set/output-write.bin", &output_write_cancel);
    assert(canceled_output_write.open_exclusive().ok());
    output_write_cancel.cancel();
    assert(canceled_output_write.write_all(&byte, 1, 0).code == archive::ARCHIVE_REMOTE_CANCELED);
}

static void test_utf8_control_filter_keeps_valid_unicode() {
    assert(archive::archive_utf8_component_is_safe("中文文件"));
    assert(archive::archive_utf8_component_is_safe("\xE2\x82\xAC"));
    assert(!archive::archive_utf8_component_is_safe("\xC2\x80"));
    assert(!archive::archive_utf8_component_is_safe("\xE0\x80\x80"));
    assert(!archive::archive_utf8_component_is_safe("\xF4\x90\x80\x80"));
}

}  // namespace

int main() {
    test_random_read_short_read_and_eof();
    test_each_volume_uses_an_independent_handle();
    test_read_uses_64_bit_offset_without_truncation();
    test_network_timeout_and_cancel_are_stable_codes();
    test_close_is_idempotent_under_concurrent_calls();
    test_output_retries_short_writes_and_rejects_zero_write();
    test_output_preserves_64_bit_write_offset();
    test_input_and_output_honor_direct_cancellation();
    test_utf8_control_filter_keeps_valid_unicode();
    return 0;
}
