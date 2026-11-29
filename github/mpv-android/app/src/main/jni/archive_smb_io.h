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
    ARCHIVE_REMOTE_TRASH_VERIFY_FAILED = 9,
    ARCHIVE_REMOTE_FILE_IN_USE = 10,
    ARCHIVE_REMOTE_NATIVE_UNAVAILABLE = 11,
    ARCHIVE_REMOTE_CANCELED = 12,
    ARCHIVE_REMOTE_NO_SPACE = 13,
    ARCHIVE_REMOTE_TOO_LARGE = 14,
    ARCHIVE_REMOTE_REMOTE_CHANGED = 15,
    ARCHIVE_REMOTE_UNSUPPORTED_TYPE = 16,
    ARCHIVE_REMOTE_UNSUPPORTED_ENCODING = 17,
    ARCHIVE_REMOTE_BINARY_CONTENT = 18,
    ARCHIVE_REMOTE_TOO_MANY_VOLUMES = 19,
    ARCHIVE_REMOTE_RECOVERY_UNTRUSTED = 20,
    ARCHIVE_REMOTE_UNKNOWN = 99,
};

struct ArchiveRemoteStatus {
    explicit ArchiveRemoteStatus(int value = ARCHIVE_REMOTE_OK, bool uncertain_creation = false)
        : code(value), creation_uncertain(uncertain_creation), rename_unperformed(false) {}

    static ArchiveRemoteStatus rename_rejected(int code) {
        ArchiveRemoteStatus status(code);
        status.rename_unperformed = true;
        return status;
    }

    bool ok() const { return code == ARCHIVE_REMOTE_OK; }

    int code;
    // A failed exclusive open may have created the file without returning a usable handle.
    bool creation_uncertain;
    // A failed rename is unconfirmed unless the backend proves that it was not performed.
    bool rename_unperformed;
};

typedef uint64_t ArchiveRemoteHandle;
static const ArchiveRemoteHandle kArchiveRemoteInvalidHandle = 0;

enum ArchiveRemoteOpenFlags {
    ARCHIVE_REMOTE_OPEN_READ = 1 << 0,
    ARCHIVE_REMOTE_OPEN_WRITE = 1 << 1,
    ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE = 1 << 2,
    ARCHIVE_REMOTE_OPEN_DIRECTORY = 1 << 3,
    ARCHIVE_REMOTE_OPEN_DELETE = 1 << 4,
    ARCHIVE_REMOTE_OPEN_TRUNCATE = 1 << 5,
};

enum ArchiveRemoteFileType {
    ARCHIVE_REMOTE_OTHER = 0,
    ARCHIVE_REMOTE_REGULAR_FILE = 1,
    ARCHIVE_REMOTE_DIRECTORY = 2,
    ARCHIVE_REMOTE_SYMLINK = 3,
};

struct ArchiveRemoteStat {
    ArchiveRemoteStat()
        : exists(false), is_directory(false), size(0), type(ARCHIVE_REMOTE_OTHER),
          identity_available(false), index_number(0), mtime_available(false),
          mtime_ticks_since_1601(0), change_time_available(false),
          change_time_ticks_since_1601(0), storage_identity() {}

    bool exists;
    bool is_directory;
    uint64_t size;
    int type;
    bool identity_available;
    uint64_t index_number;
    bool mtime_available;
    uint64_t mtime_ticks_since_1601;
    bool change_time_available;
    uint64_t change_time_ticks_since_1601;
    std::string storage_identity;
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
    /* 必须在已打开 handle 上复核类型、身份、大小和时间；默认实现拒绝降级。 */
    virtual ArchiveRemoteStatus stat_handle(
            ArchiveRemoteHandle handle, ArchiveRemoteStat* stat) {
        (void)handle;
        (void)stat;
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    }
    /* 目标存在时必须拒绝；真实 SMB 后端可在源 handle 上使用 ReplaceIfExists=0。 */
    virtual ArchiveRemoteStatus rename_no_replace(
            const std::string& source, const std::string& destination) {
        ArchiveRemoteStat destination_stat;
        const ArchiveRemoteStatus stat_status = stat(destination, &destination_stat);
        if (stat_status.ok()) return ArchiveRemoteStatus::rename_rejected(ARCHIVE_REMOTE_ALREADY_EXISTS);
        if (stat_status.code != ARCHIVE_REMOTE_NOT_FOUND)
            return ArchiveRemoteStatus::rename_rejected(stat_status.code);
        return rename(source, destination);
    }
    /* For a new file, keep the exclusive-create handle through publication where supported. */
    virtual bool supports_handle_rename() const { return false; }
    /* 供支持 SMB2 SET_INFO 的后端覆盖；默认实现拒绝降级。 */
    virtual ArchiveRemoteStatus rename_handle_no_replace(
            ArchiveRemoteHandle handle, const std::string& destination) {
        (void)handle;
        (void)destination;
        return ArchiveRemoteStatus::rename_rejected(ARCHIVE_REMOTE_PROTOCOL);
    }
    /* 只允许在已校验且带 DELETE 权限的同一 handle 上标记删除。 */
    virtual ArchiveRemoteStatus unlink_handle(ArchiveRemoteHandle handle) {
        (void)handle;
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    }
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
