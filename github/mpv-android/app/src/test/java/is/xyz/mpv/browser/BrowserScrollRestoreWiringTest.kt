package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserScrollRestoreWiringTest {

    private val fragmentSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        ).first { it.isFile }.readText()
    }

    private val adapterSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/BrowserAdapter.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `适配器提供只读快照且目录加载后恢复锚点`() {
        assertTrue(adapterSource.contains("fun snapshot(): List<SmbEntry>"))
        assertTrue(fragmentSource.contains("private val scrollMemory = BrowserScrollMemorySession.memory"))
        assertTrue(fragmentSource.contains("private fun saveScrollPosition()"))
        assertTrue(fragmentSource.contains("private fun restoreScrollPosition("))
        assertTrue(fragmentSource.contains("recycler.post"))
    }

    @Test
    fun `进入目录返回和启动播放器前均保存当前位置`() {
        val childEnter = fragmentSource.indexOf("pathSegments.add(entry.name)")
        val playerLaunch = fragmentSource.indexOf("playbackLauncher.launch(")
        val backUp = fragmentSource.indexOf("BrowserBackAction.UP_DIRECTORY")

        assertTrue(childEnter >= 0)
        assertTrue(fragmentSource.lastIndexOf("saveScrollPosition()", childEnter) >= 0)
        assertTrue(playerLaunch >= 0)
        assertTrue(fragmentSource.lastIndexOf("saveScrollPosition()", playerLaunch) >= 0)
        assertTrue(backUp >= 0)
        assertTrue(fragmentSource.indexOf("saveScrollPosition()", backUp) >= 0)
    }

    @Test
    fun `提交列表和应用视图模式后才排队滚动恢复`() {
        val submit = fragmentSource.indexOf("adapter.submit(")
        val viewMode = fragmentSource.indexOf("applyViewMode(rid)", submit)
        val restore = fragmentSource.indexOf("restoreScrollPosition(", viewMode)

        assertTrue(submit >= 0)
        assertTrue(viewMode > submit)
        assertTrue(restore > viewMode)
    }
}
