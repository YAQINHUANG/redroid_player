package `is`.xyz.mpv.browser

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import `is`.xyz.mpv.R
import `is`.xyz.mpv.player.PlaybackFailureNotice
import `is`.xyz.mpv.smb.SmbPathPolicy

// 文件浏览器宿主 Activity
// 支持通过 EXTRA_ROOT_ID + EXTRA_INITIAL_PATH 直接定位到指定 SMB 目录
class FileBrowserActivity : AppCompatActivity() {

    private lateinit var playbackFailures: PlaybackFailureNotice.Inbox
    private var pendingLocation: Pair<Long, String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        playbackFailures = PlaybackFailureNotice.Inbox(savedInstanceState, intent)
        setContentView(R.layout.activity_file_browser)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback(this) {
            if (!handleBrowserBack()) finish()
        }
        if (savedInstanceState == null) {
            val fragment = FileBrowserFragment().apply {
                arguments = Bundle().apply {
                    val rootId = intent.getLongExtra(EXTRA_ROOT_ID, -1L)
                    val path = intent.getStringExtra(EXTRA_INITIAL_PATH)
                    if (rootId > 0 && path != null) {
                        putLong(EXTRA_ROOT_ID, rootId)
                        putString(EXTRA_INITIAL_PATH, path)
                    }
                }
            }
            supportFragmentManager.beginTransaction()
                .replace(R.id.browserContainer, fragment)
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        if (!handleBrowserBack()) finish()
        return true
    }

    internal fun tagPlaybackLaunch(intent: Intent): Intent = playbackFailures.tag(intent)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        playbackFailures.save(outState)
    }

    override fun onResume() {
        super.onResume()
        playbackFailures.resume { Toast.makeText(this, it.messageRes, Toast.LENGTH_SHORT).show() }
    }

    override fun onPause() {
        playbackFailures.pause()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent == null) return
        setIntent(intent)
        pendingLocation = locationFrom(intent)
        deliverPendingLocation()
    }

    override fun onPostResume() {
        super.onPostResume()
        deliverPendingLocation()
    }

    private fun handleBrowserBack(): Boolean {
        val fragment = supportFragmentManager.findFragmentById(R.id.browserContainer)
            as? FileBrowserFragment
        return fragment?.handleBackPressed() == true
    }

    private fun deliverPendingLocation() {
        val location = pendingLocation ?: return
        val fragment = supportFragmentManager.findFragmentById(R.id.browserContainer)
            as? FileBrowserFragment ?: return
        pendingLocation = null
        fragment.navigateTo(location.first, location.second)
    }

    private fun locationFrom(source: Intent): Pair<Long, String>? {
        val rootId = source.getLongExtra(EXTRA_ROOT_ID, -1L)
        if (rootId <= 0L) return null
        val path = SmbPathPolicy.normalizeSubpath(
            source.getStringExtra(EXTRA_INITIAL_PATH).orEmpty(),
        ) ?: return null
        return rootId to path
    }

    companion object {
        const val EXTRA_ROOT_ID = "extra_root_id"
        const val EXTRA_INITIAL_PATH = "extra_initial_path"
    }
}
