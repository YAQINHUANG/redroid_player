package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingTrackPreferenceAddTest {

    @Test
    fun `只消费同一会话中实际出现的外挂文件`() {
        val pending = PendingTrackPreferenceAdd()
        pending.begin(3L, "file:///Movies/a.zh.srt")
        val tracks = listOf(
            TrackIdentity(4, "eng", "/Movies/a.eng.srt"),
            TrackIdentity(7, "zh", "/Movies/a.zh.srt")
        )

        assertNull(pending.consume(2L, tracks))
        assertEquals(7, pending.consume(3L, tracks)?.id)
        assertNull(pending.consume(3L, tracks))
    }

    @Test
    fun `新会话清除未完成的人工添加`() {
        val pending = PendingTrackPreferenceAdd()
        pending.begin(3L, "nassmb://smb/r1/a.zh.srt")

        pending.clear()

        assertNull(
            pending.consume(
                3L,
                listOf(TrackIdentity(7, "zh", "nassmb://smb/r1/a.zh.srt"))
            )
        )
    }

    @Test
    fun `超时只清除同一会话同一路径的pending`() {
        val pending = PendingTrackPreferenceAdd()
        pending.begin(3L, "file:///Movies/a.zh.srt")

        assertEquals(
            false,
            pending.expire(3L, "file:///Movies/another.zh.srt")
        )
        pending.begin(4L, "file:///Movies/b.zh.srt")
        assertEquals(false, pending.expire(3L, "file:///Movies/a.zh.srt"))
        assertEquals(true, pending.expire(4L, "/Movies/b.zh.srt"))
        assertNull(
            pending.consume(
                4L,
                listOf(TrackIdentity(7, "zh", "/Movies/b.zh.srt"))
            )
        )
    }
}
