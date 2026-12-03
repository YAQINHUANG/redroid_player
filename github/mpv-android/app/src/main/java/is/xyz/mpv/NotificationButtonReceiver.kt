package `is`.xyz.mpv

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.PendingIntentCompat

class NotificationButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        if (!action.startsWith("$PREFIX.")) return
        Log.v(TAG, "NotificationButtonReceiver: $action")
        MPVActivity.dispatchPlaybackNotification(action.removePrefix("$PREFIX."))
    }

    companion object {
        fun createIntent(context: Context, action: String): PendingIntent {
            val intent = Intent("$PREFIX.$action")
            // turn into explicit intent
            intent.component = ComponentName(context, NotificationButtonReceiver::class.java)
            return PendingIntentCompat.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT, false)!!
        }

        private const val TAG = "mpv"
        private const val PREFIX = "is.xyz.mpv"
    }
}
