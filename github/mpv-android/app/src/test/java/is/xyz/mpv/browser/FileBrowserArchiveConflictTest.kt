package `is`.xyz.mpv.browser

import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Button
import android.widget.CheckBox
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.lifecycleScope
import `is`.xyz.mpv.R
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveTargetScope
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchivePathSnapshot
import `is`.xyz.mpv.archive.ArchivePathPresence
import `is`.xyz.mpv.archive.ArchiveEntryInfo
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveFormat
import `is`.xyz.mpv.archive.ArchiveInspection
import `is`.xyz.mpv.archive.ArchiveVolumeSnapshot
import `is`.xyz.mpv.archive.ArchiveOperationResult
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FakeFileOperationRepo
import `is`.xyz.mpv.fileoperation.FileOperationManager
import `is`.xyz.mpv.fileoperation.FileOperationRepo
import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.fileoperation.FileOperationType
import `is`.xyz.mpv.fileoperation.TaskState
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPausedLooper
import org.robolectric.shadows.ShadowToast
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileBrowserArchiveConflictTest {
    @Test
    fun `真实列表将全部已枚举分卷按顺序传入预检`() {
        val fixture = Fixture(existingTarget = false, splitVolume = true)
        try {
            fixture.openExtractFromRealRow(expectedCount = 2, rowIndex = 1)
            fixture.awaitDialog(R.string.browser_extract_confirm_title)
            assertEquals(listOf("/movie.z01", "/movie.zip"), fixture.inspectedVolumes())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `现存目标先要求逐项选择且确认前真实Manager没有接收`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            val dialog = fixture.awaitDialog(
                R.string.file_op_conflict_title,
                R.string.browser_extract_confirm_title
            )
            assertEquals(
                fixture.activity.getString(R.string.file_op_conflict_title),
                fixture.dialogTitle(dialog)
            )
            assertTrue(fixture.manager.snapshot().isEmpty())
            assertEquals(0, fixture.operations.archiveExtractCalls.size)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `无冲突从同一列表行确认后由真实Manager执行一次`() {
        val fixture = Fixture(existingTarget = false)
        try {
            fixture.openExtractFromRealRow()
            val confirm = fixture.awaitDialog(R.string.browser_extract_confirm_title)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            fixture.awaitCondition { fixture.manager.snapshot().size == 1 }
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertEquals(1, fixture.manager.snapshot().size)
            assertEquals(1, fixture.operations.archiveExtractCalls.size)
            val captured = fixture.operations.archiveExtractInputs.single()
            assertEquals(fixture.observedPayload!!.inspection, captured.inspection)
            assertEquals(fixture.observedPayload!!.plans, captured.plans)
            assertEquals(fixture.observedPayload!!.targetScope, captured.scope)
            assertEquals(listOf("clip.txt"), captured.inspection.entries.map { it.rawPath })
        } finally {
            fixture.close()
        }
    }

    @Test
    fun content_encryption_prompts_before_final_confirmation() {
        val fixture = Fixture(
            existingTarget = false,
            entriesJson = """{"index":0,"path":"clip.txt","directory":false,
                "unpackedBytes":4,"packedBytes":4,"encrypted":true}"""
        )
        try {
            fixture.openExtractFromRealRow()
            fixture.awaitDialog(R.string.browser_extract_password_title, R.string.browser_extract_confirm_title)
            assertNotNull(fixture.visibleArchiveDialog(R.string.browser_extract_password_title))
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun content_password_retries_empty_and_wrong_then_checks_only_encrypted_selection() {
        val correct = " 课\uD83D\uDE00  "
        val fixture = Fixture(existingTarget = false, entriesJson = mixedEncryptionEntries, totalUnpackedBytes = 8L,
            passwordCheck = { password -> if (password.contentEquals(correct.toCharArray())) 0 else 101 })
        try {
            fixture.openExtractFromRealRow()
            fun submit(input: String) {
                val dialog = checkNotNull(fixture.visibleArchiveDialog(R.string.browser_extract_password_title))
                fixture.findPasswordInput(dialog.window!!.decorView).setText(input)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                fixture.advanceArchiveStage("next dialogue") {
                    val next = ShadowDialog.getLatestDialog() as? AlertDialog
                    next != null && next !== dialog && next.isShowing
                }
            }
            fixture.awaitDialog(R.string.browser_extract_password_title)
            submit("")
            assertEquals(emptyList<List<Int>>(), fixture.verifiedSelections.toList())
            submit(correct.trim())
            assertEquals(listOf(listOf(0)), fixture.verifiedSelections.toList())
            assertNull(fixture.visibleArchiveDialog(R.string.browser_extract_confirm_title))
            assertTrue(fixture.manager.snapshot().isEmpty())
            submit(correct)
            assertEquals(listOf(listOf(0), listOf(0)), fixture.verifiedSelections.toList())
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun skipped_encrypted_entry_does_not_prompt_for_plain_selection() {
        val fixture = Fixture(existingTarget = true, entriesJson = mixedEncryptionEntries, totalUnpackedBytes = 8L)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnSkip)
            fixture.clickConfirm()
            assertEquals(emptyList<List<Int>>(), fixture.verifiedSelections.toList())
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertEquals(listOf(1), fixture.operations.archiveExtractInputs.single().scope.targets.map { it.nativeIndex })
        } finally {
            fixture.close()
        }
    }

    @Test
    fun leaving_directory_cancels_body_verification_and_discards_late_success() {
        val gate = CountDownLatch(1)
        val fixture = Fixture(existingTarget = false, entriesJson = mixedEncryptionEntries, totalUnpackedBytes = 8L,
            passwordCheck = {
                check(gate.await(5, TimeUnit.SECONDS))
                0
            })
        try {
            fixture.openExtractFromRealRow()
            val dialog = fixture.awaitDialog(R.string.browser_extract_password_title)
            fixture.findPasswordInput(dialog.window!!.decorView).setText("sample")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            fixture.advanceArchiveStage("body inspection started") { fixture.verifyStarted.count == 0L }
            fixture.navigateToRootList()
            fixture.advanceArchiveStage("native cancellation sent") { fixture.verifyCanceled.count == 0L }
            gate.countDown()
            fixture.advanceArchiveStage("native cancellation cleared") { fixture.verifyFinished.count == 0L }
            assertNull(fixture.visibleArchiveDialog(R.string.browser_extract_confirm_title))
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            gate.countDown()
            fixture.close()
        }
    }

    @Test
    fun `服务启动失败不交接密码载荷且真实Manager没有任务`() {
        val failure = IllegalStateException("测试注入启动失败")
        val fixture = Fixture(
            existingTarget = false,
            passwordRequired = true,
            startService = { throw failure }
        )
        try {
            fixture.openExtractFromRealRow()
            val passwordDialog = fixture.awaitDialog(R.string.browser_extract_password_title)
            val input = fixture.findPasswordInput(passwordDialog.window!!.decorView)
            input.setText("secret")
            passwordDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            val confirm = fixture.awaitDialog(R.string.browser_extract_confirm_title)
            val thrown = runCatching {
                confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                ShadowLooper.idleMainLooper()
            }.exceptionOrNull()
            assertNull("普通 Service 启动失败不应逃出按钮回调", thrown)
            assertEquals(1, fixture.serviceStartCalls.get())
            assertNotNull(fixture.observedPayload)
            assertTrue(fixture.payloadCleared())
            assertTrue(fixture.manager.snapshot().isEmpty())
            assertEquals(0, fixture.operations.archiveExtractCalls.size)
            assertTrue(ShadowToast.getTextOfLatestToast()?.toString()?.isNotBlank() == true)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `确认后销毁视图排队任务仍由真实worker读取原密码`() {
        val backing = FakeFileOperationRepo()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondPassword = CompletableDeferred<CharArray?>()
        val releaseTargetScope = CountDownLatch(1)
        val executions = AtomicInteger()
        val stages = mutableListOf<String>()
        val workerRepo = object : FileOperationRepo by backing {
            override suspend fun extractArchive(
                inspection: ArchiveInspection,
                plans: List<ArchiveEntryPlan>,
                scope: ArchiveTargetScope,
                password: CharArray?,
                token: Long
            ): ArchiveOperationResult {
                if (executions.incrementAndGet() == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                } else {
                    secondPassword.complete(password?.copyOf())
                }
                return backing.extractArchive(
                    inspection, plans, scope, password, token
                )
            }
        }
        val fixture = Fixture(
            existingTarget = false,
            passwordRequired = true,
            operations = backing,
            workerRepo = workerRepo,
            rootStatGate = releaseTargetScope
        )
        try {
            assertTrue(fixture.manager.acceptArchive(blockerTask(), blockerPayload()))
            runBlocking { withTimeout(5_000) { firstStarted.await() } }
            stages += "blocker-running"
            fixture.openExtractFromRealRow()
            fixture.advanceArchiveStage("password-visible") {
                fixture.visibleArchiveDialog(R.string.browser_extract_password_title) != null
            }
            val passwordDialog = checkNotNull(fixture.visibleArchiveDialog(R.string.browser_extract_password_title))
            stages += "password-visible"
            fixture.findPasswordInput(passwordDialog.window!!.decorView).setText("secret")
            passwordDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            stages += "password-confirmed"
            fixture.advanceArchiveStage("target-scope-started") {
                fixture.passwordInspectionReturned.count == 0L && fixture.rootStatStarted.count == 0L
            }
            assertNull("根身份未返回时不能弹总确认", fixture.visibleArchiveDialog(R.string.browser_extract_confirm_title))
            assertEquals("根身份未返回时不能入队", 1, fixture.manager.snapshot().size)
            stages += "password-inspection-returned,target-scope-held"
            releaseTargetScope.countDown()
            fixture.advanceArchiveStage("total-confirmation-visible") {
                fixture.rootStatReturned.count == 0L &&
                    fixture.visibleArchiveDialog(R.string.browser_extract_confirm_title) != null
            }
            val confirm = checkNotNull(fixture.visibleArchiveDialog(R.string.browser_extract_confirm_title))
            stages += "target-scope-returned,total-confirmation-visible"
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            fixture.advanceArchiveStage("accepted") { fixture.manager.snapshot().size == 2 }
            assertNotNull(fixture.observedPayload)
            assertEquals(1, fixture.serviceStartCalls.get())
            assertFalse("首任务释放前第二任务不能执行", secondPassword.isCompleted)
            stages += "accepted"
            fixture.detachFragment()
            assertTrue("Fragment 和视图都必须已销毁", fixture.archiveViewDestroyed())
            assertFalse(secondPassword.isCompleted)
            stages += "view-destroyed"
            releaseFirst.complete(Unit)
            val actual = runBlocking { withTimeout(5_000) { secondPassword.await() } }
            try {
                assertTrue("worker 未得到密码", actual?.contentEquals("secret".toCharArray()) == true)
                stages += "worker-password-matched"
            } finally {
                actual?.fill('\u0000')
            }
            val tailTask = blockerTask()
            val tailPayload = ArchiveExecutionPayload(blockerPayload().inspection, emptyList(),
                blockerScope(emptyList()), null)
            runBlocking { withTimeout(5_000) { fixture.manager.submitArchive(tailTask, tailPayload) } }
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertTrue(fixture.payloadCleared())
            assertEquals(2, executions.get())
            stages += "completed,payload-cleared"
        } finally {
            println("stage01-ui stages=${stages.joinToString(">")}; ${fixture.archiveVisibleState()}")
            releaseTargetScope.countDown()
            releaseFirst.complete(Unit)
            fixture.close()
        }
    }

    @Test
    fun `显式覆盖后才提交OVERWRITE`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnOverwrite)
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertEquals(ArchiveConflictMode.OVERWRITE, fixture.observedPayload!!.plans.single().conflictMode)
            assertEquals(SmbFileIdentity(true, "0000000000000001"),
                fixture.observedPayload!!.targetScope.targets.single().expected.entry!!.fileIdentity)
            assertEquals(1, fixture.operations.archiveExtractCalls.size)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `跳过后目标消失仍不执行该条`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnSkip)
            fixture.removeTarget("clip.txt")
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertEquals(ArchiveConflictMode.SKIP, fixture.observedPayload!!.plans.single().conflictMode)
            assertEquals(0, fixture.operations.archiveExtractCalls.size)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `重命名保留原nativeIndex并仅用CREATE`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnRename)
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            val plan = fixture.observedPayload!!.plans.single()
            assertEquals(0, plan.nativeIndex)
            assertEquals("clip(1).txt", plan.outputPath)
            assertEquals(ArchiveConflictMode.CREATE, plan.conflictMode)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `批量选择只作用本次归档再次打开仍要求决策`() {
        val fixture = Fixture(
            existingTarget = true,
            entriesJson = """{"index":0,"path":"clip.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false},
                {"index":1,"path":"other.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false}""",
            totalUnpackedBytes = 8L,
            presentTargets = setOf("clip.txt", "other.txt")
        )
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnOverwrite, applyToAll = true)
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertEquals(2, fixture.observedPayload!!.plans.size)
            assertTrue(fixture.observedPayload!!.plans.all { it.conflictMode == ArchiveConflictMode.OVERWRITE })
            fixture.openExtractFromRealRow()
            assertEquals(
                fixture.activity.getString(R.string.file_op_conflict_title),
                fixture.dialogTitle(fixture.awaitDialog(R.string.file_op_conflict_title, R.string.browser_extract_confirm_title))
            )
            fixture.clickConflict(R.id.btnCancel)
            assertEquals(1, fixture.manager.snapshot().size)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `取消按钮和真实返回键均不提交`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnCancel)
            ShadowLooper.idleMainLooper()
            assertTrue(fixture.manager.snapshot().isEmpty())
            fixture.openExtractFromRealRow()
            val dialog = fixture.awaitDialog(R.string.file_op_conflict_title)
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
            ShadowLooper.idleMainLooper()
            assertFalse(dialog.isShowing)
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `总确认取消和密码框取消均保持零提交`() {
        val plain = Fixture(existingTarget = false)
        try {
            plain.openExtractFromRealRow()
            plain.awaitDialog(R.string.browser_extract_confirm_title)
                .getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            ShadowLooper.idleMainLooper()
            assertTrue(plain.manager.snapshot().isEmpty())
            assertNull(plain.observedPayload)
        } finally {
            plain.close()
        }
        val withPassword = Fixture(existingTarget = false, passwordRequired = true)
        try {
            withPassword.openExtractFromRealRow()
            withPassword.awaitDialog(R.string.browser_extract_password_title)
                .getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
            ShadowLooper.idleMainLooper()
            assertTrue(withPassword.manager.snapshot().isEmpty())
            assertNull(withPassword.observedPayload)
        } finally {
            withPassword.close()
        }
    }

    @Test
    fun `未接收前销毁视图关闭密码确认框且零提交`() {
        val fixture = Fixture(existingTarget = false, passwordRequired = true)
        try {
            fixture.openExtractFromRealRow()
            val passwordDialog = fixture.awaitDialog(R.string.browser_extract_password_title)
            fixture.findPasswordInput(passwordDialog.window!!.decorView).setText("secret")
            passwordDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            val confirm = fixture.awaitDialog(R.string.browser_extract_confirm_title)
            fixture.detachFragment()
            ShadowLooper.idleMainLooper()
            assertFalse(confirm.isShowing)
            assertTrue(fixture.manager.snapshot().isEmpty())
            assertNull(fixture.observedPayload)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `导航立即关闭待确认对话框且旧按钮不能提交`() {
        val fixture = Fixture(existingTarget = false, passwordRequired = true)
        try {
            fixture.openExtractFromRealRow()
            val passwordDialog = fixture.awaitDialog(R.string.browser_extract_password_title)
            fixture.findPasswordInput(passwordDialog.window!!.decorView).setText("secret")
            passwordDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            val confirm = fixture.awaitDialog(R.string.browser_extract_confirm_title)
            fixture.navigateToRootList()
            ShadowLooper.idleMainLooper()
            assertFalse("导航后旧确认框必须立即关闭", confirm.isShowing)
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            ShadowLooper.idleMainLooper()
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `导航后迟到的归档预检不得重新弹框或提交`() {
        val releaseInspection = CountDownLatch(1)
        val fixture = Fixture(existingTarget = false, inspectGate = releaseInspection)
        try {
            fixture.openExtractFromRealRow()
            assertTrue(fixture.inspectionStarted.await(5, TimeUnit.SECONDS))
            val oldJobs = fixture.activeViewJobs()
            assertTrue(oldJobs.isNotEmpty())
            fixture.navigateToRootList()
            releaseInspection.countDown()
            assertTrue(fixture.inspectionReturned.await(5, TimeUnit.SECONDS))
            fixture.awaitCondition { oldJobs.all { it.isCompleted } }
            assertNotEquals(
                fixture.activity.getString(R.string.browser_extract_confirm_title),
                (ShadowDialog.getLatestDialog() as? AlertDialog)?.let { fixture.dialogTitle(it) }
            )
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            releaseInspection.countDown()
            fixture.close()
        }
    }

    @Test
    fun `重命名跳过隐式文件父路径并选用下一安全名字`() {
        val fixture = Fixture(
            existingTarget = true,
            entriesJson = """{"index":0,"path":"clip.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false},
                {"index":1,"path":"clip(1).txt/child.bin","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false}""",
            totalUnpackedBytes = 8L
        )
        try {
            fixture.openExtractFromRealRow()
            val conflict = fixture.awaitDialog(R.string.file_op_conflict_title)
            assertTrue(conflict.findViewById<Button>(R.id.btnRename)!!.text.contains("clip(2).txt"))
            fixture.clickConflict(R.id.btnRename)
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            val plan = fixture.observedPayload!!.plans.single { it.nativeIndex == 0 }
            assertEquals("clip(2).txt", plan.outputPath)
            assertEquals(ArchiveConflictMode.CREATE, plan.conflictMode)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `十个重命名候选都有隐式子项时禁止重命名`() {
        val children = (1..10).joinToString(",") { index ->
            """{"index":$index,"path":"clip($index).txt/child.bin","directory":false,"unpackedBytes":1,"packedBytes":1,"encrypted":false}"""
        }
        val fixture = Fixture(
            existingTarget = true,
            entriesJson = """{"index":0,"path":"clip.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false},$children""",
            totalUnpackedBytes = 14L
        )
        try {
            fixture.openExtractFromRealRow()
            val conflict = fixture.awaitDialog(R.string.file_op_conflict_title)
            assertFalse(conflict.findViewById<Button>(R.id.btnRename)!!.isEnabled)
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `归档目录撞上远端普通文件须预检拒绝`() {
        val fixture = Fixture(
            existingTarget = false,
            entriesJson = """{"index":0,"path":"d","directory":true,"unpackedBytes":0,"packedBytes":0,"encrypted":false},
                {"index":1,"path":"d/child.bin","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false}""",
            presentTargets = setOf("d")
        )
        try {
            fixture.openExtractFromRealRow()
            fixture.awaitErrorBeforeConfirm()
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `目标查询网络失败不能当作不存在`() {
        val fixture = Fixture(existingTarget = false, missingStatCode = SmbErrorCode.NETWORK)
        try {
            fixture.openExtractFromRealRow()
            fixture.awaitErrorBeforeConfirm()
            assertTrue(fixture.manager.snapshot().isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `冲突选择后根身份查询网络失败不得总确认或接收`() {
        val fixture = Fixture(existingTarget = true, rootStatCode = SmbErrorCode.NETWORK)
        try {
            fixture.openExtractFromRealRow()
            fixture.clickConflict(R.id.btnOverwrite)
            fixture.awaitErrorBeforeConfirm()
            assertTrue("必须真实查询根身份", fixture.statCallCount("/") > 0)
            assertEquals(0, fixture.serviceStartCalls.get())
            assertNull(fixture.observedPayload)
            assertTrue(fixture.manager.snapshot().isEmpty())
            assertTrue(fixture.operations.archiveExtractCalls.isEmpty())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `根身份查询迟到时导航和销毁均不得弹框启动服务或接收`() {
        for (destroy in listOf(false, true)) {
            val releaseRoot = CountDownLatch(1)
            val fixture = Fixture(existingTarget = true, rootStatGate = releaseRoot)
            try {
                fixture.openExtractFromRealRow()
                fixture.clickConflict(R.id.btnOverwrite)
                fixture.awaitCondition { fixture.rootStatStarted.count == 0L ||
                    (ShadowDialog.getLatestDialog() as? AlertDialog)?.let { fixture.dialogTitle(it) } ==
                    fixture.activity.getString(R.string.browser_extract_confirm_title) }
                assertTrue("必须进入真实根 stat", fixture.rootStatStarted.await(5, TimeUnit.SECONDS))
                val oldJobs = fixture.activeViewJobs()
                assertTrue(oldJobs.isNotEmpty())
                if (destroy) fixture.detachFragment() else fixture.navigateToRootList()
                releaseRoot.countDown()
                assertTrue(fixture.rootStatReturned.await(5, TimeUnit.SECONDS))
                fixture.awaitCondition { oldJobs.all { it.isCompleted } }
                val latest = ShadowDialog.getLatestDialog() as? AlertDialog
                assertFalse("迟到结果不得显示总确认", latest?.isShowing == true &&
                    fixture.dialogTitle(latest) == fixture.activity.getString(R.string.browser_extract_confirm_title))
                assertEquals(0, fixture.serviceStartCalls.get())
                assertNull(fixture.observedPayload)
                assertTrue(fixture.manager.snapshot().isEmpty())
                assertTrue(fixture.operations.archiveExtractCalls.isEmpty())
            } finally {
                releaseRoot.countDown()
                fixture.close()
            }
        }
    }

    @Test
    fun `覆盖选择后捕获父身份不重新读取已固定文件目标`() {
        val fixture = Fixture(existingTarget = true)
        try {
            fixture.openExtractFromRealRow()
            fixture.awaitDialog(R.string.file_op_conflict_title)
            assertEquals(1, fixture.statCallCount("clip.txt"))
            fixture.replaceTargetIdentity("clip.txt", "0000000000000009")
            fixture.clickConflict(R.id.btnOverwrite)
            fixture.clickConfirm()
            assertEquals(TaskState.COMPLETED, fixture.awaitArchiveTerminal().state)
            assertTrue("捕获必须查询根身份", fixture.statCallCount("/") > 0)
            assertEquals("覆盖目标不得刷新绑定新版本", 1, fixture.statCallCount("clip.txt"))
            assertEquals(ArchiveConflictMode.OVERWRITE, fixture.observedPayload!!.plans.single().conflictMode)
            assertEquals(SmbFileIdentity(true, "0000000000000001"),
                fixture.observedPayload!!.targetScope.targets.single().expected.entry!!.fileIdentity)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `重命名候选最终重查网络失败或重新出现均不得确认接收`() {
        for (reappeared in listOf(false, true)) {
            val fixture = Fixture(existingTarget = true)
            try {
                fixture.openExtractFromRealRow()
                fixture.awaitDialog(R.string.file_op_conflict_title)
                val before = fixture.statCallCount("clip(1).txt")
                assertTrue("建议名必须已明确查无", before > 0)
                if (reappeared) fixture.replaceTargetIdentity("clip(1).txt", "0000000000000009")
                else fixture.replaceStatError("clip(1).txt", SmbErrorCode.NETWORK)
                fixture.clickConflict(R.id.btnRename)
                fixture.awaitErrorBeforeConfirm()
                assertTrue("提交决策前必须重新查询建议名", fixture.statCallCount("clip(1).txt") > before)
                assertEquals(0, fixture.serviceStartCalls.get())
                assertNull(fixture.observedPayload)
                assertTrue(fixture.manager.snapshot().isEmpty())
                assertTrue(fixture.operations.archiveExtractCalls.isEmpty())
            } finally {
                fixture.close()
            }
        }
    }

    private fun blockerTask() = FileOperationTask(
        id = UUID.randomUUID().toString(),
        type = FileOperationType.EXTRACT,
        srcRootId = 1L,
        srcPath = "blocker.zip",
        dstRootId = 1L,
        dstPath = "",
        isDir = false,
        totalBytes = 1L,
        totalItems = 1
    )

    private fun blockerPayload(): ArchiveExecutionPayload {
        val inspection = ArchiveInspection(
            format = ArchiveFormat.ZIP,
            canonicalArchivePath = "blocker.zip",
            volumePaths = listOf("blocker.zip"),
            entries = listOf(ArchiveEntryInfo(0, "blocker.txt", false, 1L, 1L, false, "blocker.txt")),
            packedBytes = 1L,
            totalUnpackedBytes = 1L,
            volumeSnapshots = listOf(ArchiveVolumeSnapshot(
                "blocker.zip", SmbWireFileType.REGULAR_FILE, 1L,
                SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
                SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)
            ))
        )
        return ArchiveExecutionPayload(
            inspection,
            listOf(ArchiveEntryPlan(0, "blocker.txt", ArchiveConflictMode.CREATE)),
            blockerScope(listOf(ArchiveTargetSnapshot(0, "blocker.txt",
                ArchivePathSnapshot("blocker.txt", ArchivePathPresence.ABSENT, null)))),
            null
        )
    }

    private fun blockerScope(targets: List<ArchiveTargetSnapshot>) = ArchiveTargetScope(
        1L, "", ArchivePathSnapshot("/", ArchivePathPresence.PRESENT, SmbEntry(
            name = "根目录", isDirectory = true, size = 0L, mtime = 0L,
            fileIdentity = SmbFileIdentity(true, "0000000000000001"), storageIdentity = "b".repeat(64),
            mtimeTicks = SmbTimestamp(false, 0L), changeTimeTicks = SmbTimestamp(false, 0L)
        )), emptyList(), targets
    )

    private companion object {
        const val mixedEncryptionEntries = """
            {"index":0,"path":"clip.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":true},
            {"index":1,"path":"plain.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false}
        """
    }

    private class Fixture(
        existingTarget: Boolean,
        passwordRequired: Boolean = false,
        startService: () -> Unit = {},
        val operations: FakeFileOperationRepo = FakeFileOperationRepo(),
        workerRepo: FileOperationRepo = operations,
        entriesJson: String = """{"index":0,"path":"clip.txt","directory":false,"unpackedBytes":4,"packedBytes":4,"encrypted":false}""",
        totalUnpackedBytes: Long = 4L,
        presentTargets: Set<String> = if (existingTarget) setOf("clip.txt") else emptySet(),
        missingStatCode: Int = SmbErrorCode.NOT_FOUND,
        inspectGate: CountDownLatch? = null,
        splitVolume: Boolean = false,
        rootStatCode: Int = SmbErrorCode.OK,
        rootStatGate: CountDownLatch? = null,
        passwordCheck: (CharArray) -> Int = { 0 }
    ) {
        private val root = SmbRootEntity(
            id = 1L,
            displayName = "test",
            host = "127.0.0.1",
            user = "test",
            encryptedPass = "enc",
            share = "media"
        )
        private val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn root
            onBlocking { getAll() } doReturn listOf(root)
        }
        private val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "test-password"
        }
        private val fakeNative = FakeNative(
            listDirResult = if (splitVolume) """[{"name":"movie.z01","type":1,"size":10,"mtime":1},
                {"name":"movie.zip","type":1,"size":20,"mtime":1}]"""
                else """[{"name":"movie.zip","type":1,"size":20,"mtime":1}]""",
            statResult = """{"errorCode":$missingStatCode}""",
            archiveInspectResult = """{
                "format":"ZIP",
                "canonicalArchivePath":"/movie.zip",
                "volumePaths":${if (splitVolume) """["/movie.z01","/movie.zip"]""" else """["/movie.zip"]"""},
                "volumeSnapshots":[${if (splitVolume) """{"path":"/movie.z01","type":1,"size":10,
                    "fileIdentity":"0000000000000002",
                    "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "mtimeTicksAvailable":false,"mtimeTicks":0,
                    "changeTimeTicksAvailable":false,"changeTimeTicks":0},""" else ""}
                    {"path":"/movie.zip","type":1,"size":20,
                    "fileIdentity":"0000000000000001",
                    "storageIdentity":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "mtimeTicksAvailable":false,"mtimeTicks":0,
                    "changeTimeTicksAvailable":false,"changeTimeTicks":0}],
                "packedBytes":20,
                "totalUnpackedBytes":$totalUnpackedBytes,
                "entries":[$entriesJson]
            }""".trimIndent()
        ).apply {
            statResults["/"] = if (rootStatCode == SmbErrorCode.OK) fullStat("", directory = true)
                else """{"errorCode":$rootStatCode}"""
            for (path in presentTargets) {
                statResults[path] = fullStat(path.substringAfterLast('/'))
            }
        }
        val inspectionStarted = CountDownLatch(1)
        val inspectionReturned = CountDownLatch(1)
        val passwordInspectionReturned = CountDownLatch(1)
        val rootStatStarted = CountDownLatch(1)
        val rootStatReturned = CountDownLatch(1)
        val verifiedSelections = java.util.Collections.synchronizedList(mutableListOf<List<Int>>())
        val verifyStarted = CountDownLatch(1)
        val verifyCanceled = CountDownLatch(1)
        val verifyFinished = CountDownLatch(1)
        @Volatile private var verifyToken: Long? = null
        private val statPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
        private val native: SmbNative = object : SmbNative by fakeNative {
            override fun smbStat(rootId: Long, path: String): String? {
                statPaths.add(path)
                if (path == "/") {
                    rootStatStarted.countDown()
                    check(rootStatGate?.await(5, TimeUnit.SECONDS) != false) { "根身份 stat 释放超时" }
                }
                val result = fakeNative.smbStat(rootId, path)
                if (path == "/") rootStatReturned.countDown()
                return result
            }
            override fun smbInspectArchive(
                rootId: Long,
                archivePath: String,
                volumePaths: Array<String>,
                password: CharArray?,
                token: Long
            ): String? {
                inspectionStarted.countDown()
                check(inspectGate?.await(5, TimeUnit.SECONDS) != false) { "预检释放超时" }
                inspectionReturned.countDown()
                val result = if (passwordRequired && password == null) """{"errorCode":100}"""
                else fakeNative.smbInspectArchive(rootId, archivePath, volumePaths, password, token)
                if (password != null) passwordInspectionReturned.countDown()
                return result
            }
            override fun smbVerifyArchivePassword(
                rootId: Long,
                archivePath: String,
                volumePaths: Array<String>,
                indices: IntArray,
                password: CharArray,
                token: Long
            ): String? {
                verifyToken = token
                verifiedSelections.add(indices.toList())
                verifyStarted.countDown()
                val code = passwordCheck(password)
                return if (code == 0) fakeNative.archiveInspectResult else """{"errorCode":$code}"""
            }

            override fun smbCancelArchive(token: Long) {
                if (token == verifyToken) verifyCanceled.countDown()
            }

            override fun smbClearArchivePasswordCancellation(token: Long) {
                if (token == verifyToken) verifyFinished.countDown()
            }
        }
        private val repository = SmbRepository(dao, encryptor, native, recoveryRegistry = null)
        private val archiveTerminal = CompletableDeferred<FileOperationTask>()
        val manager = FileOperationManager(workerRepo, object : FileOperationManager.ManagerListener {
            override fun onTaskUpdated(task: FileOperationTask) {
                if (task.srcPath == "/movie.zip" && task.state in setOf(
                        TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELED
                    )
                ) archiveTerminal.complete(task.copy())
            }

            override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) = Unit
        })
        val serviceStartCalls = AtomicInteger()
        var observedPayload: ArchiveExecutionPayload? = null
            private set

        fun payloadCleared(): Boolean {
            val payload = observedPayload ?: return false
            val copy = payload.copyPasswordForNative()
            return try {
                copy == null
            } finally {
                copy?.fill('\u0000')
            }
        }

        fun removeTarget(path: String) {
            fakeNative.statResults.remove(path)
        }

        fun statCallCount(path: String): Int = synchronized(statPaths) { statPaths.count { it == path } }

        fun replaceTargetIdentity(path: String, identity: String) {
            fakeNative.statResults[path] = fullStat(path.substringAfterLast('/'), identity = identity)
        }

        fun replaceStatError(path: String, code: Int) {
            fakeNative.statResults[path] = """{"errorCode":$code}"""
        }

        private fun fullStat(name: String, directory: Boolean = false, identity: String = "0000000000000001") =
            """{"name":"$name","type":${if (directory) 2 else 1},"size":${if (directory) 0 else 4},"mtime":1,
                "fileIdentity":"$identity","storageIdentity":"${"b".repeat(64)}",
                "mtimeTicksAvailable":true,"mtimeTicks":10,"changeTimeTicksAvailable":true,"changeTimeTicks":20}""".trimIndent()
        private val activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity: AppCompatActivity = activityController.get().apply {
            setTheme(R.style.AppTheme_Browser)
        }
        private val containerId = View.generateViewId()
        private val fragment = FileBrowserFragment().apply {
            arguments = Bundle().apply {
                putLong(FileBrowserActivity.EXTRA_ROOT_ID, 1L)
                putString(FileBrowserActivity.EXTRA_INITIAL_PATH, "")
            }
            archiveUiSeam = FileBrowserFragment.ArchiveUiSeam(
                repository = repository,
                manager = manager,
                startService = {
                    serviceStartCalls.incrementAndGet()
                    startService()
                },
                observePayload = { observedPayload = it }
            )
        }

        init {
            ShadowToast.reset()
            activityController.create().start().resume().visible()
            activity.setContentView(FrameLayout(activity).apply { id = containerId })
            activity.supportFragmentManager.beginTransaction()
                .replace(containerId, fragment)
                .commitNow()
        }

        fun inspectedVolumes(): List<String> = fakeNative.archiveInspectVolumePaths.single()

        fun openExtractFromRealRow(expectedCount: Int = 1, rowIndex: Int = 0) {
            val recycler = fragment.requireView().findViewById<RecyclerView>(R.id.recycler)
            awaitCondition { recycler.adapter?.itemCount == expectedCount }
            val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            val height = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            recycler.measure(width, height)
            recycler.layout(0, 0, 1080, 1920)
            val row = recycler.findViewHolderForAdapterPosition(rowIndex)?.itemView
            assertNotNull("目录项未形成真实列表行", row)
            assertTrue(row!!.performLongClick())
            val menu = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals("movie.zip", dialogTitle(menu))
            val extractLabel = activity.getString(R.string.browser_menu_extract)
            val menuIndex = (0 until menu.listView.adapter.count).first {
                menu.listView.adapter.getItem(it).toString() == extractLabel
            }
            menu.listView.performItemClick(
                null, menuIndex, menu.listView.adapter.getItemId(menuIndex)
            )
        }

        fun dialogTitle(dialog: AlertDialog): String? =
            dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text?.toString()

        fun clickConflict(buttonId: Int, applyToAll: Boolean = false) {
            val dialog = awaitDialog(R.string.file_op_conflict_title)
            if (applyToAll) dialog.findViewById<CheckBox>(R.id.applyToAll)!!.isChecked = true
            dialog.findViewById<Button>(buttonId)!!.performClick()
        }

        fun clickConfirm() {
            awaitDialog(R.string.browser_extract_confirm_title)
                .getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            awaitCondition { observedPayload != null }
        }

        fun awaitErrorBeforeConfirm() {
            awaitCondition {
                ShadowToast.getTextOfLatestToast() != null ||
                    (ShadowDialog.getLatestDialog() as? AlertDialog)?.let { dialogTitle(it) } ==
                    activity.getString(R.string.browser_extract_confirm_title)
            }
            assertNotEquals(
                activity.getString(R.string.browser_extract_confirm_title),
                (ShadowDialog.getLatestDialog() as? AlertDialog)?.let { dialogTitle(it) }
            )
            assertTrue(ShadowToast.getTextOfLatestToast()?.toString()?.isNotBlank() == true)
        }

        fun navigateToRootList() {
            assertTrue(fragment.handleBackPressed())
        }

        fun activeViewJobs(): List<Job> =
            fragment.viewLifecycleOwner.lifecycleScope.coroutineContext[Job]!!
                .children.filter { it.isActive }.toList()

        fun awaitDialog(vararg titleIds: Int): AlertDialog {
            awaitCondition {
                val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
                dialog != null && titleIds.any { dialogTitle(dialog) == activity.getString(it) }
            }
            return ShadowDialog.getLatestDialog() as AlertDialog
        }

        fun visibleArchiveDialog(titleId: Int): AlertDialog? =
            (ShadowDialog.getLatestDialog() as? AlertDialog)?.takeIf {
                it.isShowing && dialogTitle(it) == activity.getString(titleId)
            }

        fun advanceArchiveStage(stage: String, ready: () -> Boolean) {
            val main = shadowOf(Looper.getMainLooper()) as ShadowPausedLooper
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (true) {
                main.idle()
                if (ready()) return
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) break
                // A fake may signal before the background continuation posts back to Main.
                main.poll(TimeUnit.NANOSECONDS.toMillis(remaining).coerceIn(1L, 50L))
            }
            assertTrue("$stage: ${archiveVisibleState()}", ready())
        }

        fun archiveViewDestroyed(): Boolean = !fragment.isAdded && fragment.view == null

        fun archiveVisibleState(): String {
            val latest = ShadowDialog.getLatestDialog() as? AlertDialog
            return "dialog=${latest?.let(::dialogTitle)}, showing=${latest?.isShowing}, " +
                "fragmentAdded=${fragment.isAdded}, viewPresent=${fragment.view != null}, " +
                "taskStates=${manager.snapshot().map { it.state }}, " +
                "passwordInspectionPending=${passwordInspectionReturned.count}, " +
                "targetScopePending=${rootStatStarted.count}/${rootStatReturned.count}"
        }

        fun awaitArchiveTerminal(): FileOperationTask =
            runBlocking { withTimeout(5_000) { archiveTerminal.await() } }

        fun findPasswordInput(view: View): EditText {
            return findPasswordInputOrNull(view) ?: error("密码输入框不存在")
        }

        private fun findPasswordInputOrNull(view: View): EditText? {
            if (view is EditText) return view
            if (view !is ViewGroup) return null
            for (index in 0 until view.childCount) {
                findPasswordInputOrNull(view.getChildAt(index))?.let { return it }
            }
            return null
        }

        fun awaitCondition(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 5_000_000_000L
            while (!condition() && System.nanoTime() < deadline) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
            assertTrue("界面状态未在有界时间内就绪", condition())
        }

        fun close() {
            detachFragment()
            activityController.pause().stop().destroy()
        }

        fun detachFragment() {
            if (fragment.isAdded) {
                activity.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
            }
        }
    }
}
