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
     * @param dimension 最长边目标像素（实现可近似）
     */
    fun decode(uri: String, tSec: Double, dimension: Int): Bitmap?

    /** 批次结束释放会话资源（默认无操作）。 */
    fun releaseSession() {}
}
