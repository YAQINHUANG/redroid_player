package `is`.xyz.mpv.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.dao.ManualQuickAccessDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 快速访问管理页：取消固定 / 重排序（上移/下移）
class QuickAccessManageActivity : AppCompatActivity() {

    private lateinit var recycler: RecyclerView
    private lateinit var adapter: ManageAdapter
    private val dao by lazy { ManualQuickAccessDao(this) }
    private val items = mutableListOf<QuickAccessEntity>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quick_access_manage)
        val toolbar: Toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setTitle(R.string.quick_access_manage_title)

        recycler = findViewById(R.id.manageList)
        adapter = ManageAdapter(
            onMoveUp = { pos -> moveItem(pos, pos - 1) },
            onMoveDown = { pos -> moveItem(pos, pos + 1) },
            onRemove = { pos -> removeItem(pos) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        loadItems()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadItems() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { dao.getAll() }
            items.clear()
            items.addAll(list)
            adapter.submit(items)
        }
    }

    private fun moveItem(from: Int, to: Int) {
        if (to < 0 || to >= items.size) return
        lifecycleScope.launch {
            val a = items[from]
            val b = items[to]
            // 交换 sortOrder
            val updatedA = a.copy(sortOrder = b.sortOrder)
            val updatedB = b.copy(sortOrder = a.sortOrder)
            withContext(Dispatchers.IO) {
                dao.update(updatedA)
                dao.update(updatedB)
            }
            loadItems()
        }
    }

    private fun removeItem(position: Int) {
        lifecycleScope.launch {
            val item = items[position]
            withContext(Dispatchers.IO) { dao.delete(item) }
            loadItems()
        }
    }

    private class ManageAdapter(
        private val onMoveUp: (Int) -> Unit,
        private val onMoveDown: (Int) -> Unit,
        private val onRemove: (Int) -> Unit
    ) : RecyclerView.Adapter<ManageAdapter.VH>() {

        private val data = mutableListOf<QuickAccessEntity>()

        fun submit(list: List<QuickAccessEntity>) {
            data.clear()
            data.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_quick_access_manage, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = data[position]
            holder.name.text = item.displayName
            holder.btnUp.setOnClickListener { onMoveUp(position) }
            holder.btnDown.setOnClickListener { onMoveDown(position) }
            holder.btnRemove.setOnClickListener { onRemove(position) }
        }

        override fun getItemCount(): Int = data.size

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.itemName)
            val btnUp: Button = v.findViewById(R.id.btnUp)
            val btnDown: Button = v.findViewById(R.id.btnDown)
            val btnRemove: Button = v.findViewById(R.id.btnRemove)
        }
    }
}
