#define main repository_volume_tests_main
#include "archive_volume_transaction_test.cpp"
#undef main

class ReplaceAfterCloseOps : public RealTempVolumeOps {
public:
    std::string target;
    bool armed = false;
    bool replaced = false;
    archive::ArchiveRemoteStatus close(archive::ArchiveRemoteHandle* handle) override {
        const auto result = RealTempVolumeOps::close(handle);
        if (armed) {
            armed = false;
            assert(std::rename((root_ + "/" + target).c_str(),
                               (root_ + "/" + target + ".saved-owned").c_str()) == 0);
            touch(target, "FOREIGN_REPLACEMENT_AFTER_HANDLE_CLOSED");
            replaced = true;
        }
        return result;
    }
};

int main() {
    ReplaceAfterCloseOps ops;
    archive::ArchiveSingleFileTransaction transaction(
        ops, "out/result.txt", "auditproof", archive::ARCHIVE_COMMIT_CREATE);
    const auto prepared = transaction.begin();
    assert(prepared.code == archive::ARCHIVE_REMOTE_OK);
    ops.target = transaction.temporary_path();
    ops.armed = true;
    const auto aborted = transaction.abort(archive::ARCHIVE_REMOTE_CANCELED);
    const bool foreign_after = ops.exists(ops.target);
    const bool owned_after = ops.exists(ops.target + ".saved-owned");
    std::printf("prepared=%d replacement_injected=%d foreign_after=%d owned_after=%d aborted=%d residuals=%zu\n",
        prepared.code, ops.replaced, foreign_after, owned_after, aborted.code, aborted.residual_paths.size());
    return ops.replaced && !foreign_after && owned_after ? 0 : 1;
}
