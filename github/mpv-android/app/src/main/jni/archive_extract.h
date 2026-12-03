#ifndef ARCHIVE_EXTRACT_H
#define ARCHIVE_EXTRACT_H

#include "archive_smb_io.h"

#include <stdint.h>

#include <string>
#include <vector>

namespace archive {

/* 归档专属稳定码；底层 SMB 错误继续使用 ArchiveRemoteErrorCode。 */
enum ArchiveExtractCode {
    ARCHIVE_EXTRACT_OK = 0,
    ARCHIVE_EXTRACT_PASSWORD_REQUIRED = 100,
    ARCHIVE_EXTRACT_WRONG_PASSWORD = 101,
    ARCHIVE_EXTRACT_MISSING_VOLUME = 102,
    ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT = 103,
    ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE = 104,
    ARCHIVE_EXTRACT_INVALID_VOLUME_NAME = 105,
    ARCHIVE_EXTRACT_INVALID_REQUEST = 106,
    ARCHIVE_EXTRACT_CRC_FAILED = 107,
};

struct ArchiveEntryMetadata {
    ArchiveEntryMetadata()
        : index(0), is_directory(false), is_encrypted(false), unpacked_size(0), packed_size(0) {}

    uint32_t index;
    std::string path;
    bool is_directory;
    bool is_encrypted;
    uint64_t unpacked_size;
    uint64_t packed_size;
};

struct ArchiveInspectRequest {
    ArchiveInspectRequest() : source_path(), volume_paths(), operation_token(0), encrypted_indices() {}

    std::string source_path;
    std::vector<std::string> volume_paths;
    uint64_t operation_token;
    // Empty for metadata-only inspection. Otherwise decode the selected encrypted files in test mode.
    std::vector<uint32_t> encrypted_indices;
};

struct ArchiveVolumeSnapshot {
    std::string path;
    ArchiveRemoteStat stat;
};

/* 缺少状态不能推导成不存在；ABSENT 必须来自明确的 NOT_FOUND。 */
enum ArchivePathPresence {
    ARCHIVE_PATH_UNSET = -1,
    ARCHIVE_PATH_ABSENT = 0,
    ARCHIVE_PATH_PRESENT = 1,
};

struct ArchivePathSnapshot {
    ArchivePathSnapshot() : path(), presence(ARCHIVE_PATH_UNSET), stat() {}

    std::string path;
    ArchivePathPresence presence;
    ArchiveRemoteStat stat;
};

/* 原始元数据完整保留，relative_path 是预检时的原目标路径。 */
struct ArchiveSourceEntrySnapshot {
    ArchiveSourceEntrySnapshot() : metadata(), relative_path() {}

    ArchiveEntryMetadata metadata;
    std::string relative_path;
};

/* 仅有效计划具有目标授权；改名后的目标只能使用 CREATE。 */
struct ArchiveTargetSnapshot {
    ArchiveTargetSnapshot()
        : native_index(0), output_path(), conflict_mode(-1), expected() {}

    uint32_t native_index;
    std::string output_path;
    int conflict_mode;
    ArchivePathSnapshot expected;
};

struct ArchiveInspectResult {
    ArchiveInspectResult()
        : code(ARCHIVE_EXTRACT_OK), upstream_revision(), format(), canonical_archive_path(),
          volume_paths(), volume_snapshots(), packed_bytes(0), total_unpacked_bytes(0), entries() {}

    int code;
    std::string upstream_revision;
    std::string format;
    std::string canonical_archive_path;
    std::vector<std::string> volume_paths;
    std::vector<ArchiveVolumeSnapshot> volume_snapshots;
    uint64_t packed_bytes;
    uint64_t total_unpacked_bytes;
    std::vector<ArchiveEntryMetadata> entries;
};

/*
 * 计划层先完成冲突处理后才传入最终条目。Native 只接受已验证的索引与相对目标路径，
 * 不从归档内原始路径推导写入位置。
 */
struct ArchiveExtractRequest {
    ArchiveExtractRequest()
        : source_path(), volume_paths(), destination_directory(),
          source_entries(), volume_snapshots(), root(), parents(), targets(), operation_token(0) {}

    std::string source_path;
    std::vector<std::string> volume_paths;
    std::string destination_directory;
    std::vector<ArchiveSourceEntrySnapshot> source_entries;
    std::vector<ArchiveVolumeSnapshot> volume_snapshots;
    ArchivePathSnapshot root;
    std::vector<ArchivePathSnapshot> parents;
    std::vector<ArchiveTargetSnapshot> targets;
    uint64_t operation_token;
};

struct ArchiveExtractResult {
    ArchiveExtractResult()
        : code(ARCHIVE_EXTRACT_OK), committed_items(0), committed_bytes(0), residual_paths() {}

    int code;
    uint32_t committed_items;
    uint64_t committed_bytes;
    std::vector<std::string> residual_paths;
};

/*
 * 密码只由 JNI 调用栈持有。该类不提供字符串化接口，析构和 clear() 都会逐元素清零。
 */
class ArchivePassword {
public:
    static const size_t kMaxCodeUnits = 1024;

    ArchivePassword(const uint16_t* utf16, size_t count);
    ~ArchivePassword();

    bool is_present() const;
    size_t size() const;
    const uint16_t* data() const;
    void clear();

    static bool is_valid_length(size_t count) { return count <= kMaxCodeUnits; }

private:
    ArchivePassword(const ArchivePassword&);
    ArchivePassword& operator=(const ArchivePassword&);

    std::vector<uint16_t> utf16_;
};

}  // namespace archive

#endif
