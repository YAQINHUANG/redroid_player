package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileBrowserFolderCountWiringTest {

    private val fragmentSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `浏览器创建目录计数器并传入当前目录数据源`() {
        assertTrue(fragmentSource.contains("private var folderCountLoader"))
        assertTrue(fragmentSource.contains("createFolderCountLoader()"))
        assertTrue(fragmentSource.contains("folderCountLoader = folderCountLoader"))
        assertTrue(fragmentSource.contains("repo.listDir(rootId, path)"))
    }

    @Test
    fun `刷新清理计数缓存且销毁视图关闭计数器`() {
        assertTrue(fragmentSource.contains("folderCountLoader?.invalidateCache()"))
        assertTrue(fragmentSource.contains("folderCountLoader?.close()"))
    }
}
