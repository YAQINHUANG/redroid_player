LOCAL_PATH:= $(call my-dir)

ifeq ($(TARGET_ARCH_ABI),armeabi-v7a)
PREFIX = $(PREFIX32)
endif
ifeq ($(TARGET_ARCH_ABI),arm64-v8a)
PREFIX = $(PREFIX64)
endif
ifeq ($(TARGET_ARCH_ABI),x86_64)
PREFIX = $(PREFIX_X64)
endif
ifeq ($(TARGET_ARCH_ABI),x86)
PREFIX = $(PREFIX_X86)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libswresample
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libpostproc
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libavutil
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavcodec
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavformat
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libswscale
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavfilter
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libavdevice
LOCAL_SRC_FILES := $(PREFIX)/lib/$(LOCAL_MODULE).so
LOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libmpv
LOCAL_SRC_FILES := $(PREFIX)/lib/libmpv.so
LOCAL_EXPORT_C_INCLUDES := $(PREFIX)/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := libva
LOCAL_SRC_FILES := $(PREFIX)/lib/libva.so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libva-drm
LOCAL_SRC_FILES := $(PREFIX)/lib/libva-drm.so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libdrm
LOCAL_SRC_FILES := $(PREFIX)/lib/libdrm.so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libdrm_intel
LOCAL_SRC_FILES := $(PREFIX)/lib/libdrm_intel.so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

# R0-8: iHD_drv_video.so 不通过 PREBUILT 打包（libva 驱动应运行时 dlopen，不应在 libplayer.so
# 的 DT_NEEDED 中声明，避免驱动异常时 app 崩溃）。由 mpv-android.sh 在 ndk-build 后
# 手动复制到 app/src/main/libs/x86_64/，保持原文件名供 libva 通过 LIBVA_DRIVER_NAME=iHD 加载。

include $(CLEAR_VARS)
LOCAL_MODULE := igdgmm
LOCAL_SRC_FILES := $(PREFIX)/lib/libigdgmm.so
ifneq (,$(wildcard $(LOCAL_SRC_FILES)))
include $(PREBUILT_SHARED_LIBRARY)
endif

include $(CLEAR_VARS)
LOCAL_MODULE := libsmb2
LOCAL_SRC_FILES := smb2/lib/libsmb2.a
LOCAL_EXPORT_C_INCLUDES := $(LOCAL_PATH)/smb2/include
include $(PREBUILT_STATIC_LIBRARY)

include $(LOCAL_PATH)/third_party/7zip/Android.sources.mk

include $(CLEAR_VARS)
LOCAL_MODULE := sevenzip_extract
LOCAL_CFLAGS := -DZ7_ST -D_FILE_OFFSET_BITS=64 -D_LARGEFILE_SOURCE
LOCAL_CPPFLAGS := -std=c++11 -fexceptions -DZ7_ST -D_FILE_OFFSET_BITS=64 -D_LARGEFILE_SOURCE
LOCAL_C_INCLUDES := $(LOCAL_PATH)/third_party/7zip
LOCAL_SRC_FILES := $(addprefix third_party/7zip/,$(SEVENZIP_EXTRACT_SRC_FILES))
include $(BUILD_STATIC_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := sevenzip_create
LOCAL_CFLAGS := -DZ7_ST -D_FILE_OFFSET_BITS=64 -D_LARGEFILE_SOURCE
LOCAL_CPPFLAGS := -std=c++11 -fexceptions -DZ7_ST -D_FILE_OFFSET_BITS=64 -D_LARGEFILE_SOURCE
LOCAL_C_INCLUDES := $(LOCAL_PATH)/third_party/7zip
LOCAL_SRC_FILES := $(addprefix third_party/7zip/,$(SEVENZIP_CREATE_7Z_SRC_FILES))
include $(BUILD_STATIC_LIBRARY)

include $(CLEAR_VARS)

LOCAL_MODULE    := libplayer
LOCAL_CFLAGS    := -Werror
LOCAL_CPPFLAGS  += -std=c++11
LOCAL_C_INCLUDES += $(LOCAL_PATH)/smb2/include $(LOCAL_PATH)/third_party/7zip
LOCAL_SRC_FILES := \
	main.cpp \
	render.cpp \
	log.cpp \
	jni_utils.cpp \
	property.cpp \
	event.cpp \
	thumbnail.cpp \
	thumbnail_headless.cpp \
	smb_error_mapping.cpp \
	smb_text_codec.cpp \
	smb_root_path_guard.cpp \
	smb_trash_delete.cpp \
	smb_stream.cpp \
	archive_smb_io.cpp \
	archive_sha256.cpp \
	archive_transaction.cpp \
	archive_volume_transaction.cpp \
	archive_recovery_marker.cpp \
	smb_directory_handle_guard.cpp \
	smb_text_file.cpp \
	archive_extract.cpp \
	archive_7zip_create.cpp \
	archive_7zip_bridge.cpp \
	archive_7zip_guids.cpp
ifeq ($(NASPLAYER_TEST_SEAMS),1)
LOCAL_SRC_FILES += qa_seam.cpp
LOCAL_CFLAGS += -DNASPLAYER_TEST_SEAMS=1
LOCAL_CPPFLAGS += -DNASPLAYER_TEST_SEAMS=1
endif
LOCAL_LDLIBS    := -llog -latomic -ljnigraphics
LOCAL_SHARED_LIBRARIES := swscale avcodec mpv
# R0-8: x86_64 链入 5 个 VAAPI 链接依赖（iHD_drv_video.so 由 mpv-android.sh 手动复制，不进 DT_NEEDED）
ifeq ($(TARGET_ARCH_ABI),x86_64)
    LOCAL_SHARED_LIBRARIES += libva libva-drm libdrm libdrm_intel igdgmm
endif
LOCAL_STATIC_LIBRARIES := libsmb2
LOCAL_WHOLE_STATIC_LIBRARIES := sevenzip_extract sevenzip_create

include $(BUILD_SHARED_LIBRARY)
