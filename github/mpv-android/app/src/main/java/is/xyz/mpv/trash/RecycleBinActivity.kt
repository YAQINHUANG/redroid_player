package `is`.xyz.mpv.trash

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualRecycleBinDao
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.RecycleBinEntity
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 回收站 UI：列出回收站项，支持恢复/彻底删除/清空
// 仅 trashVerified=true 的根才有回收站入口（由调用方保证）
class RecycleBinActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: TrashAdapter
    private val items = mutableListOf<RecycleBinEntity>()

    private val rootId by lazy { intent.getLongExtra(EXTRA_ROOT_ID, -1L) }
    private val dao by lazy { ManualRecycleBinDao(this) }
    private val repo by lazy {
        SmbRepository(ManualSmbRootDao(this), KeystoreCrypto)
    }
    private val mgr by lazy { RecycleBinManager(repo) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recycle_bin)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setTitle(R.string.trash_title)

        recycler = findViewById(R.id.recycleList)
        adapter = TrashAdapter(
            onRestore = { pos -> restoreItem(pos) },
            onPurge = { pos -> purgeItem(pos) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<Button>(R.id.btnEmptyAll).setOnClickListener { emptyAll() }
        loadItems()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadItems() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                if (rootId == -1L) dao.getAll() else dao.getByRoot(rootId)
            }
            items.clear()
            items.addAll(list)
            adapter.submit(items)
        }
    }

    private fun restoreItem(position: Int) {
        val item = items[position]
        lifecycleScope.launch {
            val code = withContext(Dispatchers.IO) {
                mgr.restore(item.rootId, item.trashPath, item.origPath)
            }
            if (code == SmbErrorCode.OK) {
                withContext(Dispatchers.IO) { dao.delete(item) }
                toast(R.string.trash_restored)
                loadItems()
            } else if (code == SmbErrorCode.FILE_IN_USE) {
                toast(R.string.browser_delete_in_use)
            } else {
                toast("${getString(R.string.browser_op_failed)} ($code)")
            }
        }
    }

    private fun purgeItem(position: Int) {
        val item = items[position]
        AlertDialog.Builder(this)
            .setTitle(R.string.trash_purge)
            .setMessage("${getString(R.string.trash_purge_confirm, item.origPath)}")
            .setPositiveButton(R.string.trash_purge) { _, _ ->
                lifecycleScope.launch {
                    val code = withContext(Dispatchers.IO) {
                        mgr.purge(item.rootId, item.trashPath)
                    }
                    if (code == SmbErrorCode.OK) {
                        withContext(Dispatchers.IO) { dao.delete(item) }
                        toast(R.string.browser_op_success)
                        loadItems()
                    } else {
                        toast("${getString(R.string.browser_op_failed)} ($code)")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun emptyAll() {
        if (items.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.trash_empty_all)
            .setMessage(getString(R.string.trash_empty_confirm))
            .setPositiveButton(R.string.trash_empty_all) { _, _ ->
                lifecycleScope.launch {
                    var ok = 0
                    for (item in items.toList()) {
                        val code = withContext(Dispatchers.IO) {
                            mgr.purge(item.rootId, item.trashPath)
                        }
                        if (code == SmbErrorCode.OK) {
                            withContext(Dispatchers.IO) { dao.delete(item) }
                            ok++
                        }
                    }
                    toast(getString(R.string.trash_empty_result, ok, items.size - ok))
                    loadItems()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    private class TrashAdapter(
        private val onRestore: (Int) -> Unit,
        private val onPurge: (Int) -> Unit
    ) : RecyclerView.Adapter<TrashAdapter.VH>() {

        private val data = mutableListOf<RecycleBinEntity>()

        fun submit(list: List<RecycleBinEntity>) {
            data.clear()
            data.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_recycle_bin, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = data[position]
            holder.name.text = item.origPath
            holder.btnRestore.setOnClickListener { onRestore(position) }
            holder.btnPurge.setOnClickListener { onPurge(position) }
        }

        override fun getItemCount(): Int = data.size

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.itemName)
            val btnRestore: Button = v.findViewById(R.id.btnRestore)
            val btnPurge: Button = v.findViewById(R.id.btnPurge)
        }
    }

    companion object {
        const val EXTRA_ROOT_ID = "extra_root_id"
    }
}
