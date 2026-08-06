# 7-Zip 26.02 固定来源的抽取闭包。
# 只编译 ZIP/7z/RAR 的读取 handler、解码器和通用运行时；更新器、写出器和 DLL 导出层不进入 APK。

SEVENZIP_ROOT := $(LOCAL_PATH)/third_party/7zip
SEVENZIP_CPP_ALL_ABS := \
    $(addprefix $(SEVENZIP_ROOT)/CPP/Common/, \
        CRC.cpp CrcReg.cpp DynLimBuf.cpp IntToString.cpp LzFindPrepare.cpp \
        Md5Reg.cpp MyMap.cpp MyString.cpp MyVector.cpp MyWindows.cpp MyXml.cpp \
        NewHandler.cpp Sha1Prepare.cpp Sha1Reg.cpp Sha256Prepare.cpp Sha256Reg.cpp \
        Sha3Reg.cpp Sha512Prepare.cpp Sha512Reg.cpp StringConvert.cpp StringToInt.cpp \
        UTFConvert.cpp Wildcard.cpp Xxh64Reg.cpp XzCrc64Init.cpp XzCrc64Reg.cpp) \
    $(addprefix $(SEVENZIP_ROOT)/CPP/Windows/, \
        FileDir.cpp FileFind.cpp FileIO.cpp FileName.cpp PropVariant.cpp \
        PropVariantConv.cpp PropVariantUtils.cpp Synchronization.cpp System.cpp \
        TimeUtils.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Common/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Compress/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Crypto/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Archive/Common/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Archive/7z/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Archive/Zip/*.cpp) \
    $(wildcard $(SEVENZIP_ROOT)/CPP/7zip/Archive/Rar/*.cpp) \
    $(SEVENZIP_ROOT)/CPP/7zip/Archive/ArchiveExports.cpp

SEVENZIP_CPP_ALL := $(patsubst $(SEVENZIP_ROOT)/%,%,$(SEVENZIP_CPP_ALL_ABS))

SEVENZIP_EXTRACT_SRC_FILES := $(filter-out \
    %DllExports.cpp \
    %DllExportsCompress.cpp \
    %DllExports2Compress.cpp \
    %/Out.cpp \
    %/Update.cpp \
    %/7zHandlerOut.cpp \
    %/7zOut.cpp \
    %/7zUpdate.cpp, \
    $(SEVENZIP_CPP_ALL)) \
    $(patsubst $(SEVENZIP_ROOT)/%,%,$(wildcard $(SEVENZIP_ROOT)/C/*.c))

# V1.9 压缩只额外启用 7z 更新器；分卷由上层的可寻址 SMB 输出流切分，
# 不启用上游尚标记为未完成的 Z7_7Z_VOL 实验格式。
SEVENZIP_CREATE_7Z_SRC_FILES := \
	CPP/7zip/Archive/7z/7zHandlerOut.cpp \
	CPP/7zip/Archive/7z/7zOut.cpp \
	CPP/7zip/Archive/7z/7zUpdate.cpp
