#ifndef NASPLAYER_HOST_JNI_H
#define NASPLAYER_HOST_JNI_H

#include <cstddef>

typedef unsigned char jboolean;
typedef unsigned char jbyte;
typedef int jint;
typedef long long jlong;
typedef double jdouble;
typedef void *jobject;
typedef jobject jclass;
typedef jobject jstring;
typedef jobject jarray;
typedef jobject jintArray;
typedef void *jmethodID;
typedef void *jfieldID;

struct JNIEnv {
    jclass GetObjectClass(jobject) { return nullptr; }
    jmethodID GetMethodID(jclass, const char *, const char *) { return nullptr; }
    jobject CallObjectMethod(jobject, jmethodID) { return nullptr; }
    jfieldID GetFieldID(jclass, const char *, const char *) { return nullptr; }
    jobject GetObjectField(jobject, jfieldID) { return nullptr; }
    const char *GetStringUTFChars(jstring, jboolean *) { return nullptr; }
    void ReleaseStringUTFChars(jstring, const char *) {}
    bool ExceptionCheck() { return false; }
    jobject CallStaticObjectMethod(jclass, jmethodID, jint, jint, jobject) {
        return nullptr;
    }
    jobject GetStaticObjectField(jclass, jfieldID) { return nullptr; }
    void DeleteLocalRef(jobject) {}
};

typedef void JavaVM;

#define JNIEXPORT extern "C"
#define JNICALL

#endif
