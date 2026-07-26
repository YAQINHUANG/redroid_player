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
 * 每 1 秒刷新一次快照；并注册 [FileOperationManager.ManagerListener]：
 * - 状态变更 → 立即刷新
 * - 冲突挂起 → 弹出 [ConflictDialogFragment] 由用户决策
 * 通知栏点击亦跳转本页。
 */
class TransferListActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: TransferListAdapter
    private lateinit var emptyState: View

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            refresh()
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

    private fun refresh() {
        val tasks = FileOperationService.getManager(this).snapshot()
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

        fun intent(context: Context): Intent = Intent(context, TransferListActivity::class.java)
    }
}
