package `is`.xyz.mpv.browser

import android.os.Bundle
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import `is`.xyz.mpv.R

// 文件浏览器宿主 Activity
// 支持通过 EXTRA_ROOT_ID + EXTRA_INITIAL_PATH 直接定位到指定 SMB 目录
class FileBrowserActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    private fun handleBrowserBack(): Boolean {
        val fragment = supportFragmentManager.findFragmentById(R.id.browserContainer)
            as? FileBrowserFragment
        return fragment?.handleBackPressed() == true
    }

    companion object {
        const val EXTRA_ROOT_ID = "extra_root_id"
        const val EXTRA_INITIAL_PATH = "extra_initial_path"
    }
}
