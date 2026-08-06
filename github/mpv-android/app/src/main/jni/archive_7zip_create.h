#ifndef ARCHIVE_7ZIP_CREATE_H
#define ARCHIVE_7ZIP_CREATE_H

#include "archive_extract.h"
#include "archive_smb_io.h"

#include <functional>
#include <string>
#include <vector>

namespace archive {

enum ArchiveCreateMethod {
    ARCHIVE_CREATE_COPY = 0,
    ARCHIVE_CREATE_LZMA2 = 1,
};

struct ArchiveCreateEntry {
    std::string source_path;
    std::string archive_path;
    uint64_t size;
    bool is_directory;
    bool mtime_available;
    uint64_t mtime_ticks_since_1601;
    bool change_time_available;
    uint64_t change_time_ticks_since_1601;
    bool identity_available;
    uint64_t index_number;
    std::string storage_identity;

    ArchiveCreateEntry()
        : source_path(), archive_path(), size(0), is_directory(false),
          mtime_available(false), mtime_ticks_since_1601(0),
          change_time_available(false), change_time_ticks_since_1601(0),
          identity_available(false), index_number(0), storage_identity() {}
};

struct ArchiveCreateRequest {
    std::vector<ArchiveCreateEntry> entries;
    std::vector<std::string> output_paths;
    uint64_t volume_size;
    int method;
    bool encrypt_headers;
    const ArchivePassword* password;
    uint64_t operation_token;
    const ArchiveCancellationToken* cancellation;
    std::function<void(uint64_t, uint64_t)> progress_writer;

    ArchiveCreateRequest()
        : entries(), output_paths(), volume_size(0), method(ARCHIVE_CREATE_COPY),
          encrypt_headers(false), password(nullptr), operation_token(0),
          cancellation(nullptr), progress_writer() {}
};

struct ArchiveCreateResult {
    ArchiveCreateResult() : code(ARCHIVE_REMOTE_OK), bytes_written(0), output_paths() {}

    int code;
    uint64_t bytes_written;
    std::vector<std::string> output_paths;
};

class Archive7zipCreator {
public:
    explicit Archive7zipCreator(ArchiveRemoteFileOps& ops);

    ArchiveCreateResult create(const ArchiveCreateRequest& request) const;

private:
    ArchiveRemoteFileOps& ops_;
};

}  // namespace archive

#endif
