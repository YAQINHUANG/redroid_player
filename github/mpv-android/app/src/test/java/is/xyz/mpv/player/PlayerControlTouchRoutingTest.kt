package `is`.xyz.mpv.player

import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.animation.Animator
import android.animation.ValueAnimator
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import `is`.xyz.mpv.R
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.TouchGestures
import `is`.xyz.mpv.TouchGesturesObserver
import `is`.xyz.mpv.PropertyChange
import `is`.xyz.mpv.PlayerBackAction
import `is`.xyz.mpv.resolvePlayerBackAction
import `is`.xyz.mpv.timeline.*
import `is`.xyz.mpv.databinding.PlayerBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerControlTouchRoutingTest {

    @Test
    fun pausedFilmstrip_hiddenToVisible_fillsCurrentAndAdjacent_withoutRepeatedShowWork() {
        for (detail in listOf(false, true)) {
            PlayerControlHarness().use { f ->
                f.show()
                if (detail) f.openDetail()
                f.hide()
                f.paused = true
                assertEquals("隐藏暂停起点应为冷缓存", 0, f.cache.size())
                val refreshes = f.controller.slotRefreshCountForTest
                val model = f.controller.model

                f.show()
                if (detail) f.assertDetail() else f.assertNormal()
                assertEquals("真实显隐入口必须刷新缓存槽", refreshes + 1, f.controller.slotRefreshCountForTest)
                assertEquals("暂停唤醒必须调度当前帧", 1, f.idleTasks.size)
                f.show()
                assertEquals("已显示的重复 show 不得重新扫描槽", refreshes + 1, f.controller.slotRefreshCountForTest)
                assertEquals("重复 show 不得重复调度抓帧", 1, f.idleTasks.size)

                f.idleTasks.removeFirst().invoke()
                f.flush()
                f.executor.runAll()
                f.flush()
                assertEquals("必须执行真实当前帧路径", 1, f.grabs)
                assertTrue("必须执行既有邻槽 worker 路径", f.decodes > 0)
                assertTrue("当前帧和邻槽结果必须写入缓存", f.cache.size() > 1)
                assertTrue("可见条带必须实际收到图", (if (detail) f.binding.timelineDetailStrip
                    else f.binding.timelineMiniStrip).slotBitmapCountForTest() > 0)
                assertTrue("补图不得走主播放器 seek", f.commands.isEmpty())
                assertTrue("显隐恢复应保留当前模型", model === f.controller.model)
            }
        }
    }

    @Test
    fun pausedFilmstrip_showRefreshesExistingCache_withoutNewGrabOrDecode() {
        PlayerControlHarness().use { f ->
            f.show()
            f.paused = true
            f.controller.maybeScheduleIdleFillForTest()
            f.idleTasks.removeFirst().invoke()
            f.flush()
            f.executor.runAll()
            f.flush()
            assertTrue("必须先由真实邻槽路径生成缓存", f.cache.size() > 0)
            val slot = ThumbnailSlotPlanner(f.binding.root.resources.displayMetrics.density *
                FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP).plan(f.controller.model, visibleOnly = true)
                .first { f.cache.get(f.controller.thumbnailKeyForTest(it.timeBucketSec)) != null }
            val bitmap = f.cache.get(f.controller.thumbnailKeyForTest(slot.timeBucketSec))
            // 只清 View 的绘制引用，保留真实 Controller 缓存，模拟重新显示时的回显。
            f.hide()
            f.binding.timelineMiniStrip.setSlotBitmaps(emptyMap())
            f.binding.timelineDetailStrip.setSlotBitmaps(emptyMap())
            val refreshes = f.controller.slotRefreshCountForTest
            val decodes = f.decodes
            val grabs = f.grabs

            f.show()

            assertEquals(refreshes + 1, f.controller.slotRefreshCountForTest)
            assertTrue("显示后应复用原缓存位图", bitmap ===
                f.binding.timelineMiniStrip.bitmapForSlotForTest(slot.timeBucketSec, slot.tCenter))
            f.executor.runAll()
            f.flush()
            assertEquals(decodes, f.decodes)
            assertEquals("缓存命中不得再次抓帧", grabs, f.grabs)
            assertTrue("缓存命中不得重复调度当前帧", f.idleTasks.isEmpty())
            assertTrue(f.commands.isEmpty())
        }
    }

    @Test
    fun filmstripShown_playingPinchScrubOrOperating_doesNotRefreshGrabDecodeOrSeek() {
        for (gate in listOf("playing", "pinch", "scrub", "operating")) {
            PlayerControlHarness().use { f ->
                f.show()
                f.hide()
                f.paused = gate != "playing"
                when (gate) {
                    "pinch" -> f.controller.beginDensityGestureForTest()
                    "scrub" -> f.controller.beginScrubForTest()
                    "operating" -> TimelineController.setOperatingFlag(true)
                }
                f.flush()
                assertFalse("先确认当前补图门确实关闭：$gate", f.controller.canFillThumbnailsForTest())
                val refreshes = f.controller.slotRefreshCountForTest
                val commands = f.commands.toList()

                f.show()
                f.executor.runAll()
                f.flush()

                assertEquals("门禁期间不得扫描或完整重绑：$gate", refreshes, f.controller.slotRefreshCountForTest)
                assertTrue("门禁期间不得调度抓帧：$gate", f.idleTasks.isEmpty())
                assertEquals("门禁期间不得抓帧：$gate", 0, f.grabs)
                assertEquals("门禁期间不得解码：$gate", 0, f.decodes)
                assertEquals("显隐不得增加主播放器命令：$gate", commands, f.commands.toList())
            }
        }
    }

    @Test
    fun visibleControlsAndStrip_consumeRealRootTouchWithoutFallingThroughToPlayer() {
        PlayerControlHarness().use { f ->
            f.show()
            f.tap(f.binding.playBtn)
            assertEquals(listOf(f.binding.playBtn.id), f.clicked)
            assertTrue(f.playerActions.isEmpty())
            f.openDetail()
            f.tap(f.binding.timelineDetailStrip)
            assertTrue("透明条带内部仍是交互区", f.playerActions.isEmpty())
            assertEquals(0, f.closeCalls)
            f.tap(f.binding.timelineDetailClose)
            assertEquals(1, f.closeCalls)
            f.assertNormal()
            assertTrue(f.playerActions.isEmpty())
        }
    }

    @Test
    fun presentation_normalDetailHideShowFade_keepsRealDispatchAndMediaBoundary() {
        PlayerControlHarness().use { f ->
            f.show()
            f.assertNormal()
            f.openDetail()
            f.assertDetail()
            val media = f.mediaCounts()
            f.hide()
            f.assertHidden()
            f.assertHiddenDoesNotClick()
            f.show()
            f.assertDetail()
            val playerBaseline = f.playerActions.size
            f.tapHeaderBlank()
            assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), f.playerActions.drop(playerBaseline))
            f.assertDetail()
            val listener = f.startFade()
            listener.onAnimationEnd(ValueAnimator())
            f.assertHidden()
            f.show()
            f.assertDetail()
            assertEquals("纯呈现不得自行打开/关闭媒体或触发抽帧", media, f.mediaCounts())
            f.assertSingleFade()
        }
    }

    @Test
    fun oldFadeEndAndCancel_sameForeground_cannotHideNewPanelOrClearNewRun() {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val old = f.startFade()
            val sameForeground = f.gate.captureUiToken()
            f.show()
            f.closeDetail()
            f.assertNormal()
            val current = f.startFade()
            assertTrue(f.gate.isCurrent(sameForeground))
            old.onAnimationCancel(ValueAnimator())
            old.onAnimationEnd(ValueAnimator())
            f.assertNormal()
            assertTrue("旧回调不能清除新动画 hasStarted", f.fadeStarted())
            current.onAnimationEnd(ValueAnimator())
            f.assertHidden()
            f.assertSingleFade()
        }
    }

    @Test
    fun lockAndRepeatedUnlock_hideImmediately_restoreSelectedDetailWithoutReopen() {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val media = f.mediaCounts()
            f.call("lockUI"); f.call("lockUI")
            f.assertHidden()
            f.assertHiddenDoesNotClick()
            f.call("onBackPressedImpl")
            assertEquals(View.VISIBLE, f.binding.unlockBtn.visibility)
            f.call("unlockUI"); f.call("unlockUI")
            f.assertDetail()
            assertEquals(media, f.mediaCounts())
            f.assertSingleFade()
        }
    }

    @Test
    fun pipPauseResumeAndStoppedExit_actualPresentationNeverLeaksControls() {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val media = f.mediaCounts()
            f.pip(true)
            f.assertHidden()
            f.gate.onPause(); f.activity.suspendControlPresentation()
            f.gate.onResume()
            f.call("unlockUI")
            f.activity.restoreControlPresentation()
            f.assertHidden()
            assertEquals(View.GONE, f.binding.unlockBtn.visibility)
            f.pip(false)
            f.assertDetail()
            assertEquals(media, f.mediaCounts())
            f.pip(true)
            f.set("activityIsStopped", true)
            f.pip(false)
            f.assertHidden()
            assertEquals(media, f.mediaCounts())
        }
    }

    @Test
    fun visibleAndHiddenBack_closeRealControllerOnce_preserveIntentAndProductOff() {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            var closes = f.closeCalls
            f.call("onBackPressedImpl")
            assertEquals(closes + 1, f.closeCalls)
            f.assertNormal()
            f.openDetail(); f.hide()
            closes = f.closeCalls
            f.controller.setTimelineRenderMode(TimelineRenderMode.PRODUCT_OFF_GONE)
            f.call("onBackPressedImpl")
            assertEquals(closes + 1, f.closeCalls)
            f.assertHidden()
            f.show()
            f.assertNormal(miniGone = true)
            assertEquals(PlayerBackAction.EXIT, resolvePlayerBackAction(false, false, false))
            f.set("deleteBusy", true)
            f.call("onBackPressedImpl")
            assertEquals(closes + 1, f.closeCalls)
            f.set("deleteBusy", false)
        }
    }

    @Test
    fun enterDownAcrossHideLockOrPanelSwitch_cannotActivateOldOrNewButton() {
        PlayerControlHarness().use { f ->
            f.show()
            assertTrue("未挂载 normal 必须有真实合法候选", f.buttons().isNotEmpty())
            f.activateDpad()
            val plates = f.buttons().associate { it.id to it.background }
            f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
            f.call("lockUI")
            f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
            assertEquals(0, f.clicked.size)
            assertTrue(f.buttons().isEmpty())
            f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
            f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
            f.call("unlockUI"); f.show()
            f.activateDpad()
            f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
            f.openDetail()
            f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, longPress = true)
            assertEquals(0, f.clicked.size)
            assertEquals(0, f.closeCalls)
            assertEquals(listOf(f.binding.timelineDetailClose.id), f.buttons().map { it.id })
            f.closeDetail(); f.show()
            for ((id, plate) in plates) assertTrue("DPAD 不得抹去按钮 plate", f.binding.root.findViewById<View>(id).background === plate)
            f.activateDpad()
            f.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
            f.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
            assertEquals("normal 正控制必须实际激活一个合法按钮", 1, f.clicked.size)
            f.assertSingleFade()
        }
    }

    @Test
    fun pausedGateAndDestroyedGate_rejectActualOldFadeCallbacksAndShowRequests() {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val old = f.startFade()
            val token = f.gate.captureUiToken()
            f.gate.onPause(); f.activity.suspendControlPresentation()
            f.assertHidden()
            f.gate.onResume(); f.activity.restoreControlPresentation(); f.show()
            f.assertDetail()
            assertFalse(f.gate.isCurrent(token))
            old.onAnimationEnd(ValueAnimator())
            f.assertDetail()
            val newest = f.startFade()
            val media = f.mediaCounts()
            f.gate.onDestroy(); f.activity.suspendControlPresentation()
            newest.onAnimationCancel(ValueAnimator()); newest.onAnimationEnd(ValueAnimator())
            f.show()
            f.assertHidden()
            f.assertHiddenDoesNotClick()
            assertEquals(media, f.mediaCounts())
            f.assertSingleFade()
        }
    }

    @Test
    fun actualRootPinchCancel_forcedHideMatchesOriginalCancel_andRepeatHideIsIdle() {
        val control = pinchCancelTrace(forceHide = false)
        val forced = pinchCancelTrace(forceHide = true)
        assertEquals("强制隐藏必须与真实原 CANCEL 媒体收束一致", control, forced)
        assertEquals("PiP 强制隐藏也必须沿真实 CANCEL 收束", control, pinchCancelTrace(true, pip = true))
    }

    private fun pinchCancelTrace(forceHide: Boolean, pip: Boolean = false): List<Any> {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val before = f.mediaCounts()
            f.beginPinch()
            assertEquals("双指热期零 seek/grab/decode", before.take(3), f.mediaCounts().take(3))
            assertEquals(1, f.densityStarts)
            if (forceHide) { if (pip) f.pip(true) else f.call("lockUI") } else f.sendSingle(MotionEvent.ACTION_CANCEL)
            f.flush()
            assertEquals(1, f.densityEnds)
            val after = f.mediaCounts()
            if (forceHide) {
                if (pip) f.pip(true) else f.call("lockUI")
                f.hide()
                f.flush()
                assertEquals(after, f.mediaCounts())
                assertEquals(1, f.densityEnds)
            }
            return listOf(f.commands.toList(), f.grabs, f.decodes, f.pausedChanges.toList(), f.densityStarts, f.densityEnds)
        }
    }

    @Test
    fun actualRootScrubCancel_forcedHideMatchesOriginalRestore_andIsNotRepeated() {
        val control = scrubCancelTrace(false)
        assertEquals(control, scrubCancelTrace(true))
        assertEquals(control, scrubCancelTrace(true, pip = true))
    }

    private fun scrubCancelTrace(forceHide: Boolean, pip: Boolean = false): List<Any> {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            val rect = f.bounds(f.binding.timelineDetailStrip)
            f.sendSingle(MotionEvent.ACTION_DOWN, rect.exactCenterX() - 40f, rect.exactCenterY())
            f.sendSingle(MotionEvent.ACTION_MOVE, rect.exactCenterX() + 40f, rect.exactCenterY())
            f.flush()
            assertTrue("真实 Strip 必须进入 Controller scrub", f.controller.isScrubbingForTest)
            if (forceHide) { if (pip) f.pip(true) else f.call("lockUI") } else f.sendSingle(MotionEvent.ACTION_CANCEL)
            f.flush()
            f.controller.onPlaybackTime(12.0)
            f.flush()
            assertEquals("真实 scrub target 只收到一次 cancel", 1, f.scrubCancels)
            val after = f.mediaCounts()
            if (forceHide) {
                if (pip) f.pip(true) else f.call("lockUI")
                f.hide(); f.flush()
                assertEquals(after, f.mediaCounts())
                assertEquals(1, f.scrubCancels)
                f.assertHidden()
            }
            assertTrue("CANCEL 控制组必须经过真实 Gate 的 seek/restore", f.commands.isNotEmpty())
            return listOf(f.commands.toList(), f.grabs, f.decodes, f.pausedChanges.toList(), f.scrubCancels)
        }
    }

    @Test
    fun postedWorkerFrames_hideDoesNotCancelExistingWorkOrReopenMedia() {
        assertEquals(postedFillTrace(false), postedFillTrace(true))
    }

    private fun postedFillTrace(hide: Boolean): List<Int> {
        PlayerControlHarness().use { f ->
            f.show(); f.openDetail()
            f.paused = true
            val planner = ThumbnailSlotPlanner(f.binding.root.resources.displayMetrics.density * FilmstripSlotGeometry.DEFAULT_SLOT_WIDTH_DP)
            val expected = PausedAdjacentFillPlanner(maxSlots = 48).pickEmptyAdjacent(
                planner.plan(f.controller.model, visibleOnly = true).toList(),
                planner.bucketFor(f.controller.model, f.controller.model.playheadT)) { false }
            f.controller.maybeSchedulePausedAdjacentFillForTest()
            f.executor.runAll()
            assertEquals("必须有真实已投递帧作正控制", expected.map { it.tCenter }, f.decodeRequests)
            assertTrue(expected.isNotEmpty())
            val opens = f.openCalls
            if (hide) f.hide() else f.flush()
            assertEquals(expected.size, f.cache.size())
            if (hide) f.assertHidden()
            f.show()
            f.assertDetail()
            assertEquals("恢复不得重新调用 openDetail", opens, f.openCalls)
            assertEquals(expected.size, f.decodes)
            return listOf(f.decodes, f.grabs, f.cache.size(), f.sourceCancels, f.commands.size)
        }
    }

    @Test
    fun realVideoListener_lockCancelsVideoOwnerAndPendingLongPress_once() {
        assertVideoForcedCancel(pip = false)
    }

    @Test
    fun realVideoListener_pipCancelsVideoOwnerAndPendingLongPress_once() {
        assertVideoForcedCancel(pip = true)
    }

    private fun assertVideoForcedCancel(pip: Boolean) {
        PlayerControlHarness(realVideo = true).use { control ->
            control.hide()
            control.videoDown()
            assertEquals(GestureLockOwner.VIDEO, control.controller.gestureLock.owner)
            control.advanceLongPress()
            assertEquals("正常长按必须经过实际 TouchGestures 和 Activity runnable", listOf(1f), control.videoSpeedChanges())
            control.sendSingle(MotionEvent.ACTION_UP, 180f, 400f)
            assertEquals(listOf(1f, 0f), control.videoSpeedChanges())
            assertEquals(GestureLockOwner.NONE, control.controller.gestureLock.owner)
        }
        PlayerControlHarness(realVideo = true).use { f ->
            f.hide()
            f.videoDown()
            assertEquals("必须已通过实际 player listener 取得 VIDEO 所有权", GestureLockOwner.VIDEO, f.controller.gestureLock.owner)
            if (pip) f.pip(true) else f.call("lockUI")
            val ownerAfterHide = f.controller.gestureLock.owner
            if (pip) f.pip(true) else f.call("lockUI")
            f.advanceLongPress()
            println("UI_VIDEO_CANCEL pip=$pip ownerAfterHide=$ownerAfterHide speedEvents=${f.videoSpeedChanges()}")
            assertEquals("强制隐藏的真实 CANCEL 必须释放 VIDEO 所有权", GestureLockOwner.NONE, ownerAfterHide)
            assertTrue("隐藏后原500ms长按任务不能再进入倍速", f.videoSpeedChanges().isEmpty())
        }
    }

    @Test
    fun actualProductionCancel_preservesLastVideoPoint_withoutAddingSeekMovement() {
        val control = videoCancelCoordinateTrace(production = false)
        val actual = videoCancelCoordinateTrace(production = true)
        assertEquals("真实生产 CANCEL 必须与原末触点 CANCEL 产生相同属性收尾", control, actual)
    }

    private fun videoCancelCoordinateTrace(production: Boolean): List<Pair<PropertyChange, Float>> {
        PlayerControlHarness(realVideo = true).use { f ->
            f.hide()
            f.videoDown()
            f.sendSingle(MotionEvent.ACTION_MOVE, 220f, 400f)
            f.sendSingle(MotionEvent.ACTION_MOVE, 260f, 400f)
            assertTrue("真实默认设置的正常横滑必须有 Seek 阳性", f.videoProperties.any { it.first == PropertyChange.Seek && it.second > 0f })
            val baseline = f.videoProperties.size
            if (production) f.call("cancelActiveControlTouch") else f.sendSingle(MotionEvent.ACTION_CANCEL, 260f, 400f)
            f.flush()
            assertEquals(GestureLockOwner.NONE, f.controller.gestureLock.owner)
            val suffix = f.videoProperties.drop(baseline)
            println("UI_VIDEO_CANCEL_COORD production=$production lastPoint=260,400 suffix=$suffix")
            return suffix
        }
    }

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

/** 真实 Activity/Host/Controller 夹具；仅把媒体外部接口换为受控源。 */
internal class PlayerControlHarness(
    fontScale: Float = 1f,
    private val realVideo: Boolean = false,
    useNativePause: Boolean = false,
) : AutoCloseable {
    val activity = Robolectric.buildActivity(MPVActivity::class.java).get()
    val binding: PlayerBinding
    val gate: ActivityUiGate
    val executor = ManualExecutor()
    val cache = ThumbnailMemoryCache()
    val idleTasks = java.util.ArrayDeque<() -> Unit>()
    val commands = java.util.Collections.synchronizedList(mutableListOf<List<String>>())
    val decodeRequests = mutableListOf<Double>()
    val pausedChanges = mutableListOf<Boolean>()
    val playerActions = mutableListOf<Int>()
    val videoProperties = mutableListOf<Pair<PropertyChange, Float>>()
    val clicked = mutableListOf<Int>()
    var paused = false
    var grabs = 0
    var decodes = 0
    var sourceCancels = 0
    var sourceDestroys = 0
    var openCalls = 0
    var closeCalls = 0
    var densityStarts = 0
    var densityEnds = 0
    var scrubCancels = 0
    val controller: TimelineController
    private var viewportWidthDp = 360
    private var viewportHeightDp = 800
    private val fadeHandler: Handler get() = value("fadeHandler")
    private val fade: Runnable get() = value("fadeRunnable")

    init {
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        TimelineController.useMainSeekFill = false
        activity.setTheme(R.style.AppTheme_Player)
        val wantedFontScale = fontScale
        val configuration = Configuration(activity.resources.configuration).apply { this.fontScale = wantedFontScale }
        val context = ContextThemeWrapper(activity.createConfigurationContext(configuration), R.style.AppTheme_Player)
        binding = PlayerBinding.inflate(LayoutInflater.from(context))
        set("binding", binding)
        val observer = object : TouchGesturesObserver {
            override fun onPropertyChange(p: PropertyChange, diff: Float) { videoProperties.add(p to diff) }
            override fun scheduleLongPressCheck() { activity.scheduleLongPressCheck() }
        }
        set("gestures", TouchGestures(if (realVideo) observer else activity))
        gate = value("activityUiGate")
        if (realVideo) call("initListeners") else call("setupTimeline")
        val original: TimelineController = value("timelineController")
        val originalHost = TimelineController::class.java.getDeclaredField("host").apply { isAccessible = true }
            .get(original) as TimelineController.Host
        original.release()
        val host = object : TimelineController.Host by originalHost {
            override fun ownsCurrentMedia(): Boolean = !useNativePause || originalHost.ownsCurrentMedia()
            override fun <T> withCurrentMedia(submit: () -> T): T? =
                if (useNativePause) originalHost.withCurrentMedia(submit) else submit()
            override fun isPaused(): Boolean = if (useNativePause) originalHost.isPaused() else paused
            override fun isPausedForGesture(): Boolean =
                if (useNativePause) originalHost.isPausedForGesture() else paused
            override fun setPaused(value: Boolean) {
                if (useNativePause) originalHost.setPaused(value)
                paused = value
                pausedChanges.add(value)
            }
            override fun isMuted(): Boolean = false
            override fun setMuted(muted: Boolean) {}
            override fun playbackSpeed(): Double = 1.0
            override fun setPlaybackSpeed(speed: Double) {}
            override fun durationSec(): Double = 120.0
            override fun timePosSec(): Double = 12.0
            override fun onTimelineSeekCommitted(t: Double) {}
            override fun showDetail(show: Boolean) {
                if (show) openCalls++ else closeCalls++
                originalHost.showDetail(show)
            }
        }
        controller = TimelineController(
            host = host,
            memoryCache = cache,
            frameSource = object : CurrentFrameThumbnailSource {
                override fun grabCurrentFrame(dimension: Int): Bitmap {
                    grabs++
                    return Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
                }
            },
            idleGrabDispatcher = IdleGrabDispatcher { idleTasks.addLast(it) },
            filmstripFrameSource = object : FilmstripFrameSource {
                override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap {
                    decodes++
                    decodeRequests.add(tSec)
                    return Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
                }
                override fun cancelPending() { sourceCancels++ }
                override fun destroy() { sourceDestroys++ }
            },
            filmstripWorkerExecutor = executor,
            commandExecutor = { commands.add(it.toList()) }
        )
        MpvCommandGate.invalidateMediaGeneration()
        controller.setPlaybackUri("file:///tmp/ui-control-fixture.mkv")
        set("timelineController", controller)
        controller.attachStripListeners()
        controller.onDurationOrViewport(120.0, 360f)
        controller.model.setDensityPxPerSec(40f)
        controller.onPlaybackTime(12.0)
        // 未挂载树无 Choreographer 派发；仅建立与真实 Controller 相同的初始模型引用。
        binding.timelineMiniStrip.bindModel(controller.model)
        binding.timelineDetailStrip.bindModel(controller.model)
        val actual = binding.timelineDetailStrip.listener!!
        binding.timelineDetailStrip.listener = object : TimelineStripView.Listener by actual {
            override fun onDensityGestureStart() { densityStarts++; actual.onDensityGestureStart() }
            override fun onDensityGestureEnd() { densityEnds++; actual.onDensityGestureEnd() }
            override fun onDensityGestureCancel() { densityEnds++; actual.onDensityGestureCancel() }
            override fun onScrubCancel() { scrubCancels++; actual.onScrubCancel() }
        }
        for (group in listOf(binding.botRow5, binding.topBar)) {
            for (i in 0 until group.childCount) {
                val view = group.getChildAt(i)
                if (view.isFocusable) {
                    view.setOnClickListener { clicked.add(it.id) }
                    view.setOnLongClickListener { clicked.add(it.id); true }
                }
            }
        }
        if (!realVideo) binding.player.setOnTouchListener { _, event -> playerActions.add(event.actionMasked); true }
        measure(360, 800)
        value<TouchGestures>("gestures").apply {
            setMetrics(360f, 800f)
            if (realVideo) syncSettings(android.preference.PreferenceManager.getDefaultSharedPreferences(activity), activity.resources)
        }
        assertFalse("真实 player 必须保持未挂载", binding.player.isAttachedToWindow)
    }

    fun call(name: String, vararg args: Any?): Any? {
        val method = MPVActivity::class.java.declaredMethods.single {
            (it.name == name || it.name.startsWith(name + "$")) && it.parameterCount == args.size
        }
        method.isAccessible = true
        return method.invoke(activity, *args)
    }
    fun set(name: String, data: Any?) {
        MPVActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.set(activity, data)
    }
    @Suppress("UNCHECKED_CAST")
    fun <T> value(name: String): T = MPVActivity::class.java.getDeclaredField(name)
        .apply { isAccessible = true }.get(activity) as T
    private fun fadeValue(name: String): Any? = fade.javaClass.getDeclaredField(name)
        .apply { isAccessible = true }.get(fade)
    fun show() { call("showControls"); measure(); flush() }
    fun hide() { activity.hideControls(); measure(); flush() }
    fun openDetail() { call("openTimelineDetail"); measure(); flush() }
    fun closeDetail() { activity.closeTimelineDetail(); measure(); flush() }
    fun flush() {
        assertTrue("真实命令 Gate 必须有界完成", MpvCommandGate.awaitIdle(1000))
        shadowOf(Looper.getMainLooper()).idle()
    }
    fun measure(widthDp: Int = viewportWidthDp, heightDp: Int = viewportHeightDp) {
        viewportWidthDp = widthDp
        viewportHeightDp = heightDp
        val d = binding.root.resources.displayMetrics.density
        val width = (widthDp * d + 0.5f).toInt()
        val height = (heightDp * d + 0.5f).toInt()
        binding.root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        binding.root.layout(0, 0, width, height)
    }
    fun assertNormal(miniGone: Boolean = false) {
        assertEquals(View.VISIBLE, binding.topBar.visibility)
        assertEquals(View.VISIBLE, binding.bottomControls.visibility)
        assertEquals(View.GONE, binding.timelineDetailRoot.visibility)
        assertEquals(if (miniGone) View.GONE else View.VISIBLE, binding.timelineMiniStrip.visibility)
        assertEquals(1f, binding.topBar.alpha)
        assertEquals(1f, binding.bottomControls.alpha)
    }
    fun assertDetail() {
        assertEquals(View.VISIBLE, binding.timelineDetailRoot.visibility)
        assertEquals(1f, binding.timelineDetailRoot.alpha)
        assertEquals(View.GONE, binding.topBar.visibility)
        assertEquals(View.GONE, binding.bottomControls.visibility)
        assertEquals(View.GONE, binding.timelineMiniStrip.visibility)
    }
    fun assertHidden() {
        for (view in listOf(binding.topBar, binding.bottomControls, binding.timelineDetailRoot, binding.statsTextView)) {
            assertEquals("隐藏必须移除输入矩形 id=${view.id}", View.GONE, view.visibility)
        }
        assertEquals(View.GONE, binding.timelineMiniStrip.visibility)
        assertTrue(buttons().isEmpty())
    }
    @Suppress("UNCHECKED_CAST")
    fun buttons(): List<View> = (call("dpadButtons") as Sequence<View>).toList()
    fun activateDpad() {
        if (value<Int>("btnSelected") != -1) key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("DPAD 激活必须选中实际合法候选", buttons().isNotEmpty())
    }
    fun key(action: Int, code: Int, longPress: Boolean = false) {
        val start = SystemClock.uptimeMillis()
        call("interceptDpad", KeyEvent(start, start + if (longPress) 600L else 10L, action, code, 0))
    }
    fun mediaCounts(): List<Int> = listOf(commands.size, grabs, decodes, pausedChanges.size, openCalls, closeCalls)
    fun pip(state: Boolean) {
        val framework = shadowOf(activity)
        org.robolectric.shadows.ShadowActivity::class.java.getDeclaredField("isInPictureInPictureMode")
            .apply { isAccessible = true }.setBoolean(framework, state)
        assertEquals("先验证真实 Activity 系统模式 getter 正控制", state, activity.isInPictureInPictureMode)
        activity.presentPictureInPictureControls(state)
    }
    fun startFade(): Animator.AnimatorListener {
        fade.run()
        val listener = fadeValue("currentListener") as Animator.AnimatorListener
        listener.onAnimationStart(ValueAnimator())
        return listener
    }
    fun fadeStarted(): Boolean = fadeValue("hasStarted") as Boolean
    fun assertSingleFade() {
        val queue = Looper.getMainLooper().queue
        var message = queue.javaClass.getDeclaredField("mMessages").apply { isAccessible = true }.get(queue) as Message?
        val next = Message::class.java.getDeclaredField("next").apply { isAccessible = true }
        var count = 0
        var walked = 0
        while (message != null) {
            check(++walked < 1000) { "主消息队列异常" }
            if (message.target === fadeHandler && message.callback === fade) count++
            message = next.get(message) as Message?
        }
        assertTrue("同一个 fade runnable 最多一个排队任务，actual=$count", count <= 1)
    }
    fun bounds(view: View): Rect {
        var x = view.left
        var y = view.top
        var parent = view.parent
        while (parent is View && parent !== binding.root) {
            x += parent.left; y += parent.top
            parent = parent.parent
        }
        return Rect(x, y, x + view.width, y + view.height)
    }
    private fun dispatch(event: MotionEvent) {
        activity.dispatchControlTouchEvent(event) { binding.root.dispatchTouchEvent(it) }
    }
    fun tap(view: View) {
        val rect = bounds(view)
        sendSingle(MotionEvent.ACTION_DOWN, rect.exactCenterX(), rect.exactCenterY())
        sendSingle(MotionEvent.ACTION_UP, rect.exactCenterX(), rect.exactCenterY())
        val queue = View::class.java.getDeclaredMethod("getRunQueue").apply { isAccessible = true }.invoke(view)
        // 执行 Android 自己为未挂载 View 排队的 PerformClick；不手调点击函数或监听器。
        queue.javaClass.getDeclaredMethod("executeActions", Handler::class.java).apply { isAccessible = true }
            .invoke(queue, Handler(Looper.getMainLooper()))
        flush()
    }
    fun tapHeaderBlank() {
        val panel = bounds(binding.timelineDetailRoot)
        val d = binding.root.resources.displayMetrics.density
        sendSingle(MotionEvent.ACTION_DOWN, panel.left + 2f * d, panel.top + 6f * d)
        sendSingle(MotionEvent.ACTION_UP, panel.left + 2f * d, panel.top + 6f * d)
    }
    fun sendSingle(action: Int, x: Float = bounds(binding.timelineDetailStrip).exactCenterX(),
        y: Float = bounds(binding.timelineDetailStrip).exactCenterY()) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        try { dispatch(event) } finally { event.recycle() }
    }
    fun assertHiddenDoesNotClick() {
        val before = clicked.size
        val closes = closeCalls
        tap(binding.timelineDetailClose)
        tap(binding.playBtn)
        tap(binding.timelineDetailStrip)
        assertEquals(before, clicked.size)
        assertEquals(closes, closeCalls)
    }
    fun beginPinch() {
        val rect = bounds(binding.timelineDetailStrip)
        val centerX = rect.exactCenterX()
        val centerY = rect.exactCenterY()
        sendSingle(MotionEvent.ACTION_DOWN, centerX - 40f, centerY)
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = centerX - 40f; y = centerY; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = centerX + 40f; y = centerY; pressure = 1f; size = 1f })
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        try { dispatch(event) } finally { event.recycle() }
    }
    fun videoDown() { sendSingle(MotionEvent.ACTION_DOWN, 180f, 400f) }
    fun advanceLongPress() { shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS) }
    fun videoSpeedChanges(): List<Float> = videoProperties.filter { it.first == PropertyChange.LongPressSpeed }.map { it.second }
    override fun close() {
        fadeHandler.removeCallbacksAndMessages(null)
        value<Handler>("longPressHandler").removeCallbacksAndMessages(null)
        controller.release()
        executor.runAll()
        idleTasks.clear()
        flush()
        TimelineController.setOperatingFlag(false)
        TimelineController.setPausedAdjacentFillActive(false)
        TimelineController.useMainSeekFill = false
    }
    class ManualExecutor : Executor {
        private val tasks = java.util.ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun runAll() {
            var count = 0
            while (tasks.isNotEmpty()) {
                check(++count < 100) { "受控任务未收敛" }
                tasks.removeFirst().run()
            }
        }
    }
}
