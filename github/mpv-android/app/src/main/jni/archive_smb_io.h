#ifndef ARCHIVE_SMB_IO_H
#define ARCHIVE_SMB_IO_H

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <string>

namespace archive {

/* 数值与 SmbNativeErrorCode 保持一致，归档层只消费稳定码。 */
enum ArchiveRemoteErrorCode {
    ARCHIVE_REMOTE_OK = 0,
    ARCHIVE_REMOTE_AUTH_FAILED = 1,
    ARCHIVE_REMOTE_PERMISSION_DENIED = 2,
    ARCHIVE_REMOTE_NOT_FOUND = 3,
    ARCHIVE_REMOTE_ALREADY_EXISTS = 4,
    ARCHIVE_REMOTE_NOT_EMPTY = 5,
    ARCHIVE_REMOTE_TIMEOUT = 6,
    ARCHIVE_REMOTE_NETWORK = 7,
    ARCHIVE_REMOTE_PROTOCOL = 8,
    ARCHIVE_REMOTE_FILE_IN_USE = 10,
    ARCHIVE_REMOTE_NATIVE_UNAVAILABLE = 11,
    ARCHIVE_REMOTE_CANCELED = 12,
    ARCHIVE_REMOTE_UNKNOWN = 99,
};

struct ArchiveRemoteStatus {
    explicit ArchiveRemoteStatus(int value = ARCHIVE_REMOTE_OK) : code(value) {}

    bool ok() const { return code == ARCHIVE_REMOTE_OK; }

    int code;
};

typedef uint64_t ArchiveRemoteHandle;
static const ArchiveRemoteHandle kArchiveRemoteInvalidHandle = 0;

enum ArchiveRemoteOpenFlags {
    ARCHIVE_REMOTE_OPEN_READ = 1 << 0,
    ARCHIVE_REMOTE_OPEN_WRITE = 1 << 1,
    ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE = 1 << 2,
};

struct ArchiveRemoteStat {
    ArchiveRemoteStat() : exists(false), is_directory(false), size(0) {}

    bool exists;
    bool is_directory;
    uint64_t size;
};

class ArchiveRemoteFileOps {
public:
    virtual ~ArchiveRemoteFileOps() {}

    virtual ArchiveRemoteStatus open(
            const std::string& path,
            int flags,
            ArchiveRemoteHandle* handle) = 0;
    virtual ArchiveRemoteStatus pread(
            ArchiveRemoteHandle handle,
            uint8_t* buffer,
            size_t requested,
            uint64_t offset,
            size_t* actual) = 0;
    virtual ArchiveRemoteStatus write(
            ArchiveRemoteHandle handle,
            const uint8_t* buffer,
            size_t requested,
            uint64_t offset,
            size_t* actual) = 0;
    virtual ArchiveRemoteStatus close(ArchiveRemoteHandle* handle) = 0;
    virtual ArchiveRemoteStatus stat(const std::string& path, ArchiveRemoteStat* stat) = 0;
    virtual ArchiveRemoteStatus mkdir(const std::string& path) = 0;
    virtual ArchiveRemoteStatus rename(const std::string& source, const std::string& destination) = 0;
    virtual ArchiveRemoteStatus unlink(const std::string& path) = 0;
    virtual ArchiveRemoteStatus rmdir(const std::string& path) = 0;
};

class ArchiveCancellationToken {
public:
    ArchiveCancellationToken() : canceled_(false) {}

    void cancel() { canceled_.store(true); }
    bool is_canceled() const { return canceled_.load(); }

private:
    std::atomic<bool> canceled_;
};

struct ArchiveReadResult {
    ArchiveReadResult() : status(), bytes_read(0), eof(false) {}

    ArchiveRemoteStatus status;
    size_t bytes_read;
    bool eof;
};

class ArchiveRemoteInputStream {
public:
    ArchiveRemoteInputStream(
            ArchiveRemoteFileOps& ops,
            const std::string& path,
            const ArchiveCancellationToken* cancellation = nullptr);
    ~ArchiveRemoteInputStream();

    ArchiveRemoteStatus open();
    ArchiveReadResult read_at(uint64_t offset, uint8_t* buffer, size_t requested);
    ArchiveRemoteStatus close();
    ArchiveRemoteHandle handle() const;

private:
    ArchiveRemoteFileOps& ops_;
    std::string path_;
    const ArchiveCancellationToken* cancellation_;
    mutable std::mutex mutex_;
    ArchiveRemoteHandle handle_;
};

/* 输出必须分块写入，避免按归档条目声明大小分配内存。 */
static const size_t kArchiveRemoteWriteChunkBytes = 256U * 1024U;

class ArchiveRemoteOutputStream {
public:
    ArchiveRemoteOutputStream(
            ArchiveRemoteFileOps& ops,
            const std::string& path,
            const ArchiveCancellationToken* cancellation = nullptr);
    ~ArchiveRemoteOutputStream();

    ArchiveRemoteStatus open_exclusive();
    ArchiveRemoteStatus write_all(const uint8_t* buffer, size_t requested, uint64_t offset);
    ArchiveRemoteStatus close();

private:
    ArchiveRemoteFileOps& ops_;
    std::string path_;
    const ArchiveCancellationToken* cancellation_;
    ArchiveRemoteHandle handle_;
};

}  // namespace archive

#endif
