package `is`.xyz.mpv.browser

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.Encryptor
import `is`.xyz.mpv.data.dao.SmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import `is`.xyz.mpv.fileoperation.FakeFileOperationRepo
import `is`.xyz.mpv.fileoperation.FileOperationManager
import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.smb.FakeNative
import `is`.xyz.mpv.smb.SmbNative
import `is`.xyz.mpv.smb.SmbRepository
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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
            fixture.awaitIdentityStarted()
            assertEquals("确认必须先冻结密码并清空输入，再查询身份", 0, password.text.length)
            assertEquals("确认密码也必须立即清空", 0, confirm.text.length)
            assertTrue("身份查询未完成不能入队", fixture.manager.snapshot().isEmpty())
            assertTrue("接收前不能关闭真实压缩对话框", dialog.isShowing)
        } finally {
            fixture.close()
        }
    }

    private class Fixture {
        private val root = SmbRootEntity(
            id = 1L, displayName = "test", host = "127.0.0.1", user = "test",
            encryptedPass = "enc", share = "media"
        )
        private val dao = mock<SmbRootDao> {
            onBlocking { getById(1L) } doReturn root
            onBlocking { getAll() } doReturn listOf(root)
        }
        private val encryptor = mock<Encryptor> {
            on { decrypt("enc") } doReturn "test-password"
        }
        private val identityStarted = CountDownLatch(1)
        private val releaseIdentity = CountDownLatch(1)
        private val identityReturned = CountDownLatch(1)
        private val fakeNative = FakeNative(
            listDirResult = """[{"name":"clip.txt","type":1,"size":4,"mtime":1}]""",
            statResult = """{"name":"","type":2,"size":0,"mtime":1,
                "fileIdentity":"0000000000000001","storageIdentity":"${"b".repeat(64)}",
                "mtimeTicksAvailable":true,"mtimeTicks":10,
                "changeTimeTicksAvailable":true,"changeTimeTicks":20}""".trimIndent()
        )
        private val native: SmbNative = object : SmbNative by fakeNative {
            override fun smbStat(rootId: Long, path: String): String? {
                identityStarted.countDown()
                check(releaseIdentity.await(20, TimeUnit.SECONDS)) { "身份查询释放超时" }
                return try {
                    fakeNative.smbStat(rootId, path)
                } finally {
                    identityReturned.countDown()
                }
            }
        }
        private val repository = SmbRepository(dao, encryptor, native, recoveryRegistry = null)
        val manager = FileOperationManager(FakeFileOperationRepo(), object : FileOperationManager.ManagerListener {
            override fun onTaskUpdated(task: FileOperationTask) = Unit
            override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) = Unit
        })
        private val activityController = Robolectric.buildActivity(AppCompatActivity::class.java)
        private val activity = activityController.get().apply { setTheme(R.style.AppTheme_Browser) }
        private val containerId = View.generateViewId()
        private val fragment = FileBrowserFragment().apply {
            arguments = Bundle().apply {
                putLong(FileBrowserActivity.EXTRA_ROOT_ID, 1L)
                putString(FileBrowserActivity.EXTRA_INITIAL_PATH, "")
            }
            archiveUiSeam = FileBrowserFragment.ArchiveUiSeam(repository, manager, {})
        }

        init {
            activityController.create().start().resume().visible()
            activity.setContentView(FrameLayout(activity).apply { id = containerId })
            activity.supportFragmentManager.beginTransaction().replace(containerId, fragment).commitNow()
        }

        fun openCompressionFromRealRow(): AlertDialog {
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
            val label = activity.getString(R.string.browser_menu_compress)
            val index = (0 until menu.listView.adapter.count).first {
                menu.listView.adapter.getItem(it).toString() == label
            }
            menu.listView.performItemClick(null, index, menu.listView.adapter.getItemId(index))
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals(activity.getString(R.string.browser_compress_title),
                dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text?.toString())
            return dialog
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
            awaitCondition { identityStarted.count == 0L }
        }

        private fun awaitCondition(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (!condition() && System.nanoTime() < deadline) {
                ShadowLooper.idleMainLooper()
                Thread.sleep(10)
            }
            assertTrue("真实界面未在有界时间内就绪", condition())
        }

        fun close() {
            // 先销毁页面，阻止旧实现继续启动真实服务，再释放本测试的身份查询。
            activity.supportFragmentManager.beginTransaction().remove(fragment).commitNow()
            releaseIdentity.countDown()
            if (identityStarted.count == 0L) assertTrue(identityReturned.await(5, TimeUnit.SECONDS))
            ShadowLooper.idleMainLooper()
            activityController.pause().stop().destroy()
        }
    }
}
