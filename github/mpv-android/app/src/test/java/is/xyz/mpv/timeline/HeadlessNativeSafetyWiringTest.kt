package `is`.xyz.mpv.timeline

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadlessNativeSafetyWiringTest {

    private fun source(path: String): String = sequenceOf(
        File(path),
        File("app/$path")
    ).first { it.isFile }.readText().replace("\r\n", "\n")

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
        assertTrue(source("src/main/jni/thumbnail_headless.cpp").contains("init_methods_cache(env)"))
    }

    @Test
    fun `跨线程取消必须看见无头实例初始化状态`() {
        val frameSource = source(
            "src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt"
        )

        assertTrue(frameSource.contains("@Volatile\n    private var initialized = false"))
    }

    @Test
    fun `无头加载和seek事件必须绑定异步请求编号`() {
        val nativeSource = source("src/main/jni/thumbnail_headless.cpp")
        assertTrue(nativeSource.contains("MPV_EVENT_COMMAND_REPLY"))
        assertTrue(nativeSource.contains("reply_userdata == request_id"))
        assertTrue(nativeSource.contains("mpv_command_async"))
        assertTrue(nativeSource.contains("if (g_thumb_cancel_state.is_canceled())\n        return NULL;"))
        val screenshotBlock = nativeSource.substringAfter("static int run_screenshot_raw")
            .substringBefore("jni_func(jint, thumbCreate")
        assertTrue(screenshotBlock.contains("mpv_free_node_contents(result);"))
        assertTrue(screenshotBlock.contains("return -2;"))
    }

    @Test
    fun `thumbnail scaler uses fast software options`() {
        val nativeSource = source("src/main/jni/thumbnail_headless.cpp")
        assertTrue(nativeSource.contains("mpv_set_option_string(g_thumb, \"sws-scaler\", \"bilinear\")"))
        assertTrue(nativeSource.contains("mpv_set_option_string(g_thumb, \"sws-fast\", \"yes\")"))
        assertTrue(nativeSource.contains("lavfi-scale=w=160:h=90"))
        assertTrue(nativeSource.contains("force_original_aspect_ratio=decrease"))
        assertTrue(nativeSource.contains("force_divisible_by=2"))
        assertTrue(nativeSource.contains("jint maxWidth, jint maxHeight"))
        assertTrue(nativeSource.contains("c_args[2] = make_node_str(\"rgba\")"))
        assertTrue(nativeSource.contains("absolute+keyframes"))
    }

    @Test
    fun `headless creates and fills final Android Bitmap without int array`() {
        val nativeSource = source("src/main/jni/thumbnail_headless.cpp")
        val jniUtils = source("src/main/jni/jni_utils.cpp")
        val jniHeader = source("src/main/jni/jni_utils.h")
        val makefile = source("src/main/jni/Android.mk")
        assertTrue(nativeSource.contains("AndroidBitmap_getInfo"))
        assertTrue(nativeSource.contains("AndroidBitmap_lockPixels"))
        assertTrue(nativeSource.contains("AndroidBitmap_unlockPixels"))
        assertTrue(nativeSource.contains("android_graphics_Bitmap_createBitmapSize"))
        assertTrue(jniUtils.contains("createBitmapSize"))
        assertTrue(jniHeader.contains("android_graphics_Bitmap_createBitmapSize"))
        assertTrue(makefile.contains("-ljnigraphics"))
        assertFalse(nativeSource.contains("NewIntArray"))
        assertFalse(nativeSource.contains("GetIntArrayElements"))
        assertFalse(nativeSource.contains("sws_getContext"))
    }

    @Test
    fun `headless Kotlin contract keeps final output box`() {
        val mpvLib = source("src/main/java/is/xyz/mpv/MPVLib.kt")
        val frameSource = source(
            "src/main/java/is/xyz/mpv/timeline/MpvHeadlessFilmstripFrameSource.kt"
        )
        assertTrue(
            mpvLib.contains(
                "external fun thumbSeekAndGrab(tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap?"
            )
        )
        assertTrue(frameSource.contains("MPVLib.thumbSeekAndGrab(tSec, maxWidth, maxHeight)"))
    }

    @Test
    fun `Activity销毁主实例前必须等待无头实例销毁完成`() {
        val activity = source("src/main/java/is/xyz/mpv/MPVActivity.kt")
        val controller = source(
            "src/main/java/is/xyz/mpv/timeline/TimelineController.kt"
        )
        val onDestroy = activity.substringAfter("override fun onDestroy()").substringBefore("override fun onNewIntent")
        val releaseIndex = onDestroy.indexOf("timelineToRelease?.release()")
        assertTrue(releaseIndex >= 0)
        assertTrue(onDestroy.indexOf("destroyPlayerAfterMpvCommandsDrain(timelineToRelease)") > releaseIndex)
        val teardown = activity.substringAfter("private fun destroyPlayerAfterMpvCommandsDrain")
            .substringBefore("override fun onDestroy()")
        assertTrue(teardown.indexOf("timelineToRelease?.releaseAndWait()") in 0 until teardown.indexOf("player.destroy()"))
        assertTrue(controller.contains("filmstripWorker?.releaseAndWait()"))
    }

    @Test
    fun `Activity销毁不得在主线程无界等待无头释放`() {
        val activity = source("src/main/java/is/xyz/mpv/MPVActivity.kt")

        assertFalse(activity.contains("timelineController?.releaseAndWait()"))
        assertTrue(activity.contains("val timelineToRelease = timelineController"))
        assertTrue(activity.contains("timelineToRelease?.release()"))
        assertTrue(activity.contains("destroyPlayerAfterMpvCommandsDrain(timelineToRelease)"))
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
