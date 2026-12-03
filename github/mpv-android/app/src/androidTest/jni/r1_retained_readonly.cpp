#include "r1_retained_readonly.h"
#include "smb_directory_handle_guard.h"
#include "archive_utf8.h"
#include <cassert>
#include <chrono>
#include <algorithm>
#include <map>
#include <cstdio>
#include <cstdlib>
#include <limits>

namespace r1diag {
using namespace archive;
void wipe(std::vector<uint8_t>& bytes) {
    volatile uint8_t* p = bytes.empty() ? nullptr : bytes.data();
    for (size_t i = 0; i < bytes.size(); ++i) p[i] = 0;
}

Result::~Result() { wipe(body); }
static uint64_t now_ms() {
    return static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count());
}
static bool same_stat(const ArchiveRemoteStat& a, const ArchiveRemoteStat& b) {
    return a.exists == b.exists && a.type == b.type && a.is_directory == b.is_directory &&
        a.size == b.size && a.identity_available == b.identity_available &&
        a.index_number == b.index_number && a.storage_identity == b.storage_identity &&
        a.mtime_available == b.mtime_available && a.mtime_ticks_since_1601 == b.mtime_ticks_since_1601 &&
        a.change_time_available == b.change_time_available &&
        a.change_time_ticks_since_1601 == b.change_time_ticks_since_1601;
}
static bool safe_path(const std::string& path) {
    if (path.empty() || path[0] != '/' || path.size() > 4096 || path.back() == '/') return false;
    size_t start = 1;
    while (start < path.size()) {
        size_t end = path.find('/', start);
        const std::string part = path.substr(start, end == std::string::npos ? end : end - start);
        if (part.empty() || part == "." || part == ".." || part.size() > 255 ||
            part.find_first_of("\\:") != std::string::npos || part.back() == '.' || part.back() == ' ' ||
            !archive_utf8_component_is_safe(part)) return false;
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return true;
}
bool set_request_paths(const std::string& directory,const std::string& path,Request& request) {
    if ((!directory.empty() && directory[0] == '/') || path.empty() || path[0] == '/') return false;
    const std::string absolute_directory = directory.empty() ? "/" : "/" + directory;
    const std::string absolute_path = "/" + path;
    if ((absolute_directory != "/" && !safe_path(absolute_directory)) || !safe_path(absolute_path)) return false;
    const std::string parent = absolute_path.substr(0,absolute_path.find_last_of('/'));
    if ((parent.empty() ? "/" : parent) != absolute_directory) return false;
    request.directory = absolute_directory;
    request.path = absolute_path;
    return true;
}

// 唯一底层适配：目录仅保留既有guard精确flags，普通文件仅READ，所有mutator直接拒绝。
class ReadOnlyOps final : public ArchiveRemoteFileOps {
public:
    ReadOnlyOps(ArchiveRemoteFileOps& ops, const Request& r, bool marker)
        : ops_(ops), r_(r), marker_(marker), file_(0), close_failed(false) { opened_.reserve(66); }
    ~ReadOnlyOps() override {
        while (!opened_.empty()) { ArchiveRemoteHandle h=opened_.back(); close(&h); }
    }
    ArchiveRemoteStatus open(const std::string& p, int flags, ArchiveRemoteHandle* h) override {
        assert(h); *h = 0;
        const bool directory = flags == (ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_WRITE | ARCHIVE_REMOTE_OPEN_DIRECTORY);
        const bool ancestor = p == "/" || p == r_.directory ||
            (r_.directory.size() > p.size() && r_.directory.compare(0,p.size(),p) == 0 && r_.directory[p.size()] == '/');
        if ((directory && !ancestor) || (!directory && (flags != ARCHIVE_REMOTE_OPEN_READ || p != r_.path))) return denied();
        if (expired()) return timeout();
        ArchiveRemoteStatus s = ops_.open(p,flags,h);
        if ((!s.ok() || expired()) && *h != 0) close(h);
        if (expired()) return timeout();
        if (s.ok() && *h == 0) return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        if (s.ok()) opened_.push_back(*h);
        if (s.ok() && !directory) file_ = *h;
        return s;
    }
    ArchiveRemoteStatus pread(ArchiveRemoteHandle h,uint8_t* b,size_t n,uint64_t off,size_t* actual) override {
        if (!marker_ || h != file_ || n > kReadChunk) return denied();
        if (expired()) return timeout();
        const ArchiveRemoteStatus s = ops_.pread(h,b,n,off,actual);
        return expired() ? timeout() : s;
    }
    ArchiveRemoteStatus close(ArchiveRemoteHandle* h) override {
        assert(h); if (*h == 0) return ArchiveRemoteStatus();
        opened_.erase(std::remove(opened_.begin(),opened_.end(),*h),opened_.end());
        const ArchiveRemoteStatus s = ops_.close(h);
        if (!s.ok() || *h != 0) close_failed = true;
        return s;
    }
    ArchiveRemoteStatus stat(const std::string& p,ArchiveRemoteStat* s) override {
        if (!marker_ || p != r_.path) return denied();
        if (expired()) return timeout();
        const ArchiveRemoteStatus result = ops_.stat(p,s);
        return expired() ? timeout() : result;
    }
    ArchiveRemoteStatus stat_handle(ArchiveRemoteHandle h,ArchiveRemoteStat* s) override {
        if (expired()) return timeout();
        const ArchiveRemoteStatus result = ops_.stat_handle(h,s);
        if (expired()) return timeout();
        if (result.ok() && s->type == ARCHIVE_REMOTE_DIRECTORY) {
            const std::map<ArchiveRemoteHandle,ArchiveRemoteStat>::const_iterator found = directories_.find(h);
            if (found != directories_.end() && !same_stat(found->second,*s))
                return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
            if (found == directories_.end()) directories_.insert(std::make_pair(h,*s));
        }
        return result;
    }
    ArchiveRemoteStatus write(ArchiveRemoteHandle,const uint8_t*,size_t,uint64_t,size_t*) override { return denied(); }
    ArchiveRemoteStatus mkdir(const std::string&) override { return denied(); }
    ArchiveRemoteStatus rename(const std::string&,const std::string&) override { return denied(); }
    ArchiveRemoteStatus rename_no_replace(const std::string&,const std::string&) override { return denied(); }
    ArchiveRemoteStatus rename_handle_no_replace(ArchiveRemoteHandle,const std::string&) override { return denied(); }
    ArchiveRemoteStatus unlink_handle(ArchiveRemoteHandle) override { return denied(); }
    ArchiveRemoteStatus unlink(const std::string&) override { return denied(); }
    ArchiveRemoteStatus rmdir(const std::string&) override { return denied(); }
    bool expired() const { return r_.deadline_ms == 0 || now_ms() >= r_.deadline_ms; }
private:
    static ArchiveRemoteStatus denied() { return ArchiveRemoteStatus(ARCHIVE_REMOTE_PERMISSION_DENIED); }
    static ArchiveRemoteStatus timeout() { return ArchiveRemoteStatus(ARCHIVE_REMOTE_TIMEOUT); }
    ArchiveRemoteFileOps& ops_;
    const Request& r_;
    bool marker_;
    ArchiveRemoteHandle file_;
    std::map<ArchiveRemoteHandle,ArchiveRemoteStat> directories_;
    std::vector<ArchiveRemoteHandle> opened_;
public:
    bool close_failed;
};
static int file_type(const ArchiveRemoteStat& s) {
    if (!s.exists) return ARCHIVE_REMOTE_NOT_FOUND;
    if (s.type != ARCHIVE_REMOTE_REGULAR_FILE || s.is_directory) return ARCHIVE_REMOTE_UNSUPPORTED_TYPE;
    if (s.storage_identity.empty())
        return ARCHIVE_REMOTE_REMOTE_CHANGED;
    return 0;
}
static void run(ArchiveRemoteFileOps& underlying,const Request& q,Result& out,bool marker) {
    wipe(out.body); out.body.clear(); out.stat = ArchiveRemoteStat(); out.code = ARCHIVE_REMOTE_PROTOCOL;
    if ((q.directory != "/" && !safe_path(q.directory)) || !safe_path(q.path) || q.storage.empty()) return;
    const std::string parent = q.path.substr(0,q.path.find_last_of('/'));
    if ((parent.empty() ? "/" : parent) != q.directory) return;
    ReadOnlyOps ops(underlying,q,marker);
    SmbDirectoryHandleGuard guard(ops);
    SmbDirectoryGuardExpectation expected; expected.index_available = true;
    expected.index_number = q.directory_index; expected.storage_identity = q.storage;
    out.code = guard.acquire("/",q.directory,expected,false).code;
    ArchiveRemoteHandle file = 0;
    struct FileCleanup {
        ReadOnlyOps& ops;
        ArchiveRemoteHandle& handle;
        bool active;
        FileCleanup(ReadOnlyOps& o,ArchiveRemoteHandle& h):ops(o),handle(h),active(true) {}
        ~FileCleanup() { if (active && handle != 0) ops.close(&handle); }
    } cleanup(ops,file);
    std::vector<ArchiveRemoteStat> directories;
    if (out.code == 0) {
        for (ArchiveRemoteHandle h : guard.handles()) {
            ArchiveRemoteStat s; out.code = ops.stat_handle(h,&s).code;
            if (out.code != 0) break;
            if (!s.exists || s.type != ARCHIVE_REMOTE_DIRECTORY || !s.identity_available || s.storage_identity.empty()) {
                out.code = ARCHIVE_REMOTE_REMOTE_CHANGED; break;
            }
            directories.push_back(s);
        }
    }
    ArchiveRemoteStat before;
    if (out.code == 0 && marker) {
        out.code = ops.stat(q.path,&before).code;
        if (out.code == 0) out.code = file_type(before);
        if (out.code == 0 && !before.identity_available) out.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        if (out.code == 0 && (before.size == 0 || before.size > kMarkerLimit)) out.code = ARCHIVE_REMOTE_TOO_LARGE;
    }
    if (out.code == 0) out.code = ops.open(q.path,ARCHIVE_REMOTE_OPEN_READ,&file).code;
    if (out.code == 0) {
        ArchiveRemoteStat current; out.code = ops.stat_handle(file,&current).code;
        if (out.code == 0) out.code = file_type(current);
        if (out.code == 0 && marker && !same_stat(before,current)) out.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        if (out.code == 0 && current.storage_identity != q.storage) out.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        if (out.code == 0) { before = current; out.stat = current; }
    }
    if (out.code == 0 && marker) {
        out.body.resize(static_cast<size_t>(before.size));
        for (size_t off = 0; off < out.body.size();) {
            const size_t count = std::min(kReadChunk,out.body.size()-off); size_t actual = 0;
            out.code = ops.pread(file,out.body.data()+off,count,off,&actual).code;
            if (out.code != 0) break;
            if (actual != count) { out.code = ARCHIVE_REMOTE_PROTOCOL; break; }
            off += actual;
        }
        if (out.code == 0) {
            ArchiveRemoteStat after; out.code = ops.stat_handle(file,&after).code;
            if (out.code == 0 && !same_stat(before,after)) out.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        }
    }
    if (out.code == 0) {
        for (size_t i=0;i<directories.size();++i) {
            ArchiveRemoteStat after; out.code = ops.stat_handle(guard.handles()[i],&after).code;
            if (out.code != 0) break;
            if (!same_stat(directories[i],after)) { out.code = ARCHIVE_REMOTE_REMOTE_CHANGED; break; }
        }
    }
    if (file != 0) ops.close(&file);
    cleanup.active = false;
    guard.release();
    if (ops.close_failed) out.code = ARCHIVE_REMOTE_UNKNOWN;
    else if (ops.expired()) out.code = ARCHIVE_REMOTE_TIMEOUT;
    if (out.code != 0) { wipe(out.body); out.stat = ArchiveRemoteStat(); }
}
void read_marker(ArchiveRemoteFileOps& ops,const Request& q,Result& out) { run(ops,q,out,true); }
void stat_temp(ArchiveRemoteFileOps& ops,const Request& q,Result& out) { run(ops,q,out,false); }
static void put(std::vector<uint8_t>& bytes,uint64_t n,size_t count) {
    for (size_t i=0;i<count;++i) bytes.push_back(static_cast<uint8_t>(n >> (i*8)));
}
std::vector<uint8_t> encode_result(const Result& r) {
    std::vector<uint8_t> b; b.reserve(kWireHeaderBytes + (r.code == 0 ? r.stat.storage_identity.size()+r.body.size() : 0));
    b.push_back('R'); b.push_back('1'); b.push_back('R'); b.push_back('O'); put(b,kWireVersion,4); put(b,static_cast<uint32_t>(r.code),4);
    const ArchiveRemoteStat s = r.code == 0 ? r.stat : ArchiveRemoteStat();
    put(b,static_cast<uint32_t>(s.type),4);
    put(b,(s.exists?1U:0U)|(s.identity_available?2U:0U)|(s.mtime_available?4U:0U)|(s.change_time_available?8U:0U),4);
    put(b,s.size,8); put(b,s.index_number,8); put(b,s.mtime_ticks_since_1601,8); put(b,s.change_time_ticks_since_1601,8);
    put(b,s.storage_identity.size(),4); put(b,r.code == 0 ? r.body.size() : 0,4);
    if (r.code == 0) { b.insert(b.end(),s.storage_identity.begin(),s.storage_identity.end()); b.insert(b.end(),r.body.begin(),r.body.end()); }
    return b;
}
}
namespace r1diag {
static std::string basename_of(const std::string& p) { return p.substr(p.find_last_of('/')+1); }
// 只读maps；同名库任何第二实例都拒绝，不能以另一路径普通dlopen补救。
bool mapped_once(FILE* fp,const LoadedIdentity& wanted,const std::vector<LoadedObject>& objects,uint64_t page_size) {
    if (!fp || page_size == 0 || (page_size & (page_size-1)) != 0 || wanted.path.empty() || wanted.bias % page_size != 0) return false;
    const LoadedObject* object = nullptr;
    for (const LoadedObject& candidate : objects) {
        if (basename_of(candidate.path) == basename_of(wanted.path)+" (deleted)") return false;
        if (basename_of(candidate.path) != basename_of(wanted.path)) continue;
        if (object || candidate.path != wanted.path || candidate.bias != wanted.bias) return false;
        object = &candidate;
    }
    if (!object) return false;
    struct MappedLoad { uint64_t offset; uint64_t address; uint64_t end; };
    std::vector<MappedLoad> loads;
    const uint64_t limit = std::numeric_limits<uint64_t>::max();
    for (const LoadSegment& segment : object->segments) {
        if (segment.offset % page_size != segment.virtual_address % page_size) return false;
        if (segment.file_size == 0) continue;
        if (segment.file_size > limit-segment.offset) return false;
        uint64_t end = segment.offset+segment.file_size;
        const uint64_t padding = end % page_size == 0 ? 0 : page_size-end % page_size;
        if (padding > limit-end) return false;
        end += padding;
        const uint64_t offset = segment.offset-segment.offset % page_size;
        const uint64_t address = segment.virtual_address-segment.virtual_address % page_size;
        if (wanted.bias > limit-address || end-offset > limit-(wanted.bias+address)) return false;
        loads.push_back({offset,wanted.bias+address,wanted.bias+address+(end-offset)});
    }
    if (loads.empty()) return false;
    struct MapsLine {
        char* data;
        size_t capacity;
        MapsLine():data(nullptr),capacity(0) {}
        ~MapsLine() { std::free(data); }
    } line;
    bool found = false; bool valid = true;
    while (getline(&line.data,&line.capacity,fp) >= 0) {
        unsigned long long begin=0,end=0,offset=0,inode=0; unsigned major=0,minor=0; char permissions[5]={}; int consumed=0;
        if (std::sscanf(line.data,"%llx-%llx %4s %llx %x:%x %llu %n",&begin,&end,permissions,&offset,&major,&minor,&inode,&consumed) != 7) continue;
        std::string path(line.data+consumed); while (!path.empty() && (path.back()=='\n' || path.back()=='\r')) path.pop_back();
        if (basename_of(path) == basename_of(wanted.path)+" (deleted)") { valid=false; break; }
        if (basename_of(path) != basename_of(wanted.path)) continue;
        if (path != wanted.path || major != wanted.major || minor != wanted.minor || inode != wanted.inode || begin >= end ||
            begin % page_size != 0 || end % page_size != 0 || offset % page_size != 0 || end-begin > limit-offset) { valid=false; break; }
        // 内核可合并相邻PT_LOAD的VMA；相同文件映射关系的页区间必须无洞覆盖整行。
        uint64_t covered = begin;
        while (covered < end) {
            uint64_t next = covered;
            for (const MappedLoad& load : loads) {
                if (covered >= load.address && covered < load.end &&
                    offset+(covered-begin) == load.offset+(covered-load.address))
                    next = std::max(next,std::min(static_cast<uint64_t>(end),load.end));
            }
            if (next == covered) { valid=false; break; }
            covered = next;
        }
        if (!valid) break;
        found = true;
    }
    return valid && found && std::feof(fp) && !std::ferror(fp);
}
}
#ifndef R1_DIAG_HOST
#include <jni.h>
#include <dlfcn.h>
#include <link.h>
#include <unistd.h>
#include <cstring>
#include <new>

namespace {
using r1diag::LoadedIdentity;
using r1diag::basename_of;
struct LoadedSnapshot {
    const LoadedIdentity& wanted;
    std::vector<r1diag::LoadedObject> objects;
    explicit LoadedSnapshot(const LoadedIdentity& identity):wanted(identity) {}
};
static int collect_loaded(struct dl_phdr_info* info,size_t,void* data) {
    assert(info); assert(data);
    LoadedSnapshot& snapshot = *static_cast<LoadedSnapshot*>(data);
    if (!info->dlpi_name || basename_of(info->dlpi_name) != basename_of(snapshot.wanted.path)) return 0;
    try {
        if (!info->dlpi_phdr || info->dlpi_phnum == 0) return 1;
        r1diag::LoadedObject object = {info->dlpi_name,static_cast<uint64_t>(info->dlpi_addr),{}};
        for (size_t i=0;i<info->dlpi_phnum;++i) {
            const ElfW(Phdr)& header = info->dlpi_phdr[i];
            if (header.p_type == PT_LOAD) object.segments.push_back({header.p_offset,header.p_vaddr,header.p_filesz});
        }
        snapshot.objects.push_back(object);
        return 0;
    } catch (...) { return 1; }
}
static bool mapped_once(const LoadedIdentity& wanted) {
    LoadedSnapshot snapshot(wanted);
    const long page_size = sysconf(_SC_PAGESIZE);
    if (page_size <= 0 || dl_iterate_phdr(collect_loaded,&snapshot) != 0) return false;
    FILE* fp = std::fopen("/proc/self/maps","r");
    if (!fp) return false;
    bool valid = false;
    try { valid = r1diag::mapped_once(fp,wanted,snapshot.objects,static_cast<uint64_t>(page_size)); }
    catch (...) { std::fclose(fp); throw; }
    return std::fclose(fp) == 0 && valid;
}
static bool belongs(void* address,const LoadedIdentity& identity) {
    Dl_info info = {};
    return address && dladdr(address,&info) != 0 && info.dli_fname &&
        identity.path == info.dli_fname && reinterpret_cast<uintptr_t>(info.dli_fbase)==identity.bias;
}
static bool java_string(JNIEnv* env,jstring value,std::string& out) {
    if (!value) return false;
    const char* bytes = env->GetStringUTFChars(value,nullptr);
    if (!bytes) { env->ExceptionClear(); return false; }
    out.assign(bytes); env->ReleaseStringUTFChars(value,bytes); return true;
}
struct BorrowedOps {
    void* player;
    void* runtime;
    archive::ArchiveRemoteFileOps* ops;
    BorrowedOps():player(nullptr),runtime(nullptr),ops(nullptr) {}
    ~BorrowedOps() { delete ops; if (runtime) dlclose(runtime); if (player) dlclose(player); }
};
static bool bind_existing(const LoadedIdentity& player,const LoadedIdentity& runtime,long root,BorrowedOps& borrowed) {
    if (basename_of(player.path)!="libplayer.so" || basename_of(runtime.path)!="libc++_shared.so" ||
        !mapped_once(player) || !mapped_once(runtime)) return false;
    borrowed.player = dlopen(player.path.c_str(),RTLD_NOLOAD|RTLD_NOW);
    borrowed.runtime = dlopen(runtime.path.c_str(),RTLD_NOLOAD|RTLD_NOW);
    if (!borrowed.player || !borrowed.runtime) return false;
    void* symbol = dlsym(borrowed.player,"_Z27smb_create_archive_file_opsl");
    void* allocation = dlsym(borrowed.runtime,"_Znwm");
    void* local_allocation = reinterpret_cast<void*>(static_cast<void*(*)(size_t)>(&::operator new));
    if (!belongs(symbol,player) || allocation != local_allocation || !belongs(local_allocation,runtime)) return false;
    typedef archive::ArchiveRemoteFileOps* (*Factory)(long);
    borrowed.ops = reinterpret_cast<Factory>(symbol)(root);
    if (!borrowed.ops) return false;
    void** table = *reinterpret_cast<void***>(borrowed.ops);
    if (!belongs(table,player) || !belongs(table[0],player) || !belongs(table[1],player)) {
        // 来源不可信时不能调用其虚析构；不继续I/O，也不尝试修复实例。
        borrowed.ops = nullptr; return false;
    }
    return mapped_once(player) && mapped_once(runtime);
}
static jbyteArray invoke(JNIEnv* env,jlong root,jstring directory,jlong index,jstring storage,
        jstring path,jstring player_path,jstring runtime_path,jlongArray identity,jlong deadline,bool marker) {
    r1diag::Result result;
    try {
        r1diag::Request request; std::string directory_name,path_name,player_name,runtime_name;
        jlong ids[8]={};
        if (identity && env->GetArrayLength(identity)==8 && deadline>0 && root>0 &&
            java_string(env,directory,directory_name) && java_string(env,storage,request.storage) &&
            java_string(env,path,path_name) && java_string(env,player_path,player_name) && java_string(env,runtime_path,runtime_name) &&
            r1diag::set_request_paths(directory_name,path_name,request)) {
            env->GetLongArrayRegion(identity,0,8,ids);
            request.directory_index=static_cast<uint64_t>(index); request.deadline_ms=static_cast<uint64_t>(deadline);
            LoadedIdentity player={player_name,static_cast<uint64_t>(ids[0]),static_cast<uint64_t>(ids[1]),static_cast<uint64_t>(ids[2]),static_cast<uint64_t>(ids[3])};
            LoadedIdentity runtime={runtime_name,static_cast<uint64_t>(ids[4]),static_cast<uint64_t>(ids[5]),static_cast<uint64_t>(ids[6]),static_cast<uint64_t>(ids[7])};
            BorrowedOps borrowed;
            result.code=archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE;
            if (!env->ExceptionCheck() && bind_existing(player,runtime,static_cast<long>(root),borrowed)) {
                if (marker) r1diag::read_marker(*borrowed.ops,request,result);
                else r1diag::stat_temp(*borrowed.ops,request,result);
            }
        } else result.code=archive::ARCHIVE_REMOTE_PROTOCOL;
    } catch (...) { result.code=archive::ARCHIVE_REMOTE_UNKNOWN; r1diag::wipe(result.body); }
    if (env->ExceptionCheck()) { env->ExceptionClear(); result.code=archive::ARCHIVE_REMOTE_UNKNOWN; }
    std::vector<uint8_t> wire=r1diag::encode_result(result);
    jbyteArray output=env->NewByteArray(static_cast<jsize>(wire.size()));
    if (output) env->SetByteArrayRegion(output,0,static_cast<jsize>(wire.size()),reinterpret_cast<const jbyte*>(wire.data()));
    r1diag::wipe(wire); r1diag::wipe(result.body);
    return output;
}
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_is_xyz_mpv_archive_R1RetainedReadOnlyInstrumentation_nativeReadMarker(JNIEnv* env,jobject,
        jlong root,jstring directory,jlong index,jstring storage,jstring path,jstring player,jstring runtime,jlongArray ids,jlong deadline) {
    return invoke(env,root,directory,index,storage,path,player,runtime,ids,deadline,true);
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_is_xyz_mpv_archive_R1RetainedReadOnlyInstrumentation_nativeStatTemp(JNIEnv* env,jobject,
        jlong root,jstring directory,jlong index,jstring storage,jstring path,jstring player,jstring runtime,jlongArray ids,jlong deadline) {
    return invoke(env,root,directory,index,storage,path,player,runtime,ids,deadline,false);
}
#endif
