#ifndef NASPLAYER_HOST_ANDROID_LOG_H
#define NASPLAYER_HOST_ANDROID_LOG_H

#include <cstdarg>

enum {
    ANDROID_LOG_ERROR = 6,
    ANDROID_LOG_WARN = 5,
    ANDROID_LOG_INFO = 4,
    ANDROID_LOG_VERBOSE = 2,
};

inline int __android_log_print(int, const char *, const char *, ...) {
    return 0;
}

#endif
