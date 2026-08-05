package `is`.xyz.mpv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistNavigationControllerTest {

    @Test
    fun `切换使用正在播放项索引而不是过渡期的current位置`() {
        assertEquals(
            2,
            PlaylistNavigationController.targetIndex(
                playlistCount = 3,
                playlistPos = 0,
                playlistPlayingPos = 1,
                delta = 1,
            ),
        )
        assertEquals(
            0,
            PlaylistNavigationController.targetIndex(
                playlistCount = 3,
                playlistPos = 0,
                playlistPlayingPos = 1,
                delta = -1,
            ),
        )
    }

    @Test
    fun `边界或缺少索引时不发起切换`() {
        assertNull(PlaylistNavigationController.targetIndex(3, 0, 0, -1))
        assertNull(PlaylistNavigationController.targetIndex(3, 0, 2, 1))
        assertNull(PlaylistNavigationController.targetIndex(3, null, null, 1))
    }
}
