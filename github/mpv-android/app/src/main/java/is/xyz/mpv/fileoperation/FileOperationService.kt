package `is`.xyz.mpv.fileoperation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.fileoperation.TransferListActivity
import `is`.xyz.mpv.smb.SmbRepository

/**
 * 文件操作前台服务（V1.5）。
 *
 * 职责：
 * - 持有单例 [FileOperationManager]（跨 Activity 共享）。
 * - 前台 dataSync 保活；通知栏进度（500ms 节流，H-1）。
 * - onCreate 检查残留 AWAITING_CONFLICT 任务标记 FAILED（L-5）。
 * - 队列空（无 RUNNING/AWAITING_CONFLICT 任务）时 stopSelf。
 *
 * 使用方式：
 * ```
 * FileOperationService.start(context)              // 启动前台服务
 * FileOperationService.getManager(context).submit(task)  // 提交任务（suspend）
 * ```
 */
class FileOperationService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // L-5: 残留 AWAITING_CONFLICT 任务标记 FAILED（服务被杀重启后无法恢复对话框）
        val mgr = getManager(this)
        for (task in mgr.snapshot()) {
            if (task.state == TaskState.AWAITING_CONFLICT) {
                task.markFailed("RESIDUAL_CONFLICT")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 启动前台服务（dataSync 类型，Android 14+ 必须指定）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                buildNotification(getString(R.string.file_op_notif_preparing), 0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, buildNotification(getString(R.string.file_op_notif_preparing), 0))
        }
        handler.removeCallbacks(notifyRunnable)
        handler.post(notifyRunnable)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(notifyRunnable)
        super.onDestroy()
    }

    // ---------- 通知 ----------

    private val handler = Handler(Looper.getMainLooper())
    private val notifyRunnable = object : Runnable {
        override fun run() {
            updateNotification()
            handler.postDelayed(this, NOTIFY_INTERVAL_MS)
        }
    }

    private fun updateNotification() {
        val mgr = managerInstance
        if (mgr == null) {
            handler.removeCallbacks(notifyRunnable)
            stopSelf()
            return
        }
        val tasks = mgr.snapshot()
        val active = tasks.filter {
            it.state == TaskState.QUEUED ||
                it.state == TaskState.RUNNING ||
                it.state == TaskState.AWAITING_CONFLICT
        }
        if (active.isEmpty()) {
            handler.removeCallbacks(notifyRunnable)
            stopSelf()
            return
        }
        val task = active.first()
        val percent = task.percent
        val fileName = task.srcPath.substringAfterLast('/')
        val text = getString(R.string.file_op_notif_progress, fileName, percent)
        val notif = buildNotification(text, percent)
        NotificationManagerCompat.from(this).notify(NOTIF_ID, notif)
    }

    private fun buildNotification(text: String, percent: Int): Notification {
        val contentIntent = Intent(this, TransferListActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, contentIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setContentTitle(getString(R.string.file_op_notif_channel))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, percent, percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIF_CHANNEL_ID,
                getString(R.string.file_op_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.file_op_notif_channel)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    // ---------- 单例 Manager ----------

    companion object {
        private const val NOTIF_ID = 1001
        private const val NOTIF_CHANNEL_ID = "file_transfer"
        private const val NOTIFY_INTERVAL_MS = 500L

        @Volatile
        private var managerInstance: FileOperationManager? = null

        /**
         * 启动前台服务（从前台 Activity 调用，M-5）。
         * 调用后可通过 [getManager] 提交任务。
         */
        fun start(context: Context) {
            val intent = Intent(context, FileOperationService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        /**
         * 获取单例 [FileOperationManager]（首次调用时以 [SmbRepository] 构造）。
         * Activity/Fragment 通过此方法提交任务、查询状态、解决冲突、取消。
         */
        fun getManager(context: Context): FileOperationManager {
            return managerInstance ?: synchronized(this) {
                managerInstance ?: run {
                    val repo = SmbRepository(ManualSmbRootDao(context.applicationContext), KeystoreCrypto)
                    FileOperationManager(repo).also { managerInstance = it }
                }
            }
        }
    }
}
