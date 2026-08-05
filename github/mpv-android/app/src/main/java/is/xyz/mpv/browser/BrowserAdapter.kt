package `is`.xyz.mpv.browser

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.R
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbEntryTypeClassifier

// 文件浏览器列表适配器
// 普通模式：单击下钻/播放，长按弹菜单或进入选择模式
// 选择模式：单击切换选中，背景标记已选
class BrowserAdapter(
    private val onClick: (SmbEntry, Int) -> Unit,
    private val onLongClick: (SmbEntry, Int) -> Unit,
    private var thumbnailLoader: BrowserVideoThumbnailLoader? = null,
    private var folderCountLoader: BrowserFolderCountLoader? = null
) : RecyclerView.Adapter<BrowserAdapter.VH>() {

    private val items = mutableListOf<SmbEntry>()
    private val selectedPositions = mutableSetOf<Int>()
    private var selectionMode = false
    private var thumbnailContext: BrowserThumbnailContext? = null

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<SmbEntry>, context: BrowserThumbnailContext? = null) {
        thumbnailLoader?.beginList()
        folderCountLoader?.beginList()
        thumbnailContext = context
        items.clear()
        items.addAll(list)
        selectedPositions.clear()
        notifyDataSetChanged()
    }

    fun entryAt(position: Int): SmbEntry? = items.getOrNull(position)

    fun snapshot(): List<SmbEntry> = items.toList()

    fun setThumbnailLoader(loader: BrowserVideoThumbnailLoader?) {
        thumbnailLoader = loader
    }

    fun isSelectionMode(): Boolean = selectionMode

    fun enterSelectionMode() {
        selectionMode = true
        selectedPositions.clear()
        notifyDataSetChanged()
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedPositions.clear()
        notifyDataSetChanged()
    }

    fun toggleSelected(position: Int) {
        if (!selectedPositions.add(position)) selectedPositions.remove(position)
        notifyItemChanged(position)
    }

    fun selectAll() {
        selectedPositions.clear()
        for (i in items.indices) selectedPositions.add(i)
        notifyDataSetChanged()
    }

    fun invertSelection() {
        val newSel = items.indices.filter { it !in selectedPositions }.toMutableSet()
        selectedPositions.clear()
        selectedPositions.addAll(newSel)
        notifyDataSetChanged()
    }

    fun selectedCount(): Int = selectedPositions.size

    fun isSelected(position: Int): Boolean = position in selectedPositions

    // 返回已选项（entry + position），用于批量删除
    fun getSelectedEntries(): List<Pair<SmbEntry, Int>> =
        selectedPositions.toList().map { items[it] to it }

    override fun getItemCount(): Int = items.size

    override fun getItemId(position: Int): Long = position.toLong()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_browser_entry, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = items[position]
        holder.clearRequests()
        holder.name.text = e.name
        holder.modified.text = BrowserEntryMetadata.formatModified(e.mtime)
        val thumbRequest = thumbnailContext?.let { context ->
            BrowserThumbnailRequest.from(context.rootId, context.directoryPath, e)
        }
        if (e.isDirectory) {
            setPlaceholder(holder, R.drawable.ic_folder_white_48dp)
            val countRequest = thumbnailContext?.let { context ->
                BrowserFolderCountRequest.from(context.rootId, context.directoryPath, e)
            }
            if (countRequest == null) {
                holder.meta.text = ""
                holder.modified.text = ""
            } else {
                holder.meta.text = BrowserEntryMetadata.formatFolderCount(null, loading = true)
                val loader = folderCountLoader
                if (loader != null) {
                    holder.folderCountKey = countRequest.key
                    holder.folderCountHandle = loader.request(countRequest) { count ->
                        if (holder.folderCountKey == countRequest.key) {
                            holder.meta.text = BrowserEntryMetadata.formatFolderCount(
                                count,
                                loading = false
                            )
                        }
                    }
                } else {
                    holder.meta.text = BrowserEntryMetadata.formatFolderCount(null, loading = false)
                }
            }
        } else {
            val entryType = SmbEntryTypeClassifier.classify(e)
            setPlaceholder(holder, BrowserEntryIconPolicy.placeholder(entryType))
            holder.meta.text = BrowserEntryMetadata.formatSize(e.size)
            val loader = thumbnailLoader
            if (thumbRequest != null && loader != null) {
                holder.thumbnailKey = thumbRequest.key
                holder.thumbnailHandle = loader.request(thumbRequest) { bitmap ->
                    if (holder.thumbnailKey == thumbRequest.key) {
                        holder.icon.imageTintList = null
                        holder.icon.setImageBitmap(bitmap)
                    }
                }
            }
        }
        // 选择模式：已选高亮（ui_selection）
        holder.itemView.setBackgroundColor(
            if (selectionMode && isSelected(position))
                ContextCompat.getColor(holder.itemView.context, R.color.ui_selection)
            else
                Color.TRANSPARENT
        )
        holder.itemView.setOnClickListener { onClick(e, position) }
        holder.itemView.setOnLongClickListener {
            onLongClick(e, position)
            true
        }
    }

    override fun onViewRecycled(holder: VH) {
        holder.clearRequests()
        super.onViewRecycled(holder)
    }

    private fun setPlaceholder(holder: VH, resourceId: Int) {
        holder.icon.imageTintList = ContextCompat.getColorStateList(holder.itemView.context, R.color.ui_acc)
        holder.icon.setImageResource(resourceId)
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.entryIcon)
        val name: TextView = v.findViewById(R.id.entryName)
        val meta: TextView = v.findViewById(R.id.entryMeta)
        val modified: TextView = v.findViewById(R.id.entryModified)
        var thumbnailKey: BrowserThumbnailKey? = null
        var thumbnailHandle: BrowserThumbnailHandle? = null
        var folderCountKey: BrowserFolderCountKey? = null
        var folderCountHandle: BrowserFolderCountHandle? = null

        fun clearThumbnailRequest() {
            thumbnailHandle?.cancel()
            thumbnailHandle = null
            thumbnailKey = null
        }

        fun clearFolderCountRequest() {
            folderCountHandle?.cancel()
            folderCountHandle = null
            folderCountKey = null
        }

        fun clearRequests() {
            clearThumbnailRequest()
            clearFolderCountRequest()
        }
    }
}
