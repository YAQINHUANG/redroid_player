#ifndef SMB_DIRECTORY_HANDLE_GUARD_H
#define SMB_DIRECTORY_HANDLE_GUARD_H

#include "archive_smb_io.h"

#include <string>
#include <vector>

namespace archive {

struct SmbDirectoryGuardExpectation {
    SmbDirectoryGuardExpectation()
        : index_available(false), index_number(0), storage_identity() {}

    bool index_available;
    uint64_t index_number;
    std::string storage_identity;
};

struct SmbDirectoryHandleGuardResult {
    explicit SmbDirectoryHandleGuardResult(int value = ARCHIVE_REMOTE_OK)
        : code(value) {}

    int code;
};

/*
 * 从配置根开始逐级持有目录 handle。该类只依赖 ArchiveRemoteFileOps，
 * 因而 Host Fake 和真实 libsmb2 后端使用同一条类型/身份校验路径。
 * READ/WRITE 打开不带 DELETE 共享语义；guard 生命周期覆盖整个 mutation。
 */
class SmbDirectoryHandleGuard {
public:
    explicit SmbDirectoryHandleGuard(ArchiveRemoteFileOps& ops);
    ~SmbDirectoryHandleGuard();

    SmbDirectoryHandleGuardResult acquire(
            const std::string& configuration_root,
            const std::string& target_directory,
            const SmbDirectoryGuardExpectation& expected,
            bool recovery);
    void release();

    bool held() const { return !handles_.empty(); }
    const std::vector<ArchiveRemoteHandle>& handles() const { return handles_; }

private:
    static bool safe_component(const std::string& value);
    static bool valid_path(const std::string& path);
    static std::vector<std::string> split(const std::string& path);
    static std::string join(const std::string& root, const std::vector<std::string>& parts,
                            size_t count);
    static int failure_code(int code, bool recovery);

    ArchiveRemoteFileOps& ops_;
    std::vector<ArchiveRemoteHandle> handles_;
};

}  // namespace archive

#endif
