package `is`.xyz.mpv.player

import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.databinding.PlayerBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerControlTouchRoutingTest {

    @Test
    fun detailVisible_realHideControlsHidesAllPanels() {
        val activity = Robolectric.buildActivity(MPVActivity::class.java).get()
        activity.setTheme(R.style.AppTheme_Player)
        val binding = PlayerBinding.inflate(LayoutInflater.from(activity))
        MPVActivity::class.java.getDeclaredField("binding").apply { isAccessible = true }
            .set(activity, binding)
        val gate = MPVActivity::class.java.getDeclaredField("activityUiGate").apply { isAccessible = true }
            .get(activity) as ActivityUiGate
        assertTrue("使用 Activity 真实前台门", gate.allowsUi())
        assertFalse("不得启动实际 Surface", binding.player.isAttachedToWindow)
        // 这里只建立 R01 起点；隐藏结果必须来自下面真实生产入口。
        binding.timelineDetailRoot.visibility = View.VISIBLE
        assertEquals(View.VISIBLE, binding.timelineDetailRoot.visibility)

        activity.hideControls()

        assertEquals("真实 hideControls 必须已经执行", View.GONE, binding.topBar.visibility)
        assertEquals(View.GONE, binding.bottomControls.visibility)
        assertEquals("真实隐藏入口必须同时移除详情的显示与输入", View.GONE,
            binding.timelineDetailRoot.visibility)
    }

    @Test
    fun detailHeaderBlank_rootDispatchReachesRealPlayerExactlyOnce() {
        val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.AppTheme_Player)
        val binding = PlayerBinding.inflate(LayoutInflater.from(context))
        // 仅建立旧布局的详情路由前置；下面的断言观察真实根分发，非显隐规则。
        binding.timelineDetailRoot.visibility = View.VISIBLE
        val density = context.resources.displayMetrics.density
        val width = (360f * density + 0.5f).toInt()
        val height = (800f * density + 0.5f).toInt()
        binding.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        binding.root.layout(0, 0, width, height)
        assertFalse("路由夹具不得启动 Surface", binding.player.isAttachedToWindow)
        val received = mutableListOf<Int>()
        binding.player.setOnTouchListener { _, event -> received.add(event.actionMasked); true }
        val x = 2f * density
        val y = binding.timelineDetailRoot.top + 6f * density
        assertTrue("选择点必须位于真实详情 header 空白内", y > binding.timelineDetailRoot.top &&
            y < binding.timelineDetailStrip.top + binding.timelineDetailRoot.top)
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, downTime + if (action == MotionEvent.ACTION_UP) 16L else 0L,
                action, x, y, 0)
            try { binding.root.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        println("UI_BLANK_DISPATCH point=$x,$y detailTop=${binding.timelineDetailRoot.top} playerActions=$received")
        assertEquals("详情外框空白必须向实际 player 透传一组 DOWN/UP",
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), received)
    }
}
