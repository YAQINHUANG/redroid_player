package `is`.xyz.mpv.browser

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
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
import `is`.xyz.mpv.data.dao.ManualRecycleBinDao
import `is`.xyz.mpv.data.dao.ManualRecycleBinTransactionStore
import `is`.xyz.mpv.data.dao.ManualQuickAccessDao
import `is`.xyz.mpv.data.dao.ManualSmbRootDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.player.FavoriteController
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbErrorCode
import `is`.xyz.mpv.smb.SmbRepository
import `is`.xyz.mpv.smb.SmbPathPolicy
import `is`.xyz.mpv.smb.SmbRoot
import `is`.xyz.mpv.smb.SmbUriBuilder
import `is`.xyz.mpv.text.TextFilePolicy
import `is`.xyz.mpv.text.TextEditorActivity
import `is`.xyz.mpv.trash.DeleteMode
import `is`.xyz.mpv.trash.RecycleBinManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import `is`.xyz.mpv.fileoperation.ConflictDialogFragment
import `is`.xyz.mpv.fileoperation.ConflictDecision
import `is`.xyz.mpv.fileoperation.ConflictResolution
import `is`.xyz.mpv.fileoperation.ConflictResolver
import `is`.xyz.mpv.fileoperation.FileOperationManager
import `is`.xyz.mpv.fileoperation.TransferListActivity
import `is`.xyz.mpv.fileoperation.FileOperationService
import `is`.xyz.mpv.fileoperation.FileOperationTask
import `is`.xyz.mpv.fileoperation.FileOperationType
import `is`.xyz.mpv.fileoperation.TaskState
import `is`.xyz.mpv.timeline.MpvHeadlessFilmstripFrameSource
import `is`.xyz.mpv.archive.ArchiveConflictMode
import `is`.xyz.mpv.archive.ArchiveContractResult
import `is`.xyz.mpv.archive.ArchiveEntryPlan
import `is`.xyz.mpv.archive.ArchiveExecutionPayload
import `is`.xyz.mpv.archive.ArchiveExtractionPlanner
import `is`.xyz.mpv.archive.ArchivePasswordSecret
import `is`.xyz.mpv.archive.ArchivePathPresence
import `is`.xyz.mpv.archive.ArchivePathSnapshot
import `is`.xyz.mpv.archive.ArchiveTargetSnapshot
import `is`.xyz.mpv.archive.ArchivePreflightController
import `is`.xyz.mpv.archive.ArchivePreflightState
import `is`.xyz.mpv.archive.ArchiveVolume
import `is`.xyz.mpv.archive.ArchiveVolumeResolver
import `is`.xyz.mpv.archive.ArchiveCompressionDialogController
import `is`.xyz.mpv.archive.ArchiveCompressionMethod
import `is`.xyz.mpv.archive.ArchiveCompressionOptions
import `is`.xyz.mpv.archive.ArchiveCompressionPayload
import `is`.xyz.mpv.archive.ArchiveCompressionPolicy
import `is`.xyz.mpv.archive.ArchiveCompressionSource
import `is`.xyz.mpv.archive.ArchiveCompressionSubmissionGate
import `is`.xyz.mpv.security.SecureWindowLease
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.time.Instant

// 文件浏览器 Fragment：
// - 根列表模式：显示所有 SMB 根，单击进入浏览
// - 浏览模式：列目录、下钻、面包屑跳层、单击视频播放

/** 剪贴板单项（源 root 内相对共享路径） */
private data class ClipboardItem(
    val name: String,
    val isDir: Boolean,
    val fullPath: String
)

/** 复制/移动剪贴板：操作类型 + 源 root + 选中项列表 */
private data class Clipboard(
    val type: FileOperationType,
    val srcRootId: Long,
    val items: List<ClipboardItem>
)

class FileBrowserFragment : Fragment() {

    internal data class ArchiveUiSeam(
        val repository: SmbRepository,
        val manager: FileOperationManager,
        val startService: () -> Unit,
        val observePayload: ((ArchiveExecutionPayload) -> Unit)? = null,
        val observeCompressionPayload: ((ArchiveCompressionPayload) -> Unit)? = null
    )

    internal var archiveUiSeam: ArchiveUiSeam? = null

    private fun operationManager(): FileOperationManager =
        archiveUiSeam?.manager ?: FileOperationService.getManager(requireContext())

    private fun startArchiveOperationService() {
        val seam = archiveUiSeam
        if (seam == null) FileOperationService.start(requireContext()) else seam.startService()
    }

    private lateinit var breadcrumb: BreadcrumbView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: BrowserAdapter
    private lateinit var emptyState: View
    private lateinit var btnNewFolder: View
    private lateinit var btnRefresh: View
    private lateinit var btnViewSort: View
    private lateinit var pasteBar: View
    private lateinit var pasteLabel: TextView
    private lateinit var btnPaste: Button
    private lateinit var btnCancelPaste: Button
    private lateinit var btnTransferList: View
    private lateinit var transferBadge: TextView
    private lateinit var selectionBar: View
    private lateinit var searchBar: View
    private lateinit var searchInput: EditText
    private lateinit var btnFilterVideo: Button

    private val repo: SmbRepository by lazy {
        archiveUiSeam?.repository ?: SmbRepository(ManualSmbRootDao(requireContext()), KeystoreCrypto)
    }
    private val recycleBinManager: RecycleBinManager by lazy {
        RecycleBinManager(
            repo,
            ManualRecycleBinDao(requireContext()),
            ManualRecycleBinTransactionStore(requireContext())
        )
    }

    // 当前路径分段：segs[0]=根名（根列表模式时为 "SMB"），后续为各级目录名
    private val pathSegments = mutableListOf<String>()
    private var currentRoot: SmbRoot? = null  // null = 根列表模式

    // 复制/移动剪贴板（粘贴模式下非空）
    private var clipboard: Clipboard? = null

    // 当前已加载目录原始项（未过滤），用于搜索框实时过滤
    private var currentEntries: List<SmbEntry> = emptyList()
    private var currentQuery: String = ""
    private var currentTypeFilter: EntryType? = null
    private var refreshAfterTransferList = false
    private val transferStates = mutableMapOf<String, TaskState>()
    private var thumbnailLoader: BrowserVideoThumbnailLoader? = null
    private var folderCountLoader: BrowserFolderCountLoader? = null
    private val deletionRefreshGate = BrowserDeletionRefreshGate()
    private val directoryLoadGate = BrowserDirectoryLoadGate()
    private val directoryActionGate = BrowserDirectoryLoadGate()
    private var archivePreflightJob: Job? = null
    private var compressionPreflightJob: Job? = null
    private var compressionSubmissionGate: ArchiveCompressionSubmissionGate? = null
    private var compressionDialog: AlertDialog? = null
    private val scrollMemory = BrowserScrollMemorySession.memory
    private var pendingNavigation: Pair<Long, String>? = null
    private val textLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (!isAdded || currentRoot == null) return@registerForActivityResult
        if (result.resultCode == AppCompatActivity.RESULT_OK) {
            loadCurrentDir()
        } else {
            restoreScrollPosition(currentLocationKey())
        }
    }
    private val playbackLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == AppCompatActivity.RESULT_OK &&
            result.data?.getBooleanExtra(MPVActivity.EXTRA_MEDIA_DELETED, false) == true
        ) {
            deletionRefreshGate.requestRefresh()
            consumeDeletionRefresh()
        }
    }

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
        btnRefresh = view.findViewById(R.id.btnRefresh)
        btnRefresh.setOnClickListener { loadCurrentDir() }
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
        view.findViewById<View>(R.id.btnCopy).setOnClickListener { startClipboard(FileOperationType.COPY) }
        view.findViewById<View>(R.id.btnMove).setOnClickListener { startClipboard(FileOperationType.MOVE) }
        view.findViewById<View>(R.id.btnCompress).setOnClickListener {
            startCompressionDialog(adapter.getSelectedEntries().map { it.first })
        }
        pasteBar = view.findViewById(R.id.pasteBar)
        pasteLabel = view.findViewById(R.id.pasteLabel)
        btnPaste = view.findViewById(R.id.btnPaste)
        btnCancelPaste = view.findViewById(R.id.btnCancelPaste)
        btnTransferList = view.findViewById(R.id.btnTransferList)
        transferBadge = view.findViewById(R.id.transferBadge)
        btnPaste.setOnClickListener { onPaste() }
        btnCancelPaste.setOnClickListener { exitPasteMode() }
        btnTransferList.setOnClickListener {
            refreshAfterTransferList = true
            startActivity(TransferListActivity.intent(requireContext()))
        }
        view.findViewById<View>(R.id.btnBack).setOnClickListener {
            if (!handleBackPressed()) requireActivity().finish()
        }

        thumbnailLoader = createThumbnailLoader()
        folderCountLoader = createFolderCountLoader()
        adapter = BrowserAdapter(
            onClick = { entry, pos -> onEntryClick(entry, pos) },
            onLongClick = { entry, pos -> onEntryLongClick(entry, pos) },
            thumbnailLoader = thumbnailLoader,
            folderCountLoader = folderCountLoader
        )
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        breadcrumb.onSegmentClick = { index ->
            // 跳到 index 层（截断到 index+1 段）
            if (currentRoot != null && index < pathSegments.size - 1) {
                saveScrollPosition()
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
        val pending = pendingNavigation
        if (pending != null) {
            pendingNavigation = null
            loadWithInitialPath(pending.first, pending.second)
        } else {
            val args = arguments
            val initRootId = args?.getLong(FileBrowserActivity.EXTRA_ROOT_ID, -1L) ?: -1L
            val initPath = args?.getString(FileBrowserActivity.EXTRA_INITIAL_PATH)
            if (initRootId > 0 && initPath != null) {
                loadWithInitialPath(initRootId, initPath)
            } else {
                loadRootList()
            }
        }
    }

    fun navigateTo(rootId: Long, initialPath: String) {
        if (!isAdded || !::recycler.isInitialized) {
            pendingNavigation = rootId to initialPath
            return
        }
        loadWithInitialPath(rootId, initialPath)
    }

    // 从快速访问跳转：直接定位到指定 SMB 根的子路径
    private fun loadWithInitialPath(rootId: Long, initialPath: String) {
        saveScrollPosition()
        invalidateArchivePreflight()
        val request = directoryLoadGate.nextRequest()
        clearPendingDirectoryEntries()
        viewLifecycleOwner.lifecycleScope.launch {
            val roots = withContext(Dispatchers.IO) { repo.listRoots() }
            if (!directoryLoadGate.isCurrent(request)) return@launch
            val root = roots.find { it.id == rootId }
            if (root != null) {
                currentRoot = root
                pathSegments.clear()
                pathSegments.add(root.displayName)
                initialPath.split("/").filter { it.isNotEmpty() }.forEach { pathSegments.add(it) }
                updateBreadcrumb()
                setFolderActionsVisible(true)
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
        saveScrollPosition()
        invalidateArchivePreflight()
        val request = directoryLoadGate.nextRequest()
        pathSegments.clear()
        pathSegments.add(getString(R.string.browser_root_name))
        updateBreadcrumb()
        setFolderActionsVisible(false)
        searchBar.visibility = View.GONE
        resetSearch()
        clearPendingDirectoryEntries()
        folderCountLoader?.invalidateCache()
        viewLifecycleOwner.lifecycleScope.launch {
            val roots = withContext(Dispatchers.IO) { repo.listRoots() }
            if (!directoryLoadGate.isCurrent(request)) return@launch
            if (roots.isEmpty()) {
                adapter.submit(emptyList())
                applyViewMode(0L)
                restoreScrollPosition(BrowserLocationKey.of(0L, ""))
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
                applyViewMode(rid)
                restoreScrollPosition(BrowserLocationKey.of(0L, ""))
                showEmpty(null)
            }
        }
    }

    // 加载当前目录
    private fun loadCurrentDir() {
        val root = currentRoot ?: return
        val path = currentSmbPath()
        val locationKey = BrowserLocationKey.of(root.id, path)
        invalidateArchivePreflight()
        val request = directoryLoadGate.nextRequest()
        clearPendingDirectoryEntries(locationKey)
        folderCountLoader?.invalidateCache()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = repo.listDir(root.id, path)
            if (!directoryLoadGate.isCurrent(request)) return@launch
            when (result) {
                is SmbRepository.ListResult.Success -> {
                    currentEntries = result.entries
                    applyFilter(restoreScroll = true)
                }
                is SmbRepository.ListResult.Error -> {
                    currentEntries = emptyList()
                    adapter.submit(emptyList())
                    applyViewMode(root.id)
                    restoreScrollPosition(locationKey)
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
            saveScrollPosition()
            val request = directoryLoadGate.nextRequest()
            viewLifecycleOwner.lifecycleScope.launch {
                val roots = withContext(Dispatchers.IO) { repo.listRoots() }
                if (!directoryLoadGate.isCurrent(request)) return@launch
                val root = roots.find { it.displayName == entry.name }
                if (root != null) {
                    enterBrowseMode(root)
                }
            }
        } else if (entry.isDirectory) {
            // 浏览模式：下钻子目录
            saveScrollPosition()
            pathSegments.add(entry.name)
            updateBreadcrumb()
            resetSearch()
            loadCurrentDir()
        } else if (TextFilePolicy.isTextFileName(entry.name)) {
            saveScrollPosition()
            val root = currentRoot!!
            textLauncher.launch(Intent(requireContext(), TextEditorActivity::class.java).apply {
                putExtra(TextEditorActivity.EXTRA_ROOT_ID, root.id)
                putExtra(TextEditorActivity.EXTRA_PATH, joinBrowserPath(currentSmbPath(), entry.name))
            })
        } else if (entry.isVideo()) {
            // 单击视频：忽略当前搜索/类型过滤，按目录完整排序生成播放列表。
            saveScrollPosition()
            val root = currentRoot!!
            val plan = BrowserPlaybackPlanner.plan(
                entries = currentEntries,
                clicked = entry,
                sortField = ViewSortSettings.getSortField(requireContext(), root.id),
                sortDir = ViewSortSettings.getSortDir(requireContext(), root.id),
                naturalSort = ViewSortSettings.isNaturalSort(requireContext(), root.id),
                showHidden = ViewSortSettings.isShowHidden(requireContext(), root.id),
            ) ?: return
            playbackLauncher.launch(
                BrowserPlaybackIntentFactory.create(
                    context = requireContext(),
                    rootId = root.id,
                    parentPath = currentSmbPath(),
                    plan = plan,
                ),
            )
        }
    }

    private fun onEntryLongClick(entry: SmbEntry, position: Int) {
        if (currentRoot == null) return  // 根列表模式不弹菜单
        val root = currentRoot!!
        val menu = mutableListOf(
            getString(R.string.browser_menu_bookmark),
            getString(R.string.browser_menu_properties),
            getString(R.string.browser_menu_rename),
            getString(R.string.browser_menu_delete),
            getString(R.string.browser_menu_select)
        )
        val extractMenuIndex = if (!entry.isDirectory && isArchiveName(entry.name)) {
            menu += getString(R.string.browser_menu_extract)
            menu.lastIndex
        } else -1
        val compressMenuIndex = menu.size
        menu += getString(R.string.browser_menu_compress)
        AlertDialog.Builder(requireContext())
            .setTitle(entry.name)
            .setItems(menu.toTypedArray()) { _, which ->
                when (which) {
                    0 -> addBookmark(root, entry)
                    1 -> showPropertiesDialog(root, entry)
                    2 -> showRenameDialog(root, entry)
                    3 -> showDeleteConfirmDialog(root, entry)
                    4 -> enterSelectionMode(position)
                    extractMenuIndex -> startArchivePreflight(root, entry)
                    compressMenuIndex -> startCompressionDialog(listOf(entry))
                }
            }
            .show()
    }

    private fun startCompressionDialog(entries: List<SmbEntry>) {
        val root = currentRoot ?: return
        if (entries.isEmpty()) {
            toast(R.string.browser_empty)
            return
        }
        invalidateArchivePreflight()
        val currentDirectory = currentSmbPath()
        val request = directoryActionGate.nextRequest()
        val sources = entries.map { entry ->
            ArchiveCompressionSource(
                rootId = root.id,
                path = joinBrowserPath(currentDirectory, entry.name),
                entry = entry,
            )
        }
        val panel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 0, 24, 0)
        }
        val output = EditText(requireContext()).apply {
            hint = getString(R.string.browser_compress_output_name)
            setText(ArchiveCompressionPolicy.defaultOutputName(currentDirectory, sources, Instant.now()))
            selectAll()
        }
        val volume = EditText(requireContext()).apply {
            hint = getString(R.string.browser_compress_volume)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val password = EditText(requireContext()).apply {
            hint = getString(R.string.browser_compress_password)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(ArchivePasswordSecret.MAX_CODE_UNITS))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
        }
        val passwordConfirm = EditText(requireContext()).apply {
            hint = getString(R.string.browser_compress_password_confirm)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(ArchivePasswordSecret.MAX_CODE_UNITS))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
        }
        val standard = CheckBox(requireContext()).apply {
            text = "标准压缩（LZMA2）"
            isChecked = !sources.all { !it.entry.isDirectory && it.entry.isVideo() }
        }
        val overwrite = CheckBox(requireContext()).apply {
            text = getString(R.string.browser_compress_overwrite)
        }
        panel.addView(output)
        panel.addView(volume)
        panel.addView(password)
        panel.addView(passwordConfirm)
        panel.addView(standard)
        panel.addView(overwrite)

        val lease = SecureWindowLease.acquire(requireActivity().window)
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_compress_title)
            .setView(panel)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        var submitting = false
        var submissionGate: ArchiveCompressionSubmissionGate? = null
        fun isCurrent(): Boolean = isAdded && view != null && dialog.isShowing &&
            compressionDialog === dialog && currentRoot?.id == root.id &&
            currentSmbPath() == currentDirectory && directoryActionGate.isCurrent(request)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener button@{
                if (submitting || !isCurrent()) return@button
                val passwordMatches = password.text.length == passwordConfirm.text.length &&
                    password.text.indices.all { index -> password.text[index] == passwordConfirm.text[index] }
                if (!passwordMatches) {
                    toast(R.string.browser_compress_password_mismatch)
                    return@button
                }
                val volumeText = volume.text.toString().trim()
                val volumeMiB = ArchiveCompressionPolicy.parseVolumeMiB(volumeText)
                if (volumeText.isNotEmpty() && volumeMiB == null) {
                    toast(getString(R.string.browser_compress_invalid, SmbErrorCode.PROTOCOL))
                    return@button
                }
                val options = ArchiveCompressionOptions(
                    currentDirectory = currentDirectory,
                    outputName = output.text.toString(),
                    method = if (standard.isChecked) ArchiveCompressionMethod.LZMA2
                    else ArchiveCompressionMethod.COPY,
                    volumeMiB = volumeMiB,
                    encryptHeaders = password.text?.isNotEmpty() == true,
                    overwrite = overwrite.isChecked,
                )
                val invalid = ArchiveCompressionDialogController().validate(options, sources)
                if (invalid != null) {
                    toast(getString(R.string.browser_compress_invalid, invalid))
                    return@button
                }
                // 在任何挂起点之前复制密码，随后只使用 Gate 快照。
                val secret = CharArray(password.text.length) { index -> password.text[index] }
                    .takeIf { it.isNotEmpty() }
                val gate = try {
                    ArchiveCompressionSubmissionGate(root.id, options, sources, secret)
                } finally {
                    secret?.fill('\u0000')
                    password.text?.clear()
                    passwordConfirm.text?.clear()
                }
                submissionGate = gate
                compressionSubmissionGate = gate
                submitting = true
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                compressionPreflightJob = viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val identity = repo.captureDirectoryIdentity(gate.rootId, gate.options.currentDirectory)
                        if (!isCurrent() || compressionSubmissionGate !== gate) return@launch
                        if (identity.code != SmbErrorCode.OK) {
                            toast(getString(R.string.browser_compress_invalid, identity.code))
                            return@launch
                        }
                        val accepted = gate.tryAccept(identity.index, identity.storageIdentity) { payload ->
                            val task = FileOperationTask(
                                id = UUID.randomUUID().toString(),
                                type = FileOperationType.COMPRESS,
                                srcRootId = gate.rootId,
                                srcPath = gate.options.currentDirectory,
                                dstRootId = gate.rootId,
                                dstPath = checkNotNull(gate.options.outputPath()),
                                isDir = true,
                            )
                            archiveUiSeam?.observeCompressionPayload?.invoke(payload)
                            if (!isCurrent() || compressionSubmissionGate !== gate) return@tryAccept false
                            startArchiveOperationService()
                            isCurrent() && compressionSubmissionGate === gate &&
                                operationManager().acceptCompression(task, payload)
                        }
                        if (accepted) {
                            exitSelectionMode()
                            dialog.dismiss()
                            toast(R.string.browser_compress_submitted)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (isCurrent()) toast(getString(R.string.browser_compress_invalid, SmbErrorCode.PROTOCOL))
                    } finally {
                        gate.close()
                        // 旧请求只能清理自己的引用，不能影响随后打开的对话框。
                        if (compressionSubmissionGate === gate) {
                            compressionSubmissionGate = null
                            compressionPreflightJob = null
                            submitting = false
                            if (dialog.isShowing) dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        }
                    }
                }
            }
        }
        dialog.setOnDismissListener {
            submissionGate?.close()
            if (compressionDialog === dialog) {
                compressionDialog = null
                if (compressionSubmissionGate === submissionGate) {
                    compressionSubmissionGate = null
                    compressionPreflightJob?.cancel()
                    compressionPreflightJob = null
                }
            }
            password.text?.clear()
            passwordConfirm.text?.clear()
            lease.close()
        }
        compressionDialog = dialog
        dialog.show()
    }

    private fun isArchiveName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".rar") ||
            Regex("\\.z\\d{2,}$").containsMatchIn(lower) ||
            Regex("\\.7z\\.\\d+$").containsMatchIn(lower) ||
            Regex("\\.part\\d+\\.rar$").containsMatchIn(lower) ||
            Regex("\\.r\\d{2}$").containsMatchIn(lower)
    }

    /** 预检、密码重试和同目录任务提交；密码不进入 Task 或 Bundle。 */
    private fun startArchivePreflight(root: SmbRoot, entry: SmbEntry) {
        archivePreflightJob?.cancel()
        val directory = currentSmbPath()
        val request = directoryActionGate.nextRequest()
        fun isCurrent(): Boolean = isAdded && view != null &&
            currentRoot?.id == root.id && currentSmbPath() == directory &&
            directoryActionGate.isCurrent(request)
        val selectedPath = joinBrowserPath(directory, entry.name)
        val selectedVolume = ArchiveVolume(root.id, selectedPath)
        val candidates = ArchiveVolumeResolver.candidatesFor(
            selectedVolume,
            currentEntries
            .filter { !it.isDirectory && isArchiveName(it.name) }
            .map { ArchiveVolume(root.id, joinBrowserPath(directory, it.name)) }
        )
        val volumeResult = ArchiveVolumeResolver.resolve(
            selectedVolume,
            candidates
        )
        if (volumeResult is ArchiveContractResult.Failure) {
            toast(getString(R.string.browser_extract_error, volumeResult.code.name))
            return
        }
        val volumeSet = (volumeResult as ArchiveContractResult.Success).value
        val sourcePath = volumeSet.canonicalArchivePath
        val token = UUID.randomUUID().mostSignificantBits and Long.MAX_VALUE
        val controller = ArchivePreflightController { password ->
            repo.inspectArchive(root.id, sourcePath, volumeSet.volumePaths, password, token)
        }
        archivePreflightJob = viewLifecycleOwner.lifecycleScope.launch {
            var secret: ArchivePasswordSecret? = null
            var handedOff = false
            var secureLease: SecureWindowLease? = null
            var activeDialog: AlertDialog? = null
            try {
                suspend fun inspectWithPrompt(): Boolean {
                    controller.begin()
                    if (!isCurrent()) {
                        controller.cancel()
                        return false
                    }
                    if (controller.state != ArchivePreflightState.PASSWORD_REQUIRED) {
                        return controller.state == ArchivePreflightState.CONFIRMABLE
                    }
                    if (secureLease == null) {
                        secureLease = SecureWindowLease.acquire(requireActivity().window)
                    }
                    val input = EditText(requireContext()).apply {
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        hint = getString(R.string.browser_extract_password_hint)
                        filters = arrayOf(InputFilter.LengthFilter(ArchivePasswordSecret.MAX_CODE_UNITS))
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                        }
                    }
                    val accepted = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    val dialog = AlertDialog.Builder(requireContext())
                        .setTitle(R.string.browser_extract_password_title)
                        .setMessage(R.string.browser_extract_password_message)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok, null)
                        .setNegativeButton(android.R.string.cancel) { _, _ -> accepted.complete(false) }
                        .create()
                    dialog.setOnDismissListener { input.text.clear() }
                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            secret?.close()
                            val password = CharArray(input.text.length) { index -> input.text[index] }
                            secret = ArchivePasswordSecret(password)
                            password.fill('\u0000')
                            dialog.dismiss()
                            accepted.complete(true)
                        }
                        dialog.setOnCancelListener { accepted.complete(false) }
                    }
                    activeDialog = dialog
                    dialog.show()
                    val passwordAccepted = try {
                        accepted.await()
                    } finally {
                        dialog.dismiss()
                        if (activeDialog === dialog) activeDialog = null
                    }
                    if (!passwordAccepted) return false
                    if (!isCurrent()) {
                        controller.cancel()
                        return false
                    }
                    val current = secret ?: return false
                    controller.submitPassword(current)
                    if (!isCurrent()) {
                        controller.cancel()
                        return false
                    }
                    if (controller.state == ArchivePreflightState.PASSWORD_REQUIRED) {
                        toast(R.string.browser_extract_wrong_password)
                        return inspectWithPrompt()
                    }
                    return controller.state == ArchivePreflightState.CONFIRMABLE
                }
                val ready = inspectWithPrompt()
                if (!ready || !isCurrent() || controller.state != ArchivePreflightState.CONFIRMABLE) {
                    if (controller.state != ArchivePreflightState.PASSWORD_REQUIRED) {
                        controller.failureCode?.let { code ->
                            toast(getString(R.string.browser_extract_error, code.name))
                        }
                    }
                    return@launch
                }
                val inspection = controller.inspection ?: return@launch
                val existing = mutableMapOf<String, Boolean>()
                val initialTargets = mutableMapOf<String, ArchivePathSnapshot>()
                for (item in inspection.entries) {
                    val stat = repo.statWithResult(root.id, item.relativePath)
                    if (stat.entry != null) {
                        existing[item.relativePath] = stat.entry.isDirectory
                    } else if (stat.code != SmbErrorCode.NOT_FOUND) {
                        toast(getString(R.string.browser_extract_error, "TARGET_STAT_${stat.code}"))
                        return@launch
                    }
                    initialTargets[item.relativePath] = try {
                        ArchivePathSnapshot(item.relativePath,
                            if (stat.entry == null) ArchivePathPresence.ABSENT else ArchivePathPresence.PRESENT,
                            stat.entry)
                    } catch (_: IllegalArgumentException) {
                        toast(getString(R.string.browser_extract_error, "INVALID_REQUEST"))
                        return@launch
                    }
                }
                if (!isCurrent()) {
                    controller.cancel()
                    return@launch
                }
                val reservedPaths = inspection.entries.mapTo(mutableSetOf()) { it.relativePath }
                val resolver = ConflictResolver(existsProbe = { rootId, path ->
                    if (path in reservedPaths || reservedPaths.any { it.startsWith("$path/") }) true else {
                        val stat = repo.statWithResult(rootId, path)
                        stat.entry != null || stat.code != SmbErrorCode.NOT_FOUND
                    }
                })
                val modes = mutableMapOf<String, ArchiveConflictMode>()
                val renamedPaths = mutableMapOf<String, String>()
                var applyToAll: ConflictResolution? = null
                for (item in inspection.entries) {
                    if (item.isDirectory || existing[item.relativePath] != false) continue
                    val suggested = resolver.suggestRename(root.id, item.relativePath)
                    if (!isCurrent()) {
                        controller.cancel()
                        return@launch
                    }
                    val decision = applyToAll?.let { ConflictDecision(it) }
                        ?: chooseArchiveConflict(root.displayName, item.relativePath, suggested)
                        ?: run {
                            controller.cancel()
                            return@launch
                        }
                    if (!isCurrent()) {
                        controller.cancel()
                        return@launch
                    }
                    if (decision.applyToAll) applyToAll = decision.resolution
                    when (decision.resolution) {
                        ConflictResolution.OVERWRITE -> modes[item.relativePath] = ArchiveConflictMode.OVERWRITE
                        ConflictResolution.SKIP -> modes[item.relativePath] = ArchiveConflictMode.SKIP
                        ConflictResolution.RENAME -> {
                            val renamePath = suggested ?: run {
                                controller.cancel()
                                return@launch
                            }
                            modes[item.relativePath] = ArchiveConflictMode.SKIP
                            renamedPaths[item.relativePath] = renamePath
                            reservedPaths += renamePath
                        }
                    }
                }
                val planned = ArchiveExtractionPlanner.plan(inspection, directory, existing, modes)
                if (planned is ArchiveContractResult.Failure) {
                    toast(getString(R.string.browser_extract_error, planned.code.name))
                    return@launch
                }
                val plans = (planned as ArchiveContractResult.Success).value.map { plan ->
                    renamedPaths[plan.outputPath]?.let { plan.copy(outputPath = it, conflictMode = ArchiveConflictMode.CREATE) }
                        ?: plan
                }
                val outputFiles = plans.asSequence()
                    .filter { !it.isDirectory && it.conflictMode != ArchiveConflictMode.SKIP }
                    .map { it.outputPath.trim('/') }
                    .toSet()
                val hasFileAncestor = plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }.any { plan ->
                    val path = plan.outputPath.trim('/')
                    var slash = path.indexOf('/')
                    while (slash >= 0) {
                        if (path.substring(0, slash) in outputFiles) return@any true
                        slash = path.indexOf('/', slash + 1)
                    }
                    false
                }
                if (hasFileAncestor) {
                    toast(getString(R.string.browser_extract_error, "TYPE_CONFLICT"))
                    return@launch
                }
                val targets = ArrayList<ArchiveTargetSnapshot>()
                for (plan in plans.filter { it.conflictMode != ArchiveConflictMode.SKIP }) {
                    val expected = if (plan.outputPath in renamedPaths.values) {
                        val stat = repo.statWithResult(root.id, plan.outputPath)
                        if (!isCurrent()) {
                            controller.cancel()
                            return@launch
                        }
                        if (stat.entry != null || stat.code != SmbErrorCode.NOT_FOUND) {
                            toast(getString(R.string.browser_extract_error, "TARGET_STAT_${stat.code}"))
                            return@launch
                        }
                        ArchivePathSnapshot(plan.outputPath, ArchivePathPresence.ABSENT, null)
                    } else {
                        checkNotNull(initialTargets[plan.outputPath])
                    }
                    targets += ArchiveTargetSnapshot(plan.nativeIndex, plan.outputPath, expected)
                }
                val captured = try {
                    repo.captureArchiveTargetScope(root.id, directory, plans, targets)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    toast(getString(R.string.browser_extract_error, "UNKNOWN"))
                    return@launch
                }
                if (!isCurrent()) {
                    controller.cancel()
                    return@launch
                }
                if (captured is ArchiveContractResult.Failure) {
                    toast(getString(R.string.browser_extract_error, captured.code.name))
                    return@launch
                }
                val targetScope = (captured as ArchiveContractResult.Success).value
                val confirmed = kotlinx.coroutines.CompletableDeferred<Boolean>()
                val confirm = AlertDialog.Builder(requireContext())
                    .setTitle(R.string.browser_extract_confirm_title)
                    .setMessage(getString(
                        R.string.browser_extract_confirm_message,
                        inspection.format.name,
                        inspection.volumePaths.size,
                        plans.count { !it.isDirectory },
                        formatSize(inspection.totalUnpackedBytes),
                        if (directory.isEmpty()) root.displayName else directory
                    ))
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        if (!isCurrent() || !controller.submit()) {
                            controller.cancel()
                            secret?.close()
                            confirmed.complete(false)
                        } else {
                            var payload: ArchiveExecutionPayload? = null
                            try {
                                val createdPayload = ArchiveExecutionPayload(inspection, plans, targetScope, secret)
                                payload = createdPayload
                                secret = null
                                archiveUiSeam?.observePayload?.invoke(createdPayload)
                                val task = FileOperationTask(
                                    id = UUID.randomUUID().toString(),
                                    type = FileOperationType.EXTRACT,
                                    srcRootId = root.id,
                                    srcPath = sourcePath,
                                    dstRootId = root.id,
                                    dstPath = directory,
                                    isDir = false,
                                    totalBytes = inspection.totalUnpackedBytes,
                                    totalItems = plans.count { !it.isDirectory }
                                )
                                startArchiveOperationService()
                                handedOff = operationManager().acceptArchive(task, createdPayload)
                                confirmed.complete(handedOff)
                            } catch (e: CancellationException) {
                                confirmed.complete(false)
                                throw e
                            } catch (e: Exception) {
                                confirmed.complete(false)
                                toast(getString(R.string.browser_extract_error, "UNKNOWN"))
                            } finally {
                                if (!handedOff) payload?.close()
                            }
                        }
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ ->
                        secret?.close()
                        confirmed.complete(false)
                    }
                    .create()
                confirm.setOnCancelListener {
                    secret?.close()
                    confirmed.complete(false)
                }
                activeDialog = confirm
                confirm.show()
                try {
                    confirmed.await()
                } finally {
                    confirm.dismiss()
                    if (activeDialog === confirm) activeDialog = null
                }
            } finally {
                if (!handedOff) {
                    controller.cancel()
                    secret?.close()
                }
                activeDialog?.dismiss()
                secureLease?.close()
                if (archivePreflightJob === coroutineContext[Job]) archivePreflightJob = null
            }
        }
    }

    private fun invalidateArchivePreflight() {
        directoryActionGate.invalidate()
        archivePreflightJob?.cancel()
        val dialog = compressionDialog
        val gate = compressionSubmissionGate
        val job = compressionPreflightJob
        compressionDialog = null
        compressionSubmissionGate = null
        compressionPreflightJob = null
        gate?.close()
        job?.cancel()
        dialog?.dismiss()
    }

    private suspend fun chooseArchiveConflict(
        directoryName: String,
        path: String,
        suggested: String?
    ): ConflictDecision? {
        val content = layoutInflater.inflate(R.layout.dialog_conflict, null)
        content.findViewById<View>(R.id.conflictTitle).visibility = View.GONE
        content.findViewById<TextView>(R.id.conflictExists).text = getString(
            R.string.file_op_conflict_exists, path.substringAfterLast('/'), directoryName
        )
        val applyToAll = content.findViewById<CheckBox>(R.id.applyToAll)
        val choice = kotlinx.coroutines.CompletableDeferred<ConflictDecision?>()
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.file_op_conflict_title)
            .setView(content)
            .create()
        fun choose(resolution: ConflictResolution) {
            choice.complete(ConflictDecision(resolution, applyToAll.isChecked))
            dialog.dismiss()
        }
        content.findViewById<Button>(R.id.btnOverwrite).setOnClickListener {
            choose(ConflictResolution.OVERWRITE)
        }
        content.findViewById<Button>(R.id.btnSkip).setOnClickListener {
            choose(ConflictResolution.SKIP)
        }
        content.findViewById<Button>(R.id.btnRename).apply {
            isEnabled = suggested != null
            text = getString(R.string.file_op_rename_to, suggested?.substringAfterLast('/') ?: "")
            setOnClickListener { choose(ConflictResolution.RENAME) }
        }
        content.findViewById<Button>(R.id.btnCancel).setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { choice.complete(null) }
        dialog.show()
        return try {
            choice.await()
        } finally {
            dialog.dismiss()
        }
    }

    private fun joinBrowserPath(parent: String, child: String): String =
        if (parent.isEmpty()) "/$child" else "/${parent.trim('/')}/$child"

    // 添加书签到快速访问
    private fun addBookmark(root: SmbRoot, entry: SmbEntry) {
        val request = directoryActionGate.nextRequest()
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
            withContext(Dispatchers.IO) { FavoriteController.addBookmark(dao, item) }
            if (!directoryActionGate.isCurrent(request)) return@launch
            toast(R.string.browser_bookmark_added)
        }
    }

    // 进入选择模式并选中指定项
    private fun enterSelectionMode(position: Int) {
        adapter.enterSelectionMode()
        adapter.toggleSelected(position)
        selectionBar.visibility = View.VISIBLE
        setFolderActionsVisible(false)
    }

    // 退出选择模式
    private fun exitSelectionMode() {
        adapter.exitSelectionMode()
        selectionBar.visibility = View.GONE
        setFolderActionsVisible(currentRoot != null)
    }

    // ---------- 复制/移动 剪贴板 + 粘贴条（V1.5 子任务 E） ----------

    /** 选择项 → 复制/移动：保存剪贴板，退出选择模式，进入粘贴模式 */
    private fun startClipboard(type: FileOperationType) {
        val root = currentRoot ?: return
        val selected = adapter.getSelectedEntries()
        if (selected.isEmpty()) {
            toast(R.string.browser_empty)
            return
        }
        val items = selected.map { (entry, _) ->
            val fullPath = if (currentSmbPath().isEmpty()) entry.name
                           else "${currentSmbPath()}/${entry.name}"
            ClipboardItem(entry.name, entry.isDirectory, fullPath)
        }
        exitSelectionMode()
        enterPasteMode(Clipboard(type, root.id, items))
    }

    private fun enterPasteMode(clip: Clipboard) {
        clipboard = clip
        selectionBar.visibility = View.GONE
        setFolderActionsVisible(false)
        pasteBar.visibility = View.VISIBLE
        refreshPasteBar()
    }

    private fun exitPasteMode() {
        clipboard = null
        pasteBar.visibility = View.GONE
        setFolderActionsVisible(currentRoot != null)
        refreshPasteBar()
    }

    /** 同步粘贴条目的地标签与计数；根列表模式（无目标目录）禁用贴上 */
    private fun refreshPasteBar() {
        val clip = clipboard ?: return
        val root = currentRoot
        if (root == null) {
            pasteLabel.text = getString(R.string.file_op_paste_local_unsupported)
            btnPaste.isEnabled = false
            return
        }
        val dstName = if (currentSmbPath().isEmpty()) root.displayName else currentSmbPath()
        val labelRes = if (clip.type == FileOperationType.MOVE) R.string.file_op_dst_label_move
                       else R.string.file_op_dst_label_copy
        pasteLabel.text = getString(labelRes, dstName)
        btnPaste.text = getString(R.string.file_op_paste, clip.items.size)
        btnPaste.isEnabled = true
    }

    /** 点贴上：MOVE 弹确认对话框（源→目标完整路径）；COPY 直接提交 */
    private fun onPaste() {
        val clip = clipboard ?: return
        if (currentRoot == null) {
            toast(getString(R.string.file_op_paste_local_unsupported))
            return
        }
        if (clip.type == FileOperationType.MOVE) showMoveConfirmDialog()
        else submitClipboard()
    }

    private fun showMoveConfirmDialog() {
        val clip = clipboard ?: return
        val root = currentRoot ?: return
        val srcLabel = if (clip.items.size == 1) clip.items.first().name
                       else getString(R.string.file_op_items_count, clip.items.size)
        val dstPath = currentSmbPath()
        val dstDisplay = "//${root.host}/${root.share}" + if (dstPath.isEmpty()) "" else "/$dstPath"
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.file_op_move_confirm_title)
            .setMessage(getString(R.string.file_op_move_confirm_message, srcLabel, dstDisplay))
            .setPositiveButton(R.string.file_op_move) { _, _ -> submitClipboard() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** 提交剪贴板为若干 FileOperationTask，启动前台服务并逐任务提交 */
    private fun submitClipboard() {
        val clip = clipboard ?: return
        val root = currentRoot ?: run {
            toast(getString(R.string.file_op_paste_local_unsupported))
            return
        }
        val tasks = clip.items.map { item ->
            val dstPath = if (currentSmbPath().isEmpty()) item.name
                          else "${currentSmbPath()}/${item.name}"
            FileOperationTask(
                id = UUID.randomUUID().toString(),
                type = clip.type,
                srcRootId = clip.srcRootId,
                srcPath = item.fullPath,
                dstRootId = root.id,
                dstPath = dstPath,
                isDir = item.isDir
            )
        }
        exitPasteMode()
        FileOperationService.start(requireContext())
        lifecycleScope.launch {
            val mgr = FileOperationService.getManager(requireContext())
            for (task in tasks) {
                mgr.submit(task)
            }
        }
        toast(getString(R.string.file_op_submitted, tasks.size))
    }

    // 文件操作服务监听：冲突弹窗 + 传输列表角标
    private val fileOpListener = object : FileOperationManager.ManagerListener {
        override fun onTaskUpdated(task: FileOperationTask) {
            val hostActivity = activity ?: return
            if (view == null) return
            val snapshot = task.copy()
            hostActivity.runOnUiThread {
                if (!isAdded || view == null) return@runOnUiThread
                val previousState = transferStates[snapshot.id]
                transferStates[snapshot.id] = snapshot.state
                updateBadge()
                if (BrowserTransferRefreshPolicy.shouldRefresh(
                        previousState = previousState,
                        task = snapshot,
                        currentRootId = currentRoot?.id,
                        currentPath = currentSmbPath()
                    )
                ) {
                    loadCurrentDir()
                }
            }
        }

        override fun onConflict(task: FileOperationTask, srcPath: String, dstPath: String) {
            requireActivity().runOnUiThread { showConflictDialog(task, srcPath, dstPath) }
        }
    }

    private fun showConflictDialog(task: FileOperationTask, srcPath: String, dstPath: String) {
        if (!isResumed) return
        ConflictDialogFragment.newInstance(task.id, task.dstRootId, srcPath, dstPath)
            .show(parentFragmentManager, "conflict")
    }

    /** 顶栏传输列表入口角标：有进行中/冲突任务时显示数量 */
    private fun updateBadge() {
        val mgr = operationManager()
        val active = mgr.snapshot().count {
            it.state == TaskState.RUNNING || it.state == TaskState.AWAITING_CONFLICT
        }
        if (active > 0) {
            transferBadge.visibility = View.VISIBLE
            transferBadge.text = getString(R.string.file_op_transfer_list_badge, active)
        } else {
            transferBadge.visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        operationManager().addListener(fileOpListener)
        updateBadge()
        if (::adapter.isInitialized && currentRoot != null) {
            if (thumbnailLoader == null) {
                thumbnailLoader = createThumbnailLoader()
                adapter.setThumbnailLoader(thumbnailLoader)
            }
            // 从播放器返回时重新绑定可见行，恢复被 onPause 取消的缩略图请求。
            adapter.notifyDataSetChanged()
        }
        if (refreshAfterTransferList) {
            refreshAfterTransferList = false
            deletionRefreshGate.consume()
            loadCurrentDir()
        } else if (deletionRefreshGate.consume()) {
            loadCurrentDir()
        }
    }

    private fun consumeDeletionRefresh() {
        if (isResumed && deletionRefreshGate.consume()) {
            loadCurrentDir()
        }
    }

    override fun onPause() {
        // 进入播放器或后台时释放独占 headless 实例，避免与播放时间线争用全局资源。
        thumbnailLoader?.closeAndWait(BROWSER_THUMBNAIL_CLOSE_WAIT_MS)
        thumbnailLoader = null
        operationManager().removeListener(fileOpListener)
        super.onPause()
    }

    // 批量删除确认
    private fun confirmBatchDelete() {
        val selected = adapter.getSelectedEntries()
        if (selected.isEmpty()) {
            toast(R.string.browser_empty)
            return
        }
        val root = currentRoot ?: return
        val directoryPath = currentSmbPath()
        val targets = selected.map { (entry, _) ->
            val fullPath = joinBrowserPath(directoryPath, entry.name)
            val plan = recycleBinManager.planDelete(root, fullPath, entry.isDirectory)
            BatchDeleteTarget(
                rootId = root.id,
                fullPath = fullPath,
                isDirectory = entry.isDirectory,
                displayName = entry.name,
                deleteMode = plan.mode,
                trashRelativePath = plan.trashRelativePath,
            )
        }
        val request = directoryActionGate.nextRequest()
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_batch_delete_title)
            .setMessage(
                buildBatchDeleteMessage(
                    targets,
                    deleteSizeText(totalSize = null, calculating = true)
                )
            )
            .setPositiveButton(R.string.browser_menu_delete) { _, _ ->
                doBatchDelete(targets)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        var sizeJob: Job? = null
        dialog.setOnDismissListener { sizeJob?.cancel() }
        dialog.show()
        val deleteButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        deleteButton.isEnabled = false
        sizeJob = viewLifecycleOwner.lifecycleScope.launch {
            val totalSize = withContext(Dispatchers.IO) {
                calculateSelectedTotalSize(root, directoryPath, selected)
            }
            if (!dialog.isShowing || !directoryActionGate.isCurrent(request)) return@launch
            dialog.setMessage(buildBatchDeleteMessage(
                targets,
                deleteSizeText(totalSize, calculating = false)
            ))
            deleteButton.isEnabled = true
        }
    }

    private suspend fun calculateSelectedTotalSize(
        root: SmbRoot,
        directoryPath: String,
        selected: List<Pair<SmbEntry, Int>>
    ): Long? {
        var total = 0L
        for ((entry, _) in selected) {
            val fullPath = if (directoryPath.isEmpty()) entry.name
                           else "$directoryPath/${entry.name}"
            val itemSize = repo.calculateTotalSize(root.id, fullPath, entry.isDirectory)
                ?: return null
            total = try {
                Math.addExact(total, itemSize)
            } catch (_: ArithmeticException) {
                return null
            }
        }
        return total
    }

    // 逐项删除：成功移除，失败（含 FILE_IN_USE）保留并收集
    private fun doBatchDelete(
        targets: List<BatchDeleteTarget>,
    ) {
        viewLifecycleOwner.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                BatchDeleteExecutor { target ->
                    recycleBinManager.execute(
                        target.rootId,
                        target.fullPath,
                        target.isDirectory,
                        target.deleteMode,
                        target.trashRelativePath
                    )
                }.execute(targets)
            }
            // 删除完成后立即刷新真实目录，不依赖结果弹窗再次确认。
            exitSelectionMode()
            loadCurrentDir()
            // 显示结果摘要
            val msg = if (result.failed.isEmpty()) {
                getString(R.string.browser_batch_result, result.successCount, 0)
            } else {
                val failInfo = result.failed.joinToString("\n") { item ->
                    val errName = when (item.code) {
                        SmbErrorCode.FILE_IN_USE -> getString(R.string.browser_delete_in_use)
                        else -> "${getString(R.string.browser_op_failed)} (${item.code})"
                    }
                    "${item.target.displayName}: $errName"
                }
                "${getString(R.string.browser_batch_result, result.successCount, result.failed.size)}\n$failInfo"
            }
            AlertDialog.Builder(requireContext())
                .setMessage(msg)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    // 属性对话框：显示大小/修改时间/完整路径/类型
    private fun showPropertiesDialog(root: SmbRoot, entry: SmbEntry) {
        val request = directoryActionGate.nextRequest()
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        viewLifecycleOwner.lifecycleScope.launch {
            val stat = withContext(Dispatchers.IO) { repo.stat(root.id, fullPath) }
            if (!directoryActionGate.isCurrent(request)) return@launch
            val sizeStr = if (stat != null) formatSize(stat.size) else getString(R.string.browser_err_unknown)
            val modStr = if (stat != null && stat.mtime > 0)
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(stat.mtime * 1000))
            else "-"
            val typeStr = when {
                entry.isDirectory -> getString(R.string.browser_type_directory)
                entry.isVideo() -> getString(R.string.browser_type_video)
                else -> getString(R.string.browser_type_file)
            }
            val canHash = !entry.isDirectory
            val unknownHash = getString(R.string.browser_props_sha256_unknown)
            fun renderMessage(sha256: String?) = buildString {
                append("${getString(R.string.browser_props_type)}: $typeStr\n")
                append("${getString(R.string.browser_props_size)}: $sizeStr\n")
                append("${getString(R.string.browser_props_modified)}: $modStr\n")
                append("${getString(R.string.browser_props_path)}: ${root.share}/$fullPath")
                if (canHash) {
                    append("\n${getString(R.string.browser_props_sha256)}: ${sha256 ?: unknownHash}")
                }
            }
            val builder = AlertDialog.Builder(requireContext())
                .setTitle(entry.name)
                .setMessage(renderMessage(null))
                .setPositiveButton(
                    if (canHash) R.string.browser_props_sha256_calculate else android.R.string.ok,
                    null
                )
            if (canHash) {
                builder.setNegativeButton(android.R.string.cancel, null)
            }
            val dialog = builder.create()
            dialog.setOnShowListener {
                if (!canHash) return@setOnShowListener
                val hashButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                hashButton.setOnClickListener {
                    hashButton.isEnabled = false
                    hashButton.text = getString(R.string.browser_props_sha256_calculating)
                    viewLifecycleOwner.lifecycleScope.launch {
                        val sha256 = withContext(Dispatchers.IO) { repo.sha256(root.id, fullPath) }
                        if (!dialog.isShowing) return@launch
                        dialog.setMessage(renderMessage(sha256))
                        hashButton.isEnabled = true
                        hashButton.text = getString(android.R.string.ok)
                        hashButton.setOnClickListener { dialog.dismiss() }
                    }
                }
            }
            dialog.show()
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
                if (!SmbPathPolicy.isValidName(newName)) {
                    toast(R.string.browser_invalid_name)
                    return@setPositiveButton
                }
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
                if (!SmbPathPolicy.isValidName(name)) {
                    toast(R.string.browser_invalid_name)
                    return@setPositiveButton
                }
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
        val request = directoryActionGate.nextRequest()
        val fullPath = if (currentSmbPath().isEmpty()) entry.name
                       else "${currentSmbPath()}/${entry.name}"
        val plan = recycleBinManager.planDelete(root, fullPath, entry.isDirectory)
        val mode = plan.mode
        val warning = if (mode == DeleteMode.RECYCLABLE) R.string.browser_delete_recyclable_warning
                      else R.string.browser_delete_permanent_warning
        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.browser_delete_title)
            .setMessage(buildDeleteMessage(
                root,
                entry,
                fullPath,
                warning,
                deleteSizeText(totalSize = null, calculating = true)
            ))
            .setPositiveButton(R.string.browser_menu_delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    val code = withContext(Dispatchers.IO) { recycleBinManager.execute(plan) }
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
            .create()
        var sizeJob: Job? = null
        dialog.setOnDismissListener { sizeJob?.cancel() }
        dialog.show()
        val deleteButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        deleteButton.isEnabled = false
        sizeJob = viewLifecycleOwner.lifecycleScope.launch {
            val totalSize = withContext(Dispatchers.IO) {
                repo.calculateTotalSize(root.id, fullPath, entry.isDirectory)
            }
            if (!dialog.isShowing || !directoryActionGate.isCurrent(request)) return@launch
            dialog.setMessage(buildDeleteMessage(
                root,
                entry,
                fullPath,
                warning,
                deleteSizeText(totalSize, calculating = false)
            ))
            deleteButton.isEnabled = true
        }
    }

    private fun buildDeleteMessage(
        root: SmbRoot,
        entry: SmbEntry,
        fullPath: String,
        warning: Int,
        sizeText: String
    ): String = buildString {
        append(getString(R.string.browser_delete_confirm, entry.name))
        append('\n')
        append("${root.share}/$fullPath")
        append('\n')
        append(getString(R.string.browser_delete_total_size, sizeText))
        append('\n')
        append(getString(warning))
    }

    private fun buildBatchDeleteMessage(targets: List<BatchDeleteTarget>, sizeText: String): String = buildString {
        append(getString(R.string.browser_batch_delete_confirm, targets.size))
        append('\n')
        append(getString(R.string.browser_delete_total_size, sizeText))
        append('\n')
        val modes = targets.map { it.deleteMode }.toSet()
        val warning = when {
            modes.size > 1 -> R.string.browser_batch_delete_mixed_warning
            DeleteMode.RECYCLABLE in modes -> R.string.browser_batch_delete_recyclable_warning
            else -> R.string.browser_batch_delete_permanent_warning
        }
        append(getString(warning))
    }

    private fun deleteSizeText(totalSize: Long?, calculating: Boolean): String = when {
        calculating -> getString(R.string.browser_delete_size_calculating)
        totalSize != null -> formatSize(totalSize)
        else -> getString(R.string.browser_delete_size_unknown)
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
        saveScrollPosition()
        currentRoot = root
        pathSegments.clear()
        pathSegments.add(root.displayName)
        updateBreadcrumb()
        setFolderActionsVisible(true)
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
                saveScrollPosition()
                pathSegments.removeAt(pathSegments.lastIndex)
                updateBreadcrumb()
                resetSearch()
                loadCurrentDir()
                true
            }
            BrowserBackAction.ROOT_LIST -> {
                saveScrollPosition()
                currentRoot = null
                pathSegments.clear()
                loadRootList()
                true
            }
            BrowserBackAction.FINISH -> {
                // 顶层仍有未粘贴的剪贴板时，Back 先取消粘贴，不退出浏览器
                if (clipboard != null) {
                    exitPasteMode()
                    true
                } else {
                    false
                }
            }
        }
    }

    // 应用当前搜索过滤（query + type）到已加载目录项
    // 先排序后过滤，保证过滤结果顺序稳定
    // 排序字段/方向/自然排序从 ViewSortSettings 读取（按 rootId 隔离）
    private fun applyFilter(restoreScroll: Boolean = false) {
        val rid = currentRoot?.id ?: 0L
        val locationKey = BrowserLocationKey.of(rid, currentSmbPath())
        val field = ViewSortSettings.getSortField(requireContext(), rid)
        val dir = ViewSortSettings.getSortDir(requireContext(), rid)
        val natural = ViewSortSettings.isNaturalSort(requireContext(), rid)
        val showHidden = ViewSortSettings.isShowHidden(requireContext(), rid)
        val visible = if (showHidden) currentEntries else currentEntries.filter { !it.name.startsWith(".") }
        val sorted = SortManager.sort(visible, field, dir, naturalSort = natural)
        val filtered = SearchFilter.filter(sorted, currentQuery, currentTypeFilter)
        adapter.submit(
            filtered,
            currentRoot?.let { BrowserThumbnailContext(it.id, currentSmbPath()) }
        )
        applyViewMode(rid)
        if (restoreScroll) restoreScrollPosition(locationKey)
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

    private fun currentLocationKey(): BrowserLocationKey =
        BrowserLocationKey.of(currentRoot?.id ?: 0L, currentSmbPath())

    private fun saveScrollPosition() {
        saveScrollPosition(currentLocationKey())
    }

    private fun saveScrollPosition(key: BrowserLocationKey) {
        if (!::recycler.isInitialized || !::adapter.isInitialized) return
        val layoutManager = recycler.layoutManager as? LinearLayoutManager ?: return
        val firstPosition = layoutManager.findFirstVisibleItemPosition()
        if (firstPosition == RecyclerView.NO_POSITION) return
        val entry = adapter.entryAt(firstPosition) ?: return
        val itemView = layoutManager.findViewByPosition(firstPosition) ?: return
        scrollMemory.save(
            key,
            BrowserScrollAnchor(
                entryName = entry.name,
                isDirectory = entry.isDirectory,
                fallbackPosition = firstPosition,
                topOffsetPx = itemView.top - recycler.paddingTop,
            )
        )
    }

    private fun restoreScrollPosition(key: BrowserLocationKey) {
        val anchor = scrollMemory.get(key) ?: return
        recycler.post {
            if (!isAdded || view == null || currentLocationKey() != key) return@post
            val layoutManager = recycler.layoutManager as? LinearLayoutManager ?: return@post
            val target = scrollMemory.resolvePosition(anchor, adapter.snapshot())
            layoutManager.scrollToPositionWithOffset(target, anchor.topOffsetPx)
        }
    }

    private fun setFolderActionsVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.GONE
        btnNewFolder.visibility = visibility
        btnRefresh.visibility = visibility
    }

    // 计算当前 SMB 路径（pathSegments[1..] 拼接，不含 root prefix）
    private fun currentSmbPath(): String {
        return if (pathSegments.size <= 1) ""
               else pathSegments.subList(1, pathSegments.size).joinToString("/")
    }

    override fun onDestroyView() {
        saveScrollPosition()
        directoryLoadGate.invalidate()
        invalidateArchivePreflight()
        thumbnailLoader?.close()
        thumbnailLoader = null
        folderCountLoader?.close()
        folderCountLoader = null
        if (::recycler.isInitialized) recycler.adapter = null
        super.onDestroyView()
    }

    private fun createThumbnailLoader(): BrowserVideoThumbnailLoader =
        BrowserVideoThumbnailLoader(
            MpvHeadlessFilmstripFrameSource(requireContext().applicationContext)
        )

    private fun createFolderCountLoader(): BrowserFolderCountLoader =
        BrowserFolderCountLoader(
            source = { rootId, path ->
                when (val result = repo.listDir(rootId, path)) {
                    is SmbRepository.ListResult.Success -> result.entries.size
                    is SmbRepository.ListResult.Error -> null
                }
            }
        )

    companion object {
        private const val BROWSER_THUMBNAIL_CLOSE_WAIT_MS = 2_000L
    }

    private fun updateBreadcrumb() {
        breadcrumb.setSegments(pathSegments.toList())
        (requireActivity() as? AppCompatActivity)?.supportActionBar?.title =
            if (pathSegments.size <= 1) pathSegments.getOrElse(0) { getString(R.string.browser_root_name) }
            else pathSegments.last()
        // 粘贴模式：导航改变目标目录时同步更新目的地标签
        refreshPasteBar()
    }

    private fun showEmpty(msg: String?) {
        if (msg != null) {
            emptyState.visibility = View.VISIBLE
            (emptyState as? android.widget.TextView)?.text = msg
        } else {
            emptyState.visibility = View.GONE
        }
    }

    /** 目录地址已切换时立刻清除旧列表，避免面包屑和文件列表指向不同目录。 */
    private fun clearPendingDirectoryEntries(locationKey: BrowserLocationKey? = null) {
        currentEntries = emptyList()
        adapter.submit(emptyList())
        locationKey?.let { applyViewMode(it.rootId) }
        showEmpty(null)
    }

    private fun errorMessage(code: Int): String = when (code) {
        SmbErrorCode.NOT_FOUND -> getString(R.string.browser_err_not_found)
        SmbErrorCode.AUTH_FAILED -> getString(R.string.browser_err_auth)
        SmbErrorCode.PERMISSION_DENIED -> getString(R.string.browser_err_permission)
        SmbErrorCode.TIMEOUT -> getString(R.string.browser_err_timeout)
        SmbErrorCode.NETWORK -> getString(R.string.browser_err_network)
        SmbErrorCode.PROTOCOL -> getString(R.string.browser_err_protocol)
        SmbErrorCode.NATIVE_UNAVAILABLE -> getString(R.string.browser_err_native_smb)
        else -> "${getString(R.string.browser_err_unknown)} ($code)"
    }
}
