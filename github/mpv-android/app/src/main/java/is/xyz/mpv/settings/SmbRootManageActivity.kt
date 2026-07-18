package `is`.xyz.mpv.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import `is`.xyz.mpv.R
import `is`.xyz.mpv.SmbConfigActivity
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.SmbRootEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 屏㉘ SMB 根管理：编辑 / 删除 / 重排 */
class SmbRootManageActivity : AppCompatActivity() {

    private lateinit var list: RecyclerView
    private lateinit var adapter: Adapter
    private val dao by lazy { ManualSmbRootDao(this) }
    private var roots: MutableList<SmbRootEntity> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_smb_root_manage)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setTitle(R.string.smb_roots_manage_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        list = findViewById(R.id.rootList)
        adapter = Adapter(
            onEdit = { root ->
                startActivity(Intent(this, SmbConfigActivity::class.java).apply {
                    putExtra(SmbConfigActivity.EXTRA_ROOT_ID, root.id)
                })
            },
            onDelete = { root -> confirmDelete(root) },
            onMove = { index, dir -> moveRoot(index, dir) }
        )
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fabAdd).setOnClickListener {
            startActivity(Intent(this, SmbConfigActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        lifecycleScope.launch {
            roots = withContext(Dispatchers.IO) { dao.getAll().toMutableList() }
            adapter.submit(roots)
        }
    }

    private fun confirmDelete(root: SmbRootEntity) {
        AlertDialog.Builder(this)
            .setMessage(R.string.smb_root_delete_confirm)
            .setPositiveButton(R.string.dialog_ok) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { dao.delete(root) }
                    reload()
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun moveRoot(index: Int, dir: Int) {
        val ids = roots.map { it.id }.toMutableList()
        if (!SmbRootOrder.move(ids, index, dir)) return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                ids.forEachIndexed { order, id ->
                    val r = dao.getById(id) ?: return@forEachIndexed
                    dao.update(r.copy(sortOrder = order))
                }
            }
            reload()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private class Adapter(
        private val onEdit: (SmbRootEntity) -> Unit,
        private val onDelete: (SmbRootEntity) -> Unit,
        private val onMove: (Int, Int) -> Unit
    ) : RecyclerView.Adapter<Adapter.VH>() {
        private var items: List<SmbRootEntity> = emptyList()

        fun submit(list: List<SmbRootEntity>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_smb_root, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(items[position], position, items.size)
        }

        override fun getItemCount() = items.size

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            private val title: TextView = view.findViewById(R.id.rootTitle)
            private val subtitle: TextView = view.findViewById(R.id.rootSubtitle)
            private val btnEdit: ImageButton = view.findViewById(R.id.btnEdit)
            private val btnDelete: ImageButton = view.findViewById(R.id.btnDelete)
            private val btnUp: ImageButton = view.findViewById(R.id.btnUp)
            private val btnDown: ImageButton = view.findViewById(R.id.btnDown)

            fun bind(root: SmbRootEntity, position: Int, size: Int) {
                title.text = root.displayName
                // 不展示 encryptedPass / 密码
                subtitle.text = "${root.host}:${root.port}/${root.share}"
                btnEdit.setOnClickListener { onEdit(root) }
                btnDelete.setOnClickListener { onDelete(root) }
                btnUp.isEnabled = position > 0
                btnDown.isEnabled = position < size - 1
                btnUp.setOnClickListener { onMove(position, -1) }
                btnDown.setOnClickListener { onMove(position, 1) }
            }
        }
    }
}
