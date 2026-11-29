package `is`.xyz.mpv.home

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.data.dao.ManualRecycleBinDao
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.player.PlaybackFailureNotice
import `is`.xyz.mpv.preferences.PreferenceActivity
import `is`.xyz.mpv.trash.RecycleBinActivity
import `is`.xyz.mpv.FilePickerActivity
import `is`.xyz.mpv.settings.SmbRootManageActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 屏①+屏② 容器：DrawerLayout 侧栏抽屉 + HomeFragment 文件首页
// 侧栏条目：主页/NAS管理/回收站(角标)/NAS多根/快速访问/设置
class HomeActivity : AppCompatActivity() {

    private lateinit var playbackFailures: PlaybackFailureNotice.Inbox
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var drawerList: RecyclerView
    private lateinit var drawerAdapter: DrawerAdapter
    private lateinit var drawerToggle: ActionBarDrawerToggle

    // DEF-01：与 HomeFragment 相同的本地 picked 接回播放。
    private val localPickLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val path = result.data?.getStringExtra("path")
            if (!path.isNullOrBlank() && !path.contains('\u0000')) {
                val intent = android.content.Intent(
                    android.content.Intent.ACTION_VIEW, android.net.Uri.fromFile(java.io.File(path))).apply {
                    setClass(this@HomeActivity, `is`.xyz.mpv.MPVActivity::class.java)
                    putExtra(`is`.xyz.mpv.MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
                }
                launchPlayback(intent)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playbackFailures = PlaybackFailureNotice.Inbox(savedInstanceState)
        setContentView(R.layout.activity_home)

        drawerLayout = findViewById(R.id.drawer_layout)
        drawerList = findViewById(R.id.drawer_list)
        drawerAdapter = DrawerAdapter { entry -> onDrawerEntryClick(entry) }
        drawerList.layoutManager = LinearLayoutManager(this)
        drawerList.adapter = drawerAdapter

        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setHomeButtonEnabled(true)
            setTitle(R.string.home_title)
        }

        drawerToggle = ActionBarDrawerToggle(
            this, drawerLayout, toolbar,
            R.string.drawer_open, R.string.drawer_close
        )
        drawerLayout.addDrawerListener(drawerToggle)
        drawerToggle.syncState()

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.home_container, HomeFragment())
                .commit()
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        drawerToggle.syncState()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    internal fun launchPlayback(intent: Intent) {
        startActivity(playbackFailures.tag(intent))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        playbackFailures.save(outState)
    }

    override fun onResume() {
        super.onResume()
        playbackFailures.resume {
            Toast.makeText(this, it.messageRes, Toast.LENGTH_SHORT).show()
        }
        loadDrawerEntries()
    }

    override fun onPause() {
        playbackFailures.pause()
        super.onPause()
    }

    private fun loadDrawerEntries() {
        lifecycleScope.launch {
            val entries = mutableListOf<DrawerEntry>()
            entries.add(DrawerEntry(DrawerItemType.HOME, getString(R.string.drawer_home), R.drawable.ic_home_24dp))
            entries.add(DrawerEntry(DrawerItemType.LOCAL, getString(R.string.drawer_local), R.drawable.ic_folder_white_48dp))

            val recycleDao = ManualRecycleBinDao(this@HomeActivity)
            val trashCount = withContext(Dispatchers.IO) { recycleDao.getAll().size }
            entries.add(DrawerEntry(DrawerItemType.RECYCLE_BIN, getString(R.string.drawer_recycle_bin), R.drawable.ic_delete_24dp, badgeCount = trashCount))

            // 添加 NAS 配置入口，位于回收站与 NAS 多根之间
            entries.add(DrawerEntry(DrawerItemType.ADD_NAS, getString(R.string.drawer_add_nas), R.drawable.ic_link_48dp))

            val rootDao = ManualSmbRootDao(this@HomeActivity)
            val roots = withContext(Dispatchers.IO) { rootDao.getAll() }
            roots.forEach { root ->
                entries.add(DrawerEntry(DrawerItemType.SMB_ROOT, root.displayName, R.drawable.ic_folder_white_48dp, rootId = root.id))
            }

            entries.add(DrawerEntry(DrawerItemType.QUICK_ACCESS, getString(R.string.drawer_quick_access), R.drawable.ic_star_24dp))
            entries.add(DrawerEntry(DrawerItemType.SETTINGS, getString(R.string.drawer_settings), R.drawable.ic_settings_black_24dp))
            drawerAdapter.submit(entries)
        }
    }

    private fun onDrawerEntryClick(entry: DrawerEntry) {
        drawerLayout.closeDrawer(GravityCompat.START)
        when (entry.type) {
            DrawerItemType.HOME -> {
                // 已在首页
            }
            DrawerItemType.LOCAL -> {
                localPickLauncher.launch(Intent(this, FilePickerActivity::class.java).apply {
                    putExtra("skip", FilePickerActivity.FILE_PICKER)
                })
            }
            DrawerItemType.RECYCLE_BIN -> {
                startActivity(Intent(this, RecycleBinActivity::class.java))
            }
            DrawerItemType.ADD_NAS -> {
                startActivity(Intent(this, SmbRootManageActivity::class.java))
            }
            DrawerItemType.SMB_ROOT -> {
                val rootId = entry.rootId ?: return
                val intent = Intent(this, FileBrowserActivity::class.java).apply {
                    putExtra(FileBrowserActivity.EXTRA_ROOT_ID, rootId)
                }
                startActivity(intent)
            }
            DrawerItemType.QUICK_ACCESS -> {
                startActivity(Intent(this, QuickAccessManageActivity::class.java))
            }
            DrawerItemType.SETTINGS -> {
                startActivity(Intent(this, PreferenceActivity::class.java))
            }
        }
    }
}
