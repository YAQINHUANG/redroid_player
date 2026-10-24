#ifndef SMB_TEXT_FILE_H
#define SMB_TEXT_FILE_H

#include "archive_recovery_marker.h"
#include "archive_smb_io.h"

#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace archive {

struct SmbTextFingerprint {
    SmbTextFingerprint()
        : type(ARCHIVE_REMOTE_OTHER), size(0), mtime_available(false),
          mtime_ticks(0), change_time_available(false), change_time_ticks(0),
          identity_available(false), index_number(0), storage_identity(), sha256() {}

    int type;
    uint64_t size;
    bool mtime_available;
    uint64_t mtime_ticks;
    bool change_time_available;
    uint64_t change_time_ticks;
    bool identity_available;
    uint64_t index_number;
    std::string storage_identity;
    std::string sha256;
};

struct SmbTextReadResult {
    SmbTextReadResult() : code(ARCHIVE_REMOTE_OK), bytes(), fingerprint() {}

    int code;
    std::vector<uint8_t> bytes;
    SmbTextFingerprint fingerprint;
};

struct SmbTextSaveRequest {
    SmbTextSaveRequest()
        : path(), bytes(), expected_present(false), expected(), force(false),
          force_expected(), parent_storage_identity(), recovery_phase_writer() {}

    std::string path;
    std::vector<uint8_t> bytes;
    bool expected_present;
    SmbTextFingerprint expected;
    bool force;
    SmbTextFingerprint force_expected;
    /* 仅由成功持有并核验父目录的调用方提供，不从旧文件指纹推导。 */
    std::string parent_storage_identity;
    /* Native 在临时文件稳定后、提交后各写一次真实 marker。 */
    std::function<int(int, const ArchiveRecoveryMarkerMapping&)> recovery_phase_writer;
};

struct SmbTextSaveResult {
    SmbTextSaveResult()
        : code(ARCHIVE_REMOTE_OK), committed(false), fingerprint(), residual_paths() {}

    int code;
    bool committed;
    SmbTextFingerprint fingerprint;
    std::vector<std::string> residual_paths;
};

class SmbTextFile {
public:
    explicit SmbTextFile(ArchiveRemoteFileOps& ops);

    SmbTextReadResult read(const std::string& path) const;
    SmbTextSaveResult save(
            const SmbTextSaveRequest& request,
            uint64_t token,
            const std::string& recovery_token = std::string()) const;

private:
    ArchiveRemoteStatus read_fingerprint(
            const std::string& path,
            SmbTextFingerprint* fingerprint,
            std::vector<uint8_t>* bytes) const;
    static bool same_version(const SmbTextFingerprint& left, const SmbTextFingerprint& right);
    static SmbTextFingerprint from_stat(const ArchiveRemoteStat& stat, const std::string& sha256);
    static bool safe_text_path(const std::string& path);

    ArchiveRemoteFileOps& ops_;
};

}  // namespace archive

#endif
