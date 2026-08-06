#ifndef ARCHIVE_SHA256_H
#define ARCHIVE_SHA256_H

#include "archive_smb_io.h"

#include <string>

namespace archive {

/* 在同一远端 handle 上分块计算 SHA-256，避免按路径重开造成身份漂移。 */
ArchiveRemoteStatus archive_sha256_handle(
        ArchiveRemoteFileOps& ops,
        ArchiveRemoteHandle handle,
        uint64_t size,
        std::string* digest);

}  // namespace archive

#endif
