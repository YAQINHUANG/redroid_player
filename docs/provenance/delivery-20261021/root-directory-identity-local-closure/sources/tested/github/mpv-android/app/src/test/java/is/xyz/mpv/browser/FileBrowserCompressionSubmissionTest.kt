package `is`.xyz.mpv.browser

import android.os.Bundle
import android.content.Context
import android.content.SharedPreferences
import android.view.View
import android.view.ViewGroup
import android.view.KeyEvent
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.lifecycleScope
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.ManualQuickAccessDao
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FakeFileOperationRepo
import `is`.xyz.mpv.fileoperation.FileOperationManager
import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.fileoperation.TaskState
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.player.FavoriteController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.channels.Channel
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbFileIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileBrowserCompressionSubmissionTest {
    @Test
    fun `真实压缩确认必须在身份查询完成前清空密码输入`() {
        val fixture = Fixture()
        try {
            val dialog = fixture.openCompressionFromRealRow()
            val password = fixture.input(dialog, R.string.browser_compress_password)
            val confirm = fixture.input(dialog, R.string.browser_compress_password_confirm)
            password.setText("secret")
            confirm.setText("secret")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertTrue("真实确认监听器应保留尚未接收的对话框", dialog.isShowing)
            assertTrue("有效输入不应被校验拒绝", ShadowToast.getTextOfLatestToast() == null)
            fixture.awaitIdentityStarted()
            assertEquals("确认必须先冻结密码并清空输入，再查询身份", 0, password.text.length)
            assertEquals("确认密码也必须立即清空", 0, confirm.text.length)
            assertTrue("身份查询未完成不能入队", fixture.manager.snapshot().isEmpty())
            assertTrue("接收前不能关闭真实压缩对话框", dialog.isShowing)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `确认后修改界面不改变加密快照并且重复确认只接收一次`() {
        val f = Fixture()
        try {
            val dialog = f.beginEncrypted()
            f.input(dialog, R.string.browser_compress_output_name).setText("changed.7z")
            f.input(dialog, R.string.browser_compress_volume).setText("20")
            f.input(dialog, R.string.browser_compress_password).setText("changed")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            assertEquals(1, f.requests.size)
            f.releaseIdentity()
            f.awaitCondition { f.observed.size == 1 && !dialog.isShowing }
            val payload = f.observed.single()
            assertEquals("frozen.7z", payload.options.outputName)
            assertEquals(10, payload.options.volumeMiB)
            assertTrue(payload.options.encryptHeaders)
            assertTrue("Manager持有最初秘密", f.validPassword(payload))
            assertEquals(1, f.manager.snapshot().size)
            assertEquals(1, f.serviceCalls.get())
            f.finishCompression(payload)
        } finally { f.close() }
    }

    @Test
    fun `取消返回外部关闭导航销毁均使迟到身份结果零提交`() {
        for (action in listOf("cancel", "back", "dismiss", "navigate", "destroy")) {
            val f = Fixture()
            try {
                val dialog = f.beginEncrypted()
                val oldJobs = f.preflightJobs()
                when (action) {
                    "cancel" -> dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                    "back" -> {
                        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
                    }
                    "dismiss" -> dialog.dismiss()
                    "navigate" -> f.navigate()
                    "destroy" -> f.detach()
                }
                ShadowLooper.idleMainLooper()
                f.releaseIdentity()
                f.awaitCondition { f.requests.single().returned.count == 0L }
                f.awaitCondition { oldJobs.all { it.isCompleted } }
                assertTrue("失效预检不得被Manager接收", f.manager.snapshot().isEmpty())
                assertTrue("失效预检不得执行压缩", f.operations.compressionCalls.isEmpty())
                assertTrue("失效预检不得构建执行载荷", f.observed.isEmpty())
                assertEquals(0, f.serviceCalls.get())
            } finally { f.close() }
        }
    }

    @Test
    fun `旧身份回调不能关闭随后新请求或替代新请求快照`() {
        val f = Fixture()
        try {
            f.beginEncrypted().dismiss()
            ShadowLooper.idleMainLooper()
            val fresh = f.beginEncrypted()
            f.releaseIdentity(0)
            f.awaitCondition { f.requests[0].returned.count == 0L }
            ShadowLooper.idleMainLooper()
            assertTrue(fresh.isShowing)
            assertTrue(f.manager.snapshot().isEmpty())
            f.releaseIdentity(1)
            f.awaitCondition { f.observed.size == 1 && !fresh.isShowing }
            assertTrue(f.validPassword(f.observed.single()))
            f.finishCompression(f.observed.single())
        } finally { f.close() }
    }

    @Test
    fun `空密码控制组正常接收并且不携带加密意图`() {
        val f = Fixture()
        try {
            val dialog = f.openCompressionFromRealRow()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            f.awaitIdentityStarted()
            f.releaseIdentity()
            f.awaitCondition { f.observed.size == 1 && !dialog.isShowing }
            val payload = f.observed.single()
            assertTrue(payload.copyPasswordForNative() == null)
            assertTrue(!payload.options.encryptHeaders)
            f.finishCompression(payload)
        } finally { f.close() }
    }

    @Test
    fun `真实Manager拒收保留对话框并清零未交接载荷`() {
        val f = Fixture()
        try {
            f.closeManagerQueue()
            val dialog = f.beginEncrypted()
            f.releaseIdentity()
            f.awaitCondition { f.observed.size == 1 && f.closed(f.observed.single()) }
            assertTrue(dialog.isShowing)
            assertTrue(f.manager.snapshot().isEmpty())
            assertTrue(f.operations.compressionCalls.isEmpty())
            assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled)
            f.retryEncrypted(dialog)
            f.releaseIdentity(1)
            f.awaitCondition { f.observed.size == 2 && f.observed.all { f.closed(it) } }
            assertTrue(f.manager.snapshot().isEmpty())
        } finally { f.close() }
    }

    @Test
    fun `服务启动异常清零未交接载荷且不关闭对话框`() {
        val f = Fixture(startService = { error("注入服务失败") })
        try {
            val dialog = f.beginEncrypted()
            f.releaseIdentity()
            f.awaitCondition { f.observed.size == 1 && f.closed(f.observed.single()) }
            assertTrue(dialog.isShowing)
            assertTrue(f.manager.snapshot().isEmpty())
            assertTrue(f.operations.compressionCalls.isEmpty())
            assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled)
            f.retryEncrypted(dialog)
            f.releaseIdentity(1)
            f.awaitCondition { f.observed.size == 2 && f.observed.all { f.closed(it) } }
            assertTrue(f.manager.snapshot().isEmpty())
        } finally { f.close() }
    }

    @Test
    fun `服务启动回调内关闭对话框仍不得交接已经失效的载荷`() {
        for (navigate in listOf(false, true)) {
            var dialog: AlertDialog? = null
            lateinit var f: Fixture
            f = Fixture(startService = { if (navigate) f.navigate() else checkNotNull(dialog).dismiss() })
            try {
                dialog = f.beginEncrypted()
                f.releaseIdentity()
                f.awaitCondition { f.observed.size == 1 && f.closed(f.observed.single()) }
                assertTrue(f.manager.snapshot().isEmpty())
                assertTrue(f.operations.compressionCalls.isEmpty())
            } finally { f.close() }
        }
    }

    @Test
    fun `载荷观察回调内关闭或导航不能交接已失效载荷`() {
        for (navigate in listOf(false, true)) {
            var dialog: AlertDialog? = null
            lateinit var f: Fixture
            f = Fixture(onObserve = { if (navigate) f.navigate() else checkNotNull(dialog).dismiss() })
            try {
                dialog = f.beginEncrypted()
                f.releaseIdentity()
                f.awaitCondition { f.observed.size == 1 && f.closed(f.observed.single()) }
                assertEquals(0, f.serviceCalls.get())
                assertTrue(f.manager.snapshot().isEmpty())
                assertTrue(f.operations.compressionCalls.isEmpty())
            } finally { f.close() }
        }
    }

    @Test
    fun `真实Repository合法根与非根身份均应成功`() {
        val root = Fixture(directoryName = "")
        try {
            assertEquals("真实根空名目录身份必须成功", SmbErrorCode.OK, root.probeIdentityCode(""))
            assertEquals("斜杠根目录身份必须成功", SmbErrorCode.OK, root.probeIdentityCode("/"))
        } finally { root.close() }
        val valid = Fixture()
        try { assertEquals(SmbErrorCode.OK, valid.probeIdentityCode("/parent")) }
        finally { valid.close() }
    }

    @Test
    fun `接收后正常重复关闭和页面销毁不清Manager秘密且终态清零`() {
        val f = Fixture()
        try {
            val dialog = f.beginEncrypted()
            f.releaseIdentity()
            f.awaitCondition { f.observed.size == 1 && !dialog.isShowing && f.operations.compressionCalls.size == 1 }
            val payload = f.observed.single()
            dialog.dismiss()
            dialog.dismiss()
            f.detach()
            ShadowLooper.idleMainLooper()
            assertTrue("执行阻塞时Manager秘密仍有效", f.validPassword(payload))
            assertEquals(1, f.manager.snapshot().size)
            f.finishCompression(payload)
            assertEquals(TaskState.COMPLETED, f.manager.snapshot().single().state)
        } finally { f.close() }
    }

    @Test
    fun `真实属性查询在同目录刷新或导航后不显示迟到结果且正常控制可显示`() {
        for (action in listOf("none", "refresh", "navigate")) {
            val f = Fixture()
            try {
                f.openMenuItem(R.string.browser_menu_properties)
                f.awaitIdentityStarted()
                val oldJobs = f.preflightJobs()
                assertTrue("必须启动真实属性协程", oldJobs.isNotEmpty())
                when (action) {
                    "refresh" -> f.refresh()
                    "navigate" -> f.navigate()
                }
                f.releaseIdentity()
                f.awaitCondition { oldJobs.all { it.isCompleted } }
                val latest = ShadowDialog.getLatestDialog() as? AlertDialog
                val showingProperties = latest?.isShowing == true &&
                    latest.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text?.toString() == "clip.txt"
                if (action == "none") {
                    assertTrue("正常控制必须实际显示属性框", showingProperties)
                    assertTrue(checkNotNull(latest).findViewById<TextView>(android.R.id.message)
                        ?.text?.contains("media/parent/clip.txt") == true)
                } else {
                    assertTrue("旧属性结果不得发布到刷新或导航后的目录", !showingProperties)
                    f.awaitDirectoryRow()
                }
            } finally { f.close() }
        }
    }

    @Test
    fun `真实书签延迟写入保留原路径一次且刷新导航只抑制迟到反馈`() {
        val field = FavoriteController::class.java.getDeclaredField("addMutex").apply { isAccessible = true }
        val mutex = field.get(FavoriteController) as Mutex
        for (action in listOf("none", "refresh", "navigate")) {
            val f = Fixture()
            val prefs = f.bookmarkPrefs()
            val oldItems = prefs.getString("items_json", null)
            val writes = AtomicInteger()
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "items_json") writes.incrementAndGet()
            }
            val owner = Any()
            var owned = false
            try {
                prefs.edit().remove("items_json").commit()
                prefs.registerOnSharedPreferenceChangeListener(listener)
                assertTrue("测试必须独占已有书签锁", mutex.tryLock(owner))
                owned = true
                f.openMenuItem(R.string.browser_menu_bookmark)
                val oldJobs = f.preflightJobs()
                assertTrue("必须启动真实书签协程", oldJobs.isNotEmpty())
                when (action) {
                    "refresh" -> f.refresh()
                    "navigate" -> f.navigate()
                }
                mutex.unlock(owner)
                owned = false
                f.awaitCondition { oldJobs.all { it.isCompleted } }
                ShadowLooper.idleMainLooper()
                val records = f.bookmarks()
                assertEquals(1, records.size)
                assertEquals(1L, records.single().rootId)
                assertEquals("parent/clip.txt", records.single().path)
                assertEquals("一次明确操作只持久化一次", 1, writes.get())
                assertEquals("只允许当前请求发布成功反馈", action == "none", f.hasBookmarkToast())
                if (action != "none") f.awaitDirectoryRow()
            } finally {
                if (owned) mutex.unlock(owner)
                prefs.unregisterOnSharedPreferenceChangeListener(listener)
                val restore = prefs.edit()
                if (oldItems == null) restore.remove("items_json") else restore.putString("items_json", oldItems)
                restore.commit()
                f.close()
            }
        }
    }

    @Test
    fun `真实根目录压缩确认保留密码选项和原身份至Manager终态`() {
        for (initialPath in listOf("", "/")) {
            for (subpath in listOf("", "configured/parent")) {
                val f = Fixture(directoryName = "", initialPath = initialPath, subpath = subpath)
                try {
                    f.awaitDirectoryRow()
                    val initialSubpaths = f.injectedSubpaths()
                    assertEquals(listOf(subpath), initialSubpaths)
                    val dialog = f.beginEncrypted()
                    assertTrue(f.manager.snapshot().isEmpty())
                    assertTrue(dialog.isShowing)
                    f.releaseIdentity()
                    f.awaitCondition { f.observed.size == 1 && !dialog.isShowing &&
                        f.operations.compressionCalls.size == 1 }
                    val payload = f.observed.single()
                    assertEquals("", payload.options.currentDirectory)
                    assertEquals("frozen.7z", payload.options.outputName)
                    assertEquals(10, payload.options.volumeMiB)
                    assertTrue(payload.options.encryptHeaders)
                    assertEquals(1L, payload.rootId)
                    assertEquals("/clip.txt", payload.sources.single().path)
                    assertEquals(SmbFileIdentity(true, "0000000000000001"), payload.parentDirectoryIndex)
                    assertEquals("b".repeat(64), payload.parentStorageIdentity)
                    assertEquals(initialSubpaths + subpath, f.injectedSubpaths())
                    dialog.dismiss()
                    f.detach()
                    ShadowLooper.idleMainLooper()
                    assertTrue("根任务接收后页面销毁不能清零Manager秘密", f.validPassword(payload))
                    assertEquals(1, f.manager.snapshot().size)
                    f.finishCompression(payload)
                    assertEquals(TaskState.COMPLETED, f.manager.snapshot().single().state)
                } finally { f.close() }
            }
        }
    }

    @Test
    fun `真实配置根取消返回关闭导航销毁均拒绝迟到身份提交`() {
        for (action in listOf("cancel", "back", "dismiss", "navigate", "destroy")) {
            val f = Fixture(directoryName = "", initialPath = "", subpath = "configured/parent")
            try {
                val dialog = f.beginEncrypted()
                val jobs = f.preflightJobs()
                when (action) {
                    "cancel" -> dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                    "back" -> {
                        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
                        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
                    }
                    "dismiss" -> dialog.dismiss()
                    "navigate" -> f.navigate()
                    "destroy" -> f.detach()
                }
                ShadowLooper.idleMainLooper()
                f.releaseIdentity()
                f.awaitCondition { jobs.all { it.isCompleted } && f.requests.single().returned.count == 0L }
                assertTrue(f.manager.snapshot().isEmpty())
                assertTrue(f.observed.isEmpty())
                assertTrue(f.operations.compressionCalls.isEmpty())
                assertEquals(0, f.serviceCalls.get())
            } finally { f.close() }
        }
    }

    private class Fixture(
        private val startService: () -> Unit = {},
        private val onObserve: (ArchiveCompressionPayload) -> Unit = {},
        directoryName: String = "parent",
        initialPath: String = "/parent",
        subpath: String = ""
    ) {
        private val root = SmbRootEntity(
            id = 1L, displayName = "test", host = "127.0.0.1", user = "test",
            encryptedPass = "enc", share = "media", subpath = subpath
        )
        private val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn root
            onBlocking { getAll() } doReturn listOf(root)
        }
        private val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "test-password"
        }
        class IdentityRequest {
            val release = CountDownLatch(1)
            val returned = CountDownLatch(1)
        }
        val requests = CopyOnWriteArrayList<IdentityRequest>()
        val observed = CopyOnWriteArrayList<ArchiveCompressionPayload>()
        val serviceCalls = AtomicInteger()
        private val releaseExecution = CompletableDeferred<Unit>()
        @Volatile private var probeIdentity = false
        val operations = FakeFileOperationRepo().apply {
            compressionHook = { releaseExecution.await() }
        }
        private val fakeNative = FakeNative(
            listDirResult = """[{"name":"clip.txt","type":1,"size":4,"mtime":1}]""",
            statResult = """{"name":"$directoryName","type":2,"size":0,"mtime":1,
                "fileIdentity":"0000000000000001","storageIdentity":"${"b".repeat(64)}",
                "mtimeTicksAvailable":true,"mtimeTicks":10,
                "changeTimeTicksAvailable":true,"changeTimeTicks":20}""".trimIndent()
        )
        private val native: SmbNative = object : SmbNative by fakeNative {
            override fun smbStat(rootId: Long, path: String): String? {
                if (probeIdentity) return fakeNative.smbStat(rootId, path)
                val request = IdentityRequest()
                requests.add(request)
                check(request.release.await(20, TimeUnit.SECONDS)) { "身份查询释放超时" }
                return try {
                    if (path.endsWith("clip.txt")) {
                        """{"name":"clip.txt","type":1,"size":4,"mtime":1}"""
                    } else fakeNative.smbStat(rootId, path)
                } finally {
                    request.returned.countDown()
                }
            }
        }
        private val repository = SmbRepository(dao, encryptor, native, recoveryRegistry = null)
        val manager = FileOperationManager(operations, object : FileOperationManager.ManagerListener {
            override fun onTaskUpdated(task: FileOperationTask) = Unit
            override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) = Unit
        })
        private val activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        private val activity = activityController.get().apply { setTheme(R.style.AppTheme_Browser) }
        private val containerId = View.generateViewId()
        private val fragment = FileBrowserFragment().apply {
            arguments = Bundle().apply {
                putLong(FileBrowserActivity.EXTRA_ROOT_ID, 1L)
                putString(FileBrowserActivity.EXTRA_INITIAL_PATH, initialPath)
            }
            archiveUiSeam = FileBrowserFragment.ArchiveUiSeam(repository, manager,
                { serviceCalls.incrementAndGet(); startService() },
                observeCompressionPayload = { observed.add(it); onObserve(it) })
        }

        init {
            ShadowToast.reset()
            activityController.create().start().resume().visible()
            activity.setContentView(FrameLayout(activity).apply { id = containerId })
            activity.supportFragmentManager.beginTransaction().replace(containerId, fragment).commitNow()
        }

        fun openCompressionFromRealRow(): AlertDialog {
            openMenuItem(R.string.browser_menu_compress)
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals(activity.getString(R.string.browser_compress_title),
                dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text?.toString())
            return dialog
        }

        fun awaitDirectoryRow() {
            val recycler = fragment.requireView().findViewById<RecyclerView>(R.id.recycler)
            awaitCondition { recycler.adapter?.itemCount == 1 }
        }

        fun openMenuItem(labelId: Int) {
            val recycler = fragment.requireView().findViewById<RecyclerView>(R.id.recycler)
            awaitCondition { recycler.adapter?.itemCount == 1 }
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            recycler.layout(0, 0, 1080, 1920)
            val row = recycler.findViewHolderForAdapterPosition(0)?.itemView
            assertNotNull("必须形成真实目录行", row)
            assertTrue(row!!.performLongClick())
            val menu = ShadowDialog.getLatestDialog() as AlertDialog
            val label = activity.getString(labelId)
            val index = (0 until menu.listView.adapter.count).first {
                menu.listView.adapter.getItem(it).toString() == label
            }
            menu.listView.performItemClick(null, index, menu.listView.adapter.getItemId(index))
            // show 消息会异步安装真实确认监听器，先处理它再模拟用户点击。
            ShadowLooper.idleMainLooper()
        }

        fun input(dialog: AlertDialog, hintId: Int): EditText {
            fun search(view: View): EditText? {
                if (view is EditText && view.hint?.toString() == activity.getString(hintId)) return view
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) search(view.getChildAt(index))?.let { return it }
                }
                return null
            }
            return checkNotNull(search(dialog.window!!.decorView)) { "压缩输入框不存在" }
        }

        fun awaitIdentityStarted() {
            awaitCondition { requests.isNotEmpty() }
        }

        fun beginEncrypted(): AlertDialog {
            val count = requests.size
            val dialog = openCompressionFromRealRow()
            input(dialog, R.string.browser_compress_output_name).setText("frozen.7z")
            input(dialog, R.string.browser_compress_volume).setText("10")
            input(dialog, R.string.browser_compress_password).setText("secret")
            input(dialog, R.string.browser_compress_password_confirm).setText("secret")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            awaitCondition { requests.size == count + 1 }
            return dialog
        }

        fun releaseIdentity(index: Int = 0) = requests[index].release.countDown()

        fun injectedSubpaths(): List<String> = fakeNative.addRootCalls.toList()

        fun retryEncrypted(dialog: AlertDialog) {
            val before = requests.size
            input(dialog, R.string.browser_compress_password).setText("secret")
            input(dialog, R.string.browser_compress_password_confirm).setText("secret")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            awaitCondition { requests.size == before + 1 }
        }

        fun probeIdentityCode(path: String): Int {
            probeIdentity = true
            return try { runBlocking { repository.captureDirectoryIdentity(1L, path).code } }
            finally { probeIdentity = false }
        }

        fun validPassword(payload: ArchiveCompressionPayload): Boolean {
            val copy = payload.copyPasswordForNative()
            return try {
                copy != null && copy.size == 6 && copy.indices.all { copy[it] == "secret"[it] }
            } finally { copy?.fill('\u0000') }
        }

        fun closed(payload: ArchiveCompressionPayload): Boolean {
            val copy = payload.copyPasswordForNative()
            return try { copy == null } finally { copy?.fill('\u0000') }
        }

        fun finishCompression(payload: ArchiveCompressionPayload) {
            releaseExecution.complete(Unit)
            awaitCondition { closed(payload) }
            assertEquals(1, operations.compressionCalls.size)
        }

        fun closeManagerQueue() {
            val field = FileOperationManager::class.java.getDeclaredField("taskQueue")
            field.isAccessible = true
            (field.get(manager) as Channel<*>).close()
        }

        fun navigate() = fragment.navigateTo(1L, "/other")

        fun refresh() {
            assertTrue(fragment.requireView().findViewById<View>(R.id.btnRefresh).performClick())
            ShadowLooper.idleMainLooper()
        }

        fun bookmarkPrefs(): SharedPreferences = activity.getSharedPreferences("quick_access_manual", Context.MODE_PRIVATE)

        fun bookmarks() = runBlocking { ManualQuickAccessDao(activity).getAll() }

        fun hasBookmarkToast(): Boolean = ShadowToast.getTextOfLatestToast()?.toString() ==
            activity.getString(R.string.browser_bookmark_added)

        fun preflightJobs(): List<Job> = fragment.viewLifecycleOwner.lifecycleScope
            .coroutineContext[Job]!!.children.filter { it.isActive }.toList()

        fun detach() {
            if (fragment.isAdded) activity.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
        }

        fun awaitCondition(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!condition() && System.nanoTime() < deadline) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
            assertTrue("真实界面未在有界时间内就绪", condition())
        }

        fun close() {
            // 先销毁页面，阻止旧实现继续启动真实服务，再释放本测试的身份查询。
            detach()
            requests.forEach { it.release.countDown() }
            requests.forEach { assertTrue(it.returned.await(5, TimeUnit.SECONDS)) }
            releaseExecution.complete(Unit)
            ShadowLooper.idleMainLooper()
            activityController.pause().stop().destroy()
            ShadowLooper.idleMainLooper()
        }
    }
}
