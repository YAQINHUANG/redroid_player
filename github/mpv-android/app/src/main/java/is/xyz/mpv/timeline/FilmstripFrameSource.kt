package `is`.xyz.mpv.timeline

import android.graphics.Bitmap

/**
 * 独立于主播放 Surface 的胶片抽帧源。
 * 禁止用于 Scrub 预览；仅写入 ThumbnailMemoryCache。
 */
interface FilmstripFrameSource {
    /**
     * @param uri 当前播放 URI（file/content/nassmb）
     * @param tSec 目标时间（秒）
     * @param maxWidth 输出宽度上限
     * @param maxHeight 输出高度上限
     */
    fun decode(uri: String, tSec: Double, maxWidth: Int, maxHeight: Int): Bitmap?

    /** 立即中断当前等待/解码；实现必须允许从 Worker 线程之外调用。 */
    fun cancelPending() {}

    /** Return after releasing the session. Throw if release could not be confirmed. */
    fun releaseSession() {}

    /** Worker 退出后释放实现持有的全部资源（默认无操作）。 */
    fun destroy() {}
}
