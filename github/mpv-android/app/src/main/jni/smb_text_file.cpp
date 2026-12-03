#include "smb_text_file.h"

#include "archive_transaction.h"
#include "archive_sha256.h"
#include "archive_utf8.h"

#include <algorithm>
#include <cctype>
#include <cstring>

namespace archive {
namespace {

const uint32_t kSha256K[64] = {
    0x428a2f98U, 0x71374491U, 0xb5c0fbcfU, 0xe9b5dba5U, 0x3956c25bU, 0x59f111f1U,
    0x923f82a4U, 0xab1c5ed5U, 0xd807aa98U, 0x12835b01U, 0x243185beU, 0x550c7dc3U,
    0x72be5d74U, 0x80deb1feU, 0x9bdc06a7U, 0xc19bf174U, 0xe49b69c1U, 0xefbe4786U,
    0x0fc19dc6U, 0x240ca1ccU, 0x2de92c6fU, 0x4a7484aaU, 0x5cb0a9dcU, 0x76f988daU,
    0x983e5152U, 0xa831c66dU, 0xb00327c8U, 0xbf597fc7U, 0xc6e00bf3U, 0xd5a79147U,
    0x06ca6351U, 0x14292967U, 0x27b70a85U, 0x2e1b2138U, 0x4d2c6dfcU, 0x53380d13U,
    0x650a7354U, 0x766a0abbU, 0x81c2c92eU, 0x92722c85U, 0xa2bfe8a1U, 0xa81a664bU,
    0xc24b8b70U, 0xc76c51a3U, 0xd192e819U, 0xd6990624U, 0xf40e3585U, 0x106aa070U,
    0x19a4c116U, 0x1e376c08U, 0x2748774cU, 0x34b0bcb5U, 0x391c0cb3U, 0x4ed8aa4aU,
    0x5b9cca4fU, 0x682e6ff3U, 0x748f82eeU, 0x78a5636fU, 0x84c87814U, 0x8cc70208U,
    0x90befffaU, 0xa4506cebU, 0xbef9a3f7U, 0xc67178f2U};

struct Sha256 {
    Sha256() : state{0x6a09e667U, 0xbb67ae85U, 0x3c6ef372U, 0xa54ff53aU,
        0x510e527fU, 0x9b05688cU, 0x1f83d9abU, 0x5be0cd19U},
        length(0), block(), used(0) {}

    void update(const uint8_t* data, size_t size) {
        while (size != 0) {
            const size_t copy = std::min(size, sizeof(block) - used);
            std::memcpy(block + used, data, copy);
            used += copy;
            data += copy;
            size -= copy;
            length += static_cast<uint64_t>(copy) * 8ULL;
            if (used == sizeof(block)) {
                transform(block);
                used = 0;
            }
        }
    }

    void final(uint8_t output[32]) {
        block[used++] = 0x80;
        if (used > 56) {
            while (used < 64) block[used++] = 0;
            transform(block);
            used = 0;
        }
        while (used < 56) block[used++] = 0;
        for (int index = 7; index >= 0; --index)
            block[used++] = static_cast<uint8_t>(length >> (index * 8));
        transform(block);
        for (size_t index = 0; index < 8; ++index) {
            output[index * 4] = static_cast<uint8_t>(state[index] >> 24);
            output[index * 4 + 1] = static_cast<uint8_t>(state[index] >> 16);
            output[index * 4 + 2] = static_cast<uint8_t>(state[index] >> 8);
            output[index * 4 + 3] = static_cast<uint8_t>(state[index]);
        }
    }

private:
    static uint32_t rotr(uint32_t value, uint32_t bits) {
        return (value >> bits) | (value << (32U - bits));
    }

    void transform(const uint8_t input[64]) {
        uint32_t words[64] = {};
        for (size_t index = 0; index < 16; ++index)
            words[index] = (static_cast<uint32_t>(input[index * 4]) << 24) |
                (static_cast<uint32_t>(input[index * 4 + 1]) << 16) |
                (static_cast<uint32_t>(input[index * 4 + 2]) << 8) |
                static_cast<uint32_t>(input[index * 4 + 3]);
        for (size_t index = 16; index < 64; ++index) {
            const uint32_t s0 = rotr(words[index - 15], 7) ^ rotr(words[index - 15], 18) ^
                (words[index - 15] >> 3);
            const uint32_t s1 = rotr(words[index - 2], 17) ^ rotr(words[index - 2], 19) ^
                (words[index - 2] >> 10);
            words[index] = words[index - 16] + s0 + words[index - 7] + s1;
        }
        uint32_t a = state[0], b = state[1], c = state[2], d = state[3];
        uint32_t e = state[4], f = state[5], g = state[6], h = state[7];
        for (size_t index = 0; index < 64; ++index) {
            const uint32_t s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
            const uint32_t choose = (e & f) ^ ((~e) & g);
            const uint32_t temp1 = h + s1 + choose + kSha256K[index] + words[index];
            const uint32_t s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
            const uint32_t majority = (a & b) ^ (a & c) ^ (b & c);
            const uint32_t temp2 = s0 + majority;
            h = g; g = f; f = e; e = d + temp1; d = c; c = b; b = a; a = temp1 + temp2;
        }
        state[0] += a; state[1] += b; state[2] += c; state[3] += d;
        state[4] += e; state[5] += f; state[6] += g; state[7] += h;
    }

    uint32_t state[8];
    uint64_t length;
    uint8_t block[64];
    size_t used;
};

bool valid_path(const std::string& path) {
    if (path.empty() || path.size() > 4095 || path.find('\\') != std::string::npos ||
            path.find('\0') != std::string::npos || path.find(':') != std::string::npos ||
            path.find("//") != std::string::npos ||
            path.back() == '/') return false;
    size_t start = path.front() == '/' ? 1 : 0;
    if (start == path.size()) return false;
    while (start < path.size()) {
        const size_t slash = path.find('/', start);
        const std::string part = path.substr(
            start, slash == std::string::npos ? std::string::npos : slash - start);
        if (part.empty() || part == "." || part == ".." || part.size() > 255 ||
                part.back() == '.' || part.back() == ' ') return false;
        if (!archive_utf8_component_is_safe(part)) return false;
        if (slash == std::string::npos) break;
        start = slash + 1;
    }
    return true;
}

}  // namespace

SmbTextFile::SmbTextFile(ArchiveRemoteFileOps& ops) : ops_(ops) {}

bool SmbTextFile::safe_text_path(const std::string& path) {
    const size_t slash = path.find_last_of('/');
    const std::string name = slash == std::string::npos ? path : path.substr(slash + 1);
    if (name.size() < 4 || name.size() > 255 || !valid_path(path)) return false;
    std::string folded = name;
    std::transform(folded.begin(), folded.end(), folded.begin(), [](char value) {
        return static_cast<char>(std::tolower(static_cast<unsigned char>(value)));
    });
    return folded.size() >= 4 && folded.compare(folded.size() - 4, 4, ".txt") == 0;
}

SmbTextFingerprint SmbTextFile::from_stat(const ArchiveRemoteStat& stat, const std::string& sha256) {
    SmbTextFingerprint result;
    result.type = stat.type;
    result.size = stat.size;
    result.mtime_available = stat.mtime_available;
    result.mtime_ticks = stat.mtime_ticks_since_1601;
    result.change_time_available = stat.change_time_available;
    result.change_time_ticks = stat.change_time_ticks_since_1601;
    result.identity_available = stat.identity_available;
    result.index_number = stat.index_number;
    result.storage_identity = stat.storage_identity;
    result.sha256 = sha256;
    return result;
}

bool SmbTextFile::same_version(const SmbTextFingerprint& left, const SmbTextFingerprint& right) {
    return left.type == right.type && left.size == right.size &&
        left.mtime_available == right.mtime_available &&
        (!left.mtime_available || left.mtime_ticks == right.mtime_ticks) &&
        left.change_time_available == right.change_time_available &&
        (!left.change_time_available || left.change_time_ticks == right.change_time_ticks) &&
        left.identity_available == right.identity_available &&
        (!left.identity_available || left.index_number == right.index_number) &&
        left.storage_identity == right.storage_identity &&
        left.sha256 == right.sha256;
}

ArchiveRemoteStatus SmbTextFile::read_fingerprint(
        const std::string& path,
        SmbTextFingerprint* fingerprint,
        std::vector<uint8_t>* bytes) const {
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const ArchiveRemoteStatus open_status = ops_.open(path, ARCHIVE_REMOTE_OPEN_READ, &handle);
    if (!open_status.ok()) return open_status;
    ArchiveRemoteStat initial;
    const ArchiveRemoteStatus initial_status = ops_.stat_handle(handle, &initial);
    if (!initial_status.ok()) {
        ops_.close(&handle);
        return initial_status;
    }
    if (initial.type != ARCHIVE_REMOTE_REGULAR_FILE) {
        ops_.close(&handle);
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_UNSUPPORTED_TYPE);
    }
    if (initial.size > 10ULL * 1024ULL * 1024ULL) {
        ops_.close(&handle);
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_TOO_LARGE);
    }
    if (!initial.identity_available) {
        ops_.close(&handle);
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }
    if (initial.storage_identity.empty()) {
        ops_.close(&handle);
        return ArchiveRemoteStatus(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    }
    if (bytes) bytes->clear();
    if (bytes) bytes->reserve(static_cast<size_t>(initial.size));
    uint64_t offset = 0;
    Sha256 sha;
    std::vector<uint8_t> buffer(kArchiveRemoteWriteChunkBytes);
    while (offset < initial.size) {
        const size_t requested = static_cast<size_t>(std::min<uint64_t>(buffer.size(), initial.size - offset));
        size_t actual = 0;
        const ArchiveRemoteStatus read_status = ops_.pread(
            handle, buffer.data(), requested, offset, &actual);
        if (!read_status.ok()) {
            ops_.close(&handle);
            return read_status;
        }
        if (actual == 0 || actual > requested) {
            ops_.close(&handle);
            return ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
        }
        sha.update(buffer.data(), actual);
        if (bytes) bytes->insert(bytes->end(), buffer.begin(), buffer.begin() + actual);
        offset += actual;
    }
    uint8_t digest[32] = {};
    sha.final(digest);
    static const char hex[] = "0123456789abcdef";
    std::string hash(64, '0');
    for (size_t index = 0; index < 32; ++index) {
        hash[index * 2] = hex[digest[index] >> 4];
        hash[index * 2 + 1] = hex[digest[index] & 0x0f];
    }
    ArchiveRemoteStat final_stat;
    const ArchiveRemoteStatus final_status = ops_.stat_handle(handle, &final_stat);
    const bool final_ok = final_status.ok() && final_stat.type == ARCHIVE_REMOTE_REGULAR_FILE &&
        final_stat.size == initial.size &&
        final_stat.identity_available && final_stat.index_number == initial.index_number &&
        final_stat.storage_identity == initial.storage_identity &&
        final_stat.mtime_available == initial.mtime_available &&
        (!initial.mtime_available || final_stat.mtime_ticks_since_1601 == initial.mtime_ticks_since_1601) &&
        final_stat.change_time_available == initial.change_time_available &&
        (!initial.change_time_available ||
            final_stat.change_time_ticks_since_1601 == initial.change_time_ticks_since_1601);
    const ArchiveRemoteStatus close_status = ops_.close(&handle);
    if (!final_status.ok()) return final_status;
    if (!final_ok) return ArchiveRemoteStatus(ARCHIVE_REMOTE_REMOTE_CHANGED);
    if (!close_status.ok()) return close_status;
    if (fingerprint) *fingerprint = from_stat(final_stat, hash);
    return ArchiveRemoteStatus();
}

SmbTextReadResult SmbTextFile::read(const std::string& path) const {
    SmbTextReadResult result;
    if (!safe_text_path(path)) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    /* 首次 fstat、分块读取、末次 fstat/SHA 都绑定 read_fingerprint 打开的同一 handle。 */
    const ArchiveRemoteStatus fingerprint_status = read_fingerprint(
        path, &result.fingerprint, &result.bytes);
    if (!fingerprint_status.ok()) {
        result.code = fingerprint_status.code;
        result.bytes.clear();
        result.fingerprint = SmbTextFingerprint();
        return result;
    }
    return result;
}

SmbTextSaveResult SmbTextFile::save(
        const SmbTextSaveRequest& request,
        uint64_t token,
        const std::string& recovery_token) const {
    SmbTextSaveResult result;
    if (!safe_text_path(request.path) || request.bytes.size() > 2ULL * 1024ULL * 1024ULL) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    const SmbTextFingerprint& selected = request.force ? request.force_expected : request.expected;
    if (request.force && selected.type != ARCHIVE_REMOTE_OTHER && selected.type != ARCHIVE_REMOTE_REGULAR_FILE) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    const bool had_original = request.force
        ? selected.type == ARCHIVE_REMOTE_REGULAR_FILE : request.expected_present;
    if (had_original && selected.type != ARCHIVE_REMOTE_REGULAR_FILE) {
        result.code = ARCHIVE_REMOTE_PROTOCOL;
        return result;
    }
    const std::string& parent_storage = request.parent_storage_identity;
    if ((!parent_storage.empty() && (parent_storage.size() != 64 ||
            parent_storage.find_first_not_of("0123456789abcdef") != std::string::npos ||
            parent_storage == std::string(64, '0'))) ||
            (request.recovery_phase_writer && parent_storage.empty()) ||
            (had_original && !parent_storage.empty() && selected.storage_identity != parent_storage)) {
        result.code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
        return result;
    }
    SmbTextFingerprint current;
    std::vector<uint8_t> ignored;
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus stat_status = ops_.stat(request.path, &stat);
    const bool exists = stat_status.ok();
    if (!exists && stat_status.code != ARCHIVE_REMOTE_NOT_FOUND) {
        result.code = stat_status.code;
        return result;
    }
    if (exists) {
        const ArchiveRemoteStatus current_status = read_fingerprint(
            request.path, &current, &ignored);
        if (!current_status.ok()) {
            result.code = current_status.code;
            return result;
        }
        if (!had_original || !same_version(current, selected)) {
            result.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
            result.fingerprint = current;
            return result;
        }
    } else if (had_original) {
        result.code = ARCHIVE_REMOTE_REMOTE_CHANGED;
        return result;
    }
    ArchiveRemoteStat expected_stat;
    std::string expected_sha256;
    if (had_original) {
        expected_stat.exists = true;
        expected_stat.type = selected.type;
        expected_stat.is_directory = false;
        expected_stat.size = selected.size;
        expected_stat.identity_available = selected.identity_available;
        expected_stat.index_number = selected.index_number;
        expected_stat.mtime_available = selected.mtime_available;
        expected_stat.mtime_ticks_since_1601 = selected.mtime_ticks;
        expected_stat.change_time_available = selected.change_time_available;
        expected_stat.change_time_ticks_since_1601 = selected.change_time_ticks;
        expected_stat.storage_identity = selected.storage_identity;
        expected_sha256 = selected.sha256;
    }
    const std::string transaction_token = recovery_token.empty()
        ? std::to_string(static_cast<unsigned long long>(token)) : recovery_token;
    ArchiveSingleFileTransaction transaction(
        ops_, request.path, transaction_token,
        had_original ? ARCHIVE_COMMIT_OVERWRITE : ARCHIVE_COMMIT_CREATE,
        nullptr, had_original ? &expected_stat : nullptr, expected_sha256);
    const ArchiveTransactionResult prepared = transaction.begin();
    if (!prepared.ok()) {
        result.code = prepared.code;
        result.residual_paths = prepared.residual_paths;
        return result;
    }
    ArchiveRecoveryMarkerMapping recovery_mapping;
    if (request.recovery_phase_writer) {
        ArchiveRemoteStat temporary_stat;
        const ArchiveRemoteStatus temporary_status = ops_.stat_handle(
            transaction.temporary_handle(), &temporary_stat);
        if (!temporary_status.ok() || temporary_stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
                !temporary_stat.identity_available || temporary_stat.index_number == 0 ||
                temporary_stat.storage_identity.empty() ||
                temporary_stat.storage_identity != parent_storage) {
            const ArchiveTransactionResult aborted = transaction.abort(
                temporary_status.ok() ? ARCHIVE_REMOTE_RECOVERY_UNTRUSTED : temporary_status.code);
            result.code = aborted.code;
            result.residual_paths = aborted.residual_paths;
            return result;
        }
        recovery_mapping.temporary_path = transaction.temporary_path();
        recovery_mapping.final_path = transaction.destination_path();
        recovery_mapping.backup_path = transaction.backup_path();
        recovery_mapping.wire_type = ARCHIVE_REMOTE_REGULAR_FILE;
        recovery_mapping.complete = false;
        recovery_mapping.had_original = had_original;
        recovery_mapping.size = 0;
        recovery_mapping.mtime_ticks = 0;
        recovery_mapping.change_time_ticks = 0;
        recovery_mapping.index_number = temporary_stat.index_number;
        recovery_mapping.sha256 = std::string(64, '0');
        recovery_mapping.original_size = had_original ? expected_stat.size : 0;
        recovery_mapping.original_mtime_ticks = had_original && expected_stat.mtime_available
            ? expected_stat.mtime_ticks_since_1601 : 0;
        recovery_mapping.original_change_time_ticks = had_original && expected_stat.change_time_available
            ? expected_stat.change_time_ticks_since_1601 : 0;
        recovery_mapping.original_index_number = had_original ? expected_stat.index_number : 0;
        recovery_mapping.original_sha256 = had_original ? expected_sha256 : std::string(64, '0');
        const int writing_code = request.recovery_phase_writer(1, recovery_mapping);
        if (writing_code != ARCHIVE_REMOTE_OK) {
            const ArchiveTransactionResult aborted = transaction.abort(writing_code);
            result.code = aborted.code;
            result.residual_paths = aborted.residual_paths;
            return result;
        }
    }
    size_t offset = 0;
    while (offset < request.bytes.size()) {
        const size_t count = std::min(kArchiveRemoteWriteChunkBytes, request.bytes.size() - offset);
        const ArchiveRemoteStatus write_status = transaction.write(
            request.bytes.data() + offset, count);
        if (!write_status.ok()) {
            const ArchiveTransactionResult aborted = transaction.abort(write_status.code);
            result.code = aborted.code;
            result.residual_paths = aborted.residual_paths;
            return result;
        }
        offset += count;
    }
    if (request.recovery_phase_writer) {
        ArchiveRemoteStat temporary_stat;
        std::string temporary_sha256;
        const ArchiveRemoteHandle temporary_handle = transaction.temporary_handle();
        const ArchiveRemoteStatus temporary_status = ops_.stat_handle(
            temporary_handle, &temporary_stat);
        const ArchiveRemoteStatus sha_status = temporary_status.ok()
            ? archive_sha256_handle(ops_, temporary_handle, temporary_stat.size, &temporary_sha256)
            : temporary_status;
        ArchiveRemoteStat stable_temporary_stat;
        const ArchiveRemoteStatus stable_status = temporary_status.ok() && sha_status.ok()
            ? ops_.stat_handle(temporary_handle, &stable_temporary_stat)
            : sha_status;
        if (!temporary_status.ok() || !sha_status.ok() || !stable_status.ok() ||
                stable_temporary_stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
                !stable_temporary_stat.identity_available ||
                stable_temporary_stat.index_number == 0 ||
                stable_temporary_stat.storage_identity.empty() ||
                stable_temporary_stat.size != request.bytes.size() ||
                stable_temporary_stat.index_number != temporary_stat.index_number ||
                stable_temporary_stat.storage_identity != temporary_stat.storage_identity ||
                stable_temporary_stat.mtime_available != temporary_stat.mtime_available ||
                (temporary_stat.mtime_available &&
                    stable_temporary_stat.mtime_ticks_since_1601 !=
                        temporary_stat.mtime_ticks_since_1601) ||
                stable_temporary_stat.change_time_available != temporary_stat.change_time_available ||
                (temporary_stat.change_time_available &&
                    stable_temporary_stat.change_time_ticks_since_1601 !=
                        temporary_stat.change_time_ticks_since_1601) ||
                temporary_sha256.size() != 64) {
            const ArchiveTransactionResult aborted = transaction.abort(
                temporary_status.ok() && sha_status.ok() && stable_status.ok()
                    ? ARCHIVE_REMOTE_RECOVERY_UNTRUSTED :
                    (!temporary_status.ok() ? temporary_status.code :
                        (!sha_status.ok() ? sha_status.code : stable_status.code)));
            result.code = aborted.code;
            result.residual_paths = aborted.residual_paths;
            return result;
        }
        recovery_mapping.complete = true;
        recovery_mapping.size = stable_temporary_stat.size;
        recovery_mapping.mtime_ticks = stable_temporary_stat.mtime_available
            ? stable_temporary_stat.mtime_ticks_since_1601 : 0;
        recovery_mapping.change_time_ticks = stable_temporary_stat.change_time_available
            ? stable_temporary_stat.change_time_ticks_since_1601 : 0;
        recovery_mapping.index_number = stable_temporary_stat.index_number;
        recovery_mapping.sha256 = temporary_sha256;
        const int prepared_code = request.recovery_phase_writer(2, recovery_mapping);
        if (prepared_code != ARCHIVE_REMOTE_OK) {
            const ArchiveTransactionResult aborted = transaction.abort(prepared_code);
            result.code = aborted.code;
            result.residual_paths = aborted.residual_paths;
            return result;
        }
    }
    const ArchiveTransactionResult committed = transaction.commit(
        request.recovery_phase_writer != nullptr);
    result.code = committed.code;
    result.committed = committed.committed;
    result.residual_paths = committed.residual_paths;
    if (committed.committed) {
        if (request.recovery_phase_writer) {
            const int committed_code = request.recovery_phase_writer(3, recovery_mapping);
            if (committed_code != ARCHIVE_REMOTE_OK) {
                result.code = committed_code;
                result.committed = true;
                if (had_original) result.residual_paths.push_back(transaction.backup_path());
            } else {
                const ArchiveTransactionResult backup_cleanup = transaction.cleanup_backup();
                if (!backup_cleanup.ok()) {
                    result.code = backup_cleanup.code;
                    result.residual_paths.insert(result.residual_paths.end(),
                        backup_cleanup.residual_paths.begin(), backup_cleanup.residual_paths.end());
                }
            }
        }
        SmbTextReadResult reread = read(request.path);
        if (reread.code != ARCHIVE_REMOTE_OK) {
            result.code = reread.code;
            result.committed = true;
        } else {
            result.fingerprint = reread.fingerprint;
        }
    }
    return result;
}

}  // namespace archive
