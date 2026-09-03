package `is`.xyz.mpv.timeline

import android.os.Trace

enum class TimelineTraceSection(val label: String) {
    FRAME("Timeline::Frame"),
    ESTIMATE_POSITION("Timeline::EstimatePosition"),
    SCENE_MODEL_BUILD("Timeline::SceneModelBuild"),
    TILE_RECORD("Timeline::TileRecord"),
    SCENE_INSTALL("Timeline::SceneInstall"),
    SCENE_SWAP("Timeline::SceneSwap"),
    THUMBNAIL_MEMORY_PEEK("Timeline::ThumbnailMemoryPeek"),
    THUMBNAIL_DISK_READ("Timeline::ThumbnailDiskRead"),
    THUMBNAIL_DECODE("Timeline::ThumbnailDecode"),
    SMB_READ("Timeline::SMBRead"),
    QUIESCENCE("Timeline::Quiescence"),
    NATIVE_SETTLED("Timeline::NativeSettled"),
}

interface TimelineTraceSink {
    fun begin(name: String)
    fun end()
}

object AndroidTimelineTraceSink : TimelineTraceSink {
    override fun begin(name: String) {
        Trace.beginSection(name)
    }

    override fun end() {
        Trace.endSection()
    }
}

class TimelineTrace(
    private val sink: TimelineTraceSink = AndroidTimelineTraceSink,
) {
    fun begin(section: TimelineTraceSection) {
        sink.begin(section.label)
    }

    fun end() {
        sink.end()
    }

    fun <T> section(section: TimelineTraceSection, block: () -> T): T {
        begin(section)
        return try {
            block()
        } finally {
            end()
        }
    }
}
