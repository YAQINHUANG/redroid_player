#include "archive_7zip_bridge.h"

#include "archive_transaction.h"

#include "third_party/7zip/CPP/7zip/Archive/IArchive.h"
#include "third_party/7zip/CPP/7zip/IPassword.h"
#include "third_party/7zip/CPP/7zip/PropID.h"
#include "third_party/7zip/CPP/Common/MyCom.h"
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

bool is_safe_directory_path(const std::string &path) {
    return path.empty() || is_safe_target_path(path);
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

std::shared_ptr<ArchiveCancellationToken> register_operation(uint64_t token) {
    std::shared_ptr<ArchiveCancellationToken> operation(new ArchiveCancellationToken());
    std::lock_guard<std::mutex> lock(g_operation_mutex);
    if (g_pending_cancellations.erase(token) != 0) operation->cancel();
    g_operations[token] = operation;
    g_progress.store(0);
    g_total.store(0);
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

class ArchiveInputStreamCom;

Z7_CLASS_IMP_COM_2(
    ArchiveInputStreamCom,
    IInStream,
    IStreamGetSize
)
    ArchiveRemoteFileOps &ops_;
    Archive7zipInputStream input_;
    std::string path_;
    bool opened_;
public:
    ArchiveInputStreamCom(ArchiveRemoteFileOps &ops, const std::string &path,
                          const ArchiveCancellationToken *cancellation)
        : ops_(ops), input_(ops, path, cancellation), path_(path), opened_(false) {}

    ArchiveRemoteStatus open() {
        if (opened_) return ArchiveRemoteStatus();
        const ArchiveRemoteStatus status = input_.open();
        opened_ = status.ok();
        return status;
    }

    HRESULT Read(void *data, UInt32 size, UInt32 *processedSize) throw() override;
};

Z7_COM7F_IMF(ArchiveInputStreamCom::Read(void *data, UInt32 size, UInt32 *processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    if (!opened_) return E_FAIL;
    ArchiveReadResult result = input_.read(static_cast<uint8_t *>(data), size);
    if (!result.status.ok()) return hresult_from_remote(result.status.code);
    *processedSize = static_cast<UInt32>(result.bytes_read);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveInputStreamCom::Seek(Int64 offset, UInt32 seekOrigin, UInt64 *newPosition))
{
    const int origin = seekOrigin <= static_cast<UInt32>(kSeekEnd)
        ? static_cast<int>(seekOrigin) : -1;
    uint64_t position = 0;
    const int code = input_.seek(offset, origin, &position);
    if (code == ARCHIVE_REMOTE_OK && newPosition) *newPosition = position;
    return hresult_from_remote(code);
}

Z7_COM7F_IMF(ArchiveInputStreamCom::GetSize(UInt64 *size))
{
    if (!size) return E_INVALIDARG;
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus status = ops_.stat(path_, &stat);
    if (!status.ok()) return hresult_from_remote(status.code);
    if (!stat.exists || stat.is_directory) return E_FAIL;
    *size = stat.size;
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
    CMyComPtr<IInStream> initial_stream_;
    std::vector<CMyComPtr<IInStream>> volume_streams_;
    std::vector<std::string> volume_stream_paths_;
    std::vector<std::string> volume_paths_;
    int initial_open_code_;
    int volume_error_code_;
    bool password_requested_;
public:
    ArchiveOpenCallback(
            ArchiveRemoteFileOps &ops,
            const std::string &source_path,
            const ArchivePassword *password,
            const ArchiveCancellationToken *cancellation)
        : ops_(ops), resolver_(source_path), password_(password),
          cancellation_(cancellation), initial_stream_(), volume_streams_(),
          volume_stream_paths_(),
          volume_paths_(1, source_path), initial_open_code_(ARCHIVE_REMOTE_OK),
          volume_error_code_(ARCHIVE_REMOTE_OK), password_requested_(false) {
        ArchiveInputStreamCom *stream = new ArchiveInputStreamCom(ops_, source_path, cancellation_);
        const ArchiveRemoteStatus status = stream->open();
        initial_open_code_ = status.code;
        if (status.ok()) {
            initial_stream_ = static_cast<IInStream *>(stream);
        } else {
          delete stream;
        }
    }

    IInStream *initial_stream() const { return initial_stream_.Interface(); }
    int initial_open_code() const { return initial_open_code_; }
    int volume_error_code() const { return volume_error_code_; }
    bool password_requested() const { return password_requested_; }
    const std::vector<std::string> &volume_paths() const { return volume_paths_; }
};

Z7_COM7F_IMF(ArchiveOpenCallback::SetTotal(const UInt64 *files, const UInt64 *bytes))
{
    (void)files;
    if (bytes) g_total.store(*bytes);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::SetCompleted(const UInt64 *files, const UInt64 *bytes))
{
    (void)files;
    if (bytes) g_progress.store(*bytes);
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::GetProperty(PROPID propID, PROPVARIANT *value))
{
    (void)propID;
    if (!value) return E_INVALIDARG;
    clear_prop(value);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveOpenCallback::GetStream(const wchar_t *name, IInStream **inStream))
{
    if (!name || !inStream) return E_INVALIDARG;
    *inStream = nullptr;
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    std::string basename;
    if (!utf16_to_utf8(name, wcslen(name), &basename)) return E_INVALIDARG;
    std::string resolved;
    const int resolve_code = resolver_.resolve(basename, &resolved);
    if (resolve_code != ARCHIVE_EXTRACT_OK) {
        volume_error_code_ = resolve_code;
        return hresult_from_remote(ARCHIVE_REMOTE_PROTOCOL);
    }
    if (!volume_paths_.empty() && volume_paths_.front() == resolved && initial_stream_) {
        *inStream = initial_stream_.Interface();
        (*inStream)->AddRef();
        return S_OK;
    }
    for (size_t index = 0; index < volume_stream_paths_.size(); ++index) {
        if (volume_stream_paths_[index] == resolved) {
            *inStream = volume_streams_[index].Interface();
            (*inStream)->AddRef();
            return S_OK;
        }
    }
    ArchiveRemoteStat stat;
    ArchiveRemoteStatus stat_status = ops_.stat(resolved, &stat);
    if (!stat_status.ok()) {
        volume_error_code_ = stat_status.code == ARCHIVE_REMOTE_NOT_FOUND
            ? ARCHIVE_EXTRACT_MISSING_VOLUME : stat_status.code;
        return hresult_from_remote(stat_status.code);
    }
    if (!stat.exists || stat.is_directory) {
        volume_error_code_ = ARCHIVE_EXTRACT_MISSING_VOLUME;
        return E_FAIL;
    }
    ArchiveInputStreamCom *stream = new ArchiveInputStreamCom(ops_, resolved, cancellation_);
    const ArchiveRemoteStatus open_status = stream->open();
    if (!open_status.ok()) {
        volume_error_code_ = open_status.code == ARCHIVE_REMOTE_NOT_FOUND
            ? ARCHIVE_EXTRACT_MISSING_VOLUME : open_status.code;
        delete stream;
        return hresult_from_remote(open_status.code);
    }
    CMyComPtr<IInStream> holder;
    holder = static_cast<IInStream *>(stream);
    volume_streams_.push_back(holder);
    volume_stream_paths_.push_back(resolved);
    volume_paths_.push_back(resolved);
    *inStream = holder.Interface();
    (*inStream)->AddRef();
    return S_OK;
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

bool handler_name_matches(const std::string &name, const std::string &format) {
    return lower_ascii(name) == format;
}

OpenArchiveContext open_archive(
        ArchiveRemoteFileOps &ops,
        const std::string &source_path,
        const std::string &format,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation) {
    ensure_7zip_crc_table();
    OpenArchiveContext context;
    ArchiveOpenCallback *callback = new ArchiveOpenCallback(ops, source_path, password, cancellation);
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
        const HRESULT open_result = context.archive->Open(
            callback->initial_stream(), nullptr, callback);
        if (open_result == S_OK) {
            context.code = ARCHIVE_EXTRACT_OK;
            return context;
        }
        context.archive->Close();
        context.archive.Release();
        if (callback->volume_error_code() != ARCHIVE_REMOTE_OK) {
            context.code = callback->volume_error_code();
        } else if (callback->password_requested() && password && password->is_present()) {
            context.code = ARCHIVE_EXTRACT_WRONG_PASSWORD;
        } else if (open_result == E_ABORT || callback->password_requested()) {
            context.code = ARCHIVE_EXTRACT_PASSWORD_REQUIRED;
        } else {
            context.code = ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT;
        }
        return context;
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
    };
    ArchiveRemoteFileOps &ops_;
    IInArchive *archive_;
    const ArchivePassword *password_;
    const ArchiveCancellationToken *cancellation_;
    ArchiveTaskDirectoryTracker directory_tracker_;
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
            const ArchiveCancellationToken *cancellation)
        : ops_(ops), archive_(archive), password_(password), cancellation_(cancellation),
          directory_tracker_(ops), targets_(), transactions_(), current_index_(0),
          has_current_index_(false), failure_code_(ARCHIVE_EXTRACT_OK), residual_paths_(),
          committed_items_(0), committed_bytes_(0), total_(0), progress_(0), written_bytes_(0),
          transaction_token_(std::to_string(request.operation_token)),
          password_requested_(false) {
        for (size_t index = 0; index < request.entry_indexes.size(); ++index) {
            Target target;
            target.path = trim_path(request.destination_paths[index]);
            target.mode = request.conflict_modes[index];
            target.directory = false;
            targets_[request.entry_indexes[index]] = target;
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
            ? ARCHIVE_COMMIT_OVERWRITE : ARCHIVE_COMMIT_CREATE, cancellation_));
    const ArchiveTransactionResult begin_result = transaction->begin();
    if (!begin_result.ok()) {
        record_failure(begin_result.code);
        record_residuals(begin_result.residual_paths);
        return hresult_from_remote(begin_result.code);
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

OpenArchiveContext open_for_request(
        ArchiveRemoteFileOps &ops,
        const std::string &source_path,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation) {
    const std::string format = archive_format_for_path(source_path);
    if (format.empty()) {
        OpenArchiveContext result;
        result.code = ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT;
        return result;
    }
    return open_archive(ops, source_path, format, password, cancellation);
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
    : ops_(ops), path_(path), cancellation_(cancellation), input_(ops, path, cancellation), position_(0) {}

ArchiveRemoteStatus Archive7zipInputStream::open() {
    return input_.open();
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
        const ArchiveRemoteStatus stat_status = ops_.stat(path_, &stat);
        if (!stat_status.ok()) return stat_status.code;
        if (!stat.exists || stat.is_directory) return ARCHIVE_REMOTE_PROTOCOL;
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
    if (!ArchiveVolumeResolver::is_safe_relative_path(request.source_path)) {
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        return result;
    }
    const std::shared_ptr<ArchiveCancellationToken> operation =
        register_operation(request.operation_token);
    const OpenArchiveContext context = open_for_request(
        ops_, request.source_path, password, operation.get());
    result.code = context.code;
    if (context.code != ARCHIVE_EXTRACT_OK) {
        if (context.callback && context.callback->password_requested() &&
                password && password->is_present())
            result.code = ARCHIVE_EXTRACT_WRONG_PASSWORD;
        unregister_operation(request.operation_token);
        return result;
    }
    result.format = archive_manifest_format(archive_format_for_path(request.source_path));
    result.canonical_archive_path = request.source_path;
    result.volume_paths = context.callback->volume_paths();
    if (result.volume_paths.empty()) result.volume_paths.push_back(request.source_path);
    UInt32 item_count = 0;
    if (context.archive->GetNumberOfItems(&item_count) != S_OK || item_count > kMaxEntryCount) {
        context.archive->Close();
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        unregister_operation(request.operation_token);
        return result;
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
        bool path_ok = context.archive->GetProperty(index, kpidPath, &path_prop) == S_OK;
        if (!path_ok || !prop_string(path_prop, &entry.path) ||
                !is_safe_archive_entry_path(entry.path)) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            context.archive->Close();
            result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
            unregister_operation(request.operation_token);
            return result;
        }
        context.archive->GetProperty(index, kpidIsDir, &dir_prop);
        context.archive->GetProperty(index, kpidSize, &size_prop);
        context.archive->GetProperty(index, kpidPackSize, &pack_prop);
        context.archive->GetProperty(index, kpidEncrypted, &encrypted_prop);
        context.archive->GetProperty(index, kpidSymLink, &symlink_prop);
        context.archive->GetProperty(index, kpidHardLink, &hardlink_prop);
        context.archive->GetProperty(index, kpidNtReparse, &reparse_prop);
        prop_bool(dir_prop, &entry.is_directory);
        prop_bool(encrypted_prop, &entry.is_encrypted);
        if (prop_is_nonempty(symlink_prop) || prop_is_nonempty(hardlink_prop) ||
                prop_is_nonempty(reparse_prop) ||
                (!entry.is_directory && (!prop_u64(size_prop, &entry.unpacked_size) ||
                !prop_u64(pack_prop, &entry.packed_size)))) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            context.archive->Close();
            result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
            unregister_operation(request.operation_token);
            return result;
        }
        if (entry.unpacked_size > kMaxEntryUnpackedBytes ||
                (entry.unpacked_size > 0 &&
                 (entry.packed_size == 0 ||
                  entry.unpacked_size / entry.packed_size > kMaxExpansionRatio))) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            context.archive->Close();
            result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
            unregister_operation(request.operation_token);
            return result;
        }
        if (total_unpacked > std::numeric_limits<uint64_t>::max() - entry.unpacked_size ||
                total_unpacked + entry.unpacked_size > kMaxTotalUnpackedBytes) {
            clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
            clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
            clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
            context.archive->Close();
            result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
            unregister_operation(request.operation_token);
            return result;
        }
        total_unpacked += entry.unpacked_size;
        result.entries.push_back(entry);
        clear_prop(&path_prop); clear_prop(&dir_prop); clear_prop(&size_prop);
        clear_prop(&pack_prop); clear_prop(&encrypted_prop); clear_prop(&symlink_prop);
        clear_prop(&hardlink_prop); clear_prop(&reparse_prop);
    }
    PROPVARIANT physical_prop = {};
    if (context.archive->GetArchiveProperty(kpidPhySize, &physical_prop) != S_OK ||
            !prop_u64(physical_prop, &result.packed_bytes)) {
        result.packed_bytes = 0;
        for (std::vector<std::string>::const_iterator it = result.volume_paths.begin();
                it != result.volume_paths.end(); ++it) {
            ArchiveRemoteStat stat;
            if (ops_.stat(*it, &stat).ok() && stat.exists &&
                    result.packed_bytes <= std::numeric_limits<uint64_t>::max() - stat.size)
                result.packed_bytes += stat.size;
        }
    }
    clear_prop(&physical_prop);
    result.total_unpacked_bytes = total_unpacked;
    context.archive->Close();
    unregister_operation(request.operation_token);
    return result;
}

ArchiveExtractResult Archive7zipBridge::extract(
        const ArchiveExtractRequest &request,
        const ArchivePassword *password,
        const ArchiveCancellationToken *cancellation) const {
    ArchiveExtractResult result;
    if (request.entry_indexes.size() != request.destination_paths.size() ||
            request.entry_indexes.size() != request.conflict_modes.size() ||
            !ArchiveVolumeResolver::is_safe_relative_path(request.source_path) ||
            !is_safe_directory_path(request.destination_directory)) {
        result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
        return result;
    }
    std::set<uint32_t> indexes;
    for (size_t index = 0; index < request.entry_indexes.size(); ++index) {
        if (!indexes.insert(request.entry_indexes[index]).second ||
                !is_safe_target_path(request.destination_paths[index]) ||
                !is_safe_directory_path(request.destination_directory) ||
                !path_is_within(request.destination_directory, request.destination_paths[index]) ||
                request.conflict_modes[index] < 0 || request.conflict_modes[index] > 1) {
            result.code = ARCHIVE_EXTRACT_INVALID_REQUEST;
            return result;
        }
    }
    const std::shared_ptr<ArchiveCancellationToken> operation =
        register_operation(request.operation_token);
    if (cancellation && cancellation->is_canceled()) operation->cancel();
    const OpenArchiveContext context = open_for_request(
        ops_, request.source_path, password, operation.get());
    if (context.code != ARCHIVE_EXTRACT_OK) {
        result.code = context.code;
        if (context.callback && context.callback->password_requested() &&
                password && password->is_present())
            result.code = ARCHIVE_EXTRACT_WRONG_PASSWORD;
        unregister_operation(request.operation_token);
        return result;
    }
    std::vector<UInt32> sorted_indexes(request.entry_indexes.begin(), request.entry_indexes.end());
    std::sort(sorted_indexes.begin(), sorted_indexes.end());
    ArchiveExtractCallback *callback = new ArchiveExtractCallback(
        ops_, context.archive, request, password, operation.get());
    CMyComPtr<IArchiveExtractCallback> callback_holder;
    callback_holder = static_cast<IArchiveExtractCallback *>(callback);
    const HRESULT extract_result = context.archive->Extract(
        sorted_indexes.empty() ? nullptr : sorted_indexes.data(),
        static_cast<UInt32>(sorted_indexes.size()), 0, callback);
    if (extract_result != S_OK && callback->failure_code() == ARCHIVE_EXTRACT_OK) {
        const int failure = operation->is_canceled()
            ? static_cast<int>(ARCHIVE_REMOTE_CANCELED)
            : static_cast<int>(ARCHIVE_EXTRACT_INVALID_REQUEST);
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

uint64_t Archive7zipBridge::progress() {
    return g_progress.load();
}

uint64_t Archive7zipBridge::total() {
    return g_total.load();
}

}  // namespace archive
