#include "archive_7zip_bridge.h"
#include "smb_directory_handle_guard.h"

#include <algorithm>
#include <assert.h>
#include <stdint.h>
#include <cstdio>
#include <functional>

#include <map>
#include <memory>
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
    MemoryRemoteFileOps()
        : path_object_(new MemoryObject("abc", 1)), open_object_(), replace_after_open_(false) {}

    void replace_path_after_next_open() { replace_after_open_ = true; }
    bool has_open_handle() const { return !!open_object_; }

    void replace_path_object() {
        path_object_.reset(new MemoryObject("1234567", 2));
    }

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags, archive::ArchiveRemoteHandle* handle) override {
        if (!handle || path != "media/archive.zip" || flags != archive::ARCHIVE_REMOTE_OPEN_READ)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        open_object_ = path_object_;
        if (replace_after_open_) {
            replace_path_object();
            replace_after_open_ = false;
        }
        *handle = 1;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle,
            uint8_t* buffer,
            size_t requested,
            uint64_t offset,
            size_t* actual) override {
        if (!open_object_ || handle != 1 || !actual || (!buffer && requested != 0))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        *actual = 0;
        if (offset >= open_object_->bytes.size()) return archive::ArchiveRemoteStatus();
        const size_t available = open_object_->bytes.size() - static_cast<size_t>(offset);
        *actual = available < requested ? available : requested;
        for (size_t index = 0; index < *actual; ++index)
            buffer[index] = static_cast<uint8_t>(
                open_object_->bytes[static_cast<size_t>(offset) + index]);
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
        open_object_.reset();
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(const std::string& path, archive::ArchiveRemoteStat* stat) override {
        if (!stat || path != "media/archive.zip")
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(*path_object_, stat);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* stat) override {
        if (!stat || handle != 1 || !open_object_)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        fill_stat(*open_object_, stat);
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
    struct MemoryObject {
        MemoryObject(const std::string& value, uint64_t identity)
            : bytes(value), index_number(identity) {}
        std::string bytes;
        uint64_t index_number;
    };

    static void fill_stat(const MemoryObject& object, archive::ArchiveRemoteStat* stat) {
        stat->exists = true;
        stat->is_directory = false;
        stat->type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        stat->size = object.bytes.size();
        stat->identity_available = true;
        stat->index_number = object.index_number;
        stat->storage_identity = std::string(64, 'b');
    }

    std::shared_ptr<MemoryObject> path_object_;
    std::shared_ptr<MemoryObject> open_object_;
    bool replace_after_open_;
};

class ZipExtractRemoteFileOps : public archive::ArchiveRemoteFileOps {
public:
    ZipExtractRemoteFileOps()
        : objects_(), handles_(), read_open_counts_(), read_open_attempts_(),
          path_stat_attempts_(), next_handle_(1), next_index_(2), mkdir_calls(0), create_calls(0),
          rename_calls(0), unlink_calls(0), rmdir_calls(0), mkdir_race(false),
          fail_new_directory_guard(false), foreign_temp_storage(false), fail_second_write(false),
          replace_source_after_open(false), mutation_without_parent_guard(false), foreign_injections(0),
          peak_directory_handles(0), peak_all_handles(0) {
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
        objects_["media/archive.zip"] = std::shared_ptr<Object>(
            new Object(false, std::vector<uint8_t>(zip, zip + sizeof(zip)), 1));
        put_directory("/");
        put_directory("output");
    }

    void use_two_entry_zip() {
        // 标准库生成的 stored ZIP：a.txt=x，b.txt=y；真实 handler 负责解析与 CRC。
        static const uint8_t zip[] = {
            0x50, 0x4b, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x4e, 0x5d, 0x83, 0x16, 0xdc, 0x8c, 0x01, 0x00, 0x00, 0x00, 0x01, 0x00,
            0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x61, 0x2e, 0x74, 0x78, 0x74, 0x78,
            0x50, 0x4b, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x4e, 0x5d, 0x15, 0x26, 0xdb, 0xfb, 0x01, 0x00, 0x00, 0x00, 0x01, 0x00,
            0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x62, 0x2e, 0x74, 0x78, 0x74, 0x79,
            0x50, 0x4b, 0x01, 0x02, 0x14, 0x00, 0x14, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x4e, 0x5d, 0x83, 0x16, 0xdc, 0x8c, 0x01, 0x00, 0x00, 0x00,
            0x01, 0x00, 0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x80, 0x01, 0x00, 0x00, 0x00, 0x00, 0x61, 0x2e,
            0x74, 0x78, 0x74, 0x50, 0x4b, 0x01, 0x02, 0x14, 0x00, 0x14, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x4e, 0x5d, 0x15, 0x26, 0xdb, 0xfb, 0x01,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x05, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x80, 0x01, 0x24, 0x00, 0x00,
            0x00, 0x62, 0x2e, 0x74, 0x78, 0x74, 0x50, 0x4b, 0x05, 0x06, 0x00, 0x00,
            0x00, 0x00, 0x02, 0x00, 0x02, 0x00, 0x66, 0x00, 0x00, 0x00, 0x48, 0x00,
            0x00, 0x00, 0x00, 0x00,
        };
        put_file("media/archive.zip", std::vector<uint8_t>(zip, zip + sizeof(zip)));
    }

    void add_companion() {
        objects_["media/archive.z01"] = std::shared_ptr<Object>(
            new Object(false, std::vector<uint8_t>(4, 'p'), next_index_++));
    }

    size_t read_open_count(const std::string& path) const {
        const std::map<std::string, size_t>::const_iterator found = read_open_counts_.find(path);
        return found == read_open_counts_.end() ? 0U : found->second;
    }

    size_t read_open_attempt_count(const std::string& path) const {
        const std::map<std::string, size_t>::const_iterator found = read_open_attempts_.find(path);
        return found == read_open_attempts_.end() ? 0U : found->second;
    }

    size_t path_stat_attempt_count(const std::string& path) const {
        const std::map<std::string, size_t>::const_iterator found = path_stat_attempts_.find(path);
        return found == path_stat_attempts_.end() ? 0U : found->second;
    }

    size_t open_handle_count() const { return handles_.size(); }

    void configure_subpath(const std::string& subpath) {
        assert(handles_.empty() && configuration_subpath_.empty());
        std::map<std::string, std::shared_ptr<Object> > relocated;
        for (const auto& path : objects_) relocated[path.first == "/" ? subpath : subpath + "/" + path.first] = path.second;
        objects_.swap(relocated);
        configuration_subpath_ = subpath;
    }
    const std::vector<std::string>& io_paths() const { return io_paths_; }

    void put_directory(const std::string& path) {
        const auto prior = objects_.find(normalize(path));
        assert(prior == objects_.end() || !directory_held(prior->second));
        objects_[normalize(path)] = std::shared_ptr<Object>(new Object(true, {}, next_index_++));
    }
    void put_file(const std::string& path, const std::vector<uint8_t>& bytes) {
        const auto prior = objects_.find(normalize(path));
        assert(prior == objects_.end() || !directory_held(prior->second));
        objects_[normalize(path)] = std::shared_ptr<Object>(new Object(false, bytes, next_index_++));
    }
    void erase_for_test(const std::string& path) { assert(handles_.empty()); objects_.erase(normalize(path)); }
    archive::ArchiveRemoteStat& mutable_stat(const std::string& path) { return objects_.at(normalize(path))->stat; }
    bool has_path(const std::string& path) const { return objects_.count(normalize(path)) != 0; }
    std::map<std::string, std::vector<uint8_t> > file_bytes() const {
        std::map<std::string, std::vector<uint8_t> > result;
        for (const auto& value : objects_) if (!value.second->stat.is_directory) result[value.first] = value.second->bytes;
        return result;
    }
    bool old_bytes_preserved(const std::map<std::string, std::vector<uint8_t> >& before) const {
        for (const auto& value : before) {
            const auto found = objects_.find(value.first);
            if (found == objects_.end() || found->second->bytes != value.second) return false;
        }
        return true;
    }
    void reset_mutations() {
        mkdir_calls = create_calls = rename_calls = unlink_calls = rmdir_calls = 0;
        mutation_without_parent_guard = false;
        peak_directory_handles = peak_all_handles = 0;
    }
    bool no_mutations() const {
        return mkdir_calls == 0 && create_calls == 0 && rename_calls == 0 && unlink_calls == 0 && rmdir_calls == 0;
    }
    std::vector<int> directory_flags;
    std::vector<bool> rmdir_parent_held;

    archive::ArchiveRemoteStatus open(
            const std::string& path, int flags, archive::ArchiveRemoteHandle* handle) override {
        if (!handle) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::string key = normalize(path);
        io_paths_.push_back(key);
        const std::map<std::string, std::shared_ptr<Object> >::iterator found = objects_.find(key);
        const bool exists = found != objects_.end();
        if (flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) {
            directory_flags.push_back(flags);
            if (!(flags & archive::ARCHIVE_REMOTE_OPEN_READ) || !(flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) ||
                    (flags & archive::ARCHIVE_REMOTE_OPEN_DELETE))
                return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
            if (fail_new_directory_guard && key == normalize("output/new") && exists)
                return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
            if (!exists) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
            if (found->second->stat.type != archive::ARCHIVE_REMOTE_DIRECTORY)
                return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
        } else if ((flags & archive::ARCHIVE_REMOTE_OPEN_READ) &&
                !(flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE)) {
            ++read_open_attempts_[path];
            if (!exists || found->second->stat.is_directory)
                return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
            ++read_open_counts_[path];
        } else if ((flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) &&
                (flags & archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE)) {
            ++create_calls;
            record_parent_guard(key);
            if (exists) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
            objects_[key] = std::shared_ptr<Object>(new Object(false, std::vector<uint8_t>(), next_index_++));
            if (foreign_temp_storage) objects_[key]->stat.storage_identity = std::string(64, 'c');
        } else {
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        }
        *handle = next_handle_++;
        handles_[*handle] = objects_.find(key)->second;
        handle_flags_[*handle] = flags;
        peak_all_handles = std::max(peak_all_handles, handles_.size());
        size_t directory_handles = 0;
        for (const auto& opened : handle_flags_) if (opened.second & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY)
            ++directory_handles;
        peak_directory_handles = std::max(peak_directory_handles, directory_handles);
        if (replace_source_after_open && key == normalize("media/archive.zip") &&
                flags == archive::ARCHIVE_REMOTE_OPEN_READ) {
            const auto bytes = handles_[*handle]->bytes;
            put_file(path, bytes);
            replace_source_after_open = false;
        }
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus pread(
            archive::ArchiveRemoteHandle handle, uint8_t* bytes, size_t count,
            uint64_t offset, size_t* actual) override {
        const std::map<archive::ArchiveRemoteHandle, std::shared_ptr<Object> >::const_iterator found =
            handles_.find(handle);
        if (found == handles_.end() || found->second->stat.is_directory || !bytes || !actual)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::vector<uint8_t>& file = found->second->bytes;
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
        const std::map<archive::ArchiveRemoteHandle, std::shared_ptr<Object> >::const_iterator found =
            handles_.find(handle);
        if (found == handles_.end() || found->second->stat.is_directory || !bytes || !actual ||
                offset > static_cast<uint64_t>(SIZE_MAX))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        std::vector<uint8_t>& file = found->second->bytes;
        if (fail_second_write && path_of(found->second).find(".b.txt.") != std::string::npos)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NETWORK);
        if (!late_foreign_path.empty()) {
            put_file(late_foreign_path, {9});
            injected_foreign_path = late_foreign_path;
            late_foreign_path.clear();
            ++foreign_injections;
        }
        if (offset != file.size()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        file.insert(file.end(), bytes, bytes + count);
        found->second->stat.size = file.size();
        *actual = count;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        if (!handle || handles_.erase(*handle) != 1)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        handle_flags_.erase(*handle);
        *handle = archive::kArchiveRemoteInvalidHandle;
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat_handle(
            archive::ArchiveRemoteHandle handle, archive::ArchiveRemoteStat* stat) override {
        const std::map<archive::ArchiveRemoteHandle, std::shared_ptr<Object> >::const_iterator found =
            handles_.find(handle);
        if (!stat || found == handles_.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(*found->second, stat);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus stat(
            const std::string& path, archive::ArchiveRemoteStat* stat) override {
        ++path_stat_attempts_[path];
        io_paths_.push_back(normalize(path));
        if (!stat) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        const std::map<std::string, std::shared_ptr<Object> >::const_iterator found = objects_.find(normalize(path));
        if (found == objects_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        fill_stat(*found->second, stat);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus mkdir(const std::string& path) override {
        ++mkdir_calls;
        record_parent_guard(normalize(path));
        if (mkdir_race && normalize(path) == normalize("output/new")) {
            put_directory(path);
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        }
        if (objects_.find(normalize(path)) != objects_.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        put_directory(path);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) override {
        ++rename_calls;
        return move_object(normalize(source), normalize(destination));
    }

    archive::ArchiveRemoteStatus rename_no_replace(const std::string& source,
            const std::string& destination) override {
        ++rename_calls;
        archive::ArchiveRemoteStat destination_stat;
        const auto status = stat(destination, &destination_stat);
        if (status.ok()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (status.code != archive::ARCHIVE_REMOTE_NOT_FOUND) return status;
        return move_object(normalize(source), normalize(destination));
    }

    archive::ArchiveRemoteStatus rename_handle_no_replace(archive::ArchiveRemoteHandle handle,
            const std::string& destination) override {
        ++rename_calls;
        const auto found = handles_.find(handle);
        if (found == handles_.end() || !(handle_flags_.at(handle) & archive::ARCHIVE_REMOTE_OPEN_DELETE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        return move_object(path_of(found->second), normalize(destination));
    }

    archive::ArchiveRemoteStatus unlink_handle(archive::ArchiveRemoteHandle handle) override {
        ++unlink_calls;
        const auto found = handles_.find(handle);
        if (found == handles_.end() || !(handle_flags_.at(handle) & archive::ARCHIVE_REMOTE_OPEN_DELETE))
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_PROTOCOL);
        return remove_object(path_of(found->second));
    }

    archive::ArchiveRemoteStatus move_object(const std::string& source, const std::string& destination) {
        record_parent_guard(source);
        record_parent_guard(destination);
        const std::map<std::string, std::shared_ptr<Object> >::iterator file = objects_.find(source);
        if (file == objects_.end()) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (directory_held(file->second)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        if (objects_.find(destination) != objects_.end())
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        objects_[destination] = file->second;
        objects_.erase(file);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus unlink(const std::string& path) override {
        ++unlink_calls;
        return remove_object(normalize(path));
    }

    archive::ArchiveRemoteStatus remove_object(const std::string& path) {
        record_parent_guard(path);
        const std::map<std::string, std::shared_ptr<Object> >::iterator found = objects_.find(path);
        if (found == objects_.end() || found->second->stat.is_directory)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        objects_.erase(found);
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus rmdir(const std::string& path) override {
        ++rmdir_calls;
        const std::string key = normalize(path);
        const auto slash = key.find_last_of('/');
        const auto parent = objects_.find(slash == std::string::npos ? "/" : key.substr(0, slash));
        rmdir_parent_held.push_back(parent != objects_.end() && directory_held(parent->second));
        const std::map<std::string, std::shared_ptr<Object> >::iterator found = objects_.find(key);
        if (found == objects_.end() || !found->second->stat.is_directory)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_NOT_FOUND);
        if (directory_held(found->second)) return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        for (const auto& child : objects_) if ((key == "/" && child.first != "/") ||
                child.first.compare(0, key.size() + 1, key + "/") == 0)
            return archive::ArchiveRemoteStatus(archive::ARCHIVE_REMOTE_FILE_IN_USE);
        objects_.erase(found);
        return archive::ArchiveRemoteStatus();
    }

    const std::vector<uint8_t>& file(const std::string& path) const { return objects_.at(normalize(path))->bytes; }

private:
    struct Object {
        Object(bool is_directory, const std::vector<uint8_t>& data, uint64_t identity)
            : directory(is_directory), bytes(data), index_number(identity), stat() {
            stat.exists = true; stat.is_directory = is_directory;
            stat.type = is_directory ? archive::ARCHIVE_REMOTE_DIRECTORY : archive::ARCHIVE_REMOTE_REGULAR_FILE;
            stat.size = data.size(); stat.identity_available = true; stat.index_number = identity;
            stat.storage_identity = std::string(64, 'b');
            stat.mtime_available = stat.change_time_available = true;
            stat.mtime_ticks_since_1601 = 30; stat.change_time_ticks_since_1601 = 40;
        }
        bool directory;
        std::vector<uint8_t> bytes;
        uint64_t index_number;
        archive::ArchiveRemoteStat stat;
    };

    static void fill_stat(const Object& object, archive::ArchiveRemoteStat* stat) {
        *stat = object.stat;
    }

    std::string normalize(const std::string& path) const {
        const auto first = path.find_first_not_of('/');
        const std::string relative = first == std::string::npos ? "" : path.substr(first);
        return configuration_subpath_.empty() ? (relative.empty() ? "/" : relative)
            : (relative.empty() ? configuration_subpath_ : configuration_subpath_ + "/" + relative);
    }
    std::string path_of(const std::shared_ptr<Object>& object) const {
        for (const auto& path : objects_) if (path.second == object) return path.first;
        return "";
    }
    bool directory_held(const std::shared_ptr<Object>& object) const {
        for (const auto& handle : handles_) if (handle.second == object &&
                (handle_flags_.at(handle.first) & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY)) return true;
        return false;
    }
    void record_parent_guard(const std::string& path) {
        const auto slash = path.find_last_of('/');
        const auto parent = objects_.find(slash == std::string::npos ? normalize("/") : path.substr(0, slash));
        if (parent == objects_.end() || !directory_held(parent->second)) mutation_without_parent_guard = true;
    }

    std::map<std::string, std::shared_ptr<Object> > objects_;
    std::string configuration_subpath_;
    std::vector<std::string> io_paths_;
    std::map<archive::ArchiveRemoteHandle, std::shared_ptr<Object> > handles_;
    std::map<archive::ArchiveRemoteHandle, int> handle_flags_;
    std::map<std::string, size_t> read_open_counts_;
    std::map<std::string, size_t> read_open_attempts_;
    std::map<std::string, size_t> path_stat_attempts_;
    archive::ArchiveRemoteHandle next_handle_;
    uint64_t next_index_;
public:
    size_t mkdir_calls, create_calls, rename_calls, unlink_calls, rmdir_calls;
    bool mkdir_race, fail_new_directory_guard, foreign_temp_storage, fail_second_write;
    bool replace_source_after_open, mutation_without_parent_guard;
    size_t foreign_injections;
    std::string late_foreign_path, injected_foreign_path;
    size_t peak_directory_handles, peak_all_handles;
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

void test_seek_end_uses_open_object_after_path_replacement() {
    MemoryRemoteFileOps ops;
    archive::Archive7zipInputStream stream(ops, "media/archive.zip");
    assert(stream.open().ok());
    ops.replace_path_object();

    archive::ArchiveRemoteStat path_stat;
    assert(ops.stat("media/archive.zip", &path_stat).ok());
    assert(path_stat.size == 7U && path_stat.index_number == 2U);

    uint64_t position = 0;
    assert(stream.seek(-1, 2, &position) == archive::ARCHIVE_REMOTE_OK);
    assert(position == 2U);
    uint8_t byte = 0;
    const archive::ArchiveReadResult read = stream.read(&byte, 1);
    assert(read.status.ok() && read.bytes_read == 1U && byte == 'c');
    assert(stream.close().ok());
}

void test_com_get_size_uses_open_object_after_path_replacement() {
    MemoryRemoteFileOps ops;
    ops.replace_path_after_next_open();
    uint64_t size = 0;
    assert(archive::archive_host_probe_input_size(ops, "media/archive.zip", &size) ==
           archive::ARCHIVE_EXTRACT_OK);
    assert(size == 3U);
    archive::ArchiveRemoteStat path_stat;
    assert(ops.stat("media/archive.zip", &path_stat).ok());
    assert(path_stat.size == 7U && path_stat.index_number == 2U);
    assert(!ops.has_open_handle());
}

archive::ArchiveExtractRequest noop_valid_request(const std::string& source) {
    archive::ArchiveExtractRequest request;
    request.source_path = source;
    request.volume_paths.push_back(source);
    archive::ArchiveVolumeSnapshot volume;
    volume.path = source;
    volume.stat.exists = true;
    volume.stat.type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
    volume.stat.identity_available = true;
    volume.stat.index_number = 1;
    volume.stat.storage_identity = std::string(64, 'b');
    request.volume_snapshots.push_back(volume);
    request.root.path = "/";
    request.root.presence = archive::ARCHIVE_PATH_PRESENT;
    request.root.stat = volume.stat;
    request.root.stat.type = archive::ARCHIVE_REMOTE_DIRECTORY;
    request.root.stat.is_directory = true;
    request.root.stat.index_number = 2;
    archive::ArchiveSourceEntrySnapshot entry;
    entry.metadata.path = "a.txt";
    entry.relative_path = "a.txt";
    request.source_entries.push_back(entry);
    archive::ArchiveTargetSnapshot target;
    target.native_index = 0; target.output_path = "a.txt"; target.conflict_mode = 0;
    target.expected.path = "a.txt"; target.expected.presence = archive::ARCHIVE_PATH_ABSENT;
    request.targets.push_back(target);
    return request;
}

archive::ArchiveExtractRequest identity_request(ZipExtractRemoteFileOps& ops, bool overwrite,
        bool include_second, bool companion);

void test_bridge_preserves_remote_open_failure_after_full_7zip_linkage() {
    NoopRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveInspectRequest request;
    request.source_path = "media/archive.7z.001";
    request.volume_paths.push_back(request.source_path);

    const archive::ArchiveInspectResult result = bridge.inspect(request, nullptr);
    assert(result.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    assert(result.upstream_revision == archive::kArchive7zipUpstreamRevision);
    assert(result.entries.empty());

    archive::ArchiveExtractRequest extract_request = noop_valid_request(request.source_path);
    const archive::ArchiveExtractResult extract_result = bridge.extract(
        extract_request, nullptr, nullptr);
    assert(extract_result.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    assert(extract_result.committed_items == 0U);
    assert(extract_result.committed_bytes == 0U);
}

void test_inspect_preopens_every_enumerated_volume() {
    ZipExtractRemoteFileOps source_only_ops;
    archive::ArchiveInspectRequest source_only;
    source_only.source_path = "media/archive.zip";
    source_only.volume_paths.push_back(source_only.source_path);
    const archive::ArchiveInspectResult source_result =
        archive::Archive7zipBridge(source_only_ops).inspect(source_only, nullptr);
    assert(source_result.code == archive::ARCHIVE_EXTRACT_OK);
    assert(source_result.entries.size() == 1U);
    assert(source_result.volume_snapshots.size() == 1U);
    assert(source_result.volume_snapshots[0].path == source_only.source_path);
    assert(source_only_ops.read_open_count("media/archive.zip") == 1U);
    assert(source_only_ops.open_handle_count() == 0U);

    ZipExtractRemoteFileOps ops;
    ops.add_companion();
    archive::ArchiveInspectRequest request;
    request.source_path = "media/archive.zip";
    request.volume_paths.push_back("media/archive.z01");
    request.volume_paths.push_back(request.source_path);
    const archive::ArchiveInspectResult result =
        archive::Archive7zipBridge(ops).inspect(request, nullptr);

    assert(result.code == archive::ARCHIVE_EXTRACT_OK);
    assert(result.entries.size() == 1U);
    assert(result.volume_paths == request.volume_paths);
    assert(result.volume_snapshots.size() == 2U);
    assert(result.volume_snapshots[0].path == "media/archive.z01");
    assert(result.volume_snapshots[1].path == "media/archive.zip");
    assert(result.volume_snapshots[0].stat.index_number !=
           result.volume_snapshots[1].stat.index_number);
    assert(ops.read_open_count("media/archive.z01") == 1U);
    assert(ops.read_open_count("media/archive.zip") == 1U);
    assert(ops.open_handle_count() == 0U);
}

void test_inspect_rejects_missing_enumerated_volume() {
    ZipExtractRemoteFileOps ops;
    archive::ArchiveInspectRequest request;
    request.source_path = "media/archive.zip";
    request.volume_paths.push_back("media/archive.z01");
    request.volume_paths.push_back(request.source_path);

    const archive::ArchiveInspectResult result =
        archive::Archive7zipBridge(ops).inspect(request, nullptr);
    assert(result.code == archive::ARCHIVE_EXTRACT_MISSING_VOLUME);
    assert(ops.read_open_count("media/archive.zip") == 1U);
    assert(ops.read_open_count("media/archive.z01") == 0U);
    assert(ops.open_handle_count() == 0U);
}

void test_unlisted_get_stream_never_opens_remote_path() {
    ZipExtractRemoteFileOps ops;
    ops.add_companion();
    archive::ArchiveInspectRequest request;
    request.source_path = "media/archive.zip";
    request.volume_paths.push_back(request.source_path);
    const uint16_t password_text[] = { 's', 'e', 'c', 'r', 'e', 't' };
    archive::ArchivePassword password(password_text, sizeof(password_text) / sizeof(password_text[0]));

    assert(archive::archive_host_probe_unlisted_volume(
               ops, request, "archive.z01", "archive.zip", &password) ==
           archive::ARCHIVE_EXTRACT_INVALID_VOLUME_NAME);
    assert(ops.read_open_count("media/archive.zip") == 1U);
    assert(ops.read_open_attempt_count("media/archive.zip") == 1U);
    assert(ops.read_open_attempt_count("media/archive.z01") == 0U);
    assert(ops.path_stat_attempt_count("media/archive.zip") == 1U);
    assert(ops.path_stat_attempt_count("media/archive.z01") == 0U);
    assert(ops.open_handle_count() == 0U);
}

void test_extract_contract_rejects_duplicate_indexes_and_unsafe_destination() {
    NoopRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveExtractRequest request = noop_valid_request("media/archive.zip");
    auto duplicate = request.targets[0];
    duplicate.output_path = "b.bin";
    duplicate.expected.path = duplicate.output_path;
    request.targets.push_back(duplicate);
    assert(bridge.extract(request, nullptr, nullptr).code == archive::ARCHIVE_EXTRACT_INVALID_REQUEST);

    auto second_source = request.source_entries[0];
    second_source.metadata.index = 1;
    second_source.metadata.path = "b.bin";
    second_source.relative_path = "b.bin";
    request.source_entries.push_back(second_source);
    request.targets[1].native_index = 1;
    request.targets[1].output_path = "../escape.bin";
    request.targets[1].expected.path = "../escape.bin";
    assert(bridge.extract(request, nullptr, nullptr).code == archive::ARCHIVE_EXTRACT_INVALID_REQUEST);
}

void test_bridge_extracts_a_real_zip_to_a_transactional_output() {
    ZipExtractRemoteFileOps ops;
    archive::Archive7zipBridge bridge(ops);
    archive::ArchiveExtractRequest request = identity_request(ops, false, false, false);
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
    archive::ArchiveExtractRequest request = noop_valid_request("media/archive.7z.001");
    request.operation_token = 0x7a11ULL;

    archive::Archive7zipBridge::cancel(request.operation_token);
    const archive::ArchiveExtractResult result = bridge.extract(request, nullptr, nullptr);

    assert(result.code == archive::ARCHIVE_REMOTE_CANCELED);
}

archive::ArchivePathSnapshot path_snapshot(ZipExtractRemoteFileOps& ops, const std::string& path) {
    archive::ArchivePathSnapshot result;
    result.path = path;
    const archive::ArchiveRemoteStatus status = ops.stat(path, &result.stat);
    assert(status.ok() || status.code == archive::ARCHIVE_REMOTE_NOT_FOUND);
    result.presence = status.ok() ? archive::ARCHIVE_PATH_PRESENT : archive::ARCHIVE_PATH_ABSENT;
    return result;
}

archive::ArchiveExtractRequest identity_request(ZipExtractRemoteFileOps& ops, bool overwrite = false,
        bool include_second = false, bool companion = false) {
    archive::ArchiveInspectRequest inspect_request;
    inspect_request.source_path = "media/archive.zip";
    if (companion) inspect_request.volume_paths.push_back("media/archive.z01");
    inspect_request.volume_paths.push_back(inspect_request.source_path);
    const archive::ArchiveInspectResult inspected = archive::Archive7zipBridge(ops).inspect(inspect_request, nullptr);
    assert(inspected.code == archive::ARCHIVE_EXTRACT_OK && !inspected.entries.empty());
    archive::ArchiveExtractRequest request;
    request.source_path = inspect_request.source_path;
    request.volume_paths = inspected.volume_paths;
    request.volume_snapshots = inspected.volume_snapshots;
    request.destination_directory = "output";
    request.operation_token = 0x8100;
    request.root = path_snapshot(ops, "/");
    request.parents.push_back(path_snapshot(ops, "output"));
    for (const auto& entry : inspected.entries) {
        archive::ArchiveSourceEntrySnapshot source;
        source.metadata = entry;
        source.relative_path = "output/" + entry.path;
        request.source_entries.push_back(source);
        if (!include_second && entry.index != 0) continue;
        archive::ArchiveTargetSnapshot target;
        target.native_index = entry.index;
        target.output_path = source.relative_path;
        target.conflict_mode = overwrite ? 1 : 0;
        target.expected = path_snapshot(ops, target.output_path);
        request.targets.push_back(target);
    }
    ops.reset_mutations();
    return request;
}

void set_output(archive::ArchiveExtractRequest& request, const std::string& path) {
    request.targets[0].output_path = path;
    request.targets[0].expected.path = path;
}

bool report_identity_case(const char* name, const archive::ArchiveExtractResult& result,
        const ZipExtractRemoteFileOps& ops, bool code_ok, bool writes_ok, bool bytes_ok) {
    const bool handles_ok = ops.open_handle_count() == 0;
    const bool passed = code_ok && writes_ok && bytes_ok && handles_ok;
    std::printf("IDENTITY_CASE name=%s code=%d committed_items=%u committed_bytes=%llu "
        "mkdir=%zu create=%zu rename=%zu unlink=%zu rmdir=%zu code_ok=%d writes_ok=%d bytes=%d handles=%zu "
        "peak_dir_handles=%zu peak_all_handles=%zu residuals=%zu result=%s\n",
        name, result.code, result.committed_items, static_cast<unsigned long long>(result.committed_bytes),
        ops.mkdir_calls, ops.create_calls, ops.rename_calls, ops.unlink_calls, ops.rmdir_calls,
        code_ok ? 1 : 0, writes_ok ? 1 : 0, bytes_ok ? 1 : 0, ops.open_handle_count(),
        ops.peak_directory_handles, ops.peak_all_handles, result.residual_paths.size(), passed ? "PASS" : "FAIL");
    for (const auto& path : result.residual_paths) std::printf("IDENTITY_RESIDUAL name=%s path=%s\n", name, path.c_str());
    std::fflush(stdout);
    return passed;
}

bool identity_create_control() {
    ZipExtractRemoteFileOps ops;
    const auto request = identity_request(ops);
    const auto before = ops.file_bytes();
    const auto result = archive::Archive7zipBridge(ops).extract(request, nullptr, nullptr);
    return report_identity_case("legal_create", result, ops,
        result.code == archive::ARCHIVE_EXTRACT_OK && result.committed_items == 1 && result.committed_bytes == 1,
        ops.create_calls == 1 && ops.rename_calls == 1 && ops.unlink_calls == 0 && ops.rmdir_calls == 0,
        ops.old_bytes_preserved(before) && ops.has_path("output/a.txt") && ops.file("output/a.txt") == std::vector<uint8_t>(1, 'x'));
}

bool identity_basic_control(bool overwrite) {
    ZipExtractRemoteFileOps ops;
    if (overwrite) ops.put_file("output/a.txt", {9});
    auto request = identity_request(ops, overwrite);
    const std::string output = overwrite ? "output/a.txt" : "output/a(1).txt";
    if (!overwrite) set_output(request, output);
    auto before = ops.file_bytes();
    if (overwrite) before.erase(output);
    const auto result = archive::Archive7zipBridge(ops).extract(request, nullptr, nullptr);
    return report_identity_case(overwrite ? "legal_overwrite" : "legal_renamed_create", result, ops,
        result.code == archive::ARCHIVE_EXTRACT_OK && result.committed_items == 1 && result.committed_bytes == 1,
        ops.create_calls == 1 && ops.rmdir_calls == 0,
        ops.old_bytes_preserved(before) && ops.has_path(output) && ops.file(output) == std::vector<uint8_t>(1, 'x'));
}

struct IdentityNegativeCase {
    const char* name;
    bool overwrite;
    bool pair;
    bool companion;
    int expected_code;
    std::function<void(ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest&)> change;
};

bool identity_negative(const IdentityNegativeCase& test) {
    ZipExtractRemoteFileOps ops;
    if (test.pair) ops.use_two_entry_zip();
    if (test.companion) ops.add_companion();
    if (test.overwrite) ops.put_file("output/a.txt", {9});
    auto request = identity_request(ops, test.overwrite, false, test.companion);
    test.change(ops, request);
    const auto before = ops.file_bytes();
    ops.reset_mutations();
    const auto result = archive::Archive7zipBridge(ops).extract(request, nullptr, nullptr);
    return report_identity_case(test.name, result, ops,
        result.code == test.expected_code && result.committed_items == 0 && result.committed_bytes == 0,
        ops.no_mutations(), ops.old_bytes_preserved(before));
}

int test_identity_matrix() {
    // 第一个真实成功 control 不成立时不解释身份负例，也不继续运行矩阵。
    if (!identity_create_control()) {
        std::printf("IDENTITY_MATRIX fixture=FAILED negatives=NOT_RUN\n");
        return 2;
    }
    if (!identity_basic_control(true) || !identity_basic_control(false)) {
        std::printf("IDENTITY_MATRIX fixture=FAILED negatives=NOT_RUN\n");
        return 2;
    }
    int cases = 3;
    int failures = 0;
    const int changed = archive::ARCHIVE_REMOTE_REMOTE_CHANGED;
    const int invalid = archive::ARCHIVE_EXTRACT_INVALID_REQUEST;
    std::vector<IdentityNegativeCase> negatives;
    const auto add = [&negatives](const char* name, bool overwrite, bool pair, bool companion, int code,
            const std::function<void(ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest&)>& change) {
        negatives.push_back(IdentityNegativeCase{name, overwrite, pair, companion, code, change});
    };
    add("source_identity", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("media/archive.zip").index_number;
    });
    add("source_storage", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.mutable_stat("media/archive.zip").storage_identity = std::string(64, 'c');
    });
    add("source_size", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("media/archive.zip").size;
    });
    add("source_mtime", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("media/archive.zip").mtime_ticks_since_1601;
    });
    add("source_ctime", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("media/archive.zip").change_time_ticks_since_1601;
    });
    add("source_path_replaced_after_open", false, false, false, changed,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) { ops.replace_source_after_open = true; });
    add("companion_identity", false, false, true, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("media/archive.z01").index_number;
    });
    add("full_entries_missing", false, true, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.source_entries.pop_back();
    });
    add("full_entries_extra", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        auto extra = request.source_entries[0]; extra.metadata.index = 1; extra.metadata.path = "b.txt";
        extra.relative_path = "output/b.txt"; request.source_entries.push_back(extra);
    });
    add("skipped_entry_metadata", false, true, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        ++request.source_entries[1].metadata.unpacked_size;
    });
    add("entry_raw_path", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.source_entries[0].metadata.path = "original.txt";
        request.source_entries[0].relative_path = "output/original.txt";
    });
    add("entry_directory", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.source_entries[0].metadata.is_directory = true;
        request.parents.push_back(request.targets[0].expected);
    });
    add("entry_encrypted", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.source_entries[0].metadata.is_encrypted = true;
    });
    add("entry_unpacked", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        ++request.source_entries[0].metadata.unpacked_size;
    });
    add("entry_packed", false, false, false, changed, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        ++request.source_entries[0].metadata.packed_size;
    });
    add("root_identity", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("/").index_number;
    });
    add("root_storage", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.mutable_stat("/").storage_identity = std::string(64, 'c');
    });
    add("root_type", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        auto& stat = ops.mutable_stat("/"); stat.type = archive::ARCHIVE_REMOTE_REGULAR_FILE; stat.is_directory = false;
    });
    add("parent_identity", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("output").index_number;
    });
    add("parent_storage", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.mutable_stat("output").storage_identity = std::string(64, 'c');
    });
    add("parent_type", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        auto& stat = ops.mutable_stat("output"); stat.type = archive::ARCHIVE_REMOTE_REGULAR_FILE; stat.is_directory = false;
    });
    add("target_identity", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("output/a.txt").index_number;
    });
    add("target_storage", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.mutable_stat("output/a.txt").storage_identity = std::string(64, 'c');
    });
    add("target_type", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        auto& stat = ops.mutable_stat("output/a.txt"); stat.type = archive::ARCHIVE_REMOTE_DIRECTORY; stat.is_directory = true;
    });
    add("target_size", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("output/a.txt").size;
    });
    add("target_mtime", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("output/a.txt").mtime_ticks_since_1601;
    });
    add("target_ctime", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ++ops.mutable_stat("output/a.txt").change_time_ticks_since_1601;
    });
    add("target_disappeared", true, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.erase_for_test("output/a.txt");
    });
    add("create_reappeared", false, false, false, changed, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
        ops.put_file("output/a.txt", {9});
    });
    add("renamed_create_reappeared", false, false, false, changed,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            set_output(request, "output/a(1).txt");
            ops.put_file("output/a(1).txt", {9});
        });
    add("required_root_unset", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.root = archive::ArchivePathSnapshot();
    });
    add("required_volume_missing", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.volume_snapshots.clear();
    });
    add("required_parent_missing", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.parents.clear();
    });
    add("target_missing", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.targets[0].expected = archive::ArchivePathSnapshot();
        request.targets[0].expected.path = request.targets[0].output_path;
    });
    add("target_extra", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        auto extra = request.targets[0]; extra.native_index = 1; extra.output_path = "output/b.txt";
        extra.expected.path = extra.output_path; request.targets.push_back(extra);
    });
    add("target_index_mismatch", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.targets[0].native_index = 1;
    });
    add("target_path_mismatch", false, false, false, invalid, [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest& request) {
        request.targets[0].output_path = "output/b.txt";
    });
    add("renamed_overwrite", false, false, false, invalid, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
        ops.put_file("output/a(1).txt", {9}); set_output(request, "output/a(1).txt");
        request.targets[0].conflict_mode = 1;
        request.targets[0].expected = path_snapshot(ops, "output/a(1).txt");
    });
    add("forged_original_relative_path", false, false, false, invalid, [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
        ops.put_file("output/a(1).txt", {9}); set_output(request, "output/a(1).txt");
        request.source_entries[0].relative_path = "output/a(1).txt";
        request.targets[0].conflict_mode = 1;
        request.targets[0].expected = path_snapshot(ops, "output/a(1).txt");
    });
    // 不用 && 聚合，前一项失败也必须实际执行后一项。
    for (const auto& test : negatives) { if (!identity_negative(test)) ++failures; ++cases; }

    const auto control = [&failures, &cases](const char* name, bool overwrite, bool pair, bool companion,
            const std::function<void(ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest&)>& change,
            const std::function<bool(const archive::ArchiveExtractResult&, const ZipExtractRemoteFileOps&)>& check) {
        ZipExtractRemoteFileOps ops;
        if (pair) ops.use_two_entry_zip();
        if (companion) ops.add_companion();
        if (overwrite) ops.put_file("output/a.txt", {9});
        auto request = identity_request(ops, overwrite, false, companion);
        change(ops, request); ops.reset_mutations();
        auto protected_bytes = ops.file_bytes();
        const auto result = archive::Archive7zipBridge(ops).extract(request, nullptr, nullptr);
        if (!report_identity_case(name, result, ops, check(result, ops), true,
                ops.old_bytes_preserved(protected_bytes))) ++failures;
        ++cases;
    };
    const auto noop = [](ZipExtractRemoteFileOps&, archive::ArchiveExtractRequest&) {};
    const auto success = [](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
        return result.code == archive::ARCHIVE_EXTRACT_OK && result.committed_items == 1 && result.committed_bytes == 1 &&
            ops.has_path("output/a.txt") && ops.file("output/a.txt") == std::vector<uint8_t>(1, 'x');
    };
    control("mutation_holds_directory_guards", false, false, false, noop,
        [success](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            if (!success(result, ops) || ops.mutation_without_parent_guard || ops.directory_flags.empty()) return false;
            for (const int flags : ops.directory_flags) if (!(flags & archive::ARCHIVE_REMOTE_OPEN_READ) ||
                    !(flags & archive::ARCHIVE_REMOTE_OPEN_WRITE) || !(flags & archive::ARCHIVE_REMOTE_OPEN_DIRECTORY) ||
                    (flags & archive::ARCHIVE_REMOTE_OPEN_DELETE)) return false;
            return true;
        });
    control("full_source_with_skipped_entry", false, true, false, noop, success);
    control("full_enumerated_volumes", false, false, true, noop, success);
    control("directory_size_and_times_may_change", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) {
            for (const auto& path : {"/", "output"}) {
                auto& stat = ops.mutable_stat(path); ++stat.size;
                ++stat.mtime_ticks_since_1601; ++stat.change_time_ticks_since_1601;
            }
        }, success);
    control("unavailable_timestamps_zero", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            for (const auto& path : {"media/archive.zip", "/", "output"}) {
                auto& stat = ops.mutable_stat(path); stat.mtime_available = stat.change_time_available = false;
                stat.mtime_ticks_since_1601 = stat.change_time_ticks_since_1601 = 0;
            }
            request = identity_request(ops);
        }, success);
    for (const bool rename : {false, true}) {
        const std::string output = rename ? "output/a(1).txt" : "output/a.txt";
        control(rename ? "renamed_create_late_takeover" : "create_late_takeover", false, false, false,
            [rename, output](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
                if (rename) set_output(request, output);
                ops.late_foreign_path = output;
            }, [output](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
                return result.code == archive::ARCHIVE_REMOTE_ALREADY_EXISTS && result.committed_items == 0 &&
                    result.committed_bytes == 0 && result.residual_paths.empty() && ops.create_calls == 1 &&
                    ops.mkdir_calls == 0 && ops.rename_calls == 1 && ops.unlink_calls == 1 && ops.rmdir_calls == 0 &&
                    ops.foreign_injections == 1 && ops.injected_foreign_path == output &&
                    ops.has_path(output) && ops.file(output) == std::vector<uint8_t>(1, 9) &&
                    ops.file_bytes().size() == 2 && !ops.mutation_without_parent_guard;
            });
    }
    control("mkdir_absent_race", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            set_output(request, "output/new/a.txt"); request.parents.push_back(path_snapshot(ops, "output/new")); ops.mkdir_race = true;
        }, [changed](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            return result.code == changed && result.committed_items == 0 && result.committed_bytes == 0 &&
                ops.mkdir_calls == 1 && ops.create_calls == 0 && ops.rename_calls == 0 && ops.unlink_calls == 0 &&
                ops.rmdir_calls == 0 && ops.has_path("output/new");
        });
    control("created_directory_guard_failure_residual", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            set_output(request, "output/new/a.txt"); request.parents.push_back(path_snapshot(ops, "output/new"));
            ops.fail_new_directory_guard = true;
        }, [](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            return result.code == archive::ARCHIVE_REMOTE_NETWORK && result.committed_items == 0 && result.committed_bytes == 0 &&
                ops.mkdir_calls == 1 && ops.create_calls == 0 && ops.rename_calls == 0 && ops.unlink_calls == 0 &&
                ops.has_path("output/new") && result.residual_paths == std::vector<std::string>({"output/new"}) &&
                std::all_of(ops.rmdir_parent_held.begin(), ops.rmdir_parent_held.end(), [](bool held) { return held; });
        });
    control("foreign_temp_storage", true, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest&) { ops.foreign_temp_storage = true; },
        [changed](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            return result.code == changed && result.committed_items == 0 && result.committed_bytes == 0 &&
                ops.create_calls == 1 && ops.rename_calls == 0 && ops.file("output/a.txt") == std::vector<uint8_t>(1, 9);
        });
    control("partial_commit_preserves_first", false, true, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            ops.put_file("output/b.txt", {9}); request = identity_request(ops, false, true);
            request.targets[1].conflict_mode = 1; ops.fail_second_write = true;
        }, [](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            return result.code == archive::ARCHIVE_REMOTE_NETWORK && result.committed_items == 1 && result.committed_bytes == 1 &&
                ops.has_path("output/a.txt") && ops.file("output/a.txt") == std::vector<uint8_t>(1, 'x') &&
                ops.file("output/b.txt") == std::vector<uint8_t>(1, 9);
        });
    control("configuration_subpath_once", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            ops.configure_subpath("tenant"); request = identity_request(ops);
        }, [success](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            if (!success(result, ops)) return false;
            for (const auto& path : ops.io_paths()) if (path.find("tenant/tenant") != std::string::npos) return false;
            return true;
        });
    control("legal_64_directory_chain_resource_bound", false, false, false,
        [](ZipExtractRemoteFileOps& ops, archive::ArchiveExtractRequest& request) {
            std::string directory = "output";
            request.parents.clear();
            for (size_t depth = 0; depth < 64; ++depth) {
                if (depth != 0) {
                    directory += "/d";
                    ops.put_directory(directory);
                }
                request.parents.push_back(path_snapshot(ops, directory));
            }
            request.destination_directory = directory;
            for (auto& entry : request.source_entries)
                entry.relative_path = directory + "/" + entry.metadata.path;
            set_output(request, directory + "/a.txt");
        }, [](const archive::ArchiveExtractResult& result, const ZipExtractRemoteFileOps& ops) {
            std::string directory = "output";
            for (size_t depth = 1; depth < 64; ++depth) directory += "/d";
            const bool extract_control = result.code == archive::ARCHIVE_EXTRACT_OK &&
                result.committed_items == 1 && result.committed_bytes == 1 &&
                result.residual_paths.empty() && ops.has_path(directory + "/a.txt") &&
                ops.file(directory + "/a.txt") == std::vector<uint8_t>(1, 'x') &&
                !ops.mutation_without_parent_guard;
            const bool resource_bound = ops.peak_directory_handles <= 65 && ops.peak_all_handles <= 67;
            std::printf("IDENTITY_DEEP_CONTROL extract_control=%d resource_bound=%d peak_dir_handles=%zu peak_all_handles=%zu\n",
                extract_control ? 1 : 0, resource_bound ? 1 : 0, ops.peak_directory_handles, ops.peak_all_handles);
            return extract_control && resource_bound;
        });
    {
        // 新 typed 契约允许空 active 计划，但完整源身份与原密码必须保留。
        ZipExtractRemoteFileOps ops;
        auto request = identity_request(ops);
        request.targets.clear();
        const auto before = ops.file_bytes();
        const uint16_t raw_password[] = {'s', 'x'};
        archive::ArchivePassword password(raw_password, 2);
        const auto result = archive::Archive7zipBridge(ops).extract(request, &password, nullptr);
        const bool secret_unchanged = password.size() == 2 && password.data()[0] == 's' && password.data()[1] == 'x' &&
            raw_password[0] == 's' && raw_password[1] == 'x';
        if (!report_identity_case("typed_empty_active_full_source_green_only", result, ops,
                result.code == archive::ARCHIVE_EXTRACT_OK && result.committed_items == 0 &&
                    result.committed_bytes == 0 && result.residual_paths.empty() && secret_unchanged,
                ops.no_mutations(), ops.old_bytes_preserved(before))) ++failures;
        ++cases;
    }
    std::printf("IDENTITY_MATRIX cases=%d failures=%d\n", cases, failures);
    return failures == 0 ? 0 : 1;
}

}  // namespace

int main() {
    test_volume_resolver_rejects_escape_and_keeps_sibling();
    test_password_scope_wipes_all_code_units();
    test_input_stream_supports_random_read_and_seek_from_end();
    test_seek_end_uses_open_object_after_path_replacement();
    test_com_get_size_uses_open_object_after_path_replacement();
    test_bridge_preserves_remote_open_failure_after_full_7zip_linkage();
    test_inspect_preopens_every_enumerated_volume();
    test_inspect_rejects_missing_enumerated_volume();
    test_unlisted_get_stream_never_opens_remote_path();
    test_extract_contract_rejects_duplicate_indexes_and_unsafe_destination();
    test_bridge_extracts_a_real_zip_to_a_transactional_output();
    test_extract_honors_pending_cancellation_before_remote_open();
    return test_identity_matrix();
}
