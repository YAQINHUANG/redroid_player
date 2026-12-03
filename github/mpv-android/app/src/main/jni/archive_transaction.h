#ifndef ARCHIVE_TRANSACTION_H
#define ARCHIVE_TRANSACTION_H

#include "archive_smb_io.h"
#include "archive_extract.h"
#include "smb_directory_handle_guard.h"

#include <map>
#include <memory>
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
            const ArchiveCancellationToken* cancellation = nullptr,
            const ArchiveRemoteStat* expected_destination = nullptr,
            const std::string& expected_sha256 = std::string());
    ~ArchiveSingleFileTransaction();

    ArchiveTransactionResult begin();
    ArchiveRemoteStatus write(const uint8_t* bytes, size_t count);
    ArchiveTransactionResult commit(bool keep_backup = false);
    ArchiveTransactionResult cleanup_backup();
    ArchiveTransactionResult abort(int reason_code);
    uint64_t bytes_written() const { return bytes_written_; }
    const std::string& destination_path() const { return destination_path_; }
    const std::string& temporary_path() const { return temp_path_; }
    const std::string& backup_path() const { return backup_path_; }
    bool destination_existed() const { return destination_existed_; }
    ArchiveRemoteHandle temporary_handle() const { return handle_; }

private:
    enum State {
        STATE_IDLE,
        STATE_WRITING,
        STATE_COMMITTING,
        STATE_COMMITTED,
        STATE_ABORTED,
    };

    ArchiveTransactionResult cleanup_temp(
        int result_code, bool close_destination_handle = true, bool temp_may_be_published = false);
    ArchiveTransactionResult fail_after_backup(ArchiveRemoteStatus publication, bool backup_created);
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
    ArchiveRemoteHandle destination_handle_;
    bool destination_existed_;
    bool bind_destination_handle_;
    ArchiveRemoteStat expected_destination_;
    std::string expected_sha256_;
    bool token_safe_;
    bool backup_created_;
    uint64_t bytes_written_;
    int write_failure_code_;
    State state_;
};

/* 只跟踪本任务成功 mkdir 的目录；清理只调用 rmdir，绝不递归删除。 */
class ArchiveTaskDirectoryTracker {
public:
    ArchiveTaskDirectoryTracker(ArchiveRemoteFileOps& ops,
            const ArchivePathSnapshot& root, const std::vector<ArchivePathSnapshot>& parents);

    ArchiveRemoteStatus validate_before_write();
    ArchiveRemoteStatus ensure_directory(const std::string& path);
    ArchiveTransactionResult cleanup_empty_created_directories();

private:
    struct DirectoryBinding {
        std::shared_ptr<SmbDirectoryHandleGuard> guard;
        ArchiveRemoteHandle handle;
    };
    ArchiveRemoteFileOps& ops_;
    std::map<std::string, ArchivePathSnapshot> expectations_;
    std::map<std::string, DirectoryBinding> guards_;
    std::map<std::string, ArchiveRemoteStat> created_identities_;
    std::vector<std::string> created_directories_;
    ArchiveRemoteStatus hold_directory(const std::string& path, const ArchiveRemoteStat& expected);
};

}  // namespace archive

#endif
