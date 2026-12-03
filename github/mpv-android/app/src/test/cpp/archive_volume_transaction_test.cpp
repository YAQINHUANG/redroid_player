#include "archive_volume_transaction.h"

#include <cassert>
#include <cerrno>
#include <climits>
#include <fcntl.h>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <map>
#include <string>
#include <vector>

#include <dirent.h>
#include <sys/stat.h>
#include <unistd.h>

namespace {

class RealTempVolumeOps : public archive::ArchiveRemoteFileOps {
public:
    RealTempVolumeOps() : root_(), race_destination(), inject_race(false), next_handle_(1),
            handles_(), unlink_handle_count(0) {
        const char* temp_root = std::getenv("TMPDIR");
        struct stat temp_stat;
        if (!temp_root || temp_root[0] != '/' || ::stat(temp_root, &temp_stat) != 0 || !S_ISDIR(temp_stat.st_mode)) {
            std::fprintf(stderr, "Invalid or missing TMPDIR\n");
            std::exit(EXIT_FAILURE);
        }
        const std::string pattern = std::string(temp_root) + "/v19-volume-XXXXXX";
        std::vector<char> storage(pattern.begin(), pattern.end());
        storage.push_back('\0');
        char* directory = mkdtemp(storage.data());
        if (!directory) { std::perror("mkdtemp"); std::exit(EXIT_FAILURE); }
        root_ = directory;
        make_directory("out");
    }

    ~RealTempVolumeOps() override {
        remove_tree(root_ + "/out");
        rmdir(root_.c_str());
    }

    std::string root_;
    std::string race_destination;
    bool inject_race;
    archive::ArchiveRemoteHandle next_handle_;
    std::map<archive::ArchiveRemoteHandle, int> handles_;
    int unlink_handle_count;

    void make_directory(const std::string& logical) {
        const std::string path = local(logical);
        if (::mkdir(path.c_str(), 0700) != 0) assert(errno == EEXIST);
    }

    void touch(const std::string& logical, const std::string& value = "x") {
        std::ofstream output(local(logical).c_str(), std::ios::binary | std::ios::trunc);
        assert(output.good());
        output.write(value.data(), static_cast<std::streamsize>(value.size()));
        assert(output.good());
    }

    bool exists(const std::string& logical) const {
        struct stat result;
        return ::stat(local(logical).c_str(), &result) == 0;
    }

    archive::ArchiveRemoteStatus open(
            const std::string& logical, int flags, archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        int open_flags = (flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) ? O_WRONLY : O_RDONLY;
        if (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE)
            open_flags |= O_CREAT | O_EXCL;
        if (flags & archive::ARCHIVE_REMOTE_OPEN_TRUNCATE) open_flags |= O_TRUNC;
        const int fd = ::open(local(logical).c_str(), open_flags, 0600);
        if (fd < 0) return errno == ENOENT
            ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND)
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        const archive::ArchiveRemoteHandle value = next_handle_++;
        handles_[value] = fd;
        *handle = value;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || !buffer || requested > static_cast<size_t>(SSIZE_MAX))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const auto it = handles_.find(handle);
        if (it == handles_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const ssize_t count = ::pread(it->second, buffer, requested, static_cast<off_t>(offset));
        if (count < 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        *actual = static_cast<size_t>(count);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* buffer, size_t requested,
            uint64_t offset, size_t* actual) override {
        if (!actual || (!buffer && requested != 0) || requested > static_cast<size_t>(SSIZE_MAX))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const auto it = handles_.find(handle);
        if (it == handles_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const ssize_t count = ::pwrite(it->second, buffer, requested, static_cast<off_t>(offset));
        if (count < 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        *actual = static_cast<size_t>(count);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const auto it = handles_.find(*handle);
        if (it == handles_.end()) {
            *handle = archive::kArchiveRemoteInvalidHandle;
            return archive::ArchiveRemoteStatus();
        }
        const int rc = ::close(it->second);
        handles_.erase(it);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return rc == 0 ? archive::ArchiveRemoteStatus()
                       : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& logical, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        struct stat native_stat;
        if (::stat(local(logical).c_str(), &native_stat) != 0) {
            *result = archive::ArchiveRemoteStat();
            return errno == ENOENT
                ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND)
                : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        }
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->is_directory = S_ISDIR(native_stat.st_mode);
        result->type = result->is_directory
            ? archive::ARCHIVE_REMOTE_DIRECTORY : archive::ARCHIVE_REMOTE_REGULAR_FILE;
        result->size = static_cast<uint64_t>(native_stat.st_size);
        result->identity_available = true;
        result->index_number = static_cast<uint64_t>(native_stat.st_ino);
        result->storage_identity = std::string(64, 'a');
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* result) override {
        if (!result) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const auto it = handles_.find(handle);
        if (it == handles_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        struct stat native_stat;
        if (::fstat(it->second, &native_stat) != 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        *result = archive::ArchiveRemoteStat();
        result->exists = true;
        result->type = S_ISDIR(native_stat.st_mode)
            ? archive::ARCHIVE_REMOTE_DIRECTORY : archive::ARCHIVE_REMOTE_REGULAR_FILE;
        result->is_directory = result->type == archive::ARCHIVE_REMOTE_DIRECTORY;
        result->size = static_cast<uint64_t>(native_stat.st_size);
        result->identity_available = true;
        result->index_number = static_cast<uint64_t>(native_stat.st_ino);
        result->storage_identity = std::string(64, 'a');
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& logical) override {
        if (::mkdir(local(logical).c_str(), 0700) == 0)
            return archive::ArchiveRemoteStatus();
        return errno == EEXIST
            ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS)
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    }

    archive::ArchiveRemoteStatus rename(
            const std::string& source, const std::string& destination) override {
        if (::rename(local(source).c_str(), local(destination).c_str()) == 0)
            return archive::ArchiveRemoteStatus();
        if (errno == ENOENT) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (errno == EEXIST) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    }

    archive::ArchiveRemoteStatus rename_no_replace(
            const std::string& source, const std::string& destination) override {
        if (inject_race && destination == race_destination) {
            inject_race = false;
            touch(destination, "racer");
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        }
        if (exists(destination))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        return rename(source, destination);
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(
            archive::ArchiveRemoteHandle handle, const std::string& destination) override {
        const auto it = handles_.find(handle);
        if (it == handles_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        struct stat native_stat;
        if (::fstat(it->second, &native_stat) != 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        if (inject_race && destination == race_destination) {
            inject_race = false;
            touch(destination, "racer");
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        }
        if (exists(destination)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        std::string source;
        char link_path[64];
        snprintf(link_path, sizeof(link_path), "/proc/self/fd/%d", it->second);
        char target[4096] = {};
        const ssize_t length = ::readlink(link_path, target, sizeof(target) - 1);
        if (length <= 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        target[length] = '\0';
        source = target;
        const std::string prefix = root_ + "/";
        if (source.compare(0, prefix.size(), prefix) != 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        source.erase(0, prefix.size());
        if (::rename(local(source).c_str(), local(destination).c_str()) != 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        (void)native_stat;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& logical) override {
        if (::unlink(local(logical).c_str()) == 0)
            return archive::ArchiveRemoteStatus();
        return errno == ENOENT
            ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND)
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        const auto it = handles_.find(handle);
        if (it == handles_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        ++unlink_handle_count;
        char link_path[64];
        snprintf(link_path, sizeof(link_path), "/proc/self/fd/%d", it->second);
        char target[4096] = {};
        const ssize_t length = ::readlink(link_path, target, sizeof(target) - 1);
        if (length <= 0) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        target[length] = '\0';
        const std::string prefix = root_ + "/";
        if (std::string(target).compare(0, prefix.size(), prefix) != 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::string logical = std::string(target).substr(prefix.size());
        return unlink(logical);
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& logical) override {
        if (::rmdir(local(logical).c_str()) == 0)
            return archive::ArchiveRemoteStatus();
        return errno == ENOENT
            ? archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND)
            : archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
    }

private:
    std::string local(const std::string& logical) const {
        return root_ + "/" + logical;
    }

    static void remove_tree(const std::string& path) {
        DIR* directory = opendir(path.c_str());
        if (!directory) return;
        struct dirent* entry = nullptr;
        while ((entry = readdir(directory)) != nullptr) {
            const std::string name(entry->d_name);
            if (name == "." || name == "..") continue;
            const std::string child = path + "/" + name;
            struct stat result;
            if (::stat(child.c_str(), &result) == 0 && S_ISDIR(result.st_mode)) {
                remove_tree(child);
                ::rmdir(child.c_str());
            } else {
                ::unlink(child.c_str());
            }
        }
        closedir(directory);
    }
};

static std::vector<std::string> destinations(size_t count) {
    std::vector<std::string> result;
    result.reserve(count);
    for (size_t index = 0; index < count; ++index) {
        char name[64];
        snprintf(name, sizeof(name), "out/archive-%03u.7z", static_cast<unsigned>(index + 1));
        result.push_back(name);
    }
    return result;
}

static void test_accepts_999_and_rejects_1000_volumes() {
    RealTempVolumeOps ops;
    archive::ArchiveVolumeTransaction valid(
        ops, destinations(archive::kArchiveMaxVolumes), "token", archive::ARCHIVE_COMMIT_CREATE);
    assert(valid.begin().code == archive::ARCHIVE_REMOTE_OK);
    assert(valid.temporary_paths().size() == archive::kArchiveMaxVolumes);
    assert(valid.temporary_paths().front() == "out/.token.tmp.7z.001");
    assert(valid.temporary_paths().back() == "out/.token.tmp.7z.999");
    assert(valid.abort(archive::ARCHIVE_REMOTE_CANCELED).code == archive::ARCHIVE_REMOTE_CANCELED);

    archive::ArchiveVolumeTransaction invalid(
        ops, destinations(archive::kArchiveMaxVolumes + 1), "token", archive::ARCHIVE_COMMIT_CREATE);
    assert(invalid.begin().code == archive::ARCHIVE_REMOTE_PROTOCOL);
}

static void test_no_replace_race_does_not_overwrite_or_leave_temp() {
    RealTempVolumeOps ops;
    const std::vector<std::string> paths = {"out/archive.7z"};
    archive::ArchiveVolumeTransaction transaction(
        ops, paths, "token", archive::ARCHIVE_COMMIT_CREATE);
    assert(transaction.begin().code == archive::ARCHIVE_REMOTE_OK);
    ops.touch(transaction.temporary_paths().front(), "new");
    ops.race_destination = paths.front();
    ops.inject_race = true;
    const archive::ArchiveVolumeTransactionResult result = transaction.commit(
        transaction.temporary_paths());
    assert(result.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
    assert(!result.committed);
    assert(ops.exists(paths.front()));
    assert(!ops.exists(transaction.temporary_paths().front()));
}

static void test_keep_backup_cleanup_uses_original_destination_handle() {
    RealTempVolumeOps ops;
    const std::vector<std::string> paths = {"out/archive.7z"};
    ops.touch(paths.front(), "old");
    archive::ArchiveVolumeTransaction transaction(
        ops, paths, "token", archive::ARCHIVE_COMMIT_OVERWRITE);
    assert(transaction.begin().code == archive::ARCHIVE_REMOTE_OK);
    ops.touch(transaction.temporary_paths().front(), "new");
    const archive::ArchiveVolumeTransactionResult committed = transaction.commit(
        transaction.temporary_paths(), true);
    assert(committed.code == archive::ARCHIVE_REMOTE_OK);
    assert(committed.committed);
    assert(ops.exists(transaction.backup_paths().front()));
    const archive::ArchiveVolumeTransactionResult cleaned = transaction.cleanup_backups();
    assert(cleaned.code == archive::ARCHIVE_REMOTE_OK);
    assert(!ops.exists(transaction.backup_paths().front()));
    assert(ops.unlink_handle_count == 1);
}

}  // namespace

int main() {
    test_accepts_999_and_rejects_1000_volumes();
    test_no_replace_race_does_not_overwrite_or_leave_temp();
    test_keep_backup_cleanup_uses_original_destination_handle();
    return 0;
}
