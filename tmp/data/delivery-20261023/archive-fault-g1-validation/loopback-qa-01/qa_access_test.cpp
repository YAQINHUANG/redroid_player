#include "archive_smb_io.h"
#include "smb_stream.h"
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <memory>
#include <cstring>
int main(int argc, char** argv) {
    assert(argc == 4);
    assert(smb_add_root(19001, argv[1], std::atoi(argv[2]), "", "", argv[3], "media") == 0);
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(smb_create_archive_file_ops(19001));
    assert(ops);
    archive::ArchiveRemoteHandle h = archive::kArchiveRemoteInvalidHandle;
    const int read_write = archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_WRITE;
    assert(ops->open("file.txt", read_write, &h).ok());
    uint8_t value = 0; size_t actual = 0;
    const auto read = ops->pread(h, &value, 1, 0, &actual);
#ifdef NASPLAYER_TEST_SEAMS
    assert(read.ok() && actual == 1 && value == 'f');
    const uint8_t changed = value ^ 1;
    assert(ops->write(h, &changed, 1, 0, &actual).ok() && actual == 1);
    assert(ops->pread(h, &value, 1, 0, &actual).ok() && actual == 1 && value == changed);
    const uint8_t restored = 'f';
    assert(ops->write(h, &restored, 1, 0, &actual).ok() && actual == 1);
    std::puts("G1_LOOPBACK QA_READ_WRITE_SAME_HANDLE PASS");
#else
    assert(read.code == archive::ARCHIVE_REMOTE_PERMISSION_DENIED);
    std::puts("G1_LOOPBACK CONTROL_READ_WRITE_NO_READ PASS");
#endif
    assert(ops->close(&h).ok());
    assert(ops->open("file.txt", archive::ARCHIVE_REMOTE_OPEN_WRITE, &h).ok());
    assert(ops->pread(h, &value, 1, 0, &actual).code == archive::ARCHIVE_REMOTE_PERMISSION_DENIED);
    assert(ops->close(&h).ok());
    std::puts("G1_LOOPBACK WRITE_ONLY_NO_READ PASS");
    assert(ops->open("qa-owned.tmp", archive::ARCHIVE_REMOTE_OPEN_WRITE | archive::ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE, &h).ok());
    assert(ops->pread(h, &value, 1, 0, &actual).code == archive::ARCHIVE_REMOTE_PERMISSION_DENIED);
    const uint8_t data[] = {1,2,3};
    assert(ops->write(h, data, sizeof(data), 0, &actual).ok() && actual == sizeof(data));
    assert(ops->close(&h).ok());
    assert(ops->open("qa-owned.tmp", archive::ARCHIVE_REMOTE_OPEN_READ, &h).ok());
    uint8_t observed[3] = {};
    assert(ops->pread(h, observed, sizeof(observed), 0, &actual).ok() && actual == sizeof(data));
    assert(std::memcmp(data, observed, sizeof(data)) == 0);
    assert(ops->close(&h).ok());
    assert(ops->unlink("qa-owned.tmp").ok());
    std::puts("G1_LOOPBACK WRITE_CREATE_EXCLUSIVE_NO_READ PASS");
    assert(ops->open("file.txt", archive::ARCHIVE_REMOTE_OPEN_READ, &h).ok());
    uint8_t full[16] = {};
    assert(ops->pread(h, full, sizeof(full), 0, &actual).ok());
    assert(actual == 16 && std::memcmp(full, "fixture-content\n", 16) == 0);
    assert(ops->close(&h).ok());
    ops.reset(); smb_remove_root(19001);
    std::puts("G1_LOOPBACK SOURCE_BYTES_RESTORED PASS");
    return 0;
}
