package `is`.xyz.mpv.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbUriBuilder

object BrowserPlaybackIntentFactory {

    fun create(
        context: Context,
        rootId: Long,
        parentPath: String,
        plan: BrowserPlaybackPlan,
    ): Intent {
        require(plan.entries.isNotEmpty())
        require(plan.startIndex in plan.entries.indices)

        val uris = plan.entries.map { entry ->
            SmbUriBuilder.build(rootId, joinPath(parentPath, entry))
        }
        val uriObjects = uris.map(Uri::parse)
        return Intent(context, MPVActivity::class.java).apply {
            if (uris.size == 1) {
                action = Intent.ACTION_VIEW
                data = uriObjects.single()
            } else {
                action = Intent.ACTION_SEND_MULTIPLE
                type = "video/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uriObjects))
            }
            putExtra(MPVActivity.EXTRA_PLAYLIST_START_INDEX, plan.startIndex)
            putExtra(MPVActivity.EXTRA_PLAYLIST_START_URI, uris[plan.startIndex])
            putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
            putExtra(MPVActivity.EXTRA_RETURN_TO_BROWSER, true)
            putExtra(MPVActivity.EXTRA_RETURN_ROOT_ID, rootId)
            putExtra(MPVActivity.EXTRA_RETURN_PARENT_PATH, parentPath)
        }
    }

    private fun joinPath(parentPath: String, entry: SmbEntry): String {
        val parent = parentPath.trim('/')
        return if (parent.isEmpty()) entry.name else "$parent/${entry.name}"
    }
}
