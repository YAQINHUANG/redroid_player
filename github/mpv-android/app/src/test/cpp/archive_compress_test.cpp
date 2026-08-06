#include "archive_7zip_create.h"

#include <algorithm>
#include <cassert>
#include <cstdint>
#include <cstdio>
#include <map>
#include <string>
#include <vector>

namespace {

struct Node {
    Node() : type(archive::ARCHIVE_REMOTE_OTHER), bytes(), index(0), storage(),
        mtime(0), change_time(0) {}

    int type;
    std::vector<uint8_t> bytes;
    uint64_t index;
    std::string storage;
    uint64_t mtime;
    uint64_t change_time;
};

struct Handle {
    std::string path;
    bool writable;
};

class MemoryArchiveOps : public archive::ArchiveRemoteFileOps {
public:
    MemoryArchiveOps() : nodes(), handles(), next_handle(1), next_index(1) {}

    std::map<std::string, Node> nodes;
    std::map<archive::ArchiveRemoteHandle, Handle> handles;
    archive::ArchiveRemoteHandle next_handle;
    uint64_t next_index;

    void add_file(const std::string& path, const std::vector<uint8_t>& bytes) {
        Node node;
        node.type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        node.bytes = bytes;
        node.index = next_index++;
        node.storage = std::string(64, 'a');
        node.mtime = 100;
        node.change_time = 200;
        nodes[path] = node;
    }

    void add_directory(const std::string& path) {
        Node node;
        node.type = archive::ARCHIVE_REMOTE_DIRECTORY;
        node.index = next_index++;
        node.storage = std::string(64, 'a');
        node.mtime = 100;
        node.change_time = 200;
        nodes[path] = node;
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags,
            archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::map<std::string, Node>::iterator it = nodes.find(path);
        const bool create = (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE) != 0;
        if (create && it != nodes.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (it == nodes.end()) {
            if (!create) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
            Node node;
            node.type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
            node.index = next_index++;
            node.storage = std::string(64, 'a');
            node.mtime = 100;
            node.change_time = 200;
            it = nodes.insert(std::make_pair(path, node)).first;
        }
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) != 0 &&
                it->second.type != archive::ARCHIVE_REMOTE_DIRECTORY)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        if ((flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) == 0 &&
                it->second.type != archive::ARCHIVE_REMOTE_REGULAR_FILE)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        *handle = next_handle++;
        handles[*handle] = Handle{path, (flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) != 0};
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = 0;
        std::map<archive::ArchiveRemoteHandle, Handle>::const_iterator hit = handles.find(handle);
        if (hit == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const Node& node = nodes.at(hit->second.path);
        if (offset >= node.bytes.size()) return archive::ArchiveRemoteStatus();
        const size_t available = node.bytes.size() - static_cast<size_t>(offset);
        *actual = std::min(std::min(requested, available), static_cast<size_t>(4093));
        std::copy(node.bytes.begin() + static_cast<std::ptrdiff_t>(offset),
                  node.bytes.begin() + static_cast<std::ptrdiff_t>(offset + *actual), buffer);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = 0;
        std::map<archive::ArchiveRemoteHandle, Handle>::const_iterator hit = handles.find(handle);
        if (hit == handles.end() || !hit->second.writable)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        Node& node = nodes.at(hit->second.path);
        const size_t count = std::min(requested, static_cast<size_t>(4093));
        if (offset > static_cast<uint64_t>(SIZE_MAX))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const size_t start = static_cast<size_t>(offset);
        if (start > node.bytes.size()) node.bytes.resize(start, 0);
        if (count > node.bytes.size() - start) node.bytes.resize(start + count);
        std::copy(buffer, buffer + count, node.bytes.begin() + static_cast<std::ptrdiff_t>(start));
        *actual = count;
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
        std::map<std::string, Node>::const_iterator it = nodes.find(path);
        if (it == nodes.end()) {
            *result = archive::ArchiveRemoteStat();
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        }
        fill_stat(it->second, result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::map<archive::ArchiveRemoteHandle, Handle>::const_iterator hit = handles.find(handle);
        if (hit == handles.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(nodes.at(hit->second.path), result);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& path) override {
        if (nodes.find(path) != nodes.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        add_directory(path);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        if (nodes.find(destination) != nodes.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        std::map<std::string, Node>::iterator it = nodes.find(source);
        if (it == nodes.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        nodes[destination] = it->second;
        nodes.erase(it);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        std::map<std::string, Node>::iterator it = nodes.find(path);
        if (it == nodes.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (it->second.type != archive::ARCHIVE_REMOTE_REGULAR_FILE)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        nodes.erase(it);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& path) override {
        std::map<std::string, Node>::iterator it = nodes.find(path);
        if (it == nodes.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (it->second.type != archive::ARCHIVE_REMOTE_DIRECTORY)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        nodes.erase(it);
        return archive::ArchiveRemoteStatus();
    }

private:
    static void fill_stat(const Node& node, archive::ArchiveRemoteStat* result) {
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->type = node.type;
        result->is_directory = node.type == archive::ARCHIVE_REMOTE_DIRECTORY;
        result->size = node.bytes.size();
        result->identity_available = true;
        result->index_number = node.index;
        result->storage_identity = node.storage;
        result->mtime_available = true;
        result->mtime_ticks_since_1601 = node.mtime;
        result->change_time_available = true;
        result->change_time_ticks_since_1601 = node.change_time;
    }
};

static archive::ArchiveCreateEntry file_entry(
        const std::string& source, const std::string& archive_path,
        uint64_t index, uint64_t size) {
    archive::ArchiveCreateEntry entry;
    entry.source_path = source;
    entry.archive_path = archive_path;
    entry.size = size;
    entry.mtime_available = true;
    entry.mtime_ticks_since_1601 = 100;
    entry.change_time_available = true;
    entry.change_time_ticks_since_1601 = 200;
    entry.identity_available = true;
    entry.index_number = index;
    entry.storage_identity = std::string(64, 'a');
    return entry;
}

static void test_copy_writer_emits_7z() {
    MemoryArchiveOps ops;
    ops.add_file("src/hello.txt", std::vector<uint8_t>{'h', 'e', 'l', 'l', 'o'});
    archive::ArchiveCreateRequest request;
    request.entries.push_back(file_entry("src/hello.txt", "hello.txt", 1, 5));
    request.output_paths.push_back("archive.7z");
    request.method = archive::ARCHIVE_CREATE_COPY;
    request.operation_token = 1;
    std::vector<std::pair<uint64_t, uint64_t>> progress;
    request.progress_writer = [&progress](uint64_t current, uint64_t total) {
        progress.push_back(std::make_pair(current, total));
    };
    const archive::ArchiveCreateResult result = archive::Archive7zipCreator(ops).create(request);
    assert(result.code == archive::ARCHIVE_REMOTE_OK);
    assert(result.output_paths.size() == 1);
    assert(ops.nodes["archive.7z"].bytes.size() > 6);
    assert(ops.nodes["archive.7z"].bytes[0] == 0x37);
    assert(ops.nodes["archive.7z"].bytes[1] == 0x7a);
    assert(ops.nodes["archive.7z"].bytes[2] == 0xbc);
    assert(ops.nodes["archive.7z"].bytes[3] == 0xaf);
    assert(!progress.empty());
    assert(progress.back().first == 5);
    assert(progress.back().second == 5);
}

static void test_lzma2_and_split_writer() {
    MemoryArchiveOps ops;
    std::vector<uint8_t> data(20000);
    uint32_t random_state = 0x12345678u;
    for (size_t index = 0; index < data.size(); ++index) {
        random_state ^= random_state << 13;
        random_state ^= random_state >> 17;
        random_state ^= random_state << 5;
        data[index] = static_cast<uint8_t>(random_state & 0xffu);
    }
    ops.add_file("src/data.bin", data);
    archive::ArchiveCreateRequest request;
    request.entries.push_back(file_entry("src/data.bin", "data.bin", 1, data.size()));
    request.output_paths.push_back("archive.7z.001");
    request.output_paths.push_back("archive.7z.002");
    request.output_paths.push_back("archive.7z.003");
    request.volume_size = 8192;
    request.method = archive::ARCHIVE_CREATE_LZMA2;
    request.operation_token = 2;
    const archive::ArchiveCreateResult result = archive::Archive7zipCreator(ops).create(request);
    assert(result.code == archive::ARCHIVE_REMOTE_OK);
    assert(result.output_paths.size() >= 2);
    assert(ops.nodes["archive.7z.001"].bytes.size() <= 8192);
    assert(ops.nodes["archive.7z.002"].bytes.size() <= 8192);
}

}  // namespace

int main() {
    test_copy_writer_emits_7z();
    test_lzma2_and_split_writer();
    return 0;
}
