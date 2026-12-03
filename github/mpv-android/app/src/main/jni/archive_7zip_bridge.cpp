#include "archive_7zip_bridge.h"

#include "archive_transaction.h"

#include "third_party/7zip/CPP/7zip/Archive/IArchive.h"
#include "third_party/7zip/CPP/7zip/Archive/Common/MultiStream.h"
#include "third_party/7zip/CPP/7zip/IPassword.h"
#include "third_party/7zip/CPP/7zip/PropID.h"
#include "third_party/7zip/CPP/Common/MyCom.h"
#include "third_party/7zip/CPP/Common/UTFConvert.h"
#include "third_party/7zip/CPP/Windows/PropVariant.h"
#include "third_party/7zip/C/7zCrc.h"

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstring>
#include <limits>
#include <map>
#include <memory>
#include <mutex>
#include <set>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

extern "C" {
HRESULT CreateArchiver(const GUID *clsid, const GUID *iid, void **out_object);
HRESULT GetNumberOfFormats(UInt32 *num_formats);
HRESULT GetHandlerProperty2(UInt32 format_index, PROPID property_id, PROPVARIANT *value);
}

namespace archive {

const char kArchive7zipUpstreamRevision[] = "f9d78aff31a5f2521ae7ddbdc97c4a8855808959";

namespace {

const int kSeekSet = 0;
const int kSeekCurrent = 1;
const int kSeekEnd = 2;
const uint32_t kMaxEntryCount = 20000;
const uint64_t kMaxEntryUnpackedBytes = 512ULL * 1024ULL * 1024ULL * 1024ULL;
const uint64_t kMaxTotalUnpackedBytes = 1024ULL * 1024ULL * 1024ULL * 1024ULL;
const uint64_t kMaxExpansionRatio = 1000;

std::mutex g_operation_mutex;
std::unordered_map<uint64_t, std::shared_ptr<ArchiveCancellationToken>> g_operations;
std::unordered_set<uint64_t> g_pending_cancellations;
std::atomic<uint64_t> g_progress(0);
std::atomic<uint64_t> g_total(0);
std::once_flag g_crc_table_once;

void ensure_7zip_crc_table() {
    // 静态库可能丢弃仅含静态初始化器的 CRC.cpp，必须显式初始化校验表。
    std::call_once(g_crc_table_once, []() { CrcGenerateTable(); });
}

bool is_safe_segment(const std::string &segment) {
    if (segment.empty() || segment == "." || segment == "..") return false;
    return segment.find(':') == std::string::npos &&
        segment.find('\\') == std::string::npos &&
        segment.find('\0') == std::string::npos;
}

bool is_all_digits(const std::string &value) {
    if (value.empty()) return false;
    for (std::string::const_iterator it = value.begin(); it != value.end(); ++it) {
        if (*it < '0' || *it > '9') return false;
    }
    return true;
}

std::string lower_ascii(std::string value) {
    for (std::string::iterator it = value.begin(); it != value.end(); ++it) {
        *it = static_cast<char>(std::tolower(static_cast<unsigned char>(*it)));
    }
    return value;
}

std::string file_name_of(const std::string &path) {
    const std::string::size_type slash = path.find_last_of('/');
    return slash == std::string::npos ? path : path.substr(slash + 1);
}

bool is_trusted_volume_stat(const ArchiveRemoteStat &stat) {
    if (!stat.exists || stat.is_directory || stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
            !stat.identity_available || stat.index_number == 0 ||
            stat.size > static_cast<uint64_t>(std::numeric_limits<int64_t>::max()) ||
            stat.mtime_ticks_since_1601 > static_cast<uint64_t>(std::numeric_limits<int64_t>::max()) ||
            stat.change_time_ticks_since_1601 > static_cast<uint64_t>(std::numeric_limits<int64_t>::max()) ||
            stat.storage_identity.size() != 64 ||
            (!stat.mtime_available && stat.mtime_ticks_since_1601 != 0) ||
            (!stat.change_time_available && stat.change_time_ticks_since_1601 != 0)) return false;
    return stat.storage_identity.find_first_not_of("0123456789abcdef") == std::string::npos;
}

bool same_volume_stat(const ArchiveRemoteStat &left, const ArchiveRemoteStat &right) {
    return is_trusted_volume_stat(left) && is_trusted_volume_stat(right) &&
        left.type == right.type && left.size == right.size &&
        left.index_number == right.index_number &&
        left.storage_identity == right.storage_identity &&
        left.mtime_available == right.mtime_available &&
        (!left.mtime_available || left.mtime_ticks_since_1601 == right.mtime_ticks_since_1601) &&
        left.change_time_available == right.change_time_available &&
        (!left.change_time_available ||
            left.change_time_ticks_since_1601 == right.change_time_ticks_since_1601);
}

std::string archive_format_for_path(const std::string &path) {
    const std::string name = lower_ascii(file_name_of(path));
    if (name.size() >= 4 && name.substr(name.size() - 4) == ".zip") return "zip";
    const std::string::size_type zip_pos = name.rfind(".z");
    if (zip_pos != std::string::npos && is_all_digits(name.substr(zip_pos + 2))) return "zip";
    if (name.size() >= 3 && name.substr(name.size() - 3) == ".7z") return "7z";
    const std::string::size_type seven_pos = name.rfind(".7z.");
    if (seven_pos != std::string::npos && is_all_digits(name.substr(seven_pos + 4))) return "7z";
    if (name.size() >= 4 && name.substr(name.size() - 4) == ".rar") return "rar";
    const std::string::size_type part_pos = name.rfind(".part");
    if (part_pos != std::string::npos && name.size() > part_pos + 9 &&
            is_all_digits(name.substr(part_pos + 5, name.size() - part_pos - 9)) &&
            name.substr(name.size() - 4) == ".rar") return "rar";
    const std::string::size_type old_rar_pos = name.rfind(".r");
    if (old_rar_pos != std::string::npos &&
            is_all_digits(name.substr(old_rar_pos + 2)) &&
            name.size() - old_rar_pos - 2 == 2) return "rar";
    return std::string();
}

bool valid_volume_request(
        const std::string &source_path,
        const std::vector<std::string> &volume_paths) {
    if (volume_paths.empty() ||
            !ArchiveVolumeResolver::is_safe_relative_path(source_path)) return false;
    const std::string format = archive_format_for_path(source_path);
    if (format.empty()) return false;
    ArchiveVolumeResolver resolver(source_path);
    std::set<std::string> seen;
    for (std::vector<std::string>::const_iterator it = volume_paths.begin();
            it != volume_paths.end(); ++it) {
        std::string resolved;
        if (!ArchiveVolumeResolver::is_safe_relative_path(*it) ||
                archive_format_for_path(*it) != format ||
                resolver.resolve(file_name_of(*it), &resolved) != ARCHIVE_EXTRACT_OK ||
                resolved != *it || !seen.insert(*it).second) return false;
    }
    return seen.find(source_path) != seen.end();
}

bool is_raw_7zip_path(const std::string &path) {
    const std::string name = lower_ascii(file_name_of(path));
    const std::string::size_type marker = name.rfind(".7z.");
    return marker != std::string::npos && is_all_digits(name.substr(marker + 4));
}

bool valid_raw_7zip_volumes(
        const std::string &source_path, const std::vector<std::string> &paths) {
    if (paths.empty() || paths.front() != source_path) return false;
    const std::string source_name = file_name_of(source_path);
    const std::string::size_type source_marker = lower_ascii(source_name).rfind(".7z.");
    if (source_marker == std::string::npos || source_marker == 0) return false;
    const std::string base = source_name.substr(0, source_marker);
    uint64_t expected = 1;
    for (const std::string &path : paths) {
        const std::string name = file_name_of(path);
        const std::string::size_type marker = lower_ascii(name).rfind(".7z.");
        if (marker == std::string::npos || name.substr(0, marker) != base) return false;
        const std::string suffix = name.substr(marker + 4);
        if (!is_all_digits(suffix)) return false;
        uint64_t number = 0;
        for (const char digit : suffix) {
            const uint64_t value = static_cast<uint64_t>(digit - '0');
            if (number > (std::numeric_limits<uint64_t>::max() - value) / 10) return false;
            number = number * 10 + value;
        }
        if (number != expected || expected == std::numeric_limits<uint64_t>::max()) return false;
        ++expected;
    }
    return true;
}

std::string archive_manifest_format(const std::string &format) {
    if (format == "zip") return "ZIP";
    if (format == "7z") return "SEVEN_Z";
    if (format == "rar") return "RAR";
    return format;
}

bool is_safe_target_path(const std::string &path) {
    if (path.empty() || path.find('\\') != std::string::npos ||
            path.find('\0') != std::string::npos || path.find(':') != std::string::npos)
        return false;
    std::string normalized = path;
    while (!normalized.empty() && normalized.front() == '/') normalized.erase(normalized.begin());
    while (!normalized.empty() && normalized.back() == '/') normalized.pop_back();
    if (normalized.empty()) return false;
    std::string::size_type start = 0;
    while (start < normalized.size()) {
        const std::string::size_type slash = normalized.find('/', start);
        const std::string segment = normalized.substr(
            start, slash == std::string::npos ? std::string::npos : slash - start);
        if (!is_safe_segment(segment)) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return true;
}

std::string trim_path(const std::string &path) {
    std::string result = path;
    while (!result.empty() && result.front() == '/') result.erase(result.begin());
    while (!result.empty() && result.back() == '/') result.pop_back();
    return result;
}

bool path_is_within(const std::string &directory, const std::string &candidate) {
    const std::string base = trim_path(directory);
    const std::string path = trim_path(candidate);
    if (path.empty()) return false;
    return base.empty() || path == base ||
        (path.size() > base.size() && path.compare(0, base.size(), base) == 0 &&
         path[base.size()] == '/');
}

bool is_safe_archive_entry_path(const std::string &path) {
    if (path.empty() || path.front() == '/' || path.back() == '/' ||
            !is_safe_target_path(path)) return false;
    const std::string normalized = trim_path(path);
    size_t depth = 0;
    std::string::size_type start = 0;
    while (start < normalized.size()) {
        const std::string::size_type slash = normalized.find('/', start);
        ++depth;
        if (depth > 64) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return normalized.size() <= 1024;
}

bool valid_directory_stat(const ArchiveRemoteStat& stat) {
    return stat.exists && stat.is_directory && stat.type == ARCHIVE_REMOTE_DIRECTORY &&
        stat.identity_available && stat.index_number != 0 && stat.storage_identity.size() == 64 &&
        stat.storage_identity.find_first_not_of("0123456789abcdef") == std::string::npos;
}

bool valid_path_snapshot(const ArchivePathSnapshot& snapshot) {
    const ArchiveRemoteStat& stat = snapshot.stat;
    if (snapshot.presence == ARCHIVE_PATH_ABSENT) {
        return !stat.exists && !stat.is_directory && stat.type == ARCHIVE_REMOTE_OTHER &&
            !stat.identity_available && stat.index_number == 0 && stat.storage_identity.empty() &&
            stat.size == 0 && !stat.mtime_available && stat.mtime_ticks_since_1601 == 0 &&
            !stat.change_time_available && stat.change_time_ticks_since_1601 == 0;
    }
    return snapshot.presence == ARCHIVE_PATH_PRESENT &&
        (valid_directory_stat(stat) || is_trusted_volume_stat(stat));
}

void add_directory_prefixes(const std::string& path, std::set<std::string>* prefixes) {
    const std::string relative = trim_path(path);
    size_t slash = relative.find('/');
    while (slash != std::string::npos) {
        prefixes->insert(relative.substr(0, slash));
        slash = relative.find('/', slash + 1);
    }
    if (!relative.empty()) prefixes->insert(relative);
}

bool valid_extract_request(const ArchiveExtractRequest& request) {
    if (!valid_volume_request(request.source_path, request.volume_paths) ||
            request.volume_snapshots.size() != request.volume_paths.size() ||
            (!request.destination_directory.empty() && request.destination_directory != "/" &&
             !ArchiveVolumeResolver::is_safe_relative_path(request.destination_directory)) || request.root.path != "/" ||
            request.root.presence != ARCHIVE_PATH_PRESENT || !valid_directory_stat(request.root.stat) ||
            request.source_entries.size() > kMaxEntryCount || request.targets.size() > kMaxEntryCount) return false;
    for (size_t index = 0; index < request.volume_paths.size(); ++index) {
        if (request.volume_snapshots[index].path != request.volume_paths[index] ||
                !is_trusted_volume_stat(request.volume_snapshots[index].stat)) return false;
    }
    std::map<uint32_t, const ArchiveSourceEntrySnapshot*> sources;
    const std::string directory = trim_path(request.destination_directory);
    for (const ArchiveSourceEntrySnapshot& source : request.source_entries) {
        const std::string derived = directory.empty() ? source.metadata.path : directory + "/" + source.metadata.path;
        if (!is_safe_archive_entry_path(source.metadata.path) || source.relative_path != derived ||
                !sources.emplace(source.metadata.index, &source).second ||
                source.metadata.unpacked_size > kMaxEntryUnpackedBytes ||
                source.metadata.packed_size > static_cast<uint64_t>(std::numeric_limits<int64_t>::max())) return false;
    }
    std::map<std::string, const ArchivePathSnapshot*> parents;
    for (const ArchivePathSnapshot& parent : request.parents) {
        const std::string key = trim_path(parent.path);
        if (!ArchiveVolumeResolver::is_safe_relative_path(parent.path) || key.empty() || !valid_path_snapshot(parent) ||
                !parents.emplace(key, &parent).second ||
                (parent.presence == ARCHIVE_PATH_PRESENT &&
                 (!valid_directory_stat(parent.stat) || parent.stat.storage_identity != request.root.stat.storage_identity)))
            return false;
    }
    std::set<std::string> required_parents;
    add_directory_prefixes(request.destination_directory, &required_parents);
    std::map<uint32_t, const ArchiveTargetSnapshot*> targets;
    std::set<std::string> output_paths;
    std::set<std::string> output_files;
    for (const ArchiveTargetSnapshot& target : request.targets) {
        const auto source = sources.find(target.native_index);
        if (source == sources.end() || !targets.emplace(target.native_index, &target).second ||
                !ArchiveVolumeResolver::is_safe_relative_path(target.output_path) ||
                !output_paths.insert(trim_path(target.output_path)).second ||
                !path_is_within(request.destination_directory, target.output_path) ||
                target.expected.path != target.output_path || !valid_path_snapshot(target.expected) ||
                (target.expected.presence == ARCHIVE_PATH_PRESENT &&
                 target.expected.stat.storage_identity != request.root.stat.storage_identity)) return false;
        const bool is_directory = source->second->metadata.is_directory;
        if (target.conflict_mode == 0) {
            if (target.expected.presence == ARCHIVE_PATH_PRESENT &&
                    (!is_directory || !valid_directory_stat(target.expected.stat))) return false;
        } else if (target.conflict_mode == 1) {
            if (is_directory || target.output_path != source->second->relative_path ||
                    target.expected.presence != ARCHIVE_PATH_PRESENT ||
                    !is_trusted_volume_stat(target.expected.stat)) return false;
        } else return false;
        const std::string path = trim_path(target.output_path);
        if (!is_directory) output_files.insert(path);
        add_directory_prefixes(is_directory ? path :
            path.find_last_of('/') == std::string::npos ? "" : path.substr(0, path.find_last_of('/')), &required_parents);
        const auto parent = parents.find(path);
        if (parent != parents.end()) {
            const ArchivePathSnapshot& same_path = *parent->second;
            if (same_path.presence != target.expected.presence ||
                    (same_path.presence == ARCHIVE_PATH_PRESENT &&
                     (same_path.stat.type != target.expected.stat.type ||
                      same_path.stat.index_number != target.expected.stat.index_number ||
                      same_path.stat.storage_identity != target.expected.stat.storage_identity))) return false;
        }
    }
    for (const std::string& path : output_paths) {
        size_t slash = path.find('/');
        while (slash != std::string::npos) {
            if (output_files.count(path.substr(0, slash)) != 0) return false;
            slash = path.find('/', slash + 1);
        }
    }
    for (const std::string& parent : required_parents) if (parents.count(parent) == 0) return false;
    return true;
}

int validate_targets(ArchiveRemoteFileOps& ops, const ArchiveExtractRequest& request) {
    for (const ArchiveTargetSnapshot& target : request.targets) {
        ArchiveRemoteStat actual;
        const ArchiveRemoteStatus status = ops.stat(target.output_path, &actual);
        if (target.expected.presence == ARCHIVE_PATH_ABSENT) {
            if (status.ok()) return ARCHIVE_REMOTE_REMOTE_CHANGED;
            if (status.code != ARCHIVE_REMOTE_NOT_FOUND) return status.code;
        } else {
            if (!status.ok()) return status.code == ARCHIVE_REMOTE_NOT_FOUND ? ARCHIVE_REMOTE_REMOTE_CHANGED : status.code;
            const ArchiveRemoteStat& expected = target.expected.stat;
            const bool matches = expected.type == ARCHIVE_REMOTE_DIRECTORY
                ? valid_directory_stat(actual) && actual.index_number == expected.index_number &&
                    actual.storage_identity == expected.storage_identity
                : same_volume_stat(actual, expected);
            if (!matches) return ARCHIVE_REMOTE_REMOTE_CHANGED;
        }
    }
    return ARCHIVE_EXTRACT_OK;
}

bool utf16_to_utf8(const wchar_t *value, size_t count, std::string *out) {
    if (!out) return false;
    out->clear();
    for (size_t index = 0; index < count; ++index) {
        uint32_t code = static_cast<uint32_t>(value[index]);
        if (code >= 0xD800 && code <= 0xDBFF && index + 1 < count) {
            const uint32_t low = static_cast<uint32_t>(value[index + 1]);
            if (low >= 0xDC00 && low <= 0xDFFF) {
                code = 0x10000 + ((code - 0xD800) << 10) + (low - 0xDC00);
                ++index;
            }
        }
        if (code <= 0x7F) {
            out->push_back(static_cast<char>(code));
        } else if (code <= 0x7FF) {
            out->push_back(static_cast<char>(0xC0 | (code >> 6)));
            out->push_back(static_cast<char>(0x80 | (code & 0x3F)));
        } else if (code <= 0xFFFF) {
            out->push_back(static_cast<char>(0xE0 | (code >> 12)));
            out->push_back(static_cast<char>(0x80 | ((code >> 6) & 0x3F)));
            out->push_back(static_cast<char>(0x80 | (code & 0x3F)));
        } else if (code <= 0x10FFFF) {
            out->push_back(static_cast<char>(0xF0 | (code >> 18)));
            out->push_back(static_cast<char>(0x80 | ((code >> 12) & 0x3F)));
            out->push_back(static_cast<char>(0x80 | ((code >> 6) & 0x3F)));
            out->push_back(static_cast<char>(0x80 | (code & 0x3F)));
        } else {
            return false;
        }
    }
    return true;
}

std::vector<wchar_t> make_password(const ArchivePassword *password) {
    std::vector<wchar_t> result;
    if (!password || !password->is_present()) return result;
    result.resize(password->size());
    const uint16_t *source = password->data();
    for (size_t index = 0; index < result.size(); ++index)
        result[index] = static_cast<wchar_t>(source[index]);
    return result;
}

HRESULT hresult_from_remote(int code) {
    if (code == ARCHIVE_REMOTE_OK) return S_OK;
    if (code == ARCHIVE_REMOTE_CANCELED) return E_ABORT;
    if (code == ARCHIVE_REMOTE_PROTOCOL) return E_INVALIDARG;
    return E_FAIL;
}

int operation_result_code(int code) {
    return code == ARCHIVE_REMOTE_OK ? ARCHIVE_EXTRACT_OK : code;
}

bool prop_u64(const PROPVARIANT &value, uint64_t *result) {
    if (!result) return false;
    switch (value.vt) {
        case VT_UI8: *result = value.uhVal.QuadPart; return true;
        case VT_UI4: *result = value.ulVal; return true;
        case VT_I8:
            if (value.hVal.QuadPart < 0) return false;
            *result = static_cast<uint64_t>(value.hVal.QuadPart); return true;
        case VT_I4:
            if (value.lVal < 0) return false;
            *result = static_cast<uint64_t>(value.lVal); return true;
        default: return false;
    }
}

bool prop_bool(const PROPVARIANT &value, bool *result) {
    if (!result) return false;
    if (value.vt != VT_BOOL) return false;
    *result = value.boolVal != VARIANT_FALSE;
    return true;
}

bool prop_is_nonempty(const PROPVARIANT &value) {
    switch (value.vt) {
        case VT_BOOL: return value.boolVal != VARIANT_FALSE;
        case VT_UI1: return value.bVal != 0;
        case VT_UI2: return value.uiVal != 0;
        case VT_UI4: return value.ulVal != 0;
        case VT_UI8: return value.uhVal.QuadPart != 0;
        case VT_I1: return value.cVal != 0;
        case VT_I2: return value.iVal != 0;
        case VT_I4: return value.lVal != 0;
        case VT_I8: return value.hVal.QuadPart != 0;
        case VT_BSTR: return value.bstrVal && SysStringLen(value.bstrVal) != 0;
        default: return false;
    }
}

bool prop_string(const PROPVARIANT &value, std::string *result) {
    if (!result || value.vt != VT_BSTR || !value.bstrVal) return false;
    return utf16_to_utf8(value.bstrVal, SysStringLen(value.bstrVal), result);
}

bool prop_guid(const PROPVARIANT &value, GUID *result) {
    if (!result || value.vt != VT_BSTR || !value.bstrVal ||
            SysStringByteLen(value.bstrVal) != sizeof(GUID)) return false;
    memcpy(result, value.bstrVal, sizeof(GUID));
    return true;
}

void clear_prop(PROPVARIANT *value) {
    if (value) NWindows::NCOM::PropVariant_Clear(value);
}

HRESULT password_to_bstr(const ArchivePassword *password, BSTR *result) {
    if (!result) return E_INVALIDARG;
    *result = nullptr;
    if (!password || !password->is_present()) return E_ABORT;
    std::vector<wchar_t> value = make_password(password);
    *result = SysAllocStringLen(value.empty() ? nullptr : value.data(),
                                static_cast<UINT>(value.size()));
    std::fill(value.begin(), value.end(), static_cast<wchar_t>(0));
    return *result ? S_OK : E_OUTOFMEMORY;
}

std::shared_ptr<ArchiveCancellationToken> register_operation(uint64_t token, bool reset_progress = true) {
    std::shared_ptr<ArchiveCancellationToken> operation(new ArchiveCancellationToken());
    std::lock_guard<std::mutex> lock(g_operation_mutex);
    if (g_pending_cancellations.erase(token) != 0) operation->cancel();
    g_operations[token] = operation;
    if (reset_progress) {
        g_progress.store(0);
        g_total.store(0);
    }
    return operation;
}

void unregister_operation(uint64_t token) {
    std::lock_guard<std::mutex> lock(g_operation_mutex);
    g_operations.erase(token);
    if (g_operations.empty()) {
        g_progress.store(0);
        g_total.store(0);
    }
}

struct ArchiveInputError {
    ArchiveInputError() : code(ARCHIVE_REMOTE_OK) {}
    std::atomic<int> code;

    void record(int failure) {
        if (failure == ARCHIVE_REMOTE_OK) return;
        int expected = ARCHIVE_REMOTE_OK;
        code.compare_exchange_strong(expected, failure);
    }
};

class ArchiveInputStreamCom;

Z7_CLASS_IMP_COM_2(
    ArchiveInputStreamCom,
    IInStream,
    IStreamGetSize
)
    Archive7zipInputStream input_;
    bool opened_;
    std::shared_ptr<ArchiveInputError> error_;
public:
    ArchiveInputStreamCom(ArchiveRemoteFileOps &ops, const std::string &path,
                          const ArchiveCancellationToken *cancellation,
                          const std::shared_ptr<ArchiveInputError> &error = nullptr)
        : input_(ops, path, cancellation), opened_(false), error_(error) {}

    ArchiveRemoteStatus open() {
        if (opened_) return ArchiveRemoteStatus();
        const ArchiveRemoteStatus status = input_.open();
        opened_ = status.ok();
        return status;
    }

    ArchiveRemoteStatus stat_open_handle(ArchiveRemoteStat *stat) const {
        return input_.stat_open_handle(stat);
    }

    HRESULT Read(void *data, UInt32 size, UInt32 *processedSize) throw() override;
};

Z7_COM7F_IMF(ArchiveInputStreamCom::Read(void *data, UInt32 size, UInt32 *processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    if (!opened_) return E_FAIL;
    ArchiveReadResult result = input_.read(static_cast<uint8_t *>(data), size);
    if (!result.status.ok()) {
        if (error_) {
            error_->record(result.status.code);
            // 输入流失败后仍向 SDK 报告本次实际写入的有限字节数，原码由首错状态保留。
            if (result.bytes_read <= size) *processedSize = static_cast<UInt32>(result.bytes_read);
        }
        return hresult_from_remote(result.status.code);
    }
    *processedSize = static_cast<UInt32>(result.bytes_read);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveInputStreamCom::Seek(Int64 offset, UInt32 seekOrigin, UInt64 *newPosition))
{
    const int origin = seekOrigin <= static_cast<UInt32>(kSeekEnd)
        ? static_cast<int>(seekOrigin) : -1;
    uint64_t position = 0;
    const int code = input_.seek(offset, origin, &position);
    if (error_) error_->record(code);
    if (code == ARCHIVE_REMOTE_OK && newPosition) *newPosition = position;
    return hresult_from_remote(code);
}

Z7_COM7F_IMF(ArchiveInputStreamCom::GetSize(UInt64 *size))
{
    if (!size) return E_INVALIDARG;
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus status = input_.stat_open_handle(&stat);
    if (!status.ok()) {
        if (error_) error_->record(status.code);
        return hresult_from_remote(status.code);
    }
    if (!stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE) {
        if (error_) error_->record(ARCHIVE_REMOTE_PROTOCOL);
        return E_FAIL;
    }
    *size = stat.size;
    return S_OK;
}

class ArchiveRawInputStreamCom;

Z7_CLASS_IMP_COM_2(
    ArchiveRawInputStreamCom,
    IInStream,
    IStreamGetSize
)
    CMyComPtr<IInStream> combined_;
    std::vector<CMyComPtr<IInStream>> held_streams_;
    std::vector<ArchiveInputStreamCom*> stream_objects_;
    std::vector<ArchiveRemoteStat> initial_stats_;
    std::shared_ptr<ArchiveInputError> error_;
    const ArchiveCancellationToken *cancellation_;
    const int changed_code_;
    uint64_t total_;
    uint64_t position_;

    int state_code() const {
        if (cancellation_ && cancellation_->is_canceled()) error_->record(ARCHIVE_REMOTE_CANCELED);
        return error_->code.load();
    }

    int validate_held_objects() const {
        int code = state_code();
        if (code != ARCHIVE_REMOTE_OK) return code;
        for (size_t index = 0; index < stream_objects_.size(); ++index) {
            ArchiveRemoteStat actual;
            const ArchiveRemoteStatus status = stream_objects_[index]->stat_open_handle(&actual);
            if (!status.ok()) error_->record(status.code);
            else if (!same_volume_stat(actual, initial_stats_[index])) error_->record(changed_code_);
            code = state_code();
            if (code != ARCHIVE_REMOTE_OK) return code;
        }
        return ARCHIVE_REMOTE_OK;
    }

public:
    ArchiveRawInputStreamCom(
            const std::vector<CMyComPtr<IInStream>> &streams,
            const std::vector<ArchiveInputStreamCom*> &objects,
            const std::vector<ArchiveRemoteStat> &stats,
            const std::shared_ptr<ArchiveInputError> &error,
            const ArchiveCancellationToken *cancellation, bool extracting)
        : combined_(), held_streams_(streams), stream_objects_(objects),
          initial_stats_(stats), error_(error), cancellation_(cancellation),
          changed_code_(extracting ? ARCHIVE_REMOTE_REMOTE_CHANGED : ARCHIVE_REMOTE_PROTOCOL),
          total_(0), position_(0) {}

    int initialize() {
        const int code = state_code();
        if (code != ARCHIVE_REMOTE_OK) return code;
        CMultiStream *combined = new CMultiStream;
        combined_ = static_cast<IInStream *>(combined);
        const uint64_t maximum = static_cast<uint64_t>(std::numeric_limits<int64_t>::max());
        for (size_t index = 0; index < initial_stats_.size(); ++index) {
            const uint64_t size = initial_stats_[index].size;
            if (size > maximum - total_) return ARCHIVE_REMOTE_TOO_LARGE;
            total_ += size;
            // 零长度卷仍保留句柄和快照，不进入 SDK 的二分区间。
            if (size == 0) continue;
            CMultiStream::CSubStreamInfo part;
            part.Stream = held_streams_[index];
            part.Size = size;
            combined->Streams.Add(part);
        }
        if (total_ == 0) return ARCHIVE_EXTRACT_INVALID_REQUEST;
        return combined->Init() == S_OK ? ARCHIVE_REMOTE_OK : ARCHIVE_REMOTE_PROTOCOL;
    }

    HRESULT Read(void *data, UInt32 size, UInt32 *processedSize) throw() override;
};

Z7_COM7F_IMF(ArchiveRawInputStreamCom::Read(void *data, UInt32 size, UInt32 *processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    const int code = state_code();
    if (code != ARCHIVE_REMOTE_OK) return hresult_from_remote(code);
    if (size == 0 || position_ >= total_) return S_OK;
    UInt32 processed = 0;
    const HRESULT status = combined_->Read(data, size, &processed);
    if (processed > size || processed > total_ - position_) {
        error_->record(ARCHIVE_REMOTE_PROTOCOL);
        return hresult_from_remote(error_->code.load());
    }
    position_ += processed;
    *processedSize = processed;
    if (status != S_OK || processed == 0) error_->record(ARCHIVE_REMOTE_PROTOCOL);
    // 子流错误保存原码；失败后的逻辑流终止，不再使用可能部分推进的 SDK 状态。
    const int failure = state_code();
    return failure == ARCHIVE_REMOTE_OK ? status : hresult_from_remote(failure);
}

Z7_COM7F_IMF(ArchiveRawInputStreamCom::Seek(Int64 offset, UInt32 seekOrigin, UInt64 *newPosition))
{
    int code = state_code();
    if (code != ARCHIVE_REMOTE_OK) return hresult_from_remote(code);
    uint64_t base = 0;
    if (seekOrigin == static_cast<UInt32>(kSeekCurrent)) base = position_;
    else if (seekOrigin == static_cast<UInt32>(kSeekEnd)) {
        code = validate_held_objects();
        if (code != ARCHIVE_REMOTE_OK) return hresult_from_remote(code);
        base = total_;
    } else if (seekOrigin != static_cast<UInt32>(kSeekSet)) return E_INVALIDARG;
    uint64_t target = 0;
    const uint64_t maximum = static_cast<uint64_t>(std::numeric_limits<int64_t>::max());
    if (offset >= 0) {
        const uint64_t positive = static_cast<uint64_t>(offset);
        if (positive > maximum - base) return E_INVALIDARG;
        target = base + positive;
    } else {
        if (offset == std::numeric_limits<int64_t>::min()) return E_INVALIDARG;
        const uint64_t negative = static_cast<uint64_t>(-offset);
        if (negative > base) return E_INVALIDARG;
        target = base - negative;
    }
    // SDK 的 CUR/END 加法没有溢出检查，仅向它提交已验证的绝对位置。
    const HRESULT status = combined_->Seek(static_cast<Int64>(target), kSeekSet, nullptr);
    if (status != S_OK) {
        error_->record(ARCHIVE_REMOTE_PROTOCOL);
        return hresult_from_remote(error_->code.load());
    }
    position_ = target;
    if (newPosition) *newPosition = target;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveRawInputStreamCom::GetSize(UInt64 *size))
{
    if (!size) return E_INVALIDARG;
    const int code = validate_held_objects();
    if (code != ARCHIVE_REMOTE_OK) return hresult_from_remote(code);
    *size = total_;
    return S_OK;
}

class ArchiveOpenCallback;

Z7_CLASS_IMP_COM_3(
    ArchiveOpenCallback,
    IArchiveOpenCallback,
    IArchiveOpenVolumeCallback,
    ICryptoGetTextPassword
)
    ArchiveRemoteFileOps &ops_;
    ArchiveVolumeResolver resolver_;
    const ArchivePassword *password_;
    const ArchiveCancellationToken *cancellation_;
    const bool publish_progress_;
    std::vector<std::string> allowed_paths_;
    std::map<std::string, size_t> path_positions_;
    std::vector<CMyComPtr<IInStream>> held_streams_;
    std::vector<ArchiveInputStreamCom*> stream_objects_;
    std::vector<ArchiveRemoteStat> initial_stats_;
    std::shared_ptr<ArchiveInputError> input_error_;
    CMyComPtr<IInStream> logical_stream_;
    int initial_open_code_;
    int volume_error_code_;
    bool password_requested_;
    const std::vector<ArchiveVolumeSnapshot>* expected_volumes_;
    std::string source_name_;
    ArchiveRemoteStatus open_volume(const std::string &path);
public:
    ArchiveOpenCallback(
            ArchiveRemoteFileOps &ops,
            const std::string &source_path,
            const std::vector<std::string> &volume_paths,
            const ArchivePassword *password,
            const ArchiveCancellationToken *cancellation,
            const std::vector<ArchiveVolumeSnapshot>* expected_volumes = nullptr,
            bool publish_progress = true)
        : ops_(ops), resolver_(source_path), password_(password),
          cancellation_(cancellation), publish_progress_(publish_progress),
          allowed_paths_(volume_paths), path_positions_(),
          held_streams_(), stream_objects_(), initial_stats_(),
          input_error_(new ArchiveInputError),
          logical_stream_(), initial_open_code_(ARCHIVE_REMOTE_OK),
          volume_error_code_(ARCHIVE_REMOTE_OK), password_requested_(false), expected_volumes_(expected_volumes),
          source_name_(file_name_of(source_path)) {
        const bool raw_7zip = is_raw_7zip_path(source_path);
        if (raw_7zip && !valid_raw_7zip_volumes(source_path, volume_paths)) {
            initial_open_code_ = ARCHIVE_EXTRACT_INVALID_REQUEST;
            return;
        }
        initial_open_code_ = open_volume(source_path).code;
        if (initial_open_code_ != ARCHIVE_REMOTE_OK) return;
        for (std::vector<std::string>::const_iterator it = allowed_paths_.begin();
                it != allowed_paths_.end(); ++it) {
            if (*it == source_path) continue;
            const ArchiveRemoteStatus status = open_volume(*it);
            if (!status.ok()) {
                volume_error_code_ = status.code == ARCHIVE_REMOTE_NOT_FOUND
                    ? ARCHIVE_EXTRACT_MISSING_VOLUME : status.code;
                return;
            }
        }
        if (raw_7zip) {
            ArchiveRawInputStreamCom *stream = new ArchiveRawInputStreamCom(
                held_streams_, stream_objects_, initial_stats_, input_error_, cancellation_, expected_volumes_ != nullptr);
            logical_stream_ = static_cast<IInStream *>(stream);
            initial_open_code_ = stream->initialize();
        }
    }

    IInStream *initial_stream() const {
        if (logical_stream_) return logical_stream_.Interface();
        return held_streams_.empty() ? nullptr : held_streams_.front().Interface();
    }
    int initial_open_code() const { return initial_open_code_; }
    int volume_error_code() const {
        const int input_code = input_error_ ? input_error_->code.load() : static_cast<int>(ARCHIVE_REMOTE_OK);
        return input_code != ARCHIVE_REMOTE_OK ? input_code : volume_error_code_;
    }
    bool password_requested() const { return password_requested_; }
    int finalize_snapshots(std::vector<ArchiveVolumeSnapshot> *snapshots) const;
};

ArchiveRemoteStatus ArchiveOpenCallback::open_volume(const std::string &path) {
    ArchiveInputStreamCom *stream = new ArchiveInputStreamCom(ops_, path, cancellation_, input_error_);
    const ArchiveRemoteStatus open_status = stream->open();
    if (!open_status.ok()) {
        delete stream;
        return open_status;
    }
    ArchiveRemoteStat handle_stat;
    ArchiveRemoteStat path_stat;
    const ArchiveRemoteStatus handle_status = stream->stat_open_handle(&handle_stat);
    const ArchiveRemoteStatus path_status = ops_.stat(path, &path_stat);
    if (!handle_status.ok() || !path_status.ok()) {
        delete stream;
        if (!handle_status.ok()) return handle_status;
        return expected_volumes_ && path_status.code == ARCHIVE_REMOTE_NOT_FOUND
            ? ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED) : path_status;
    }
    if (expected_volumes_) {
        const auto expected = std::find_if(expected_volumes_->begin(), expected_volumes_->end(),
            [&path](const ArchiveVolumeSnapshot& volume) { return volume.path == path; });
        if (expected == expected_volumes_->end() ||
                !same_volume_stat(handle_stat, expected->stat) || !same_volume_stat(path_stat, expected->stat)) {
            delete stream;
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
        }
    }
    if (!same_volume_stat(handle_stat, path_stat)) {
        delete stream;
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    }
    CMyComPtr<IInStream> holder;
    holder = static_cast<IInStream *>(stream);
    path_positions_[path] = held_streams_.size();
    held_streams_.push_back(holder);
    stream_objects_.push_back(stream);
    initial_stats_.push_back(handle_stat);
    return ArchiveRemoteStatus();
}

int ArchiveOpenCallback::finalize_snapshots(std::vector<ArchiveVolumeSnapshot> *snapshots) const {
    if (input_error_ && input_error_->code.load() != ARCHIVE_REMOTE_OK) return input_error_->code.load();
    if (!snapshots || volume_error_code_ != ARCHIVE_REMOTE_OK ||
            path_positions_.size() != allowed_paths_.size()) return ARCHIVE_REMOTE_PROTOCOL;
    for (std::vector<std::string>::const_iterator path = allowed_paths_.begin();
            path != allowed_paths_.end(); ++path) {
        const std::map<std::string, size_t>::const_iterator held = path_positions_.find(*path);
        if (held == path_positions_.end()) return ARCHIVE_REMOTE_PROTOCOL;
        const size_t index = held->second;
        ArchiveRemoteStat handle_stat;
        ArchiveRemoteStat path_stat;
        const ArchiveRemoteStatus handle_status = stream_objects_[index]->stat_open_handle(&handle_stat);
        const ArchiveRemoteStatus path_status = ops_.stat(*path, &path_stat);
        if (!handle_status.ok()) return handle_status.code;
        if (!path_status.ok()) return expected_volumes_ && path_status.code == ARCHIVE_REMOTE_NOT_FOUND
            ? ARCHIVE_REMOTE_REMOTE_CHANGED : path_status.code;
        if (!same_volume_stat(initial_stats_[index], handle_stat) ||
                !same_volume_stat(handle_stat, path_stat)) return expected_volumes_
                    ? ARCHIVE_REMOTE_REMOTE_CHANGED : ARCHIVE_REMOTE_PROTOCOL;
        if (expected_volumes_) {
            const auto expected = std::find_if(expected_volumes_->begin(), expected_volumes_->end(),
                [&path](const ArchiveVolumeSnapshot& volume) { return volume.path == *path; });
            if (expected == expected_volumes_->end() || !same_volume_stat(handle_stat, expected->stat))
                return ARCHIVE_REMOTE_REMOTE_CHANGED;
        }
        ArchiveVolumeSnapshot snapshot;
        snapshot.path = *path;
        snapshot.stat = handle_stat;
        snapshots->push_back(snapshot);
    }
    return ARCHIVE_REMOTE_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::SetTotal(const UInt64 *files, const UInt64 *bytes))
{
    (void)files;
    if (publish_progress_ && bytes) g_total.store(*bytes);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::SetCompleted(const UInt64 *files, const UInt64 *bytes))
{
    (void)files;
    if (publish_progress_ && bytes) g_progress.store(*bytes);
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::GetProperty(PROPID propID, PROPVARIANT *value))
{
    if (!value) return E_INVALIDARG;
    clear_prop(value);
    if (propID != kpidName) return S_OK;
    // SDK 的 ReadVols/ParseArcName 依赖该名称定位多卷 ZIP 的其它卷，
    // 必须返回与 initial_stream 真实来源一致的 basename。
    UString name;
    if (!Convert_UTF8_Buf_To_Unicode(source_name_.data(), source_name_.size(), name))
        return E_INVALIDARG;
    BSTR result = SysAllocStringLen(name.Ptr(), name.Len());
    if (!result) return E_OUTOFMEMORY;
    value->bstrVal = result;
    value->vt = VT_BSTR;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::GetStream(const wchar_t *name, IInStream **inStream))
{
    if (!name || !inStream) {
        if (volume_error_code_ == ARCHIVE_REMOTE_OK)
            volume_error_code_ = ARCHIVE_EXTRACT_INVALID_VOLUME_NAME;
        return E_INVALIDARG;
    }
    *inStream = nullptr;
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    std::string basename;
    if (!utf16_to_utf8(name, wcslen(name), &basename)) {
        if (volume_error_code_ == ARCHIVE_REMOTE_OK)
            volume_error_code_ = ARCHIVE_EXTRACT_INVALID_VOLUME_NAME;
        return E_INVALIDARG;
    }
    std::string resolved;
    const int resolve_code = resolver_.resolve(basename, &resolved);
    if (resolve_code != ARCHIVE_EXTRACT_OK) {
        if (volume_error_code_ == ARCHIVE_REMOTE_OK) volume_error_code_ = resolve_code;
        return hresult_from_remote(ARCHIVE_REMOTE_PROTOCOL);
    }
    const std::map<std::string, size_t>::const_iterator held = path_positions_.find(resolved);
    if (held != path_positions_.end()) {
        *inStream = held_streams_[held->second].Interface();
        (*inStream)->AddRef();
        return S_OK;
    }
    if (volume_error_code_ == ARCHIVE_REMOTE_OK)
        volume_error_code_ = ARCHIVE_EXTRACT_INVALID_VOLUME_NAME;
    return hresult_from_remote(ARCHIVE_REMOTE_PROTOCOL);
}

Z7_COM7F_IMF(ArchiveOpenCallback::CryptoGetTextPassword(BSTR *password))
{
    if (!password) return E_INVALIDARG;
    password_requested_ = true;
    return password_to_bstr(password_, password);
}

struct OpenArchiveContext {
    OpenArchiveContext() : archive(), callback_interface(), callback(nullptr), code(ARCHIVE_EXTRACT_OK) {}
    CMyComPtr<IInArchive> archive;
    CMyComPtr<IArchiveOpenCallback> callback_interface;
    ArchiveOpenCallback *callback;
    int code;
};

int open_context_code(const OpenArchiveContext &context) {
    if (context.callback && context.callback->volume_error_code() != ARCHIVE_REMOTE_OK)
        return context.callback->volume_error_code();
    return context.code;
}

bool handler_name_matches(const std::string &name, const std::string &format) {
    const std::string lowered = lower_ascii(name);
    if (lowered == format) return true;
    // SDK 为 RAR3 与 RAR5 注册不同 handler 名（"Rar"/"Rar5"）；.rar 输入两者都可能。
    return format == "rar" && lowered == "rar5";
}

OpenArchiveContext open_archive(
        ArchiveRemoteFileOps &ops,
        const std::string &source_path,
        const std::vector<std::string> &volume_paths,
        const std::string &format,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation,
        const std::vector<ArchiveVolumeSnapshot>* expected_volumes = nullptr,
        bool publish_progress = true) {
    ensure_7zip_crc_table();
    OpenArchiveContext context;
    ArchiveOpenCallback *callback = new ArchiveOpenCallback(
        ops, source_path, volume_paths, password, cancellation, expected_volumes, publish_progress);
    context.callback_interface = static_cast<IArchiveOpenCallback *>(callback);
    context.callback = callback;
    if (callback->initial_open_code() != ARCHIVE_REMOTE_OK) {
        context.code = callback->initial_open_code();
        return context;
    }
    if (!callback->initial_stream()) {
        context.code = ARCHIVE_REMOTE_PROTOCOL;
        return context;
    }
    if (callback->volume_error_code() != ARCHIVE_REMOTE_OK) {
        context.code = callback->volume_error_code();
        return context;
    }
    UInt32 count = 0;
    if (GetNumberOfFormats(&count) != S_OK) {
        context.code = ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE;
        return context;
    }
    for (UInt32 index = 0; index < count; ++index) {
        PROPVARIANT name_prop = {};
        PROPVARIANT class_prop = {};
        std::string name;
        GUID class_id = {};
        const bool name_ok = GetHandlerProperty2(
            index, NArchive::NHandlerPropID::kName, &name_prop) == S_OK &&
            prop_string(name_prop, &name);
        const bool class_ok = GetHandlerProperty2(
            index, NArchive::NHandlerPropID::kClassID, &class_prop) == S_OK &&
            prop_guid(class_prop, &class_id);
        clear_prop(&name_prop);
        clear_prop(&class_prop);
        if (!name_ok || !class_ok || !handler_name_matches(name, format)) continue;
        void *object = nullptr;
        const HRESULT create_result = CreateArchiver(&class_id, &IID_IInArchive, &object);
        if (create_result != S_OK || !object) {
            context.code = ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE;
            return context;
        }
        context.archive.Attach(static_cast<IInArchive *>(object));
        // RAR 家族双 handler 枚举下禁止非头部签名的无界搜索：FindSignatureInStream
        // 对 null limit 会读全流到 EOF；合法 RAR3/RAR5 签名都在文件头，SFX 不在支持范围。
        const UInt64 rar_head_only_limit = 0;
        const UInt64 *search_limit = format == "rar" ? &rar_head_only_limit : nullptr;
        const HRESULT open_result = context.archive->Open(
            callback->initial_stream(), search_limit, callback);
        if (open_result == S_OK && callback->volume_error_code() == ARCHIVE_REMOTE_OK &&
                !(cancellation && cancellation->is_canceled())) {
            context.code = ARCHIVE_EXTRACT_OK;
            return context;
        }
        context.archive->Close();
        context.archive.Release();
        // 先保留输入/卷首错，再分类取消和密码，避免复位覆盖真正的失败原因。
        if (callback->volume_error_code() != ARCHIVE_REMOTE_OK) {
            context.code = callback->volume_error_code();
            return context;
        } else if (cancellation && cancellation->is_canceled()) {
            context.code = ARCHIVE_REMOTE_CANCELED;
            return context;
        } else if (callback->password_requested() && password && password->is_present()) {
            context.code = ARCHIVE_EXTRACT_WRONG_PASSWORD;
            return context;
        } else if (open_result == E_ABORT || callback->password_requested()) {
            context.code = ARCHIVE_EXTRACT_PASSWORD_REQUIRED;
            return context;
        }
        if (format != "rar" || open_result != S_FALSE) {
            context.code = ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT;
            return context;
        }
        // 纯格式不识别（如 RAR3 handler 遇 RAR5 输入）：RAR 家族继续尝试另一版本
        // handler；只在此分支复位，候选耗尽后返回 UNSUPPORTED_FORMAT。
        const HRESULT seek_result = callback->initial_stream()->Seek(0, kSeekSet, nullptr);
        if (seek_result != S_OK) {
            if (callback->volume_error_code() != ARCHIVE_REMOTE_OK) {
                context.code = callback->volume_error_code();
            } else if (seek_result == E_ABORT && cancellation && cancellation->is_canceled()) {
                context.code = ARCHIVE_REMOTE_CANCELED;
            } else {
                context.code = ARCHIVE_REMOTE_PROTOCOL;
            }
            return context;
        }
    }
    context.code = ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT;
    return context;
}

class ArchiveExtractCallback;

Z7_CLASS_IMP_COM_1(
    ArchiveTransactionOutputStream,
    ISequentialOutStream
)
    ArchiveSingleFileTransaction *transaction_;
    ArchiveExtractCallback *owner_;
public:
    ArchiveTransactionOutputStream(
            ArchiveSingleFileTransaction *transaction,
            ArchiveExtractCallback *owner)
        : transaction_(transaction), owner_(owner) {}
};

Z7_CLASS_IMP_COM_2(
    ArchiveExtractCallback,
    IArchiveExtractCallback,
    ICryptoGetTextPassword
)
    struct Target {
        std::string path;
        int mode;
        bool directory;
        ArchiveRemoteStat expected;
    };
    ArchiveRemoteFileOps &ops_;
    IInArchive *archive_;
    const ArchivePassword *password_;
    const ArchiveCancellationToken *cancellation_;
    ArchiveTaskDirectoryTracker& directory_tracker_;
    std::string expected_storage_;
    std::map<uint32_t, Target> targets_;
    std::map<uint32_t, std::unique_ptr<ArchiveSingleFileTransaction>> transactions_;
    uint32_t current_index_;
    bool has_current_index_;
    int failure_code_;
    std::vector<std::string> residual_paths_;
    uint32_t committed_items_;
    uint64_t committed_bytes_;
    uint64_t total_;
    uint64_t progress_;
    uint64_t written_bytes_;
    std::string transaction_token_;
    bool password_requested_;
public:
    ArchiveExtractCallback(
            ArchiveRemoteFileOps &ops,
            IInArchive *archive,
            const ArchiveExtractRequest &request,
            const ArchivePassword *password,
            const ArchiveCancellationToken *cancellation,
            ArchiveTaskDirectoryTracker& directory_tracker)
        : ops_(ops), archive_(archive), password_(password), cancellation_(cancellation),
          directory_tracker_(directory_tracker), expected_storage_(request.root.stat.storage_identity),
          targets_(), transactions_(), current_index_(0),
          has_current_index_(false), failure_code_(ARCHIVE_EXTRACT_OK), residual_paths_(),
          committed_items_(0), committed_bytes_(0), total_(0), progress_(0), written_bytes_(0),
          transaction_token_(std::to_string(request.operation_token)),
          password_requested_(false) {
        std::map<uint32_t, const ArchiveEntryMetadata*> sources;
        for (const ArchiveSourceEntrySnapshot& source : request.source_entries)
            sources[source.metadata.index] = &source.metadata;
        for (const ArchiveTargetSnapshot& snapshot : request.targets) {
            Target target;
            target.path = trim_path(snapshot.output_path);
            target.mode = snapshot.conflict_mode;
            target.directory = sources.at(snapshot.native_index)->is_directory;
            target.expected = snapshot.expected.stat;
            targets_[snapshot.native_index] = target;
        }
    }

    void record_failure(int code) {
        if (failure_code_ == ARCHIVE_EXTRACT_OK) failure_code_ = operation_result_code(code);
    }
    void record_residuals(const std::vector<std::string> &paths) {
        residual_paths_.insert(residual_paths_.end(), paths.begin(), paths.end());
    }
    int failure_code() const { return failure_code_; }
    uint32_t committed_items() const { return committed_items_; }
    uint64_t committed_bytes() const { return committed_bytes_; }
    const std::vector<std::string> &residual_paths() const { return residual_paths_; }
    bool password_requested() const { return password_requested_; }

    bool record_written(const ArchiveSingleFileTransaction *transaction, uint64_t count) {
        if (!transaction || transaction->bytes_written() > kMaxEntryUnpackedBytes ||
                written_bytes_ > kMaxTotalUnpackedBytes ||
                count > kMaxTotalUnpackedBytes - written_bytes_)
            return false;
        written_bytes_ += count;
        return true;
    }

    HRESULT SetTotal(UInt64 total) throw() override;
    HRESULT SetCompleted(const UInt64 *completeValue) throw() override;

    void abort_pending() {
        for (std::map<uint32_t, std::unique_ptr<ArchiveSingleFileTransaction>>::iterator it =
                transactions_.begin(); it != transactions_.end(); ++it) {
            ArchiveTransactionResult result = it->second->abort(
                failure_code_ == ARCHIVE_EXTRACT_OK ? ARCHIVE_REMOTE_CANCELED : failure_code_);
            record_residuals(result.residual_paths);
        }
        ArchiveTransactionResult directories = directory_tracker_.cleanup_empty_created_directories();
        record_residuals(directories.residual_paths);
    }
};

Z7_COM7F_IMF(ArchiveTransactionOutputStream::Write(
        const void *data, UInt32 size, UInt32 *processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    const ArchiveRemoteStatus status = transaction_->write(
        static_cast<const uint8_t *>(data), size);
    if (!status.ok()) {
        owner_->record_failure(status.code);
        return hresult_from_remote(status.code);
    }
    if (!owner_->record_written(transaction_, size)) {
        owner_->record_failure(ARCHIVE_EXTRACT_INVALID_REQUEST);
        return E_FAIL;
    }
    *processedSize = size;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveExtractCallback::SetTotal(UInt64 total))
{
    total_ = total;
    g_total.store(total);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveExtractCallback::SetCompleted(const UInt64 *completeValue))
{
    if (completeValue) {
        progress_ = *completeValue;
        g_progress.store(progress_);
    }
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveExtractCallback::GetStream(
        UInt32 index, ISequentialOutStream **outStream, Int32 askExtractMode))
{
    if (!outStream) return E_INVALIDARG;
    *outStream = nullptr;
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    std::map<uint32_t, Target>::const_iterator target = targets_.find(index);
    if (target == targets_.end() || !is_safe_target_path(target->second.path)) {
        record_failure(ARCHIVE_EXTRACT_INVALID_REQUEST);
        return E_INVALIDARG;
    }
    current_index_ = index;
    has_current_index_ = true;
    if (askExtractMode != NArchive::NExtract::NAskMode::kExtract) return S_OK;
    const std::string path = trim_path(target->second.path);

    PROPVARIANT directory_prop = {};
    PROPVARIANT archive_path_prop = {};
    PROPVARIANT symlink_prop = {};
    PROPVARIANT hardlink_prop = {};
    PROPVARIANT reparse_prop = {};
    bool is_directory = false;
    if (!archive_ || archive_->GetProperty(index, kpidIsDir, &directory_prop) != S_OK ||
            !prop_bool(directory_prop, &is_directory) ||
            archive_->GetProperty(index, kpidPath, &archive_path_prop) != S_OK) {
        clear_prop(&directory_prop);
        clear_prop(&archive_path_prop);
        record_failure(ARCHIVE_EXTRACT_INVALID_REQUEST);
        return E_FAIL;
    }
    std::string archive_path;
    archive_->GetProperty(index, kpidSymLink, &symlink_prop);
    archive_->GetProperty(index, kpidHardLink, &hardlink_prop);
    archive_->GetProperty(index, kpidNtReparse, &reparse_prop);
    const bool unsafe_entry = !prop_string(archive_path_prop, &archive_path) ||
        !is_safe_archive_entry_path(archive_path) || prop_is_nonempty(symlink_prop) ||
        prop_is_nonempty(hardlink_prop) || prop_is_nonempty(reparse_prop);
    clear_prop(&directory_prop);
    clear_prop(&archive_path_prop);
    clear_prop(&symlink_prop);
    clear_prop(&hardlink_prop);
    clear_prop(&reparse_prop);
    if (unsafe_entry) {
        record_failure(ARCHIVE_EXTRACT_INVALID_REQUEST);
        return E_FAIL;
    }
    if (is_directory != target->second.directory) {
        record_failure(ARCHIVE_REMOTE_REMOTE_CHANGED);
        return E_FAIL;
    }
    if (is_directory) {
        const ArchiveRemoteStatus directory_status = directory_tracker_.ensure_directory(path);
        if (!directory_status.ok()) {
            record_failure(directory_status.code);
            return hresult_from_remote(directory_status.code);
        }
        return S_OK;
    }
    const std::string::size_type slash = path.find_last_of('/');
    if (slash != std::string::npos) {
        std::string parent;
        std::string::size_type start = 0;
        while (start < slash) {
            const std::string::size_type next = path.find('/', start);
            if (next == std::string::npos || next >= slash) break;
            const std::string segment = path.substr(start, next - start);
            parent = parent.empty() ? segment : parent + "/" + segment;
            const ArchiveRemoteStatus directory_status = directory_tracker_.ensure_directory(parent);
            if (!directory_status.ok()) {
                record_failure(directory_status.code);
                return hresult_from_remote(directory_status.code);
            }
            start = next + 1;
        }
        if (start < slash) {
            parent = path.substr(0, slash);
            const ArchiveRemoteStatus directory_status = directory_tracker_.ensure_directory(parent);
            if (!directory_status.ok()) {
                record_failure(directory_status.code);
                return hresult_from_remote(directory_status.code);
            }
        }
    }
    if (target->second.mode != 0 && target->second.mode != 1) {
        record_failure(ARCHIVE_EXTRACT_INVALID_REQUEST);
        return E_INVALIDARG;
    }
    std::unique_ptr<ArchiveSingleFileTransaction> transaction(new ArchiveSingleFileTransaction(
        ops_, path, transaction_token_, target->second.mode == 1
            ? ARCHIVE_COMMIT_OVERWRITE : ARCHIVE_COMMIT_CREATE, cancellation_,
            target->second.mode == 1 ? &target->second.expected : nullptr));
    const ArchiveTransactionResult begin_result = transaction->begin();
    if (!begin_result.ok()) {
        record_failure(begin_result.code);
        record_residuals(begin_result.residual_paths);
        return hresult_from_remote(begin_result.code);
    }
    // 两种模式都在正文首写前确认临时 handle 仍属于被冻结的根存储。
    ArchiveRemoteStat temporary;
    const ArchiveRemoteStatus temporary_status = ops_.stat_handle(transaction->temporary_handle(), &temporary);
    if (!temporary_status.ok() || !is_trusted_volume_stat(temporary) ||
            temporary.storage_identity != expected_storage_) {
        const int code = temporary_status.ok() ? ARCHIVE_REMOTE_REMOTE_CHANGED : temporary_status.code;
        const ArchiveTransactionResult aborted = transaction->abort(code);
        record_failure(code);
        record_residuals(aborted.residual_paths);
        return hresult_from_remote(code);
    }
    ArchiveSingleFileTransaction *raw_transaction = transaction.get();
    transactions_[index] = std::move(transaction);
    ArchiveTransactionOutputStream *stream = new ArchiveTransactionOutputStream(
        raw_transaction, this);
    ISequentialOutStream *stream_interface = static_cast<ISequentialOutStream *>(stream);
    stream_interface->AddRef();
    *outStream = stream_interface;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveExtractCallback::PrepareOperation(Int32 askExtractMode))
{
    (void)askExtractMode;
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveExtractCallback::SetOperationResult(Int32 operationResult))
{
    if (!has_current_index_) return E_INVALIDARG;
    std::map<uint32_t, std::unique_ptr<ArchiveSingleFileTransaction>>::iterator transaction =
        transactions_.find(current_index_);
    if (transaction == transactions_.end()) {
        if (operationResult == NArchive::NExtract::NOperationResult::kOK) ++committed_items_;
        else record_failure(ARCHIVE_EXTRACT_WRONG_PASSWORD);
        return operationResult == NArchive::NExtract::NOperationResult::kOK ? S_OK : E_FAIL;
    }
    ArchiveTransactionResult result;
    if (operationResult == NArchive::NExtract::NOperationResult::kOK) {
        result = transaction->second->commit();
    } else {
        const int code = operationResult == NArchive::NExtract::NOperationResult::kWrongPassword
            ? ARCHIVE_EXTRACT_WRONG_PASSWORD
            : operationResult == NArchive::NExtract::NOperationResult::kCRCError
                ? ARCHIVE_EXTRACT_CRC_FAILED : ARCHIVE_EXTRACT_INVALID_REQUEST;
        result = transaction->second->abort(code);
        record_failure(code);
    }
    record_residuals(result.residual_paths);
    if (result.committed) {
        ++committed_items_;
        committed_bytes_ += transaction->second->bytes_written();
    }
    if (!result.ok()) record_failure(result.code);
    return result.ok() ? S_OK : E_FAIL;
}

Z7_COM7F_IMF(ArchiveExtractCallback::CryptoGetTextPassword(BSTR *password))
{
    password_requested_ = true;
    return password_to_bstr(password_, password);
}

Z7_CLASS_IMP_COM_2(
    ArchivePasswordCheckCallback,
    IArchiveExtractCallback,
    ICryptoGetTextPassword
)
    const ArchivePassword *password_;
    const ArchiveCancellationToken *cancellation_;
    std::set<UInt32> pending_;
    UInt32 index_;
    bool testing_;
    bool password_requested_;
    int failure_;
public:
    ArchivePasswordCheckCallback(
            const ArchivePassword *password, const ArchiveCancellationToken *cancellation,
            const std::vector<UInt32> &indices)
        : password_(password), cancellation_(cancellation), pending_(indices.begin(), indices.end()),
          index_(0), testing_(false), password_requested_(false), failure_(ARCHIVE_EXTRACT_OK) {}

    HRESULT SetTotal(UInt64) throw() override { return check_cancellation(); }
    HRESULT SetCompleted(const UInt64 *) throw() override { return check_cancellation(); }

    HRESULT check_cancellation() const {
        return cancellation_->is_canceled() ? E_ABORT : S_OK;
    }

    int result(HRESULT status) const {
        if (cancellation_->is_canceled()) return ARCHIVE_REMOTE_CANCELED;
        if (failure_ != ARCHIVE_EXTRACT_OK) return failure_;
        if (status != S_OK || !pending_.empty() || !password_requested_)
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        return ARCHIVE_EXTRACT_OK;
    }
};

Z7_COM7F_IMF(ArchivePasswordCheckCallback::GetStream(
        UInt32 index, ISequentialOutStream **output, Int32 ask_mode))
{
    *output = nullptr;
    index_ = index;
    testing_ = ask_mode == NArchive::NExtract::NAskMode::kTest && pending_.count(index) != 0;
    return check_cancellation();
}

Z7_COM7F_IMF(ArchivePasswordCheckCallback::PrepareOperation(Int32))
{
    return check_cancellation();
}

Z7_COM7F_IMF(ArchivePasswordCheckCallback::SetOperationResult(Int32 result))
{
    using namespace NArchive::NExtract::NOperationResult;
    if (result != kOK) {
        // With encrypted content these decoder failures may indicate an incorrect password.
        if (result == kWrongPassword || (password_requested_ && (result == kDataError || result == kCRCError)))
            failure_ = ARCHIVE_EXTRACT_WRONG_PASSWORD;
        else
            failure_ = result == kCRCError ? ARCHIVE_EXTRACT_CRC_FAILED : ARCHIVE_EXTRACT_INVALID_REQUEST;
        return E_FAIL;
    }
    if (testing_) pending_.erase(index_);
    testing_ = false;
    return check_cancellation();
}

Z7_COM7F_IMF(ArchivePasswordCheckCallback::CryptoGetTextPassword(BSTR *password))
{
    if (check_cancellation() != S_OK) return E_ABORT;
    password_requested_ = true;
    return password_to_bstr(password_, password);
}

int verify_encrypted_entries(
        IInArchive *archive, const std::vector<ArchiveEntryMetadata> &entries,
        std::vector<UInt32> indices, const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation) {
    if (cancellation->is_canceled()) return ARCHIVE_REMOTE_CANCELED;
    std::sort(indices.begin(), indices.end());
    if (std::adjacent_find(indices.begin(), indices.end()) != indices.end())
        return ARCHIVE_EXTRACT_INVALID_REQUEST;
    for (UInt32 index : indices) {
        if (index >= entries.size() || entries[index].index != index ||
                entries[index].is_directory || !entries[index].is_encrypted)
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
    }
    if (!password || !password->is_present()) return ARCHIVE_EXTRACT_PASSWORD_REQUIRED;
    ArchivePasswordCheckCallback *callback = new ArchivePasswordCheckCallback(password, cancellation, indices);
    CMyComPtr<IArchiveExtractCallback> holder;
    holder = static_cast<IArchiveExtractCallback *>(callback);
    const HRESULT status = archive->Extract(
        indices.data(), static_cast<UInt32>(indices.size()), 1, callback);
    return callback->result(status);
}

int enumerate_entries(IInArchive* archive, std::vector<ArchiveEntryMetadata>* entries,
        uint64_t* total_unpacked_bytes) {
    UInt32 item_count = 0;
    if (archive->GetNumberOfItems(&item_count) != S_OK || item_count > kMaxEntryCount) {
        return ARCHIVE_EXTRACT_INVALID_REQUEST;
    }
    uint64_t total_unpacked = 0;
    for (UInt32 index = 0; index < item_count; ++index) {
        ArchiveEntryMetadata entry;
        entry.index = index;
        PROPVARIANT path_prop = {};
        PROPVARIANT dir_prop = {};
        PROPVARIANT size_prop = {};
        PROPVARIANT pack_prop = {};
        PROPVARIANT encrypted_prop = {};
        PROPVARIANT symlink_prop = {};
        PROPVARIANT hardlink_prop = {};
        PROPVARIANT reparse_prop = {};
        bool path_ok = archive->GetProperty(index, kpidPath, &path_prop) == S_OK;
        if (!path_ok || !prop_string(path_prop, &entry.path) ||
                !is_safe_archive_entry_path(entry.path)) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        }
        archive->GetProperty(index, kpidIsDir, &dir_prop);
        archive->GetProperty(index, kpidSize, &size_prop);
        archive->GetProperty(index, kpidPackSize, &pack_prop);
        archive->GetProperty(index, kpidEncrypted, &encrypted_prop);
        archive->GetProperty(index, kpidSymLink, &symlink_prop);
        archive->GetProperty(index, kpidHardLink, &hardlink_prop);
        archive->GetProperty(index, kpidNtReparse, &reparse_prop);
        prop_bool(dir_prop, &entry.is_directory);
        prop_bool(encrypted_prop, &entry.is_encrypted);
        if (prop_is_nonempty(symlink_prop) || prop_is_nonempty(hardlink_prop) ||
                prop_is_nonempty(reparse_prop) ||
                (!entry.is_directory && (!prop_u64(size_prop, &entry.unpacked_size) ||
                !prop_u64(pack_prop, &entry.packed_size)))) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        }
        if (entry.unpacked_size > kMaxEntryUnpackedBytes ||
                (entry.unpacked_size > 0 &&
                 (entry.packed_size == 0 ||
                  entry.unpacked_size / entry.packed_size > kMaxExpansionRatio))) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        }
        if (total_unpacked > std::numeric_limits<uint64_t>::max() - entry.unpacked_size ||
                total_unpacked + entry.unpacked_size > kMaxTotalUnpackedBytes) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        }
        total_unpacked += entry.unpacked_size;
        entries->push_back(entry);
        clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
        clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
        clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
    }
    *total_unpacked_bytes = total_unpacked;
    return ARCHIVE_EXTRACT_OK;
}

OpenArchiveContext open_for_request(
        ArchiveRemoteFileOps &ops,
        const std::string &source_path,
        const std::vector<std::string> &volume_paths,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation,
        const std::vector<ArchiveVolumeSnapshot>* expected_volumes = nullptr,
        bool publish_progress = true) {
    if (!valid_volume_request(source_path, volume_paths)) {
        OpenArchiveContext result;
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        return result;
    }
    const std::string format = archive_format_for_path(source_path);
    if (format.empty()) {
        OpenArchiveContext result;
        result.code = ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT;
        return result;
    }
    return open_archive(
        ops, source_path, volume_paths, format, password, cancellation, expected_volumes, publish_progress);
}

}  // namespace

ArchiveOperationRegistration::ArchiveOperationRegistration(uint64_t token)
    : token_(token), cancellation_(register_operation(token)) {}

ArchiveOperationRegistration::~ArchiveOperationRegistration() {
    unregister_operation(token_);
}

void ArchiveOperationRegistration::update_progress(uint64_t current, uint64_t total) const {
    g_progress.store(current);
    g_total.store(total);
}

ArchiveVolumeResolver::ArchiveVolumeResolver(const std::string &source_path)
    : parent_path_(), source_path_safe_(is_safe_relative_path(source_path)) {
    if (!source_path_safe_) return;
    const std::string::size_type slash = source_path.find_last_of('/');
    parent_path_ = slash == std::string::npos ? "" : source_path.substr(0, slash + 1);
}

int ArchiveVolumeResolver::resolve(
        const std::string &requested_basename,
        std::string *resolved_path) const {
    if (!resolved_path || !source_path_safe_ || !is_safe_basename(requested_basename))
        return ARCHIVE_EXTRACT_INVALID_VOLUME_NAME;
    *resolved_path = parent_path_ + requested_basename;
    return ARCHIVE_EXTRACT_OK;
}

bool ArchiveVolumeResolver::is_safe_relative_path(const std::string &path) {
    if (path.empty() || path.find('\\') != std::string::npos || path.find('\0') != std::string::npos)
        return false;
    const std::string checked_path = path[0] == '/' ? path.substr(1) : path;
    if (checked_path.empty() || checked_path[0] == '/') return false;
    std::string::size_type segment_start = 0;
    while (segment_start < checked_path.size()) {
        const std::string::size_type slash = checked_path.find('/', segment_start);
        const std::string segment = checked_path.substr(
            segment_start, slash == std::string::npos ? std::string::npos : slash - segment_start);
        if (!is_safe_segment(segment)) return false;
        if (slash == std::string::npos) return true;
        segment_start = slash + 1;
    }
    return false;
}

bool ArchiveVolumeResolver::is_safe_basename(const std::string &basename) {
    return is_safe_segment(basename) && basename.find('/') == std::string::npos;
}

Archive7zipInputStream::Archive7zipInputStream(
        ArchiveRemoteFileOps &ops,
        const std::string &path,
        const ArchiveCancellationToken *cancellation)
    : ops_(ops), cancellation_(cancellation), input_(ops, path, cancellation), position_(0) {}

ArchiveRemoteStatus Archive7zipInputStream::open() {
    return input_.open();
}

ArchiveRemoteStatus Archive7zipInputStream::stat_open_handle(ArchiveRemoteStat *stat) const {
    const ArchiveRemoteHandle handle = input_.handle();
    if (!stat || handle == kArchiveRemoteInvalidHandle)
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
    return ops_.stat_handle(handle, stat);
}

ArchiveReadResult Archive7zipInputStream::read(uint8_t *bytes, size_t requested) {
    ArchiveReadResult result = input_.read_at(position_, bytes, requested);
    if (!result.status.ok()) return result;
    if (result.bytes_read > std::numeric_limits<uint64_t>::max() - position_) {
        result.status = ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        result.bytes_read = 0;
        result.eof = false;
        return result;
    }
    position_ += result.bytes_read;
    return result;
}

int Archive7zipInputStream::seek(int64_t offset, int origin, uint64_t *new_position) {
    if (!new_position) return ARCHIVE_REMOTE_PROTOCOL;
    if (cancellation_ && cancellation_->is_canceled()) return ARCHIVE_REMOTE_CANCELED;
    uint64_t base = 0;
    if (origin == kSeekSet) {
        base = 0;
    } else if (origin == kSeekCurrent) {
        base = position_;
    } else if (origin == kSeekEnd) {
        ArchiveRemoteStat stat;
        const ArchiveRemoteStatus stat_status = stat_open_handle(&stat);
        if (!stat_status.ok()) return stat_status.code;
        if (!stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE)
            return ARCHIVE_REMOTE_PROTOCOL;
        base = stat.size;
    } else {
        return ARCHIVE_REMOTE_PROTOCOL;
    }
    if (offset >= 0) {
        const uint64_t positive = static_cast<uint64_t>(offset);
        if (positive > std::numeric_limits<uint64_t>::max() - base)
            return ARCHIVE_REMOTE_PROTOCOL;
        position_ = base + positive;
    } else {
        if (offset == std::numeric_limits<int64_t>::min()) return ARCHIVE_REMOTE_PROTOCOL;
        const uint64_t negative = static_cast<uint64_t>(-offset);
        if (negative > base) return ARCHIVE_REMOTE_PROTOCOL;
        position_ = base - negative;
    }
    *new_position = position_;
    return ARCHIVE_REMOTE_OK;
}

ArchiveRemoteStatus Archive7zipInputStream::close() {
    return input_.close();
}

Archive7zipBridge::Archive7zipBridge(ArchiveRemoteFileOps &ops) : ops_(ops) {}

ArchiveInspectResult Archive7zipBridge::inspect(
        const ArchiveInspectRequest &request,
        const ArchivePassword *password) const {
    ArchiveInspectResult result;
    result.upstream_revision = kArchive7zipUpstreamRevision;
    if (!valid_volume_request(request.source_path, request.volume_paths)) {
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        return result;
    }
    const bool metadata_only = request.encrypted_indices.empty();
    const std::shared_ptr<ArchiveCancellationToken> operation =
        register_operation(request.operation_token, metadata_only);
    const OpenArchiveContext context = open_for_request(
        ops_, request.source_path, request.volume_paths, password, operation.get(), nullptr, metadata_only);
    result.code = open_context_code(context);
    if (result.code != ARCHIVE_EXTRACT_OK) {
        unregister_operation(request.operation_token);
        return result;
    }
    result.format = archive_manifest_format(archive_format_for_path(request.source_path));
    result.canonical_archive_path = request.source_path;
    result.volume_paths = request.volume_paths;
    result.code = enumerate_entries(context.archive, &result.entries, &result.total_unpacked_bytes);
    if (result.code != ARCHIVE_EXTRACT_OK) {
        context.archive->Close();
        unregister_operation(request.operation_token);
        return result;
    }
    if (!request.encrypted_indices.empty()) {
        result.code = verify_encrypted_entries(
            context.archive, result.entries, request.encrypted_indices, password, operation.get());
    }
    if (context.callback->volume_error_code() != ARCHIVE_REMOTE_OK) {
        context.archive->Close();
        result.code = context.callback->volume_error_code();
        unregister_operation(request.operation_token);
        return result;
    }
    if (result.code == ARCHIVE_EXTRACT_OK)
        result.code = context.callback->finalize_snapshots(&result.volume_snapshots);
    if (result.code != ARCHIVE_EXTRACT_OK) {
        context.archive->Close();
        unregister_operation(request.operation_token);
        return result;
    }
    PROPVARIANT physical_prop = {};
    if (context.archive->GetArchiveProperty(kpidPhySize, &physical_prop) != S_OK ||
            !prop_u64(physical_prop, &result.packed_bytes)) {
        result.packed_bytes = 0;
        for (std::vector<ArchiveVolumeSnapshot>::const_iterator it = result.volume_snapshots.begin();
                it != result.volume_snapshots.end(); ++it) {
            if (result.packed_bytes > std::numeric_limits<uint64_t>::max() - it->stat.size) {
                clear_prop(&physical_prop);
                context.archive->Close();
                result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
                unregister_operation(request.operation_token);
                return result;
            }
            result.packed_bytes += it->stat.size;
        }
    }
    clear_prop(&physical_prop);

    context.archive->Close();
    unregister_operation(request.operation_token);
    return result;
}

ArchiveExtractResult Archive7zipBridge::extract(
        const ArchiveExtractRequest &request,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation) const {
    ArchiveExtractResult result;
    if (!valid_extract_request(request)) {
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        return result;
    }
    const std::shared_ptr<ArchiveCancellationToken> operation =
        register_operation(request.operation_token);
    if (cancellation && cancellation->is_canceled()) operation->cancel();
    const OpenArchiveContext context = open_for_request(
        ops_, request.source_path, request.volume_paths, password, operation.get(), &request.volume_snapshots);
    result.code = open_context_code(context);
    if (result.code != ARCHIVE_EXTRACT_OK) {
        unregister_operation(request.operation_token);
        return result;
    }
    std::vector<ArchiveEntryMetadata> entries;
    uint64_t total_unpacked = 0;
    result.code = enumerate_entries(context.archive, &entries, &total_unpacked);
    if (result.code == ARCHIVE_EXTRACT_OK) {
        std::map<uint32_t, const ArchiveEntryMetadata*> expected_entries;
        for (const ArchiveSourceEntrySnapshot& source : request.source_entries)
            expected_entries[source.metadata.index] = &source.metadata;
        if (entries.size() != expected_entries.size()) result.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        for (const ArchiveEntryMetadata& entry : entries) {
            const auto expected = expected_entries.find(entry.index);
            if (expected == expected_entries.end() || entry.path != expected->second->path ||
                    entry.is_directory != expected->second->is_directory ||
                    entry.is_encrypted != expected->second->is_encrypted ||
                    entry.unpacked_size != expected->second->unpacked_size || entry.packed_size != expected->second->packed_size) {
                result.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
                break;
            }
        }
    }
    ArchiveTaskDirectoryTracker directory_tracker(ops_, request.root, request.parents);
    if (result.code == ARCHIVE_EXTRACT_OK) result.code = directory_tracker.validate_before_write().code;
    if (result.code == ARCHIVE_EXTRACT_OK) result.code = validate_targets(ops_, request);
    if (result.code == ARCHIVE_EXTRACT_OK) {
        std::vector<ArchiveVolumeSnapshot> current_volumes;
        result.code = context.callback->finalize_snapshots(&current_volumes);
    }
    if (result.code != ARCHIVE_EXTRACT_OK || request.targets.empty()) {
        // 空 active 集合只校验，不调用 Extract(nullptr, 0)，防止被 7zip 当成全条目解压。
        context.archive->Close();
        unregister_operation(request.operation_token);
        return result;
    }
    std::vector<UInt32> sorted_indexes;
    for (const ArchiveTargetSnapshot& target : request.targets) sorted_indexes.push_back(target.native_index);
    std::sort(sorted_indexes.begin(), sorted_indexes.end());
    ArchiveExtractCallback *callback = new ArchiveExtractCallback(
        ops_, context.archive, request, password, operation.get(), directory_tracker);
    CMyComPtr<IArchiveExtractCallback> callback_holder;
    callback_holder = static_cast<IArchiveExtractCallback *>(callback);
    const HRESULT extract_result = context.archive->Extract(
        sorted_indexes.empty() ? nullptr : sorted_indexes.data(),
        static_cast<UInt32>(sorted_indexes.size()), 0, callback);
    if (context.callback->volume_error_code() != ARCHIVE_REMOTE_OK)
        callback->record_failure(context.callback->volume_error_code());
    if (extract_result != S_OK && callback->failure_code() == ARCHIVE_EXTRACT_OK) {
        int failure = static_cast<int>(ARCHIVE_EXTRACT_INVALID_REQUEST);
        // 取消优先；只有实际请求缺失密码的解码中止才映射为需要密码。
        if (operation->is_canceled())
            failure = static_cast<int>(ARCHIVE_REMOTE_CANCELED);
        else if (extract_result == E_ABORT && callback->password_requested() &&
                 (!password || !password->is_present()))
            failure = static_cast<int>(ARCHIVE_EXTRACT_PASSWORD_REQUIRED);
        callback->record_failure(failure);
    }
    if (extract_result != S_OK || callback->failure_code() != ARCHIVE_EXTRACT_OK)
        callback->abort_pending();
    result.code = callback->failure_code();
    if (result.code == ARCHIVE_EXTRACT_OK && operation->is_canceled())
        result.code = ARCHIVE_REMOTE_CANCELED;
    result.committed_items = callback->committed_items();
    result.committed_bytes = callback->committed_bytes();
    result.residual_paths = callback->residual_paths();
    context.archive->Close();
    unregister_operation(request.operation_token);
    return result;
}

void Archive7zipBridge::cancel(uint64_t token) {
    std::lock_guard<std::mutex> lock(g_operation_mutex);
    std::unordered_map<uint64_t, std::shared_ptr<ArchiveCancellationToken>>::iterator it =
        g_operations.find(token);
    if (it != g_operations.end()) {
        it->second->cancel();
    } else {
        g_pending_cancellations.insert(token);
    }
}

void Archive7zipBridge::clear_pending_cancellation(uint64_t token) {
    std::lock_guard<std::mutex> lock(g_operation_mutex);
    g_pending_cancellations.erase(token);
}

uint64_t Archive7zipBridge::progress() {
    return g_progress.load();
}

uint64_t Archive7zipBridge::total() {
    return g_total.load();
}

#ifdef NASPLAYER_HOST_TEST
int archive_host_probe_raw_input(
        ArchiveRemoteFileOps &ops, const ArchiveInspectRequest &request,
        const std::vector<ArchiveHostInputOperation> &operations,
        std::vector<ArchiveHostInputObservation> *observations) {
    if (!observations) return ARCHIVE_EXTRACT_INVALID_REQUEST;
    observations->clear();
    if (!valid_volume_request(request.source_path, request.volume_paths) ||
            operations.size() > 256) return ARCHIVE_EXTRACT_INVALID_REQUEST;
    uint64_t requested_bytes = 0;
    for (const ArchiveHostInputOperation &operation : operations) {
        if (operation.kind != ARCHIVE_HOST_INPUT_READ && operation.kind != ARCHIVE_HOST_INPUT_SEEK &&
                operation.kind != ARCHIVE_HOST_INPUT_GET_SIZE && operation.kind != ARCHIVE_HOST_INPUT_CANCEL)
            return ARCHIVE_EXTRACT_INVALID_REQUEST;
        if (operation.kind == ARCHIVE_HOST_INPUT_READ) requested_bytes += operation.requested;
    }
    if (requested_bytes > 4ULL * 1024ULL * 1024ULL) return ARCHIVE_EXTRACT_INVALID_REQUEST;

    ArchiveOperationRegistration registration(request.operation_token);
    ArchiveOpenCallback *callback = new ArchiveOpenCallback(
        ops, request.source_path, request.volume_paths, nullptr, registration.cancellation());
    CMyComPtr<IArchiveOpenCallback> holder = static_cast<IArchiveOpenCallback *>(callback);
    if (callback->initial_open_code() != ARCHIVE_REMOTE_OK) return callback->initial_open_code();
    if (callback->volume_error_code() != ARCHIVE_REMOTE_OK) return callback->volume_error_code();
    CMyComPtr<IInStream> stream = callback->initial_stream();
    if (!stream) return ARCHIVE_REMOTE_PROTOCOL;
    for (const ArchiveHostInputOperation &operation : operations) {
        ArchiveHostInputObservation observed;
        HRESULT status = S_OK;
        if (operation.kind == ARCHIVE_HOST_INPUT_CANCEL) {
            Archive7zipBridge::cancel(request.operation_token);
        } else {
            observed.com_result_available = true;
            if (operation.kind == ARCHIVE_HOST_INPUT_READ) {
                observed.bytes.resize(operation.requested);
                UInt32 processed = 0;
                status = stream->Read(observed.bytes.empty() ? nullptr : observed.bytes.data(),
                                      operation.requested, &processed);
                if (status == S_OK && processed <= operation.requested) {
                    observed.bytes.resize(processed);
                    observed.bytes_available = true;
                } else {
                    observed.bytes.clear();
                    if (status == S_OK) observed.code = ARCHIVE_REMOTE_PROTOCOL;
                }
            } else if (operation.kind == ARCHIVE_HOST_INPUT_SEEK) {
                UInt64 position = 0;
                status = stream->Seek(operation.offset, operation.origin, &position);
                if (status == S_OK) {
                    observed.position = position;
                    observed.position_available = true;
                }
            } else {
                CMyComPtr<IStreamGetSize> size_stream;
                status = stream.QueryInterface(IID_IStreamGetSize, &size_stream);
                if (status == S_OK) {
                    UInt64 size = 0;
                    status = size_stream->GetSize(&size);
                    if (status == S_OK) {
                        observed.size = size;
                        observed.size_available = true;
                    }
                }
            }
            observed.com_result = static_cast<int64_t>(status);
            if (status != S_OK) {
                observed.code = callback->volume_error_code();
                if (observed.code == ARCHIVE_REMOTE_OK) observed.code = status == E_ABORT
                    ? ARCHIVE_REMOTE_CANCELED : ARCHIVE_REMOTE_PROTOCOL;
            }
        }
        observations->push_back(observed);
    }
    return ARCHIVE_EXTRACT_OK;
}

int archive_host_probe_input_size(
        ArchiveRemoteFileOps &ops, const std::string &path, uint64_t *size) {
    if (!size) return ARCHIVE_EXTRACT_INVALID_REQUEST;
    ArchiveInputStreamCom *stream = new ArchiveInputStreamCom(ops, path, nullptr);
    CMyComPtr<IInStream> holder;
    holder = static_cast<IInStream *>(stream);
    const ArchiveRemoteStatus opened = stream->open();
    if (!opened.ok()) return opened.code;
    UInt64 observed = 0;
    if (static_cast<IStreamGetSize *>(stream)->GetSize(&observed) != S_OK)
        return ARCHIVE_REMOTE_PROTOCOL;
    *size = observed;
    return ARCHIVE_EXTRACT_OK;
}

int archive_host_probe_unlisted_volume(
        ArchiveRemoteFileOps &ops, const ArchiveInspectRequest &request,
        const std::string &requested_basename, const std::string &allowed_basename,
        const ArchivePassword *password) {
    if (!valid_volume_request(request.source_path, request.volume_paths) ||
            !password || !password->is_present())
        return ARCHIVE_EXTRACT_INVALID_REQUEST;
    ArchiveOpenCallback *callback = new ArchiveOpenCallback(
        ops, request.source_path, request.volume_paths, password, nullptr);
    CMyComPtr<IArchiveOpenCallback> holder;
    holder = static_cast<IArchiveOpenCallback *>(callback);
    if (callback->initial_open_code() != ARCHIVE_REMOTE_OK)
        return callback->initial_open_code();
    if (callback->volume_error_code() != ARCHIVE_REMOTE_OK)
        return callback->volume_error_code();
    BSTR password_text = nullptr;
    const HRESULT password_status = static_cast<ICryptoGetTextPassword *>(callback)
        ->CryptoGetTextPassword(&password_text);
    if (password_text) SysFreeString(password_text);
    if (password_status != S_OK || !callback->password_requested())
        return ARCHIVE_REMOTE_PROTOCOL;
    const std::wstring name(requested_basename.begin(), requested_basename.end());
    IInStream *stream = nullptr;
    const HRESULT status = static_cast<IArchiveOpenVolumeCallback *>(callback)->GetStream(
        name.c_str(), &stream);
    if (stream) stream->Release();
    if (status == S_OK) return ARCHIVE_EXTRACT_OK;
    const std::wstring allowed(allowed_basename.begin(), allowed_basename.end());
    stream = nullptr;
    const HRESULT allowed_status = static_cast<IArchiveOpenVolumeCallback *>(callback)->GetStream(
        allowed.c_str(), &stream);
    if (stream) stream->Release();
    if (allowed_status != S_OK) return ARCHIVE_REMOTE_PROTOCOL;
    OpenArchiveContext final_context;
    final_context.callback = callback;
    final_context.code = ARCHIVE_EXTRACT_WRONG_PASSWORD;
    return open_context_code(final_context);
}
#endif

}  // namespace archive
