package `is`.xyz.mpv.player

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.lifecycleScope
import `is`.xyz.mpv.MPVLib.MpvEvent
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.data.dao.RecentDao
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.timeline.MpvCommandGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/** Activity、删除协调器与历史记录器均为真实对象；仅隔离外部 Native 媒体接口。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [LocalDeleteMpvShadow::class])
class MPVActivityLocalDeleteBehaviorTest {
    @get:Rule
    val files = TemporaryFolder(File("tmp/data/delivery-20261025/zcode-audit/local-uri-tests/fixtures")
        .apply { mkdirs() })

    @Before
    fun resetNativeBoundary() = LocalDeleteMpvShadow.reset()

    @Test
    fun rawAbsolutePath_resolvesRealFileAndKeepsPlaybackIdentity() {
        val file = media("原片 + % # ?.mkv")
        Fixture().use { f ->
            f.current(file.absolutePath)
            val target = f.resolve(file.absolutePath)
            assertNotNull("R01：存在且可写的裸绝对路径必须解析为可删除目标", target)
            val origin = f.origin(target!!)
            assertEquals(PlaybackOrigin.Kind.FILE, origin.kind)
            assertTrue(origin.canDelete)
            assertEquals(file.absolutePath, origin.mediaPath)
            assertEquals(Uri.fromFile(file).toString(), origin.uri)
            assertEquals(file.absolutePath, f.field(target, "playbackUri"))
            assertEquals(file.absolutePath, f.h.value<String>("currentFilepath"))
            assertTrue("能力检查不得删除文件", file.exists())
        }
    }

    @Test
    fun fileUri_specialCharactersKeepOneDecodeAndOriginalFile() {
        val file = media("空 格+%23#?.mkv")
        val other = media("空 格+##?.mkv")
        Fixture().use { f ->
            val uri = Uri.fromFile(file).toString()
            f.current(uri)
            val target = f.resolve(uri)
            assertNotNull("file URI 是真实解析正控制", target)
            assertEquals(file.absolutePath, f.origin(target!!).mediaPath)
            assertEquals(uri, f.origin(target).uri)
            assertTrue(file.exists())
            assertEquals("隔离媒体", other.readText())
        }
    }

    @Test
    fun missingDirectoryNulAndUnknownScheme_haveNoDeleteCapability() {
        Fixture().use { f ->
            val directory = files.newFolder("目录")
            for (raw in listOf(File(directory, "不存在.mkv").absolutePath,
                directory.absolutePath, "file:///tmp/a\u0000b.mkv", "unknown://media/a.mkv")) {
                val target = f.resolve(raw)
                assertTrue("拒绝不可删除目标：$raw", target == null || !f.origin(target).canDelete)
            }
            assertTrue(directory.isDirectory)
        }
    }

    @Test
    fun cancelConfirmation_keepsFileHistoryAndIdleState() {
        val file = media("取消.mkv")
        Fixture().use { f ->
            val uri = Uri.fromFile(file).toString()
            f.current(uri)
            f.writeCheckpoint()
            f.present(f.resolve(uri)!!)
            assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, f.coordinator.state)
            f.dialog().getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            f.pump()
            assertTrue(file.exists())
            assertNotNull(runBlocking { f.recorder.getByUri(uri) })
            assertFalse(f.h.value<Boolean>("deleteBusy"))
            assertTrue(LocalDeleteMpvShadow.commands.none { it.firstOrNull() == "stop" })
        }
    }

    @Test
    fun confirmedOldA_afterSwitchToB_keepsBothFiles() {
        val a = media("A.mkv")
        val b = media("B.mkv")
        Fixture().use { f ->
            val uriA = Uri.fromFile(a).toString()
            f.current(uriA)
            f.present(f.resolve(uriA)!!)
            f.current(Uri.fromFile(b).toString())
            f.dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            f.pump()
            assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, f.coordinator.state)
            assertTrue(a.exists())
            assertTrue(b.exists())
        }
    }

    @Test
    fun mismatchedSnapshotA_andTargetB_cannotDeleteEitherFile() {
        val a = media("快照A.mkv")
        val b = media("目标B.mkv")
        Fixture().use { f ->
            val uriA = Uri.fromFile(a).toString()
            f.current(uriA)
            f.h.set("deleteTarget", f.resolve(Uri.fromFile(b).toString()))
            val deleted = runBlocking { f.suspendCall("performCurrentDelete",
                CurrentMediaDeleteCoordinator.Snapshot(uriA, 12000, 120000, true)) }
            assertEquals("快照与冻结目标不符必须拒绝", false, deleted)
            assertTrue(a.exists())
            assertTrue(b.exists())
        }
    }

    @Test
    fun absolutePath_confirmStopRelease_deletesOnlyConfirmedFile() {
        deleteThroughRealActivity(useRawPath = true)
    }

    @Test
    fun fileUri_confirmStopRelease_deletesOnlyConfirmedFile() {
        deleteThroughRealActivity(useRawPath = false)
    }

    private fun deleteThroughRealActivity(useRawPath: Boolean) {
        val file = media("确认 +%#?.mkv")
        val neighbour = media("相邻.mkv")
        Fixture().use { f ->
            val uri = if (useRawPath) file.absolutePath else Uri.fromFile(file).toString()
            f.current(uri)
            f.writeCheckpoint()
            f.confirm(uri)
            f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
            assertTrue("停止完成前必须保留真实文件", file.exists())
            LocalDeleteMpvShadow.activePath = uri
            f.h.call("onDeleteEndFile")
            assertEquals(CurrentMediaDeleteCoordinator.State.WAITING_FOR_RELEASE, f.coordinator.state)
            assertTrue("ActivePath 未释放不得删除", file.exists())
            LocalDeleteMpvShadow.activePath = null
            f.h.call("onDeleteEndFile")
            f.await { !file.exists() && f.h.activity.isFinishing }
            assertEquals("隔离媒体", neighbour.readText())
            assertNull(runBlocking { f.recorder.getByUri(Uri.fromFile(file).toString()) })
            f.h.call("onDeleteEndFile")
            f.h.call("flushHistoryCheckpoint")
            f.joinHistory()
            assertNull("删除后迟到检查点不得复活历史", runBlocking {
                f.recorder.getByUri(Uri.fromFile(file).toString()) })
        }
    }

    @Test
    fun deletingTheFileStillRemovesHistoryWhenTheActivityScopeIsCancelled() {
        val file = media("delete-with-scope-cancellation.mkv")
        val uri = Uri.fromFile(file).toString()
        Fixture().use { f ->
            f.current(uri)
            f.writeCheckpoint()
            val entered = CountDownLatch(1)
            val completed = CountDownLatch(1)
            val release = CompletableDeferred<Unit>()
            val dao = object : RecentDao by f.dao {
                override suspend fun deleteByUri(uri: String): Int {
                    entered.countDown()
                    release.await()
                    return f.dao.deleteByUri(uri).also { completed.countDown() }
                }
            }
            f.h.set("recentPlaybackRecorder\$delegate", lazyOf(RecentPlaybackRecorder(dao)))
            try {
                f.confirm(uri)
                f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
                LocalDeleteMpvShadow.activePath = null
                f.h.call("onDeleteEndFile")
                f.await { entered.count == 0L }
                assertFalse(file.exists())
                f.h.activity.lifecycleScope.cancel()
            } finally {
                release.complete(Unit)
            }
            f.await { completed.count == 0L }
            assertNull(runBlocking { f.dao.getByUri(uri) })
        }
    }

    @Test
    fun aLateCloseCannotRequeueHistoryAfterAnotherActivityDeletesTheFile() {
        val file = media("delete-before-old-close.mkv")
        val uri = Uri.fromFile(file).toString()
        Fixture().use { old ->
            old.current(uri)
            old.writeCheckpoint()
            Fixture().use { deleting ->
                deleting.h.set("recentPlaybackRecorder\$delegate", lazyOf(old.recorder))
                deleting.current(uri)
                deleting.confirm(uri)
                deleting.await { deleting.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
                LocalDeleteMpvShadow.activePath = null
                deleting.h.call("onDeleteEndFile")
                deleting.await { !file.exists() && deleting.h.activity.isFinishing }
                assertNull(runBlocking { old.dao.getByUri(uri) })

                old.position(75_000L)
                old.h.call("onBackPressedImpl")
                old.joinHistory()
                assertNull(runBlocking { old.dao.getByUri(uri) })
            }
        }
    }

    @Test
    fun prepareFailure_keepsFileHistoryAndRestoresPause() {
        val file = media("准备失败.mkv")
        Fixture().use { f ->
            val uri = Uri.fromFile(file).toString()
            f.current(uri)
            f.writeCheckpoint()
            LocalDeleteMpvShadow.failPrepare = true
            f.confirm(uri)
            println("LOCAL_URI_PREPARE_AWAIT_ENTRY busy=${f.h.value<Boolean>("deleteBusy")} count=${LocalDeleteMpvShadow.prepareFailureCount.get()} state=${f.coordinator.state}")
            f.await { LocalDeleteMpvShadow.prepareFailureCount.get() == 1 && !f.h.value<Boolean>("deleteBusy") }
            println("LOCAL_URI_PREPARE_RECOVERED count=${LocalDeleteMpvShadow.prepareFailureCount.get()} state=${f.coordinator.state}")
            assertEquals("本次受控准备失败必须实际执行且只执行一次", 1, LocalDeleteMpvShadow.prepareFailureCount.get())
            assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, f.coordinator.state)
            assertTrue(file.exists())
            assertFalse(LocalDeleteMpvShadow.paused)
            assertNotNull(runBlocking { f.recorder.getByUri(uri) })
            assertTrue(LocalDeleteMpvShadow.commands.none { it.firstOrNull() == "stop" })
        }
    }

    @Test
    fun stopTimeout_keepsFileAndUsesSnapshotRecovery() {
        val file = media("停止超时.mkv")
        Fixture().use { f ->
            val uri = Uri.fromFile(file).toString()
            f.current(uri)
            f.confirm(uri)
            f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
            f.h.value<Runnable>("deleteTimeoutRunnable").run()
            f.pump()
            assertEquals(CurrentMediaDeleteCoordinator.State.RECOVERING, f.coordinator.state)
            assertTrue(file.exists())
            val snapshot = f.h.value<CurrentMediaDeleteCoordinator.Snapshot>("deleteRecoverySnapshot")
            assertEquals(uri, snapshot.uri)
            assertEquals(12000L, snapshot.positionMs)
            assertTrue(LocalDeleteMpvShadow.commands.contains(listOf("loadfile", uri, "replace")))
        }
    }

    @Test
    fun busyDelete_rejectsNewIntentAndPreservesFrozenIdentity() {
        val a = media("忙A.mkv")
        val b = media("忙B.mkv")
        Fixture().use { f ->
            val uri = Uri.fromFile(a).toString()
            f.current(uri)
            f.confirm(uri)
            f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
            f.h.call("onNewIntent", Intent(Intent.ACTION_VIEW, Uri.fromFile(b)))
            assertEquals(uri, f.h.value<String>("currentFilepath"))
            assertTrue(a.exists())
            assertTrue(b.exists())
        }
    }

    @Test
    fun rawPath_historyWritesReadsAndLoadsCanonicalSavedPosition() {
        val file = media("历史 +%.mkv")
        Fixture().use { f ->
            f.current(file.absolutePath)
            f.writeCheckpoint()
            val canonical = Uri.fromFile(file).toString()
            val saved = runBlocking { f.recorder.getByUri(canonical) }
            assertNotNull("F-DEF-05：Activity 裸路径检查点必须真正入库", saved)
            assertEquals(12000L, saved!!.position)
            assertEquals(canonical, saved.uri)
            f.h.call("beginHistorySession", file.absolutePath)
            runBlocking { f.h.value<Job?>("historyQueryJob")?.join() }
            f.pump()
            assertEquals(saved, f.h.value<RecentEntity?>("pendingHistory"))
            assertEquals(file.absolutePath,
                f.h.value<PlaybackCheckpointController>("checkpointController")
                    .currentUri(f.h.value("historyGeneration")))
        }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun lateCapabilityA_afterSwitchToB_cannotRestoreADeleteTarget() {
        val a = media("迟到能力A.mkv")
        val b = media("能力B.mkv")
        val mainDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            Fixture().use { f ->
                f.current(a.absolutePath)
                f.h.call("refreshDeleteCapability", a.absolutePath)
                val pending = f.h.activity.lifecycleScope.coroutineContext[Job]!!.children.toList()
                assertTrue("A 的能力解析已排队", pending.any { !it.isCompleted })
                assertNull(f.h.value<Any?>("deleteTarget"))
                // Let the real lifecycle coroutine deliver its result only after B is current.
                f.current(b.absolutePath)
                f.await {
                    mainDispatcher.scheduler.runCurrent()
                    pending.all { it.isCompleted }
                }
                assertNull("A迟到解析不得覆盖B会话", f.h.value<Any?>("deleteTarget"))
                assertEquals(b.absolutePath, f.h.value<String>("currentFilepath"))
                assertTrue(a.exists())
                assertTrue(b.exists())
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun switchToB_whileNativePreparationIsBlocked_abortsADeletion() {
        val a = media("准备A.mkv")
        val b = media("准备B.mkv")
        Fixture().use { f ->
            f.current(a.absolutePath)
            LocalDeleteMpvShadow.prepareEntered = CountDownLatch(1)
            LocalDeleteMpvShadow.prepareRelease = CountDownLatch(1)
            try {
                f.confirm(a.absolutePath)
                f.awaitUiOnly { LocalDeleteMpvShadow.prepareEntered!!.count == 0L }
                assertEquals(CurrentMediaDeleteCoordinator.State.PREPARING, f.coordinator.state)
                f.current(b.absolutePath)
            } finally { LocalDeleteMpvShadow.prepareRelease!!.countDown() }
            f.await { !f.h.value<Boolean>("deleteBusy") }
            assertEquals(CurrentMediaDeleteCoordinator.State.IDLE, f.coordinator.state)
            assertEquals(b.absolutePath, f.h.value<String>("currentFilepath"))
            assertTrue(LocalDeleteMpvShadow.commands.none { it.firstOrNull() == "stop" })
            assertTrue(a.exists())
            assertTrue(b.exists())
        }
    }

    @Test
    fun queueABC_deletesOnlyB_andLoadsRemainingQueueAtC() {
        val a = media("队列A.mkv")
        val b = media("队列B +%#?.mkv")
        val c = media("队列C.mkv")
        Fixture().use { f ->
            f.current(b.absolutePath)
            LocalDeleteMpvShadow.playlist = listOf(a.absolutePath, b.absolutePath, c.absolutePath)
            LocalDeleteMpvShadow.playlistPosition = 1
            f.confirm(b.absolutePath)
            f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
            assertTrue(b.exists())
            LocalDeleteMpvShadow.activePath = null
            f.h.call("onDeleteEndFile")
            f.await { !b.exists() && !f.h.value<Boolean>("deleteBusy") }
            assertEquals(listOf(a.absolutePath, c.absolutePath), LocalDeleteMpvShadow.playlist)
            assertEquals(1, LocalDeleteMpvShadow.playlistPosition)
            assertEquals(c.absolutePath, LocalDeleteMpvShadow.activePath)
            assertFalse(f.h.activity.isFinishing)
            assertEquals("隔离媒体", a.readText())
            assertEquals("隔离媒体", c.readText())
        }
    }

    @Test
    fun deletion_waitsForStartedDaoInsert_thenLateCompletionCannotReviveHistory() {
        val file = media("阻塞写入 +%.mkv")
        Fixture().use { f ->
            f.current(file.absolutePath)
            f.dao.insertEntered = CountDownLatch(1)
            f.dao.insertRelease = CountDownLatch(1)
            try {
                f.awaitHistoryLookup()
                f.h.call("flushHistoryCheckpoint")
                f.await { f.dao.insertEntered!!.count == 0L }
                f.confirm(file.absolutePath)
                f.await { f.coordinator.state == CurrentMediaDeleteCoordinator.State.STOPPING }
                LocalDeleteMpvShadow.activePath = null
                f.h.call("onDeleteEndFile")
                f.await { !file.exists() }
                assertTrue("旧写入未结束时不得先删历史", f.dao.operations.none { it.startsWith("delete:") })
                assertFalse("历史清理完成前不得报告删除成功", f.h.activity.isFinishing)
            } finally { f.dao.insertRelease!!.countDown() }
            f.await { f.h.activity.isFinishing }
            val canonical = Uri.fromFile(file).toString()
            assertNull(runBlocking { f.recorder.getByUri(canonical) })
            assertEquals(listOf("insert:$canonical", "delete:$canonical"), f.dao.operations.toList())
            f.h.activity.eventEndFile(f.entryId, MpvEvent.MPV_END_FILE_REASON_EOF, 0L, 0)
            f.h.call("flushHistoryCheckpoint")
            f.joinHistory()
            assertNull("迟到EOF和checkpoint不得复活删除历史", runBlocking { f.recorder.getByUri(canonical) })
            assertEquals(2, f.dao.operations.size)
        }
    }

    @Test
    fun lateHistoryQueryA_afterSwitchToB_preservesBResult() {
        val a = media("查询A.mkv")
        val b = media("查询B.mkv")
        Fixture().use { f ->
            val canonicalA = Uri.fromFile(a).toString()
            val canonicalB = Uri.fromFile(b).toString()
            runBlocking { f.recorder.checkpoint(canonicalA, 12000, 120000); f.recorder.checkpoint(canonicalB, 34000, 120000) }
            f.dao.blockQueryUri = canonicalA
            f.dao.queryEntered = CountDownLatch(1)
            f.dao.queryRelease = CountDownLatch(1)
            try {
                f.current(a.absolutePath)
                val queryA = f.h.value<Job>("historyQueryJob")
                f.await { f.dao.queryEntered!!.count == 0L }
                f.current(b.absolutePath)
                f.await { f.h.value<Boolean>("historyQueryFinished") }
                assertEquals(canonicalB, f.h.value<RecentEntity>("pendingHistory").uri)
                f.dao.queryRelease!!.countDown()
                f.await { queryA.isCompleted }
                assertEquals(canonicalB, f.h.value<RecentEntity>("pendingHistory").uri)
                assertEquals(34000L, f.h.value<RecentEntity>("pendingHistory").position)
                assertEquals(b.absolutePath, f.h.value<String>("currentFilepath"))
            } finally { f.dao.queryRelease!!.countDown() }
        }
    }

    @Test
    fun delayedWriteA_afterSwitchToB_keepsDistinctCanonicalHistoryKeys() {
        val a = media("写入A.mkv")
        val b = media("写入B.mkv")
        Fixture().use { f ->
            f.current(a.absolutePath)
            f.dao.insertEntered = CountDownLatch(1)
            f.dao.insertRelease = CountDownLatch(1)
            try {
                f.awaitHistoryLookup()
                f.h.call("flushHistoryCheckpoint")
                f.await { f.dao.insertEntered!!.count == 0L }
                f.current(b.absolutePath)
                f.position(34000L)
                f.awaitHistoryLookup()
                f.h.call("flushHistoryCheckpoint")
            } finally { f.dao.insertRelease!!.countDown() }
            f.joinHistory()
            assertEquals(12000L, runBlocking { f.recorder.getByUri(Uri.fromFile(a).toString()) }!!.position)
            assertEquals(34000L, runBlocking { f.recorder.getByUri(Uri.fromFile(b).toString()) }!!.position)
            assertTrue(a.exists())
            assertTrue(b.exists())
        }
    }

    @Test
    fun rawPath_completionCallbackWritesCanonicalCompletedHistory() {
        val file = media("完成 +%.mkv")
        Fixture().use { f ->
            f.current(file.absolutePath)
            f.h.activity.eventEndFile(f.entryId, MpvEvent.MPV_END_FILE_REASON_EOF, 0L, 0)
            f.joinHistory()
            val saved = runBlocking { f.recorder.getByUri(Uri.fromFile(file).toString()) }
            assertNotNull(saved)
            assertEquals(120000L, saved!!.position)
            assertEquals(120000L, saved.duration)
            assertTrue(file.exists())
        }
    }

    private fun media(name: String): File = files.newFile(name).apply { writeText("隔离媒体") }

    private class Fixture : AutoCloseable {
        val h = PlayerControlHarness()
        val dao = FakeRecentDao()
        val recorder = RecentPlaybackRecorder(dao) { 123456L }
        val coordinator get() = h.value<CurrentMediaDeleteCoordinator>("deleteCoordinator")

        init {
            h.set("recentPlaybackRecorder\$delegate", lazyOf(recorder))
            h.activity.intent = Intent()
            val cache = h.value<Utils.PlaybackStateCache>("psc")
            for ((name, value) in mapOf("position" to 12000L, "duration" to 120000L, "pause" to false)) {
                cache.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(cache, value)
            }
        }

        var entryId = 0L
            private set

        fun current(uri: String) {
            val requests = h.value<PlaybackRequestLifecycle>("playbackRequests")
            val request = PlaybackRequestLifecycle.Request(h.activity.intent, null)
            requests.select(request)
            entryId++
            check(requests.submit(request, replacing = false) { entryId } ==
                PlaybackRequestLifecycle.Submission.ACCEPTED)
            check(requests.admit(checkNotNull(requests.start(entryId))))
            h.set("playerReady", true)
            h.set("currentFilepath", uri)
            LocalDeleteMpvShadow.playlist = listOf(uri)
            LocalDeleteMpvShadow.currentEntryId = entryId
            LocalDeleteMpvShadow.activePath = uri
            h.call("beginHistorySession", uri)
        }

        fun position(value: Long) {
            LocalDeleteMpvShadow.position = value / 1_000.0
            val cache = h.value<Utils.PlaybackStateCache>("psc")
            cache.javaClass.getDeclaredField("position").apply { isAccessible = true }.set(cache, value)
        }

        fun awaitUiOnly(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 3_000_000_000L
            while (!condition() && System.nanoTime() < deadline) {
                h.executor.runAll()
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(5)
            }
            assertTrue("受控异步边界未进入", condition())
        }

        fun resolve(uri: String): Any? = runBlocking { suspendCall("resolveDeleteTarget", uri) }
        fun origin(target: Any): PlaybackOrigin = field(target, "origin") as PlaybackOrigin
        fun field(target: Any, name: String): Any? = target.javaClass.getDeclaredField(name)
            .apply { isAccessible = true }.get(target)

        suspend fun suspendCall(name: String, vararg args: Any?): Any? =
            suspendCoroutineUninterceptedOrReturn { continuation ->
                val method = MPVActivity::class.java.declaredMethods.single {
                    it.name == name && it.parameterCount == args.size + 1
                }.apply { isAccessible = true }
                try { method.invoke(h.activity, *args, continuation) }
                catch (error: InvocationTargetException) { throw error.targetException }
            }

        fun present(target: Any) { h.call("presentDeleteConfirmDialog", target) }
        fun dialog(): androidx.appcompat.app.AlertDialog =
            ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        fun confirm(uri: String) {
            val target = resolve(uri)
            assertNotNull("确认流程必须解析出真实文件", target)
            present(target!!)
            assertTrue(dialog().isShowing)
            dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        }

        fun awaitHistoryLookup() {
            runBlocking { h.value<Job?>("historyQueryJob")?.join() }
            pump()
        }
        fun writeCheckpoint() { awaitHistoryLookup(); h.call("flushHistoryCheckpoint"); joinHistory() }
        fun joinHistory() { runBlocking { h.value<Job?>("historyWriteJob")?.join() }; pump() }
        fun pump() {
            h.executor.runAll()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("真实命令队列必须有界结束", MpvCommandGate.awaitIdle(1000))
            shadowOf(Looper.getMainLooper()).idle()
        }
        fun await(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 3_000_000_000L
            while (!condition() && System.nanoTime() < deadline) { pump(); Thread.sleep(5) }
            pump()
            assertTrue("真实 Activity 异步流程未在期限内完成，state=${coordinator.state}", condition())
        }

        override fun close() {
            dao.insertRelease?.countDown()
            dao.queryRelease?.countDown()
            LocalDeleteMpvShadow.prepareRelease?.countDown()
            h.value<CoroutineScope>("historyScope").cancel()
            h.value<Handler>("deleteHandler").removeCallbacksAndMessages(null)
            h.value<Handler>("eventUiHandler").removeCallbacksAndMessages(null)
            ShadowDialog.getLatestDialog()?.dismiss()
            h.close()
        }
    }

    private class FakeRecentDao : RecentDao {
        private val items = Collections.synchronizedMap(linkedMapOf<String, RecentEntity>())
        var insertEntered: CountDownLatch? = null
        var insertRelease: CountDownLatch? = null
        var queryEntered: CountDownLatch? = null
        var queryRelease: CountDownLatch? = null
        var blockQueryUri: String? = null
        val operations = Collections.synchronizedList(mutableListOf<String>())
        override suspend fun insert(item: RecentEntity): Long {
            insertEntered?.countDown()
            insertRelease?.let { check(it.await(3, TimeUnit.SECONDS)) { "测试DAO写入阻塞超时" } }
            items[item.uri] = item
            operations.add("insert:${item.uri}")
            return item.id
        }
        override suspend fun getByUri(uri: String): RecentEntity? {
            if (uri == blockQueryUri) {
                queryEntered?.countDown()
                queryRelease?.let { check(it.await(3, TimeUnit.SECONDS)) { "测试DAO查询阻塞超时" } }
            }
            return items[uri]
        }
        override suspend fun getRecent(limit: Int): List<RecentEntity> = synchronized(items) {
            items.values.sortedByDescending { it.lastPlayed }.take(limit)
        }
        override suspend fun deleteByUri(uri: String): Int {
            operations.add("delete:$uri")
            return if (items.remove(uri) == null) 0 else 1
        }
    }
}

/** 只替换 JNI 边界；不替换 Activity、真实文件删除、历史写入或协调器。 */
@Implements(MPVLib::class)
class LocalDeleteMpvShadow {
    @Implementation fun seekForEntry(entryId: Long, entryEpoch: Long, args: Array<out String>, replyId: Long): Int {
        if (entryId != currentEntryId) return -10
        if (args.take(2) == listOf("set", "pause")) setPropertyBoolean("pause", args[2] == "yes")
        command(args)
        return 0
    }
    @Implementation fun playbackEntryEpoch(): Long = 0L

    @Implementation fun loadFileWithEntryId(args: Array<out String>): Long {
        command(arrayOf("loadfile", *args))
        return entryIds.incrementAndGet().toLong()
    }
    @Implementation fun getPropertyBoolean(property: String): Boolean? =
        if (property == "pause") paused else false
    @Implementation fun setPropertyBoolean(property: String, value: Boolean) {
        if (property == "pause") paused = value
    }
    @Implementation fun getPropertyInt(property: String): Int? = when (property) {
        "playlist-count" -> playlist.size
        "playlist-pos", "playlist-playing-pos" -> playlistPosition
        else -> 0
    }
    @Implementation fun getPropertyDouble(property: String): Double? = when (property) {
        "time-pos", "time-pos/full" -> position
        "duration" -> 120.0
        "speed" -> 1.0
        else -> 0.0
    }
    @Implementation fun getPropertyString(property: String): String? {
        if (property == "playlist/$playlistPosition/id") return currentEntryId.toString()
        return Regex("playlist/(\\d+)/filename").matchEntire(property)?.groupValues?.get(1)
            ?.toInt()?.let { playlist.getOrNull(it) }
    }
    @Implementation fun setPropertyString(property: String, value: String) {
        if (property == "playlist-start") playlistPosition = value.toInt()
        if (property == "idle" && value == "yes") {
            if (failPrepare) {
                val entered = prepareFailureCount.incrementAndGet()
                prepareFailureThread = "${Thread.currentThread().name}:${Thread.currentThread().id}"
                println("LOCAL_URI_NATIVE_FAILURE_ENTERED count=$entered thread=$prepareFailureThread")
                error("受控 Native 准备失败")
            }
            prepareEntered?.countDown()
            prepareRelease?.let { check(it.await(3, TimeUnit.SECONDS)) { "测试Native准备阻塞超时" } }
        }
    }
    @Implementation fun command(command: Array<out String>) {
        commands.add(command.toList())
        if (command.firstOrNull() == "playlist-clear") playlist = emptyList()
        if (command.firstOrNull() == "loadfile" && command.getOrNull(1)?.startsWith("memory://#EXTM3U\n") == true) {
            playlist = command[1].removePrefix("memory://#EXTM3U\n").lines().filter { it.isNotEmpty() }
            activePath = playlist.getOrNull(playlistPosition)
        }
    }
    @Implementation fun smbSetActivePlayPath(ownerId: Long, uri: String?) { activePath = uri }
    @Implementation fun smbGetActivePlayPath(): String? = activePath

    companion object {
        private val entryIds = AtomicInteger(1000)
        var playlist = emptyList<String>()
        var playlistPosition = 0
        var currentEntryId = 0L
        var position = 12.0
        var prepareEntered: CountDownLatch? = null
        var prepareRelease: CountDownLatch? = null
        var paused = false
        var failPrepare = false
        val prepareFailureCount = AtomicInteger(0)
        @Volatile var prepareFailureThread: String? = null
        var activePath: String? = null
        val commands = Collections.synchronizedList(mutableListOf<List<String>>())
        fun reset() {
            // A reused Robolectric sandbox may retain the singleton from another JNI shadow.
            __staticInitializer__()
            playlist = emptyList(); playlistPosition = 0; paused = false; failPrepare = false
            currentEntryId = 0L; position = 12.0
            prepareFailureCount.set(0); prepareFailureThread = null
            activePath = null; prepareEntered = null; prepareRelease = null; commands.clear()
        }

        @JvmStatic
        @Implementation
        fun __staticInitializer__() {
            // Kotlin object 的实例赋值与加载库处在同一静态初始化器，保留实例而跳过加载库。
            val instance = MPVLib::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
            ReflectionHelpers.setStaticField(MPVLib::class.java, "INSTANCE", instance)
        }
    }
}
