package `is`.xyz.mpv.player

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserReturnWiringTest {

    private fun source(path: String): String = sequenceOf(
        File("src/main/$path"),
        File("app/src/main/$path"),
    ).first { it.isFile }.readText()

    @Test
    fun `播放器统一出口使用返回策略并且只启动一次浏览器`() {
        val activity = source("java/is/xyz/mpv/MPVActivity.kt")
        val finishBlock = activity.substringAfter("private fun finishWithResult")
            .substringBefore("private fun destroyPlayerAfterMpvCommandsDrain")
        assertTrue(activity.contains("BrowserReturnPolicy"))
        assertTrue(finishBlock.contains("BrowserReturnPolicy.from"))
        assertTrue(finishBlock.contains("BrowserReturnPolicy.intent"))
        assertTrue(finishBlock.contains("startActivity"))
        assertTrue(finishBlock.contains("finish()"))
    }

    @Test
    fun `删除成功只交付结果不再单独启动浏览器`() {
        val activity = source("java/is/xyz/mpv/MPVActivity.kt")
        val deleteBlock = activity.substringAfter("private fun completeDeleteSuccess")
            .substringBefore("private fun recordHistoryPosition")
        assertTrue(deleteBlock.contains("finishWithResult"))
        assertTrue(deleteBlock.contains("playbackRequests.recordDeletion(request)"))
        assertTrue(!deleteBlock.contains("FileBrowserActivity::class.java"))
    }

    @Test
    fun `浏览器接收复用意图并把目标交给现有Fragment`() {
        val activity = source("java/is/xyz/mpv/browser/FileBrowserActivity.kt")
        val fragment = source("java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        assertTrue(activity.contains("override fun onNewIntent"))
        assertTrue(activity.contains("setIntent(intent)"))
        assertTrue(activity.contains("navigateTo"))
        assertTrue(fragment.contains("fun navigateTo"))
    }
}
