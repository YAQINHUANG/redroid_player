package `is`.xyz.mpv

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerBackNavigationTest {
    @Test
    fun `删除忙碌时阻断返回`() {
        assertEquals(
            PlayerBackAction.BLOCK,
            resolvePlayerBackAction(deleteBusy = true, lockedUi = true, timelineDetailVisible = true),
        )
    }

    @Test
    fun `锁定时优先显示解锁控件`() {
        assertEquals(
            PlayerBackAction.SHOW_UNLOCK,
            resolvePlayerBackAction(deleteBusy = false, lockedUi = true, timelineDetailVisible = true),
        )
    }

    @Test
    fun `时间线详情可见时先关闭详情`() {
        assertEquals(
            PlayerBackAction.CLOSE_TIMELINE,
            resolvePlayerBackAction(deleteBusy = false, lockedUi = false, timelineDetailVisible = true),
        )
    }

    @Test
    fun `普通播放界面返回时直接退出`() {
        assertEquals(
            PlayerBackAction.EXIT,
            resolvePlayerBackAction(deleteBusy = false, lockedUi = false, timelineDetailVisible = false),
        )
    }
}
