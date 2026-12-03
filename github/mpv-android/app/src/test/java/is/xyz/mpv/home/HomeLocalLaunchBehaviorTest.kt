package `is`.xyz.mpv.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.FilePickerActivity
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.R
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.data.entity.RecentEntity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.internal.DoNotInstrument
import org.robolectric.shadows.ShadowDialog
import java.io.File

// JUnit容器不参与生产包插桩，避免复制@Test/@Rule到私有直接方法。
@DoNotInstrument
@RunWith(RobolectricTestRunner::class)
// 独立sandbox避免不同Native Shadow共享MPVLib Kotlin单例。
@Config(sdk = [34], instrumentedPackages = ["is.xyz.mpv.home"])
class HomeLocalLaunchBehaviorTest {
    @get:Rule val files = TemporaryFolder(File("tmp/data/delivery-20261025/home-launch-tests/fixtures").apply { mkdirs() })

    @Test fun bothBrowseEntries_openLocalPickerDirectly() {
        HomeLaunchFixture.Entry.values().forEach { entry ->
            HomeLaunchFixture().use { home ->
                val launch = home.openPicker(entry)
                assertEquals(FilePickerActivity::class.java.name, launch.component?.className)
                assertEquals("本地入口必须跳过URL选择页：$entry", FilePickerActivity.FILE_PICKER, launch.getIntExtra("skip", -1))
            }
        }
    }

    @Test fun bothPickerResults_keepSpecialFileAndDirectoryIdentity() {
        val targets = listOf(files.newFile("中文 空格+%23#?.mkv"), files.newFolder("长按目录 +%#?"))
        HomeLaunchFixture.Entry.values().forEach { entry ->
            targets.forEach { target ->
                HomeLaunchFixture().use { home ->
                    home.openPicker(entry)
                    val play = home.deliverResult(Activity.RESULT_OK, Intent().putExtra("path", target.absolutePath))!!
                    assertEquals(Intent.ACTION_VIEW, play.action)
                    assertEquals(MPVActivity::class.java.name, play.component?.className)
                    assertEquals(Uri.fromFile(target), play.data)
                    assertTrue("显式选播必须带前台请求：$entry", play.getBooleanExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, false))
                }
            }
        }
    }

    @Test fun bothPickerResults_cancelMissingBlankAndNulDoNotPlay() {
        val cases = listOf(Activity.RESULT_CANCELED to Intent().putExtra("path", "/cancel.mkv"),
            Activity.RESULT_OK to null, Activity.RESULT_OK to Intent(),
            Activity.RESULT_OK to Intent().putExtra("path", "  "),
            Activity.RESULT_OK to Intent().putExtra("path", "/a\u0000b.mkv"))
        HomeLaunchFixture.Entry.values().forEach { entry ->
            cases.forEach { (code, data) ->
                HomeLaunchFixture().use { home ->
                    home.openPicker(entry)
                    assertNull("无效结果不能播放：$entry/$code/$data", home.deliverResult(code, data))
                }
            }
        }
    }

    @Test fun directPicker_hasFileFragmentAndReturnsFileAndDirectoryPaths() {
        for (directory in listOf(false, true)) {
            val file = if (directory) files.newFolder("目录选择") else files.newFile("文件选择.mkv")
            val intent = Intent().putExtra("skip", FilePickerActivity.FILE_PICKER)
            val controller = Robolectric.buildActivity(FilePickerActivity::class.java, intent).create().start()
            try {
                val picker = controller.get()
                picker.supportFragmentManager.executePendingTransactions()
                val fragments = picker.supportFragmentManager.fragments
                assertFalse(fragments.any { it is FilePickerActivity.ChoiceFragment })
                assertTrue(fragments.any { it.javaClass.simpleName == "MPVFilePickerFragment" })
                if (directory) picker.onDirPicked(file) else picker.onFilePicked(file)
                assertEquals(Activity.RESULT_OK, shadowOf(picker).resultCode)
                assertEquals(file.absolutePath, shadowOf(picker).resultIntent.getStringExtra("path"))
            } finally { controller.stop().destroy() }
        }
    }

    @Test fun missingSmbRoot_doesNotPlay_andDirectoryStillBrowses() {
        HomeLaunchFixture().use { home ->
            assertNull(home.quick(QuickAccessEntity(rootId = null, path = "/B.mkv", displayName = "无根", type = "smb_video")))
            val browse = home.quick(QuickAccessEntity(rootId = 7, path = "/目录", displayName = "目录", type = "smb_dir"))!!
            assertEquals(FileBrowserActivity::class.java.name, browse.component?.className)
            assertEquals(7L, browse.getLongExtra(FileBrowserActivity.EXTRA_ROOT_ID, -1))
            assertEquals("/目录", browse.getStringExtra(FileBrowserActivity.EXTRA_INITIAL_PATH))
        }
    }

    @Test fun invalidAndCredentialRecent_showDialogWithoutLaunching() {
        for (uri in listOf("https://example.invalid/B.mkv", "nassmb://user:secret@7/B.mkv")) {
            HomeLaunchFixture().use { home ->
                assertNull(home.recent(uri))
                val dialog = ShadowDialog.getLatestDialog()
                assertNotNull("非法历史必须提示", dialog)
                assertTrue(dialog.isShowing)
                dialog.dismiss()
            }
        }
    }
}

/** 保留真实Activity、Fragment、Adapter监听器及ActivityResult分发；只注入列表显示数据。 */
internal class HomeLaunchFixture : AutoCloseable {
    enum class Entry { HOME_BUTTON, DRAWER }
    private val controller = Robolectric.buildActivity(HomeActivity::class.java).create().start()
    val activity = controller.get()
    private val platform = shadowOf(activity)
    private var pendingPicker: Intent? = null

    init { activity.supportFragmentManager.executePendingTransactions() }

    fun openPicker(entry: Entry): Intent {
        if (entry == Entry.HOME_BUTTON) {
            activity.findViewById<View>(R.id.btnBrowseLocal).performClick()
        } else {
            val list = activity.findViewById<RecyclerView>(R.id.drawer_list)
            val adapter = list.adapter as DrawerAdapter
            adapter.submit(listOf(DrawerEntry(DrawerItemType.LOCAL, "本地")))
            val holder = adapter.onCreateViewHolder(list, 0)
            adapter.onBindViewHolder(holder, 0)
            holder.itemView.performClick()
        }
        val picker = platform.nextStartedActivityForResult.intent
        // Robolectric独立保存普通启动与结果型启动队列；消费同一次选择器启动，后续只观察新播放Intent。
        assertEquals("消费原选择器启动，不把它误当结果回调的新播放", picker.component, platform.nextStartedActivity?.component)
        return picker.also { pendingPicker = it }
    }

    fun deliverResult(code: Int, data: Intent?): Intent? {
        platform.receiveResult(checkNotNull(pendingPicker), code, data)
        return platform.nextStartedActivity
    }

    fun quick(item: QuickAccessEntity): Intent? {
        val list = activity.findViewById<RecyclerView>(R.id.quickAccessList)
        val adapter = list.adapter as QuickAccessAdapter
        adapter.submit(listOf(item))
        val holder = adapter.onCreateViewHolder(list, 0)
        adapter.onBindViewHolder(holder, 0)
        holder.itemView.performClick()
        return platform.nextStartedActivity
    }

    fun recent(uri: String): Intent? {
        val list = activity.findViewById<RecyclerView>(R.id.recentList)
        val adapter = list.adapter as RecentAdapter
        adapter.submit(listOf(RecentEntity(uri = uri, title = "B", lastPlayed = 1)))
        val holder = adapter.onCreateViewHolder(list, 0)
        adapter.onBindViewHolder(holder, 0)
        holder.itemView.performClick()
        return platform.nextStartedActivity
    }

    override fun close() {
        ShadowDialog.getLatestDialog()?.dismiss()
        controller.stop().destroy()
    }
}
