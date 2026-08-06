#ifndef ARCHIVE_VOLUME_TRANSACTION_H
#define ARCHIVE_VOLUME_TRANSACTION_H

#include "archive_smb_io.h"
#include "archive_transaction.h"

#include <string>
#include <vector>

namespace archive {

static const size_t kArchiveMaxVolumes = 999;

struct ArchiveVolumeTransactionResult {
    ArchiveVolumeTransactionResult() : code(ARCHIVE_REMOTE_OK), committed(false), residual_paths() {}
    explicit ArchiveVolumeTransactionResult(int value)
        : code(value), committed(false), residual_paths() {}

    int code;
    bool committed;
    std::vector<std::string> residual_paths;
};

/*
 * 7z 分卷提交器只操作本任务生成的精确路径。输出内容先写入隐藏临时卷，
 * 提交时按尾卷到首卷顺序切换，恢复时只尝试本事务留下的备份。
 */
class ArchiveVolumeTransaction {
public:
    ArchiveVolumeTransaction(
            ArchiveRemoteFileOps& ops,
            const std::vector<std::string>& destination_paths,
            const std::string& token,
            ArchiveCommitMode mode,
            const ArchiveCancellationToken* cancellation = nullptr);
    ~ArchiveVolumeTransaction();

    ArchiveVolumeTransactionResult begin();
    ArchiveVolumeTransactionResult commit(
            const std::vector<std::string>& temporary_paths,
            bool keep_backups = false);
    ArchiveVolumeTransactionResult cleanup_backups();
    ArchiveVolumeTransactionResult abort(int reason_code);

    const std::vector<std::string>& temporary_paths() const { return temporary_paths_; }
    const std::vector<std::string>& destination_paths() const { return destination_paths_; }
    const std::vector<std::string>& backup_paths() const { return backup_paths_; }
    bool destination_existed(size_t index) const {
        return index < destination_existed_.size() && destination_existed_[index];
    }
    const ArchiveRemoteStat* destination_stat(size_t index) const {
        return index < destination_stats_.size() ? &destination_stats_[index] : nullptr;
    }
    ArchiveRemoteHandle destination_handle(size_t index) const {
        return index < destination_handles_.size()
            ? destination_handles_[index] : kArchiveRemoteInvalidHandle;
    }

private:
    enum State {
        STATE_IDLE,
        STATE_PREPARED,
        STATE_COMMITTING,
        STATE_COMMITTED,
        STATE_ABORTED,
    };

    static bool is_safe_path(const std::string& path);
    static bool is_safe_token(const std::string& token);
    static std::string sibling_path(
            const std::string& path, const std::string& token, const char* suffix,
            size_t volume_index, bool numbered);
    static std::vector<size_t> reverse_volume_order(size_t count);

    ArchiveVolumeTransactionResult cleanup_temporary(int code);
    ArchiveVolumeTransactionResult rollback_backups(int code);
    void add_residual(ArchiveVolumeTransactionResult* result, const std::string& path) const;
    void close_handles();

    ArchiveRemoteFileOps& ops_;
    std::vector<std::string> destination_paths_;
    std::vector<std::string> temporary_paths_;
    std::vector<std::string> backup_paths_;
    std::vector<bool> destination_existed_;
    std::vector<bool> backup_created_;
    std::vector<ArchiveRemoteStat> destination_stats_;
    std::vector<ArchiveRemoteHandle> destination_handles_;
    std::vector<ArchiveRemoteHandle> temporary_handles_;
    std::vector<bool> temporary_renamed_;
    ArchiveCommitMode mode_;
    const ArchiveCancellationToken* cancellation_;
    bool keep_backups_;
    State state_;
};

}  // namespace archive

#endif
