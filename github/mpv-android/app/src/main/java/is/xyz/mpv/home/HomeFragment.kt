package `is`.xyz.mpv.home

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import `is`.xyz.mpv.MPVActivity
import `is`.xyz.mpv.R
import `is`.xyz.mpv.FilePickerActivity
import `is`.xyz.mpv.browser.FileBrowserActivity
import `is`.xyz.mpv.data.dao.ManualQuickAccessDao
import `is`.xyz.mpv.data.dao.ManualRecentDao
import `is`.xyz.mpv.data.entity.QuickAccessEntity
import `is`.xyz.mpv.data.entity.RecentEntity
import `is`.xyz.mpv.data.RecentPlaybackRecorder
import `is`.xyz.mpv.smb.SmbUriBuilder
import `is`.xyz.mpv.settings.PathRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 屏① 文件首页：快速访问区 + 浏览 NAS 入口 + 最近播放区
// 快速访问由 FileBrowserFragment 长按"添加书签"写入，此处展示并单击跳转
// 最近播放由 MPVActivity 播放结束后写入，此处展示并单击续播
class HomeFragment : Fragment() {
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: QuickAccessAdapter
    private lateinit var emptyState: View

    private lateinit var recentRecycler: RecyclerView
    private lateinit var recentAdapter: RecentAdapter
    private lateinit var recentEmptyState: View

    // DEF-01：本地选择器是结果型入口，picked 路径必须接回播放，否则选完无反应。
    private val localPickLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == AppCompatActivity.RESULT_OK) {
            val path = result.data?.getStringExtra("path")
            if (!path.isNullOrBlank() && !path.contains('\u0000')) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.fromFile(File(path))).apply {
                    setClass(requireContext(), MPVActivity::class.java)
                    putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
                }
                (requireActivity() as HomeActivity).launchPlayback(intent)
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_home, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        recycler = view.findViewById(R.id.quickAccessList)
        emptyState = view.findViewById(R.id.emptyState)
        adapter = QuickAccessAdapter { item -> onQuickAccessClick(item) }
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter

        recentRecycler = view.findViewById(R.id.recentList)
        recentEmptyState = view.findViewById(R.id.recentEmptyState)
        recentAdapter = RecentAdapter { item -> onRecentClick(item) }
        recentRecycler.layoutManager = LinearLayoutManager(requireContext())
        recentRecycler.adapter = recentAdapter

        view.findViewById<View>(R.id.btnBrowseLocal).setOnClickListener {
            localPickLauncher.launch(Intent(requireContext(), FilePickerActivity::class.java).apply {
                putExtra("skip", FilePickerActivity.FILE_PICKER)
            })
        }
        view.findViewById<View>(R.id.btnBrowseNas).setOnClickListener {
            startActivity(Intent(requireContext(), FileBrowserActivity::class.java))
        }
        view.findViewById<View>(R.id.btnManage).setOnClickListener {
            startActivity(Intent(requireContext(), QuickAccessManageActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        loadQuickAccess()
        loadRecent()
    }

    private fun loadQuickAccess() {
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = ManualQuickAccessDao(requireContext())
            val items = withContext(Dispatchers.IO) { dao.getAll() }
            adapter.submit(items)
            emptyState.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun loadRecent() {
        viewLifecycleOwner.lifecycleScope.launch {
            val dao = ManualRecentDao(requireContext())
            val items = withContext(Dispatchers.IO) { dao.getRecent(20) }
            recentAdapter.submit(items)
            recentEmptyState.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    // 单击快速访问项：视频直接播放，文件夹打开浏览器定位到该路径
    private fun onQuickAccessClick(item: QuickAccessEntity) {
        when (item.type) {
            "smb_video" -> {
                val rootId = item.rootId ?: return
                val uri = SmbUriBuilder.build(rootId, item.path)
                val intent = Intent(requireContext(), MPVActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse(uri)
                    putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
                }
                (requireActivity() as HomeActivity).launchPlayback(intent)
            }
            "local_video" -> {
                // 本地视频：item.path 是完整 file:///content:// URI（FavoriteController.parsePath 直接存原 path）
                val intent = Intent(requireContext(), MPVActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse(item.path)
                    putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
                }
                (requireActivity() as HomeActivity).launchPlayback(intent)
            }
            "smb_dir" -> {
                val intent = Intent(requireContext(), FileBrowserActivity::class.java).apply {
                    putExtra(FileBrowserActivity.EXTRA_ROOT_ID, item.rootId)
                    putExtra(FileBrowserActivity.EXTRA_INITIAL_PATH, item.path)
                }
                startActivity(intent)
            }
        }
    }

    // 单击最近播放项：直接播放该 URI
    private fun onRecentClick(item: RecentEntity) {
        val scheme = Uri.parse(item.uri).scheme
        val valid = scheme in setOf("nassmb", "file", "content") &&
            !PathRedactor.containsCredentials(item.uri)
        if (!valid) {
            AlertDialog.Builder(requireContext())
                .setMessage(R.string.home_recent_invalid)
                .setPositiveButton(R.string.home_recent_remove) { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            RecentPlaybackRecorder(ManualRecentDao(requireContext())).deleteByUri(item.uri)
                        }
                        loadRecent()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        val intent = Intent(requireContext(), MPVActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(item.uri)
            putExtra(MPVActivity.EXTRA_FOREGROUND_PLAYBACK_REQUEST, true)
        }
        (requireActivity() as HomeActivity).launchPlayback(intent)
    }
}
