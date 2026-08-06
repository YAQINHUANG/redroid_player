#include "archive_recovery_marker.h"

#include "archive_sha256.h"
#include "archive_utf8.h"

#include <algorithm>
#include <cstring>
#include <fstream>
#include <limits>

namespace archive {
namespace {

const uint32_t kSha256Constants[64] = {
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

class Sha256 {
public:
    Sha256()
        : state_{0x6a09e667U, 0xbb67ae85U, 0x3c6ef372U, 0xa54ff53aU,
            0x510e527fU, 0x9b05688cU, 0x1f83d9abU, 0x5be0cd19U},
          length_(0), block_{}, used_(0) {}

    void update(const uint8_t* data, size_t size) {
        while (size != 0) {
            const size_t count = std::min(size, sizeof(block_) - used_);
            memcpy(block_ + used_, data, count);
            used_ += count;
            data += count;
            size -= count;
            length_ += static_cast<uint64_t>(count) * 8ULL;
            if (used_ == sizeof(block_)) {
                transform(block_);
                used_ = 0;
            }
        }
    }

    void final(uint8_t output[32]) {
        block_[used_++] = 0x80;
        if (used_ > 56) {
            while (used_ < 64) block_[used_++] = 0;
            transform(block_);
            used_ = 0;
        }
        while (used_ < 56) block_[used_++] = 0;
        for (int index = 7; index >= 0; --index)
            block_[used_++] = static_cast<uint8_t>(length_ >> (index * 8));
        transform(block_);
        for (size_t index = 0; index < 8; ++index) {
            output[index * 4] = static_cast<uint8_t>(state_[index] >> 24);
            output[index * 4 + 1] = static_cast<uint8_t>(state_[index] >> 16);
            output[index * 4 + 2] = static_cast<uint8_t>(state_[index] >> 8);
            output[index * 4 + 3] = static_cast<uint8_t>(state_[index]);
        }
    }

private:
    static uint32_t rotate_right(uint32_t value, uint32_t bits) {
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
            const uint32_t s0 = rotate_right(words[index - 15], 7) ^
                rotate_right(words[index - 15], 18) ^ (words[index - 15] >> 3);
            const uint32_t s1 = rotate_right(words[index - 2], 17) ^
                rotate_right(words[index - 2], 19) ^ (words[index - 2] >> 10);
            words[index] = words[index - 16] + s0 + words[index - 7] + s1;
        }
        uint32_t a = state_[0], b = state_[1], c = state_[2], d = state_[3];
        uint32_t e = state_[4], f = state_[5], g = state_[6], h = state_[7];
        for (size_t index = 0; index < 64; ++index) {
            const uint32_t s1 = rotate_right(e, 6) ^ rotate_right(e, 11) ^ rotate_right(e, 25);
            const uint32_t choose = (e & f) ^ ((~e) & g);
            const uint32_t temp1 = h + s1 + choose + kSha256Constants[index] + words[index];
            const uint32_t s0 = rotate_right(a, 2) ^ rotate_right(a, 13) ^ rotate_right(a, 22);
            const uint32_t majority = (a & b) ^ (a & c) ^ (b & c);
            const uint32_t temp2 = s0 + majority;
            h = g; g = f; f = e; e = d + temp1; d = c; c = b; b = a; a = temp1 + temp2;
        }
        state_[0] += a; state_[1] += b; state_[2] += c; state_[3] += d;
        state_[4] += e; state_[5] += f; state_[6] += g; state_[7] += h;
    }

    uint32_t state_[8];
    uint64_t length_;
    uint8_t block_[64];
    size_t used_;
};

std::vector<uint8_t> hmac_sha256(
        const std::vector<uint8_t>& key, const std::vector<uint8_t>& data) {
    uint8_t normalized[64] = {};
    if (key.size() > sizeof(normalized)) {
        Sha256 hash;
        hash.update(key.data(), key.size());
        hash.final(normalized);
    } else if (!key.empty()) {
        memcpy(normalized, key.data(), key.size());
    }
    uint8_t inner_pad[64] = {};
    uint8_t outer_pad[64] = {};
    for (size_t index = 0; index < 64; ++index) {
        inner_pad[index] = normalized[index] ^ 0x36;
        outer_pad[index] = normalized[index] ^ 0x5c;
    }
    Sha256 inner;
    inner.update(inner_pad, sizeof(inner_pad));
    inner.update(data.data(), data.size());
    uint8_t inner_digest[32] = {};
    inner.final(inner_digest);
    Sha256 outer;
    outer.update(outer_pad, sizeof(outer_pad));
    outer.update(inner_digest, sizeof(inner_digest));
    std::vector<uint8_t> result(32);
    outer.final(result.data());
    std::fill(normalized, normalized + sizeof(normalized), 0);
    std::fill(inner_pad, inner_pad + sizeof(inner_pad), 0);
    std::fill(outer_pad, outer_pad + sizeof(outer_pad), 0);
    std::fill(inner_digest, inner_digest + sizeof(inner_digest), 0);
    return result;
}

bool hex_bytes(const std::string& value, size_t byte_count, std::vector<uint8_t>* result) {
    if (!result || value.size() != byte_count * 2) return false;
    result->assign(byte_count, 0);
    for (size_t index = 0; index < byte_count; ++index) {
        const auto digit = [](char value) -> int {
            if (value >= '0' && value <= '9') return value - '0';
            if (value >= 'a' && value <= 'f') return value - 'a' + 10;
            return -1;
        };
        const int high = digit(value[index * 2]);
        const int low = digit(value[index * 2 + 1]);
        if (high < 0 || low < 0) return false;
        (*result)[index] = static_cast<uint8_t>((high << 4) | low);
    }
    return true;
}

void put_u16(std::vector<uint8_t>* value, uint16_t number) {
    value->push_back(static_cast<uint8_t>(number >> 8));
    value->push_back(static_cast<uint8_t>(number));
}

void put_u32(std::vector<uint8_t>* value, uint32_t number) {
    value->push_back(static_cast<uint8_t>(number >> 24));
    value->push_back(static_cast<uint8_t>(number >> 16));
    value->push_back(static_cast<uint8_t>(number >> 8));
    value->push_back(static_cast<uint8_t>(number));
}

void put_u64(std::vector<uint8_t>* value, uint64_t number) {
    for (int index = 7; index >= 0; --index)
        value->push_back(static_cast<uint8_t>(number >> (index * 8)));
}

bool put_string(std::vector<uint8_t>* value, const std::string& text) {
    if (text.size() > 4095 || text.size() > std::numeric_limits<uint16_t>::max()) return false;
    put_u16(value, static_cast<uint16_t>(text.size()));
    value->insert(value->end(), text.begin(), text.end());
    return true;
}

bool safe_token(const std::string& token) {
    if (token.size() != 32) return false;
    return std::all_of(token.begin(), token.end(), [](char value) {
        return (value >= '0' && value <= '9') || (value >= 'a' && value <= 'f');
    });
}

bool safe_path(const std::string& path, bool allow_root) {
    if (path.empty() || path.size() > 4095 || path.find('\\') != std::string::npos ||
            path.find('\0') != std::string::npos || path.find(':') != std::string::npos ||
            path.find("//") != std::string::npos ||
            (path != "/" && path.back() == '/')) return false;
    if (path == "/") return allow_root;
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

bool read_key(const std::string& path, std::vector<uint8_t>* key) {
    if (!key) return false;
    std::ifstream input(path.c_str(), std::ios::binary);
    if (!input.good()) return false;
    key->assign(std::istreambuf_iterator<char>(input), std::istreambuf_iterator<char>());
    if (key->size() != 32 || std::all_of(key->begin(), key->end(), [](uint8_t value) { return value == 0; })) {
        key->clear();
        return false;
    }
    return true;
}

std::vector<uint8_t> encode_marker(
        const ArchiveRecoveryMarkerRequest& request, const std::vector<uint8_t>& key) {
    std::vector<uint8_t> payload;
    put_u64(&payload, request.root_id);
    put_u64(&payload, request.session_epoch);
    put_u64(&payload, request.generation);
    std::vector<uint8_t> token;
    std::vector<uint8_t> storage;
    if (!hex_bytes(request.token, 16, &token) || !hex_bytes(request.storage_identity, 32, &storage))
        return std::vector<uint8_t>();
    payload.insert(payload.end(), token.begin(), token.end());
    if (!put_string(&payload, request.directory)) return std::vector<uint8_t>();
    payload.insert(payload.end(), storage.begin(), storage.end());
    if (request.mappings.size() > 999 || request.mappings.size() > std::numeric_limits<uint16_t>::max())
        return std::vector<uint8_t>();
    put_u16(&payload, static_cast<uint16_t>(request.mappings.size()));
    for (std::vector<ArchiveRecoveryMarkerMapping>::const_iterator it = request.mappings.begin();
            it != request.mappings.end(); ++it) {
        const std::string zero_sha(64, '0');
        if (!put_string(&payload, it->temporary_path) || !put_string(&payload, it->final_path) ||
                !put_string(&payload, it->backup_path) ||
                it->wire_type != ARCHIVE_REMOTE_REGULAR_FILE ||
                (it->complete && (it->index_number == 0 || it->sha256.size() != 64 ||
                    it->sha256 == zero_sha)) ||
                (!it->complete && it->sha256 != zero_sha) ||
                (!it->had_original && (it->original_index_number != 0 ||
                    it->original_sha256 != zero_sha)) ||
                (it->had_original && (it->original_index_number == 0 ||
                    it->original_sha256.size() != 64 || it->original_sha256 == zero_sha)))
            return std::vector<uint8_t>();
        payload.push_back(static_cast<uint8_t>(it->wire_type));
        uint8_t flags = 0;
        if (it->complete) flags |= 1;
        if (it->had_original) flags |= 2;
        payload.push_back(flags);
        put_u64(&payload, it->size);
        put_u64(&payload, it->mtime_ticks);
        put_u64(&payload, it->change_time_ticks);
        put_u64(&payload, it->index_number);
        std::vector<uint8_t> sha;
        std::vector<uint8_t> original_sha;
        if (!hex_bytes(it->sha256, 32, &sha) ||
                !hex_bytes(it->original_sha256, 32, &original_sha))
            return std::vector<uint8_t>();
        payload.insert(payload.end(), sha.begin(), sha.end());
        put_u64(&payload, it->original_size);
        put_u64(&payload, it->original_mtime_ticks);
        put_u64(&payload, it->original_change_time_ticks);
        put_u64(&payload, it->original_index_number);
        payload.insert(payload.end(), original_sha.begin(), original_sha.end());
    }
    if (payload.size() > 2U * 1024U * 1024U - 12U - 32U) return std::vector<uint8_t>();
    std::vector<uint8_t> signed_bytes;
    const uint8_t header[] = {'S', 'M', 'K', '1', 2,
        static_cast<uint8_t>(request.kind), static_cast<uint8_t>(request.phase), 0};
    signed_bytes.insert(signed_bytes.end(), header, header + sizeof(header));
    put_u32(&signed_bytes, static_cast<uint32_t>(payload.size()));
    signed_bytes.insert(signed_bytes.end(), payload.begin(), payload.end());
    const std::vector<uint8_t> mac = hmac_sha256(key, signed_bytes);
    signed_bytes.insert(signed_bytes.end(), mac.begin(), mac.end());
    return signed_bytes;
}

std::string sha256_hex(const std::vector<uint8_t>& value) {
    Sha256 hash;
    hash.update(value.data(), value.size());
    uint8_t digest[32] = {};
    hash.final(digest);
    static const char hex[] = "0123456789abcdef";
    std::string result(64, '0');
    for (size_t index = 0; index < 32; ++index) {
        result[index * 2] = hex[digest[index] >> 4];
        result[index * 2 + 1] = hex[digest[index] & 0x0f];
    }
    return result;
}

bool constant_time_equal(const std::vector<uint8_t>& left, const std::vector<uint8_t>& right) {
    if (left.size() != right.size()) return false;
    uint8_t difference = 0;
    for (size_t index = 0; index < left.size(); ++index) difference |= left[index] ^ right[index];
    return difference == 0;
}

ArchiveRemoteStatus write_and_verify(
        ArchiveRemoteFileOps& ops, const std::string& path, const std::vector<uint8_t>& raw,
        int /*phase*/) {
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const int open_flags = ARCHIVE_REMOTE_OPEN_WRITE | ARCHIVE_REMOTE_OPEN_CREATE_EXCLUSIVE;
    ArchiveRemoteStatus status = ops.open(path, open_flags, &handle);
    if (!status.ok()) return status;
    size_t offset = 0;
    while (offset < raw.size()) {
        size_t actual = 0;
        status = ops.write(handle, raw.data() + offset,
            std::min(kArchiveRemoteWriteChunkBytes, raw.size() - offset), offset, &actual);
        if (!status.ok() || actual == 0 || actual > raw.size() - offset) {
            ops.close(&handle);
            return status.ok() ? ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL) : status;
        }
        offset += actual;
    }
    status = ops.close(&handle);
    if (!status.ok()) return status;
    status = ops.open(path, ARCHIVE_REMOTE_OPEN_READ, &handle);
    if (!status.ok()) return status;
    std::vector<uint8_t> read_back(raw.size());
    offset = 0;
    while (offset < read_back.size()) {
        size_t actual = 0;
        status = ops.pread(handle, read_back.data() + offset,
            std::min(kArchiveRemoteWriteChunkBytes, read_back.size() - offset), offset, &actual);
        if (!status.ok() || actual == 0 || actual > read_back.size() - offset) {
            ops.close(&handle);
            return status.ok() ? ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL) : status;
        }
        offset += actual;
    }
    const ArchiveRemoteStatus close_status = ops.close(&handle);
    if (!close_status.ok()) return close_status;
    return constant_time_equal(raw, read_back)
        ? ArchiveRemoteStatus() : ArchiveRemoteStatus(ARCHIVE_REMOTE_PROTOCOL);
}

}  // namespace

std::string ArchiveRecoveryMarker::path_for(
        const std::string& directory, const std::string& token) {
    const std::string base = directory.empty() || directory == "/" ? "" : directory + "/";
    return base + "." + token + ".mpv-recovery";
}

std::string ArchiveRecoveryMarker::phase_path_for(
        const std::string& directory, const std::string& token, int phase) {
    const std::string base = path_for(directory, token);
    return phase == 1 ? base : base + ".p" + std::to_string(phase);
}

ArchiveRecoveryMarkerResult ArchiveRecoveryMarker::write(
        ArchiveRemoteFileOps& ops, const std::string& key_path,
        const ArchiveRecoveryMarkerRequest& request) {
    ArchiveRecoveryMarkerResult result;
    const size_t max_mappings = request.kind == 1 ? 999U : 3U;
    if (!safe_token(request.token) || request.storage_identity.size() != 64 ||
            request.storage_identity.find_first_not_of("0123456789abcdef") != std::string::npos ||
            request.session_epoch == 0 || request.generation == 0 ||
            (request.kind != 1 && request.kind != 2) ||
            (request.phase < 1 || request.phase > 3) ||
            !safe_path(request.directory, true) || request.mappings.empty() ||
            request.mappings.size() > max_mappings) {
        result.code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
        return result;
    }
    for (std::vector<ArchiveRecoveryMarkerMapping>::const_iterator it = request.mappings.begin();
            it != request.mappings.end(); ++it) {
        const std::string zero_sha(64, '0');
        if (!safe_path(it->temporary_path, false) || !safe_path(it->final_path, false) ||
                !safe_path(it->backup_path, false) ||
                it->wire_type != ARCHIVE_REMOTE_REGULAR_FILE ||
                (it->complete && (it->index_number == 0 || it->sha256.size() != 64 ||
                    it->sha256 == zero_sha)) ||
                (!it->complete && it->sha256 != zero_sha) ||
                (!it->had_original && (it->original_index_number != 0 ||
                    it->original_sha256 != zero_sha)) ||
                (it->had_original && (it->original_index_number == 0 ||
                    it->original_sha256.size() != 64 || it->original_sha256 == zero_sha))) {
            result.code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
            return result;
        }
    }
    std::vector<uint8_t> key;
    if (!read_key(key_path, &key)) {
        result.code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
        return result;
    }
    const std::vector<uint8_t> raw = encode_marker(request, key);
    std::fill(key.begin(), key.end(), 0);
    if (raw.empty()) {
        result.code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
        return result;
    }
    result.marker_path = phase_path_for(request.directory, request.token, request.phase);
    const std::string pending_path = result.marker_path + ".pending";
    result.code = write_and_verify(ops, pending_path, raw, request.phase).code;
    if (result.code == ARCHIVE_REMOTE_OK) {
        const ArchiveRemoteStatus publish_status = ops.rename_no_replace(
            pending_path, result.marker_path);
        result.code = publish_status.code;
        if (!publish_status.ok()) ops.unlink(pending_path);
    }
    if (result.code == ARCHIVE_REMOTE_OK) {
        result.created = true;
        result.marker_sha256 = sha256_hex(raw);
    }
    return result;
}

ArchiveRemoteStatus ArchiveRecoveryMarker::remove(
        ArchiveRemoteFileOps& ops, const ArchiveRecoveryMarkerRequest& request) {
    ArchiveRemoteStatus first_error(ARCHIVE_REMOTE_NOT_FOUND);
    bool removed = false;
    for (int phase = 1; phase <= 3; ++phase) {
        const std::string path = phase_path_for(request.directory, request.token, phase);
        const ArchiveRemoteStatus status = ops.unlink(path);
        if (status.ok()) {
            removed = true;
        } else if (status.code != ARCHIVE_REMOTE_NOT_FOUND &&
                first_error.code == ARCHIVE_REMOTE_NOT_FOUND) {
            first_error = status;
        }
        const ArchiveRemoteStatus pending = ops.unlink(path + ".pending");
        if (pending.ok()) {
            removed = true;
        } else if (pending.code != ARCHIVE_REMOTE_NOT_FOUND &&
                first_error.code == ARCHIVE_REMOTE_NOT_FOUND) {
            first_error = pending;
        }
    }
    if (first_error.code != ARCHIVE_REMOTE_NOT_FOUND) return first_error;
    return removed ? ArchiveRemoteStatus() : first_error;
}

namespace {

bool read_u16(const std::vector<uint8_t>& raw, size_t* offset, uint16_t* value) {
    if (!offset || !value || *offset > raw.size() || raw.size() - *offset < 2) return false;
    *value = static_cast<uint16_t>((raw[*offset] << 8) | raw[*offset + 1]);
    *offset += 2;
    return true;
}

bool read_u32(const std::vector<uint8_t>& raw, size_t* offset, uint32_t* value) {
    if (!offset || !value || *offset > raw.size() || raw.size() - *offset < 4) return false;
    *value = (static_cast<uint32_t>(raw[*offset]) << 24) |
        (static_cast<uint32_t>(raw[*offset + 1]) << 16) |
        (static_cast<uint32_t>(raw[*offset + 2]) << 8) |
        static_cast<uint32_t>(raw[*offset + 3]);
    *offset += 4;
    return true;
}

bool read_u64(const std::vector<uint8_t>& raw, size_t* offset, uint64_t* value) {
    if (!offset || !value || *offset > raw.size() || raw.size() - *offset < 8) return false;
    *value = 0;
    for (size_t index = 0; index < 8; ++index)
        *value = (*value << 8) | raw[*offset + index];
    *offset += 8;
    return true;
}

bool read_bytes(const std::vector<uint8_t>& raw, size_t* offset, size_t count,
        std::vector<uint8_t>* value) {
    if (!offset || !value || *offset > raw.size() || raw.size() - *offset < count) return false;
    value->assign(raw.begin() + *offset, raw.begin() + *offset + count);
    *offset += count;
    return true;
}

std::string hex_string(const std::vector<uint8_t>& value) {
    static const char hex[] = "0123456789abcdef";
    std::string result(value.size() * 2, '0');
    for (size_t index = 0; index < value.size(); ++index) {
        result[index * 2] = hex[value[index] >> 4];
        result[index * 2 + 1] = hex[value[index] & 0x0f];
    }
    return result;
}

bool read_string(const std::vector<uint8_t>& raw, size_t* offset, std::string* value) {
    uint16_t length = 0;
    if (!read_u16(raw, offset, &length) || !value ||
            *offset > raw.size() || raw.size() - *offset < length) return false;
    value->assign(reinterpret_cast<const char*>(raw.data() + *offset), length);
    *offset += length;
    return true;
}

bool parse_marker(const std::vector<uint8_t>& raw, const std::vector<uint8_t>& key,
        ArchiveRecoveryMarkerRequest* result) {
    if (!result || raw.size() < 12U + 32U ||
            raw[0] != 'S' || raw[1] != 'M' || raw[2] != 'K' || raw[3] != '1' ||
            raw[4] != 2 || raw[7] != 0) return false;
    uint32_t payload_size = 0;
    size_t header_size = 8;
    if (!read_u32(raw, &header_size, &payload_size) || payload_size > 2U * 1024U * 1024U ||
            raw.size() != 12U + static_cast<size_t>(payload_size) + 32U) return false;
    std::vector<uint8_t> signed_bytes(raw.begin(), raw.begin() + 12 + payload_size);
    std::vector<uint8_t> actual_mac(raw.end() - 32, raw.end());
    const std::vector<uint8_t> expected_mac = hmac_sha256(key, signed_bytes);
    if (!constant_time_equal(actual_mac, expected_mac)) return false;
    size_t offset = 12;
    ArchiveRecoveryMarkerRequest parsed;
    if (!read_u64(raw, &offset, &parsed.root_id) ||
            !read_u64(raw, &offset, &parsed.session_epoch) ||
            !read_u64(raw, &offset, &parsed.generation)) return false;
    std::vector<uint8_t> bytes;
    if (!read_bytes(raw, &offset, 16, &bytes)) return false;
    parsed.token = hex_string(bytes);
    if (!read_string(raw, &offset, &parsed.directory) ||
            !read_bytes(raw, &offset, 32, &bytes)) return false;
    parsed.storage_identity = hex_string(bytes);
    uint16_t mapping_count = 0;
    const uint16_t max_mappings = raw[5] == 1 ? 999U : 3U;
    if ((raw[5] != 1 && raw[5] != 2) || raw[6] < 1 || raw[6] > 3 ||
            !read_u16(raw, &offset, &mapping_count) || mapping_count == 0 ||
            mapping_count > max_mappings)
        return false;
    parsed.mappings.reserve(mapping_count);
    for (uint16_t index = 0; index < mapping_count; ++index) {
        ArchiveRecoveryMarkerMapping mapping;
        if (!read_string(raw, &offset, &mapping.temporary_path) ||
                !read_string(raw, &offset, &mapping.final_path) ||
                !read_string(raw, &offset, &mapping.backup_path) ||
                offset > raw.size() || raw.size() - offset < 2) return false;
        mapping.wire_type = raw[offset++];
        const uint8_t flags = raw[offset++];
        if ((flags & 0xfc) != 0) return false;
        mapping.complete = (flags & 1) != 0;
        mapping.had_original = (flags & 2) != 0;
        if (!read_u64(raw, &offset, &mapping.size) ||
                !read_u64(raw, &offset, &mapping.mtime_ticks) ||
                !read_u64(raw, &offset, &mapping.change_time_ticks) ||
                !read_u64(raw, &offset, &mapping.index_number) ||
                !read_bytes(raw, &offset, 32, &bytes)) return false;
        mapping.sha256 = hex_string(bytes);
        if (!read_u64(raw, &offset, &mapping.original_size) ||
                !read_u64(raw, &offset, &mapping.original_mtime_ticks) ||
                !read_u64(raw, &offset, &mapping.original_change_time_ticks) ||
                !read_u64(raw, &offset, &mapping.original_index_number) ||
                !read_bytes(raw, &offset, 32, &bytes)) return false;
        mapping.original_sha256 = hex_string(bytes);
        parsed.mappings.push_back(mapping);
    }
    if (offset != 12U + payload_size) return false;
    parsed.kind = raw[5];
    parsed.phase = raw[6];
    *result = parsed;
    return true;
}

void add_recovery_residual(ArchiveRecoveryOutcome* result, const std::string& path) {
    if (!result || path.empty()) return;
    if (std::find(result->residual_paths.begin(), result->residual_paths.end(), path) ==
            result->residual_paths.end()) result->residual_paths.push_back(path);
    if (result->code == ARCHIVE_REMOTE_OK) result->code = ARCHIVE_REMOTE_RECOVERY_UNTRUSTED;
}

enum RecoveryMatch { RECOVERY_MISSING, RECOVERY_MATCHED, RECOVERY_MISMATCH, RECOVERY_ERROR };

struct RecoveryObject {
    RecoveryObject() : match(RECOVERY_MISSING), code(ARCHIVE_REMOTE_OK), handle(kArchiveRemoteInvalidHandle) {}
    RecoveryMatch match;
    int code;
    ArchiveRemoteHandle handle;
};

bool same_recovery_stat(
        const ArchiveRemoteStat& stat,
        uint64_t size,
        uint64_t mtime,
        uint64_t change_time,
        uint64_t index_number,
        const std::string& storage_identity) {
    return stat.exists && stat.type == ARCHIVE_REMOTE_REGULAR_FILE && stat.size == size &&
        stat.identity_available && stat.index_number == index_number &&
        stat.storage_identity == storage_identity &&
        (mtime == 0 || (stat.mtime_available && stat.mtime_ticks_since_1601 == mtime)) &&
        (change_time == 0 ||
            (stat.change_time_available && stat.change_time_ticks_since_1601 == change_time));
}

RecoveryObject open_recovery_object(
        ArchiveRemoteFileOps& ops,
        const std::string& path,
        uint64_t size,
        uint64_t mtime,
        uint64_t change_time,
        uint64_t index_number,
        const std::string& storage_identity,
        const std::string& sha256) {
    RecoveryObject result;
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const ArchiveRemoteStatus open_status = ops.open(
        path, ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_DELETE, &handle);
    if (open_status.code == ARCHIVE_REMOTE_NOT_FOUND) return result;
    if (!open_status.ok()) {
        result.match = RECOVERY_ERROR;
        result.code = open_status.code;
        return result;
    }
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus stat_status = ops.stat_handle(handle, &stat);
    if (!stat_status.ok()) {
        ops.close(&handle);
        result.match = RECOVERY_ERROR;
        result.code = stat_status.code;
        return result;
    }
    if (!same_recovery_stat(stat, size, mtime, change_time, index_number, storage_identity)) {
        ops.close(&handle);
        result.match = RECOVERY_MISMATCH;
        return result;
    }
    std::string actual_sha;
    const ArchiveRemoteStatus sha_status = archive_sha256_handle(ops, handle, stat.size, &actual_sha);
    if (!sha_status.ok()) {
        ops.close(&handle);
        result.match = RECOVERY_ERROR;
        result.code = sha_status.code;
        return result;
    }
    ArchiveRemoteStat after;
    const ArchiveRemoteStatus after_status = ops.stat_handle(handle, &after);
    if (!after_status.ok()) {
        ops.close(&handle);
        result.match = RECOVERY_ERROR;
        result.code = after_status.code;
        return result;
    }
    if (!same_recovery_stat(after, size, mtime, change_time, index_number, storage_identity) ||
            actual_sha != sha256) {
        ops.close(&handle);
        result.match = RECOVERY_MISMATCH;
        return result;
    }
    result.match = RECOVERY_MATCHED;
    result.handle = handle;
    return result;
}

RecoveryObject open_original(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerMapping& mapping,
        const std::string& storage_identity) {
    return open_recovery_object(ops, mapping.final_path, mapping.original_size,
        mapping.original_mtime_ticks, mapping.original_change_time_ticks,
        mapping.original_index_number, storage_identity, mapping.original_sha256);
}

RecoveryObject open_new(
        ArchiveRemoteFileOps& ops,
        const std::string& path,
        const ArchiveRecoveryMarkerMapping& mapping,
        const std::string& storage_identity) {
    return open_recovery_object(ops, path, mapping.size, mapping.mtime_ticks,
        mapping.change_time_ticks, mapping.index_number, storage_identity, mapping.sha256);
}

RecoveryObject open_temp(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerMapping& mapping,
        const std::string& storage_identity) {
    return open_new(ops, mapping.temporary_path, mapping, storage_identity);
}

RecoveryObject open_writing_temp(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerMapping& mapping,
        const std::string& storage_identity) {
    RecoveryObject result;
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const ArchiveRemoteStatus open_status = ops.open(
        mapping.temporary_path,
        ARCHIVE_REMOTE_OPEN_READ | ARCHIVE_REMOTE_OPEN_DELETE,
        &handle);
    if (open_status.code == ARCHIVE_REMOTE_NOT_FOUND) return result;
    if (!open_status.ok()) {
        result.match = RECOVERY_ERROR;
        result.code = open_status.code;
        return result;
    }
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus stat_status = ops.stat_handle(handle, &stat);
    if (!stat_status.ok()) {
        ops.close(&handle);
        result.match = RECOVERY_ERROR;
        result.code = stat_status.code;
        return result;
    }
    if (!stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
            !stat.identity_available || stat.index_number != mapping.index_number ||
            stat.storage_identity != storage_identity) {
        ops.close(&handle);
        result.match = RECOVERY_MISMATCH;
        return result;
    }
    result.match = RECOVERY_MATCHED;
    result.handle = handle;
    return result;
}

void close_recovery_object(ArchiveRemoteFileOps& ops, RecoveryObject* object,
        ArchiveRecoveryOutcome* result) {
    if (!object || object->handle == kArchiveRemoteInvalidHandle) return;
    const ArchiveRemoteStatus status = ops.close(&object->handle);
    if (!status.ok() && result && result->code == ARCHIVE_REMOTE_OK) result->code = status.code;
}

void handle_match_failure(
        ArchiveRecoveryOutcome* result, const std::string& path, const RecoveryObject& object) {
    if (!result) return;
    if (object.match == RECOVERY_ERROR && result->code == ARCHIVE_REMOTE_OK)
        result->code = object.code;
    if (object.match == RECOVERY_MISMATCH || object.match == RECOVERY_ERROR)
        add_recovery_residual(result, path);
}

void recover_writing(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerRequest& marker,
        ArchiveRecoveryOutcome* result) {
    for (std::vector<ArchiveRecoveryMarkerMapping>::const_iterator it = marker.mappings.begin();
            it != marker.mappings.end(); ++it) {
        if (!it->complete) {
            if (it->index_number == 0) {
                ArchiveRemoteStat stat;
                const ArchiveRemoteStatus status = ops.stat(it->temporary_path, &stat);
                if (status.ok()) add_recovery_residual(result, it->temporary_path);
                else if (status.code != ARCHIVE_REMOTE_NOT_FOUND && result->code == ARCHIVE_REMOTE_OK)
                    result->code = status.code;
                continue;
            }
            RecoveryObject temporary = open_writing_temp(ops, *it, marker.storage_identity);
            if (temporary.match == RECOVERY_MISSING) continue;
            if (temporary.match != RECOVERY_MATCHED) {
                handle_match_failure(result, it->temporary_path, temporary);
                continue;
            }
            const ArchiveRemoteStatus delete_status = ops.unlink_handle(temporary.handle);
            if (!delete_status.ok()) add_recovery_residual(result, it->temporary_path);
            close_recovery_object(ops, &temporary, result);
            continue;
        }
        RecoveryObject temporary = open_temp(ops, *it, marker.storage_identity);
        if (temporary.match == RECOVERY_MISSING) continue;
        if (temporary.match != RECOVERY_MATCHED) {
            handle_match_failure(result, it->temporary_path, temporary);
            continue;
        }
        const ArchiveRemoteStatus delete_status = ops.unlink_handle(temporary.handle);
        if (!delete_status.ok()) add_recovery_residual(result, it->temporary_path);
        close_recovery_object(ops, &temporary, result);
    }
}

void recover_prepared_mapping(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerRequest& marker,
        const ArchiveRecoveryMarkerMapping& mapping,
        ArchiveRecoveryOutcome* result) {
    RecoveryObject final_new = open_new(ops, mapping.final_path, mapping, marker.storage_identity);
    if (final_new.match == RECOVERY_ERROR || final_new.match == RECOVERY_MISMATCH)
        handle_match_failure(result, mapping.final_path, final_new);

    RecoveryObject final_original;
    if (mapping.had_original && final_new.match != RECOVERY_MATCHED &&
            final_new.match != RECOVERY_ERROR) {
        final_original = open_original(ops, mapping, marker.storage_identity);
        if (final_original.match == RECOVERY_ERROR || final_original.match == RECOVERY_MISMATCH)
            handle_match_failure(result, mapping.final_path, final_original);
    }

    RecoveryObject backup;
    if (mapping.had_original) {
        backup = open_recovery_object(ops, mapping.backup_path, mapping.original_size,
            mapping.original_mtime_ticks, mapping.original_change_time_ticks,
            mapping.original_index_number, marker.storage_identity, mapping.original_sha256);
        if (backup.match == RECOVERY_ERROR || backup.match == RECOVERY_MISMATCH)
            handle_match_failure(result, mapping.backup_path, backup);
    } else {
        ArchiveRemoteStat backup_stat;
        const ArchiveRemoteStatus backup_status = ops.stat(mapping.backup_path, &backup_stat);
        if (backup_status.ok()) add_recovery_residual(result, mapping.backup_path);
        else if (backup_status.code != ARCHIVE_REMOTE_NOT_FOUND && result->code == ARCHIVE_REMOTE_OK)
            result->code = backup_status.code;
    }

    if (result->residual_paths.empty()) {
        if (final_new.match == RECOVERY_MATCHED) {
            if (mapping.had_original) {
                if (backup.match != RECOVERY_MATCHED) {
                    add_recovery_residual(result, mapping.backup_path);
                } else {
                    ArchiveRemoteStatus delete_status = ops.unlink_handle(final_new.handle);
                    if (!delete_status.ok()) add_recovery_residual(result, mapping.final_path);
                    close_recovery_object(ops, &final_new, result);
                    if (result->residual_paths.empty()) {
                        const ArchiveRemoteStatus restore_status =
                            ops.rename_handle_no_replace(backup.handle, mapping.final_path);
                        if (!restore_status.ok()) add_recovery_residual(result, mapping.final_path);
                    }
                }
            } else {
                const ArchiveRemoteStatus delete_status = ops.unlink_handle(final_new.handle);
                if (!delete_status.ok()) add_recovery_residual(result, mapping.final_path);
            }
        } else if (mapping.had_original && backup.match == RECOVERY_MATCHED &&
                final_original.match != RECOVERY_MATCHED) {
            const ArchiveRemoteStatus restore_status =
                ops.rename_handle_no_replace(backup.handle, mapping.final_path);
            if (!restore_status.ok()) add_recovery_residual(result, mapping.final_path);
        } else if (mapping.had_original && backup.match == RECOVERY_MATCHED &&
                final_original.match == RECOVERY_MATCHED) {
            const ArchiveRemoteStatus delete_status = ops.unlink_handle(backup.handle);
            if (!delete_status.ok()) add_recovery_residual(result, mapping.backup_path);
        }
    }
    close_recovery_object(ops, &final_new, result);
    close_recovery_object(ops, &final_original, result);
    close_recovery_object(ops, &backup, result);

    RecoveryObject temporary;
    if (mapping.complete) {
        temporary = open_temp(ops, mapping, marker.storage_identity);
        if (temporary.match == RECOVERY_MISMATCH || temporary.match == RECOVERY_ERROR)
            handle_match_failure(result, mapping.temporary_path, temporary);
        if (temporary.match == RECOVERY_MATCHED && result->residual_paths.empty()) {
            const ArchiveRemoteStatus delete_status = ops.unlink_handle(temporary.handle);
            if (!delete_status.ok()) add_recovery_residual(result, mapping.temporary_path);
        }
        close_recovery_object(ops, &temporary, result);
    } else {
        ArchiveRemoteStat temporary_stat;
        const ArchiveRemoteStatus temporary_status = ops.stat(mapping.temporary_path, &temporary_stat);
        if (temporary_status.ok()) add_recovery_residual(result, mapping.temporary_path);
        else if (temporary_status.code != ARCHIVE_REMOTE_NOT_FOUND && result->code == ARCHIVE_REMOTE_OK)
            result->code = temporary_status.code;
    }
}

void recover_prepared(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerRequest& marker,
        ArchiveRecoveryOutcome* result) {
    for (std::vector<ArchiveRecoveryMarkerMapping>::const_iterator it = marker.mappings.begin();
            it != marker.mappings.end(); ++it)
        recover_prepared_mapping(ops, marker, *it, result);
}

void recover_committed(
        ArchiveRemoteFileOps& ops,
        const ArchiveRecoveryMarkerRequest& marker,
        ArchiveRecoveryOutcome* result) {
    for (std::vector<ArchiveRecoveryMarkerMapping>::const_iterator it = marker.mappings.begin();
            it != marker.mappings.end(); ++it) {
        RecoveryObject final_new = open_new(ops, it->final_path, *it, marker.storage_identity);
        if (final_new.match != RECOVERY_MATCHED) {
            if (final_new.match == RECOVERY_MISMATCH || final_new.match == RECOVERY_ERROR)
                handle_match_failure(result, it->final_path, final_new);
            else add_recovery_residual(result, it->final_path);
        }
        close_recovery_object(ops, &final_new, result);
        if (it->had_original) {
            RecoveryObject backup = open_recovery_object(ops, it->backup_path,
                it->original_size, it->original_mtime_ticks, it->original_change_time_ticks,
                it->original_index_number, marker.storage_identity, it->original_sha256);
            if (backup.match == RECOVERY_MATCHED && result->residual_paths.empty()) {
                const ArchiveRemoteStatus delete_status = ops.unlink_handle(backup.handle);
                if (!delete_status.ok()) add_recovery_residual(result, it->backup_path);
            } else if (backup.match == RECOVERY_MISMATCH || backup.match == RECOVERY_ERROR) {
                handle_match_failure(result, it->backup_path, backup);
            }
            close_recovery_object(ops, &backup, result);
        }
        RecoveryObject temporary = open_temp(ops, *it, marker.storage_identity);
        if (temporary.match == RECOVERY_MATCHED && result->residual_paths.empty()) {
            const ArchiveRemoteStatus delete_status = ops.unlink_handle(temporary.handle);
            if (!delete_status.ok()) add_recovery_residual(result, it->temporary_path);
        } else if (temporary.match == RECOVERY_MISMATCH || temporary.match == RECOVERY_ERROR) {
            handle_match_failure(result, it->temporary_path, temporary);
        }
        close_recovery_object(ops, &temporary, result);
    }
}

}  // namespace

ArchiveRecoveryOutcome ArchiveRecoveryMarker::recover(
        ArchiveRemoteFileOps& ops,
        const std::string& key_path,
        const ArchiveRecoveryMarkerRequest& expected,
        const std::string& expected_marker_sha256) {
    ArchiveRecoveryOutcome result;
    if (expected_marker_sha256.size() != 64 ||
            expected_marker_sha256.find_first_not_of("0123456789abcdef") != std::string::npos)
        return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    const std::string marker_path = phase_path_for(
        expected.directory, expected.token, expected.phase);
    ArchiveRemoteStat stat;
    const ArchiveRemoteStatus stat_status = ops.stat(marker_path, &stat);
    if (stat_status.code == ARCHIVE_REMOTE_NOT_FOUND) return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_NOT_FOUND);
    if (!stat_status.ok() || !stat.exists || stat.type != ARCHIVE_REMOTE_REGULAR_FILE ||
            stat.size == 0 || stat.size > 2U * 1024U * 1024U)
        return ArchiveRecoveryOutcome(stat_status.ok()
            ? ARCHIVE_REMOTE_RECOVERY_UNTRUSTED : stat_status.code);
    ArchiveRemoteHandle handle = kArchiveRemoteInvalidHandle;
    const ArchiveRemoteStatus open_status = ops.open(marker_path, ARCHIVE_REMOTE_OPEN_READ, &handle);
    if (!open_status.ok()) return ArchiveRecoveryOutcome(open_status.code);
    std::vector<uint8_t> raw(static_cast<size_t>(stat.size));
    size_t offset = 0;
    while (offset < raw.size()) {
        size_t actual = 0;
        const ArchiveRemoteStatus read_status = ops.pread(handle, raw.data() + offset,
            std::min(kArchiveRemoteWriteChunkBytes, raw.size() - offset), offset, &actual);
        if (!read_status.ok() || actual == 0 || actual > raw.size() - offset) {
            ops.close(&handle);
            return ArchiveRecoveryOutcome(read_status.ok()
                ? ARCHIVE_REMOTE_PROTOCOL : read_status.code);
        }
        offset += actual;
    }
    const ArchiveRemoteStatus close_status = ops.close(&handle);
    if (!close_status.ok()) return ArchiveRecoveryOutcome(close_status.code);
    if (sha256_hex(raw) != expected_marker_sha256)
        return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    std::vector<uint8_t> key;
    if (!read_key(key_path, &key)) return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    ArchiveRecoveryMarkerRequest parsed;
    const bool parsed_ok = parse_marker(raw, key, &parsed);
    std::fill(key.begin(), key.end(), 0);
    std::fill(raw.begin(), raw.end(), 0);
    if (!parsed_ok || parsed.root_id != expected.root_id ||
            parsed.directory != expected.directory || parsed.token != expected.token ||
            parsed.session_epoch != expected.session_epoch ||
            parsed.generation != expected.generation || parsed.phase != expected.phase ||
            parsed.kind != expected.kind || parsed.storage_identity != expected.storage_identity)
        return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    if (parsed.phase == 1) recover_writing(ops, parsed, &result);
    else if (parsed.phase == 2) recover_prepared(ops, parsed, &result);
    else if (parsed.phase == 3) recover_committed(ops, parsed, &result);
    else return ArchiveRecoveryOutcome(ARCHIVE_REMOTE_RECOVERY_UNTRUSTED);
    if (result.residual_paths.empty() && result.code == ARCHIVE_REMOTE_OK) {
        const ArchiveRemoteStatus remove_status = remove(ops, expected);
        if (!remove_status.ok() && remove_status.code != ARCHIVE_REMOTE_NOT_FOUND)
            result.code = remove_status.code;
    }
    return result;
}

}  // namespace archive
