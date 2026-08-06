#include "archive_7zip_create.h"

#include "archive_utf8.h"

#include "third_party/7zip/CPP/7zip/Archive/IArchive.h"
#include "third_party/7zip/CPP/7zip/IPassword.h"
#include "third_party/7zip/CPP/7zip/PropID.h"
#include "third_party/7zip/CPP/Common/MyCom.h"
#include "third_party/7zip/CPP/Windows/PropVariant.h"

#include <algorithm>
#include <cstring>
#include <limits>
#include <memory>
#include <string>
#include <vector>

extern "C" {
HRESULT CreateArchiver(const GUID* clsid, const GUID* iid, void** out_object);
HRESULT GetNumberOfFormats(UInt32* num_formats);
HRESULT GetHandlerProperty2(UInt32 format_index, PROPID property_id, PROPVARIANT* value);
}

namespace archive {
namespace {

const int kSeekSet = 0;
const int kSeekCurrent = 1;
const int kSeekEnd = 2;
const size_t kMaxEntries = 20000;
const uint32_t kMaxVolumes = 999;

HRESULT hresult_from_remote(int code) {
    if (code == ARCHIVE_REMOTE_OK) return S_OK;
    if (code == ARCHIVE_REMOTE_CANCELED) return E_ABORT;
    if (code == ARCHIVE_REMOTE_PROTOCOL) return E_INVALIDARG;
    return E_FAIL;
}

void clear_prop(PROPVARIANT* value) {
    if (value) NWindows::NCOM::PropVariant_Clear(value);
}

bool utf8_to_wide(const std::string& value, std::vector<wchar_t>* output) {
    if (!output) return false;
    output->clear();
    for (size_t index = 0; index < value.size();) {
        const unsigned char first = static_cast<unsigned char>(value[index++]);
        uint32_t code = 0;
        size_t continuation = 0;
        if (first < 0x80) {
            code = first;
        } else if ((first & 0xe0) == 0xc0) {
            code = first & 0x1f;
            continuation = 1;
        } else if ((first & 0xf0) == 0xe0) {
            code = first & 0x0f;
            continuation = 2;
        } else if ((first & 0xf8) == 0xf0) {
            code = first & 0x07;
            continuation = 3;
        } else {
            return false;
        }
        if (index + continuation > value.size()) return false;
        for (size_t count = 0; count < continuation; ++count) {
            const unsigned char next = static_cast<unsigned char>(value[index++]);
            if ((next & 0xc0) != 0x80) return false;
            code = (code << 6) | (next & 0x3f);
        }
        if (code > 0x10ffff || (code >= 0xd800 && code <= 0xdfff)) return false;
        output->push_back(static_cast<wchar_t>(code));
    }
    return true;
}

BSTR bstr_from_utf8(const std::string& value) {
    std::vector<wchar_t> wide;
    if (!utf8_to_wide(value, &wide)) return nullptr;
    BSTR result = SysAllocStringLen(wide.empty() ? nullptr : wide.data(),
                                    static_cast<UINT>(wide.size()));
    std::fill(wide.begin(), wide.end(), static_cast<wchar_t>(0));
    return result;
}

BSTR bstr_from_password(const ArchivePassword* password) {
    if (!password || !password->is_present()) return nullptr;
    std::vector<wchar_t> value(password->size());
    const uint16_t* source = password->data();
    for (size_t index = 0; index < value.size(); ++index)
        value[index] = static_cast<wchar_t>(source[index]);
    BSTR result = SysAllocStringLen(value.empty() ? nullptr : value.data(),
                                    static_cast<UINT>(value.size()));
    std::fill(value.begin(), value.end(), static_cast<wchar_t>(0));
    return result;
}

bool safe_entry(const ArchiveCreateEntry& entry) {
    if (entry.archive_path.empty() || entry.archive_path.front() == '/' ||
            entry.archive_path.back() == '/' || entry.archive_path.find("//") != std::string::npos)
        return false;
    if (entry.archive_path.size() > 1024) return false;
    size_t depth = 0;
    size_t start = 0;
    while (start < entry.archive_path.size()) {
        const size_t slash = entry.archive_path.find('/', start);
        const std::string segment = entry.archive_path.substr(
            start, slash == std::string::npos ? std::string::npos : slash - start);
        if (segment.empty() || segment == "." || segment == ".." ||
                segment.size() > 255 ||
                segment.find_first_of("\\:") != std::string::npos ||
                segment.back() == '.' || segment.back() == ' ')
            return false;
        if (!archive_utf8_component_is_safe(segment)) return false;
        ++depth;
        if (depth > 64) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    if (!entry.identity_available || entry.index_number == 0 ||
            entry.storage_identity.size() != 64 ||
            entry.storage_identity.find_first_not_of("0123456789abcdef") != std::string::npos)
        return false;
    return entry.size <= std::numeric_limits<uint64_t>::max();
}

class ArchiveCreateInputStream;

Z7_CLASS_IMP_COM_1(ArchiveCreateInputStream, ISequentialInStream)
    ArchiveRemoteFileOps& ops_;
    std::string path_;
    const ArchiveCancellationToken* cancellation_;
    ArchiveRemoteHandle handle_;
    uint64_t position_;
    uint64_t size_;
public:
    ArchiveCreateInputStream(
            ArchiveRemoteFileOps& ops,
        const ArchiveCreateEntry& entry,
            const ArchiveCancellationToken* cancellation)
        : ops_(ops), path_(entry.source_path), cancellation_(cancellation),
          handle_(kArchiveRemoteInvalidHandle), position_(0), size_(entry.size),
          request_identity_available_(entry.identity_available),
          request_index_(entry.index_number),
          request_storage_identity_(entry.storage_identity),
          request_mtime_available_(entry.mtime_available),
          request_mtime_ticks_(entry.mtime_ticks_since_1601),
          request_change_time_available_(entry.change_time_available),
          request_change_time_ticks_(entry.change_time_ticks_since_1601) {}

    ~ArchiveCreateInputStream() {
        if (handle_ != kArchiveRemoteInvalidHandle) ops_.close(&handle_);
    }

    ArchiveRemoteStatus open() {
        if (cancellation_ && cancellation_->is_canceled())
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_CANCELED);
        ArchiveRemoteStat stat;
        ArchiveRemoteStatus stat_status = ops_.stat(path_, &stat);
        if (!stat_status.ok()) return stat_status;
        if (!stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
                stat.size != size_ ||
                (request_identity_available_ &&
                    (!stat.identity_available || stat.index_number != request_index_)) ||
                stat.storage_identity != request_storage_identity_ ||
                (request_mtime_available_ &&
                    (!stat.mtime_available || stat.mtime_ticks_since_1601 != request_mtime_ticks_)) ||
                (request_change_time_available_ &&
                    (!stat.change_time_available ||
                        stat.change_time_ticks_since_1601 != request_change_time_ticks_)))
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
        ArchiveRemoteStatus open_status = ops_.open(path_, ARCHIVE_REMOTE_OPEN_READ, &handle_);
        if (!open_status.ok()) return open_status;
        ArchiveRemoteStat handle_stat;
        const ArchiveRemoteStatus handle_status = ops_.stat_handle(handle_, &handle_stat);
        if (!handle_status.ok() || !handle_stat.exists ||
                handle_stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
                handle_stat.size != size_ ||
                (request_identity_available_ &&
                    (!handle_stat.identity_available || handle_stat.index_number != request_index_)) ||
                handle_stat.storage_identity != request_storage_identity_ ||
                (request_mtime_available_ &&
                    (!handle_stat.mtime_available ||
                        handle_stat.mtime_ticks_since_1601 != request_mtime_ticks_)) ||
                (request_change_time_available_ &&
                    (!handle_stat.change_time_available ||
                        handle_stat.change_time_ticks_since_1601 != request_change_time_ticks_)))
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
        return ArchiveRemoteStatus();
    }

private:
    bool request_identity_available_;
    uint64_t request_index_;
    std::string request_storage_identity_;
    bool request_mtime_available_;
    uint64_t request_mtime_ticks_;
    bool request_change_time_available_;
    uint64_t request_change_time_ticks_;
};

Z7_COM7F_IMF(ArchiveCreateInputStream::Read(
        void* data, UInt32 size, UInt32* processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    if (handle_ == kArchiveRemoteInvalidHandle) return E_FAIL;
    if (cancellation_ && cancellation_->is_canceled()) return E_ABORT;
    if (position_ >= size_) return S_OK;
    const uint64_t remaining = size_ - position_;
    const size_t request = static_cast<size_t>(std::min<uint64_t>(remaining, size));
    size_t actual = 0;
    const ArchiveRemoteStatus status = ops_.pread(
        handle_, static_cast<uint8_t*>(data), request, position_, &actual);
    if (!status.ok()) return hresult_from_remote(status.code);
    if (actual > request) return E_FAIL;
    position_ += actual;
    *processedSize = static_cast<UInt32>(actual);
    return S_OK;
}

class ArchiveSplitOutputStream;

Z7_CLASS_IMP_COM_2(ArchiveSplitOutputStream, IOutStream, IStreamGetSize)
    ArchiveRemoteFileOps& ops_;
    std::vector<std::string> paths_;
    uint64_t volume_size_;
    const ArchiveCancellationToken* cancellation_;
    std::vector<ArchiveRemoteHandle> handles_;
    std::vector<bool> opened_;
    uint64_t position_;
    uint64_t length_;
    int error_code_;
public:
    ArchiveSplitOutputStream(
            ArchiveRemoteFileOps& ops,
            const std::vector<std::string>& paths,
            uint64_t volume_size,
            const ArchiveCancellationToken* cancellation)
        : ops_(ops), paths_(paths), volume_size_(volume_size), cancellation_(cancellation),
          handles_(paths.size(), kArchiveRemoteInvalidHandle), opened_(paths.size(), false),
          position_(0), length_(0), error_code_(ARCHIVE_REMOTE_OK) {}

    ~ArchiveSplitOutputStream() {
        for (size_t index = 0; index < handles_.size(); ++index) {
            if (handles_[index] != kArchiveRemoteInvalidHandle) ops_.close(&handles_[index]);
        }
    }

    int error_code() const { return error_code_; }
    uint64_t length() const { return length_; }
    std::vector<std::string> opened_paths() const {
        std::vector<std::string> result;
        for (size_t index = 0; index < paths_.size(); ++index)
            if (opened_[index]) result.push_back(paths_[index]);
        return result;
    }

private:
    bool locate(uint64_t position, size_t* index, uint64_t* offset) const {
        if (!index || !offset) return false;
        if (volume_size_ == 0) {
            *index = 0;
            *offset = position;
            return true;
        }
        *index = static_cast<size_t>(position / volume_size_);
        *offset = position % volume_size_;
        return *index < paths_.size() && *index < kMaxVolumes;
    }

    bool open_volume(size_t index) {
        if (index >= paths_.size()) {
            error_code_ = ARCHIVE_REMOTE_TOO_MANY_VOLUMES;
            return false;
        }
        if (opened_[index]) return handles_[index] != kArchiveRemoteInvalidHandle;
        if (cancellation_ && cancellation_->is_canceled()) {
            error_code_ = ARCHIVE_REMOTE_CANCELED;
            return false;
        }
        const ArchiveRemoteStatus status = ops_.open(
            paths_[index], ARCHIVE_REMOTE_OPEN_WRITE | ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE,
            &handles_[index]);
        if (!status.ok()) {
            error_code_ = status.code;
            return false;
        }
        opened_[index] = true;
        return true;
    }

public:
    HRESULT Write(const void* data, UInt32 size, UInt32* processedSize) throw() override;
};

Z7_COM7F_IMF(ArchiveSplitOutputStream::Write(
        const void* data, UInt32 size, UInt32* processedSize))
{
    if (!processedSize || (!data && size != 0)) return E_INVALIDARG;
    *processedSize = 0;
    if (error_code_ != ARCHIVE_REMOTE_OK) return hresult_from_remote(error_code_);
    if (cancellation_ && cancellation_->is_canceled()) {
        error_code_ = ARCHIVE_REMOTE_CANCELED;
        return E_ABORT;
    }
    const uint8_t* bytes = static_cast<const uint8_t*>(data);
    uint32_t completed = 0;
    while (completed < size) {
        size_t volume_index = 0;
        uint64_t volume_offset = 0;
        if (!locate(position_, &volume_index, &volume_offset)) {
            error_code_ = ARCHIVE_REMOTE_TOO_MANY_VOLUMES;
            return hresult_from_remote(error_code_);
        }
        if (!open_volume(volume_index)) return hresult_from_remote(error_code_);
        uint64_t room = static_cast<uint64_t>(size - completed);
        if (volume_size_ != 0) room = std::min(room, volume_size_ - volume_offset);
        if (room == 0) {
            ++volume_index;
            position_ = static_cast<uint64_t>(volume_index) * volume_size_;
            continue;
        }
        size_t actual = 0;
        const ArchiveRemoteStatus status = ops_.write(
            handles_[volume_index], bytes + completed, static_cast<size_t>(room),
            volume_offset, &actual);
        if (!status.ok()) {
            error_code_ = status.code;
            return hresult_from_remote(error_code_);
        }
        if (actual == 0 || actual > room) {
            error_code_ = ARCHIVE_REMOTE_PROTOCOL;
            return E_FAIL;
        }
        completed += static_cast<uint32_t>(actual);
        position_ += actual;
        length_ = std::max(length_, position_);
    }
    *processedSize = completed;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveSplitOutputStream::Seek(
        Int64 offset, UInt32 seekOrigin, UInt64* newPosition))
{
    Int64 base = 0;
    if (seekOrigin == STREAM_SEEK_SET) base = 0;
    else if (seekOrigin == STREAM_SEEK_CUR) base = static_cast<Int64>(position_);
    else if (seekOrigin == STREAM_SEEK_END) base = static_cast<Int64>(length_);
    else return E_INVALIDARG;
    if (offset < 0 && base < -offset) return HRESULT_WIN32_ERROR_NEGATIVE_SEEK;
    const Int64 result = base + offset;
    if (result < 0) return HRESULT_WIN32_ERROR_NEGATIVE_SEEK;
    position_ = static_cast<uint64_t>(result);
    if (newPosition) *newPosition = position_;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveSplitOutputStream::SetSize(UInt64 newSize))
{
    (void)newSize;
    return E_NOTIMPL;
}

Z7_COM7F_IMF(ArchiveSplitOutputStream::GetSize(UInt64* size))
{
    if (!size) return E_INVALIDARG;
    *size = length_;
    return S_OK;
}

class ArchiveCreateCallback;

Z7_CLASS_IMP_COM_2(ArchiveCreateCallback, IArchiveUpdateCallback2, ICryptoGetTextPassword2)
    ArchiveRemoteFileOps& ops_;
    const ArchiveCreateRequest& request_;
    std::vector<CMyComPtr<ISequentialInStream>> input_streams_;
    int failure_code_;
    bool password_requested_;
    uint64_t total_;
public:
    ArchiveCreateCallback(ArchiveRemoteFileOps& ops, const ArchiveCreateRequest& request)
        : ops_(ops), request_(request), input_streams_(), failure_code_(ARCHIVE_REMOTE_OK),
          password_requested_(false), total_(0) {}

    int failure_code() const { return failure_code_; }
    bool password_requested() const { return password_requested_; }

    HRESULT SetTotal(UInt64 total) throw() override;
    HRESULT SetCompleted(const UInt64* completeValue) throw() override;
    HRESULT GetUpdateItemInfo(UInt32 index, Int32* newData, Int32* newProps,
                              UInt32* indexInArchive) throw() override;
    HRESULT GetProperty(UInt32 index, PROPID propID, PROPVARIANT* value) throw() override;
    HRESULT GetStream(UInt32 index, ISequentialInStream** inStream) throw() override;
    HRESULT SetOperationResult(Int32 operationResult) throw() override;

private:
    bool entry_at(UInt32 index, const ArchiveCreateEntry** entry) const {
        if (!entry || index >= request_.entries.size()) return false;
        *entry = &request_.entries[index];
        return safe_entry(**entry);
    }
};

Z7_COM7F_IMF(ArchiveCreateCallback::SetTotal(UInt64 total))
{
    total_ = static_cast<uint64_t>(total);
    if (request_.progress_writer) request_.progress_writer(0, total_);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveCreateCallback::SetCompleted(const UInt64* completeValue))
{
    if (completeValue && request_.progress_writer) {
        request_.progress_writer(static_cast<uint64_t>(*completeValue), total_);
    }
    if (request_.cancellation && request_.cancellation->is_canceled()) {
        failure_code_ = ARCHIVE_REMOTE_CANCELED;
        return E_ABORT;
    }
    return S_OK;
}

Z7_COM7F_IMF(ArchiveCreateCallback::GetUpdateItemInfo(
        UInt32 index, Int32* newData, Int32* newProps, UInt32* indexInArchive))
{
    const ArchiveCreateEntry* entry = nullptr;
    if (!newData || !newProps || !indexInArchive || !entry_at(index, &entry)) return E_INVALIDARG;
    *newData = 1;
    *newProps = 1;
    *indexInArchive = static_cast<UInt32>(-1);
    return S_OK;
}

Z7_COM7F_IMF(ArchiveCreateCallback::GetProperty(
        UInt32 index, PROPID propID, PROPVARIANT* value))
{
    if (!value) return E_INVALIDARG;
    clear_prop(value);
    const ArchiveCreateEntry* entry = nullptr;
    if (!entry_at(index, &entry)) return E_INVALIDARG;
    switch (propID) {
        case kpidPath:
            value->bstrVal = bstr_from_utf8(entry->archive_path);
            if (!value->bstrVal) return E_OUTOFMEMORY;
            value->vt = VT_BSTR;
            return S_OK;
        case kpidIsDir:
            value->vt = VT_BOOL;
            value->boolVal = entry->is_directory ? VARIANT_TRUE : VARIANT_FALSE;
            return S_OK;
        case kpidSize:
            value->vt = VT_UI8;
            value->uhVal.QuadPart = entry->is_directory ? 0 : entry->size;
            return S_OK;
        case kpidMTime:
            if (entry->mtime_available) {
                value->vt = VT_FILETIME;
                value->filetime.dwLowDateTime = static_cast<DWORD>(
                    entry->mtime_ticks_since_1601 & 0xffffffffULL);
                value->filetime.dwHighDateTime = static_cast<DWORD>(
                    entry->mtime_ticks_since_1601 >> 32);
            }
            return S_OK;
        case kpidCTime:
            if (entry->change_time_available) {
                value->vt = VT_FILETIME;
                value->filetime.dwLowDateTime = static_cast<DWORD>(
                    entry->change_time_ticks_since_1601 & 0xffffffffULL);
                value->filetime.dwHighDateTime = static_cast<DWORD>(
                    entry->change_time_ticks_since_1601 >> 32);
            }
            return S_OK;
        default:
            value->vt = VT_EMPTY;
            return S_OK;
    }
}

Z7_COM7F_IMF(ArchiveCreateCallback::GetStream(
        UInt32 index, ISequentialInStream** inStream))
{
    if (!inStream) return E_INVALIDARG;
    *inStream = nullptr;
    const ArchiveCreateEntry* entry = nullptr;
    if (!entry_at(index, &entry)) return E_INVALIDARG;
    if (entry->is_directory) return S_OK;
    ArchiveCreateInputStream* stream = new ArchiveCreateInputStream(
        ops_, *entry, request_.cancellation);
    const ArchiveRemoteStatus status = stream->open();
    if (!status.ok()) {
        failure_code_ = status.code;
        delete stream;
        return hresult_from_remote(status.code);
    }
    CMyComPtr<ISequentialInStream> holder(static_cast<ISequentialInStream*>(stream));
    input_streams_.push_back(holder);
    *inStream = holder.Interface();
    (*inStream)->AddRef();
    return S_OK;
}

Z7_COM7F_IMF(ArchiveCreateCallback::SetOperationResult(Int32 operationResult))
{
    if (operationResult != NArchive::NExtract::NOperationResult::kOK &&
            failure_code_ == ARCHIVE_REMOTE_OK)
        failure_code_ = ARCHIVE_REMOTE_PROTOCOL;
    return operationResult == NArchive::NExtract::NOperationResult::kOK ? S_OK : E_FAIL;
}

Z7_COM7F_IMF(ArchiveCreateCallback::GetVolumeSize(UInt32 index, UInt64* size))
{
    if (!size || request_.volume_size == 0 || index >= kMaxVolumes) return E_INVALIDARG;
    *size = request_.volume_size;
    return S_OK;
}

Z7_COM7F_IMF(ArchiveCreateCallback::GetVolumeStream(
        UInt32 index, ISequentialOutStream** volumeStream))
{
    (void)index;
    (void)volumeStream;
    return E_NOTIMPL;
}

Z7_COM7F_IMF(ArchiveCreateCallback::CryptoGetTextPassword2(
        Int32* passwordIsDefined, BSTR* password))
{
    if (!passwordIsDefined || !password) return E_INVALIDARG;
    *passwordIsDefined = 0;
    *password = nullptr;
    password_requested_ = true;
    if (!request_.password || !request_.password->is_present()) return S_OK;
    *password = bstr_from_password(request_.password);
    if (!*password) return E_OUTOFMEMORY;
    *passwordIsDefined = 1;
    return S_OK;
}

bool get_seven_zip_class_id(GUID* class_id) {
    if (!class_id) return false;
    UInt32 count = 0;
    if (GetNumberOfFormats(&count) != S_OK) return false;
    for (UInt32 index = 0; index < count; ++index) {
        PROPVARIANT name = {};
        PROPVARIANT clsid = {};
        bool matched = false;
        if (GetHandlerProperty2(index, NArchive::NHandlerPropID::kName, &name) == S_OK &&
                name.vt == VT_BSTR && name.bstrVal && SysStringLen(name.bstrVal) == 2 &&
                (name.bstrVal[0] == L'7' || name.bstrVal[0] == L'z' || name.bstrVal[0] == L'Z') &&
                (name.bstrVal[1] == L'z' || name.bstrVal[1] == L'Z'))
            matched = GetHandlerProperty2(index, NArchive::NHandlerPropID::kClassID, &clsid) == S_OK &&
                clsid.vt == VT_BSTR && SysStringByteLen(clsid.bstrVal) == sizeof(GUID);
        if (matched) memcpy(class_id, clsid.bstrVal, sizeof(GUID));
        clear_prop(&name);
        clear_prop(&clsid);
        if (matched) return true;
    }
    return false;
}

}  // namespace

Archive7zipCreator::Archive7zipCreator(ArchiveRemoteFileOps& ops) : ops_(ops) {}

ArchiveCreateResult Archive7zipCreator::create(const ArchiveCreateRequest& request) const {
    ArchiveCreateResult result;
    if (request.entries.empty() || request.entries.size() > kMaxEntries ||
            request.output_paths.empty() || request.output_paths.size() > kMaxVolumes ||
            (request.volume_size != 0 && request.volume_size < 1024) ||
            (request.method != ARCHIVE_CREATE_COPY && request.method != ARCHIVE_CREATE_LZMA2)) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    for (size_t index = 0; index < request.entries.size(); ++index) {
        if (!safe_entry(request.entries[index])) {
            result.code = ARCHIVE_REMOTE_PROTOCOL;
            return result;
        }
    }
    if (request.password && !ArchivePassword::is_valid_length(request.password->size())) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    ArchiveSplitOutputStream* stream = new ArchiveSplitOutputStream(
        ops_, request.output_paths, request.volume_size, request.cancellation);
    CMyComPtr<IOutStream> stream_holder(static_cast<IOutStream*>(stream));

    GUID class_id = {};
    if (!get_seven_zip_class_id(&class_id)) {
        result.code = ARCHIVE_REMOTE_NATIVE_UNAVAILABLE;
        return result;
    }
    void* object = nullptr;
    if (CreateArchiver(&class_id, &IID_IOutArchive, &object) != S_OK || !object) {
        result.code = ARCHIVE_REMOTE_NATIVE_UNAVAILABLE;
        return result;
    }
    CMyComPtr<IOutArchive> archive;
    archive.Attach(static_cast<IOutArchive*>(object));

    CMyComPtr<ISetProperties> properties;
    archive->QueryInterface(IID_ISetProperties, reinterpret_cast<void**>(&properties));
    if (!properties) {
        result.code = ARCHIVE_REMOTE_NATIVE_UNAVAILABLE;
        return result;
    }
    const wchar_t* names[5] = {L"0", L"mt", L"s", L"he", L"hc"};
    NWindows::NCOM::CPropVariant values[5];
    values[0] = request.method == ARCHIVE_CREATE_COPY ? L"Copy" : L"LZMA2";
    values[1] = static_cast<UInt32>(1);
    values[2] = false;
    values[3] = request.encrypt_headers;
    values[4] = false;
    if (properties->SetProperties(names, values, 5) != S_OK) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }

    ArchiveCreateCallback* callback = new ArchiveCreateCallback(ops_, request);
    CMyComPtr<IArchiveUpdateCallback> callback_holder(
        static_cast<IArchiveUpdateCallback*>(callback));
    const HRESULT update_result = archive->UpdateItems(
        static_cast<ISequentialOutStream*>(stream),
        static_cast<UInt32>(request.entries.size()), callback);
    result.code = callback->failure_code();
    if (update_result != S_OK && result.code == ARCHIVE_REMOTE_OK)
        result.code = request.cancellation && request.cancellation->is_canceled()
            ? ARCHIVE_REMOTE_CANCELED : ARCHIVE_REMOTE_PROTOCOL;
    if (stream->error_code() != ARCHIVE_REMOTE_OK) result.code = stream->error_code();
    result.bytes_written = stream->length();
    result.output_paths = stream->opened_paths();
    if (result.code == ARCHIVE_REMOTE_OK && result.output_paths.empty())
        result.code = ARCHIVE_REMOTE_PROTOCOL;
    return result;
}

}  // namespace archive
