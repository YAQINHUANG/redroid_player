#ifndef ARCHIVE_QA_SEAM_H
#define ARCHIVE_QA_SEAM_H

#ifdef NASPLAYER_TEST_SEAMS
#include "archive_recovery_marker.h"
#include "smb_directory_handle_guard.h"

#include <string>

namespace archive {
namespace qa {

struct MarkerTamperBinding {
    ArchiveRecoveryMarkerRequest expected;
    SmbDirectoryGuardExpectation directory;
    ArchiveRemoteStat marker;
    std::string marker_sha256;
};

bool begin_session(const std::string& owner, const std::string& owned_directory, bool debug);
std::string arm_marker_tamper(
        const std::string& owner, const MarkerTamperBinding& binding, uint64_t ttl_ms);
bool is_armed(const std::string& owner, const std::string& capability);
void revoke(const std::string& owner, const std::string& capability);
void end_session(const std::string& owner);

/* 只借用当前恢复调用及其真实目录 guard，不保存 Native 指针。 */
int before_recover(
        ArchiveRemoteFileOps& ops, const SmbDirectoryHandleGuard& guard,
        const ArchiveRecoveryMarkerRequest& expected,
        const SmbDirectoryGuardExpectation& directory,
        const std::string& marker_sha256);

}  // namespace qa
}  // namespace archive
#endif
#endif
