package `is`.xyz.mpv.timeline

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.player.CurrentMediaDeleteCoordinator
import `is`.xyz.mpv.player.LocalDeleteMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import `is`.xyz.mpv.player.PlayerControlHarness
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [LocalDeleteMpvShadow::class])
class CandidateDeleteBoundariesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun PlayerControlHarness.attach(uri: String, recorder: RecentPlaybackRecorder) {
        call("initTrackPreference")
        activity.intent = Intent()
        set("recentPlaybackRecorder\$delegate", lazyOf(recorder))
        val life = value<PlaybackRequestLifecycle>("playbackRequests")
        val req = PlaybackRequestLifecycle.Request(activity.intent, null)
        check(life.select(req))
        check(life.submit(req, false) { 1L } == PlaybackRequestLifecycle.Submission.ACCEPTED)
        check(life.admit(checkNotNull(life.start(1L))))
        set("currentFilepath", uri)
        set("playerReady", true)
        LocalDeleteMpvShadow.currentEntryId = 1L
        LocalDeleteMpvShadow.playlist = listOf(uri)
        LocalDeleteMpvShadow.activePath = uri
        LocalDeleteMpvShadow.position = 75.0
        value<Utils.PlaybackStateCache>("psc").update("duration/full", 120.0)
        value<Utils.PlaybackStateCache>("psc").update("time-pos/full", 75.0)
        call("beginHistorySession", uri)
    }

    private suspend fun PlayerControlHarness.resolve(uri: String): Any? =
        suspendCoroutineUninterceptedOrReturn { continuation ->
            val method =
                MPVActivity::class.java.declaredMethods.single {
                    it.name == "resolveDeleteTarget" && it.parameterTypes.size == 2
                }
            method.isAccessible = true
            try {
                method.invoke(activity, uri, continuation)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }

    private fun PlayerControlHarness.pump() {
        executor.runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(MpvCommandGate.awaitIdle(1500))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun PlayerControlHarness.waitFor(ms: Long, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms)
        while (!condition() && System.nanoTime() < deadline) {
            pump()
            Thread.sleep(5)
        }
        pump()
        return condition()
    }

    private fun popup(h: PlayerControlHarness, uri: String): AlertDialog {
        val target = checkNotNull(runBlocking { h.resolve(uri) })
        h.call("presentDeleteConfirmDialog", target)
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun duplicateQueue(paths: String, index: Int) = run {
        LocalDeleteMpvShadow.__staticInitializer__()
        LocalDeleteMpvShadow.reset()
        val physical = listOf("A", "B", "C").associateWith { temp.newFile(it + ".mkv") }
        val uri = physical.mapValues { Uri.fromFile(it.value).toString() }
        val names = paths.map { it.toString() }
        val original = names.map { uri.getValue(it) }
        val want = names.filter { it != "A" }.map { uri.getValue(it) }
        PlayerControlHarness().use { h ->
            val dao = ManualRecentDao(h.activity.applicationContext)
            h.attach(uri.getValue("A"), RecentPlaybackRecorder(dao))
            runBlocking { h.value<Job?>("historyQueryJob")?.join() }
            h.pump()
            LocalDeleteMpvShadow.playlist = original
            LocalDeleteMpvShadow.playlistPosition = index
            popup(h, uri.getValue("A")).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            val coordinator = h.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")
            assertTrue(
                h.waitFor(3000) {
                    coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING
                }
            )
            LocalDeleteMpvShadow.activePath = null
            h.call("onDeleteEndFile")
            assertTrue(
                h.waitFor(3500) {
                    !physical.getValue("A").exists() &&
                        (h.activity.isFinishing ||
                            LocalDeleteMpvShadow.commands.any {
                                it.getOrNull(1)?.startsWith("memory://") == true
                            })
                }
            )
            assertTrue(physical.getValue("B").exists() && physical.getValue("C").exists())
            val rebuilt =
                LocalDeleteMpvShadow.commands.lastOrNull {
                    it.getOrNull(1)?.startsWith("memory://") == true
                }
            val actual =
                rebuilt?.get(1)?.removePrefix("memory://#EXTM3U\n")?.lines()?.filter {
                    it.isNotBlank()
                } ?: emptyList()
            val next = names.drop(index + 1).firstOrNull { it != "A" }?.let { uri.getValue(it) }
            println(
                "BOUNDARY deleteQueue order=$paths index=$index rebuilt=" +
                    actual.map { it.substringAfterLast('/') } +
                    " opened=" +
                    LocalDeleteMpvShadow.activePath?.substringAfterLast('/') +
                    " finishing=" +
                    h.activity.isFinishing
            )
            if (next == null) {
                assertTrue("nothing playable remains ahead", h.activity.isFinishing)
            } else {
                assertEquals(want, actual)
                assertEquals(next, LocalDeleteMpvShadow.activePath)
            }
        }
    }

    @Test
    fun deletingFirstOfTwoAdjacentOccurrencesOpensTheNextExistingMovie() = duplicateQueue("AAB", 0)

    @Test
    fun deletingOneOccurrenceRemovesLaterOccurrencesFromRebuiltQueue() = duplicateQueue("ABA", 0)

    @Test
    fun deletingSecondOccurrenceDoesNotRequeueTheAlreadyDeletedFirstOne() =
        duplicateQueue("ABAC", 2)

    @Test fun deletingWhenOnlyDuplicatesRemainClosesThePlayer() = duplicateQueue("AA", 0)

    @Test fun deletingAUniqueFirstMovieOpensTheRemainingMovie() = duplicateQueue("ABC", 0)

    @Test fun deletingTheOnlyMovieClosesThePlayer() = duplicateQueue("A", 0)

    private fun changedAt(stage: String) = run {
        LocalDeleteMpvShadow.__staticInitializer__()
        LocalDeleteMpvShadow.reset()
        val af = temp.newFile("current-A.mkv")
        val bf = temp.newFile("other-B.mkv")
        val first = Uri.fromFile(af).toString()
        val other = Uri.fromFile(bf).toString()
        PlayerControlHarness().use { h ->
            h.attach(first, RecentPlaybackRecorder(ManualRecentDao(h.activity.applicationContext)))
            runBlocking { h.value<Job?>("historyQueryJob")?.join() }
            h.pump()
            LocalDeleteMpvShadow.playlist = listOf(first, other)
            val button = popup(h, first).getButton(DialogInterface.BUTTON_POSITIVE)
            fun nativeSwitch() {
                LocalDeleteMpvShadow.currentEntryId = 2L
                LocalDeleteMpvShadow.playlistPosition = 1
                LocalDeleteMpvShadow.activePath = other
            }
            if (stage == "before" || stage == "delivered") nativeSwitch()
            if (stage == "delivered") h.set("currentFilepath", other)
            val arrived = CountDownLatch(1)
            val release = CountDownLatch(1)
            if (stage == "preparing") {
                LocalDeleteMpvShadow.prepareEntered = arrived
                LocalDeleteMpvShadow.prepareRelease = release
            }
            try {
                button.performClick()
                if (stage == "preparing") {
                    val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
                    while (arrived.count > 0 && System.nanoTime() < until) {
                        h.executor.runAll()
                        shadowOf(Looper.getMainLooper()).idle()
                        Thread.sleep(4)
                    }
                    assertEquals("real native prepare boundary", 0L, arrived.count)
                    nativeSwitch()
                    release.countDown()
                }
                h.pump()
                assertTrue(
                    "after delivering the confirmation: current=" + LocalDeleteMpvShadow.commands,
                    h.waitFor(3000) {
                        listOf("stop") in LocalDeleteMpvShadow.commands ||
                            !h.value<Boolean>("deleteBusy")
                    },
                )
                val stopped = listOf("stop") in LocalDeleteMpvShadow.commands
                println(
                    "BOUNDARY deleteSwitch when=$stage native=" +
                        LocalDeleteMpvShadow.activePath?.substringAfterLast('/') +
                        " stopped=$stopped busy=" +
                        h.value<Boolean>("deleteBusy")
                )
                assertTrue(af.exists() && bf.exists())
                assertEquals(
                    "a confirmation for A must never stop a different active file",
                    stage == "steady",
                    stopped,
                )
            } finally {
                release.countDown()
                LocalDeleteMpvShadow.prepareRelease = null
                LocalDeleteMpvShadow.prepareEntered = null
            }
        }
    }

    @Test
    fun staleConfirmationCannotStopANewNativeItemBeforeItsStartCallback() = changedAt("before")

    @Test fun nativeSwitchDuringDeletePreparationCannotStopTheNewItem() = changedAt("preparing")

    @Test fun confirmationAfterDeliveredFileChangeIsDeclined() = changedAt("delivered")

    @Test fun confirmationForTheSamePlayingItemStillStopsIt() = changedAt("steady")

    private fun rollbackSeek(target: Double, event: String, anchorObserved: Boolean) {
        LocalDeleteMpvShadow.__staticInitializer__()
        LocalDeleteMpvShadow.reset()
        val file = temp.newFile("rollback.mkv")
        val uri = Uri.fromFile(file).toString()
        PlayerControlHarness().use { h ->
            val real = ManualRecentDao(h.activity.applicationContext)
            h.attach(uri, RecentPlaybackRecorder(real))
            runBlocking { h.value<Job?>("historyQueryJob")?.join() }
            h.pump()
            h.call("flushHistoryCheckpoint")
            runBlocking { h.value<Job?>("historyWriteJob")?.join() }
            h.pump()
            assertEquals(75000L, runBlocking { real.getByUri(uri)?.position })
            val coordinator = h.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")
            popup(h, uri).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            assertTrue(
                h.waitFor(2500) {
                    coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING
                }
            )
            h.value<Runnable>("deleteTimeoutRunnable").run()
            assertTrue(
                h.waitFor(2500) {
                    listOf("loadfile", uri, "replace") in LocalDeleteMpvShadow.commands
                }
            )
            val entry =
                org.robolectric.util.ReflectionHelpers.getStaticField<
                        java.util.concurrent.atomic.AtomicInteger
                    >(
                        LocalDeleteMpvShadow::class.java,
                        "entryIds",
                    )
                    .get()
                    .toLong()
            LocalDeleteMpvShadow.currentEntryId = entry
            h.activity.eventStartFile(entry)
            h.pump()
            // This repository shadow has no native path property. Bind the file the load just
            // opened.
            h.call("beginHistorySession", uri)
            h.activity.eventPlaybackEntry(entry, `is`.xyz.mpv.MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED)
            assertTrue(
                h.waitFor(3000) { coordinator.state == CurrentMediaDeleteCoordinator.State.IDLE }
            )
            if (anchorObserved) {
                h.activity.eventProperty("time-pos/full", 75.0)
                h.activity.eventProperty("pause", true)
                h.pump()
            }
            val callback =
                h.value<android.support.v4.media.session.MediaSessionCompat.Callback>(
                    "mediaSessionCallback"
                )
            callback.onSeekTo((target * 1000).toLong())
            h.pump()
            assertTrue(
                "the user seek actually reached the native command",
                LocalDeleteMpvShadow.commands.any {
                    it == listOf("set", "time-pos", target.toString())
                },
            )
            val reply =
                runCatching {
                        org.robolectric.util.ReflectionHelpers.getStaticField<
                                java.util.concurrent.atomic.AtomicLong
                            >(
                                MPVActivity::class.java,
                                "nextUserSeekReplyId",
                            )
                            .get()
                    }
                    .getOrNull()
            if (reply != null) h.activity.eventCommandReply(reply, 0)
            LocalDeleteMpvShadow.position = target
            h.activity.eventPlaybackEntry(entry, `is`.xyz.mpv.MPVLib.MpvEvent.MPV_EVENT_SEEK)
            h.activity.eventPlaybackEntry(
                entry,
                `is`.xyz.mpv.MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART,
            )
            h.pump()
            if (event == "tick")
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(5100))
            h.activity.eventProperty("time-pos/full", target)
            if (event == "pause") h.activity.eventProperty("pause", true)
            if (event == "back") h.call("onBackPressedImpl")
            runBlocking { h.value<Job?>("historyWriteJob")?.join() }
            h.pump()
            val actual = runBlocking { real.getByUri(uri)?.position }
            println(
                "BOUNDARY rollbackSeek savedAnchor=$anchorObserved target=$target event=$event stored=$actual"
            )
            assertEquals((target * 1000).toLong(), actual)
        }
    }

    @Test
    fun confirmedBackwardSeekImmediatelyAfterDeleteRecoveryPersistsOnPause() =
        rollbackSeek(20.0, "pause", false)

    @Test
    fun confirmedBackwardSeekImmediatelyAfterDeleteRecoveryPersistsAtInterval() =
        rollbackSeek(20.0, "tick", false)

    @Test
    fun aBackwardSeekAfterTheRecoveryAnchorWasObservedPersists() = rollbackSeek(20.0, "pause", true)

    @Test fun confirmedForwardSeekAfterDeleteRecoveryPersists() = rollbackSeek(80.0, "pause", false)

    @Test
    fun confirmedBackwardSeekAfterDeleteRecoveryPersistsOnExit() = rollbackSeek(20.0, "back", false)
}
