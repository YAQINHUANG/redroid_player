#include "archive_smb_io.h"

#include <algorithm>
#include <limits>

namespace archive {

ArchiveRemoteInputStream::ArchiveRemoteInputStream(
        ArchiveRemoteFileOps& ops,
        const std::string& path,
        const ArchiveCancellationToken* cancellation)
    : ops_(ops), path_(path), cancellation_(cancellation), handle_(kArchiveRemoteInvalidHandle) {}

ArchiveRemoteInputStream::~ArchiveRemoteInputStream() {
    close();
}

ArchiveRemoteStatus ArchiveRemoteInputStream::open() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (handle_ != kArchiveRemoteInvalidHandle) return ArchiveRemoteStatus();
    if (cancellation_ && cancellation_->is_canceled())
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_CANCELED);
    return ops_.open(path_, ARCHIVE_REMOTE_OPEN_READ, &handle_);
}

ArchiveReadResult ArchiveRemoteInputStream::read_at(
        uint64_t offset,
        uint8_t* buffer,
        size_t requested) {
    ArchiveReadResult result;
    std::lock_guard<std::mutex> lock(mutex_);
    if (!buffer && requested != 0) {
        result.status = ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        return result;
    }
    if (handle_ == kArchiveRemoteInvalidHandle) {
        result.status = ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        return result;
    }
    if (cancellation_ && cancellation_->is_canceled()) {
        result.status = ArchiveRemoteStatus(ARCHIVE_REMOTE_CANCELED);
        return result;
    }
    result.status = ops_.pread(handle_, buffer, requested, offset, &result.bytes_read);
    if (result.status.ok() && result.bytes_read > requested) {
        result.status = ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        result.bytes_read = 0;
        return result;
    }
    result.eof = result.status.ok() && requested > 0 && result.bytes_read == 0;
    return result;
}

ArchiveRemoteStatus ArchiveRemoteInputStream::close() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (handle_ == kArchiveRemoteInvalidHandle) return ArchiveRemoteStatus();
    return ops_.close(&handle_);
}

ArchiveRemoteHandle ArchiveRemoteInputStream::handle() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return handle_;
}

ArchiveRemoteOutputStream::ArchiveRemoteOutputStream(
        ArchiveRemoteFileOps& ops,
        const std::string& path,
        const ArchiveCancellationToken* cancellation)
    : ops_(ops), path_(path), cancellation_(cancellation), handle_(kArchiveRemoteInvalidHandle) {}

ArchiveRemoteOutputStream::~ArchiveRemoteOutputStream() {
    close();
}

ArchiveRemoteStatus ArchiveRemoteOutputStream::open_exclusive() {
    if (handle_ != kArchiveRemoteInvalidHandle) return ArchiveRemoteStatus();
    if (cancellation_ && cancellation_->is_canceled())
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_CANCELED);
    return ops_.open(
        path_,
        ARCHIVE_REMOTE_OPEN_WRITE | ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE,
        &handle_);
}

ArchiveRemoteStatus ArchiveRemoteOutputStream::write_all(
        const uint8_t* buffer,
        size_t requested,
        uint64_t offset) {
    if (!buffer && requested != 0) return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    if (handle_ == kArchiveRemoteInvalidHandle) return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    size_t completed = 0;
    while (completed < requested) {
        if (cancellation_ && cancellation_->is_canceled())
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_CANCELED);
        const size_t chunk = std::min(kArchiveRemoteWriteChunkBytes, requested - completed);
        if (offset > std::numeric_limits<uint64_t>::max() - completed)
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        size_t actual = 0;
        ArchiveRemoteStatus status = ops_.write(handle_, buffer + completed, chunk, offset + completed, &actual);
        if (!status.ok()) return status;
        if (actual == 0 || actual > chunk) return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        completed += actual;
    }
    return ArchiveRemoteStatus();
}

ArchiveRemoteStatus ArchiveRemoteOutputStream::close() {
    if (handle_ == kArchiveRemoteInvalidHandle) return ArchiveRemoteStatus();
    return ops_.close(&handle_);
}

}  // namespace archive
