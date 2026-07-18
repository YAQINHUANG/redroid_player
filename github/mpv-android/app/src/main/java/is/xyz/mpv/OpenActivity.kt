package `is`.xyz.mpv

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.settings.PathRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 屏㉛ Open URL / 快捷入口；拒绝嵌入凭证 */
class OpenActivity : AppCompatActivity() {

    private lateinit var urlEdit: EditText
    private lateinit var chipHost: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_open)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setTitle(R.string.open_activity_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        urlEdit = findViewById(R.id.urlEdit)
        chipHost = findViewById(R.id.chipHost)
        findViewById<Button>(R.id.openBtn).setOnClickListener { openTypedUrl() }

        lifecycleScope.launch {
            val recent = withContext(Dispatchers.IO) {
                ManualRecentDao(this@OpenActivity).getRecent(5)
            }
            val roots = withContext(Dispatchers.IO) {
                ManualSmbRootDao(this@OpenActivity).getAll()
            }
            chipHost.removeAllViews()
            recent.forEach { item ->
                addChip(item.title.ifBlank { PathRedactor.redact(item.uri) }) {
                    playUri(item.uri)
                }
            }
            roots.forEach { root ->
                addChip(root.displayName) {
                    startActivity(Intent(this@OpenActivity, FileBrowserActivity::class.java).apply {
                        putExtra(FileBrowserActivity.EXTRA_ROOT_ID, root.id)
                    })
                }
            }
        }
    }

    private fun addChip(label: String, onClick: () -> Unit) {
        val btn = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 12, 8) }
        chipHost.addView(btn, lp)
    }

    private fun openTypedUrl() {
        val raw = urlEdit.text.toString().trim()
        if (raw.isEmpty()) return
        if (PathRedactor.containsCredentials(raw)) {
            Toast.makeText(this, R.string.open_url_credentials_rejected, Toast.LENGTH_LONG).show()
            return
        }
        playUri(raw)
    }

    private fun playUri(uri: String) {
        if (PathRedactor.containsCredentials(uri)) {
            Toast.makeText(this, R.string.open_url_credentials_rejected, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setClass(this@OpenActivity, MPVActivity::class.java)
        }
        startActivity(intent)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
