#define INITGUID

#include "third_party/7zip/CPP/7zip/ICoder.h"
#include "third_party/7zip/CPP/7zip/IProgress.h"
#include "third_party/7zip/CPP/7zip/IStream.h"
#include "third_party/7zip/CPP/7zip/Archive/IArchive.h"
#include "third_party/7zip/CPP/7zip/IPassword.h"

/* ArchiveExports.cpp 只保留声明，Android 链接侧在此集中定义 CLSID。 */
Z7_DEFINE_GUID(CLSID_CArchiveHandler,
    k_7zip_GUID_Data1,
    k_7zip_GUID_Data2,
    k_7zip_GUID_Data3_Common,
    0x10, 0x00, 0x00, 0x01, 0x10, 0x00, 0x00, 0x00);
