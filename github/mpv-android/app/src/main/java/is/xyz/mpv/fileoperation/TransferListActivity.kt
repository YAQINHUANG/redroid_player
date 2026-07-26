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
 * - 周期刷新（1s）仅在有活跃任务时执行，用于更新 speed/ETA
 * - 空列表或全部终态时停止周期刷新，避免 RecyclerView 永不 idle
 * 冲突挂起 → 弹出 [ConflictDialogFragment] 由用户决策。
 * 通知栏点击亦跳转本页。
 */
class TransferListActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: TransferListAdapter
    private lateinit var emptyState: View

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            // M-2 性能修复：仅在有活跃任务时周期刷新（speed/ETA 更新）。
            // 状态变化（RUNNING→COMPLETED 等）由 managerListener 触发即时刷新，无需周期调度。
            // 空列表或全部终态时停止刷新，避免 RecyclerView 永不 idle（导致 uiautomator dump 失败）。
            refresh(onlyIfActive = true)
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    private val managerListener = object : FileOperationManager.ManagerListener {
        override fun onTaskUpdated(task: FileOperationTask) {
            runOnUiThread { refresh() }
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
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        FileOperationService.getManager(this).removeListener(managerListener)
        super.onPause()
    }

    private fun refresh(onlyIfActive: Boolean = false) {
        val tasks = FileOperationService.getManager(this).snapshot()
        // 周期刷新模式：仅当存在活跃任务时刷新 UI（speed/ETA 更新）
        // 即时刷新模式（onlyIfActive=false，由 listener 触发）：始终刷新
        if (onlyIfActive && tasks.none { it.state in ACTIVE_STATES }) return
        adapter.submit(tasks)
        if (tasks.isEmpty()) {
            recycler.visibility = View.GONE
            emptyState.visibility = View.VISIBLE
        } else {
            recycler.visibility = View.VISIBLE
            emptyState.visibility = View.GONE
        }
    }

    private fun showConflictDialog(task: FileOperationTask, srcPath: String, dstPath: String) {
        ConflictDialogFragment.newInstance(task.id, task.dstRootId, srcPath, dstPath)
            .show(supportFragmentManager, "conflict")
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 1000L
        private val ACTIVE_STATES = setOf(
            TaskState.RUNNING, TaskState.AWAITING_CONFLICT, TaskState.QUEUED
        )

        fun intent(context: Context): Intent = Intent(context, TransferListActivity::class.java)
    }
}
