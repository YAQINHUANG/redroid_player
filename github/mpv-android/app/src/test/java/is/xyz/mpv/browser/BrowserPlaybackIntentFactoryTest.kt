package `is`.xyz.mpv.browser

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.smb.SmbEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserPlaybackIntentFactoryTest {

    @Test
    fun `播放意图携带完整序列起播索引和浏览器返回上下文`() {
        val entries = listOf(
            SmbEntry("a.mp4", false, 1, 1),
            SmbEntry("b.mkv", false, 1, 1),
        )
        val plan = BrowserPlaybackPlan(entries, startIndex = 1)

        val intent = BrowserPlaybackIntentFactory.create(
            context = ApplicationProvider.getApplicationContext(),
            rootId = 7L,
            parentPath = "Season1",
            plan = plan,
        )

        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals(MPVActivity::class.java.name, intent.component?.className)
        assertEquals("video/*", intent.type)
        assertEquals(
            listOf(
                "nassmb://smb/r7/Season1/a.mp4",
                "nassmb://smb/r7/Season1/b.mkv",
            ),
            intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)
                ?.map { it.toString() },
        )
        assertEquals(1, intent.getIntExtra(MPVActivity.EXTRA_PLAYLIST_START_INDEX, -1))
        assertEquals(
            "nassmb://smb/r7/Season1/b.mkv",
            intent.getStringExtra(MPVActivity.EXTRA_PLAYLIST_START_URI),
        )
        assertTrue(intent.getBooleanExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, false))
        assertTrue(intent.getBooleanExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, false))
        assertEquals(7L, intent.getLongExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, -1L))
        assertEquals("Season1", intent.getStringExtra(MPVActivity.EXTRA_RETURN_PARENT_PATH))
    }

    @Test
    fun `单个视频使用普通查看意图`() {
        val plan = BrowserPlaybackPlan(
            entries = listOf(SmbEntry("only.mp4", false, 1, 1)),
            startIndex = 0,
        )

        val intent = BrowserPlaybackIntentFactory.create(
            context = ApplicationProvider.getApplicationContext(),
            rootId = 7L,
            parentPath = "Season1",
            plan = plan,
        )

        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("nassmb://smb/r7/Season1/only.mp4", intent.dataString)
        assertEquals(null, intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM))
    }
}
