package `is`.xyz.mpv.player

import android.content.Context
import android.content.Intent
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.smb.SmbPathPolicy

data class BrowserReturnTarget(
    val rootId: Long,
    val parentPath: String,
)

object BrowserReturnPolicy {

    fun from(intent: Intent): BrowserReturnTarget? {
        if (!intent.getBooleanExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, false)) return null
        val rootId = intent.getLongExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, -1L)
        if (rootId <= 0L) return null
        val parentPath = SmbPathPolicy.normalizeSubpath(
            intent.getStringExtra(MPVActivity.EXTRA_RETURN_PARENT_PATH).orEmpty(),
        ) ?: return null
        return BrowserReturnTarget(rootId, parentPath)
    }

    fun intent(context: Context, target: BrowserReturnTarget): Intent =
        Intent(context, FileBrowserActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(FileBrowserActivity.EXTRA_ROOT_ID, target.rootId)
            putExtra(FileBrowserActivity.EXTRA_INITIAL_PATH, target.parentPath)
        }
}
