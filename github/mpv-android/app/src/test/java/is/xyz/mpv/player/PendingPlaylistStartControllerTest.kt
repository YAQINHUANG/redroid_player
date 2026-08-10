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
    fun `播放列表尚未展开时等待而不是回退首项`() {
        val controller = PendingPlaylistStartController()

        controller.begin(2)

        assertEquals(PlaylistStartAction.Wait, controller.onStartFile(1, 0, 0))
        assertEquals(PlaylistStartAction.Switch(2), controller.onStartFile(3, 0, 0))
    }

    @Test
    fun `发出切换后旧索引短暂未更新时继续等待目标项`() {
        val controller = PendingPlaylistStartController()

        controller.begin(2)

        assertEquals(PlaylistStartAction.Switch(2), controller.onStartFile(3, 0, 0))
        assertEquals(PlaylistStartAction.Wait, controller.onStartFile(3, 0, 0))
        assertEquals(PlaylistStartAction.Accept, controller.onStartFile(3, 2, 2))
        assertEquals(PlaylistStartAction.None, controller.onStartFile(3, 2, 2))
    }

    @Test
    fun `索引为零立即接受且长期未展开才安全回退`() {
        val controller = PendingPlaylistStartController()

        controller.begin(0)
        assertEquals(PlaylistStartAction.Accept, controller.onStartFile(5, 0))

        controller.begin(5)
        repeat(20) {
            assertEquals(PlaylistStartAction.Wait, controller.onStartFile(3, 0))
        }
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
