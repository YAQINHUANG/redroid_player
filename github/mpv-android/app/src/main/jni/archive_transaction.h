#ifndef ARCHIVE_TRANSACTION_H
#define ARCHIVE_TRANSACTION_H

#include "archive_smb_io.h"

#include <string>
#include <vector>

namespace archive {

enum ArchiveCommitMode {
    ARCHIVE_COMMIT_CREATE,
    ARCHIVE_COMMIT_OVERWRITE,
};

struct ArchiveTransactionResult {
    ArchiveTransactionResult()
        : code(ARCHIVE_REMOTE_OK), committed(false) {}
    explicit ArchiveTransactionResult(int value)
        : code(value), committed(false) {}

    bool ok() const { return code == ARCHIVE_REMOTE_OK; }

    int code;
    bool committed;
    std::vector<std::string> residual_paths;
};

class ArchiveSingleFileTransaction {
public:
    ArchiveSingleFileTransaction(
            ArchiveRemoteFileOps& ops,
            const std::string& destination_path,
            const std::string& token,
            ArchiveCommitMode mode,
            const ArchiveCancellationToken* cancellation = nullptr);
    ~ArchiveSingleFileTransaction();

    ArchiveTransactionResult begin();
    ArchiveRemoteStatus write(const uint8_t* bytes, size_t count);
    ArchiveTransactionResult commit();
    ArchiveTransactionResult abort(int reason_code);
    uint64_t bytes_written() const { return bytes_written_; }

private:
    enum State {
        STATE_IDLE,
        STATE_WRITING,
        STATE_COMMITTING,
        STATE_COMMITTED,
        STATE_ABORTED,
    };

    ArchiveTransactionResult cleanup_temp(int result_code);
    ArchiveTransactionResult fail_after_backup(int result_code, bool backup_created);
    static bool is_safe_token(const std::string& token);
    static std::string hidden_sibling_path(
            const std::string& destination_path,
            const std::string& token,
            const char* suffix);

    ArchiveRemoteFileOps& ops_;
    std::string destination_path_;
    std::string temp_path_;
    std::string backup_path_;
    ArchiveCommitMode mode_;
    const ArchiveCancellationToken* cancellation_;
    ArchiveRemoteHandle handle_;
    bool destination_existed_;
    bool token_safe_;
    uint64_t bytes_written_;
    int write_failure_code_;
    State state_;
};

/* 只跟踪本任务成功 mkdir 的目录；清理只调用 rmdir，绝不递归删除。 */
class ArchiveTaskDirectoryTracker {
public:
    explicit ArchiveTaskDirectoryTracker(ArchiveRemoteFileOps& ops);

    ArchiveRemoteStatus ensure_directory(const std::string& path);
    ArchiveTransactionResult cleanup_empty_created_directories();

private:
    ArchiveRemoteFileOps& ops_;
    std::vector<std::string> created_directories_;
};

}  // namespace archive

#endif
