package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserEntryMetadataWiringTest {

    private val adapterSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt")
        ).first { it.isFile }.readText()
    }

    private val layoutSource: String by lazy {
        sequenceOf(
            File("src/main/res/layout/item_browser_entry.xml"),
            File("app/src/main/res/layout/item_browser_entry.xml")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `文件夹和文件的大小或数量与更新时间分列显示`() {
        assertTrue(layoutSource.contains("@+id/entryMeta"))
        assertTrue(layoutSource.contains("@+id/entryModified"))
        assertTrue(adapterSource.contains("BrowserEntryMetadata.formatSize"))
        assertTrue(adapterSource.contains("BrowserEntryMetadata.formatModified"))
        assertTrue(adapterSource.contains("BrowserEntryMetadata.formatFolderCount"))
    }

    @Test
    fun `目录行接入计数请求并在回收时取消`() {
        assertTrue(adapterSource.contains("BrowserFolderCountRequest.from"))
        assertTrue(adapterSource.contains("folderCountHandle"))
        assertTrue(adapterSource.contains("clearFolderCountRequest"))
    }
}
