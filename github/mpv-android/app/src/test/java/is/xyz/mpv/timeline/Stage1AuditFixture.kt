package `is`.xyz.mpv.timeline

import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.HomeLaunchMpvShadow
import java.time.Duration
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

internal typealias AuditScreen = ReviewInputTransitionTest.Screen

internal const val auditPath = "/storage/emulated/0/Movies/audit-positions.mkv"
internal const val auditUri = "file:///storage/emulated/0/Movies/audit-positions.mkv"

internal fun auditScreen(body: AuditScreen.() -> Unit) =
    ReviewInputTransitionTest()
        .screen(paused = true, realVideo = true, synchronousThumbnails = true, body = body)

internal fun AuditScreen.dao() = ManualRecentDao(h.activity.applicationContext)

internal fun AuditScreen.seed(saved: Long?, duration: Long = 120000, key: String = auditUri) {
    val store = dao()
    runBlocking {
        store.deleteByUri(key)
        if (saved != null)
            store.insert(
                RecentEntity(
                    uri = key,
                    title = "audit",
                    position = saved,
                    duration = duration,
                    lastPlayed = 1,
                )
            )
    }
}

internal fun AuditScreen.useDao(store: RecentDao = dao()) {
    h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(store)))
}

internal fun AuditScreen.saved(key: String = auditUri): Pair<Long, Long>? = runBlocking {
    dao().getByUri(key)?.let { it.position to it.duration }
}

internal fun AuditScreen.join(name: String) {
    runBlocking { h.value<Job?>(name)?.join() }
    drain()
}

internal fun AuditScreen.begin(
    duration: Double = 120.0,
    position: Double = 0.0,
    observedDuration: Double = duration,
    id: Long = 2,
) {
    request(id, true)
    HomeLaunchMpvShadow.currentPath = auditPath
    HomeLaunchMpvShadow.position = position
    HomeLaunchMpvShadow.duration = duration
    h.activity.eventStartFile(id)
    h.activity.eventProperty("duration/full", observedDuration)
    h.activity.eventProperty("time-pos/full", position)
    h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_FILE_LOADED)
}

internal fun AuditScreen.progress(seconds: Double, periodic: Boolean = false) {
    HomeLaunchMpvShadow.position = seconds
    if (periodic) main.idleFor(Duration.ofMillis(5100))
    h.activity.eventProperty("time-pos/full", seconds)
}

internal fun AuditScreen.pauseSave() {
    h.activity.eventProperty("pause", true)
    join("historyWriteJob")
}

internal fun AuditScreen.exitAndRead(): Pair<Int, Int> {
    h.call("onBackPressedImpl")
    join("historyWriteJob")
    val result = shadowOf(h.activity).resultIntent
    return result.getIntExtra("position", -1) to result.getIntExtra("duration", -1)
}

internal fun AuditScreen.end(id: Long = 2, reason: Int = MpvEvent.MPV_END_FILE_REASON_EOF) {
    h.activity.eventEndFile(id, reason, 0, 0)
    join("historyWriteJob")
}

internal fun AuditScreen.sendUserReply(error: Int = 0) {
    // The preceding version performed the same input synchronously and has no reply counter.
    val counter =
        runCatching {
                ReflectionHelpers.getStaticField<AtomicLong>(
                    MPVActivity::class.java,
                    "nextUserSeekReplyId",
                )
            }
            .getOrNull() ?: return
    h.activity.eventCommandReply(counter.get(), error)
}

internal fun AuditScreen.fireSeekRestart(id: Long = 2) {
    h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_SEEK)
    h.activity.eventPlaybackEntry(id, MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
    drain()
}

internal fun AuditScreen.assertSaved(expected: Long, label: String) {
    val result = saved()
    println("AUDIT $label native=" + HomeLaunchMpvShadow.position + " stored=" + result)
    assertEquals(label, expected, result?.first)
}
