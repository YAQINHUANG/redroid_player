package `is`.xyz.mpv.timeline

/**
 * 槽位缓存键：固定输出尺寸，时间桶与 [ThumbnailSlotPlanner] 对齐。
 * 避免「写入用 t.toLong()+真实 bitmap 尺寸、读取用槽位桶+160x90」导致永远 miss。
 */
object TimelineThumbnailKeys {
    const val OUT_W = 160
    const val OUT_H = 90

    fun forBucket(
        model: TimelineCoordinateModel,
        timeBucketSec: Long,
        namespace: String = "session"
    ): ThumbnailCacheKey =
        ThumbnailCacheKey.create(
            connectionId = namespace,
            share = "",
            path = "play",
            sizeBytes = 0L,
            mtimeMs = 0L,
            densityBucket = model.densityPxPerSec.toInt().coerceAtLeast(1),
            timeBucketSec = timeBucketSec,
            outW = OUT_W,
            outH = OUT_H
        )

    fun forTime(
        model: TimelineCoordinateModel,
        planner: ThumbnailSlotPlanner,
        t: Double,
        namespace: String = "session"
    ): ThumbnailCacheKey = forBucket(model, planner.bucketFor(model, t), namespace)
}
