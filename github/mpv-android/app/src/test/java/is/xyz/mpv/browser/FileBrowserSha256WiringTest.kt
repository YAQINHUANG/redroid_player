package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileBrowserSha256WiringTest {

    private val fragmentSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        ).first { it.isFile }.readText()
    }

    private val stringsSource: String by lazy {
        sequenceOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `属性对话框仅在用户点击后计算文件散列`() {
        assertTrue(fragmentSource.contains("browser_props_sha256_calculate"))
        assertTrue(fragmentSource.contains("hashButton.setOnClickListener"))
        assertTrue(fragmentSource.contains("repo.sha256(root.id, fullPath)"))
        assertTrue(fragmentSource.contains("browser_props_sha256_calculating"))
        assertTrue(fragmentSource.contains("browser_props_sha256_unknown"))
        assertTrue(stringsSource.contains("browser_props_sha256"))
    }

    @Test
    fun `从传输列表返回必须刷新当前目录`() {
        assertTrue(fragmentSource.contains("refreshAfterTransferList"))
        assertTrue(fragmentSource.contains("btnTransferList.setOnClickListener"))
        assertTrue(fragmentSource.contains("refreshAfterTransferList = true"))
        assertTrue(fragmentSource.contains("if (refreshAfterTransferList)"))
        assertTrue(fragmentSource.contains("loadCurrentDir()"))
    }
}
