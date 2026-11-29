package `is`.xyz.mpv.timeline

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import `is`.xyz.mpv.MPVLib

/**
 * 第二 mpv 无头实例抽帧源（vo=null + hwdec=vaapi-copy）。
 *
 * 独立于主播放器 g_mpv，用于 nassmb:// 时间线胶片填槽。
 * 所有调用都由所属功能的单线程加载器串行执行，无需额外同步。
 *
 * 生命周期：懒创建 → 批次间保留实例（连接复用）→ [destroy] 释放 native 资源。
 */
class MpvHeadlessFilmstripFrameSource(
    private val context: Context
) : FilmstripFrameSource {

    @Volatile
    private var initialized = false
    private var currentUri: String? = null

    override fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap? {
        if (uri.isEmpty()) return null
        ensureInitialized()
        if (!initialized) return null

        // URI 切换时重新加载文件
        if (currentUri != uri) {
            val ret = MPVLib.thumbLoadFile(uri)
            if (ret != 0) {
                Log.w(TAG, "thumbLoadFile failed: ret=$ret uri=$uri")
                return null
            }
            currentUri = uri
        }

        return try {
            MPVLib.thumbSeekAndGrab(tSec, maxWidth, maxHeight)
        } catch (t: Throwable) {
            Log.w(TAG, "thumbSeekAndGrab failed: ${t.javaClass.simpleName}")
            null
        }
    }

    override fun cancelPending() {
        if (!initialized) return
        try {
            MPVLib.thumbCancel()
        } catch (_: Throwable) {
        }
    }

    /**
     * 批次结束：卸载当前文件释放解码器，但保留 mpv 实例供下批复用。
     */
    override fun releaseSession() {
        if (!initialized) return
        // An interrupted open can have reached libmpv without assigning currentUri.
        currentUri = null
        val result = MPVLib.thumbLoadFile("")
        check(result == 0) { "Headless playback did not stop ($result)" }
    }

    /**
     * 销毁 native 实例，释放全部资源。Activity onDestroy 时调用。
     */
    override fun destroy() {
        if (!initialized) return
        try {
            MPVLib.thumbDestroy()
        } catch (_: Throwable) {
        }
        initialized = false
        currentUri = null
    }

    private fun ensureInitialized() {
        if (initialized) return
        try {
            if (MPVLib.thumbCreate(context) != 0) {
                Log.e(TAG, "headless mpv create failed")
                return
            }
            if (MPVLib.thumbInit() != 0) {
                MPVLib.thumbDestroy()
                Log.e(TAG, "headless mpv init failed")
                return
            }
            initialized = true
            Log.d(TAG, "headless mpv instance created")
        } catch (t: Throwable) {
            Log.e(TAG, "headless mpv init failed: ${t.javaClass.simpleName}: ${t.message}")
            initialized = false
        }
    }

    companion object {
        private const val TAG = "HeadlessThumb"
    }
}
