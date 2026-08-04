package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileBrowserDeleteSizeWiringTest {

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
    fun `单项删除确认计算并显示总大小`() {
        val start = fragmentSource.indexOf("private fun showDeleteConfirmDialog")
        val end = fragmentSource.indexOf("private fun formatSize", start)
        val body = fragmentSource.substring(start, end)

        assertTrue(body.contains("repo.calculateTotalSize(root.id, fullPath, entry.isDirectory)"))
        assertTrue(body.contains("val request = directoryActionGate.nextRequest()"))
        assertTrue(body.contains("dialog.setOnDismissListener"))
        assertTrue(body.contains("deleteButton.isEnabled = false"))
        assertTrue(body.contains("!directoryActionGate.isCurrent(request)"))
        assertTrue(fragmentSource.contains("browser_delete_total_size"))
        assertTrue(fragmentSource.contains("browser_delete_size_calculating"))
        assertTrue(fragmentSource.contains("browser_delete_size_unknown"))
    }

    @Test
    fun `批量删除确认计算所有选中项目的总大小`() {
        val start = fragmentSource.indexOf("private fun confirmBatchDelete")
        val end = fragmentSource.indexOf("// 逐项删除", start)
        val body = fragmentSource.substring(start, end)

        assertTrue(body.contains("calculateSelectedTotalSize(root, directoryPath, selected)"))
        assertTrue(body.contains("val directoryPath = currentSmbPath()"))
        assertTrue(body.contains("deleteButton.isEnabled = false"))
        assertTrue(body.contains("!directoryActionGate.isCurrent(request)"))
        assertTrue(fragmentSource.contains("browser_delete_total_size"))
    }

    @Test
    fun `删除总大小的三种状态文案存在`() {
        assertTrue(stringsSource.contains("<string name=\"browser_delete_total_size\">") )
        assertTrue(stringsSource.contains("<string name=\"browser_delete_size_calculating\">") )
        assertTrue(stringsSource.contains("<string name=\"browser_delete_size_unknown\">") )
    }
}
