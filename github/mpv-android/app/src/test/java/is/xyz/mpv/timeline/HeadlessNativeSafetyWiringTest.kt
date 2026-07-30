package `is`.xyz.mpv.timeline

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlessNativeSafetyWiringTest {

    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path")
    ).first { it.isFile }.readText()

    @Test
    fun `无头实例初始化必须按native返回值确认成功`() {
        val mpvLib = source("src/main/java/is/xyz/mpv/MPVLib.kt")
        val frameSource = source(
            "src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt"
        )
        assertTrue(mpvLib.contains("external fun thumbCreate(appctx: Context): Int"))
        assertTrue(mpvLib.contains("external fun thumbInit(): Int"))
        assertTrue(frameSource.contains("if (MPVLib.thumbCreate(context) != 0)"))
        assertTrue(frameSource.contains("if (MPVLib.thumbInit() != 0)"))
    }

    @Test
    fun `无头加载和seek事件必须绑定异步请求编号`() {
        val nativeSource = source("src/main/jni/thumbnail_headless.cpp")
        assertTrue(nativeSource.contains("MPV_EVENT_COMMAND_REPLY"))
        assertTrue(nativeSource.contains("reply_userdata == request_id"))
        assertTrue(nativeSource.contains("mpv_command_async"))
    }

    @Test
    fun `thumbnail scaler uses fast software options`() {
        val nativeSource = source("src/main/jni/thumbnail_headless.cpp")
        assertTrue(nativeSource.contains("mpv_set_option_string(g_thumb, \"sws-scaler\", \"bilinear\")"))
        assertTrue(nativeSource.contains("mpv_set_option_string(g_thumb, \"sws-fast\", \"yes\")"))
        assertTrue(nativeSource.contains("mpv_set_option_string(g_thumb, \"vf\", \"scale=384:-2\")"))
        assertTrue(nativeSource.contains("absolute+keyframes"))
    }

    @Test
    fun `Activity销毁主实例前必须等待无头实例销毁完成`() {
        val activity = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val controller = source(
            "src/main/java/is/xyz/mpv/timeline/TimelineController.kt"
        )
        val releaseIndex = activity.indexOf("timelineController?.releaseAndWait()")
        val playerDestroyIndex = activity.indexOf("player.destroy()")

        assertTrue(releaseIndex >= 0)
        assertTrue(playerDestroyIndex > releaseIndex)
        assertTrue(controller.contains("worker.releaseAndWait()"))
    }

    @Test
    fun `播放器销毁后Surface回调不得再访问libmpv`() {
        val baseView = source("src/main/java/is/xyz/mpv/BaseMPVView.kt")

        assertTrue(baseView.contains("@Volatile"))
        assertTrue(baseView.contains("private var destroyed = false"))
        assertTrue(baseView.contains("override fun surfaceChanged"))
        assertTrue(baseView.contains("if (destroyed) return"))
        assertTrue(baseView.indexOf("destroyed = true") < baseView.indexOf("MPVLib.destroy()"))
    }

    @Test
    fun `时间线释放后必须屏蔽已排队的UI帧`() {
        val controller = source(
            "src/main/java/is/xyz/mpv/timeline/TimelineController.kt"
        )

        assertTrue(controller.contains("private var released = false"))
        assertTrue(controller.contains("uiCoalescer.cancel()"))
        assertTrue(controller.contains("if (released || host.isPaused()"))
    }
}
