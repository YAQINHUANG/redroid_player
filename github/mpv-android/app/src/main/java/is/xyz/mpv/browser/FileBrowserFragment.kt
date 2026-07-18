package `is`.xyz.mpv.browser

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.R
import `is`.xyz.mpv.data.KeystoreCrypto
import `is`.xyz.mpv.data.dao.ManualQuickAccessDao
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbRoot
import `is`.xyz.mpv.smb.SmbUriBuilder
import `is`.xyz.mpv.trash.DeleteMode
import `is`.xyz.mpv.trash.RecycleBinManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 文件浏览器 Fragment：
// - 根列表模式：显示所有 SMB 根，单击进入浏览
// - 浏览模式：列目录、下钻、面包屑跳层、单击视频播放
class FileBrowserFragment : Fragment() {

    private lateinit var breadcrumb: BreadcrumbView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: BrowserAdapter
    private lateinit var emptyState: View
    private lateinit var btnNewFolder: View
    private lateinit var btnViewSort: View
    private lateinit var selectionBar: View
    private lateinit var searchBar: View
    private lateinit var searchInput: EditText
    private lateinit var btnFilterVideo: Button

    private val repo: SmbRepository by lazy {
        SmbRepository(ManualSmbRootDao(requireContext()), KeystoreCrypto)
    }

    // 当前路径分段：segs[0]=根名（根列表模式时为 "SMB"），后续为各级目录名
    private val pathSegments = mutableListOf<String>()
    private var currentRoot: SmbRoot? = null  // null = 根列表模式

    // 当前已加载目录原始项（未过滤），用于搜索框实时过滤
    private var currentEntries: List<SmbEntry> = emptyList()
    private var currentQuery: String = ""
    private var currentTypeFilter: EntryType? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_file_browser, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        breadcrumb = view.findViewById(R.id.breadcrumb)
        recycler = view.findViewById(R.id.recycler)
        emptyState = view.findViewById(R.id.emptyState)
        btnNewFolder = view.findViewById(R.id.btnNewFolder)
        btnNewFolder.setOnClickListener { showNewFolderDialog() }
        btnViewSort = view.findViewById(R.id.btnViewSort)
        btnViewSort.setOnClickListener { showViewSortSettings() }
        selectionBar = view.findViewById(R.id.selectionBar)
        // 搜索栏初始化：实时过滤当前已加载目录
        searchBar = view.findViewById(R.id.searchBar)
        searchInput = view.findViewById(R.id.searchInput)
        btnFilterVideo = view.findViewById(R.id.btnFilterVideo)
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString() ?: ""
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        btnFilterVideo.setOnClickListener {
            currentTypeFilter = if (currentTypeFilter == EntryType.VIDEO) null else EntryType.VIDEO
            updateFilterButton()
            applyFilter()
        }
        updateFilterButton()
        view.findViewById<View>(R.id.btnSelectAll).setOnClickListener { adapter.selectAll() }
        view.findViewById<View>(R.id.btnInvert).setOnClickListener { adapter.invertSelection() }
        view.findViewById<View>(R.id.btnBatchDelete).setOnClickListener { confirmBatchDelete() }
        view.findViewById<View>(R.id.btnBack).setOnClickListener {
            if (!handleBackPressed()) requireActivity().finish()
        }

        adapter = BrowserAdapter(
            onClick = { entry, pos -> onEntryClick(entry, pos) },
            onLongClick = { entry, pos -> onEntryLongClick(entry, pos) }
        )
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        breadcrumb.onSegmentClick = { index ->
            // 跳到 index 层（截断到 index+1 段）
            if (currentRoot != null && index < pathSegments.size - 1) {
                if (adapter.isSelectionMode()) exitSelectionMode()
                while (pathSegments.size > index + 1) {
                    pathSegments.removeAt(pathSegments.lastIndex)
                }
                updateBreadcrumb()
                resetSearch()
                loadCurrentDir()
            }
        }

        // 初始加载：检查是否有初始路径参数（从快速访问跳转）
        val args = arguments
        val initRootId = args?.getLong(FileBrowserActivity.EXTRA_ROOT_ID, -1L) ?: -1L
        val initPath = args?.getString(FileBrowserActivity.EXTRA_INITIAL_PATH)
        if (initRootId > 0 && initPath != null) {
            loadWithInitialPath(initRootId, initPath)
        } else {
            loadRootList()
        }
    }

    // 从快速访问跳转：直接定位到指定 SMB 根的子路径
    private fun loadWithInitialPath(rootId: Long, initialPath: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val roots = withContext(Dispatchers.IO) { repo.listRoots() }
            val root = roots.find { it.id == rootId }
            if (root != null) {
                currentRoot = root
                pathSegments.clear()
                pathSegments.add(root.displayName)
                initialPath.split("/").filter { it.isNotEmpty() }.forEach { pathSegments.add(it) }
                updateBreadcrumb()
                btnNewFolder.visibility = View.VISIBLE
                searchBar.visibility = View.VISIBLE
                resetSearch()
                loadCurrentDir()
            } else {
                // rootId 不存在，回退到根列表
                loadRootList()
            }
        }
    }

    // 加载 SMB 根列表
    private fun loadRootList() {
        pathSegments.clear()
        pathSegments.add(getString(R.string.browser_root_name))
        updateBreadcrumb()
        btnNewFolder.visibility = View.GONE
        searchBar.visibility = View.GONE
        resetSearch()
        currentEntries = emptyList()
        viewLifecycleOwner.lifecycleScope.launch {
            val roots = withContext(Dispatchers.IO) { repo.listRoots() }
            if (roots.isEmpty()) {
                adapter.submit(emptyList())
                showEmpty(getString(R.string.browser_no_roots))
            } else {
                // 用 SmbEntry 表示根（isDirectory=true，单击进入）
                val entries = roots.map { SmbEntry(it.displayName, true, 0, 0) }
                val rid = 0L  // 根列表页使用全局默认设置
                val field = ViewSortSettings.getSortField(requireContext(), rid)
                val dir = ViewSortSettings.getSortDir(requireContext(), rid)
                val natural = ViewSortSettings.isNaturalSort(requireContext(), rid)
                val sorted = SortManager.sort(entries, field, dir, naturalSort = natural)
                adapter.submit(sorted)
                showEmpty(null)
            }
        }
    }

    // 加载当前目录
    private fun loadCurrentDir() {
        val root = currentRoot ?: return
        val path = currentSmbPath()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = repo.listDir(root.id, path)
            when (result) {
                is SmbRepository.ListResult.Success -> {
                    currentEntries = result.entries
                    applyFilter()
                }
                is SmbRepository.ListResult.Error -> {
                    currentEntries = emptyList()
                    adapter.submit(emptyList())
                    val msg = errorMessage(result.code)
                    showEmpty(msg)
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun onEntryClick(entry: SmbEntry, position: Int) {
        // 选择模式：单击切换选中
        if (adapter.isSelectionMode()) {
            adapter.toggleSelected(position)
            return
        }
        if (currentRoot == null) {
            // 根列表模式：单击根 → 进入浏览
            viewLifecycleOwner.lifecycleScope.launch {
                val roots = withContext(Dispatchers.IO) { repo.listRoots() }
                val root = roots.find { it.displayName == entry.name }
                if (root != null) {
                    enterBrowseMode(root)
                }
            }
        } else if (entry.isDirectory) {
            // 浏览模式：下钻子目录
            pathSegments.add(entry.name)
            updateBreadcrumb()
            resetSearch()
            loadCurrentDir()
        } else if (entry.isVideo()) {
            // 单击视频 → 构造 nassmb URI 启动 MPVActivity
            val root = currentRoot!!
            val fullPath = if (currentSmbPath().isEmpty()) entry.name
                           else "${currentSmbPath()}/${entry.name}"
            val uri = SmbUriBuilder.build(root.id, fullPath)
            val intent = Intent(requireContext(), MPVActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = android.net.Uri.parse(uri)
            }
            startActivity(intent)
        }
    }

    private fun onEntryLongClick(entry: SmbEntry, position: Int) {
        if (currentRoot == null) return  // 根列表模式不弹菜单
        val root = currentRoot!!
        val items = arrayOf(
            getString(R.string.browser_menu_bookmark),
            getString(R.string.browser_menu_properties),
            getString(R.string.browser_menu_rename),
            getString(R.string.browser_menu_delete),
            getString(R.string.browser_menu_select))
        AlertDialog.Builder(requireContext())
            .setTitle(entry.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> addBookmark(root, entry)
                    1 -> showPropertiesDialog(root, entry)
                    2 -> showRenameDialog(root, entry)
                    3 -> showDeleteConfirmDialog(root, entry)
                    4 -> enterSelectionMode(position)
                }
            }
            .show()
    }

    // 添加书签到快速访问
    private fun addBookmark(root: SmbRoot, entry: SmbEntry) {
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        val type = if (entry.isDirectory) "smb_dir" else "smb_video"
        val item = QuickAccessEntity(
            rootId = root.id,
            path = fullPath,
            displayName = entry.name,
            type = type,
            sortOrder = 0
        )
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = ManualQuickAccessDao(requireContext())
            withContext(Dispatchers.IO) { dao.insert(item) }
            toast(R.string.browser_bookmark_added)
        }
    }

    // 进入选择模式并选中指定项
    private fun enterSelectionMode(position: Int) {
        adapter.enterSelectionMode()
        adapter.toggleSelected(position)
        selectionBar.visibility = View.VISIBLE
        btnNewFolder.visibility = View.GONE
    }

    // 退出选择模式
    private fun exitSelectionMode() {
        adapter.exitSelectionMode()
        selectionBar.visibility = View.GONE
        if (currentRoot != null) btnNewFolder.visibility = View.VISIBLE
    }

    // 批量删除确认
    private fun confirmBatchDelete() {
        val selected = adapter.getSelectedEntries()
        if (selected.isEmpty()) {
            toast(R.string.browser_empty)
            return
        }
        val root = currentRoot ?: return
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_batch_delete_title)
            .setMessage(getString(R.string.browser_batch_delete_confirm, selected.size))
            .setPositiveButton(R.string.browser_menu_delete) { _, _ ->
                doBatchDelete(root, selected)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // 逐项删除：成功移除，失败（含 FILE_IN_USE）保留并收集
    private fun doBatchDelete(root: SmbRoot, selected: List<Pair<SmbEntry, Int>>) {
        viewLifecycleOwner.lifecycleScope.launch {
            var okCount = 0
            val failed = mutableListOf<Pair<SmbEntry, Int>>()
            for ((entry, _) in selected) {
                val fullPath = if (currentSmbPath().isEmpty()) entry.name
                               else "${currentSmbPath()}/${entry.name}"
                val code = withContext(Dispatchers.IO) {
                    repo.delete(root.id, fullPath, entry.isDirectory)
                }
                if (code == SmbErrorCode.OK) okCount++ else failed.add(entry to code)
            }
            // 显示结果摘要
            val msg = if (failed.isEmpty()) {
                getString(R.string.browser_batch_result, okCount, 0)
            } else {
                val failInfo = failed.joinToString("\n") { e ->
                    val errName = when (e.second) {
                        SmbErrorCode.FILE_IN_USE -> getString(R.string.browser_delete_in_use)
                        else -> "${getString(R.string.browser_op_failed)} (${e.second})"
                    }
                    "${e.first.name}: $errName"
                }
                "${getString(R.string.browser_batch_result, okCount, failed.size)}\n$failInfo"
            }
            AlertDialog.Builder(requireContext())
                .setMessage(msg)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    // 退出选择模式并重新加载（失败项 position 已变，显示结果摘要供用户参考）
                    exitSelectionMode()
                    loadCurrentDir()
                }
                .show()
        }
    }

    // 属性对话框：显示大小/修改时间/完整路径/类型
    private fun showPropertiesDialog(root: SmbRoot, entry: SmbEntry) {
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        viewLifecycleOwner.lifecycleScope.launch {
            val stat = withContext(Dispatchers.IO) { repo.stat(root.id, fullPath) }
            val sizeStr = if (stat != null) formatSize(stat.size) else getString(R.string.browser_err_unknown)
            val modStr = if (stat != null && stat.mtime > 0)
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(stat.mtime * 1000))
            else "-"
            val typeStr = when {
                entry.isDirectory -> getString(R.string.browser_type_directory)
                entry.isVideo() -> getString(R.string.browser_type_video)
                else -> getString(R.string.browser_type_file)
            }
            val msg = buildString {
                append("${getString(R.string.browser_props_type)}: $typeStr\n")
                append("${getString(R.string.browser_props_size)}: $sizeStr\n")
                append("${getString(R.string.browser_props_modified)}: $modStr\n")
                append("${getString(R.string.browser_props_path)}: ${root.share}/$fullPath")
            }
            AlertDialog.Builder(requireContext())
                .setTitle(entry.name)
                .setMessage(msg)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    // 重命名对话框
    private fun showRenameDialog(root: SmbRoot, entry: SmbEntry) {
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        val edit = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(entry.name)
            setSelection(entry.name.length)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_rename_title)
            .setView(edit)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val newName = edit.text.toString().trim()
                if (newName.isEmpty() || newName == entry.name) return@setPositiveButton
                val newPath = if (currentSmbPath().isEmpty()) newName else "${currentSmbPath()}/$newName"
                viewLifecycleOwner.lifecycleScope.launch {
                    val code = withContext(Dispatchers.IO) { repo.rename(root.id, fullPath, newPath) }
                    if (code == SmbErrorCode.OK) {
                        toast(R.string.browser_op_success)
                        loadCurrentDir()
                    } else if (code == SmbErrorCode.ALREADY_EXISTS) {
                        toast(R.string.browser_rename_exists)
                    } else {
                        toast("${
                            getString(R.string.browser_op_failed)} ($code)")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // 新建文件夹对话框
    private fun showNewFolderDialog() {
        val root = currentRoot ?: return
        val edit = EditText(requireContext()).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = getString(R.string.browser_new_folder)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_new_folder_title)
            .setView(edit)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = edit.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val path = if (currentSmbPath().isEmpty()) name else "${currentSmbPath()}/$name"
                viewLifecycleOwner.lifecycleScope.launch {
                    val code = withContext(Dispatchers.IO) { repo.mkdir(root.id, path) }
                    if (code == SmbErrorCode.OK) {
                        toast(R.string.browser_op_success)
                        loadCurrentDir()
                    } else if (code == SmbErrorCode.ALREADY_EXISTS) {
                        toast(R.string.browser_folder_exists)
                    } else {
                        toast("${getString(R.string.browser_op_failed)} ($code)")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // 删除确认对话框：完整路径 + 二次确认 + B7 FILE_IN_USE 检查
    // 根据 resolveDeleteMode 决定回收（moveToTrash）或永久删除（delete）
    private fun showDeleteConfirmDialog(root: SmbRoot, entry: SmbEntry) {
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        val mgr = RecycleBinManager(repo)
        val mode = mgr.resolveDeleteMode(root)
        val warning = if (mode == DeleteMode.RECYCLABLE) R.string.browser_delete_recyclable_warning
                      else R.string.browser_delete_permanent_warning
        val msg = "${getString(R.string.browser_delete_confirm, entry.name)}\n" +
                  "${root.share}/$fullPath\n" +
                  getString(warning)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_delete_title)
            .setMessage(msg)
            .setPositiveButton(R.string.browser_menu_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val code = withContext(Dispatchers.IO) {
                        if (mode == DeleteMode.RECYCLABLE) {
                            val trashRel = root.trashRelativePath ?: ""
                            repo.moveToTrash(root.id, fullPath, trashRel)
                        } else {
                            repo.delete(root.id, fullPath, entry.isDirectory)
                        }
                    }
                    when (code) {
                        SmbErrorCode.OK -> {
                            toast(if (mode == DeleteMode.RECYCLABLE) R.string.browser_delete_recycled
                                  else R.string.browser_op_success)
                            loadCurrentDir()
                        }
                        SmbErrorCode.FILE_IN_USE -> toast(R.string.browser_delete_in_use)
                        else -> toast("${getString(R.string.browser_op_failed)} ($code)")
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return if (i == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", v, units[i])
    }

    private fun toast(msg: String) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }
    private fun toast(resId: Int) {
        Toast.makeText(requireContext(), resId, Toast.LENGTH_SHORT).show()
    }

    // 进入某 SMB 根的浏览模式
    private fun enterBrowseMode(root: SmbRoot) {
        currentRoot = root
        pathSegments.clear()
        pathSegments.add(root.displayName)
        updateBreadcrumb()
        btnNewFolder.visibility = View.VISIBLE
        searchBar.visibility = View.VISIBLE
        resetSearch()
        loadCurrentDir()
    }

    /** 处理页面内和系统 Back；返回 true 表示已消费。 */
    internal fun handleBackPressed(): Boolean {
        return when (BrowserBackNavigation.resolve(
            selectionActive = adapter.isSelectionMode(),
            browsingRoot = currentRoot != null,
            pathSegmentCount = pathSegments.size
        )) {
            BrowserBackAction.EXIT_SELECTION -> {
                exitSelectionMode()
                true
            }
            BrowserBackAction.UP_DIRECTORY -> {
                pathSegments.removeAt(pathSegments.lastIndex)
                updateBreadcrumb()
                resetSearch()
                loadCurrentDir()
                true
            }
            BrowserBackAction.ROOT_LIST -> {
                currentRoot = null
                pathSegments.clear()
                loadRootList()
                true
            }
            BrowserBackAction.FINISH -> false
        }
    }

    // 应用当前搜索过滤（query + type）到已加载目录项
    // 先排序后过滤，保证过滤结果顺序稳定
    // 排序字段/方向/自然排序从 ViewSortSettings 读取（按 rootId 隔离）
    private fun applyFilter() {
        val rid = currentRoot?.id ?: 0L
        val field = ViewSortSettings.getSortField(requireContext(), rid)
        val dir = ViewSortSettings.getSortDir(requireContext(), rid)
        val natural = ViewSortSettings.isNaturalSort(requireContext(), rid)
        val showHidden = ViewSortSettings.isShowHidden(requireContext(), rid)
        val visible = if (showHidden) currentEntries else currentEntries.filter { !it.name.startsWith(".") }
        val sorted = SortManager.sort(visible, field, dir, naturalSort = natural)
        val filtered = SearchFilter.filter(sorted, currentQuery, currentTypeFilter)
        adapter.submit(filtered)
        applyViewMode(rid)
        val msg = when {
            currentEntries.isEmpty() -> getString(R.string.browser_empty)
            filtered.isEmpty() -> getString(R.string.browser_search_no_match)
            else -> null
        }
        showEmpty(msg)
    }

    // 根据 ViewSortSettings 切换 RecyclerView 布局（仅在模式变化时重建 LayoutManager）
    private fun applyViewMode(rootId: Long) {
        val mode = ViewSortSettings.getViewMode(requireContext(), rootId)
        val currentLM = recycler.layoutManager
        val needGrid = mode == ViewMode.GRID
        val isGrid = currentLM is androidx.recyclerview.widget.GridLayoutManager
        if (needGrid && !isGrid) {
            recycler.layoutManager = androidx.recyclerview.widget.GridLayoutManager(requireContext(), 3)
        } else if (!needGrid && isGrid) {
            recycler.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(requireContext())
        }
    }

    // 打开视图排序设置对话框（屏⑧）
    private fun showViewSortSettings() {
        val rid = currentRoot?.id ?: 0L
        val dialog = ViewSortSettingsDialog()
        dialog.setArgs(rid, object : ViewSortSettingsDialog.OnSettingsChanged {
            override fun onSettingsChanged() {
                applyFilter()
            }
        })
        dialog.show(parentFragmentManager, "ViewSortSettings")
    }

    // 重置搜索状态：清空查询文本和类型筛选
    // 在切换目录（下钻/返回/跳层）和根列表模式下调用，确保结果不跨目录残留
    private fun resetSearch() {
        currentQuery = ""
        currentTypeFilter = null
        if (::searchInput.isInitialized) searchInput.setText("")
        updateFilterButton()
    }

    // 更新类型筛选按钮文本（VIDEO 激活时显示 "All" 提示可切回）
    private fun updateFilterButton() {
        if (!::btnFilterVideo.isInitialized) return
        btnFilterVideo.text = if (currentTypeFilter == EntryType.VIDEO)
            getString(R.string.browser_search_filter_all)
        else getString(R.string.browser_search_filter_video)
    }

    // 计算当前 SMB 路径（pathSegments[1..] 拼接，不含 root prefix）
    private fun currentSmbPath(): String {
        return if (pathSegments.size <= 1) ""
               else pathSegments.subList(1, pathSegments.size).joinToString("/")
    }

    private fun updateBreadcrumb() {
        breadcrumb.setSegments(pathSegments.toList())
        (requireActivity() as? AppCompatActivity)?.supportActionBar?.title =
            if (pathSegments.size <= 1) pathSegments.getOrElse(0) { getString(R.string.browser_root_name) }
            else pathSegments.last()
    }

    private fun showEmpty(msg: String?) {
        if (msg != null) {
            emptyState.visibility = View.VISIBLE
            (emptyState as? android.widget.TextView)?.text = msg
        } else {
            emptyState.visibility = View.GONE
        }
    }

    private fun errorMessage(code: Int): String = when (code) {
        SmbErrorCode.NOT_FOUND -> getString(R.string.browser_err_not_found)
        SmbErrorCode.AUTH_FAILED -> getString(R.string.browser_err_auth)
        SmbErrorCode.PERMISSION_DENIED -> getString(R.string.browser_err_permission)
        SmbErrorCode.NETWORK -> getString(R.string.browser_err_network)
        SmbErrorCode.NATIVE_UNAVAILABLE -> getString(R.string.browser_err_native_smb)
        else -> "${getString(R.string.browser_err_unknown)} ($code)"
    }
}
