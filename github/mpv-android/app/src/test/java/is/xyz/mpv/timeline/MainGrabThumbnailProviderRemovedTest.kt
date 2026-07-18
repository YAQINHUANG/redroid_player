package `is`.xyz.mpv.timeline

import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * R0-3：生产代码不得再保留 MainGrabThumbnailProvider（keyframes + grabThumbnail 死路径）。
 */
class MainGrabThumbnailProviderRemovedTest {

    @Test
    fun mainGrabThumbnailProvider_isRemovedFromClasspath() {
        val exists = runCatching {
            Class.forName("is.xyz.mpv.timeline.MainGrabThumbnailProvider")
        }.isSuccess
        assertFalse(
            "MainGrabThumbnailProvider 必须从生产代码删除，禁止再接线为 Scrub 预览",
            exists
        )
    }
}
