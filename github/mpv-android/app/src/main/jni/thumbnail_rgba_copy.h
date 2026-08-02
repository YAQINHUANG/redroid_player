#pragma once

#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <limits>

namespace thumbnail {

/** 将 RGBA 行按实际 stride 复制到 Android Bitmap 像素区。 */
inline bool copy_rgba_rows(
    uint8_t* dst,
    size_t dstSize,
    size_t dstRowBytes,
    const uint8_t* src,
    size_t srcSize,
    ptrdiff_t srcStride,
    int width,
    int height
) {
    if (!dst || !src || width <= 0 || height <= 0 || srcStride == 0)
        return false;

    const size_t maxSize = static_cast<size_t>(-1);
    const size_t rowBytes = static_cast<size_t>(width) * 4;
    if (rowBytes / 4 != static_cast<size_t>(width) ||
        dstRowBytes < rowBytes) {
        return false;
    }

    const size_t absStride = srcStride > 0
        ? static_cast<size_t>(srcStride)
        : static_cast<size_t>(-(srcStride + 1)) + 1;
    if (absStride < rowBytes)
        return false;

    const size_t rowCount = static_cast<size_t>(height - 1);
    const size_t maxPtrdiff = static_cast<size_t>(
        std::numeric_limits<ptrdiff_t>::max());
    if (rowCount > 0 && absStride > maxPtrdiff / rowCount)
        return false;
    if (rowCount > 0 && absStride > maxSize / rowCount)
        return false;
    const size_t srcSpan = absStride * rowCount + rowBytes;
    if (srcSpan < rowBytes || srcSpan > srcSize)
        return false;

    if (rowCount > 0 && dstRowBytes > maxSize / rowCount)
        return false;
    const size_t dstSpan = dstRowBytes * rowCount + rowBytes;
    if (dstSpan < rowBytes || dstSpan > dstSize)
        return false;

    for (int y = 0; y < height; ++y) {
        const ptrdiff_t srcOffset = static_cast<ptrdiff_t>(y) * srcStride;
        const size_t dstOffset = static_cast<size_t>(y) * dstRowBytes;
        memcpy(dst + dstOffset, src + srcOffset, rowBytes);
    }
    return true;
}

} // namespace thumbnail
