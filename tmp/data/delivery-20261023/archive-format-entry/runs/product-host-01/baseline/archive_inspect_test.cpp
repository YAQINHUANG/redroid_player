#include "archive_7zip_bridge.h"
#include "archive_7zip_create.h"
#include "archive_sha256.h"
#include "smb_directory_handle_guard.h"

#include <algorithm>
#include <assert.h>
#include <stdint.h>
#include <cstdio>
#include <functional>
#include <cstdlib>
#include <fstream>
#include <sys/stat.h>

#ifdef NDEBUG
#error "Archive host assertions must remain enabled"
#endif

#include <map>
#include <memory>
#include <set>
#include <utility>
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
    std::map<std::string, archive::ArchiveRemoteStat> object_stats() const {
        std::map<std::string, archive::ArchiveRemoteStat> result;
        for (const auto& object : objects_) result[object.first] = object.second->stat;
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
        const std::string path = path_of(found->second);
        ++read_calls[path];
        if (!fail_read_path.empty() && path == fail_read_path) return archive::ArchiveRemoteStatus(read_error_code);
        if (!early_eof_path.empty() && path == early_eof_path) return archive::ArchiveRemoteStatus();
        if (offset >= file.size()) return archive::ArchiveRemoteStatus();
        *actual = std::min(std::min(count, read_chunk_limit), file.size() - static_cast<size_t>(offset));
        for (size_t index = 0; index < *actual; ++index)
            bytes[index] = file[static_cast<size_t>(offset) + index];
        if (!read_event_path.empty() && path == read_event_path) {
            read_event_path.clear();
            if (replace_event_object) {
                const auto original = this->file(changed_object_path);
                put_file(changed_object_path, original);
            } else if (stat_change_kind != 0) {
                auto& stat = mutable_stat(changed_object_path);
                if (stat_change_kind == 1) ++stat.size;
                if (stat_change_kind == 2) { stat.type = archive::ARCHIVE_REMOTE_DIRECTORY; stat.is_directory = true; }
                if (stat_change_kind == 3) ++stat.index_number;
                if (stat_change_kind == 4) stat.storage_identity = std::string(64, 'c');
                if (stat_change_kind == 5) ++stat.mtime_ticks_since_1601;
                if (stat_change_kind == 6) ++stat.change_time_ticks_since_1601;
            }
        }
        return archive::ArchiveRemoteStatus();
    }

    archive::ArchiveRemoteStatus write(
            archive::ArchiveRemoteHandle handle, const uint8_t* bytes, size_t count,
            uint64_t offset, size_t* actual) override {
        const std::map<archive::ArchiveRemoteHandle, std::shared_ptr<Object> >::const_iterator found =
            handles_.find(handle);
        if (actual) *actual = 0;
        const uint64_t limit = 1024U * 1024U;
        if (found == handles_.end() || found->second->stat.is_directory || !bytes || !actual ||
                !(handle_flags_.at(handle) & archive::ARCHIVE_REMOTE_OPEN_WRITE) ||
                offset > limit || count > limit - offset)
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
        const size_t start = static_cast<size_t>(offset);
        if (start + count > file.size()) file.resize(start + count, 0);
        std::copy(bytes, bytes + count, file.begin() + static_cast<std::ptrdiff_t>(start));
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
    // 以下可选控制只用于真实 COM 输入流边界，不改变句柄绑定对象。
    size_t read_chunk_limit = SIZE_MAX;
    std::map<std::string, size_t> read_calls;
    std::string fail_read_path, early_eof_path, read_event_path, changed_object_path;
    int read_error_code = archive::ARCHIVE_REMOTE_NETWORK;
    int stat_change_kind = 0;
    bool replace_event_object = false;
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

// 本阶段仅用真实 Creator 制备夹具；reference 不能进入原始多卷主测。
struct ExtractionFixture {
    ZipExtractRemoteFileOps ops;
    std::map<std::string, std::vector<uint8_t> > expected;
    std::set<std::string> directories;
    std::vector<std::string> volumes;
    std::unique_ptr<archive::ArchivePassword> password;
    std::string evidence_directory;
    std::map<std::string, archive::ArchiveRemoteStat> protected_identity;
    std::map<std::string, std::vector<uint8_t> > protected_bytes;
};

const char* coverage_current_case = "UNSET";
void persist_created_fixture(ExtractionFixture& fixture);

void capture_fixture_identity(ExtractionFixture& fixture) {
    fixture.protected_identity.clear();
    fixture.protected_bytes = fixture.ops.file_bytes();
    fixture.protected_identity = fixture.ops.object_stats();
}

uint64_t coverage_token() {
    static uint64_t token = 0xa000;
    return ++token;
}

std::unique_ptr<archive::ArchivePassword> fixture_password(bool chinese) {
    const uint16_t ascii[] = {0x41, 0x62, 0x39, 0x21};
    const uint16_t bmp[] = {0x6d4b, 0x8bd5, 0x41, 0x39, 0x21};
    return std::unique_ptr<archive::ArchivePassword>(chinese
        ? new archive::ArchivePassword(bmp, sizeof(bmp) / sizeof(bmp[0]))
        : new archive::ArchivePassword(ascii, sizeof(ascii) / sizeof(ascii[0])));
}

bool coverage_code(const char* phase, int actual, int expected) {
    std::printf("EXTRACTION_CHECK phase=%s expected=%d actual=%d\n", phase, expected, actual);
    std::fflush(stdout);
    return actual == expected;
}

bool fixture_write_control() {
    ZipExtractRemoteFileOps ops;
    archive::ArchiveRemoteHandle handle = archive::kArchiveRemoteInvalidHandle;
    assert(ops.open("output/control", archive::ARCHIVE_REMOTE_OPEN_WRITE |
        archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE, &handle).ok());
    archive::ArchiveRemoteStat before;
    assert(ops.stat_handle(handle, &before).ok());
    size_t actual = 0;
    const uint8_t initial[] = {1, 2, 3, 4};
    const uint8_t append[] = {5, 6};
    const uint8_t replace[] = {9, 8};
    assert(ops.write(handle, initial, 4, 0, &actual).ok() && actual == 4);
    assert(ops.write(handle, append, 2, 4, &actual).ok() && actual == 2);
    assert(ops.file("output/control") == std::vector<uint8_t>({1, 2, 3, 4, 5, 6}));
    assert(ops.write(handle, replace, 2, 1, &actual).ok());
    assert(ops.file("output/control") == std::vector<uint8_t>({1, 9, 8, 4, 5, 6}));
    assert(ops.write(handle, replace, 2, 0, &actual).ok());
    assert(ops.file("output/control") == std::vector<uint8_t>({9, 8, 8, 4, 5, 6}));
    assert(ops.write(handle, replace, 2, 5, &actual).ok());
    assert(ops.write(handle, append, 2, 9, &actual).ok());
    const std::vector<uint8_t> bytes = {9, 8, 8, 4, 5, 9, 8, 0, 0, 5, 6};
    assert(ops.file("output/control") == bytes);
    archive::ArchiveRemoteStat after;
    assert(ops.stat_handle(handle, &after).ok() && after.size == bytes.size());
    assert(after.index_number == before.index_number && after.storage_identity == before.storage_identity);
    assert(ops.write(handle, append, 2, UINT64_MAX, &actual).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(actual == 0 && ops.file("output/control") == bytes);
    assert(ops.write(handle, append, SIZE_MAX, 1, &actual).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.close(&handle).ok());
    assert(ops.write(handle, append, 2, 0, &actual).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.open("output/control", archive::ARCHIVE_REMOTE_OPEN_READ, &handle).ok());
    assert(ops.write(handle, append, 2, 0, &actual).code == archive::ARCHIVE_REMOTE_PROTOCOL);
    assert(ops.close(&handle).ok() && ops.open_handle_count() == 0);
    return true;
}

bool create_extraction_fixture(ExtractionFixture& fixture, int method, bool encrypted,
        bool chinese, bool split) {
    fixture.ops.put_directory("source");
    fixture.ops.put_directory("media");
    fixture.ops.put_file("output/stranger.txt", {7, 4, 1});
    std::vector<uint8_t> binary(32768);
    uint32_t state = 0x31415926;
    for (auto& byte : binary) {
        state ^= state << 13; state ^= state >> 17; state ^= state << 5;
        byte = static_cast<uint8_t>(state);
    }
    fixture.expected["中文/数据.bin"] = binary;
    fixture.expected["empty.txt"] = {};
    fixture.expected["note.txt"] = {1, 3, 5, 7, 9};
    fixture.directories = {"中文", "空目录"};
    if (encrypted) fixture.password = fixture_password(chinese);
    archive::ArchiveCreateRequest request;
    size_t ordinal = 0;
    const auto add = [&](const std::string& path, bool directory, const std::vector<uint8_t>& bytes) {
        archive::ArchiveCreateEntry entry;
        entry.source_path = "source/input-" + std::to_string(ordinal++);
        entry.archive_path = path;
        if (directory) fixture.ops.put_directory(entry.source_path);
        else fixture.ops.put_file(entry.source_path, bytes);
        archive::ArchiveRemoteStat stat;
        assert(fixture.ops.stat(entry.source_path, &stat).ok());
        entry.size = stat.size; entry.is_directory = directory;
        entry.identity_available = stat.identity_available; entry.index_number = stat.index_number;
        entry.storage_identity = stat.storage_identity;
        entry.mtime_available = stat.mtime_available; entry.mtime_ticks_since_1601 = stat.mtime_ticks_since_1601;
        entry.change_time_available = stat.change_time_available;
        entry.change_time_ticks_since_1601 = stat.change_time_ticks_since_1601;
        request.entries.push_back(entry);
    };
    for (const auto& directory : fixture.directories) add(directory, true, {});
    for (const auto& file : fixture.expected) add(file.first, false, file.second);
    request.method = method; request.password = fixture.password.get(); request.encrypt_headers = encrypted;
    request.operation_token = coverage_token();
    request.volume_size = split ? 8192 : 0;
    if (split) {
        for (size_t index = 1; index <= 8; ++index)
            request.output_paths.push_back("media/fixture.7z.00" + std::to_string(index));
    } else request.output_paths.push_back("media/fixture.7z");
    const auto before = fixture.ops.file_bytes();
    const auto result = archive::Archive7zipCreator(fixture.ops).create(request);
    if (!coverage_code("fixture_creator", result.code, archive::ARCHIVE_REMOTE_OK)) return false;
    assert(fixture.ops.open_handle_count() == 0 && fixture.ops.old_bytes_preserved(before));
    fixture.volumes = result.output_paths;
    persist_created_fixture(fixture);
    assert(!fixture.volumes.empty() && (!split || fixture.volumes.size() >= 3));
    assert(fixture.ops.file(fixture.volumes[0]).size() >= 6);
    const std::vector<uint8_t> magic = {0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c};
    assert(std::equal(magic.begin(), magic.end(), fixture.ops.file(fixture.volumes[0]).begin()));
    uint64_t total = 0;
    for (const auto& path : fixture.volumes) {
        archive::ArchiveVolumeSnapshot volume;
        volume.path = path; assert(fixture.ops.stat(path, &volume.stat).ok());
        total += volume.stat.size;
    }
    assert(total == result.bytes_written && (!split || total > 16384));
    fixture.ops.reset_mutations();
    return true;
}

bool fixture_identity_unchanged(ExtractionFixture& fixture) {
    if (!fixture.ops.old_bytes_preserved(fixture.protected_bytes)) return false;
    for (const auto& prior : fixture.protected_identity) {
        archive::ArchiveRemoteStat now;
        if (!fixture.ops.stat(prior.first, &now).ok() || now.index_number != prior.second.index_number ||
                now.storage_identity != prior.second.storage_identity || now.size != prior.second.size ||
                now.mtime_available != prior.second.mtime_available ||
                now.mtime_ticks_since_1601 != prior.second.mtime_ticks_since_1601 ||
                now.change_time_available != prior.second.change_time_available ||
                now.change_time_ticks_since_1601 != prior.second.change_time_ticks_since_1601) return false;
    }
    return true;
}

bool extract_fixture(ExtractionFixture& fixture, const char* phase, bool expect_success = true) {
    assert(fixture.ops.open_handle_count() == 0);
    assert(fixture_identity_unchanged(fixture));
    fixture.ops.reset_mutations();
    const auto before = fixture.ops.file_bytes();
    archive::ArchiveInspectRequest inspect;
    inspect.source_path = fixture.volumes.front(); inspect.volume_paths = fixture.volumes;
    inspect.operation_token = coverage_token();
    const auto listed = archive::Archive7zipBridge(fixture.ops).inspect(inspect, fixture.password.get());
    if (!coverage_code(phase, listed.code, archive::ARCHIVE_EXTRACT_OK)) {
        assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture) &&
            !fixture.ops.mutation_without_parent_guard && fixture.ops.open_handle_count() == 0);
        return false;
    }
    assert(listed.entries.size() == fixture.expected.size() + fixture.directories.size());
    archive::ArchiveExtractRequest request;
    request.source_path = inspect.source_path; request.volume_paths = listed.volume_paths;
    request.volume_snapshots = listed.volume_snapshots; request.destination_directory = "output";
    request.operation_token = coverage_token(); request.root = path_snapshot(fixture.ops, "/");
    std::set<std::string> parents = {"output"};
    std::set<uint32_t> indexes;
    std::set<std::string> names;
    for (const auto& entry : listed.entries) {
        assert(indexes.insert(entry.index).second && names.insert(entry.path).second);
        if (entry.is_directory) assert(fixture.directories.count(entry.path) == 1);
        else assert(fixture.expected.count(entry.path) == 1 && entry.unpacked_size == fixture.expected.at(entry.path).size());
        archive::ArchiveSourceEntrySnapshot source;
        source.metadata = entry; source.relative_path = "output/" + entry.path;
        request.source_entries.push_back(source);
        archive::ArchiveTargetSnapshot target;
        target.native_index = entry.index; target.output_path = source.relative_path;
        target.conflict_mode = 0; target.expected = path_snapshot(fixture.ops, target.output_path);
        request.targets.push_back(target);
        std::string parent = entry.is_directory ? target.output_path : target.output_path.substr(0, target.output_path.find_last_of('/'));
        while (!parent.empty()) {
            parents.insert(parent);
            const auto slash = parent.find_last_of('/');
            if (slash == std::string::npos) break;
            parent.resize(slash);
        }
    }
    for (const auto& parent : parents) request.parents.push_back(path_snapshot(fixture.ops, parent));
    assert(fixture.ops.open_handle_count() == 0);
    const auto result = archive::Archive7zipBridge(fixture.ops).extract(request, fixture.password.get(), nullptr);
    std::printf("EXTRACTION_RESULT code=%d committed_items=%u committed_bytes=%llu residuals=%zu\n",
        result.code, result.committed_items, static_cast<unsigned long long>(result.committed_bytes), result.residual_paths.size());
    for (const auto& path : result.residual_paths) {
        archive::ArchiveRemoteStat actual;
        const auto status = fixture.ops.stat(path, &actual);
        std::printf("EXTRACTION_RESIDUAL path=%s stat_code=%d exists=%d type=%d index=%llu storage=%s size=%llu\n",
            path.c_str(), status.code, actual.exists, static_cast<int>(actual.type),
            static_cast<unsigned long long>(actual.index_number), actual.storage_identity.c_str(),
            static_cast<unsigned long long>(actual.size));
    }
    for (const auto& file : fixture.ops.file_bytes()) {
        std::printf("EXTRACTION_AFTER_FILE path=%s size=%zu\n", file.first.c_str(), file.second.size());
    }
    std::fflush(stdout);
    assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture) &&
        !fixture.ops.mutation_without_parent_guard && fixture.ops.open_handle_count() == 0);
    if (!expect_success) {
        assert(result.code == archive::ARCHIVE_EXTRACT_CRC_FAILED &&
            result.committed_items == 4 && result.committed_bytes == 5);
        const std::set<std::string> residuals(result.residual_paths.begin(), result.residual_paths.end());
        const std::set<std::string> expected_residuals = {"output/空目录", "output/中文"};
        assert(result.residual_paths.size() == 2 && residuals == expected_residuals && fixture.ops.mkdir_calls == 2);
        for (const auto& path : residuals) {
            const auto target = std::find_if(request.targets.begin(), request.targets.end(),
                [&path](const archive::ArchiveTargetSnapshot& value) { return value.output_path == path; });
            assert(target != request.targets.end() && target->expected.presence == archive::ARCHIVE_PATH_ABSENT);
            const auto source = std::find_if(request.source_entries.begin(), request.source_entries.end(),
                [&path](const archive::ArchiveSourceEntrySnapshot& value) { return value.relative_path == path; });
            assert(source != request.source_entries.end() && source->metadata.is_directory);
            archive::ArchiveRemoteStat actual;
            assert(fixture.ops.stat(path, &actual).ok() && actual.exists && actual.is_directory &&
                actual.type == archive::ARCHIVE_REMOTE_DIRECTORY && actual.index_number != 0 && actual.size == 0 &&
                actual.storage_identity == request.root.stat.storage_identity);
        }
        auto expected_files = before;
        assert(fixture.expected.at("empty.txt").empty());
        assert(expected_files.emplace("output/empty.txt", fixture.expected.at("empty.txt")).second);
        assert(expected_files.emplace("output/note.txt", fixture.expected.at("note.txt")).second);
        assert(fixture.ops.file_bytes() == expected_files && !fixture.ops.mutation_without_parent_guard);
        return true;
    }
    if (!coverage_code("extract", result.code, archive::ARCHIVE_EXTRACT_OK)) return false;
    uint64_t size = 0;
    for (const auto& file : fixture.expected) {
        assert(fixture.ops.file("output/" + file.first) == file.second); size += file.second.size();
    }
    for (const auto& directory : fixture.directories) {
        archive::ArchiveRemoteStat stat;
        assert(fixture.ops.stat("output/" + directory, &stat).ok() && stat.is_directory);
    }
    assert(result.committed_bytes == size && result.residual_paths.empty());
    assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture));
    assert(!fixture.ops.mutation_without_parent_guard && fixture.ops.open_handle_count() == 0);
    return true;
}

std::string fixture_digest(ZipExtractRemoteFileOps& ops, const std::string& path) {
    archive::ArchiveRemoteHandle handle = archive::kArchiveRemoteInvalidHandle;
    assert(ops.open(path, archive::ARCHIVE_REMOTE_OPEN_READ, &handle).ok());
    archive::ArchiveRemoteStat stat;
    assert(ops.stat_handle(handle, &stat).ok());
    std::string digest;
    assert(archive::archive_sha256_handle(ops, handle, stat.size, &digest).ok());
    assert(ops.close(&handle).ok());
    return digest;
}

void persist_created_fixture(ExtractionFixture& fixture) {
    assert(fixture.ops.open_handle_count() == 0);
    capture_fixture_identity(fixture);
    const char* temp = std::getenv("TMPDIR");
    assert(temp && std::string(temp).find("/tmp/data/") != std::string::npos);
    const std::string directory = std::string(temp) + "/" + coverage_current_case + "-" + std::to_string(coverage_token());
    fixture.evidence_directory = directory;
    assert(::mkdir(directory.c_str(), 0700) == 0);
    std::ofstream manifest(directory + "/manifest.txt"); assert(manifest.good());
    const auto save = [&](ZipExtractRemoteFileOps& ops, const std::string& path, const std::string& name) {
        const auto& bytes = ops.file(path);
        std::ofstream output(directory + "/" + name, std::ios::binary);
        assert(output.good());
        if (!bytes.empty()) output.write(reinterpret_cast<const char*>(bytes.data()), bytes.size());
        output.close(); assert(output.good());
        archive::ArchiveRemoteStat stat; assert(ops.stat(path, &stat).ok());
        manifest << name << " path=" << path << " bytes=" << bytes.size() << " index=" << stat.index_number
            << " storage=" << stat.storage_identity << " sha256=" << fixture_digest(ops, path) << "\n";
    };
    for (size_t index = 0; index < fixture.volumes.size(); ++index)
        save(fixture.ops, fixture.volumes[index], fixture.volumes[index] == "media/reference.7z"
            ? "reference.7z" : "fixture.7z.00" + std::to_string(index + 1));
    size_t ordinal = 0;
    for (const auto& source : fixture.protected_bytes) {
        if (std::find(fixture.volumes.begin(), fixture.volumes.end(), source.first) == fixture.volumes.end())
            save(fixture.ops, source.first, "protected-" + std::to_string(ordinal++) + ".bin");
    }
    for (const auto& object : fixture.protected_identity) if (object.second.is_directory)
        manifest << "directory path=" << object.first << " index=" << object.second.index_number
            << " storage=" << object.second.storage_identity << "\n";
    manifest << "CREATED_NOT_VALIDATED password_present=" << (fixture.password ? 1 : 0) << "\n";
    manifest.close(); assert(manifest.good());
    assert(fixture.ops.open_handle_count() == 0 && fixture_identity_unchanged(fixture));
    std::printf("FIXTURE_SAVED status=CREATED_NOT_VALIDATED evidence=%s\n", directory.c_str());
    std::fflush(stdout);
}

bool validate_and_save_split(ExtractionFixture& fixture, const char* id) {
    if (!create_extraction_fixture(fixture, archive::ARCHIVE_CREATE_LZMA2,
            std::string(id) == "A-V02", true, true)) return false;
    const auto before = fixture.ops.file_bytes();
    std::vector<uint8_t> logical;
    for (const auto& path : fixture.volumes) {
        const auto& bytes = fixture.ops.file(path); logical.insert(logical.end(), bytes.begin(), bytes.end());
    }
    ExtractionFixture reference;
    reference.expected = fixture.expected; reference.directories = fixture.directories;
    reference.volumes = {"media/reference.7z"};
    reference.ops.put_directory("media"); reference.ops.put_file(reference.volumes[0], logical);
    if (fixture.password) reference.password = fixture_password(true);
    persist_created_fixture(reference);
    if (!extract_fixture(reference, "reference_inspect")) return false;
    assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture));
    for (const auto& directory : {fixture.evidence_directory, reference.evidence_directory}) {
        std::ofstream manifest(directory + "/manifest.txt", std::ios::app);
        assert(manifest.good()); manifest << "FIXTURE_VALIDATED\n";
        manifest.close(); assert(manifest.good());
    }
    std::printf("FIXTURE_VALIDATED id=%s volumes=%zu logical_bytes=%zu evidence=%s\n",
        id, fixture.volumes.size(), logical.size(), fixture.evidence_directory.c_str());
    std::fflush(stdout);
    return true;
}

bool password_negatives() {
    for (int kind = 0; kind < 2; ++kind) {
        ExtractionFixture fixture;
        if (!create_extraction_fixture(fixture, archive::ARCHIVE_CREATE_LZMA2, true, kind != 0, false)) return false;
        if (!extract_fixture(fixture, "password_positive_control")) return false;
        const auto before = fixture.ops.file_bytes();
        for (int wrong = 0; wrong < 2; ++wrong) {
            const uint16_t units[] = {0x78}; archive::ArchivePassword bad(units, 1);
            archive::ArchiveInspectRequest request;
            request.source_path = fixture.volumes.front(); request.volume_paths = fixture.volumes;
            fixture.ops.reset_mutations();
            const auto result = archive::Archive7zipBridge(fixture.ops).inspect(request, wrong ? &bad : nullptr);
            if (!coverage_code(wrong ? "wrong_password" : "missing_password", result.code,
                wrong ? archive::ARCHIVE_EXTRACT_WRONG_PASSWORD : archive::ARCHIVE_EXTRACT_PASSWORD_REQUIRED)) return false;
            assert(result.entries.empty() && fixture.ops.no_mutations());
            assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture) &&
                !fixture.ops.mutation_without_parent_guard && fixture.ops.open_handle_count() == 0);
        }
    }
    return true;
}

bool damaged_volume_negatives() {
    for (int kind = 0; kind < 3; ++kind) {
        ExtractionFixture fixture;
        if (!create_extraction_fixture(fixture, archive::ARCHIVE_CREATE_LZMA2, false, false, true)) return false;
        if (!extract_fixture(fixture, "split_positive_control")) return false;
        for (const auto& file : fixture.expected) fixture.ops.erase_for_test("output/" + file.first);
        for (const auto& directory : fixture.directories) fixture.ops.erase_for_test("output/" + directory);
        const std::string path = fixture.volumes[1];
        if (kind == 0) fixture.ops.erase_for_test(path);
        else {
            auto bytes = fixture.ops.file(path);
            if (kind == 1) bytes.resize(bytes.size() / 2);
            else bytes[bytes.size() / 2] ^= 0x5a;
            fixture.ops.put_file(path, bytes);
        }
        // 故障注入属于准备；之后保护实际提交给产品的完整输入身份。
        capture_fixture_identity(fixture);
        const auto before = fixture.ops.file_bytes();
        archive::ArchiveInspectRequest request;
        request.source_path = fixture.volumes.front(); request.volume_paths = fixture.volumes;
        request.operation_token = coverage_token();
        fixture.ops.reset_mutations();
        const auto inspected = archive::Archive7zipBridge(fixture.ops).inspect(request, nullptr);
        assert(fixture.ops.no_mutations() && fixture.ops.old_bytes_preserved(before) &&
            fixture_identity_unchanged(fixture) && !fixture.ops.mutation_without_parent_guard &&
            fixture.ops.open_handle_count() == 0);
        std::printf("EXTRACTION_CHECK phase=damaged_volume kind=%d inspect_code=%d\n", kind, inspected.code);
        if (inspected.code == archive::ARCHIVE_EXTRACT_OK) {
            // inspect 可不读数据；失败须由真实解压发现，不能把可列目录误判成功。
            if (!extract_fixture(fixture, "damaged_inspect", false)) return false;
        }
        assert(fixture.ops.old_bytes_preserved(before) && fixture_identity_unchanged(fixture) &&
            !fixture.ops.mutation_without_parent_guard && fixture.ops.open_handle_count() == 0);
    }
    return true;
}

int test_raw_input_size_and_cross_volume_read() {
    std::printf("RAW_STREAM_CASE id=RAW-H1-SIZE-READ status=START\n");
    std::fflush(stdout);
    ZipExtractRemoteFileOps ops;
    ops.put_directory("media");
    ops.put_file("media/tiny.7z.001", {'A', 'B', 'C'});
    ops.put_file("media/tiny.7z.002", {'D', 'E', 'F'});
    const auto before = ops.file_bytes();
    const auto identities = ops.object_stats();
    archive::ArchiveInspectRequest request;
    request.source_path = "media/tiny.7z.001";
    request.volume_paths = {request.source_path, "media/tiny.7z.002"};
    request.operation_token = coverage_token();
    std::vector<archive::ArchiveHostInputOperation> operations(4);
    operations[0].kind = archive::ARCHIVE_HOST_INPUT_GET_SIZE;
    for (size_t index = 1; index < operations.size(); ++index) {
        operations[index].kind = archive::ARCHIVE_HOST_INPUT_READ;
        operations[index].requested = 6;
    }
    std::vector<archive::ArchiveHostInputObservation> observed;
    const int code = archive::archive_host_probe_raw_input(ops, request, operations, &observed);
    assert(code == archive::ARCHIVE_EXTRACT_OK && observed.size() == operations.size());
    assert(ops.open_handle_count() == 0 && ops.old_bytes_preserved(before));
    const auto after = ops.object_stats();
    assert(after.size() == identities.size());
    for (const auto& identity : identities) {
        assert(after.at(identity.first).index_number == identity.second.index_number &&
            after.at(identity.first).storage_identity == identity.second.storage_identity);
    }
    assert(observed[0].code == archive::ARCHIVE_EXTRACT_OK && observed[0].com_result_available &&
        observed[0].size_available);
    std::vector<uint8_t> bytes;
    for (size_t index = 1; index < observed.size(); ++index) {
        assert(observed[index].code == archive::ARCHIVE_EXTRACT_OK &&
            observed[index].com_result_available && observed[index].bytes_available);
        bytes.insert(bytes.end(), observed[index].bytes.begin(), observed[index].bytes.end());
    }
    const std::vector<uint8_t> expected = {'A', 'B', 'C', 'D', 'E', 'F'};
    const bool passed = observed[0].size == expected.size() && bytes == expected;
    std::printf("RAW_STREAM_MEASUREMENT expected_size=%zu actual_size=%llu expected_bytes=%zu actual_bytes=%zu handles=%zu\n",
        expected.size(), static_cast<unsigned long long>(observed[0].size), expected.size(), bytes.size(), ops.open_handle_count());
    std::printf("RAW_STREAM_CASE id=RAW-H1-SIZE-READ status=%s\n", passed ? "PASS" : "FAIL");
    std::fflush(stdout);
    return passed ? 0 : 1;
}

archive::ArchiveHostInputOperation raw_read(uint32_t count) {
    archive::ArchiveHostInputOperation step;
    step.kind = archive::ARCHIVE_HOST_INPUT_READ; step.requested = count;
    return step;
}

archive::ArchiveHostInputOperation raw_seek(int64_t offset, uint32_t origin) {
    archive::ArchiveHostInputOperation step;
    step.kind = archive::ARCHIVE_HOST_INPUT_SEEK; step.offset = offset; step.origin = origin;
    return step;
}

archive::ArchiveInspectRequest raw_request(ZipExtractRemoteFileOps& ops,
        const std::vector<std::vector<uint8_t> >& volumes) {
    archive::ArchiveInspectRequest request;
    ops.put_directory("media");
    for (size_t index = 0; index < volumes.size(); ++index) {
        const std::string path = "media/boundary.7z.00" + std::to_string(index + 1);
        ops.put_file(path, volumes[index]); request.volume_paths.push_back(path);
    }
    request.source_path = request.volume_paths.front(); request.operation_token = coverage_token();
    return request;
}

std::vector<archive::ArchiveHostInputObservation> raw_observe(ZipExtractRemoteFileOps& ops,
        const archive::ArchiveInspectRequest& request,
        const std::vector<archive::ArchiveHostInputOperation>& operations) {
    const auto before = ops.file_bytes();
    std::map<std::string, size_t> opens;
    for (const auto& path : request.volume_paths) opens[path] = ops.read_open_count(path);
    std::vector<archive::ArchiveHostInputObservation> result;
    const int code = archive::archive_host_probe_raw_input(ops, request, operations, &result);
    assert(code == archive::ARCHIVE_EXTRACT_OK && result.size() == operations.size());
    assert(ops.open_handle_count() == 0 && ops.no_mutations() && ops.old_bytes_preserved(before));
    for (const auto& path : request.volume_paths) assert(ops.read_open_count(path) == opens.at(path) + 1);
    for (size_t index = 0; index < result.size(); ++index) {
        const auto& observed = result[index];
        std::printf("RAW_STEP index=%zu code=%d size_available=%d size=%llu position_available=%d position=%llu bytes_available=%d bytes=%zu\n",
            index, observed.code, observed.size_available ? 1 : 0, static_cast<unsigned long long>(observed.size),
            observed.position_available ? 1 : 0, static_cast<unsigned long long>(observed.position),
            observed.bytes_available ? 1 : 0, observed.bytes.size());
    }
    std::fflush(stdout);
    return result;
}

void raw_expect_bytes(const archive::ArchiveHostInputObservation& result, const std::vector<uint8_t>& bytes) {
    assert(result.code == archive::ARCHIVE_EXTRACT_OK && result.com_result_available &&
        result.com_result == 0 && result.bytes_available && result.bytes == bytes);
}

void raw_read_boundaries() {
    for (const auto& volumes : std::vector<std::vector<std::vector<uint8_t> > >{
            {{'A', 'B', 'C'}, {'D', 'E', 'F'}}, {{'A'}, {}, {'B', 'C'}, {'D'}, {'E'}}}) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, volumes);
        ops.read_chunk_limit = 1;
        std::vector<uint8_t> expected;
        for (const auto& volume : volumes) expected.insert(expected.end(), volume.begin(), volume.end());
        std::vector<archive::ArchiveHostInputOperation> steps(1);
        steps.push_back(raw_read(0));
        for (size_t index = 0; index < expected.size() + 1; ++index) steps.push_back(raw_read(16));
        steps.push_back(raw_seek(2, 2)); steps.push_back(raw_read(1));
        steps.push_back(raw_seek(-1, 2)); steps.push_back(raw_read(1));
        const auto result = raw_observe(ops, request, steps);
        assert(result[0].size_available && result[0].size == expected.size());
        raw_expect_bytes(result[1], {});
        std::vector<uint8_t> actual;
        for (size_t index = 2; index < expected.size() + 3; ++index) {
            assert(result[index].bytes_available && result[index].code == 0);
            actual.insert(actual.end(), result[index].bytes.begin(), result[index].bytes.end());
        }
        assert(actual == expected && result[expected.size() + 3].position_available &&
            result[expected.size() + 3].position == expected.size() + 2);
        raw_expect_bytes(result[expected.size() + 4], {});
        assert(result[expected.size() + 5].position_available && result[expected.size() + 5].position == expected.size() - 1);
        raw_expect_bytes(result.back(), {expected.back()});
    }
}

void raw_seek_boundaries() {
    const std::vector<archive::ArchiveHostInputOperation> bad = {
        raw_seek(-1, 0), raw_seek(INT64_MIN, 0), raw_seek(-3, 1), raw_seek(-7, 2), raw_seek(0, 9)};
    for (const auto& invalid : bad) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, {{'A', 'B', 'C'}, {'D', 'E', 'F'}});
        const auto result = raw_observe(ops, request, {raw_seek(2, 0), invalid, raw_read(1), raw_seek(-1, 1), raw_read(1)});
        assert(result[0].position_available && result[0].position == 2);
        assert(result[1].code != 0 && result[1].com_result_available && !result[1].position_available);
        raw_expect_bytes(result[2], {'C'});
        assert(result[3].position_available && result[3].position == 2);
        raw_expect_bytes(result[4], {'C'});
    }
    for (const auto& invalid : {raw_seek(INT64_MAX, 1), raw_seek(1, 2), raw_seek(INT64_MIN, 2)}) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, {{'A', 'B', 'C', 'D'}});
        ops.mutable_stat(request.source_path).size = static_cast<uint64_t>(INT64_MAX);
        const auto result = raw_observe(ops, request, {{}, raw_seek(2, 0), invalid, raw_read(1)});
        assert(result[0].size_available && result[0].size == static_cast<uint64_t>(INT64_MAX));
        assert(result[2].code != 0 && !result[2].position_available);
        raw_expect_bytes(result[3], {'C'});
    }
}

void raw_invalid_boundaries() {
    for (int kind = 0; kind < 11; ++kind) {
        ZipExtractRemoteFileOps ops;
        auto request = raw_request(ops, {{'A'}, {'B'}});
        if (kind == 0) request.volume_paths[1] = "media/boundary.7z.003";
        if (kind == 1) request.volume_paths[1] = request.volume_paths[0];
        if (kind == 2) request.volume_paths[1] = "media/boundary.7z.0001";
        if (kind == 3) request.volume_paths[1] = "media/other.7z.002";
        if (kind == 4) request.source_path = request.volume_paths[1];
        if (kind == 5) request.volume_paths[1] = "media/boundary.7z.18446744073709551616";
        if (kind == 6) request.volume_paths[1] = "other/boundary.7z.002";
        if (kind == 7) request.volume_paths[1] = "media/boundary.7z.bad";
        for (const auto& path : request.volume_paths) if (!ops.has_path(path)) ops.put_file(path, {'B'});
        if (kind == 8 || kind == 9) {
            ops.mutable_stat(request.volume_paths[0]).size = kind == 8 ? static_cast<uint64_t>(INT64_MAX) : UINT64_MAX;
            ops.mutable_stat(request.volume_paths[1]).size = 1;
        }
        if (kind == 10) for (const auto& path : request.volume_paths) ops.put_file(path, {});
        const auto bytes = ops.file_bytes();
        std::vector<archive::ArchiveHostInputObservation> first, second;
        const int a = archive::archive_host_probe_raw_input(ops, request, {{}}, &first);
        const int b = archive::archive_host_probe_raw_input(ops, request, {{}}, &second);
        std::printf("RAW_INVALID kind=%d first=%d repeat=%d observations=%zu\n", kind, a, b, first.size());
        std::fflush(stdout);
        assert(a != archive::ARCHIVE_EXTRACT_OK && a == b && first.empty() && second.empty());
        if (kind == 8) assert(a == archive::ARCHIVE_REMOTE_TOO_LARGE);
        if (kind == 9) assert(a == archive::ARCHIVE_REMOTE_PROTOCOL);
        if (kind == 10) assert(a == archive::ARCHIVE_EXTRACT_INVALID_REQUEST);
        assert(ops.open_handle_count() == 0 && ops.no_mutations() && ops.old_bytes_preserved(bytes));
    }
}

void raw_error_boundaries() {
    for (const int error : {archive::ARCHIVE_REMOTE_NETWORK, archive::ARCHIVE_REMOTE_PERMISSION_DENIED,
            archive::ARCHIVE_REMOTE_CANCELED}) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, {{'A'}, {'B'}});
        ops.fail_read_path = request.volume_paths[1]; ops.read_error_code = error;
        const auto result = raw_observe(ops, request, {raw_read(8), raw_read(8), {}, raw_seek(0, 1), raw_read(1)});
        raw_expect_bytes(result[0], {'A'});
        assert(result[1].code == error && result[1].com_result_available && !result[1].bytes_available);
        for (size_t index = 2; index < result.size(); ++index) {
            assert(result[index].code == error && !result[index].size_available &&
                !result[index].position_available && !result[index].bytes_available);
        }
        assert(ops.read_calls.at(request.volume_paths[1]) == 1);
    }
    ZipExtractRemoteFileOps ops;
    const auto request = raw_request(ops, {{'A'}, {'B'}});
    ops.early_eof_path = request.volume_paths[1];
    const auto result = raw_observe(ops, request, {raw_read(8), raw_read(8), {}, raw_read(1)});
    raw_expect_bytes(result[0], {'A'});
    assert(result[1].code == archive::ARCHIVE_REMOTE_PROTOCOL && !result[1].bytes_available);
    assert(result[2].code == archive::ARCHIVE_REMOTE_PROTOCOL && !result[2].size_available);
    assert(result[3].code == archive::ARCHIVE_REMOTE_PROTOCOL && !result[3].bytes_available);
    assert(ops.read_calls.at(request.volume_paths[1]) == 1);
}

void raw_cancel_boundaries() {
    archive::ArchiveHostInputOperation cancel;
    cancel.kind = archive::ARCHIVE_HOST_INPUT_CANCEL;
    for (const bool after_read : {false, true}) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, {{'A'}, {'B'}});
        std::vector<archive::ArchiveHostInputOperation> steps;
        if (after_read) steps.push_back(raw_read(1));
        steps.push_back(cancel); steps.push_back({}); steps.push_back(raw_seek(0, 1)); steps.push_back(raw_read(0));
        const auto result = raw_observe(ops, request, steps);
        if (after_read) raw_expect_bytes(result[0], {'A'});
        const size_t first = after_read ? 2 : 1;
        for (size_t index = first; index < result.size(); ++index) {
            assert(result[index].code == archive::ARCHIVE_REMOTE_CANCELED && result[index].com_result_available);
            assert(!result[index].size_available && !result[index].position_available && !result[index].bytes_available);
        }
        assert(ops.read_calls.size() == (after_read ? 1U : 0U));
    }
    ZipExtractRemoteFileOps ops;
    const auto request = raw_request(ops, {{'A'}, {'B'}});
    archive::Archive7zipBridge::cancel(request.operation_token);
    std::vector<archive::ArchiveHostInputObservation> result;
    assert(archive::archive_host_probe_raw_input(ops, request, {{}}, &result) == archive::ARCHIVE_REMOTE_CANCELED);
    assert(result.empty() && ops.open_handle_count() == 0 && ops.read_calls.empty());
}

void raw_identity_boundaries() {
    for (int change = 1; change <= 6; ++change) {
        ZipExtractRemoteFileOps ops;
        const auto request = raw_request(ops, {{'A', 'B', 'C'}, {'D', 'E', 'F'}});
        ops.read_event_path = request.volume_paths[0]; ops.changed_object_path = request.volume_paths[1];
        ops.stat_change_kind = change;
        const auto result = raw_observe(ops, request, {raw_read(1), {}, raw_seek(0, 2)});
        assert(result[0].code == 0 || result[0].code == archive::ARCHIVE_REMOTE_PROTOCOL);
        assert(result[1].code == archive::ARCHIVE_REMOTE_PROTOCOL && !result[1].size_available);
        assert(result[2].code == archive::ARCHIVE_REMOTE_PROTOCOL && !result[2].position_available);
    }
    ZipExtractRemoteFileOps ops;
    const auto request = raw_request(ops, {{'A', 'B', 'C'}, {'D', 'E', 'F'}});
    const uint64_t prior = ops.mutable_stat(request.volume_paths[1]).index_number;
    ops.read_event_path = request.volume_paths[0]; ops.changed_object_path = request.volume_paths[1];
    ops.replace_event_object = true;
    const auto result = raw_observe(ops, request, {raw_read(1), {}, raw_seek(3, 0), raw_read(3)});
    raw_expect_bytes(result[0], {'A'});
    assert(result[1].size_available && result[1].size == 6);
    raw_expect_bytes(result[3], {'D', 'E', 'F'});
    assert(ops.mutable_stat(request.volume_paths[1]).index_number != prior);

    ExtractionFixture archive_fixture;
    assert(create_extraction_fixture(archive_fixture, archive::ARCHIVE_CREATE_LZMA2, false, false, true));
    archive_fixture.ops.read_event_path = archive_fixture.volumes[0]; archive_fixture.ops.changed_object_path = archive_fixture.volumes[1];
    archive_fixture.ops.replace_event_object = true;
    archive::ArchiveInspectRequest inspect;
    inspect.source_path = archive_fixture.volumes[0]; inspect.volume_paths = archive_fixture.volumes; inspect.operation_token = coverage_token();
    archive_fixture.ops.reset_mutations();
    const auto checked = archive::Archive7zipBridge(archive_fixture.ops).inspect(inspect, nullptr);
    assert(checked.code == archive::ARCHIVE_REMOTE_PROTOCOL && archive_fixture.ops.no_mutations() &&
        !archive_fixture.ops.mutation_without_parent_guard && archive_fixture.ops.open_handle_count() == 0);

    ExtractionFixture extraction;
    assert(create_extraction_fixture(extraction, archive::ARCHIVE_CREATE_LZMA2, false, false, true));
    inspect.source_path = extraction.volumes[0]; inspect.volume_paths = extraction.volumes;
    inspect.operation_token = coverage_token();
    const auto listed = archive::Archive7zipBridge(extraction.ops).inspect(inspect, nullptr);
    assert(listed.code == archive::ARCHIVE_EXTRACT_OK);
    archive::ArchiveExtractRequest extract;
    extract.source_path = inspect.source_path; extract.volume_paths = listed.volume_paths;
    extract.volume_snapshots = listed.volume_snapshots; extract.destination_directory = "output";
    extract.operation_token = coverage_token(); extract.root = path_snapshot(extraction.ops, "/");
    extract.parents.push_back(path_snapshot(extraction.ops, "output"));
    for (const auto& entry : listed.entries) {
        archive::ArchiveSourceEntrySnapshot source;
        source.metadata = entry; source.relative_path = "output/" + entry.path;
        extract.source_entries.push_back(source);
        if (entry.path != "note.txt") continue;
        archive::ArchiveTargetSnapshot target;
        target.native_index = entry.index; target.output_path = source.relative_path;
        target.conflict_mode = 0; target.expected = path_snapshot(extraction.ops, target.output_path);
        extract.targets.push_back(target);
    }
    assert(extract.targets.size() == 1 && extraction.ops.open_handle_count() == 0);
    extraction.ops.read_event_path = extraction.volumes[0];
    extraction.ops.changed_object_path = extraction.volumes[1]; extraction.ops.replace_event_object = true;
    const auto source_bytes = extraction.ops.file_bytes();
    extraction.ops.reset_mutations();
    const auto rejected = archive::Archive7zipBridge(extraction.ops).extract(extract, nullptr, nullptr);
    assert(rejected.code == archive::ARCHIVE_REMOTE_REMOTE_CHANGED && rejected.committed_items == 0 &&
        rejected.committed_bytes == 0 && extraction.ops.no_mutations() &&
        extraction.ops.old_bytes_preserved(source_bytes) && extraction.ops.open_handle_count() == 0);
}

void raw_repeat_lifetime() {
    ZipExtractRemoteFileOps ops;
    auto request = raw_request(ops, {{'A'}, {'B'}});
    for (size_t repeat = 0; repeat < 8; ++repeat) {
        request.operation_token = coverage_token();
        const auto result = raw_observe(ops, request, {{}, raw_read(1), raw_read(1), raw_read(1)});
        assert(result[0].size_available && result[0].size == 2);
        raw_expect_bytes(result[1], {'A'}); raw_expect_bytes(result[2], {'B'}); raw_expect_bytes(result[3], {});
    }
}

int test_raw_input_boundaries() {
    const std::pair<const char*, void(*)()> cases[] = {
        {"RAW-READ", raw_read_boundaries}, {"RAW-SEEK", raw_seek_boundaries},
        {"RAW-INVALID", raw_invalid_boundaries}, {"RAW-ERROR", raw_error_boundaries},
        {"RAW-CANCEL", raw_cancel_boundaries}, {"RAW-IDENTITY", raw_identity_boundaries},
        {"RAW-LIFETIME", raw_repeat_lifetime}};
    for (const auto& test : cases) {
        coverage_current_case = test.first;
        std::printf("RAW_BOUNDARY_CASE id=%s status=START\n", test.first); std::fflush(stdout);
        test.second();
        std::printf("RAW_BOUNDARY_CASE id=%s status=PASS\n", test.first); std::fflush(stdout);
    }
    return 0;
}

int test_extraction_coverage() {
    const char* ids[] = {"A-H01", "A-C01", "A-C02", "A-C04", "A-C05", "A-V01", "A-V02", "A-C03", "A-C06", "A-S01", "A-S02"};
    ExtractionFixture plain_split, chinese_split;
    for (size_t index = 0; index < sizeof(ids) / sizeof(ids[0]); ++index) {
        coverage_current_case = ids[index];
        std::printf("EXTRACTION_CASE id=%s status=START\n", ids[index]); std::fflush(stdout);
        bool passed = false;
        if (index == 0) passed = fixture_write_control();
        else if (index <= 4) {
            ExtractionFixture fixture;
            passed = create_extraction_fixture(fixture, index == 1 ? archive::ARCHIVE_CREATE_COPY : archive::ARCHIVE_CREATE_LZMA2,
                index >= 3, index == 4, false) && extract_fixture(fixture, "single_inspect");
        } else if (index == 5) passed = validate_and_save_split(plain_split, ids[index]);
        else if (index == 6) passed = validate_and_save_split(chinese_split, ids[index]);
        else if (index == 7) passed = extract_fixture(plain_split, "original_split_inspect");
        else if (index == 8) passed = extract_fixture(chinese_split, "original_chinese_split_inspect");
        else if (index == 9) passed = password_negatives();
        else passed = damaged_volume_negatives();
        std::printf("EXTRACTION_CASE id=%s status=%s\n", ids[index], passed ? "PASS" : "FAIL"); std::fflush(stdout);
        if (!passed) {
            for (++index; index < sizeof(ids) / sizeof(ids[0]); ++index)
                std::printf("EXTRACTION_CASE id=%s status=NOT_RUN\n", ids[index]);
            std::fflush(stdout); return 1;
        }
    }
    return 0;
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
    const int identity = test_identity_matrix();
    if (identity != 0) return identity;
    const int raw_input = test_raw_input_size_and_cross_volume_read();
    if (raw_input != 0) {
        const char* ids[] = {"A-H01", "A-C01", "A-C02", "A-C04", "A-C05", "A-V01", "A-V02", "A-C03", "A-C06", "A-S01", "A-S02"};
        for (const char* id : ids) std::printf("EXTRACTION_CASE id=%s status=NOT_RUN\n", id);
        std::fflush(stdout);
        return raw_input;
    }
    const int boundaries = test_raw_input_boundaries();
    return boundaries != 0 ? boundaries : test_extraction_coverage();
}
