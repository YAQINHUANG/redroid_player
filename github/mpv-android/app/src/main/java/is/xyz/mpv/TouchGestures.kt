package `is`.xyz.mpv

import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.PointF
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import kotlin.math.*

enum class PropertyChange {
    Init,
    Seek,
    Volume,
    Bright,
    Finalize,

    /* Tap gestures */
    SeekFixed,
    PlayPause,
    Custom,

    /* Long press gestures */
    LongPressSpeed,
}

internal interface TouchGesturesObserver {
    fun onPropertyChange(p: PropertyChange, diff: Float)

    // 调度长按倍速检查：由 MPVActivity 用 Handler.postDelayed(500ms) 实现，
    // 500ms 后回调 gestures.checkLongPress()。
    fun scheduleLongPressCheck()
}

internal class TouchGestures(private val observer: TouchGesturesObserver) {

    private enum class State {
        Up,
        Down,
        ControlSeek,
        ControlVolume,
        ControlBright,
        LongPressSpeed,
    }

    private var state = State.Up
    // relevant movement direction for the current state (0=H, 1=V)
    private var stateDirection = 0

    // timestamp of the last tap (ACTION_UP)
    private var lastTapTime = 0L
    // when the current gesture began
    private var lastDownTime = 0L

    // where user initially placed their finger (ACTION_DOWN)
    private var initialPos = PointF()
    // last non-throttled processed position
    private var lastPos = PointF()

    private var width = 0f
    private var height = 0f
    // minimum movement which triggers a Control state
    private var trigger = 0f

    // 长按倍速调度标记：ACTION_DOWN 时置 true，500ms 后由 checkLongPress() 消费
    private var longPressScheduled = false

    // which property change should be invoked where
    private var gestureHoriz = State.Down
    private var gestureVertLeft = State.Down
    private var gestureVertRight = State.Down
    private var tapGestureLeft : PropertyChange? = null
    private var tapGestureCenter : PropertyChange? = null
    private var tapGestureRight : PropertyChange? = null

    private inline fun checkFloat(vararg n: Float): Boolean {
        return !n.any { it.isInfinite() || it.isNaN() }
    }
    private inline fun assertFloat(vararg n: Float) {
        if (!checkFloat(*n))
            throw IllegalArgumentException()
    }

    fun setMetrics(width: Float, height: Float) {
        assertFloat(width, height)
        this.width = width
        this.height = height
        trigger = min(width, height) / TRIGGER_RATE
    }

    companion object {
        private const val TAG = "mpv"

        // ratio for trigger, 1/Xth of minimum dimension
        // for tap gestures this is the distance that must *not* be moved for it to trigger
        private const val TRIGGER_RATE = 30

        // maximum duration between taps (ms) for a double tap to count
        private const val TAP_DURATION = 300L

        // full sweep from left side to right side is 2:30
        private const val CONTROL_SEEK_MAX = 150f

        // same as below, we rescale it inside MPVActivity
        private const val CONTROL_VOLUME_MAX = 1.5f

        // brightness is scaled 0..1; max's not 1f so that user does not have to start from the bottom
        // if they want to go from none to full brightness
        private const val CONTROL_BRIGHT_MAX = 1.5f

        // do not trigger on X% of screen top/bottom
        // this is so that user can open android status bar
        private const val DEADZONE = 5

        // 长按倍速触发的延迟（ms）
        private const val LONG_PRESS_DELAY = 500L

        // 长按倍速期间的移动死区倍率（trigger * 此值），超出则退出倍速
        private const val LONG_PRESS_EXIT_TRIGGER_MULT = 2f
    }

    private fun processTap(p: PointF): Boolean {
        if (state == State.Up) {
            lastDownTime = SystemClock.uptimeMillis()
            // 3 is another arbitrary value here that seems good enough
            if (PointF(lastPos.x - p.x, lastPos.y - p.y).length() > trigger * 3)
                lastTapTime = 0 // last tap was too far away, invalidate
            return true
        }
        // discard if any movement gesture took place
        if (state != State.Down)
            return false

        val now = SystemClock.uptimeMillis()
        if (now - lastDownTime >= TAP_DURATION) {
            lastTapTime = 0 // finger was held too long, reset
            return false
        }
        if (lastTapTime != 0L && now - lastTapTime < TAP_DURATION) {
            // V1-UI-2: 等分左/中/右各 1/3
            when (`is`.xyz.mpv.player.GestureZone.resolve(p.x, width)) {
                `is`.xyz.mpv.player.GestureZone.Zone.LEFT ->
                    tapGestureLeft?.let { sendPropertyChange(it, -1f); return true }
                `is`.xyz.mpv.player.GestureZone.Zone.RIGHT ->
                    tapGestureRight?.let { sendPropertyChange(it, 1f); return true }
                `is`.xyz.mpv.player.GestureZone.Zone.CENTER ->
                    tapGestureCenter?.let { sendPropertyChange(it, 0f); return true }
            }
            lastTapTime = 0
        } else {
            lastTapTime = now
        }
        return false
    }

    private fun processMovement(p: PointF): Boolean {
        // throttle events: only send updates when there's some movement compared to last update
        // 3 here is arbitrary
        if (PointF(lastPos.x - p.x, lastPos.y - p.y).length() < trigger / 3)
            return false
        lastPos.set(p)

        assertFloat(initialPos.x, initialPos.y)
        val dx = p.x - initialPos.x
        val dy = p.y - initialPos.y
        val dr = if (stateDirection == 0) (dx / width) else (-dy / height)

        when (state) {
            State.Up -> {}
            State.Down -> {
                // we might get into one of Control states if user moves enough
                if (abs(dx) > trigger) {
                    state = gestureHoriz
                    stateDirection = 0
                } else if (abs(dy) > trigger) {
                    state = if (initialPos.x > width / 2) gestureVertRight else gestureVertLeft
                    stateDirection = 1
                }
                // send Init so that it has a chance to cache values before we start modifying them
                if (state != State.Down)
                    sendPropertyChange(PropertyChange.Init, 0f)
            }
            State.ControlSeek ->
                sendPropertyChange(PropertyChange.Seek, CONTROL_SEEK_MAX * dr)
            State.ControlVolume ->
                sendPropertyChange(PropertyChange.Volume, CONTROL_VOLUME_MAX * dr)
            State.ControlBright ->
                sendPropertyChange(PropertyChange.Bright, CONTROL_BRIGHT_MAX * dr)
            State.LongPressSpeed -> {
                // 倍速期间不进入 ControlSeek；移动超出死区则退出倍速
                val moved = PointF(initialPos.x - p.x, initialPos.y - p.y).length()
                if (moved > trigger * LONG_PRESS_EXIT_TRIGGER_MULT) {
                    exitLongPressSpeed()
                }
            }
        }
        return state != State.Up && state != State.Down
    }

    private fun sendPropertyChange(p: PropertyChange, diff: Float) {
        observer.onPropertyChange(p, diff)
    }

    // 长按倍速：由 observer 在 ACTION_DOWN 后 500ms 调度调用
    fun checkLongPress() {
        if (state == State.Down && longPressScheduled) {
            longPressScheduled = false
            state = State.LongPressSpeed
            // 禁止后续双击触发（与 processTap 的 lastTapTime 机制配合）
            lastTapTime = 0
            sendPropertyChange(PropertyChange.LongPressSpeed, 1.0f)
        }
    }

    // 退出倍速模式：发 exit 事件，state=Up（不再进 ControlSeek，需重新 ACTION_DOWN）
    private fun exitLongPressSpeed() {
        longPressScheduled = false
        sendPropertyChange(PropertyChange.LongPressSpeed, 0.0f)
        state = State.Up
    }

    fun reset() {
        state = State.Up
        longPressScheduled = false
        lastTapTime = 0L
    }

    fun syncSettings(prefs: SharedPreferences, resources: Resources) {
        val get: (String, Int) -> String = { key, defaultRes ->
            val v = prefs.getString(key, "")
            if (v.isNullOrEmpty()) resources.getString(defaultRes) else v
        }
        val map = mapOf(
            "bright" to State.ControlBright,
            "seek" to State.ControlSeek,
            "volume" to State.ControlVolume
        )
        val map2 = mapOf(
            "seek" to PropertyChange.SeekFixed,
            "playpause" to PropertyChange.PlayPause,
            "custom" to PropertyChange.Custom
        )

        gestureHoriz = map[get("gesture_horiz", R.string.pref_gesture_horiz_default)] ?: State.Down
        gestureVertLeft = map[get("gesture_vert_left", R.string.pref_gesture_vert_left_default)] ?: State.Down
        gestureVertRight = map[get("gesture_vert_right", R.string.pref_gesture_vert_right_default)] ?: State.Down
        tapGestureLeft = map2[get("gesture_tap_left", R.string.pref_gesture_tap_left_default)]
        tapGestureCenter = map2[get("gesture_tap_center", R.string.pref_gesture_tap_center_default)]
        tapGestureRight = map2[get("gesture_tap_right", R.string.pref_gesture_tap_right_default)]
    }

    fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_CANCEL) {
            val cancelled = state
            reset()
            when (cancelled) {
                State.LongPressSpeed -> sendPropertyChange(PropertyChange.LongPressSpeed, 0f)
                State.ControlSeek, State.ControlVolume, State.ControlBright ->
                    sendPropertyChange(PropertyChange.Finalize, 0f)
                State.Up, State.Down -> Unit
            }
            return cancelled != State.Up
        }
        if (width < 1 || height < 1) {
            Log.w(TAG, "TouchGestures: width or height not set!")
            return false
        }
        if (!checkFloat(e.x, e.y)) {
            Log.w(TAG, "TouchGestures: ignoring invalid point ${e.x} ${e.y}")
            return false
        }
        var gestureHandled = false
        val point = PointF(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_UP -> {
                if (state == State.Up) return false
                longPressScheduled = false
                if (state == State.LongPressSpeed) {
                    // 倍速模式抬指：发 exit，跳过 Finalize（H2 修复）
                    sendPropertyChange(PropertyChange.LongPressSpeed, 0.0f)
                    state = State.Up
                } else {
                    gestureHandled = processMovement(point) or processTap(point)
                    if (state != State.Down)
                        sendPropertyChange(PropertyChange.Finalize, 0f)
                    state = State.Up
                }
            }
            MotionEvent.ACTION_DOWN -> {
                // deadzone on top/bottom
                if (e.y < height * DEADZONE / 100 || e.y > height * (100 - DEADZONE) / 100)
                    return false
                initialPos.set(point)
                processTap(point)
                lastPos.set(point)
                state = State.Down
                // 调度长按倍速检查（500ms 后由 observer 回调 checkLongPress）
                longPressScheduled = true
                observer.scheduleLongPressCheck()
                // always return true on ACTION_DOWN to continue receiving events
                gestureHandled = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (state == State.LongPressSpeed) {
                    // 倍速期间消费 MOVE 但不走 ControlSeek；超死区则退出
                    processMovement(point)
                    gestureHandled = true
                } else {
                    gestureHandled = processMovement(point)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (state == State.LongPressSpeed) {
                    // 倍速期间第二指落下：立即退出倍速并释放 VIDEO 锁（H1 修复）
                    // 注意：Android 事件分发不会把 player 的事件路由到兄弟 TimelineStripView，
                    // 因此这里只是让 TouchGestures 不消费该事件，让 player.setOnTouchListener 返回 false，
                    // 由用户抬起第一指后重新双指触发时间线密度缩放。
                    // 真机双指验收要求见 AGENTS.md 时间线硬门禁。
                    exitLongPressSpeed()
                    return false
                }
            }
        }
        return gestureHandled
    }
}
