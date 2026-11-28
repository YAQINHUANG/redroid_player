#define main repository_volume_tests_main
#include "archive_volume_transaction_test.cpp"
#undef main

int main() {
    RealTempVolumeOps ops;
    archive::ArchiveVolumeTransaction transaction(
        ops, {"out/result.7z"}, "auditproof", archive::ARCHIVE_COMMIT_CREATE);
    const auto prepared = transaction.begin();
    assert(prepared.code == archive::ARCHIVE_REMOTE_OK);
    const std::string foreign = transaction.temporary_paths().at(0);
    ops.touch(foreign, "FOREIGN_OBJECT_NOT_CREATED_BY_THIS_TRANSACTION");
    const bool before = ops.exists(foreign);
    archive::ArchiveRemoteHandle failed = archive::kArchiveRemoteInvalidHandle;
    const auto exclusive = ops.open(foreign,
        archive::ARCHIVE_REMOTE_OPEN_WRITE | archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE,
        &failed);
    assert(!exclusive.ok());
    assert(failed == archive::kArchiveRemoteInvalidHandle);
    const auto aborted = transaction.abort(exclusive.code);
    const bool after = ops.exists(foreign);
    std::printf("prepared=%d exclusive_create=%d before=%d after=%d aborted=%d residuals=%zu\n",
        prepared.code, exclusive.code, before, after, aborted.code, aborted.residual_paths.size());
    return before && !after ? 0 : 1;
}
