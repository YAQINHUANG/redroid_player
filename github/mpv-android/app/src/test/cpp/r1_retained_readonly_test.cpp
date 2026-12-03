#include "r1_retained_readonly.h"
#include <cassert>
#include <cstring>
#include <iostream>
#include <map>
#include <chrono>
#include <thread>
#include <limits>
#include <algorithm>

using namespace archive;
struct FakeOps : ArchiveRemoteFileOps {
    std::string marker_path = "/d/marker";
    std::string directory_path = "/d";
    bool temp_index_zero = false;
    std::map<ArchiveRemoteHandle, std::string> handles;
    std::vector<std::string> calls;
    uint64_t size = 300000;
    size_t reads = 0;
    int mutations = 0;
    int close_error = 0;
    int read_error = 0;
    bool short_read = false;
    bool over_read = false;
    bool drift = false;
    bool directory_drift = false;
    bool bad_target = false;
    bool zero_read = false;
    int fail_read_number = 0;
    int fail_open_number = 0;
    int opens = 0;
    int fail_stat = 0;
    int fail_fstat_number = 0;
    int fstats = 0;
    int metadata_drift = 0;
    bool expire_in_read = false;
    bool expired_read_finished = false;
    bool missing_times = false;
    ArchiveRemoteHandle next = 1;
    ArchiveRemoteStatus open(const std::string& p, int f, ArchiveRemoteHandle* h) override {
        assert(!expired_read_finished);
        calls.push_back("open:" + p + ":" + std::to_string(f));
        assert(f == 11 || f == 1);
        if (++opens == fail_open_number) return ArchiveRemoteStatus(7);
        *h = next++; handles[*h] = p; return ArchiveRemoteStatus();
    }
    ArchiveRemoteStatus pread(ArchiveRemoteHandle h, uint8_t* b, size_t n,
            uint64_t, size_t* actual) override {
        assert(handles.at(h) == marker_path); assert(n <= r1diag::kReadChunk);
        assert(!expired_read_finished);
        ++reads; std::memset(b, 0x5a, n); *actual = zero_read ? 0 : short_read ? n - 1 : over_read ? n + 1 : n;
        if (expire_in_read) { std::this_thread::sleep_for(std::chrono::milliseconds(150)); expired_read_finished = true; }
        if (static_cast<int>(reads) == fail_read_number) return ArchiveRemoteStatus(7);
        return ArchiveRemoteStatus(read_error);
    }
    ArchiveRemoteStatus close(ArchiveRemoteHandle* h) override {
        calls.push_back("close:" + handles.at(*h)); handles.erase(*h); *h = 0;
        return ArchiveRemoteStatus(close_error);
    }
    ArchiveRemoteStatus stat(const std::string& p, ArchiveRemoteStat* s) override {
        assert(!expired_read_finished);
        calls.push_back("stat:" + p); fill(p, s); return ArchiveRemoteStatus(fail_stat);
    }
    void fill(const std::string& p, ArchiveRemoteStat* s) {
        s->exists = true; s->identity_available = true; s->index_number = 7;
        s->mtime_available = true; s->mtime_ticks_since_1601 = 9;
        s->change_time_available = true; s->change_time_ticks_since_1601 = 10;
        if (missing_times) { s->mtime_available=false; s->change_time_available=false; s->mtime_ticks_since_1601=0; s->change_time_ticks_since_1601=0; }
        s->storage_identity = "store"; s->size = size;
        s->type = (p == "/" || p == directory_path) ? ARCHIVE_REMOTE_DIRECTORY : ARCHIVE_REMOTE_REGULAR_FILE;
        s->is_directory = s->type == ARCHIVE_REMOTE_DIRECTORY;
        if (temp_index_zero && !s->is_directory) s->index_number = 0;
        if (p == "/d" && bad_target) s->index_number++;
        if (p == "/" && directory_drift && reads > 0) s->index_number++;
        if (p == "/d/marker" && drift && reads > 0) s->size++;
        if (p == "/d/marker" && reads > 0) {
            if (metadata_drift == 1) s->type = ARCHIVE_REMOTE_SYMLINK;
            if (metadata_drift == 2) s->index_number++;
            if (metadata_drift == 3) s->storage_identity = "other";
            if (metadata_drift == 4) s->mtime_ticks_since_1601++;
            if (metadata_drift == 5) s->change_time_ticks_since_1601++;
            if (metadata_drift == 6) s->identity_available = false;
            if (metadata_drift == 7) s->mtime_available = false;
            if (metadata_drift == 8) s->change_time_available = false;
        }
    }
    ArchiveRemoteStatus stat_handle(ArchiveRemoteHandle h, ArchiveRemoteStat* s) override {
        assert(!expired_read_finished); ++fstats;
        if (fstats == fail_fstat_number) return ArchiveRemoteStatus(7);
        fill(handles.at(h), s); return ArchiveRemoteStatus();
    }
    ArchiveRemoteStatus write(ArchiveRemoteHandle,const uint8_t*,size_t,uint64_t,size_t*) override { ++mutations; return ArchiveRemoteStatus(); }
    ArchiveRemoteStatus mkdir(const std::string&) override { ++mutations; return ArchiveRemoteStatus(); }
    ArchiveRemoteStatus rename(const std::string&,const std::string&) override { ++mutations; return ArchiveRemoteStatus(); }
    ArchiveRemoteStatus unlink(const std::string&) override { ++mutations; return ArchiveRemoteStatus(); }
    ArchiveRemoteStatus rmdir(const std::string&) override { ++mutations; return ArchiveRemoteStatus(); }
};
r1diag::Request request() {
    r1diag::Request r; r.directory = "/d"; r.directory_index = 7; r.storage = "store";
    r.path = "/d/marker"; r.deadline_ms = static_cast<uint64_t>(
        std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count()) + 60000;
    return r;
}
void check(FakeOps& f, r1diag::Result& r, bool success) {
    assert((r.code == 0) == success); assert(f.handles.empty()); assert(f.mutations == 0);
    if (!success) for (uint8_t b : r.body) assert(b == 0);
    std::vector<uint8_t> wire = r1diag::encode_result(r);
    assert(wire.size() >= 60); assert(wire[0] == 'R');
    if (!success) assert(wire.size() == 60);
    r1diag::wipe(wire); for (uint8_t b : wire) assert(b == 0);
}
bool mapped(const std::string& maps, const r1diag::LoadedIdentity& identity,
        const std::vector<r1diag::LoadedObject>& objects, uint64_t page_size = 4096) {
    // 使用内存流，测试不在系统临时目录创建文件。
    FILE* input = fmemopen(const_cast<char*>(maps.data()), maps.size(), "r");
    assert(input != nullptr);
    const bool result = r1diag::mapped_once(input, identity, objects, page_size);
    assert(std::fclose(input) == 0);
    return result;
}
void check_loaded_mapping() {
    // 原APK已独立解析的PT_LOAD数值；两种页大小均覆盖真实的重叠文件页。
    const r1diag::LoadedIdentity actual = {"/lib/libplayer.so", 8, 1, 42, 0x1000000};
    const r1diag::LoadedObject player = {actual.path, actual.bias,
        {{0, 0, 0x229d30}, {0x229d30, 0x22dd30, 0xa8c8}, {0x234600, 0x23c600, 0x438}}};
    assert(mapped("1000000-122a000 r-xp 00000000 08:01 42 /lib/libplayer.so\n"
        "122d000-1239000 rw-p 00229000 08:01 42 /lib/libplayer.so\n"
        "123c000-123d000 rw-p 00234000 08:01 42 /lib/libplayer.so\n", actual, {player}));
    assert(mapped("1000000-122c000 r-xp 00000000 08:01 42 /lib/libplayer.so\n"
        "122c000-123c000 rw-p 00228000 08:01 42 /lib/libplayer.so\n"
        "123c000-1240000 rw-p 00234000 08:01 42 /lib/libplayer.so\n", actual, {player}, 16384));
    const r1diag::LoadedIdentity runtime = {"/lib/libc++_shared.so", 8, 1, 43, 0x1000000};
    const r1diag::LoadedObject libcxx = {runtime.path, runtime.bias,
        {{0, 0, 0x13bbe0}, {0x13bbe0, 0x13fbe0, 0xa000}, {0x145be0, 0x14dbe0, 0x240}}};
    assert(mapped("1000000-113c000 r-xp 00000000 08:01 43 /lib/libc++_shared.so\n"
        "113f000-114a000 rw-p 0013b000 08:01 43 /lib/libc++_shared.so\n"
        "114d000-114e000 rw-p 00145000 08:01 43 /lib/libc++_shared.so\n", runtime, {libcxx}));
    assert(mapped("1000000-113c000 r-xp 00000000 08:01 43 /lib/libc++_shared.so\n"
        "113c000-114c000 rw-p 00138000 08:01 43 /lib/libc++_shared.so\n"
        "114c000-1150000 rw-p 00144000 08:01 43 /lib/libc++_shared.so\n", runtime, {libcxx}, 16384));
    const r1diag::LoadedIdentity wanted = {"/lib/libplayer.so", 8, 1, 42, 0x100000};
    r1diag::LoadedObject object = {wanted.path, wanted.bias,
        {{0, 0, 4096}, {4096, 20480, 4096}, {8192, 40960, 4096}}};
    const std::vector<r1diag::LoadedObject> objects(1, object);
    // 三段合法PT_LOAD的vaddr-offset分别为0、0x4000、0x8000。
    const std::string rows = "100000-101000 r--p 00000000 08:01 42 /lib/libplayer.so\n"
        "105000-106000 r-xp 00001000 08:01 42 /lib/libplayer.so\n"
        "10a000-10b000 rw-p 00002000 08:01 42 /lib/libplayer.so\n";
    assert(mapped(rows, wanted, objects));
    // 两个PT_LOAD共享offset 0x1000页，但映射到不同地址；RELRO再拆分权限。
    const r1diag::LoadedObject relro = {wanted.path, wanted.bias,
        {{0, 0, 0x1800}, {0x1800, 0x5800, 0x1000}}};
    assert(mapped("100000-102000 r--p 00000000 08:01 42 /lib/libplayer.so\n"
        "105000-106000 r--p 00001000 08:01 42 /lib/libplayer.so\n"
        "106000-107000 rw-p 00002000 08:01 42 /lib/libplayer.so\n", wanted, {relro}));
    const r1diag::LoadedObject split = {wanted.path, wanted.bias, {{0, 0, 8192}}};
    assert(mapped("100000-101000 r--p 00000000 08:01 42 /lib/libplayer.so\n"
        "101000-102000 rw-p 00001000 08:01 42 /lib/libplayer.so\n", wanted, {split}));
    r1diag::LoadedIdentity wrong = wanted;
    wrong.path = "/other/libplayer.so"; assert(!mapped(rows, wrong, objects));
    wrong = wanted; wrong.major++; assert(!mapped(rows, wrong, objects));
    wrong = wanted; wrong.minor++; assert(!mapped(rows, wrong, objects));
    wrong = wanted; wrong.inode++; assert(!mapped(rows, wrong, objects));
    wrong = wanted; wrong.bias++; assert(!mapped(rows, wrong, objects));
    assert(!mapped(rows + "200000-201000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped(rows + "100000-101000 r--p 00000000 08:02 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped(rows + "100000-101000 r--p 00000000 08:01 43 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped("105000-106000 r-xp 00003000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped("100000-100000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped("101000-100000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped("ffffffffffffffff-10000000000000000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    assert(!mapped(rows, wanted, objects, 0));
    assert(!mapped(rows, wanted, objects, 3));
    assert(!mapped(rows, wanted, {}));
    std::vector<r1diag::LoadedObject> duplicate = objects;
    duplicate.push_back(object); duplicate.back().bias += 0x100000;
    assert(!mapped(rows, wanted, duplicate));
    object.segments[0].offset = std::numeric_limits<uint64_t>::max();
    assert(!mapped(rows, wanted, {object}));
    object = objects[0]; object.segments[0].virtual_address = std::numeric_limits<uint64_t>::max();
    assert(!mapped(rows, wanted, {object}));
    object = objects[0]; object.segments[0].file_size = std::numeric_limits<uint64_t>::max();
    assert(!mapped(rows, wanted, {object}));
    object = objects[0]; object.segments[0].file_size = 1;
    assert(mapped(rows, wanted, {object}));
    // filesz页尾可以取整；BSS匿名尾或超出文件页的具名映射不能替代文件覆盖证明。
    object = objects[0]; object.segments[0].file_size = 0;
    assert(!mapped(rows, wanted, {object}));
    assert(!mapped(rows + "101000-102000 rw-p 00001000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    const r1diag::LoadedObject contiguous = {wanted.path, wanted.bias,
        {{0, 0, 4096}, {4096, 4096, 4096}}};
    assert(mapped("100000-102000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, {contiguous}));
    assert(!mapped("100000-103000 r--p 00000000 08:01 42 /lib/libplayer.so\n", wanted, {contiguous}));
    const r1diag::LoadedObject large_page = {wanted.path, wanted.bias,
        {{0, 0, 16384}, {16384, 32768, 1}}};
    assert(mapped("100000-104000 r--p 00000000 08:01 42 /lib/libplayer.so\n"
        "108000-10c000 r-xp 00004000 08:01 42 /lib/libplayer.so\n", wanted, {large_page}, 16384));
    object = objects[0]; object.bias = std::numeric_limits<uint64_t>::max() - 4095;
    wrong = wanted; wrong.bias = object.bias;
    assert(!mapped(rows, wrong, {object}));
    assert(!mapped("000001-001001 r--p 00002000 08:01 42 /lib/libplayer.so\n", wanted, objects));
    std::cout << "R1_LOADED_MAPPING_CASES_PASS\n";
}
void check_request_paths() {
    const std::vector<std::pair<std::string, std::string>> valid = {
        {"d", "d/marker"}, {"", "marker"}, {"目录", "目录/标记"}};
    for (const auto& item : valid) {
        FakeOps f; r1diag::Request q = request(); r1diag::Result r;
        f.directory_path = item.first.empty() ? "/" : "/" + item.first;
        f.marker_path = "/" + item.second;
        assert(r1diag::set_request_paths(item.first, item.second, q));
        r1diag::read_marker(f, q, r); check(f, r, true);
        assert(q.directory == f.directory_path); assert(q.path == f.marker_path);
        assert(f.reads == 2);
        assert(f.calls.front() == "open:/:11");
        assert(std::find(f.calls.begin(), f.calls.end(), "open:" + f.marker_path + ":1") != f.calls.end());
        assert(std::find(f.calls.begin(), f.calls.end(), "stat:" + f.marker_path) != f.calls.end());
        FakeOps temp; r1diag::Request tq = request(); r1diag::Result tr;
        temp.directory_path = f.directory_path; temp.temp_index_zero = true;
        const std::string relative_temp = item.first.empty() ? "temp" : item.first + "/temp";
        assert(r1diag::set_request_paths(item.first, relative_temp, tq));
        r1diag::stat_temp(temp, tq, tr); check(temp, tr, true);
        assert(tr.stat.index_number == 0); assert(temp.reads == 0); assert(tr.body.empty());
        assert(std::find(temp.calls.begin(), temp.calls.end(), "open:/" + relative_temp + ":1") != temp.calls.end());
        assert(std::none_of(temp.calls.begin(), temp.calls.end(), [](const std::string& call) { return call.compare(0, 5, "stat:") == 0; }));
    }
    const std::vector<std::pair<std::string, std::string>> invalid = {
        {"/d", "d/marker"}, {"d", "/d/marker"}, {"..", "../marker"},
        {"d", "d/../marker"}, {"d//x", "d//x/marker"}, {"d", "d//marker"},
        {"d/", "d/marker"}, {"d", "d/marker/"}, {".", "./marker"},
        {"d", "d/./marker"}, {"d", ""}, {"d", "other/marker"},
        {"d", "d\\marker"}, {"d", "d/marker "}};
    for (const auto& item : invalid) {
        FakeOps f; r1diag::Request q = request();
        const bool accepted = r1diag::set_request_paths(item.first, item.second, q);
        if (accepted) {
            r1diag::Result marker; r1diag::read_marker(f, q, marker); check(f, marker, false);
            r1diag::Result temp; r1diag::stat_temp(f, q, temp); check(f, temp, false);
        }
        assert(!accepted); assert(f.calls.empty()); assert(f.mutations == 0);
    }
    std::cout << "R1_REQUEST_PATH_CASES_PASS\n";
}
int main(int argc, char** argv) {
    assert(argc <= 2);
    const std::string group = argc == 2 ? argv[1] : "all";
    assert(group == "all" || group == "mappings" || group == "paths");
    if (group == "all" || group == "mappings") check_loaded_mapping();
    if (group == "mappings") return 0;
    if (group == "all" || group == "paths") check_request_paths();
    if (group == "paths") return 0;
    { FakeOps f; r1diag::Result r; r1diag::read_marker(f, request(), r); check(f,r,true); assert(f.reads == 2); assert(r.body.size() == f.size);
      assert(f.calls.front() == "open:/:11"); assert(f.calls[1] == "open:/d:11");
      assert(f.calls[2] == "stat:/d/marker"); assert(f.calls[3] == "open:/d/marker:1");
      assert(f.calls[f.calls.size()-3] == "close:/d/marker"); assert(f.calls[f.calls.size()-2] == "close:/d"); assert(f.calls.back() == "close:/"); }
    { FakeOps f; f.size = r1diag::kMarkerLimit + 1; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); assert(f.reads == 0); }
    { FakeOps f; f.size = 0; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); }
    for (int fault = 0; fault < 7; ++fault) {
        FakeOps f; f.short_read = fault == 0; f.over_read = fault == 1; f.read_error = fault == 2 ? 7 : 0;
        f.drift = fault == 3; f.directory_drift = fault == 4; f.close_error = fault == 5 ? 7 : 0; f.bad_target = fault == 6;
        r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false);
    }
    { FakeOps f; f.size = UINT64_MAX; r1diag::Result r; r1diag::Request q = request(); q.path = "/d/temp";
      r1diag::stat_temp(f,q,r); check(f,r,true); assert(f.reads == 0); assert(r.body.empty()); }
    { FakeOps f; r1diag::Result r; r1diag::Request q = request(); q.path = "/other/marker";
      r1diag::read_marker(f,q,r); check(f,r,false); assert(f.calls.empty()); }
    { FakeOps f; r1diag::Result r; r1diag::Request q = request(); q.deadline_ms = 1;
      r1diag::read_marker(f,q,r); check(f,r,false); assert(f.calls.empty()); }
    for (int fault=1;fault<=8;++fault) { FakeOps f; f.metadata_drift=fault; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); }
    for (int fault=1;fault<=3;++fault) { FakeOps f; f.fail_open_number=fault; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); }
    for (int fault=1;fault<=8;++fault) { FakeOps f; f.fail_fstat_number=fault; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); }
    { FakeOps f; f.fail_stat=7; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); assert(f.reads==0); }
    { FakeOps f; f.zero_read=true; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); assert(f.reads==1); }
    { FakeOps f; f.fail_read_number=2; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,false); assert(f.reads==2); assert(!r.body.empty()); }
    { FakeOps f; f.expire_in_read=true; r1diag::Result r; r1diag::Request q=request(); q.deadline_ms-=59900;
      r1diag::read_marker(f,q,r); check(f,r,false); assert(r.code==6); assert(f.reads==1); }
    { std::vector<uint8_t> secret(32,0xa5); r1diag::wipe(secret); assert(secret.size()==32); for(uint8_t b:secret) assert(b==0); }
    { FakeOps f; f.missing_times=true; r1diag::Result r; r1diag::read_marker(f,request(),r); check(f,r,true);
      const std::vector<uint8_t> wire=r1diag::encode_result(r); assert(wire[16]==3); }
    std::cout << "R1_CORE_CASES_PASS\n";
}
