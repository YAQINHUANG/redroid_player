#ifndef ARCHIVE_7ZIP_BRIDGE_H
#define ARCHIVE_7ZIP_BRIDGE_H

#include "archive_extract.h"

#include <stdint.h>

#include <memory>
#include <string>
#include <vector>

namespace archive {

/* 与 third_party/7zip/UPSTREAM.md 中的固定提交对应，供后续 JNI 结果携带。 */
extern const char kArchive7zipUpstreamRevision[];

class ArchiveVolumeResolver {
public:
    explicit ArchiveVolumeResolver(const std::string& source_path);

    int resolve(const std::string& requested_basename, std::string* resolved_path) const;
    static bool is_safe_relative_path(const std::string& path);

private:
    static bool is_safe_basename(const std::string& basename);

    std::string parent_path_;
    bool source_path_safe_;
};

/*
 * 把 7-Zip 的随机读语义限制到当前 SMB 卷。真正的 IInStream COM 包装在 7-Zip 链接闭包完成后接入，
 * 不能在未链接 handler 的情况下伪造预检成功。
 */
class Archive7zipInputStream {
public:
    Archive7zipInputStream(
            ArchiveRemoteFileOps& ops,
            const std::string& path,
            const ArchiveCancellationToken* cancellation = nullptr);

    ArchiveRemoteStatus open();
    ArchiveRemoteStatus stat_open_handle(ArchiveRemoteStat* stat) const;
    ArchiveReadResult read(uint8_t* bytes, size_t requested);
    int seek(int64_t offset, int origin, uint64_t* new_position);
    ArchiveRemoteStatus close();

private:
    ArchiveRemoteFileOps& ops_;
    const ArchiveCancellationToken* cancellation_;
    ArchiveRemoteInputStream input_;
    uint64_t position_;
};

/** 压缩/解压共用的令牌注册与进度槽；析构时保证撤销活动操作。 */
class ArchiveOperationRegistration {
public:
    explicit ArchiveOperationRegistration(uint64_t token);
    ~ArchiveOperationRegistration();

    const ArchiveCancellationToken* cancellation() const { return cancellation_.get(); }
    void update_progress(uint64_t current, uint64_t total) const;

private:
    uint64_t token_;
    std::shared_ptr<ArchiveCancellationToken> cancellation_;
};

class Archive7zipBridge {
public:
    explicit Archive7zipBridge(ArchiveRemoteFileOps& ops);

    ArchiveInspectResult inspect(
            const ArchiveInspectRequest& request,
            const ArchivePassword* password) const;
    ArchiveExtractResult extract(
            const ArchiveExtractRequest& request,
            const ArchivePassword* password,
            const ArchiveCancellationToken* cancellation) const;

    static void cancel(uint64_t token);
    static void clear_pending_cancellation(uint64_t token);
    static uint64_t progress();
    static uint64_t total();

private:
    ArchiveRemoteFileOps& ops_;
};

#ifdef NASPLAYER_HOST_TEST
enum ArchiveHostInputOperationKind {
    ARCHIVE_HOST_INPUT_READ,
    ARCHIVE_HOST_INPUT_SEEK,
    ARCHIVE_HOST_INPUT_GET_SIZE,
    ARCHIVE_HOST_INPUT_CANCEL,
};

struct ArchiveHostInputOperation {
    ArchiveHostInputOperation()
        : kind(ARCHIVE_HOST_INPUT_GET_SIZE), offset(0), origin(0), requested(0) {}
    ArchiveHostInputOperationKind kind;
    int64_t offset;
    uint32_t origin;
    uint32_t requested;
};

struct ArchiveHostInputObservation {
    ArchiveHostInputObservation()
        : code(ARCHIVE_EXTRACT_OK), com_result_available(false), com_result(0),
          size_available(false), size(0), position_available(false), position(0),
          bytes_available(false), bytes() {}
    int code;
    bool com_result_available;
    int64_t com_result;
    bool size_available;
    uint64_t size;
    bool position_available;
    uint64_t position;
    bool bytes_available;
    std::vector<uint8_t> bytes;
};

// 返回探针准备状态；逐步结果只在对应 available 为真时可作为实测值。
// READ 保留 COM 短读，SEEK 仅在成功时报告位置，CANCEL 使用现有操作令牌。
// 每次至多 256 步，READ 请求合计至多 4 MiB。
int archive_host_probe_raw_input(
        ArchiveRemoteFileOps& ops, const ArchiveInspectRequest& request,
        const std::vector<ArchiveHostInputOperation>& operations,
        std::vector<ArchiveHostInputObservation>* observations);

// Host 夹具只观察真实 COM 包装器；Android 产物不导出测试入口。
int archive_host_probe_input_size(
        ArchiveRemoteFileOps& ops, const std::string& path, uint64_t* size);
int archive_host_probe_unlisted_volume(
        ArchiveRemoteFileOps& ops, const ArchiveInspectRequest& request,
        const std::string& requested_basename, const std::string& allowed_basename,
        const ArchivePassword* password);
#endif

}  // namespace archive

#endif
