#ifndef ARCHIVE_RECOVERY_MARKER_H
#define ARCHIVE_RECOVERY_MARKER_H

#include "archive_smb_io.h"

#include <cstdint>
#include <string>
#include <vector>

namespace archive {

struct ArchiveRecoveryMarkerMapping {
    std::string temporary_path;
    std::string final_path;
    std::string backup_path;
    int wire_type;
    bool complete;
    bool had_original;
    uint64_t size;
    uint64_t mtime_ticks;
    uint64_t change_time_ticks;
    uint64_t index_number;
    std::string sha256;
    uint64_t original_size;
    uint64_t original_mtime_ticks;
    uint64_t original_change_time_ticks;
    uint64_t original_index_number;
    std::string original_sha256;
};

struct ArchiveRecoveryMarkerRequest {
    uint64_t root_id;
    std::string directory;
    std::string token;
    uint64_t session_epoch;
    uint64_t generation;
    int phase;
    int kind;
    std::string storage_identity;
    std::vector<ArchiveRecoveryMarkerMapping> mappings;
};

struct ArchiveRecoveryMarkerResult {
    ArchiveRecoveryMarkerResult()
        : code(ARCHIVE_REMOTE_OK), marker_path(), marker_sha256(), created(false) {}

    int code;
    std::string marker_path;
    std::string marker_sha256;
    bool created;
};

struct ArchiveRecoveryOutcome {
    ArchiveRecoveryOutcome() : code(ARCHIVE_REMOTE_OK), residual_paths() {}
    explicit ArchiveRecoveryOutcome(int value) : code(value), residual_paths() {}

    int code;
    std::vector<std::string> residual_paths;
};

/* 远端 marker 使用与 Kotlin registry 相同的固定二进制/HMAC 编码。 */
class ArchiveRecoveryMarker {
public:
    static ArchiveRecoveryMarkerResult write(
            ArchiveRemoteFileOps& ops,
            const std::string& key_path,
            const ArchiveRecoveryMarkerRequest& request);

    static ArchiveRemoteStatus remove(
            ArchiveRemoteFileOps& ops,
            const ArchiveRecoveryMarkerRequest& request);

    /* 校验本地授权摘要、marker HMAC 与每个对象身份后执行幂等恢复。 */
    static ArchiveRecoveryOutcome recover(
            ArchiveRemoteFileOps& ops,
            const std::string& key_path,
            const ArchiveRecoveryMarkerRequest& expected,
            const std::string& expected_marker_sha256);

    static std::string path_for(
            const std::string& directory, const std::string& token);

    static std::string phase_path_for(
            const std::string& directory, const std::string& token, int phase);
};

}  // namespace archive

#endif
