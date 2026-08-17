#ifndef NASPLAYER_HOST_ANDROID_BITMAP_H
#define NASPLAYER_HOST_ANDROID_BITMAP_H

#include <cstdint>

#include <jni.h>

typedef struct AndroidBitmapInfo {
    uint32_t width;
    uint32_t height;
    uint32_t stride;
    int format;
    uint32_t flags;
} AndroidBitmapInfo;

enum {
    ANDROID_BITMAP_RESULT_SUCCESS = 0,
    ANDROID_BITMAP_FORMAT_RGBA_8888 = 1,
};

inline int AndroidBitmap_getInfo(JNIEnv *, jobject, AndroidBitmapInfo *) {
    return -1;
}

inline int AndroidBitmap_lockPixels(JNIEnv *, jobject, void **) {
    return -1;
}

inline int AndroidBitmap_unlockPixels(JNIEnv *, jobject) {
    return -1;
}

#endif
