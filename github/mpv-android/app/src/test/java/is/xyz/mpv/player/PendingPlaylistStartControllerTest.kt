package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingPlaylistStartControllerTest {

    @Test
    fun `目标已经是当前项时接受并只消费一次`() {
        val controller = PendingPlaylistStartController()

        controller.begin(3)

        assertEquals(PlaylistStartAction.Accept, controller.onStartFile(5, 3))
        assertEquals(PlaylistStartAction.None, controller.onStartFile(5, 3))
    }

    @Test
    fun `当前项不是目标时只请求一次切换`() {
        val controller = PendingPlaylistStartController()

        controller.begin(3)

        assertEquals(PlaylistStartAction.Switch(3), controller.onStartFile(5, 0))
        assertEquals(PlaylistStartAction.Accept, controller.onStartFile(5, 3))
        assertEquals(PlaylistStartAction.None, controller.onStartFile(5, 3))
    }

    @Test
    fun `索引为零和越界安全回退`() {
        val controller = PendingPlaylistStartController()

        controller.begin(0)
        assertEquals(PlaylistStartAction.Accept, controller.onStartFile(5, 0))

        controller.begin(5)
        assertEquals(PlaylistStartAction.FallbackZero, controller.onStartFile(3, 0))
        assertEquals(PlaylistStartAction.None, controller.onStartFile(3, 0))
    }

    @Test
    fun `负数目标不产生跳转`() {
        val controller = PendingPlaylistStartController()

        controller.begin(-1)

        assertEquals(PlaylistStartAction.None, controller.onStartFile(3, 0))
    }

    @Test
    fun `START_FILE使用正在播放项索引而不是过渡期的current位置`() {
        val controller = PendingPlaylistStartController()

        controller.begin(1)

        assertEquals(
            PlaylistStartAction.Switch(1),
            controller.onStartFile(
                playlistCount = 3,
                playlistPos = 1,
                playlistPlayingPos = 0,
            ),
        )
    }
}
