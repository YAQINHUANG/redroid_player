#include "qa_seam.h"

#ifdef NASPLAYER_TEST_SEAMS
#include "archive_sha256.h"
#include <algorithm>
#include <chrono>
#include <cstdio>
#include <mutex>

namespace archive {
namespace qa {
namespace {

struct SessionState {
    std::string owner;
    std::string owned_directory;
    std::string capability;
    MarkerTamperBinding binding;
    uint64_t expires_ms = 0;
    uint64_t revision = 0;
    bool armed = false;
};

std::mutex state_mutex;
SessionState state;

uint64_t now_ms() {
    return static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count());
}

bool lower_hex(const std::string& value, size_t size) {
    return value.size() == size && value.find_first_not_of("0123456789abcdef") == std::string::npos;
}

bool safe_directory(const std::string& value) {
    if (value.empty() || value.size() > 4095 || value.front() == '/' || value.back() == '/' ||
            value.find('\\') != std::string::npos || value.find('\0') != std::string::npos)
        return false;
    size_t begin = 0;
    while (begin < value.size()) {
        const size_t end = value.find('/', begin);
        const std::string part = value.substr(begin, end == std::string::npos ? end : end - begin);
        if (part.empty() || part == "." || part == "..") return false;
        if (end == std::string::npos) break;
        begin = end + 1;
    }
    return true;
}

bool valid_binding(const MarkerTamperBinding& binding) {
    const auto& expected = binding.expected;
    const auto& marker = binding.marker;
    return safe_directory(expected.directory) && lower_hex(expected.token, 32) &&
        expected.session_epoch > 0 && expected.generation > 0 &&
        (expected.kind == 1 || expected.kind == 2) && expected.phase >= 1 && expected.phase <= 3 &&
        lower_hex(expected.storage_identity, 64) && lower_hex(binding.marker_sha256, 64) &&
        binding.marker_sha256 != std::string(64, '0') &&
        binding.directory.index_available && binding.directory.index_number != 0 &&
        binding.directory.storage_identity == expected.storage_identity &&
        marker.exists && !marker.is_directory && marker.type == ARCHIVE_REMOTE_REGULAR_FILE &&
        marker.identity_available && marker.index_number != 0 && marker.size > 0 &&
        marker.size <= 2U * 1024U * 1024U && marker.storage_identity == expected.storage_identity;
}

std::string random_capability() {
    uint8_t bytes[16] = {};
    FILE* source = std::fopen("/dev/urandom", "rb");
    if (!source) return std::string();
    const bool complete = std::fread(bytes, 1, sizeof(bytes), source) == sizeof(bytes);
    std::fclose(source);
    std::string result;
    if (complete) {
        static const char digits[] = "0123456789abcdef";
        for (uint8_t value : bytes) {
            result.push_back(digits[value >> 4]);
            result.push_back(digits[value & 15]);
        }
    }
    std::fill(bytes, bytes + sizeof(bytes), 0);
    return result;
}

void clear_capability() {
    state.capability.clear();
    state.armed = false;
    state.expires_ms = 0;
    ++state.revision;
}

bool same_request(const ArchiveRecoveryMarkerRequest& left, const ArchiveRecoveryMarkerRequest& right) {
    return left.root_id == right.root_id && left.directory == right.directory &&
        left.token == right.token && left.session_epoch == right.session_epoch &&
        left.generation == right.generation && left.kind == right.kind &&
        left.phase == right.phase && left.storage_identity == right.storage_identity;
}

bool same_directory(
        const SmbDirectoryGuardExpectation& left, const SmbDirectoryGuardExpectation& right) {
    return left.index_available && right.index_available && left.index_number == right.index_number &&
        left.storage_identity == right.storage_identity;
}

bool same_marker(const ArchiveRemoteStat& actual, const ArchiveRemoteStat& expected) {
    return actual.exists && !actual.is_directory && actual.type == ARCHIVE_REMOTE_REGULAR_FILE &&
        actual.identity_available && actual.index_number == expected.index_number &&
        actual.size == expected.size && actual.storage_identity == expected.storage_identity;
}

}  // namespace

bool begin_session(const std::string& owner, const std::string& owned_directory, bool debug) {
    std::lock_guard<std::mutex> lock(state_mutex);
    clear_capability();
    state.owner.clear();
    state.owned_directory.clear();
    if (!debug || !lower_hex(owner, 32) || !safe_directory(owned_directory)) return false;
    state.owner = owner;
    state.owned_directory = owned_directory;
    return true;
}

std::string arm_marker_tamper(
        const std::string& owner, const MarkerTamperBinding& binding, uint64_t ttl_ms) {
    std::lock_guard<std::mutex> lock(state_mutex);
    if (owner != state.owner || state.owner.empty() || !valid_binding(binding) ||
            binding.expected.directory != state.owned_directory || ttl_ms == 0 || ttl_ms > 5000)
        return std::string();
    clear_capability();
    state.capability = random_capability();
    if (state.capability.empty()) return std::string();
    state.binding = binding;
    state.expires_ms = now_ms() + ttl_ms;
    state.armed = true;
    return state.capability;
}

bool is_armed(const std::string& owner, const std::string& capability) {
    std::lock_guard<std::mutex> lock(state_mutex);
    return state.armed && !capability.empty() && state.owner == owner &&
        state.capability == capability && now_ms() < state.expires_ms;
}

void revoke(const std::string& owner, const std::string& capability) {
    std::lock_guard<std::mutex> lock(state_mutex);
    if (state.owner == owner && state.capability == capability) clear_capability();
}

void end_session(const std::string& owner) {
    std::lock_guard<std::mutex> lock(state_mutex);
    if (state.owner != owner) return;
    clear_capability();
    state.owner.clear();
    state.owned_directory.clear();
}

int before_recover(
        ArchiveRemoteFileOps& ops, const SmbDirectoryHandleGuard& guard,
        const ArchiveRecoveryMarkerRequest& expected,
        const SmbDirectoryGuardExpectation& directory, const std::string& marker_sha256) {
    MarkerTamperBinding binding;
    uint64_t revision;
    {
        std::lock_guard<std::mutex> lock(state_mutex);
        if (!state.armed) return ARCHIVE_REMOTE_OK;
        if (now_ms() >= state.expires_ms) {
            clear_capability();
            return ARCHIVE_REMOTE_OK;
        }
        if (!same_request(expected, state.binding.expected) ||
                !same_directory(directory, state.binding.directory) ||
                marker_sha256 != state.binding.marker_sha256) return ARCHIVE_REMOTE_OK;
        binding = state.binding;
        revision = state.revision;
    }
    if (!guard.held()) return ARCHIVE_REMOTE_OK;
    ArchiveRemoteStat guarded_directory;
    const ArchiveRemoteStatus directory_status = ops.stat_handle(guard.handles().back(), &guarded_directory);
    if (!directory_status.ok()) return directory_status.code;
    if (!guarded_directory.exists || !guarded_directory.is_directory ||
            guarded_directory.type != ARCHIVE_REMOTE_DIRECTORY || !guarded_directory.identity_available ||
            guarded_directory.index_number != directory.index_number ||
            guarded_directory.storage_identity != directory.storage_identity)
        return ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
    {
        std::lock_guard<std::mutex> lock(state_mutex);
        if (!state.armed || state.revision != revision || now_ms() >= state.expires_ms)
            return ARCHIVE_REMOTE_OK;
        // 消费先于远端读写；任何失败都不能重用该能力。
        state.armed = false;
    }
    const std::string path = ArchiveRecoveryMarker::phase_path_for(
        expected.directory, expected.token, expected.phase);
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const ArchiveRemoteStatus opened = ops.open(path, ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_WRITE, &handle);
    if (!opened.ok()) return opened.code;
    const auto finish = [&](int code) {
        const ArchiveRemoteStatus closed = ops.close(&handle);
        return code == ARCHIVE_REMOTE_OK ? closed.code : code;
    };
    ArchiveRemoteStat actual;
    ArchiveRemoteStatus status = ops.stat_handle(handle, &actual);
    if (!status.ok()) return finish(status.code);
    if (!same_marker(actual, binding.marker)) return finish(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    std::string digest;
    status = archive_sha256_handle(ops, handle, actual.size, &digest);
    if (!status.ok()) return finish(status.code);
    if (digest != marker_sha256) return finish(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    uint8_t tail = 0;
    size_t count = 0;
    status = ops.pread(handle, &tail, 1, actual.size - 1, &count);
    if (!status.ok() || count != 1)
        return finish(status.ok() ? ARCHIVE_REMOTE_PROTOCOL : status.code);
    ArchiveRemoteStat rechecked;
    status = ops.stat_handle(handle, &rechecked);
    if (!status.ok()) return finish(status.code);
    if (!same_marker(rechecked, binding.marker)) return finish(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    tail ^= 1;
    int write_code;
    {
        // revoke/新轮与唯一一次写串行；不在 QA 锁下等待相位或计算远端摘要。
        std::lock_guard<std::mutex> lock(state_mutex);
        if (state.revision != revision || now_ms() >= state.expires_ms) {
            write_code = ARCHIVE_REMOTE_CANCELED;
        } else {
            count = 0;
            status = ops.write(handle, &tail, 1, actual.size - 1, &count);
            write_code = status.ok() && count != 1 ? ARCHIVE_REMOTE_PROTOCOL : status.code;
        }
    }
    if (write_code != ARCHIVE_REMOTE_OK) return finish(write_code);
    uint8_t verified_tail = 0;
    count = 0;
    status = ops.pread(handle, &verified_tail, 1, actual.size - 1, &count);
    if (!status.ok()) return finish(status.code);
    if (count != 1 || verified_tail != tail) return finish(ARCHIVE_REMOTE_PROTOCOL);
    status = ops.stat_handle(handle, &rechecked);
    if (!status.ok()) return finish(status.code);
    return finish(same_marker(rechecked, binding.marker) ? ARCHIVE_REMOTE_OK : ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
}

}  // namespace qa
}  // namespace archive

extern "C" __attribute__((visibility("default"))) const char *nasplayer_test_seam_sentinel() {
    return "NASPLAYER_TEST_SEAMS";
}

#ifndef NASPLAYER_HOST_TEST
#include <jni.h>
#include "smb_text_codec.h"

namespace {

bool qa_string(JNIEnv* env, jstring value, std::string* result) {
    if (!value) return false;
    const jsize size = env->GetStringLength(value);
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (!chars) return false;
    const bool valid = smb_utf16_to_utf8(
        reinterpret_cast<const uint16_t*>(chars), static_cast<size_t>(size), *result);
    env->ReleaseStringChars(value, chars);
    return valid;
}

bool qa_index(const std::string& text, uint64_t* result) {
    if (text.size() != 16 || text.find_first_not_of("0123456789abcdef") != std::string::npos)
        return false;
    *result = 0;
    for (char digit : text) *result = (*result << 4) | (digit <= '9' ? digit - '0' : digit - 'a' + 10);
    return *result != 0;
}

bool qa_debug(JNIEnv* env) {
    jclass config = env->FindClass("is/xyz/mpv/BuildConfig");
    if (!config) return false;
    jfieldID field = env->GetStaticFieldID(config, "DEBUG", "Z");
    const bool debug = field && env->GetStaticBooleanField(config, field) == JNI_TRUE;
    env->DeleteLocalRef(config);
    return debug;
}

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_is_xyz_mpv_archive_ArchiveQaControl_nativeBeginSession(
        JNIEnv* env, jobject, jstring jowner, jstring jdirectory) {
    std::string owner, directory;
    return qa_string(env, jowner, &owner) && qa_string(env, jdirectory, &directory) &&
        archive::qa::begin_session(owner, directory, qa_debug(env)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_is_xyz_mpv_archive_ArchiveQaControl_nativeArmMarkerTamper(
        JNIEnv* env, jobject, jstring jowner, jlong root_id, jstring jdirectory,
        jstring jtoken, jlong epoch, jlong generation, jint kind, jint phase,
        jstring jstorage, jstring jsha, jstring jdirectory_index,
        jstring jmarker_index, jlong marker_size, jlong ttl_ms) {
    if (root_id < 0 || epoch <= 0 || generation <= 0 || marker_size <= 0 || ttl_ms <= 0)
        return nullptr;
    archive::qa::MarkerTamperBinding binding = {};
    std::string owner, directory_index, marker_index;
    auto& expected = binding.expected;
    if (!qa_string(env, jowner, &owner) || !qa_string(env, jdirectory, &expected.directory) ||
            !qa_string(env, jtoken, &expected.token) ||
            !qa_string(env, jstorage, &expected.storage_identity) ||
            !qa_string(env, jsha, &binding.marker_sha256) ||
            !qa_string(env, jdirectory_index, &directory_index) ||
            !qa_string(env, jmarker_index, &marker_index) ||
            !qa_index(directory_index, &binding.directory.index_number) ||
            !qa_index(marker_index, &binding.marker.index_number)) return nullptr;
    expected.root_id = static_cast<uint64_t>(root_id);
    expected.session_epoch = static_cast<uint64_t>(epoch);
    expected.generation = static_cast<uint64_t>(generation);
    expected.kind = kind;
    expected.phase = phase;
    binding.directory.index_available = true;
    binding.directory.storage_identity = expected.storage_identity;
    binding.marker.exists = true;
    binding.marker.type = archive::ARCHIVE_REMOTE_REGULAR_FILE;
    binding.marker.identity_available = true;
    binding.marker.size = static_cast<uint64_t>(marker_size);
    binding.marker.storage_identity = expected.storage_identity;
    const std::string capability = archive::qa::arm_marker_tamper(
        owner, binding, static_cast<uint64_t>(ttl_ms));
    return capability.empty() ? nullptr : env->NewStringUTF(capability.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_is_xyz_mpv_archive_ArchiveQaControl_nativeIsArmed(
        JNIEnv* env, jobject, jstring jowner, jstring jcapability) {
    std::string owner, capability;
    return qa_string(env, jowner, &owner) && qa_string(env, jcapability, &capability) &&
        archive::qa::is_armed(owner, capability) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_is_xyz_mpv_archive_ArchiveQaControl_nativeRevoke(
        JNIEnv* env, jobject, jstring jowner, jstring jcapability) {
    std::string owner, capability;
    if (qa_string(env, jowner, &owner) && qa_string(env, jcapability, &capability))
        archive::qa::revoke(owner, capability);
}

extern "C" JNIEXPORT void JNICALL
Java_is_xyz_mpv_archive_ArchiveQaControl_nativeEndSession(
        JNIEnv* env, jobject, jstring jowner) {
    std::string owner;
    if (qa_string(env, jowner, &owner)) archive::qa::end_session(owner);
}
#endif
#endif
