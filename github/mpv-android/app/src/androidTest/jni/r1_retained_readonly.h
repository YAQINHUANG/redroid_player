#ifndef R1_RETAINED_READONLY_H
#define R1_RETAINED_READONLY_H

#include "archive_smb_io.h"
#include <cstdio>
#include <vector>

namespace r1diag {
static const size_t kMarkerLimit = 2U * 1024U * 1024U;
static const size_t kReadChunk = 256U * 1024U;
// JNI 小端信封：0:R1RO，4:u32版本，8:i32错误码，12:i32类型，16:u32 flags。
// 20/28/36/44为u64 size/index/mtime/change，52/56为u32 storage/body长度。
// flags位0..3依次exists/identity/mtime/change；失败仅code非0，其余字段及长度为0。
// temp不强制identity或时间可用，缺项由flags明确表达，正文始终为空。
static const size_t kWireHeaderBytes = 60;
static const uint32_t kWireVersion = 1;
struct Request {
    std::string directory;
    uint64_t directory_index;
    std::string storage;
    std::string path;
    uint64_t deadline_ms;
};
// JNI与Host共用路径准入；不得改写Registry或marker中的相对字段。
bool set_request_paths(const std::string& directory, const std::string& path, Request& request);
struct Result {
    Result() : code(99), stat(), body() {}
    ~Result();
    int code;
    archive::ArchiveRemoteStat stat;
    std::vector<uint8_t> body;
};
void wipe(std::vector<uint8_t>& bytes);
void read_marker(archive::ArchiveRemoteFileOps& ops, const Request& request, Result& result);
void stat_temp(archive::ArchiveRemoteFileOps& ops, const Request& request, Result& result);
std::vector<uint8_t> encode_result(const Result& result);
struct LoadedIdentity {
    std::string path;
    uint64_t major;
    uint64_t minor;
    uint64_t inode;
    uint64_t bias;
};
struct LoadSegment {
    uint64_t offset;
    uint64_t virtual_address;
    uint64_t file_size;
};
struct LoadedObject {
    std::string path;
    uint64_t bias;
    std::vector<LoadSegment> segments;
};
// Android准入与Host反例共用；流由调用方关闭。
bool mapped_once(FILE* maps, const LoadedIdentity& wanted,
    const std::vector<LoadedObject>& objects, uint64_t page_size);
}
#endif
