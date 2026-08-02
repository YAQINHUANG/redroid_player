#include "thumbnail_rgba_copy.h"

#include <cassert>
#include <cstdint>
#include <vector>

static void fill_row(std::vector<uint8_t>& bytes, size_t offset, uint8_t value) {
    for (size_t i = 0; i < 8; ++i)
        bytes[offset + i] = static_cast<uint8_t>(value + i);
}

static void test_positive_stride_and_destination_padding() {
    std::vector<uint8_t> source(24, 0xEE);
    fill_row(source, 0, 0x10);
    fill_row(source, 12, 0x20);
    std::vector<uint8_t> destination(24, 0xCC);

    assert(thumbnail::copy_rgba_rows(
        destination.data(), destination.size(), 12,
        source.data(), source.size(), 12, 2, 2));
    for (size_t i = 0; i < 8; ++i) {
        assert(destination[i] == source[i]);
        assert(destination[12 + i] == source[12 + i]);
    }
    assert(destination[8] == 0xCC);
    assert(destination[20] == 0xCC);
}

static void test_negative_stride() {
    std::vector<uint8_t> source(24, 0xEE);
    fill_row(source, 0, 0x30);
    fill_row(source, 12, 0x40);
    std::vector<uint8_t> destination(16, 0xCC);

    assert(thumbnail::copy_rgba_rows(
        destination.data(), destination.size(), 8,
        source.data() + 12, source.size(), -12, 2, 2));
    for (size_t i = 0; i < 8; ++i) {
        assert(destination[i] == source[12 + i]);
        assert(destination[8 + i] == source[i]);
    }
}

static void test_rejects_invalid_bounds() {
    uint8_t source[16] = {};
    uint8_t destination[16] = {};
    assert(!thumbnail::copy_rgba_rows(
        destination, sizeof(destination), 7,
        source, sizeof(source), 8, 2, 1));
    assert(!thumbnail::copy_rgba_rows(
        destination, sizeof(destination), 8,
        source, sizeof(source) - 1, 8, 2, 2));
    assert(!thumbnail::copy_rgba_rows(
        destination, sizeof(destination), 8,
        source, sizeof(source), 4, 2, 1));
    assert(!thumbnail::copy_rgba_rows(
        destination, sizeof(destination), 8,
        source, sizeof(source), 8, 0, 1));
}

int main() {
    test_positive_stride_and_destination_padding();
    test_negative_stride();
    test_rejects_invalid_bounds();
    return 0;
}
