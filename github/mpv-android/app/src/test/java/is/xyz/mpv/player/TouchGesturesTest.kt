package `is`.xyz.mpv.player

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.PropertyChange
import `is`.xyz.mpv.TouchGestures
import `is`.xyz.mpv.TouchGesturesObserver
import `is`.xyz.mpv.timeline.GestureLockOwner
import `is`.xyz.mpv.timeline.TimelineGestureLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * V2-INTERACT-1 切片 A/B/C 触摸手势测试。
 *
 * - A 长按倍速：7 个用例（含 H1/H2/H3/M1 修复回归）
 * - B 双击快进/后退：4 个回归用例
 * - C 画面横滑：3 个回归用例
 *
 * 用 Robolectric 是因为 TouchGestures 依赖 android.view.MotionEvent。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TouchGesturesTest {

    private lateinit var context: Context
    private lateinit var observer: FakeObserver
    private lateinit var gestures: TouchGestures

    /** 假观察者：记录所有 PropertyChange 与 diff，记录 scheduleLongPressCheck 调用 */
    private class FakeObserver : TouchGesturesObserver {
        val changes = mutableListOf<Pair<PropertyChange, Float>>()
        var scheduleLongPressCalled = false

        override fun onPropertyChange(p: PropertyChange, diff: Float) {
            changes += p to diff
        }

        override fun scheduleLongPressCheck() {
            scheduleLongPressCalled = true
        }

        fun reset() {
            changes.clear()
            scheduleLongPressCalled = false
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("touch_gestures_test", Context.MODE_PRIVATE)
        // 写入默认手势映射（与 strings.xml 默认值一致）
        prefs.edit()
            .putString("gesture_horiz", "seek")
            .putString("gesture_vert_left", "bright")
            .putString("gesture_vert_right", "volume")
            .putString("gesture_tap_left", "seek")
            .putString("gesture_tap_center", "playpause")
            .putString("gesture_tap_right", "seek")
            .commit()

        observer = FakeObserver()
        gestures = TouchGestures(observer)
        // 900×1600，trigger = min(900,1600)/30 = 30
        gestures.setMetrics(900f, 1600f)
        gestures.syncSettings(prefs, context.resources)
    }

    /** 构造单指 MotionEvent */
    private fun motionEvent(action: Int, x: Float, y: Float): MotionEvent {
        val now = SystemClock.uptimeMillis()
        return MotionEvent.obtain(now, now, action, x, y, 0)
    }

    /** 构造 ACTION_POINTER_DOWN（第二指落下，action 含 pointerIndex=1） */
    private fun pointerDownEvent(x: Float, y: Float): MotionEvent {
        val now = SystemClock.uptimeMillis()
        val action = MotionEvent.ACTION_POINTER_DOWN or
            (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        return MotionEvent.obtain(now, now, action, x, y, 0)
    }

    // ===== A 长按倍速（7 个）=====

    @Test
    fun longPress_down_500ms_entersSpeedMode_and_observer_receivesLongPressSpeed() {
        // ACTION_DOWN 在视频中央（y=800 避开 5% deadzone）
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        assertTrue(gestures.onTouchEvent(down))
        assertTrue("ACTION_DOWN 应调度 scheduleLongPressCheck", observer.scheduleLongPressCalled)
        down.recycle()

        observer.reset()
        // 500ms 后 observer 回调 checkLongPress
        gestures.checkLongPress()

        assertTrue("应收到 LongPressSpeed(>0.5f)，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.LongPressSpeed && it.second > 0.5f })
    }

    @Test
    fun longPress_up_afterSpeedMode_restoresSpeed_and_releasesLock() {
        // 进入倍速
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        gestures.checkLongPress()
        down.recycle()

        observer.reset()
        // ACTION_UP 退出倍速
        val up = motionEvent(MotionEvent.ACTION_UP, 450f, 800f)
        gestures.onTouchEvent(up)
        up.recycle()

        assertTrue("应收到 LongPressSpeed(0.0f)，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.LongPressSpeed && it.second == 0.0f })
        assertFalse("不应收到 Finalize（H2 修复），实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Finalize })
    }

    @Test
    fun longPress_movement_beyondTrigger_doesNotEnterSpeedMode() {
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        down.recycle()

        // 立即横向移动超过 trigger（dx=200 > 30），进入 ControlSeek
        val move = motionEvent(MotionEvent.ACTION_MOVE, 650f, 800f)
        gestures.onTouchEvent(move)
        move.recycle()

        // 500ms 后 checkLongPress 不应触发（state=ControlSeek != Down）
        observer.reset()
        gestures.checkLongPress()

        assertFalse("移动后不应进入倍速，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.LongPressSpeed })
    }

    @Test
    fun longPress_canceled_releasesGestureLock() {
        // ACTION_DOWN → ACTION_CANCEL
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        down.recycle()

        val cancel = motionEvent(MotionEvent.ACTION_CANCEL, 450f, 800f)
        gestures.onTouchEvent(cancel)
        cancel.recycle()

        // 再次 ACTION_DOWN + checkLongPress 应仍能进入倍速（无残留状态）
        observer.reset()
        val down2 = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down2)
        gestures.checkLongPress()
        down2.recycle()

        assertTrue("CANCEL 后应能重新进入倍速，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.LongPressSpeed && it.second > 0.5f })
    }

    @Test
    fun longPress_speedMode_pointerDown_exitsAndReleasesLock() {
        // 进入倍速
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        gestures.checkLongPress()
        down.recycle()

        observer.reset()
        // ACTION_POINTER_DOWN（第二指落下，H3 修复）
        val pointerDown = pointerDownEvent(500f, 800f)
        val result = gestures.onTouchEvent(pointerDown)
        pointerDown.recycle()

        assertTrue("应收到 LongPressSpeed(0.0f)（H3 exit），实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.LongPressSpeed && it.second == 0.0f })
        assertFalse("ACTION_POINTER_DOWN 应返回 false 让 TimelineController 接管，实际：$result", result)
    }

    @Test
    fun longPress_speedMode_up_emitsExitButNotFinalize() {
        // 进入倍速
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        gestures.checkLongPress()
        down.recycle()

        observer.reset()
        // ACTION_UP 退出倍速（H2：跳过 Finalize）
        val up = motionEvent(MotionEvent.ACTION_UP, 450f, 800f)
        gestures.onTouchEvent(up)
        up.recycle()

        val hasExit = observer.changes.any { it.first == PropertyChange.LongPressSpeed && it.second == 0.0f }
        val hasFinalize = observer.changes.any { it.first == PropertyChange.Finalize }
        assertTrue("应收到 LongPressSpeed(0.0f)，实际：${observer.changes}", hasExit)
        assertFalse("不应收到 Finalize（H2），实际：${observer.changes}", hasFinalize)
    }

    @Test
    fun longPress_speedMode_exit_thenMove_doesNotEnterSeek() {
        // 进入倍速
        val down = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down)
        gestures.checkLongPress()
        down.recycle()

        // ACTION_POINTER_DOWN 退出倍速（state=Up，M1 修复）
        val pointerDown = pointerDownEvent(500f, 800f)
        gestures.onTouchEvent(pointerDown)
        pointerDown.recycle()

        observer.reset()
        // 后续 ACTION_MOVE 不应发 Seek（M1：state=Up，不再进 ControlSeek）
        val move = motionEvent(MotionEvent.ACTION_MOVE, 750f, 800f)
        gestures.onTouchEvent(move)
        move.recycle()

        assertFalse("退出倍速后 MOVE 不应发 Seek，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Seek })
    }

    // ===== B 双击快进/后退（4 个回归）=====

    @Test
    fun doubleTap_left_emitsSeekFixedNegative() {
        // 第一次 tap（左 1/3，x=100 < 300）
        val down1 = motionEvent(MotionEvent.ACTION_DOWN, 100f, 800f)
        gestures.onTouchEvent(down1)
        down1.recycle()
        val up1 = motionEvent(MotionEvent.ACTION_UP, 100f, 800f)
        gestures.onTouchEvent(up1)
        up1.recycle()

        // 第二次 tap（间隔 <300ms）
        Thread.sleep(50)
        observer.reset()
        val down2 = motionEvent(MotionEvent.ACTION_DOWN, 100f, 800f)
        gestures.onTouchEvent(down2)
        down2.recycle()
        val up2 = motionEvent(MotionEvent.ACTION_UP, 100f, 800f)
        gestures.onTouchEvent(up2)
        up2.recycle()

        assertTrue("双击左应发 SeekFixed(负值)，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.SeekFixed && it.second < 0f })
    }

    @Test
    fun doubleTap_right_emitsSeekFixedPositive() {
        val down1 = motionEvent(MotionEvent.ACTION_DOWN, 800f, 800f)
        gestures.onTouchEvent(down1)
        down1.recycle()
        val up1 = motionEvent(MotionEvent.ACTION_UP, 800f, 800f)
        gestures.onTouchEvent(up1)
        up1.recycle()

        Thread.sleep(50)
        observer.reset()
        val down2 = motionEvent(MotionEvent.ACTION_DOWN, 800f, 800f)
        gestures.onTouchEvent(down2)
        down2.recycle()
        val up2 = motionEvent(MotionEvent.ACTION_UP, 800f, 800f)
        gestures.onTouchEvent(up2)
        up2.recycle()

        assertTrue("双击右应发 SeekFixed(正值)，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.SeekFixed && it.second > 0f })
    }

    @Test
    fun doubleTap_center_emitsPlayPause() {
        val down1 = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down1)
        down1.recycle()
        val up1 = motionEvent(MotionEvent.ACTION_UP, 450f, 800f)
        gestures.onTouchEvent(up1)
        up1.recycle()

        Thread.sleep(50)
        observer.reset()
        val down2 = motionEvent(MotionEvent.ACTION_DOWN, 450f, 800f)
        gestures.onTouchEvent(down2)
        down2.recycle()
        val up2 = motionEvent(MotionEvent.ACTION_UP, 450f, 800f)
        gestures.onTouchEvent(up2)
        up2.recycle()

        assertTrue("双击中应发 PlayPause，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.PlayPause })
    }

    @Test
    fun doubleTap_afterMovement_doesNotEmitTap() {
        // ACTION_DOWN → ACTION_MOVE（超过 trigger）→ ACTION_UP
        // 移动后 state=ControlSeek，ACTION_UP 时 processTap 会因 state != Down 而 discard
        val down = motionEvent(MotionEvent.ACTION_DOWN, 100f, 800f)
        gestures.onTouchEvent(down)
        down.recycle()
        val move = motionEvent(MotionEvent.ACTION_MOVE, 500f, 800f) // dx=400 > trigger=30
        gestures.onTouchEvent(move)
        move.recycle()

        observer.reset()
        val up = motionEvent(MotionEvent.ACTION_UP, 500f, 800f)
        gestures.onTouchEvent(up)
        up.recycle()

        assertFalse("movement 后 ACTION_UP 不应发 tap 手势，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.SeekFixed || it.first == PropertyChange.PlayPause })
    }

    // ===== C 画面横滑（3 个回归）=====

    @Test
    fun horizontalDrag_beyondTrigger_emitsSeek() {
        val down = motionEvent(MotionEvent.ACTION_DOWN, 100f, 800f)
        gestures.onTouchEvent(down)
        down.recycle()

        observer.reset()
        // 第一段 MOVE：超过 trigger，触发 Down → ControlSeek 转换并发 Init
        val move1 = motionEvent(MotionEvent.ACTION_MOVE, 300f, 800f)
        gestures.onTouchEvent(move1)
        move1.recycle()
        // 第二段 MOVE：在 ControlSeek 状态下发 Seek
        val move2 = motionEvent(MotionEvent.ACTION_MOVE, 500f, 800f)
        gestures.onTouchEvent(move2)
        move2.recycle()

        assertTrue("横滑应发 Init，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Init })
        assertTrue("横滑应发 Seek，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Seek })
    }

    @Test
    fun verticalDrag_doesNotEmitSeek() {
        // 在右半部（x=700 > width/2=450）触发 ControlVolume（gestureVertRight=volume）
        val down = motionEvent(MotionEvent.ACTION_DOWN, 700f, 800f)
        gestures.onTouchEvent(down)
        down.recycle()

        observer.reset()
        // 竖向移动超过 trigger（dy=100 > 30）
        val move = motionEvent(MotionEvent.ACTION_MOVE, 700f, 700f)
        gestures.onTouchEvent(move)
        move.recycle()

        assertTrue("竖滑应发 Init，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Init })
        assertFalse("竖滑不应发 Seek，实际：${observer.changes}",
            observer.changes.any { it.first == PropertyChange.Seek })
    }

    @Test
    fun timelineGestureLock_heldByTimeline_blocksVideoGesture() {
        val lock = TimelineGestureLock()
        // TIMELINE 持有锁
        assertTrue("TIMELINE 应能获取锁", lock.tryAcquire(GestureLockOwner.TIMELINE))
        // 视频手势应被屏蔽
        assertFalse("TIMELINE 持有锁时 allowsVideoGestures 应为 false",
            lock.allowsVideoGestures())
    }
}
