#include <jni.h>
#include <stdlib.h>
#include <stdio.h>
#include <time.h>
#include <locale.h>
#include <atomic>
#include <cstring>
#include <memory>
#include <map>
#include <set>
#include <string>
#include <vector>

#include <mpv/client.h>

#include <pthread.h>

extern "C" {
    #include <libavcodec/jni.h>
}

#include "log.h"
#include "jni_utils.h"
#include "event.h"
#include "smb_stream.h"
#include "smb_error_mapping.h"
#include "smb_text_codec.h"
#include "archive_extract.h"
#include "archive_7zip_bridge.h"
#include "archive_7zip_create.h"
#include "archive_volume_transaction.h"
#include "archive_recovery_marker.h"
#include "archive_sha256.h"
#include "archive_utf8.h"
#include "smb_text_file.h"
#include "smb_directory_handle_guard.h"
#ifdef NASPLAYER_TEST_SEAMS
#include "qa_seam.h"
#endif

#define ARRAYLEN(a) (sizeof(a)/sizeof(a[0]))

static jstring new_string_from_utf8(JNIEnv *env, const char *text) {
    if (!env || !text) return nullptr;
    std::vector<uint16_t> utf16;
    if (!smb_utf8_to_utf16(text, utf16)) return nullptr;
    return env->NewString(
        reinterpret_cast<const jchar *>(utf16.data()),
        static_cast<jsize>(utf16.size())
    );
}

/* GetStringUTFChars 返回 modified UTF-8；SMB/MPV 输入必须是标准 UTF-8。 */
static bool jstring_to_utf8(JNIEnv *env, jstring value, std::string &out) {
    out.clear();
    if (!value) return true;

    const jsize length = env->GetStringLength(value);
    const jchar *chars = env->GetStringChars(value, NULL);
    if (!chars) return false;
    const bool valid = smb_utf16_to_utf8(
        reinterpret_cast<const uint16_t *>(chars),
        static_cast<size_t>(length),
        out
    );
    env->ReleaseStringChars(value, chars);
    return valid;
}

static jstring smb_error_result(JNIEnv *env, int error_code) {
    char json[48];
    snprintf(json, sizeof(json), "{\"errorCode\":%d}", error_code);
    return new_string_from_utf8(env, json);
}

static std::string archive_json_escape(const std::string &value) {
    static const char hex[] = "0123456789abcdef";
    std::string result;
    result.reserve(value.size() + 8);
    for (std::string::const_iterator it = value.begin(); it != value.end(); ++it) {
        const unsigned char ch = static_cast<unsigned char>(*it);
        switch (ch) {
            case '"': result += "\\\""; break;
            case '\\': result += "\\\\"; break;
            case '\b': result += "\\b"; break;
            case '\f': result += "\\f"; break;
            case '\n': result += "\\n"; break;
            case '\r': result += "\\r"; break;
            case '\t': result += "\\t"; break;
            default:
                if (ch < 0x20) {
                    result += "\\u00";
                    result.push_back(hex[ch >> 4]);
                    result.push_back(hex[ch & 0x0f]);
                } else {
                    result.push_back(static_cast<char>(ch));
                }
        }
    }
    return result;
}

static void archive_append_json_string(std::string &json, const std::string &value) {
    json += "\"";
    json += archive_json_escape(value);
    json += "\"";
}

static std::string archive_index_hex(uint64_t value) {
    const char digits[] = "0123456789abcdef";
    std::string result(16, '0');
    for (size_t index = 0; index < result.size(); ++index)
        result[index] = digits[(value >> (60 - index * 4)) & 0xf];
    return result;
}

static jstring archive_inspect_result(JNIEnv *env, const archive::ArchiveInspectResult &result) {
    if (result.code != archive::ARCHIVE_EXTRACT_OK) {
        const std::string json = "{\"errorCode\":" + std::to_string(result.code) +
            ",\"upstreamRevision\":\"" +
            archive_json_escape(result.upstream_revision) + "\"}";
        return new_string_from_utf8(env, json.c_str());
    }
    std::string json = "{\"format\":";
    archive_append_json_string(json, result.format);
    json += ",\"canonicalArchivePath\":";
    archive_append_json_string(json, result.canonical_archive_path);
    json += ",\"volumePaths\":[";
    for (size_t index = 0; index < result.volume_paths.size(); ++index) {
        if (index > 0) json += ",";
        archive_append_json_string(json, result.volume_paths[index]);
    }
    json += "],\"volumeSnapshots\":[";
    for (size_t index = 0; index < result.volume_snapshots.size(); ++index) {
        const archive::ArchiveVolumeSnapshot &snapshot = result.volume_snapshots[index];
        const archive::ArchiveRemoteStat &stat = snapshot.stat;
        if (index > 0) json += ",";
        json += "{\"path\":";
        archive_append_json_string(json, snapshot.path);
        json += ",\"type\":" + std::to_string(stat.type);
        json += ",\"size\":" + std::to_string(stat.size);
        json += ",\"fileIdentity\":";
        archive_append_json_string(json, archive_index_hex(stat.index_number));
        json += ",\"storageIdentity\":";
        archive_append_json_string(json, stat.storage_identity);
        json += ",\"mtimeTicksAvailable\":";
        json += stat.mtime_available ? "true" : "false";
        json += ",\"mtimeTicks\":" + std::to_string(stat.mtime_ticks_since_1601);
        json += ",\"changeTimeTicksAvailable\":";
        json += stat.change_time_available ? "true" : "false";
        json += ",\"changeTimeTicks\":" + std::to_string(stat.change_time_ticks_since_1601);
        json += "}";
    }
    json += "],\"packedBytes\":" + std::to_string(result.packed_bytes);
    json += ",\"totalUnpackedBytes\":" + std::to_string(result.total_unpacked_bytes);
    json += ",\"entries\":[";
    for (size_t index = 0; index < result.entries.size(); ++index) {
        const archive::ArchiveEntryMetadata &entry = result.entries[index];
        if (index > 0) json += ",";
        json += "{\"index\":" + std::to_string(entry.index) + ",\"path\":";
        archive_append_json_string(json, entry.path);
        json += ",\"directory\":";
        json += entry.is_directory ? "true" : "false";
        json += ",\"unpackedBytes\":" + std::to_string(entry.unpacked_size);
        json += ",\"packedBytes\":" + std::to_string(entry.packed_size);
        json += ",\"encrypted\":";
        json += entry.is_encrypted ? "true" : "false";
        json += "}";
    }
    json += "]}";
    return new_string_from_utf8(env, json.c_str());
}

static jstring archive_extract_result(JNIEnv *env, const archive::ArchiveExtractResult &result) {
    if (result.code != archive::ARCHIVE_EXTRACT_OK) {
        const std::string json = "{\"errorCode\":" + std::to_string(result.code) + "}";
        return new_string_from_utf8(env, json.c_str());
    }
    std::string json = "{\"code\":0,\"committedItems\":" +
        std::to_string(result.committed_items) + ",\"committedBytes\":" +
        std::to_string(result.committed_bytes) + ",\"residualPaths\":[";
    for (size_t index = 0; index < result.residual_paths.size(); ++index) {
        if (index > 0) json += ",";
        archive_append_json_string(json, result.residual_paths[index]);
    }
    json += "]}";
    return new_string_from_utf8(env, json.c_str());
}

static bool archive_path_is_safe(const std::string &path) {
    if (path.empty() || path.size() > 4095 || path.find('\\') != std::string::npos ||
        path.find('\0') != std::string::npos || path.find(':') != std::string::npos ||
        path.find("//") != std::string::npos || path.back() == '/') {
        return false;
    }
    std::string::size_type start = path.front() == '/' ? 1 : 0;
    if (start == path.size()) return false;
    while (start <= path.size()) {
        const std::string::size_type slash = path.find('/', start);
        const std::string segment = path.substr(
            start, slash == std::string::npos ? std::string::npos : slash - start);
        if (segment.empty() || segment == "." || segment == ".." ||
                segment.size() > 255 || segment.back() == '.' || segment.back() == ' ') return false;
        if (!archive::archive_utf8_component_is_safe(segment)) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return true;
}

static bool archive_path_is_within(const std::string &directory, const std::string &candidate) {
    std::string base = directory;
    std::string path = candidate;
    while (!base.empty() && base.front() == '/') base.erase(base.begin());
    while (!base.empty() && base.back() == '/') base.pop_back();
    while (!path.empty() && path.front() == '/') path.erase(path.begin());
    while (!path.empty() && path.back() == '/') path.pop_back();
    return !path.empty() && (base.empty() || path == base ||
        (path.size() > base.size() && path.compare(0, base.size(), base) == 0 &&
         path[base.size()] == '/'));
}

static std::unique_ptr<archive::ArchivePassword> archive_password_from_java(
        JNIEnv *env, jcharArray value) {
    if (!value) return std::unique_ptr<archive::ArchivePassword>();
    const jsize length = env->GetArrayLength(value);
    jchar *chars = env->GetCharArrayElements(value, nullptr);
    if (!chars) return std::unique_ptr<archive::ArchivePassword>();
    std::vector<uint16_t> copy(
        reinterpret_cast<const uint16_t *>(chars),
        reinterpret_cast<const uint16_t *>(chars) + length);
    volatile jchar *input = chars;
    for (jsize index = 0; index < length; ++index) input[index] = 0;
    env->ReleaseCharArrayElements(value, chars, 0);
    if (!archive::ArchivePassword::is_valid_length(static_cast<size_t>(length))) {
        volatile uint16_t *wiped = copy.empty() ? nullptr : copy.data();
        for (size_t index = 0; index < copy.size(); ++index) wiped[index] = 0;
        return std::unique_ptr<archive::ArchivePassword>();
    }
    std::unique_ptr<archive::ArchivePassword> password(new archive::ArchivePassword(
        copy.empty() ? nullptr : copy.data(), copy.size()));
    volatile uint16_t *wiped = copy.empty() ? nullptr : copy.data();
    for (size_t index = 0; index < copy.size(); ++index) wiped[index] = 0;
    return password;
}

static jstring archive_create_result(
        JNIEnv *env,
        int code,
        bool committed,
        uint64_t bytes_written,
        const std::vector<std::string>& output_paths,
        const std::vector<std::string>& residual_paths) {
    std::string json = "{\"code\":" + std::to_string(code) +
        ",\"committed\":" + std::string(committed ? "true" : "false") +
        ",\"bytesWritten\":" + std::to_string(bytes_written) +
        ",\"outputPaths\":[";
    for (size_t index = 0; index < output_paths.size(); ++index) {
        if (index > 0) json += ",";
        archive_append_json_string(json, output_paths[index]);
    }
    json += "],\"residualPaths\":[";
    for (size_t index = 0; index < residual_paths.size(); ++index) {
        if (index > 0) json += ",";
        archive_append_json_string(json, residual_paths[index]);
    }
    json += "]}";
    return new_string_from_utf8(env, json.c_str());
}

static void text_put_u64(std::vector<uint8_t>* output, uint64_t value) {
    for (int shift = 56; shift >= 0; shift -= 8)
        output->push_back(static_cast<uint8_t>(value >> shift));
}

static void text_put_u32(std::vector<uint8_t>* output, uint32_t value) {
    for (int shift = 24; shift >= 0; shift -= 8)
        output->push_back(static_cast<uint8_t>(value >> shift));
}

static std::vector<uint8_t> text_result_bytes(
        int code,
        bool committed,
        const archive::SmbTextFingerprint& fingerprint,
        const std::vector<uint8_t>* body,
        const std::vector<std::string>* residual_paths = nullptr) {
    std::vector<uint8_t> output;
    output.reserve(171 + (body ? body->size() : 0));
    output.push_back('T'); output.push_back('X'); output.push_back('T'); output.push_back('1');
    text_put_u32(&output, static_cast<uint32_t>(code));
    output.push_back(committed ? 1 : 0);
    output.push_back(static_cast<uint8_t>(fingerprint.type));
    uint8_t flags = 0;
    if (fingerprint.mtime_available) flags |= 1;
    if (fingerprint.change_time_available) flags |= 2;
    if (fingerprint.identity_available) flags |= 4;
    if (!fingerprint.storage_identity.empty()) flags |= 8;
    output.push_back(flags);
    text_put_u64(&output, fingerprint.size);
    text_put_u64(&output, fingerprint.mtime_available ? fingerprint.mtime_ticks : 0);
    text_put_u64(&output, fingerprint.change_time_available ? fingerprint.change_time_ticks : 0);
    text_put_u64(&output, fingerprint.identity_available ? fingerprint.index_number : 0);
    const std::string hash = fingerprint.sha256.size() == 64
        ? fingerprint.sha256 : std::string(64, '0');
    output.insert(output.end(), hash.begin(), hash.end());
    const std::string storage = fingerprint.storage_identity.size() == 64
        ? fingerprint.storage_identity : std::string(64, '0');
    output.insert(output.end(), storage.begin(), storage.end());
    if (residual_paths) {
        text_put_u32(&output, static_cast<uint32_t>(residual_paths->size()));
        for (const std::string& path : *residual_paths) {
            text_put_u32(&output, static_cast<uint32_t>(path.size()));
            output.insert(output.end(), path.begin(), path.end());
        }
    }
    if (body) output.insert(output.end(), body->begin(), body->end());
    return output;
}

static jbyteArray text_new_byte_array(JNIEnv* env, const std::vector<uint8_t>& bytes) {
    if (bytes.size() > static_cast<size_t>(INT_MAX)) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(bytes.size()));
    if (!result) return nullptr;
    if (!bytes.empty()) env->SetByteArrayRegion(
        result, 0, static_cast<jsize>(bytes.size()),
        reinterpret_cast<const jbyte*>(bytes.data()));
    return result;
}

static uint64_t text_read_u64(const uint8_t* data) {
    uint64_t value = 0;
    for (size_t index = 0; index < 8; ++index) value = (value << 8) | data[index];
    return value;
}

static bool text_fingerprint_from_java(
        JNIEnv* env, jbyteArray value, archive::SmbTextFingerprint* fingerprint,
        bool* present) {
    if (!env || !value || !fingerprint || !present || env->GetArrayLength(value) != 163)
        return false;
    std::vector<uint8_t> raw(163);
    env->GetByteArrayRegion(value, 0, 163, reinterpret_cast<jbyte*>(raw.data()));
    *fingerprint = archive::SmbTextFingerprint();
    if (raw[0] > 1) return false;
    *present = raw[0] != 0;
    if (!*present) return true;
    const int type = raw[1];
    if (type != archive::ARCHIVE_REMOTE_REGULAR_FILE || (raw[2] & 0xf0) != 0)
        return false;
    fingerprint->type = type;
    fingerprint->size = text_read_u64(raw.data() + 3);
    fingerprint->mtime_available = (raw[2] & 1) != 0;
    fingerprint->mtime_ticks = text_read_u64(raw.data() + 11);
    fingerprint->change_time_available = (raw[2] & 2) != 0;
    fingerprint->change_time_ticks = text_read_u64(raw.data() + 19);
    fingerprint->identity_available = (raw[2] & 4) != 0;
    fingerprint->index_number = text_read_u64(raw.data() + 27);
    fingerprint->sha256.assign(reinterpret_cast<const char*>(raw.data() + 35), 64);
    fingerprint->storage_identity.assign(reinterpret_cast<const char*>(raw.data() + 99), 64);
    if ((raw[2] & 8) == 0) fingerprint->storage_identity.clear();
    const std::string zero_hash(64, '0');
    if ((!fingerprint->mtime_available && fingerprint->mtime_ticks != 0) ||
            (!fingerprint->change_time_available && fingerprint->change_time_ticks != 0) ||
            (!fingerprint->identity_available && fingerprint->index_number != 0) ||
            !fingerprint->identity_available || fingerprint->index_number == 0 ||
            fingerprint->sha256.find_first_not_of("0123456789abcdef") != std::string::npos ||
            (!fingerprint->storage_identity.empty() &&
                (fingerprint->storage_identity.find_first_not_of("0123456789abcdef") != std::string::npos ||
                 fingerprint->storage_identity == zero_hash)) ||
            (fingerprint->storage_identity.empty() &&
                std::string(reinterpret_cast<const char*>(raw.data() + 99), 64) != zero_hash))
        return false;
    return true;
}

static bool text_directory_expectation_from_java(
        JNIEnv *env,
        jstring parent_index_value,
        jstring parent_storage_value,
        archive::SmbDirectoryGuardExpectation *expectation) {
    if (!env || !parent_index_value || !parent_storage_value || !expectation)
        return false;
    std::string index;
    std::string storage;
    if (!jstring_to_utf8(env, parent_index_value, index) ||
            !jstring_to_utf8(env, parent_storage_value, storage) ||
            index.size() != 16 || index == "0000000000000000" ||
            storage.size() != 64 ||
            index.find_first_not_of("0123456789abcdef") != std::string::npos ||
            storage.find_first_not_of("0123456789abcdef") != std::string::npos)
        return false;
    *expectation = archive::SmbDirectoryGuardExpectation();
    expectation->index_available = true;
    for (std::string::const_iterator it = index.begin(); it != index.end(); ++it) {
        expectation->index_number = (expectation->index_number << 4) |
            static_cast<uint64_t>(*it >= 'a' ? *it - 'a' + 10 : *it - '0');
    }
    expectation->storage_identity = storage;
    return expectation->index_number != 0;
}

static bool read_utf8_string_array(
        JNIEnv *env, jobjectArray values, jsize count, std::vector<std::string> *output) {
    if (!env || !values || !output || count < 0) return false;
    output->clear();
    output->reserve(static_cast<size_t>(count));
    for (jsize index = 0; index < count; ++index) {
        jstring value = static_cast<jstring>(env->GetObjectArrayElement(values, index));
        std::string utf8;
        const bool valid = value && jstring_to_utf8(env, value, utf8);
        if (value) env->DeleteLocalRef(value);
        if (!valid) return false;
        output->push_back(utf8);
    }
    return true;
}

static bool is_lower_hex(const std::string &value, size_t bytes) {
    if (value.size() != bytes * 2) return false;
    return value.find_first_not_of("0123456789abcdef") == std::string::npos;
}

static jstring recovery_marker_result(
        JNIEnv *env, int code, const std::string &marker_sha256) {
    std::string json = "{\"code\":" + std::to_string(code) +
        ",\"markerSha256\":";
    archive_append_json_string(json, marker_sha256);
    json += "}";
    return new_string_from_utf8(env, json.c_str());
}

static jstring recovery_outcome_result(
        JNIEnv *env, const archive::ArchiveRecoveryOutcome &outcome) {
    std::string json = "{\"code\":" + std::to_string(outcome.code) +
        ",\"residualPaths\":[";
    for (size_t index = 0; index < outcome.residual_paths.size(); ++index) {
        if (index != 0) json += ",";
        archive_append_json_string(json, outcome.residual_paths[index]);
    }
    json += "]}";
    return new_string_from_utf8(env, json.c_str());
}

static bool authorize_recovery_marker(
        JNIEnv *env,
        const std::string &token,
        const std::string &marker_sha256,
        int phase,
        uint64_t generation) {
    if (!env || token.empty() || marker_sha256.size() != 64) return false;
    jclass app_class = env->FindClass("is/xyz/mpv/MpvApp");
    if (!app_class) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return false;
    }
    const jmethodID method = env->GetStaticMethodID(
        app_class, "authorizeRecoveryMarker", "(Ljava/lang/String;Ljava/lang/String;IJ)I");
    if (!method) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(app_class);
        return false;
    }
    jstring jtoken = new_string_from_utf8(env, token.c_str());
    jstring jsha = new_string_from_utf8(env, marker_sha256.c_str());
    if (!jtoken || !jsha) {
        if (jtoken) env->DeleteLocalRef(jtoken);
        if (jsha) env->DeleteLocalRef(jsha);
        env->DeleteLocalRef(app_class);
        return false;
    }
    const jint code = env->CallStaticIntMethod(
        app_class, method, jtoken, jsha, static_cast<jint>(phase),
        static_cast<jlong>(generation));
    const bool threw = env->ExceptionCheck();
    if (threw) env->ExceptionClear();
    env->DeleteLocalRef(jtoken);
    env->DeleteLocalRef(jsha);
    env->DeleteLocalRef(app_class);
    return !threw && code == archive::ARCHIVE_REMOTE_OK;
}

static archive::ArchiveRecoveryMarkerResult write_and_authorize_recovery_marker(
        JNIEnv *env,
        archive::ArchiveRemoteFileOps &ops,
        const std::string &key_path,
        const archive::ArchiveRecoveryMarkerRequest &request) {
    archive::ArchiveRecoveryMarkerResult marker =
        archive::ArchiveRecoveryMarker::write(ops, key_path, request);
    if (marker.code != archive::ARCHIVE_REMOTE_OK) return marker;
    if (!authorize_recovery_marker(
            env, request.token, marker.marker_sha256, request.phase, request.generation)) {
        archive::ArchiveRecoveryMarker::remove(ops, request);
        marker.code = archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
        marker.created = false;
        marker.marker_sha256.clear();
    }
    return marker;
}

extern "C" {
    jni_func(void, create, jobject appctx);
    jni_func(void, init, jlong instance_owner_id);
    jni_func(void, destroy);

    jni_func(void, command, jobjectArray jarray);
    jni_func(jint, commandAsync, jobjectArray jarray, jlong reply_id);
    jni_func(jlong, loadFileWithEntryId, jobjectArray jargs);
    jni_func(void, smbSetConfig, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare);
    jni_func(jboolean, smbTestConnection, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare);
    jni_func(jstring, smbGetLastError);
    /* V1 多根管理 + 目录枚举 + B7 防护 */
    jni_func(jint, smbAddRoot, jlong jrootId, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare, jstring jsubpath);
    jni_func(void, smbRemoveRoot, jlong jrootId);
    jni_func(jint, smbSetRecoveryDirectory, jobject jappctx);
    jni_func(jstring, smbListDir, jlong jrootId, jstring jpath);
    jni_func(jstring, smbStat, jlong jrootId, jstring jpath);
    jni_func(jstring, smbSha256, jlong jrootId, jstring jpath);
    jni_func(jstring, smbGetActivePlayPath);
    jni_func(void, smbSetActivePlayPath, jlong jownerId, jstring juri);
    /* V1 文件操作 */
    jni_func(jint, smbRename, jlong jrootId, jstring joldPath, jstring jnewPath);
    jni_func(jint, smbUnlink, jlong jrootId, jstring jpath);
    jni_func(jint, smbRmdir, jlong jrootId, jstring jpath);
    jni_func(jint, smbMkdir, jlong jrootId, jstring jpath);
    jni_func(jint, smbMoveToTrash, jlong jrootId, jstring jpath, jstring jtrashPath);
    jni_func(jint, smbRestoreFromTrash, jlong jrootId, jstring jtrashPath, jstring jorigPath);
    jni_func(jint, smbPurgeFromTrash, jlong jrootId, jstring jtrashPath, jboolean jisDirectory);
    jni_func(jint, smbVerifyTrash, jlong jrootId, jstring jtrashRelPath);
    /* V1.5 文件复制 */
    jni_func(jstring, smbCopyFileResult, jlong jsrcRootId, jstring jsrcPath, jlong jdstRootId, jstring jdstPath, jint joverwrite, jlong jcopyToken);
    jni_func(void, smbCancelCopy, jlong jcopyToken);
    jni_func(jlong, smbGetCopyProgress);
    jni_func(jlong, smbGetCopyTotal);
    /* V1.8 SMB 归档契约；完整 7-Zip factory/codec 闭包接入前返回稳定阻断码。 */
    jni_func(jstring, smbInspectArchive, jlong jrootId, jstring jarchivePath, jobjectArray jvolumePaths,
             jcharArray jpassword, jlong jtoken);
    jni_func(jstring, smbVerifyArchivePassword, jlong jrootId, jstring jarchivePath,
             jobjectArray jvolumePaths, jintArray jindices, jcharArray jpassword, jlong jtoken);
    jni_func(void, smbClearArchivePasswordCancellation, jlong jtoken);
    jni_func(jstring, smbExtractArchive,
         jlong jrootId,
         jstring jarchivePath,
         jstring jdstDirectory,
         jintArray jsourceIndices,
         jobjectArray jsourceRawPaths,
         jobjectArray jsourceRelativePaths,
         jintArray jsourceTypes,
         jintArray jsourceEncryptedFlags,
         jlongArray jsourceUnpackedSizes,
         jlongArray jsourcePackedSizes,
         jobjectArray jvolumePaths,
         jintArray jvolumeTypes,
         jlongArray jvolumeSizes,
         jobjectArray jvolumeFileIdentities,
         jobjectArray jvolumeStorageIdentities,
         jintArray jvolumeMtimeFlags,
         jlongArray jvolumeMtimeTicks,
         jintArray jvolumeChangeTimeFlags,
         jlongArray jvolumeChangeTimeTicks,
         jobjectArray jdirectoryPaths,
         jintArray jdirectoryPresences,
         jintArray jdirectoryTypes,
         jobjectArray jdirectoryFileIdentities,
         jobjectArray jdirectoryStorageIdentities,
         jintArray jtargetIndices,
         jobjectArray jtargetPaths,
         jintArray jtargetModes,
         jintArray jtargetPresences,
         jintArray jtargetTypes,
         jlongArray jtargetSizes,
         jobjectArray jtargetFileIdentities,
         jobjectArray jtargetStorageIdentities,
         jintArray jtargetMtimeFlags,
         jlongArray jtargetMtimeTicks,
         jintArray jtargetChangeTimeFlags,
         jlongArray jtargetChangeTimeTicks,
         jcharArray jpassword,
         jlong jtoken);
    jni_func(void, smbCancelArchive, jlong jtoken);
    jni_func(jlong, smbGetArchiveProgress);
    jni_func(jlong, smbGetArchiveTotal);
    jni_func(jbyteArray, smbReadText, jlong jrootId, jstring jpath,
             jstring jparentDirectoryIndex, jstring jparentStorageIdentity);
    jni_func(jbyteArray, smbSaveText, jlong jrootId, jstring jpath, jbyteArray jbytes,
             jbyteArray jexpectedVersion, jbyteArray jforceVersion,
             jlong jrecoverySessionEpoch, jlong jrecoveryGeneration,
             jstring jrecoveryToken,
             jstring jparentDirectoryIndex, jstring jparentStorageIdentity);
    jni_func(jstring, smbWriteRecoveryMarker, jlong jrootId, jstring jdirectory,
             jstring jtoken, jlong jsessionEpoch, jlong jgeneration, jint jkind, jint jphase,
             jstring jstorageIdentity, jobjectArray jtemporaryPaths,
             jobjectArray jfinalPaths, jobjectArray jbackupPaths, jintArray jtypeValues,
             jintArray jcompleteFlags, jintArray jhadOriginalFlags, jlongArray jsizes,
             jlongArray jmtimeTicks, jlongArray jchangeTimeTicks,
             jobjectArray jfileIdentities, jobjectArray jsha256s, jlongArray joriginalSizes,
             jlongArray joriginalMtimeTicks, jlongArray joriginalChangeTimeTicks,
             jobjectArray joriginalFileIdentities, jobjectArray joriginalSha256s,
             jobjectArray jstorageIdentities,
             jstring jparentDirectoryIndex, jstring jparentStorageIdentity);
    jni_func(jint, smbRemoveRecoveryMarker, jlong jrootId, jstring jdirectory,
             jstring jtoken, jstring jparentDirectoryIndex, jstring jparentStorageIdentity);
    jni_func(jstring, smbRecoverRecovery, jlong jrootId, jstring jdirectory,
             jstring jtoken, jlong jsessionEpoch, jlong jgeneration, jint jkind, jint jphase,
             jstring jstorageIdentity, jstring jmarkerSha256,
             jstring jparentDirectoryIndex, jstring jparentStorageIdentity);
    jni_func(jstring, smbCreateArchive, jlong jrootId, jobjectArray jsourcePaths,
             jobjectArray jarchivePaths, jintArray jtypeValues, jlongArray jsizes,
             jlongArray jmtimeTicks, jlongArray jchangeTimeTicks,
             jobjectArray jfileIdentities,
             jobjectArray jstorageIdentities, jstring jparentDirectoryIndex,
             jstring jparentStorageIdentity,
             jobjectArray joutputPaths, jint jmethod,
             jlong jvolumeSize, jboolean jencryptHeaders, jboolean joverwrite,
             jcharArray jpassword,
             jlong jrecoverySessionEpoch, jlong jrecoveryGeneration,
             jstring jrecoveryToken,
             jlong jtoken);
};

JavaVM *g_vm;
mpv_handle *g_mpv;
std::atomic<bool> g_event_thread_request_exit(false);
std::string g_recovery_directory;

static pthread_t event_thread_id;
// Replaced only after the previous event thread has been joined in destroy().
static MpvEventContext event_thread_context{};

static bool set_recovery_directory(JNIEnv *env, jobject appctx) {
    if (!env || !appctx) return false;
    jclass context_class = env->GetObjectClass(appctx);
    if (!context_class) return false;
    jmethodID get_no_backup = env->GetMethodID(
        context_class, "getNoBackupFilesDir", "()Ljava/io/File;");
    if (!get_no_backup) {
        env->DeleteLocalRef(context_class);
        return false;
    }
    jobject no_backup = env->CallObjectMethod(appctx, get_no_backup);
    if (!no_backup) {
        env->DeleteLocalRef(context_class);
        return false;
    }
    jclass file_class = env->GetObjectClass(no_backup);
    jmethodID get_absolute_path = file_class ? env->GetMethodID(
        file_class, "getAbsolutePath", "()Ljava/lang/String;") : nullptr;
    jstring absolute = get_absolute_path ? static_cast<jstring>(
        env->CallObjectMethod(no_backup, get_absolute_path)) : nullptr;
    std::string path;
    const bool valid = jstring_to_utf8(env, absolute, path) && !path.empty();
    if (valid) g_recovery_directory = path;
    if (absolute) env->DeleteLocalRef(absolute);
    if (file_class) env->DeleteLocalRef(file_class);
    env->DeleteLocalRef(no_backup);
    env->DeleteLocalRef(context_class);
    return valid;
}

static void prepare_environment(JNIEnv *env, jobject appctx) {
    setlocale(LC_NUMERIC, "C");

    if (!env->GetJavaVM(&g_vm) && g_vm)
        av_jni_set_java_vm(g_vm, NULL);

    jobject global_appctx = env->NewGlobalRef(appctx);
    if (global_appctx)
        av_jni_set_android_app_ctx(global_appctx, NULL);

    init_methods_cache(env);

    set_recovery_directory(env, appctx);

    /* R0-8: 设置 LIBVA_DRIVERS_PATH 供 libva 查找 iHD_drv_video.so */
    jclass context_class = env->GetObjectClass(appctx);
    jmethodID get_application_info = env->GetMethodID(context_class, "getApplicationInfo", "()Landroid/content/pm/ApplicationInfo;");
    jobject app_info = env->CallObjectMethod(appctx, get_application_info);
    if (app_info) {
        jclass app_info_class = env->GetObjectClass(app_info);
        jfieldID native_lib_dir_field = env->GetFieldID(app_info_class, "nativeLibraryDir", "Ljava/lang/String;");
        jstring native_lib_dir_str = (jstring)env->GetObjectField(app_info, native_lib_dir_field);
        if (native_lib_dir_str) {
            const char *native_lib_dir = env->GetStringUTFChars(native_lib_dir_str, NULL);
            if (native_lib_dir) {
                setenv("LIBVA_DRIVERS_PATH", native_lib_dir, 1);
                setenv("LIBVA_DRIVER_NAME", "iHD", 1);
                ALOGV("prepare_environment: LIBVA_DRIVERS_PATH=%s", native_lib_dir);
                env->ReleaseStringUTFChars(native_lib_dir_str, native_lib_dir);
            }
        }
    }
}

jni_func(void, create, jobject appctx) {
    prepare_environment(env, appctx);

    if (g_mpv)
        die("mpv is already initialized");

    g_mpv = mpv_create();
    if (!g_mpv)
        die("context init failed");

    // use terminal log level but request verbose messages
    // this way --msg-level can be used to adjust later
    mpv_request_log_messages(g_mpv, "terminal-default");
    mpv_set_option_string(g_mpv, "msg-level", "all=v");
}

jni_func(void, init, jlong instance_owner_id) {
    if (!g_mpv)
        die("mpv is not created");

    if (mpv_initialize(g_mpv) < 0)
        die("mpv init failed");

    if (mpv_hook_add(g_mpv, 0, "on_before_start_file", 0) < 0)
        die("failed to register the playback entry hook");

    smb_stream_register(g_mpv);

    g_event_thread_request_exit = false;
    event_thread_context = {g_mpv, instance_owner_id};
    if (pthread_create(&event_thread_id, NULL, event_thread, &event_thread_context) != 0)
        die("thread create failed");
    pthread_setname_np(event_thread_id, "event_thread");
}

jni_func(void, destroy) {
    if (!g_mpv) {
        ALOGV("mpv destroy called but it's already destroyed");
        return;
    }

    // poke event thread and wait for it to exit
    g_event_thread_request_exit = true;
    mpv_wakeup(g_mpv);
    pthread_join(event_thread_id, NULL);

    mpv_terminate_destroy(g_mpv);
    g_mpv = NULL;
}

static bool command_arguments(JNIEnv *env, jobjectArray jarray,
                              std::vector<std::string> &storage, const char **arguments)
{
    for (size_t i = 0; i < storage.size(); ++i) {
        jstring value = (jstring)env->GetObjectArrayElement(jarray, i);
        if (!value || !jstring_to_utf8(env, value, storage[i])) {
            if (value) env->DeleteLocalRef(value);
            return false;
        }
        arguments[i] = storage[i].c_str();
        env->DeleteLocalRef(value);
    }
    return true;
}

static int run_mpv_command(JNIEnv *env, jobjectArray jarray) {
    if (!g_mpv)
        return MPV_ERROR_UNINITIALIZED;
    if (!jarray)
        return MPV_ERROR_INVALID_PARAMETER;
    const char *arguments[128] = {0};
    int len = env->GetArrayLength(jarray);
    if (len <= 0 || len >= ARRAYLEN(arguments))
        return MPV_ERROR_INVALID_PARAMETER;
    std::vector<std::string> storage(static_cast<size_t>(len));
    if (!command_arguments(env, jarray, storage, arguments))
        return MPV_ERROR_INVALID_PARAMETER;
    return mpv_command(g_mpv, arguments);
}

jni_func(void, command, jobjectArray jarray) {
    CHECK_MPV_INIT();
    run_mpv_command(env, jarray);
}

jni_func(jint, commandWithStatus, jobjectArray jarray) {
    return run_mpv_command(env, jarray);
}

jni_func(jint, commandAsync, jobjectArray jarray, jlong reply_id) {
    if (!g_mpv)
        return MPV_ERROR_UNINITIALIZED;
    if (!jarray || reply_id <= 0)
        return MPV_ERROR_INVALID_PARAMETER;

    const char *arguments[128] = {0};
    const auto len = env->GetArrayLength(jarray);
    if (len <= 0 || len >= ARRAYLEN(arguments))
        return MPV_ERROR_INVALID_PARAMETER;
    std::vector<std::string> storage(static_cast<size_t>(len));
    if (!command_arguments(env, jarray, storage, arguments))
        return MPV_ERROR_INVALID_PARAMETER;

    return mpv_command_async(g_mpv, static_cast<uint64_t>(reply_id), arguments);
}

std::mutex g_seek_entry_mutex;
std::atomic<uint64_t> g_seek_entry_epoch{0};

jni_func(jlong, playbackEntryEpoch) {
    return static_cast<jlong>(g_seek_entry_epoch.load());
}

static bool is_playing_entry(int64_t expected_id) {
    int64_t index = -1;
    if (mpv_get_property(g_mpv, "playlist-playing-pos", MPV_FORMAT_INT64, &index) < 0 || index < 0)
        return false;
    const auto property = "playlist/" + std::to_string(index);
    mpv_node entry{};
    if (mpv_get_property(g_mpv, property.c_str(), MPV_FORMAT_NODE, &entry) < 0)
        return false;
    bool playing = false;
    int64_t id = 0;
    if (entry.format == MPV_FORMAT_NODE_MAP) {
        const auto *fields = entry.u.list;
        for (int i = 0; i < fields->num; ++i) {
            const auto &value = fields->values[i];
            if (strcmp(fields->keys[i], "id") == 0 && value.format == MPV_FORMAT_INT64)
                id = value.u.int64;
            if (strcmp(fields->keys[i], "playing") == 0 && value.format == MPV_FORMAT_FLAG)
                playing = value.u.flag != 0;
        }
    }
    mpv_free_node_contents(&entry);
    return playing && id == expected_id;
}

jni_func(jint, seekForEntry, jlong entry_id, jlong entry_epoch, jobjectArray command, jlong reply_id) {
    if (!g_mpv)
        return MPV_ERROR_UNINITIALIZED;
    if (!command || entry_id <= 0 || entry_epoch <= 0 || reply_id < 0)
        return MPV_ERROR_INVALID_PARAMETER;

    const auto length = env->GetArrayLength(command);
    if (length != 1 && length != 3)
        return MPV_ERROR_INVALID_PARAMETER;
    const char *args[4] = {};
    std::vector<std::string> storage(static_cast<size_t>(length));
    if (!command_arguments(env, command, storage, args))
        return MPV_ERROR_INVALID_PARAMETER;
    const bool seek = length == 3 &&
        (storage[0] == "seek" || (storage[0] == "set" && storage[1] == "time-pos"));
    const bool delete_control = reply_id == 0 && ((length == 1 && storage[0] == "stop") ||
        (length == 3 && storage[0] == "set" && storage[1] == "pause" &&
         (storage[2] == "yes" || storage[2] == "no")));
    if (!seek && !delete_control)
        return MPV_ERROR_INVALID_PARAMETER;

    std::lock_guard<std::mutex> guard(g_seek_entry_mutex);
    if (static_cast<uint64_t>(entry_epoch) != g_seek_entry_epoch.load() || !is_playing_entry(entry_id))
        return MPV_ERROR_PROPERTY_UNAVAILABLE;
    if (reply_id == 0)
        return mpv_command(g_mpv, args);

    const int status = mpv_command_async(g_mpv, static_cast<uint64_t>(reply_id), args);
    // Do not release the next-file hook until mpv has executed this command and queued its reply.
    if (status >= 0)
        mpv_wait_async_requests(g_mpv);
    return status;
}

jni_func(jlong, loadFileWithEntryId, jobjectArray jargs) {
    const char *arguments[6] = {"loadfile"};
    if (!g_mpv || !jargs)
        return 0;
    const auto len = env->GetArrayLength(jargs);
    if (len < 1 || len > 4)
        return 0;

    std::vector<std::string> storage(static_cast<size_t>(len));
    if (!command_arguments(env, jargs, storage, arguments + 1))
        return 0;

    mpv_node result{};
    if (mpv_command_ret(g_mpv, arguments, &result) < 0)
        return 0;
    int64_t entry_id = 0;
    if (result.format == MPV_FORMAT_NODE_MAP) {
        const mpv_node_list *map = result.u.list;
        for (int i = 0; i < map->num; ++i) {
            if (strcmp(map->keys[i], "playlist_entry_id") == 0 &&
                map->values[i].format == MPV_FORMAT_INT64) {
                entry_id = map->values[i].u.int64;
                break;
            }
        }
    }
    mpv_free_node_contents(&result);
    return (jlong) entry_id;
}

static std::string recovery_key_path() {
    return g_recovery_directory.empty() ? std::string() :
        g_recovery_directory + "/recovery-registry.key";
}

jni_func(jint, smbSetRecoveryDirectory, jobject jappctx) {
    return set_recovery_directory(env, jappctx)
        ? archive::ARCHIVE_REMOTE_OK : archive::ARCHIVE_REMOTE_PROTOCOL;
}

jni_func(void, smbSetConfig, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare) {
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8)) {
        return;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;

    smb_set_config(host, port, user, pass, share);
}

jni_func(jboolean, smbTestConnection, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare) {
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8)) {
        return JNI_FALSE;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;

    int ret = smb_test_connection(host, port, user, pass, share);

    return ret ? JNI_TRUE : JNI_FALSE;
}

jni_func(jstring, smbGetLastError) {
    const char *err = smb_get_last_error();
    if (!err || !err[0]) {
        return NULL;
    }
    return new_string_from_utf8(env, err);
}

/* ============ V1 多根管理 + 目录枚举 + B7 防护 ============ */

jni_func(jint, smbAddRoot, jlong jrootId, jstring jhost, jint jport, jstring juser, jstring jpass, jstring jshare, jstring jsubpath) {
    long rootId = (long)jrootId;
    std::string host_utf8;
    std::string user_utf8;
    std::string pass_utf8;
    std::string share_utf8;
    std::string subpath_utf8;
    if (!jstring_to_utf8(env, jhost, host_utf8) ||
        !jstring_to_utf8(env, juser, user_utf8) ||
        !jstring_to_utf8(env, jpass, pass_utf8) ||
        !jstring_to_utf8(env, jshare, share_utf8) ||
        !jstring_to_utf8(env, jsubpath, subpath_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *host = jhost ? host_utf8.c_str() : NULL;
    int port = jport;
    const char *user = juser ? user_utf8.c_str() : NULL;
    const char *pass = jpass ? pass_utf8.c_str() : NULL;
    const char *share = jshare ? share_utf8.c_str() : NULL;
    const char *subpath = jsubpath ? subpath_utf8.c_str() : NULL;

    int ret = smb_add_root(rootId, host, port, user, pass, share, subpath);

    return ret;
}

jni_func(void, smbRemoveRoot, jlong jrootId) {
    long rootId = (long)jrootId;
    smb_remove_root(rootId);
}

jni_func(jstring, smbListDir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) {
        return smb_error_result(env, SMB_ERROR_PROTOCOL);
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;

    int error_code = SMB_ERROR_UNKNOWN;
    char *json = smb_list_dir(rootId, path, &error_code);

    if (!json) {
        return smb_error_result(env, error_code);
    }
    jstring result = new_string_from_utf8(env, json);
    smb_free_string(json);
    return result;
}

jni_func(jstring, smbStat, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) {
        return smb_error_result(env, SMB_ERROR_PROTOCOL);
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;

    int error_code = SMB_ERROR_UNKNOWN;
    char *json = smb_stat(rootId, path, &error_code);

    if (!json) {
        return smb_error_result(env, error_code);
    }
    jstring result = new_string_from_utf8(env, json);
    smb_free_string(json);
    return result;
}

jni_func(jstring, smbSha256, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return NULL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    char *hash = smb_sha256(rootId, path);
    if (!hash) return NULL;
    jstring result = new_string_from_utf8(env, hash);
    smb_free_string(hash);
    return result;
}

jni_func(jstring, smbGetActivePlayPath) {
    const char *path = smb_get_active_play_path();
    if (!path || !path[0]) {
        return NULL;
    }
    return new_string_from_utf8(env, path);
}

jni_func(void, smbSetActivePlayPath, jlong jownerId, jstring juri) {
    std::string uri_utf8;
    if (!jstring_to_utf8(env, juri, uri_utf8)) return;
    const char *uri = juri ? uri_utf8.c_str() : NULL;
    smb_set_active_play_path((long long)jownerId, uri);
}

/* ============ V1 文件操作 JNI 桥接 ============ */

jni_func(jint, smbRename, jlong jrootId, jstring joldPath, jstring jnewPath) {
    long rootId = (long)jrootId;
    std::string old_path_utf8;
    std::string new_path_utf8;
    if (!jstring_to_utf8(env, joldPath, old_path_utf8) ||
        !jstring_to_utf8(env, jnewPath, new_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *oldPath = joldPath ? old_path_utf8.c_str() : NULL;
    const char *newPath = jnewPath ? new_path_utf8.c_str() : NULL;
    int ret = smb_rename(rootId, oldPath, newPath);
    return ret;
}

jni_func(jint, smbUnlink, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_unlink(rootId, path);
    return ret;
}

jni_func(jint, smbRmdir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_rmdir(rootId, path);
    return ret;
}

jni_func(jint, smbMkdir, jlong jrootId, jstring jpath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *path = jpath ? path_utf8.c_str() : NULL;
    int ret = smb_mkdir(rootId, path);
    return ret;
}

jni_func(jint, smbMoveToTrash, jlong jrootId, jstring jpath, jstring jtrashPath) {
    long rootId = (long)jrootId;
    std::string path_utf8;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jpath, path_utf8) ||
        !jstring_to_utf8(env, jtrashPath, trash_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *path = jpath ? path_utf8.c_str() : NULL;
    const char *trashPath = jtrashPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_move_to_trash(rootId, path, trashPath);
    return ret;
}

jni_func(jint, smbRestoreFromTrash, jlong jrootId, jstring jtrashPath, jstring jorigPath) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    std::string orig_path_utf8;
    if (!jstring_to_utf8(env, jtrashPath, trash_path_utf8) ||
        !jstring_to_utf8(env, jorigPath, orig_path_utf8)) {
        return SMB_ERROR_PROTOCOL;
    }
    const char *trashPath = jtrashPath ? trash_path_utf8.c_str() : NULL;
    const char *origPath = jorigPath ? orig_path_utf8.c_str() : NULL;
    int ret = smb_restore_from_trash(rootId, trashPath, origPath);
    return ret;
}

jni_func(jint, smbPurgeFromTrash, jlong jrootId, jstring jtrashPath, jboolean jisDirectory) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jtrashPath, trash_path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *trashPath = jtrashPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_purge_from_trash(rootId, trashPath, jisDirectory ? 1 : 0);
    return ret;
}

jni_func(jint, smbVerifyTrash, jlong jrootId, jstring jtrashRelPath) {
    long rootId = (long)jrootId;
    std::string trash_path_utf8;
    if (!jstring_to_utf8(env, jtrashRelPath, trash_path_utf8)) return SMB_ERROR_PROTOCOL;
    const char *trashRelPath = jtrashRelPath ? trash_path_utf8.c_str() : NULL;
    int ret = smb_verify_trash(rootId, trashRelPath);
    return ret;
}

/* ============ V1.5 文件复制 JNI 桥接 ============ */

jni_func(jstring, smbCopyFileResult, jlong jsrcRootId, jstring jsrcPath, jlong jdstRootId, jstring jdstPath, jint joverwrite, jlong jcopyToken) {
    std::string src_path_utf8;
    std::string dst_path_utf8;
    if (!jstring_to_utf8(env, jsrcPath, src_path_utf8) ||
        !jstring_to_utf8(env, jdstPath, dst_path_utf8)) {
        return NULL;
    }
    const char *srcPath = jsrcPath ? src_path_utf8.c_str() : NULL;
    const char *dstPath = jdstPath ? dst_path_utf8.c_str() : NULL;
    char *result = smb_copy_file_result(
        (long)jsrcRootId,
        srcPath,
        (long)jdstRootId,
        dstPath,
        (int)joverwrite,
        (unsigned long long)jcopyToken
    );
    if (!result) return NULL;
    jstring ret = new_string_from_utf8(env, result);
    smb_free_string(result);
    return ret;
}

jni_func(void, smbCancelCopy, jlong jcopyToken) {
    smb_cancel_copy((unsigned long long)jcopyToken);
}

jni_func(jlong, smbGetCopyProgress) {
    return (jlong)smb_get_copy_progress();
}

jni_func(jlong, smbGetCopyTotal) {
    return (jlong)smb_get_copy_total();
}

static jstring inspect_smb_archive(
        JNIEnv *env, jlong jrootId, jstring jarchivePath, jobjectArray jvolumePaths,
        jintArray jindices, jcharArray jpassword, jlong jtoken) {
    const auto invalid = [&]() {
        archive::ArchiveInspectResult result;
        result.code = archive::ARCHIVE_EXTRACT_INVALID_REQUEST;
        result.upstream_revision = archive::kArchive7zipUpstreamRevision;
        return archive_inspect_result(env, result);
    };
    std::string archive_path_utf8;
    if (!jstring_to_utf8(env, jarchivePath, archive_path_utf8) ||
        !archive_path_is_safe(archive_path_utf8) || !jvolumePaths ||
        env->GetArrayLength(jvolumePaths) == 0) {
        return invalid();
    }
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(smb_create_archive_file_ops((long)jrootId));
    if (!ops) {
        archive::ArchiveInspectResult unavailable;
        unavailable.code = archive::ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE;
        unavailable.upstream_revision = archive::kArchive7zipUpstreamRevision;
        return archive_inspect_result(env, unavailable);
    }
    archive::ArchiveInspectRequest request;
    request.source_path = archive_path_utf8;
    const jsize volume_count = env->GetArrayLength(jvolumePaths);
    request.volume_paths.reserve(static_cast<size_t>(volume_count));
    for (jsize index = 0; index < volume_count; ++index) {
        jstring volume = static_cast<jstring>(env->GetObjectArrayElement(jvolumePaths, index));
        std::string path;
        const bool valid = volume && jstring_to_utf8(env, volume, path) && archive_path_is_safe(path);
        if (volume) env->DeleteLocalRef(volume);
        if (!valid) return invalid();
        request.volume_paths.push_back(path);
    }
    if (jindices) {
        const jsize count = env->GetArrayLength(jindices);
        if (count <= 0 || count > 20000) return invalid();
        std::vector<jint> indices(static_cast<size_t>(count));
        env->GetIntArrayRegion(jindices, 0, count, indices.data());
        if (env->ExceptionCheck()) return nullptr;
        for (jint index : indices) {
            if (index < 0) return invalid();
            request.encrypted_indices.push_back(static_cast<uint32_t>(index));
        }
    }
    request.operation_token = static_cast<uint64_t>(jtoken);
    const std::unique_ptr<archive::ArchivePassword> password =
        archive_password_from_java(env, jpassword);
    const archive::ArchiveInspectResult result = archive::Archive7zipBridge(*ops).inspect(
        request, password.get());
    return archive_inspect_result(env, result);
}

jni_func(jstring, smbInspectArchive, jlong jrootId, jstring jarchivePath, jobjectArray jvolumePaths,
         jcharArray jpassword, jlong jtoken) {
    return inspect_smb_archive(env, jrootId, jarchivePath, jvolumePaths, nullptr, jpassword, jtoken);
}

jni_func(jstring, smbVerifyArchivePassword, jlong jrootId, jstring jarchivePath,
         jobjectArray jvolumePaths, jintArray jindices, jcharArray jpassword, jlong jtoken) {
    if (!jindices) {
        archive::ArchiveInspectResult invalid;
        invalid.code = archive::ARCHIVE_EXTRACT_INVALID_REQUEST;
        return archive_inspect_result(env, invalid);
    }
    return inspect_smb_archive(env, jrootId, jarchivePath, jvolumePaths, jindices, jpassword, jtoken);
}

jni_func(void, smbClearArchivePasswordCancellation, jlong jtoken) {
    archive::Archive7zipBridge::clear_pending_cancellation(static_cast<uint64_t>(jtoken));
}

jni_func(jstring, smbExtractArchive,
         jlong jrootId,
         jstring jarchivePath,
         jstring jdstDirectory,
         jintArray jsourceIndices,
         jobjectArray jsourceRawPaths,
         jobjectArray jsourceRelativePaths,
         jintArray jsourceTypes,
         jintArray jsourceEncryptedFlags,
         jlongArray jsourceUnpackedSizes,
         jlongArray jsourcePackedSizes,
         jobjectArray jvolumePaths,
         jintArray jvolumeTypes,
         jlongArray jvolumeSizes,
         jobjectArray jvolumeFileIdentities,
         jobjectArray jvolumeStorageIdentities,
         jintArray jvolumeMtimeFlags,
         jlongArray jvolumeMtimeTicks,
         jintArray jvolumeChangeTimeFlags,
         jlongArray jvolumeChangeTimeTicks,
         jobjectArray jdirectoryPaths,
         jintArray jdirectoryPresences,
         jintArray jdirectoryTypes,
         jobjectArray jdirectoryFileIdentities,
         jobjectArray jdirectoryStorageIdentities,
         jintArray jtargetIndices,
         jobjectArray jtargetPaths,
         jintArray jtargetModes,
         jintArray jtargetPresences,
         jintArray jtargetTypes,
         jlongArray jtargetSizes,
         jobjectArray jtargetFileIdentities,
         jobjectArray jtargetStorageIdentities,
         jintArray jtargetMtimeFlags,
         jlongArray jtargetMtimeTicks,
         jintArray jtargetChangeTimeFlags,
         jlongArray jtargetChangeTimeTicks,
         jcharArray jpassword,
         jlong jtoken) {
    const auto invalid = [env]() {
        archive::ArchiveExtractResult result;
        result.code = archive::ARCHIVE_EXTRACT_INVALID_REQUEST;
        return archive_extract_result(env, result);
    };
    if (jrootId < 0 || jtoken <= 0 || !jarchivePath || !jdstDirectory ||
            !jsourceIndices || !jvolumePaths || !jdirectoryPaths || !jtargetIndices ||
            (jpassword && env->GetArrayLength(jpassword) > 1024)) return invalid();
    archive::ArchiveExtractRequest request;
    if (!jstring_to_utf8(env, jarchivePath, request.source_path) ||
            !jstring_to_utf8(env, jdstDirectory, request.destination_directory) ||
            !archive_path_is_safe(request.source_path) ||
            (!request.destination_directory.empty() && request.destination_directory != "/" &&
             !archive_path_is_safe(request.destination_directory))) return invalid();
    request.operation_token = static_cast<uint64_t>(jtoken);
    const auto read_ints = [env](jintArray value, jsize count, std::vector<jint>* output) {
        if (!value || env->GetArrayLength(value) != count) return false;
        output->resize(static_cast<size_t>(count));
        if (count > 0) env->GetIntArrayRegion(value, 0, count, output->data());
        return !env->ExceptionCheck();
    };
    const auto read_longs = [env](jlongArray value, jsize count, std::vector<jlong>* output) {
        if (!value || env->GetArrayLength(value) != count) return false;
        output->resize(static_cast<size_t>(count));
        if (count > 0) env->GetLongArrayRegion(value, 0, count, output->data());
        return !env->ExceptionCheck();
    };
    const auto read_strings = [env](jobjectArray value, jsize count, std::vector<std::string>* output) {
        if (!value || env->GetArrayLength(value) != count) return false;
        output->reserve(static_cast<size_t>(count));
        for (jsize index = 0; index < count; ++index) {
            jstring item = static_cast<jstring>(env->GetObjectArrayElement(value, index));
            std::string text;
            const bool valid = item && jstring_to_utf8(env, item, text);
            if (item) env->DeleteLocalRef(item);
            if (!valid || env->ExceptionCheck()) return false;
            output->push_back(text);
        }
        return true;
    };
    const auto relative_path = [](const std::string& path) {
        const size_t first = path.find_first_not_of('/');
        return first == std::string::npos ? std::string() : path.substr(first);
    };
    // presence 是显式授权；只有已证明 ABSENT 的记录可使用空身份与零版本字段。
    const auto decode_snapshot = [](const std::string& path, jint presence, jint type,
            const std::string& identity, const std::string& storage, jlong size,
            jint mtime_flag, jlong mtime_ticks, jint change_flag, jlong change_ticks,
            archive::ArchivePathSnapshot* output) {
        if ((presence != 0 && presence != 1) || (mtime_flag != 0 && mtime_flag != 1) ||
                (change_flag != 0 && change_flag != 1) || size < 0 || mtime_ticks < 0 ||
                change_ticks < 0 || (mtime_flag == 0 && mtime_ticks != 0) ||
                (change_flag == 0 && change_ticks != 0)) return false;
        output->path = path;
        output->presence = static_cast<archive::ArchivePathPresence>(presence);
        if (presence == 0) {
            return type == archive::ARCHIVE_REMOTE_OTHER && identity.empty() && storage.empty() &&
                size == 0 && mtime_flag == 0 && change_flag == 0;
        }
        if ((type != archive::ARCHIVE_REMOTE_REGULAR_FILE && type != archive::ARCHIVE_REMOTE_DIRECTORY) ||
                identity.size() != 16 || identity == "0000000000000000" ||
                identity.find_first_not_of("0123456789abcdef") != std::string::npos ||
                storage.size() != 64 || storage.find_first_not_of("0123456789abcdef") != std::string::npos)
            return false;
        archive::ArchiveRemoteStat& stat = output->stat;
        stat.exists = true;
        stat.type = type;
        stat.is_directory = type == archive::ARCHIVE_REMOTE_DIRECTORY;
        stat.identity_available = true;
        for (char digit : identity) stat.index_number = (stat.index_number << 4) |
            static_cast<uint64_t>(digit <= '9' ? digit - '0' : digit - 'a' + 10);
        stat.storage_identity = storage;
        stat.size = static_cast<uint64_t>(size);
        stat.mtime_available = mtime_flag == 1;
        stat.mtime_ticks_since_1601 = static_cast<uint64_t>(mtime_ticks);
        stat.change_time_available = change_flag == 1;
        stat.change_time_ticks_since_1601 = static_cast<uint64_t>(change_ticks);
        return true;
    };
    const jsize source_count = env->GetArrayLength(jsourceIndices);
    if (source_count < 0 || source_count > 20000) return invalid();
    std::vector<jint> sourceIndices;
    std::vector<std::string> sourceRawPaths;
    std::vector<std::string> sourceRelativePaths;
    std::vector<jint> sourceTypes;
    std::vector<jint> sourceEncryptedFlags;
    std::vector<jlong> sourceUnpackedSizes;
    std::vector<jlong> sourcePackedSizes;
    if (!read_ints(jsourceIndices, source_count, &sourceIndices) ||
            !read_strings(jsourceRawPaths, source_count, &sourceRawPaths) ||
            !read_strings(jsourceRelativePaths, source_count, &sourceRelativePaths) ||
            !read_ints(jsourceTypes, source_count, &sourceTypes) ||
            !read_ints(jsourceEncryptedFlags, source_count, &sourceEncryptedFlags) ||
            !read_longs(jsourceUnpackedSizes, source_count, &sourceUnpackedSizes) ||
            !read_longs(jsourcePackedSizes, source_count, &sourcePackedSizes)) return invalid();
    const jsize volume_count = env->GetArrayLength(jvolumePaths);
    if (volume_count <= 0) return invalid();
    std::vector<std::string> volumePaths;
    std::vector<jint> volumeTypes;
    std::vector<jlong> volumeSizes;
    std::vector<std::string> volumeFileIdentities;
    std::vector<std::string> volumeStorageIdentities;
    std::vector<jint> volumeMtimeFlags;
    std::vector<jlong> volumeMtimeTicks;
    std::vector<jint> volumeChangeTimeFlags;
    std::vector<jlong> volumeChangeTimeTicks;
    if (!read_strings(jvolumePaths, volume_count, &volumePaths) ||
            !read_ints(jvolumeTypes, volume_count, &volumeTypes) ||
            !read_longs(jvolumeSizes, volume_count, &volumeSizes) ||
            !read_strings(jvolumeFileIdentities, volume_count, &volumeFileIdentities) ||
            !read_strings(jvolumeStorageIdentities, volume_count, &volumeStorageIdentities) ||
            !read_ints(jvolumeMtimeFlags, volume_count, &volumeMtimeFlags) ||
            !read_longs(jvolumeMtimeTicks, volume_count, &volumeMtimeTicks) ||
            !read_ints(jvolumeChangeTimeFlags, volume_count, &volumeChangeTimeFlags) ||
            !read_longs(jvolumeChangeTimeTicks, volume_count, &volumeChangeTimeTicks)) return invalid();
    const jsize directory_count = env->GetArrayLength(jdirectoryPaths);
    if (directory_count <= 0 || directory_count > 1280001) return invalid();
    std::vector<std::string> directoryPaths;
    std::vector<jint> directoryPresences;
    std::vector<jint> directoryTypes;
    std::vector<std::string> directoryFileIdentities;
    std::vector<std::string> directoryStorageIdentities;
    if (!read_strings(jdirectoryPaths, directory_count, &directoryPaths) ||
            !read_ints(jdirectoryPresences, directory_count, &directoryPresences) ||
            !read_ints(jdirectoryTypes, directory_count, &directoryTypes) ||
            !read_strings(jdirectoryFileIdentities, directory_count, &directoryFileIdentities) ||
            !read_strings(jdirectoryStorageIdentities, directory_count, &directoryStorageIdentities)) return invalid();
    const jsize target_count = env->GetArrayLength(jtargetIndices);
    if (target_count < 0 || target_count > 20000) return invalid();
    std::vector<jint> targetIndices;
    std::vector<std::string> targetPaths;
    std::vector<jint> targetModes;
    std::vector<jint> targetPresences;
    std::vector<jint> targetTypes;
    std::vector<jlong> targetSizes;
    std::vector<std::string> targetFileIdentities;
    std::vector<std::string> targetStorageIdentities;
    std::vector<jint> targetMtimeFlags;
    std::vector<jlong> targetMtimeTicks;
    std::vector<jint> targetChangeTimeFlags;
    std::vector<jlong> targetChangeTimeTicks;
    if (!read_ints(jtargetIndices, target_count, &targetIndices) ||
            !read_strings(jtargetPaths, target_count, &targetPaths) ||
            !read_ints(jtargetModes, target_count, &targetModes) ||
            !read_ints(jtargetPresences, target_count, &targetPresences) ||
            !read_ints(jtargetTypes, target_count, &targetTypes) ||
            !read_longs(jtargetSizes, target_count, &targetSizes) ||
            !read_strings(jtargetFileIdentities, target_count, &targetFileIdentities) ||
            !read_strings(jtargetStorageIdentities, target_count, &targetStorageIdentities) ||
            !read_ints(jtargetMtimeFlags, target_count, &targetMtimeFlags) ||
            !read_longs(jtargetMtimeTicks, target_count, &targetMtimeTicks) ||
            !read_ints(jtargetChangeTimeFlags, target_count, &targetChangeTimeFlags) ||
            !read_longs(jtargetChangeTimeTicks, target_count, &targetChangeTimeTicks)) return invalid();
    std::map<uint32_t, size_t> source_positions;
    const std::string destination = relative_path(request.destination_directory);
    request.source_entries.reserve(static_cast<size_t>(source_count));
    for (jsize index = 0; index < source_count; ++index) {
        if (sourceIndices[index] < 0 || (sourceTypes[index] != 1 && sourceTypes[index] != 2) ||
                (sourceEncryptedFlags[index] != 0 && sourceEncryptedFlags[index] != 1) ||
                sourceUnpackedSizes[index] < 0 || sourcePackedSizes[index] < 0 ||
                sourceRawPaths[index].empty() || sourceRawPaths[index].front() == '/' ||
                !archive_path_is_safe(sourceRawPaths[index]) || !archive_path_is_safe(sourceRelativePaths[index]))
            return invalid();
        const std::string derived = destination.empty() ? sourceRawPaths[index] : destination + "/" + sourceRawPaths[index];
        if (sourceRelativePaths[index] != derived ||
                !source_positions.emplace(static_cast<uint32_t>(sourceIndices[index]), static_cast<size_t>(index)).second)
            return invalid();
        archive::ArchiveSourceEntrySnapshot source;
        source.metadata.index = static_cast<uint32_t>(sourceIndices[index]);
        source.metadata.path = sourceRawPaths[index];
        source.metadata.is_directory = sourceTypes[index] == 2;
        source.metadata.is_encrypted = sourceEncryptedFlags[index] == 1;
        source.metadata.unpacked_size = static_cast<uint64_t>(sourceUnpackedSizes[index]);
        source.metadata.packed_size = static_cast<uint64_t>(sourcePackedSizes[index]);
        source.relative_path = sourceRelativePaths[index];
        request.source_entries.push_back(source);
    }
    std::set<std::string> volume_paths;
    for (jsize index = 0; index < volume_count; ++index) {
        archive::ArchivePathSnapshot snapshot;
        if (!archive_path_is_safe(volumePaths[index]) || volumeTypes[index] != 1 ||
                !volume_paths.insert(volumePaths[index]).second ||
                !decode_snapshot(volumePaths[index], 1, volumeTypes[index], volumeFileIdentities[index],
                    volumeStorageIdentities[index], volumeSizes[index], volumeMtimeFlags[index],
                    volumeMtimeTicks[index], volumeChangeTimeFlags[index], volumeChangeTimeTicks[index], &snapshot))
            return invalid();
        archive::ArchiveVolumeSnapshot volume;
        volume.path = snapshot.path;
        volume.stat = snapshot.stat;
        request.volume_paths.push_back(volume.path);
        request.volume_snapshots.push_back(volume);
    }
    if (volume_paths.count(request.source_path) != 1) return invalid();
    std::set<std::string> directory_paths;
    for (jsize index = 0; index < directory_count; ++index) {
        archive::ArchivePathSnapshot snapshot;
        const bool root = directoryPaths[index] == "/";
        if ((!root && !archive_path_is_safe(directoryPaths[index])) ||
                !directory_paths.insert(root ? "/" : relative_path(directoryPaths[index])).second ||
                !decode_snapshot(directoryPaths[index], directoryPresences[index], directoryTypes[index],
                    directoryFileIdentities[index], directoryStorageIdentities[index], 0, 0, 0, 0, 0, &snapshot) ||
                (snapshot.presence == archive::ARCHIVE_PATH_PRESENT && snapshot.stat.type != archive::ARCHIVE_REMOTE_DIRECTORY))
            return invalid();
        if (root) request.root = snapshot;
        else request.parents.push_back(snapshot);
    }
    if (request.root.presence != archive::ARCHIVE_PATH_PRESENT) return invalid();
    for (const archive::ArchivePathSnapshot& parent : request.parents) {
        if (parent.presence == archive::ARCHIVE_PATH_PRESENT &&
                parent.stat.storage_identity != request.root.stat.storage_identity) return invalid();
    }
    std::set<uint32_t> target_indexes;
    std::set<std::string> target_paths;
    for (jsize index = 0; index < target_count; ++index) {
        if (targetIndices[index] < 0 || !archive_path_is_safe(targetPaths[index]) ||
                !archive_path_is_within(request.destination_directory, targetPaths[index]) ||
                !target_paths.insert(relative_path(targetPaths[index])).second) return invalid();
        const uint32_t native_index = static_cast<uint32_t>(targetIndices[index]);
        const auto source = source_positions.find(native_index);
        if (source == source_positions.end() || !target_indexes.insert(native_index).second) return invalid();
        archive::ArchiveTargetSnapshot target;
        target.native_index = native_index;
        target.output_path = targetPaths[index];
        target.conflict_mode = targetModes[index];
        if (!decode_snapshot(target.output_path, targetPresences[index], targetTypes[index],
                targetFileIdentities[index], targetStorageIdentities[index], targetSizes[index], targetMtimeFlags[index],
                targetMtimeTicks[index], targetChangeTimeFlags[index], targetChangeTimeTicks[index], &target.expected))
            return invalid();
        const archive::ArchiveSourceEntrySnapshot& entry = request.source_entries[source->second];
        if (target.conflict_mode == 0) {
            if (target.expected.presence == archive::ARCHIVE_PATH_PRESENT &&
                    (!entry.metadata.is_directory || target.expected.stat.type != archive::ARCHIVE_REMOTE_DIRECTORY))
                return invalid();
        } else if (target.conflict_mode == 1) {
            if (entry.metadata.is_directory || target.output_path != entry.relative_path ||
                    target.expected.presence != archive::ARCHIVE_PATH_PRESENT ||
                    target.expected.stat.type != archive::ARCHIVE_REMOTE_REGULAR_FILE) return invalid();
        } else return invalid();
        if (target.expected.presence == archive::ARCHIVE_PATH_PRESENT &&
                target.expected.stat.storage_identity != request.root.stat.storage_identity) return invalid();
        request.targets.push_back(target);
    }
    // 完整 typed 请求已独立解码；Bridge 继续校验全部前缀和源版本后才允许首写。
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) {
        archive::ArchiveExtractResult unavailable;
        unavailable.code = archive::ARCHIVE_EXTRACT_BACKEND_UNAVAILABLE;
        return archive_extract_result(env, unavailable);
    }
    const std::unique_ptr<archive::ArchivePassword> password = archive_password_from_java(env, jpassword);
    if (jpassword && (!password || env->ExceptionCheck())) return invalid();
    const archive::ArchiveExtractResult result = archive::Archive7zipBridge(*ops).extract(request, password.get(), nullptr);
    return archive_extract_result(env, result);
}

jni_func(void, smbCancelArchive, jlong jtoken) {
    archive::Archive7zipBridge::cancel(static_cast<uint64_t>(jtoken));
}

jni_func(jlong, smbGetArchiveProgress) {
    return static_cast<jlong>(archive::Archive7zipBridge::progress());
}

jni_func(jlong, smbGetArchiveTotal) {
    return static_cast<jlong>(archive::Archive7zipBridge::total());
}

jni_func(jstring, smbWriteRecoveryMarker, jlong jrootId, jstring jdirectory,
         jstring jtoken, jlong jsessionEpoch, jlong jgeneration, jint jkind, jint jphase,
         jstring jstorageIdentity, jobjectArray jtemporaryPaths,
         jobjectArray jfinalPaths, jobjectArray jbackupPaths, jintArray jtypeValues,
         jintArray jcompleteFlags, jintArray jhadOriginalFlags, jlongArray jsizes,
         jlongArray jmtimeTicks, jlongArray jchangeTimeTicks,
         jobjectArray jfileIdentities, jobjectArray jsha256s, jlongArray joriginalSizes,
         jlongArray joriginalMtimeTicks, jlongArray joriginalChangeTimeTicks,
         jobjectArray joriginalFileIdentities, jobjectArray joriginalSha256s,
         jobjectArray jstorageIdentities,
         jstring jparentDirectoryIndex, jstring jparentStorageIdentity) {
    const auto invalid = [env](int code) {
        return recovery_marker_result(env, code, "");
    };
    if (jrootId < 0 || jsessionEpoch <= 0 || jgeneration <= 0 ||
            (jkind != 1 && jkind != 2) || (jphase < 1 || jphase > 3) ||
            !jdirectory || !jtoken ||
            !jstorageIdentity || !jtemporaryPaths || !jfinalPaths || !jbackupPaths ||
            !jtypeValues || !jcompleteFlags || !jhadOriginalFlags || !jsizes ||
            !jmtimeTicks || !jchangeTimeTicks || !jfileIdentities || !jsha256s ||
            !joriginalSizes || !joriginalMtimeTicks || !joriginalChangeTimeTicks ||
            !joriginalFileIdentities || !joriginalSha256s || !jstorageIdentities ||
            !jparentDirectoryIndex || !jparentStorageIdentity) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    std::string directory;
    std::string token;
    std::string marker_storage;
    if (!jstring_to_utf8(env, jdirectory, directory) ||
            !jstring_to_utf8(env, jtoken, token) ||
            !jstring_to_utf8(env, jstorageIdentity, marker_storage) ||
            (!archive_path_is_safe(directory) && directory != "/") ||
            !is_lower_hex(token, 16) || !is_lower_hex(marker_storage, 32)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    archive::SmbDirectoryGuardExpectation expected_directory;
    if (!text_directory_expectation_from_java(
            env, jparentDirectoryIndex, jparentStorageIdentity, &expected_directory) ||
            expected_directory.storage_identity != marker_storage) {
        return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }
    const jsize entry_count = env->GetArrayLength(jtemporaryPaths);
    const size_t max_mappings = jkind == 1 ? 999U : 3U;
    if (entry_count <= 0 || static_cast<size_t>(entry_count) > max_mappings ||
            entry_count != env->GetArrayLength(jfinalPaths) ||
            entry_count != env->GetArrayLength(jbackupPaths) ||
            entry_count != env->GetArrayLength(jtypeValues) ||
            entry_count != env->GetArrayLength(jcompleteFlags) ||
            entry_count != env->GetArrayLength(jhadOriginalFlags) ||
            entry_count != env->GetArrayLength(jsizes) ||
            entry_count != env->GetArrayLength(jmtimeTicks) ||
            entry_count != env->GetArrayLength(jchangeTimeTicks) ||
            entry_count != env->GetArrayLength(jfileIdentities) ||
            entry_count != env->GetArrayLength(jsha256s) ||
            entry_count != env->GetArrayLength(joriginalSizes) ||
            entry_count != env->GetArrayLength(joriginalMtimeTicks) ||
            entry_count != env->GetArrayLength(joriginalChangeTimeTicks) ||
            entry_count != env->GetArrayLength(joriginalFileIdentities) ||
            entry_count != env->GetArrayLength(joriginalSha256s) ||
            entry_count != env->GetArrayLength(jstorageIdentities)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    std::vector<std::string> temporary_paths;
    std::vector<std::string> final_paths;
    std::vector<std::string> backup_paths;
    std::vector<std::string> file_identities;
    std::vector<std::string> sha256s;
    std::vector<std::string> original_file_identities;
    std::vector<std::string> original_sha256s;
    std::vector<std::string> storage_identities;
    if (!read_utf8_string_array(env, jtemporaryPaths, entry_count, &temporary_paths) ||
            !read_utf8_string_array(env, jfinalPaths, entry_count, &final_paths) ||
            !read_utf8_string_array(env, jbackupPaths, entry_count, &backup_paths) ||
            !read_utf8_string_array(env, jfileIdentities, entry_count, &file_identities) ||
            !read_utf8_string_array(env, jsha256s, entry_count, &sha256s) ||
            !read_utf8_string_array(env, joriginalFileIdentities, entry_count,
                &original_file_identities) ||
            !read_utf8_string_array(env, joriginalSha256s, entry_count, &original_sha256s) ||
            !read_utf8_string_array(env, jstorageIdentities, entry_count, &storage_identities)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    std::vector<jint> type_values(static_cast<size_t>(entry_count));
    std::vector<jint> complete_flags(static_cast<size_t>(entry_count));
    std::vector<jint> had_original_flags(static_cast<size_t>(entry_count));
    std::vector<jlong> sizes(static_cast<size_t>(entry_count));
    std::vector<jlong> mtime_ticks(static_cast<size_t>(entry_count));
    std::vector<jlong> change_time_ticks(static_cast<size_t>(entry_count));
    std::vector<jlong> original_sizes(static_cast<size_t>(entry_count));
    std::vector<jlong> original_mtime_ticks(static_cast<size_t>(entry_count));
    std::vector<jlong> original_change_time_ticks(static_cast<size_t>(entry_count));
    env->GetIntArrayRegion(jtypeValues, 0, entry_count, type_values.data());
    env->GetIntArrayRegion(jcompleteFlags, 0, entry_count, complete_flags.data());
    env->GetIntArrayRegion(jhadOriginalFlags, 0, entry_count, had_original_flags.data());
    env->GetLongArrayRegion(jsizes, 0, entry_count, sizes.data());
    env->GetLongArrayRegion(jmtimeTicks, 0, entry_count, mtime_ticks.data());
    env->GetLongArrayRegion(jchangeTimeTicks, 0, entry_count, change_time_ticks.data());
    env->GetLongArrayRegion(joriginalSizes, 0, entry_count, original_sizes.data());
    env->GetLongArrayRegion(joriginalMtimeTicks, 0, entry_count, original_mtime_ticks.data());
    env->GetLongArrayRegion(joriginalChangeTimeTicks, 0, entry_count,
        original_change_time_ticks.data());

    archive::ArchiveRecoveryMarkerRequest request;
    request.root_id = static_cast<uint64_t>(jrootId);
    request.directory = directory;
    request.token = token;
    request.session_epoch = static_cast<uint64_t>(jsessionEpoch);
    request.generation = static_cast<uint64_t>(jgeneration);
    request.phase = jphase;
    request.kind = jkind;
    request.storage_identity = marker_storage;
    request.mappings.reserve(static_cast<size_t>(entry_count));
    for (jsize index = 0; index < entry_count; ++index) {
        const size_t position = static_cast<size_t>(index);
        if (type_values[position] != 1 ||
                (complete_flags[position] != 0 && complete_flags[position] != 1) ||
                (had_original_flags[position] != 0 && had_original_flags[position] != 1) ||
                sizes[position] < 0 || mtime_ticks[position] < 0 ||
                change_time_ticks[position] < 0 ||
                original_sizes[position] < 0 || original_mtime_ticks[position] < 0 ||
                original_change_time_ticks[position] < 0 ||
                !archive_path_is_safe(temporary_paths[position]) ||
                !archive_path_is_safe(final_paths[position]) ||
                !archive_path_is_safe(backup_paths[position]) ||
                !is_lower_hex(file_identities[position], 8) ||
                !is_lower_hex(sha256s[position], 32) ||
                !is_lower_hex(original_file_identities[position], 8) ||
                !is_lower_hex(original_sha256s[position], 32) ||
                !is_lower_hex(storage_identities[position], 32)) {
            return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        }
        archive::ArchiveRecoveryMarkerMapping mapping;
        mapping.temporary_path = temporary_paths[position];
        mapping.final_path = final_paths[position];
        mapping.backup_path = backup_paths[position];
        mapping.wire_type = type_values[position];
        mapping.complete = complete_flags[position] != 0;
        mapping.had_original = had_original_flags[position] != 0;
        mapping.size = static_cast<uint64_t>(sizes[position]);
        mapping.mtime_ticks = static_cast<uint64_t>(mtime_ticks[position]);
        mapping.change_time_ticks = static_cast<uint64_t>(change_time_ticks[position]);
        mapping.index_number = 0;
        for (std::string::const_iterator it = file_identities[position].begin();
                it != file_identities[position].end(); ++it) {
            mapping.index_number = (mapping.index_number << 4) |
                static_cast<uint64_t>(*it >= 'a' ? *it - 'a' + 10 : *it - '0');
        }
        mapping.sha256 = sha256s[position];
        mapping.original_size = static_cast<uint64_t>(original_sizes[position]);
        mapping.original_mtime_ticks = static_cast<uint64_t>(original_mtime_ticks[position]);
        mapping.original_change_time_ticks =
            static_cast<uint64_t>(original_change_time_ticks[position]);
        mapping.original_index_number = 0;
        for (std::string::const_iterator it = original_file_identities[position].begin();
                it != original_file_identities[position].end(); ++it) {
            mapping.original_index_number = (mapping.original_index_number << 4) |
                static_cast<uint64_t>(*it >= 'a' ? *it - 'a' + 10 : *it - '0');
        }
        mapping.original_sha256 = original_sha256s[position];
        if (!mapping.complete && mapping.sha256 != std::string(64, '0')) {
            return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        }
        if (!mapping.had_original && (mapping.original_index_number != 0 ||
                mapping.original_sha256 != std::string(64, '0'))) {
            return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        }
        if (storage_identities[position] != marker_storage) {
            return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
        }
        request.mappings.push_back(mapping);
    }
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) return invalid(archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE);
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", directory, expected_directory, false);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) {
        ALOGE("smb_stream: recovery_marker stage=directory_guard code=%d kind=%d phase=%d",
              guard_result.code, jkind, jphase);
        return invalid(guard_result.code);
    }
    const std::string key_path = g_recovery_directory + "/recovery-registry.key";
    const archive::ArchiveRecoveryMarkerResult marker =
        archive::ArchiveRecoveryMarker::write(*ops, key_path, request);
    return recovery_marker_result(env, marker.code, marker.marker_sha256);
}

jni_func(jint, smbRemoveRecoveryMarker, jlong jrootId, jstring jdirectory,
         jstring jtoken, jstring jparentDirectoryIndex, jstring jparentStorageIdentity) {
    if (jrootId < 0 || !jdirectory || !jtoken) return archive::ARCHIVE_REMOTE_PROTOCOL;
    std::string directory;
    std::string token;
    if (!jstring_to_utf8(env, jdirectory, directory) ||
            !jstring_to_utf8(env, jtoken, token) ||
            (!archive_path_is_safe(directory) && directory != "/") ||
            !is_lower_hex(token, 16)) return archive::ARCHIVE_REMOTE_PROTOCOL;
    archive::SmbDirectoryGuardExpectation expected_directory;
    if (!text_directory_expectation_from_java(
            env, jparentDirectoryIndex, jparentStorageIdentity, &expected_directory))
        return archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) return archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE;
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", directory, expected_directory, false);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) return guard_result.code;
    return archive::ArchiveRecoveryMarker::remove(
        *ops, archive::ArchiveRecoveryMarkerRequest{
            static_cast<uint64_t>(jrootId), directory, token, 0, 0, 0, 0,
            expected_directory.storage_identity, {}}).code;
}

jni_func(jstring, smbRecoverRecovery, jlong jrootId, jstring jdirectory,
         jstring jtoken, jlong jsessionEpoch, jlong jgeneration, jint jkind, jint jphase,
         jstring jstorageIdentity, jstring jmarkerSha256,
         jstring jparentDirectoryIndex, jstring jparentStorageIdentity) {
    const auto invalid = [env](int code) {
        return recovery_outcome_result(env, archive::ArchiveRecoveryOutcome(code));
    };
    if (jrootId < 0 || jsessionEpoch <= 0 || jgeneration <= 0 ||
            (jkind != 1 && jkind != 2) || jphase < 1 || jphase > 3 ||
            !jdirectory || !jtoken || !jstorageIdentity || !jmarkerSha256 ||
            !jparentDirectoryIndex || !jparentStorageIdentity) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    std::string directory;
    std::string token;
    std::string storage_identity;
    std::string marker_sha256;
    if (!jstring_to_utf8(env, jdirectory, directory) ||
            !jstring_to_utf8(env, jtoken, token) ||
            !jstring_to_utf8(env, jstorageIdentity, storage_identity) ||
            !jstring_to_utf8(env, jmarkerSha256, marker_sha256) ||
            (!archive_path_is_safe(directory) && directory != "/") ||
            !is_lower_hex(token, 16) || !is_lower_hex(storage_identity, 32) ||
            !is_lower_hex(marker_sha256, 32)) {
        return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }
    archive::SmbDirectoryGuardExpectation expected_directory;
    if (!text_directory_expectation_from_java(
            env, jparentDirectoryIndex, jparentStorageIdentity, &expected_directory) ||
            expected_directory.storage_identity != storage_identity) {
        return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) return invalid(archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE);
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", directory, expected_directory, true);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) return invalid(guard_result.code);
    archive::ArchiveRecoveryMarkerRequest expected;
    expected.root_id = static_cast<uint64_t>(jrootId);
    expected.directory = directory;
    expected.token = token;
    expected.session_epoch = static_cast<uint64_t>(jsessionEpoch);
    expected.generation = static_cast<uint64_t>(jgeneration);
    expected.kind = jkind;
    expected.phase = jphase;
    expected.storage_identity = storage_identity;
#ifdef NASPLAYER_TEST_SEAMS
    const int qa_code = archive::qa::before_recover(
        *ops, directory_guard, expected, expected_directory, marker_sha256);
    if (qa_code != archive::ARCHIVE_REMOTE_OK) return invalid(qa_code);
#endif
    const archive::ArchiveRecoveryOutcome result = archive::ArchiveRecoveryMarker::recover(
        *ops, g_recovery_directory + "/recovery-registry.key", expected, marker_sha256);
    return recovery_outcome_result(env, result);
}

static bool capture_recovery_file(
        archive::ArchiveRemoteFileOps &ops,
        const std::string &path,
        archive::ArchiveRemoteStat *stat,
        std::string *sha256) {
    if (!stat || !sha256) return false;
    archive::ArchiveRemoteHandle handle = archive::kArchiveRemoteInvalidHandle;
    const archive::ArchiveRemoteStatus open_status = ops.open(
        path, archive::ARCHIVE_REMOTE_OPEN_READ | archive::ARCHIVE_REMOTE_OPEN_DELETE, &handle);
    if (!open_status.ok()) return false;
    archive::ArchiveRemoteStat first;
    const archive::ArchiveRemoteStatus first_status = ops.stat_handle(handle, &first);
    if (!first_status.ok() || first.type != archive::ARCHIVE_REMOTE_REGULAR_FILE ||
            !first.identity_available || first.index_number == 0 ||
            first.storage_identity.empty()) {
        ops.close(&handle);
        return false;
    }
    const archive::ArchiveRemoteStatus sha_status = archive::archive_sha256_handle(
        ops, handle, first.size, sha256);
    archive::ArchiveRemoteStat last;
    const archive::ArchiveRemoteStatus last_status = ops.stat_handle(handle, &last);
    const archive::ArchiveRemoteStatus close_status = ops.close(&handle);
    if (!sha_status.ok() || !last_status.ok() || !close_status.ok() ||
            last.type != first.type || last.size != first.size ||
            !last.identity_available || last.index_number != first.index_number ||
            last.storage_identity != first.storage_identity ||
            last.mtime_available != first.mtime_available ||
            (first.mtime_available && last.mtime_ticks_since_1601 != first.mtime_ticks_since_1601) ||
            last.change_time_available != first.change_time_available ||
            (first.change_time_available &&
                last.change_time_ticks_since_1601 != first.change_time_ticks_since_1601) ||
            sha256->size() != 64) return false;
    *stat = last;
    return true;
}

static bool capture_recovery_handle(
        archive::ArchiveRemoteFileOps &ops,
        archive::ArchiveRemoteHandle handle,
        const archive::ArchiveRemoteStat &expected,
        std::string *sha256) {
    if (!sha256 || handle == archive::kArchiveRemoteInvalidHandle) return false;
    archive::ArchiveRemoteStat first;
    if (!ops.stat_handle(handle, &first).ok() ||
            first.type != archive::ARCHIVE_REMOTE_REGULAR_FILE ||
            !first.identity_available || first.index_number == 0 ||
            first.storage_identity.empty() || first.size != expected.size ||
            first.index_number != expected.index_number ||
            first.storage_identity != expected.storage_identity) return false;
    if (!archive::archive_sha256_handle(ops, handle, first.size, sha256).ok()) return false;
    archive::ArchiveRemoteStat last;
    if (!ops.stat_handle(handle, &last).ok() ||
            last.type != first.type || last.size != first.size ||
            !last.identity_available || last.index_number != first.index_number ||
            last.storage_identity != first.storage_identity ||
            last.mtime_available != first.mtime_available ||
            (first.mtime_available && last.mtime_ticks_since_1601 != first.mtime_ticks_since_1601) ||
            last.change_time_available != first.change_time_available ||
            (first.change_time_available &&
                last.change_time_ticks_since_1601 != first.change_time_ticks_since_1601) ||
            sha256->size() != 64) return false;
    return true;
}

static bool build_archive_recovery_mappings(
        archive::ArchiveRemoteFileOps &ops,
        const archive::ArchiveVolumeTransaction &transaction,
        const std::vector<std::string> &created_paths,
        std::vector<archive::ArchiveRecoveryMarkerMapping> *mappings) {
    if (!mappings || created_paths.empty() ||
            created_paths.size() > archive::kArchiveMaxVolumes) return false;
    mappings->clear();
    const std::string zero_sha(64, '0');
    for (size_t index = 0; index < created_paths.size(); ++index) {
        archive::ArchiveRemoteStat temporary_stat;
        std::string temporary_sha;
        if (!capture_recovery_file(ops, created_paths[index], &temporary_stat, &temporary_sha))
            return false;
        archive::ArchiveRecoveryMarkerMapping mapping;
        mapping.temporary_path = created_paths[index];
        mapping.final_path = transaction.destination_paths()[index];
        mapping.backup_path = transaction.backup_paths()[index];
        mapping.wire_type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
        mapping.complete = true;
        mapping.had_original = transaction.destination_existed(index);
        mapping.size = temporary_stat.size;
        mapping.mtime_ticks = temporary_stat.mtime_available
            ? temporary_stat.mtime_ticks_since_1601 : 0;
        mapping.change_time_ticks = temporary_stat.change_time_available
            ? temporary_stat.change_time_ticks_since_1601 : 0;
        mapping.index_number = temporary_stat.index_number;
        mapping.sha256 = temporary_sha;
        mapping.original_size = 0;
        mapping.original_mtime_ticks = 0;
        mapping.original_change_time_ticks = 0;
        mapping.original_index_number = 0;
        mapping.original_sha256 = zero_sha;
        if (mapping.had_original) {
            const archive::ArchiveRemoteStat *original = transaction.destination_stat(index);
            if (!original || transaction.destination_handle(index) ==
                    archive::kArchiveRemoteInvalidHandle ||
                    !capture_recovery_handle(ops, transaction.destination_handle(index),
                        *original, &mapping.original_sha256) ||
                    mapping.original_sha256 == zero_sha) return false;
            mapping.original_size = original->size;
            mapping.original_mtime_ticks = original->mtime_available
                ? original->mtime_ticks_since_1601 : 0;
            mapping.original_change_time_ticks = original->change_time_available
                ? original->change_time_ticks_since_1601 : 0;
            mapping.original_index_number = original->index_number;
        }
        mappings->push_back(mapping);
    }
    return true;
}

jni_func(jstring, smbCreateArchive, jlong jrootId, jobjectArray jsourcePaths,
         jobjectArray jarchivePaths, jintArray jtypeValues, jlongArray jsizes,
         jlongArray jmtimeTicks, jlongArray jchangeTimeTicks, jobjectArray jfileIdentities,
         jobjectArray jstorageIdentities, jstring jparentDirectoryIndex,
         jstring jparentStorageIdentity, jobjectArray joutputPaths, jint jmethod,
         jlong jvolumeSize, jboolean jencryptHeaders, jboolean joverwrite,
         jcharArray jpassword,
         jlong jrecoverySessionEpoch, jlong jrecoveryGeneration,
         jstring jrecoveryToken,
         jlong jtoken) {
    const auto invalid = [env](int code) {
        return archive_create_result(env, code, false, 0, {}, {});
    };
    if (jrootId < 0 || jtoken <= 0 || !jsourcePaths || !jarchivePaths ||
            !jtypeValues || !jsizes || !jmtimeTicks || !jchangeTimeTicks || !jfileIdentities ||
            !jstorageIdentities || !jparentDirectoryIndex || !jparentStorageIdentity ||
            !joutputPaths || !jrecoveryToken ||
            ((jrecoverySessionEpoch == 0) != (jrecoveryGeneration == 0)) ||
            (jmethod != archive::ARCHIVE_CREATE_COPY &&
                jmethod != archive::ARCHIVE_CREATE_LZMA2) || jvolumeSize < 0) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    const jsize entry_count = env->GetArrayLength(jsourcePaths);
    if (entry_count <= 0 || entry_count > 20000 ||
            entry_count != env->GetArrayLength(jarchivePaths) ||
            entry_count != env->GetArrayLength(jtypeValues) ||
            entry_count != env->GetArrayLength(jsizes) ||
            entry_count != env->GetArrayLength(jmtimeTicks) ||
            entry_count != env->GetArrayLength(jchangeTimeTicks) ||
            entry_count != env->GetArrayLength(jfileIdentities) ||
            entry_count != env->GetArrayLength(jstorageIdentities)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    const jsize output_count = env->GetArrayLength(joutputPaths);
    if (output_count <= 0 || output_count > 999 ||
            (jvolumeSize != 0 && jvolumeSize < 1024)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    if (jpassword && env->GetArrayLength(jpassword) > 1024) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }

    std::vector<jint> type_values(static_cast<size_t>(entry_count));
    std::vector<jlong> sizes(static_cast<size_t>(entry_count));
    std::vector<jlong> mtime_ticks(static_cast<size_t>(entry_count));
    std::vector<jlong> change_time_ticks(static_cast<size_t>(entry_count));
    env->GetIntArrayRegion(jtypeValues, 0, entry_count, type_values.data());
    env->GetLongArrayRegion(jsizes, 0, entry_count, sizes.data());
    env->GetLongArrayRegion(jmtimeTicks, 0, entry_count, mtime_ticks.data());
    env->GetLongArrayRegion(jchangeTimeTicks, 0, entry_count, change_time_ticks.data());

    archive::ArchiveCreateRequest request;
    request.method = static_cast<int>(jmethod);
    request.volume_size = static_cast<uint64_t>(jvolumeSize);
    request.encrypt_headers = jencryptHeaders == JNI_TRUE;
    request.operation_token = static_cast<uint64_t>(jtoken);
    request.entries.reserve(static_cast<size_t>(entry_count));
    request.output_paths.reserve(static_cast<size_t>(output_count));

    const auto read_string_array = [env](jobjectArray values,
                                         jsize count,
                                         std::vector<std::string>* output) -> bool {
        if (!values || !output) return false;
        output->clear();
        output->reserve(static_cast<size_t>(count));
        for (jsize index = 0; index < count; ++index) {
            jstring value = static_cast<jstring>(env->GetObjectArrayElement(values, index));
            std::string utf8;
            const bool valid = value && jstring_to_utf8(env, value, utf8);
            if (value) env->DeleteLocalRef(value);
            if (!valid) return false;
            output->push_back(utf8);
        }
        return true;
    };

    std::vector<std::string> source_paths;
    std::vector<std::string> archive_paths;
    std::vector<std::string> file_identities;
    std::vector<std::string> storage_identities;
    std::vector<std::string> output_paths;
    if (!read_string_array(jsourcePaths, entry_count, &source_paths) ||
            !read_string_array(jarchivePaths, entry_count, &archive_paths) ||
            !read_string_array(jfileIdentities, entry_count, &file_identities) ||
            !read_string_array(jstorageIdentities, entry_count, &storage_identities) ||
            !read_string_array(joutputPaths, output_count, &output_paths)) {
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    std::string recovery_token;
    if (!jstring_to_utf8(env, jrecoveryToken, recovery_token))
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    if (recovery_token.empty()) recovery_token = std::to_string(static_cast<long long>(jtoken));
    if (recovery_token.size() > 128 ||
            recovery_token.find_first_not_of("0123456789abcdefABCDEF-_") != std::string::npos)
        return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);

    const auto normalize_path = [](const std::string& value) {
        std::string result = value;
        while (result.size() > 1 && result.back() == '/') result.pop_back();
        while (result.size() > 1 && result.front() == '/') result.erase(result.begin());
        return result;
    };
    const auto same_path = [&normalize_path](const std::string& left,
                                             const std::string& right) {
        return normalize_path(left) == normalize_path(right);
    };
    for (size_t index = 0; index < output_paths.size(); ++index) {
        if (!archive_path_is_safe(output_paths[index]))
            return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
        for (size_t previous = 0; previous < index; ++previous) {
            if (same_path(output_paths[index], output_paths[previous]))
                return invalid(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
        }
    }
    for (jsize index = 0; index < entry_count; ++index) {
        const size_t position = static_cast<size_t>(index);
        if (!archive_path_is_safe(source_paths[position]) ||
                archive_paths[position].empty() || archive_paths[position].front() == '/' ||
                archive_paths[position].back() == '/' ||
                !archive_path_is_safe(archive_paths[position]) || sizes[position] < 0 ||
                mtime_ticks[position] < 0 ||
                change_time_ticks[position] < 0 ||
                (file_identities[position].size() != 0 &&
                    (file_identities[position].size() != 16 ||
                     file_identities[position] == "0000000000000000")) ||
                (storage_identities[position].size() != 0 &&
                    storage_identities[position].size() != 64) ||
                (type_values[position] != 1 && type_values[position] != 2)) {
            return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
        }
        for (size_t output_index = 0; output_index < output_paths.size(); ++output_index) {
            if (same_path(source_paths[position], output_paths[output_index]) ||
                    (type_values[position] == 2 &&
                     archive_path_is_within(source_paths[position], output_paths[output_index]))) {
                return invalid(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
            }
        }
        archive::ArchiveCreateEntry entry;
        entry.source_path = source_paths[position];
        entry.archive_path = archive_paths[position];
        entry.size = static_cast<uint64_t>(sizes[position]);
        entry.is_directory = type_values[position] == 2;
        entry.mtime_available = mtime_ticks[position] != 0;
        entry.mtime_ticks_since_1601 = static_cast<uint64_t>(mtime_ticks[position]);
        entry.change_time_available = change_time_ticks[position] != 0;
        entry.change_time_ticks_since_1601 =
            static_cast<uint64_t>(change_time_ticks[position]);
        entry.identity_available = !file_identities[position].empty();
        if (entry.identity_available) {
            for (std::string::const_iterator it = file_identities[position].begin();
                    it != file_identities[position].end(); ++it) {
                if (!((*it >= '0' && *it <= '9') || (*it >= 'a' && *it <= 'f')))
                    return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
            }
            entry.index_number = 0;
            for (std::string::const_iterator it = file_identities[position].begin();
                    it != file_identities[position].end(); ++it) {
                entry.index_number = (entry.index_number << 4) |
                    static_cast<uint64_t>(*it >= 'a' ? *it - 'a' + 10 :
                        (*it >= 'A' ? *it - 'A' + 10 : *it - '0'));
            }
            if (entry.index_number == 0) return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
        }
        entry.storage_identity = storage_identities[position];
        if (!entry.storage_identity.empty() &&
                entry.storage_identity.find_first_not_of("0123456789abcdef") != std::string::npos)
            return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
        request.entries.push_back(entry);
    }
    request.output_paths = output_paths;

    std::string parent_index;
    std::string parent_storage;
    if (!jstring_to_utf8(env, jparentDirectoryIndex, parent_index) ||
            !jstring_to_utf8(env, jparentStorageIdentity, parent_storage) ||
            parent_index.size() != 16 || parent_index == "0000000000000000" ||
            parent_storage.size() != 64 ||
            parent_index.find_first_not_of("0123456789abcdef") != std::string::npos ||
            parent_storage.find_first_not_of("0123456789abcdef") != std::string::npos) {
        return invalid(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }

    const std::unique_ptr<archive::ArchivePassword> password =
        archive_password_from_java(env, jpassword);
    request.password = password.get();
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) return invalid(archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE);

    const size_t output_slash = output_paths[0].find_last_of('/');
    const std::string output_parent = output_slash == std::string::npos
        ? "/" : output_paths[0].substr(0, output_slash);
    for (size_t index = 1; index < output_paths.size(); ++index) {
        const size_t slash = output_paths[index].find_last_of('/');
        const std::string parent = slash == std::string::npos
            ? "/" : output_paths[index].substr(0, slash);
        if (parent != output_parent) return invalid(archive::ARCHIVE_REMOTE_PROTOCOL);
    }
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    archive::SmbDirectoryGuardExpectation expected_directory;
    expected_directory.index_available = true;
    for (std::string::const_iterator it = parent_index.begin(); it != parent_index.end(); ++it) {
        expected_directory.index_number = (expected_directory.index_number << 4) |
            static_cast<uint64_t>(*it >= 'a' ? *it - 'a' + 10 : *it - '0');
    }
    expected_directory.storage_identity = parent_storage;
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", output_parent, expected_directory, false);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) {
        ALOGE("smb_stream: archive stage=directory_guard code=%d entries=%d outputs=%d",
              guard_result.code, static_cast<int>(entry_count), static_cast<int>(output_count));
        return invalid(guard_result.code);
    }

    for (std::vector<archive::ArchiveCreateEntry>::const_iterator it = request.entries.begin();
            it != request.entries.end(); ++it) {
        archive::ArchiveRemoteStat source_stat;
        const archive::ArchiveRemoteStatus source_status = ops->stat(it->source_path, &source_stat);
        if (!source_status.ok()) {
            ALOGE("smb_stream: archive stage=source_stat index=%d code=%d",
                  static_cast<int>(it - request.entries.begin()), source_status.code);
            return invalid(source_status.code);
        }
        const bool source_matches = source_stat.exists &&
            source_stat.type == (it->is_directory
                ? archive::ARCHIVE_REMOTE_DIRECTORY : archive::ARCHIVE_REMOTE_REGULAR_FILE) &&
            source_stat.identity_available && source_stat.index_number == it->index_number &&
            source_stat.storage_identity == it->storage_identity &&
            (it->is_directory || source_stat.size == it->size) &&
            (!it->mtime_available ||
                (source_stat.mtime_available &&
                    source_stat.mtime_ticks_since_1601 == it->mtime_ticks_since_1601)) &&
            (!it->change_time_available ||
                (source_stat.change_time_available &&
                    source_stat.change_time_ticks_since_1601 == it->change_time_ticks_since_1601));
        if (!source_matches) {
            ALOGE("smb_stream: archive stage=source_identity_mismatch index=%d type=%d size=%llu identity=%d storage=%d",
                  static_cast<int>(it - request.entries.begin()), source_stat.type,
                  static_cast<unsigned long long>(source_stat.size),
                  source_stat.identity_available ? 1 : 0,
                  source_stat.storage_identity.empty() ? 0 : 1);
            return invalid(archive::ARCHIVE_REMOTE_REMOTE_CHANGED);
        }
    }
    for (std::vector<std::string>::const_iterator output = output_paths.begin();
            output != output_paths.end(); ++output) {
        archive::ArchiveRemoteStat destination_stat;
        const archive::ArchiveRemoteStatus destination_status = ops->stat(*output, &destination_stat);
        if (destination_status.ok()) {
            if (destination_stat.type != archive::ARCHIVE_REMOTE_REGULAR_FILE ||
                    !destination_stat.identity_available ||
                    destination_stat.storage_identity.empty())
                return invalid(destination_stat.type == archive::ARCHIVE_REMOTE_REGULAR_FILE
                    ? archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED
                    : archive::ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
            for (std::vector<archive::ArchiveCreateEntry>::const_iterator source = request.entries.begin();
                    source != request.entries.end(); ++source) {
                if (destination_stat.index_number == source->index_number &&
                        destination_stat.storage_identity == source->storage_identity)
                    return invalid(archive::ARCHIVE_REMOTE_ALREADY_EXISTS);
            }
        } else if (destination_status.code != archive::ARCHIVE_REMOTE_NOT_FOUND) {
            ALOGE("smb_stream: archive stage=destination_stat code=%d index=%d",
                  destination_status.code,
                  static_cast<int>(output - output_paths.begin()));
            return invalid(destination_status.code);
        }
    }

    archive::ArchiveVolumeTransaction transaction(
        *ops, output_paths, recovery_token,
        joverwrite == JNI_TRUE ? archive::ARCHIVE_COMMIT_OVERWRITE
                               : archive::ARCHIVE_COMMIT_CREATE);
    const archive::ArchiveVolumeTransactionResult prepared = transaction.begin();
    if (prepared.code != archive::ARCHIVE_REMOTE_OK) {
        ALOGE("smb_stream: archive stage=transaction_begin code=%d", prepared.code);
        return invalid(prepared.code);
    }

    request.output_paths = transaction.temporary_paths();
    archive::ArchiveCreateResult created;
    {
        archive::ArchiveOperationRegistration operation(request.operation_token);
        request.cancellation = operation.cancellation();
        request.progress_writer = [&operation](uint64_t current, uint64_t total) {
            operation.update_progress(current, total);
        };
        created = archive::Archive7zipCreator(*ops).create(request);
    }
    request.cancellation = nullptr;
    request.progress_writer = std::function<void(uint64_t, uint64_t)>();
    if (created.code != archive::ARCHIVE_REMOTE_OK) {
        const archive::ArchiveVolumeTransactionResult aborted = transaction.abort(created.code);
        return archive_create_result(env, aborted.code, aborted.committed,
                                     created.bytes_written, {}, aborted.residual_paths);
    }
    archive::ArchiveRemoteStat inspect_stat;
    const archive::ArchiveRemoteStatus inspect_stat_status =
        ops->stat(created.output_paths.front(), &inspect_stat);
    bool inspect_magic = false;
    archive::ArchiveRemoteHandle inspect_handle = archive::kArchiveRemoteInvalidHandle;
    if (inspect_stat_status.ok() && ops->open(
            created.output_paths.front(), archive::ARCHIVE_REMOTE_OPEN_READ, &inspect_handle).ok()) {
        uint8_t signature[6] = {};
        size_t signature_size = 0;
        const archive::ArchiveRemoteStatus signature_status = ops->pread(
            inspect_handle, signature, sizeof(signature), 0, &signature_size);
        inspect_magic = signature_status.ok() && signature_size == sizeof(signature) &&
            signature[0] == 0x37 && signature[1] == 0x7a && signature[2] == 0xbc &&
            signature[3] == 0xaf && signature[4] == 0x27 && signature[5] == 0x1c;
        ops->close(&inspect_handle);
    }
    if (!inspect_stat_status.ok() || !inspect_magic) {
        const int code = !inspect_stat_status.ok()
            ? inspect_stat_status.code : archive::ARCHIVE_REMOTE_PROTOCOL;
        const archive::ArchiveVolumeTransactionResult aborted = transaction.abort(code);
        return archive_create_result(env, aborted.code, aborted.committed,
                                     created.bytes_written, {}, aborted.residual_paths);
    }
    archive::ArchiveInspectRequest inspect_request;
    inspect_request.source_path = created.output_paths.front();
    inspect_request.volume_paths = created.output_paths;
    inspect_request.operation_token = static_cast<uint64_t>(jtoken);
    const archive::ArchiveInspectResult inspected = archive::Archive7zipBridge(*ops).inspect(
        inspect_request, password.get());
    if (inspected.code != archive::ARCHIVE_EXTRACT_OK) {
        const archive::ArchiveVolumeTransactionResult aborted = transaction.abort(
            inspected.code == archive::ARCHIVE_EXTRACT_WRONG_PASSWORD
                ? archive::ARCHIVE_REMOTE_AUTH_FAILED : archive::ARCHIVE_REMOTE_PROTOCOL);
        return archive_create_result(env, aborted.code, aborted.committed,
                                     created.bytes_written, {}, aborted.residual_paths);
    }
    const bool recovery_enabled = jrecoverySessionEpoch > 0 && jrecoveryGeneration > 0 &&
        recovery_token.size() == 32 && is_lower_hex(recovery_token, 16) &&
        !g_recovery_directory.empty();
    std::vector<archive::ArchiveRecoveryMarkerMapping> recovery_mappings;
    archive::ArchiveRecoveryMarkerRequest recovery_request;
    if (recovery_enabled) {
        if (!build_archive_recovery_mappings(
                *ops, transaction, created.output_paths, &recovery_mappings)) {
            const archive::ArchiveVolumeTransactionResult aborted =
                transaction.abort(archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
            return archive_create_result(env, aborted.code, aborted.committed,
                                         created.bytes_written, {}, aborted.residual_paths);
        }
        std::string recovery_directory = output_parent;
        while (recovery_directory.size() > 1 && recovery_directory.front() == '/')
            recovery_directory.erase(recovery_directory.begin());
        while (recovery_directory.size() > 1 && recovery_directory.back() == '/')
            recovery_directory.pop_back();
        if (recovery_directory.empty()) recovery_directory = "/";
        recovery_request.root_id = static_cast<uint64_t>(jrootId);
        recovery_request.directory = recovery_directory;
        recovery_request.token = recovery_token;
        recovery_request.session_epoch = static_cast<uint64_t>(jrecoverySessionEpoch);
        recovery_request.generation = static_cast<uint64_t>(jrecoveryGeneration);
        recovery_request.phase = 2;
        recovery_request.kind = 1;
        recovery_request.storage_identity = parent_storage;
        recovery_request.mappings = recovery_mappings;
        const archive::ArchiveRecoveryMarkerResult prepared_marker =
            write_and_authorize_recovery_marker(
                env, *ops, g_recovery_directory + "/recovery-registry.key", recovery_request);
        if (prepared_marker.code != archive::ARCHIVE_REMOTE_OK) {
            const archive::ArchiveVolumeTransactionResult aborted =
                transaction.abort(prepared_marker.code);
            return archive_create_result(env, aborted.code, aborted.committed,
                                         created.bytes_written, {}, aborted.residual_paths);
        }
    }
    const archive::ArchiveVolumeTransactionResult committed =
        transaction.commit(created.output_paths, recovery_enabled);
    std::vector<std::string> final_paths;
    if (committed.committed) {
        final_paths.assign(output_paths.begin(),
                           output_paths.begin() + created.output_paths.size());
    }
    archive::ArchiveVolumeTransactionResult cleanup;
    if (committed.committed && recovery_enabled) {
        recovery_request.phase = 3;
        const archive::ArchiveRecoveryMarkerResult committed_marker =
            write_and_authorize_recovery_marker(
                env, *ops, g_recovery_directory + "/recovery-registry.key", recovery_request);
        if (committed_marker.code != archive::ARCHIVE_REMOTE_OK) {
            archive::ArchiveVolumeTransactionResult result = committed;
            result.code = committed_marker.code;
            result.residual_paths.push_back(
                archive::ArchiveRecoveryMarker::phase_path_for(
                    recovery_request.directory, recovery_request.token, 2));
            return archive_create_result(env, result.code, true, created.bytes_written,
                                         final_paths, result.residual_paths);
        }
        cleanup = transaction.cleanup_backups();
    }
    std::vector<std::string> residual_paths = committed.residual_paths;
    residual_paths.insert(residual_paths.end(), cleanup.residual_paths.begin(), cleanup.residual_paths.end());
    int result_code = committed.code;
    if (cleanup.code != archive::ARCHIVE_REMOTE_OK) result_code = cleanup.code;
    return archive_create_result(env, result_code, committed.committed,
                                 created.bytes_written, final_paths,
                                 residual_paths);
}

jni_func(jbyteArray, smbReadText, jlong jrootId, jstring jpath,
         jstring jparentDirectoryIndex, jstring jparentStorageIdentity) {
    std::string path;
    archive::SmbDirectoryGuardExpectation expected_directory;
    if (jrootId < 0 || !jstring_to_utf8(env, jpath, path) ||
            !text_directory_expectation_from_java(
                env, jparentDirectoryIndex, jparentStorageIdentity, &expected_directory)) {
        return text_new_byte_array(env, text_result_bytes(
            archive::ARCHIVE_REMOTE_PROTOCOL, false,
            archive::SmbTextFingerprint(), nullptr));
    }
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE, false,
            archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    const size_t slash = path.find_last_of('/');
    const std::string parent = slash == std::string::npos ? "/" : path.substr(0, slash);
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", parent, expected_directory, false);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            guard_result.code, false, archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    const archive::SmbTextReadResult result = archive::SmbTextFile(*ops).read(path);
    const std::vector<uint8_t> bytes = text_result_bytes(
        result.code, false, result.fingerprint,
        result.code == archive::ARCHIVE_REMOTE_OK ? &result.bytes : nullptr);
    return text_new_byte_array(env, bytes);
}

jni_func(jbyteArray, smbSaveText, jlong jrootId, jstring jpath, jbyteArray jbytes,
         jbyteArray jexpectedVersion, jbyteArray jforceVersion,
         jlong jrecoverySessionEpoch, jlong jrecoveryGeneration,
         jstring jrecoveryToken,
         jstring jparentDirectoryIndex, jstring jparentStorageIdentity) {
    std::string path;
    std::string recovery_token;
    archive::SmbDirectoryGuardExpectation expected_directory;
    if (jrootId < 0 || !jbytes || !jexpectedVersion ||
            !jrecoveryToken ||
            ((jrecoverySessionEpoch == 0) != (jrecoveryGeneration == 0)) ||
            !jstring_to_utf8(env, jpath, path) ||
            !jstring_to_utf8(env, jrecoveryToken, recovery_token) ||
            !text_directory_expectation_from_java(
                env, jparentDirectoryIndex, jparentStorageIdentity, &expected_directory))
        return text_new_byte_array(env, text_result_bytes(
            archive::ARCHIVE_REMOTE_PROTOCOL, false,
            archive::SmbTextFingerprint(), nullptr));
    archive::SmbTextSaveRequest request;
    request.path = path;
    if (!text_fingerprint_from_java(env, jexpectedVersion,
            &request.expected, &request.expected_present)) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            archive::ARCHIVE_REMOTE_PROTOCOL, false,
            archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    if (jforceVersion) {
        bool force_present = false;
        if (!text_fingerprint_from_java(env, jforceVersion,
                &request.force_expected, &force_present)) {
            const std::vector<uint8_t> bytes = text_result_bytes(
                archive::ARCHIVE_REMOTE_PROTOCOL, false,
                archive::SmbTextFingerprint(), nullptr);
            return text_new_byte_array(env, bytes);
        }
        request.force = true;
        if (!force_present) request.force_expected = archive::SmbTextFingerprint();
    }
    const jsize length = env->GetArrayLength(jbytes);
    if (length < 0 || length > 2 * 1024 * 1024) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            archive::ARCHIVE_REMOTE_TOO_LARGE, false,
            archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    request.bytes.resize(static_cast<size_t>(length));
    if (length != 0) env->GetByteArrayRegion(
        jbytes, 0, length, reinterpret_cast<jbyte*>(request.bytes.data()));
    const bool recovery_enabled = jrecoverySessionEpoch > 0 && jrecoveryGeneration > 0;
    if ((recovery_enabled && (!is_lower_hex(recovery_token, 16))) ||
            (!recovery_enabled && !recovery_token.empty())) {
        std::fill(request.bytes.begin(), request.bytes.end(), 0);
        return text_new_byte_array(env, text_result_bytes(
            archive::ARCHIVE_REMOTE_RECOVERY_UNTRUSTED, false,
            archive::SmbTextFingerprint(), nullptr));
    }
    std::unique_ptr<archive::ArchiveRemoteFileOps> ops(
        smb_create_archive_file_ops(static_cast<long>(jrootId)));
    if (!ops) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            archive::ARCHIVE_REMOTE_NATIVE_UNAVAILABLE, false,
            archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    const size_t slash = path.find_last_of('/');
    const std::string parent = slash == std::string::npos ? "/" : path.substr(0, slash);
    archive::SmbDirectoryHandleGuard directory_guard(*ops);
    const archive::SmbDirectoryHandleGuardResult guard_result = directory_guard.acquire(
        "/", parent, expected_directory, false);
    if (guard_result.code != archive::ARCHIVE_REMOTE_OK) {
        const std::vector<uint8_t> bytes = text_result_bytes(
            guard_result.code, false, archive::SmbTextFingerprint(), nullptr);
        return text_new_byte_array(env, bytes);
    }
    request.parent_storage_identity = expected_directory.storage_identity;
    if (recovery_enabled) {
        std::string recovery_directory = parent;
        while (recovery_directory.size() > 1 && recovery_directory.front() == '/')
            recovery_directory.erase(recovery_directory.begin());
        while (recovery_directory.size() > 1 && recovery_directory.back() == '/')
            recovery_directory.pop_back();
        if (recovery_directory.empty()) recovery_directory = "/";
        archive::ArchiveRemoteFileOps& remote_ops = *ops;
        const std::string recovery_storage_identity = expected_directory.storage_identity;
        request.recovery_phase_writer = [env, &remote_ops, jrootId, recovery_directory,
                recovery_token, jrecoverySessionEpoch, jrecoveryGeneration,
                recovery_storage_identity](
                    int phase, const archive::ArchiveRecoveryMarkerMapping& mapping) -> int {
            archive::ArchiveRecoveryMarkerRequest marker;
            marker.root_id = static_cast<uint64_t>(jrootId);
            marker.directory = recovery_directory;
            marker.token = recovery_token;
            marker.session_epoch = static_cast<uint64_t>(jrecoverySessionEpoch);
            marker.generation = static_cast<uint64_t>(jrecoveryGeneration);
            marker.phase = phase;
            marker.kind = 2;
            marker.storage_identity = recovery_storage_identity;
            marker.mappings.push_back(mapping);
            return write_and_authorize_recovery_marker(
                env, remote_ops, g_recovery_directory + "/recovery-registry.key", marker).code;
        };
    }
    static std::atomic<uint64_t> next_text_token(1);
    const archive::SmbTextSaveResult result = archive::SmbTextFile(*ops).save(
        request, next_text_token.fetch_add(1), recovery_token);
    std::fill(request.bytes.begin(), request.bytes.end(), 0);
    const std::vector<uint8_t> bytes = text_result_bytes(
        result.code, result.committed, result.fingerprint, nullptr, &result.residual_paths);
    return text_new_byte_array(env, bytes);
}
