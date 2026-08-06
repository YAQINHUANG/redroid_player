package `is`.xyz.mpv.archive

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 7-Zip 供应链材料契约。
 *
 * 仅验证可追溯源码和许可证资料；不允许以预编译产物替代源码。
 */
class SevenZipSupplyChainContractTest {

    private val projectRoot: File = generateSequence(File(".").canonicalFile) { current ->
        current.parentFile
    }.first { candidate ->
        File(candidate, "github/mpv-android").isDirectory &&
            File(candidate, "docs/PROJECT-PROGRESS.md").isFile
    }

    private val sevenZipRoot = File(
        projectRoot,
        "github/mpv-android/app/src/main/jni/third_party/7zip"
    )

    @Test
    fun `固定上游材料必须声明版本和完整提交`() {
        val upstream = File(sevenZipRoot, "UPSTREAM.md")

        assertTrue("缺少7-Zip上游追溯文件", upstream.isFile)
        val text = upstream.readText()
        assertTrue(text.contains("26.02"))
        assertTrue(text.contains("f9d78aff31a5f2521ae7ddbdc97c4a8855808959"))
        assertTrue(text.contains("https://github.com/ip7z/7zip"))
    }

    @Test
    fun `许可证和sources清单必须随源码同时存在`() {
        val license = File(sevenZipRoot, "LICENSE.txt")
        val sources = File(sevenZipRoot, "Android.sources.mk")
        val assetLicense = File(
            projectRoot,
            "github/mpv-android/app/src/main/assets/licenses/7zip-license.txt"
        )
        val notices = File(projectRoot, "docs/THIRD-PARTY-NOTICES.md")

        assertTrue("缺少7-Zip许可证全文", license.isFile)
        assertTrue("缺少7-Zip Android源码清单", sources.isFile)
        assertTrue("缺少APK内置7-Zip许可证", assetLicense.isFile)
        assertTrue("缺少第三方许可证声明", notices.isFile)
        assertTrue(license.readText().contains("GNU LGPL"))
        assertTrue(assetLicense.readText().contains("GNU LGPL"))
        assertTrue(sources.readText().contains("SEVENZIP_EXTRACT_SRC_FILES"))
    }

    @Test
    fun `源码清单只能引用仓库内的可追溯源码`() {
        val sources = File(sevenZipRoot, "Android.sources.mk")
        assertTrue(sources.isFile)

        val sourceText = sources.readText()
        assertTrue("源码清单必须包含通用运行时", sourceText.contains("CRC.cpp"))
        assertTrue("源码清单必须包含7z handler", sourceText.contains("Archive/7z"))
        assertTrue("源码清单必须包含ZIP handler", sourceText.contains("Archive/Zip"))
        assertTrue("源码清单必须包含RAR handler", sourceText.contains("Archive/Rar"))
        assertTrue("源码清单必须包含C基础代码", sourceText.contains("$(SEVENZIP_ROOT)/C/*.c"))
        assertFalse("源码清单不得逃逸供应链目录", sourceText.contains("../"))

        val requiredSources = listOf(
            "CPP/Common/CRC.cpp",
            "CPP/7zip/Archive/7z/7zHandler.cpp",
            "CPP/7zip/Archive/Zip/ZipHandler.cpp",
            "CPP/7zip/Archive/Rar/RarHandler.cpp",
            "C/7zAlloc.c"
        )
        requiredSources.forEach { relativePath ->
            assertTrue(
                "源码清单引用不存在的文件: $relativePath",
                File(sevenZipRoot, relativePath).isFile
            )
        }
    }

    @Test
    fun `7Zip供应链目录不得提交二进制或构建缓存`() {
        assertTrue("缺少7-Zip可追溯源码目录", sevenZipRoot.isDirectory)

        val forbidden = setOf("a", "so", "o", "obj", "exe", "dll", "zip", "7z", "rar")
        val offenders = sevenZipRoot.walkTopDown()
            .filter { it.isFile }
            .filter { it.extension.lowercase() in forbidden }
            .toList()

        assertFalse("7-Zip供应链目录含禁止二进制或缓存: $offenders", offenders.isNotEmpty())
    }

    @Test
    fun `非Windows BSTR释放前必须覆盖内容`() {
        val runtime = File(sevenZipRoot, "CPP/Common/MyWindows.cpp").readText()
        val freeBody = runtime.substringAfter("void SysFreeString(BSTR bstr)")
            .substringBefore("UINT SysStringByteLen")

        assertTrue("SysFreeString 必须读取 BSTR 字节长度", freeBody.contains("CBstrSizeType"))
        assertTrue("SysFreeString 必须通过 volatile 写入避免被优化", freeBody.contains("volatile Byte"))
        assertTrue("SysFreeString 必须在 free 前清零", freeBody.indexOf("= 0") < freeBody.indexOf("FreeForBSTR"))
    }
}
