#include "smb_directory_handle_guard.h"

#include "archive_utf8.h"

#include <algorithm>

namespace archive {

SmbDirectoryHandleGuard::SmbDirectoryHandleGuard(ArchiveRemoteFileOps& ops)
    : ops_(ops), handles_() {}

SmbDirectoryHandleGuard::~SmbDirectoryHandleGuard() {
    release();
}

bool SmbDirectoryHandleGuard::safe_component(const std::string& value) {
    if (value.empty() || value == "." || value == ".." || value.size() > 255 ||
            value.find_first_of("\\:") != std::string::npos ||
            value.back() == '.' || value.back() == ' ') return false;
    return archive_utf8_component_is_safe(value);
}

bool SmbDirectoryHandleGuard::valid_path(const std::string& path) {
    if (path.empty() || path == "/") return true;
    if (path.find("//") != std::string::npos || path.back() == '/') return false;
    return !split(path).empty();
}

std::vector<std::string> SmbDirectoryHandleGuard::split(const std::string& path) {
    std::vector<std::string> result;
    size_t start = 0;
    while (start < path.size() && path[start] == '/') ++start;
    while (start < path.size()) {
        const size_t slash = path.find('/', start);
        const std::string part = path.substr(
            start, slash == std::string::npos ? std::string::npos : slash - start);
        if (!safe_component(part)) return std::vector<std::string>();
        result.push_back(part);
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return result;
}

std::string SmbDirectoryHandleGuard::join(
        const std::string& root, const std::vector<std::string>& parts, size_t count) {
    std::string result = root;
    while (result.size() > 1 && result.back() == '/') result.pop_back();
    if (result.empty()) result = "/";
    for (size_t index = 0; index < count; ++index) {
        if (result != "/") result += "/";
        result += parts[index];
    }
    return result;
}

int SmbDirectoryHandleGuard::failure_code(int code, bool recovery) {
    if (recovery) return ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
    return code;
}

SmbDirectoryHandleGuardResult SmbDirectoryHandleGuard::acquire(
        const std::string& configuration_root,
        const std::string& target_directory,
        const SmbDirectoryGuardExpectation& expected,
        bool recovery) {
    release();
    const std::string root = configuration_root.empty() ? "/" : configuration_root;
    if (!valid_path(root) || !valid_path(target_directory))
        return SmbDirectoryHandleGuardResult(failure_code(ARCHIVE_REMOTE_PROTOCOL, recovery));
    const std::vector<std::string> root_parts = split(root);
    const std::vector<std::string> target_parts = split(target_directory);
    if ((root != "/" && root_parts.empty()) ||
            (target_parts.empty() && root_parts.empty() && root != "/"))
        return SmbDirectoryHandleGuardResult(failure_code(ARCHIVE_REMOTE_PROTOCOL, recovery));
    std::vector<std::string> parts = root_parts;
    parts.insert(parts.end(), target_parts.begin(), target_parts.end());
    if (parts.size() > 64) {
        return SmbDirectoryHandleGuardResult(failure_code(ARCHIVE_REMOTE_PROTOCOL, recovery));
    }
    const bool needs_share_root = root_parts.empty();
    const size_t handle_count = parts.size() + (needs_share_root ? 1 : 0);
    for (size_t count = 0; count < handle_count; ++count) {
        const bool share_root = needs_share_root && count == 0;
        const size_t part_count = needs_share_root ? count : count + 1;
        ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
        const ArchiveRemoteStatus open_status = ops_.open(
            share_root ? "/" : join("/", parts, part_count),
            ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_WRITE |
                ARCHIVE_REMOTE_OPEN_DIRECTORY, &handle);
        if (!open_status.ok()) {
            release();
            return SmbDirectoryHandleGuardResult(failure_code(open_status.code, recovery));
        }
        ArchiveRemoteStat stat;
        const ArchiveRemoteStatus stat_status = ops_.stat_handle(handle, &stat);
        const bool is_target = count + 1 == handle_count;
        const bool identity_mismatch = is_target &&
            ((expected.index_available &&
                (!stat.identity_available || stat.index_number != expected.index_number)) ||
             (!expected.storage_identity.empty() &&
                stat.storage_identity != expected.storage_identity));
        if (!stat_status.ok() || identity_mismatch || !stat.exists ||
                stat.type != ARCHIVE_REMOTE_DIRECTORY || !stat.identity_available) {
            ops_.close(&handle);
            release();
            const int code = !stat_status.ok() ? stat_status.code :
                identity_mismatch ? ARCHIVE_REMOTE_REMOTE_CHANGED : ARCHIVE_REMOTE_FILE_IN_USE;
            return SmbDirectoryHandleGuardResult(failure_code(
                code, recovery));
        }
        handles_.push_back(handle);
    }
    return SmbDirectoryHandleGuardResult();
}

void SmbDirectoryHandleGuard::release() {
    for (std::vector<ArchiveRemoteHandle>::reverse_iterator it = handles_.rbegin();
            it != handles_.rend(); ++it) {
        ArchiveRemoteHandle handle = *it;
        ops_.close(&handle);
    }
    handles_.clear();
}

}  // namespace archive
