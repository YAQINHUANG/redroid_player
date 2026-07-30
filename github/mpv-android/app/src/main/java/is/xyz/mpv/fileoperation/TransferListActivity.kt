package `is`.xyz.mpv.fileoperation

import `is`.xyz.mpv.R
import `is`.xyz.mpv.fileoperation.ConflictDialogFragment
import `is`.xyz.mpv.fileoperation.FileOperationManager
import `is`.xyz.mpv.fileoperation.FileOperationTask
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * 传输列表 Activity（屏㉕）。
 *
 * 展示所有文件操作任务（复制/移动），支持取消活跃任务。
 * 刷新策略（M-2 性能优化）：
 * - 状态变更（RUNNING→COMPLETED 等）由 [managerListener] 触发即时刷新
 * - 周期刷新（2s）仅在有活跃任务时执行，用于更新 speed/ETA
 * - 空列表或全部终态时停止周期刷新，避免 RecyclerView 永不 idle
 * 冲突挂起 → 弹出 [ConflictDialogFragment] 由用户决策。
 * 通知栏点击亦跳转本页。
 */
class TransferListActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: TransferListAdapter
    private lateinit var emptyState: View

    private val handler = Handler(Looper.getMainLooper())
    private val refreshGate = TransferRefreshGate(TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS)
    private var refreshLoopScheduled = false
    private val refreshRunnable = object : Runnable {
        override fun run() {
            // 仅在有活跃任务时周期刷新 speed/ETA；门控会合并 Native 轮询导致的重复刷新。
            if (refresh(onlyIfActive = true)) {
                handler.postDelayed(this, TransferRefreshPolicy.VALUE_REFRESH_INTERVAL_MS)
            } else {
                refreshLoopScheduled = false
            }
        }
    }

    private val managerListener = object : FileOperationManager.ManagerListener {
        override fun onTaskUpdated(task: FileOperationTask) {
            runOnUiThread {
                refresh()
                if (task.state in ACTIVE_STATES) ensureRefreshLoop()
            }
        }

        override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) {
            runOnUiThread { showConflictDialog(task, srcPath, dstPath) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transfer_list)

        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        recycler = findViewById(R.id.transferList)
        emptyState = findViewById(R.id.emptyState)
        adapter = TransferListAdapter(
            stringResolver = { getString(it) },
            onCancel = { id -> FileOperationService.getManager(this).cancel(id) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onResume() {
        super.onResume()
        FileOperationService.getManager(this).addListener(managerListener)
        refresh()
        ensureRefreshLoop()
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        refreshLoopScheduled = false
        FileOperationService.getManager(this).removeListener(managerListener)
        super.onPause()
    }

    private fun ensureRefreshLoop() {
        if (refreshLoopScheduled) return
        refreshLoopScheduled = true
        handler.post(refreshRunnable)
    }

    private fun refresh(onlyIfActive: Boolean = false): Boolean {
        val tasks = FileOperationService.getManager(this).snapshot()
        val hasActive = tasks.any { it.state in ACTIVE_STATES }
        // 周期刷新模式：仅当存在活跃任务时刷新 UI（speed/ETA 更新）。
        if (onlyIfActive && !hasActive) return false
        val signature = tasks.map {
            TransferRefreshSignature(it.id, it.state, it.error, it.residualPaths)
        }
        if (!refreshGate.shouldRefresh(signature, SystemClock.elapsedRealtime())) return hasActive
        adapter.submit(tasks)
        if (tasks.isEmpty()) {
            recycler.visibility = View.GONE
            emptyState.visibility = View.VISIBLE
        } else {
            recycler.visibility = View.VISIBLE
            emptyState.visibility = View.GONE
        }
        return hasActive
    }

    private fun showConflictDialog(task: FileOperationTask, srcPath: String, dstPath: String) {
        ConflictDialogFragment.newInstance(task.id, task.dstRootId, srcPath, dstPath)
            .show(supportFragmentManager, "conflict")
    }

    companion object {
        private val ACTIVE_STATES = setOf(
            TaskState.RUNNING, TaskState.AWAITING_CONFLICT, TaskState.QUEUED
        )

        fun intent(context: Context): Intent = Intent(context, TransferListActivity::class.java)
    }
}
