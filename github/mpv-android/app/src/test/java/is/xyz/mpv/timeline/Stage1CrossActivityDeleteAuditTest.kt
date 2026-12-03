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
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.player.CurrentMediaDeleteCoordinator
import `is`.xyz.mpv.player.LocalDeleteMpvShadow
import `is`.xyz.mpv.player.PlaybackRequestLifecycle
import `is`.xyz.mpv.player.PlayerControlHarness
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlinx.coroutines.CompletableDeferred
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
class Stage1CrossActivityDeleteAuditTest {
    @get:Rule val temp = TemporaryFolder()

    private fun PlayerControlHarness.attach(uri: String, recorder: RecentPlaybackRecorder) {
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

    private fun scenario(releaseEarly: Boolean, different: Boolean) {
        LocalDeleteMpvShadow.reset()
        val previous = temp.newFile("previous.mkv")
        val next = if (different) temp.newFile("selected.mkv") else previous
        val uri = Uri.fromFile(previous).toString()
        val selected = Uri.fromFile(next).toString()
        val first = PlayerControlHarness()
        val release = CompletableDeferred<Unit>()
        try {
            val real = ManualRecentDao(first.activity.applicationContext)
            val arrived = CountDownLatch(1)
            val delayed =
                object : RecentDao by real {
                    override suspend fun insert(item: RecentEntity): Long {
                        arrived.countDown()
                        release.await()
                        return real.insert(item)
                    }
                }
            first.attach(uri, RecentPlaybackRecorder(delayed))
            runBlocking { first.value<Job?>("historyQueryJob")?.join() }
            first.pump()
            first.call("onBackPressedImpl")
            assertTrue("previous close has issued write", arrived.await(3, TimeUnit.SECONDS))
            val oldWrite = first.value<Job>("historyWriteJob")
            if (releaseEarly) {
                release.complete(Unit)
                runBlocking { oldWrite.join() }
            }
            val second = PlayerControlHarness()
            try {
                val removed = CountDownLatch(1)
                val monitored =
                    object : RecentDao by real {
                        override suspend fun deleteByUri(uri: String): Int {
                            val rc = real.deleteByUri(uri)
                            removed.countDown()
                            return rc
                        }
                    }
                second.attach(selected, RecentPlaybackRecorder(monitored))
                val target = checkNotNull(runBlocking { second.resolve(selected) })
                second.call("presentDeleteConfirmDialog", target)
                (ShadowDialog.getLatestDialog() as AlertDialog)
                    .getButton(DialogInterface.BUTTON_POSITIVE)
                    .performClick()
                val coordinator = second.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")
                assertTrue(
                    second.waitFor(3000) {
                        coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING
                    }
                )
                LocalDeleteMpvShadow.activePath = null
                second.call("onDeleteEndFile")
                val early = second.waitFor(350) { removed.count == 0L }
                release.complete(Unit)
                runBlocking { oldWrite.join() }
                assertTrue(second.waitFor(3000) { !next.exists() && second.activity.isFinishing })
                val row = runBlocking { real.getByUri(selected) }
                println(
                    "AUDIT delete priorSaved=$releaseEarly differentFile=$different removedEarly=$early fileExists=" +
                        next.exists() +
                        " row=" +
                        row?.position
                )
                assertNull("a completed delete must leave the movie out of recent history", row)
                if (different) assertEquals(75000L, runBlocking { real.getByUri(uri)?.position })
            } finally {
                release.complete(Unit)
                second.close()
            }
        } finally {
            release.complete(Unit)
            first.close()
        }
    }

    private fun rollback(oldObservation: Double, nativePosition: Double) {
        LocalDeleteMpvShadow.reset()
        val file = temp.newFile("resumable.mkv")
        val uri = Uri.fromFile(file).toString()
        PlayerControlHarness().use { screen ->
            screen.attach(
                uri,
                RecentPlaybackRecorder(ManualRecentDao(screen.activity.applicationContext)),
            )
            runBlocking { screen.value<Job?>("historyQueryJob")?.join() }
            screen.pump()
            screen.value<Utils.PlaybackStateCache>("psc").update("time-pos/full", oldObservation)
            LocalDeleteMpvShadow.position = nativePosition
            val target = checkNotNull(runBlocking { screen.resolve(uri) })
            screen.call("presentDeleteConfirmDialog", target)
            (ShadowDialog.getLatestDialog() as AlertDialog)
                .getButton(DialogInterface.BUTTON_POSITIVE)
                .performClick()
            val coordinator = screen.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")
            assertTrue(
                screen.waitFor(3000) {
                    coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING
                }
            )
            screen.value<Runnable>("deleteTimeoutRunnable").run()
            assertTrue(
                screen.waitFor(3000) {
                    listOf("loadfile", uri, "replace") in LocalDeleteMpvShadow.commands
                }
            )
            assertEquals(CurrentMediaDeleteCoordinator.State.RECOVERING, coordinator.state)
            val nativeIds =
                org.robolectric.util.ReflectionHelpers.getStaticField<
                    java.util.concurrent.atomic.AtomicInteger
                >(
                    LocalDeleteMpvShadow::class.java,
                    "entryIds",
                )
            val entry = nativeIds.get().toLong()
            LocalDeleteMpvShadow.currentEntryId = entry
            screen.activity.eventStartFile(entry)
            screen.pump()
            // This shadow supplies the playlist name, but does not expose libmpv's path property.
            // Bind the same reloaded file before letting FILE_LOADED run the actual recovery.
            screen.call("beginHistorySession", uri)
            screen.activity.eventPlaybackEntry(
                entry,
                `is`.xyz.mpv.MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED,
            )
            assertTrue(
                screen.waitFor(3000) {
                    coordinator.state == CurrentMediaDeleteCoordinator.State.IDLE
                }
            )
            assertTrue(file.exists())
            val command =
                LocalDeleteMpvShadow.commands.last {
                    it.size == 3 && it.first() == "seek" && it.last() == "absolute+exact"
                }
            println(
                "AUDIT deleteRecovery observed=$oldObservation playing=$nativePosition actual=" +
                    command[1]
            )
            assertEquals(
                "reload after stop timeout must restore where the current movie was playing",
                nativePosition,
                command[1].toDouble(),
                0.001,
            )
        }
    }

    @Test fun stopTimeoutRollbackRestoresTheLivePositionWhenTheObserverLags() = rollback(12.0, 75.0)

    @Test
    fun stopTimeoutRollbackRestoresTheLivePositionAfterMovingBackwards() = rollback(95.0, 75.0)

    @Test fun stopTimeoutRollbackWorksWhenTheObserverMatchesThePlayer() = rollback(75.0, 75.0)

    @Test
    fun closingActivityCannotResurrectHistoryAfterAnotherActivityDeletesTheFile() =
        scenario(false, false)

    @Test fun deletingAfterThePrecedingWriteCompletesRemovesHistory() = scenario(true, false)

    @Test fun deletingAnotherFileAllowsTheFinishingActivityToSaveItsMovie() = scenario(false, true)
}
