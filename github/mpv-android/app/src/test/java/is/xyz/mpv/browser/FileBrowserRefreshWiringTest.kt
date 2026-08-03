package `is`.xyz.mpv.browser

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileBrowserRefreshWiringTest {

    private val fragmentSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt"),
            File("app/src/main/java/is/xyz/mpv/browser/FileBrowserFragment.kt")
        ).first { it.isFile }.readText()
    }

    private val layoutSource: String by lazy {
        sequenceOf(
            File("src/main/res/layout/fragment_file_browser.xml"),
            File("app/src/main/res/layout/fragment_file_browser.xml")
        ).first { it.isFile }.readText()
    }

    private val stringsSource: String by lazy {
        sequenceOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `传输终态接线只刷新受影响的当前目录`() {
        assertTrue(fragmentSource.contains("BrowserTransferRefreshPolicy.shouldRefresh"))
        assertTrue(fragmentSource.contains("transferStates[snapshot.id]"))
        assertTrue(fragmentSource.contains("loadCurrentDir()"))
    }

    @Test
    fun `目录异步结果必须经过加载代次校验`() {
        assertTrue(fragmentSource.contains("BrowserDirectoryLoadGate"))
        assertTrue(fragmentSource.contains("directoryLoadGate.nextRequest()"))
        assertTrue(fragmentSource.contains("directoryLoadGate.isCurrent(request)"))
        assertTrue(fragmentSource.contains("directoryLoadGate.invalidate()"))
    }

    @Test
    fun `文件夹显示手动刷新按钮并直接重新加载当前目录`() {
        assertTrue(fragmentSource.contains("btnRefresh"))
        assertTrue(fragmentSource.contains("btnRefresh.setOnClickListener { loadCurrentDir() }"))
        assertTrue(fragmentSource.contains("setFolderActionsVisible"))
        assertTrue(layoutSource.contains("android:id=\"@+id/btnRefresh\""))
        assertTrue(layoutSource.contains("@drawable/ic_refresh_24dp"))
        assertTrue(layoutSource.contains("@string/browser_refresh"))
        assertTrue(stringsSource.contains("<string name=\"browser_refresh\">刷新</string>"))
    }

    @Test
    fun `搜索输入框与等权占位共同分配剩余宽度`() {
        assertTrue(layoutSource.contains("android:id=\"@+id/searchInputSpacer\""))
        assertTrue(layoutSource.contains("android:id=\"@+id/searchInput\""))
        assertTrue(layoutSource.contains("android:layout_weight=\"1\""))
        assertTrue(layoutSource.contains("@string/browser_search_scope"))
        assertTrue(layoutSource.contains("@+id/btnFilterVideo"))
    }

    @Test
    fun `浏览错误码必须显示稳定的认证权限超时网络协议消息`() {
        assertTrue(fragmentSource.contains("SmbErrorCode.AUTH_FAILED -> getString(R.string.browser_err_auth)"))
        assertTrue(fragmentSource.contains("SmbErrorCode.PERMISSION_DENIED -> getString(R.string.browser_err_permission)"))
        assertTrue(fragmentSource.contains("SmbErrorCode.TIMEOUT -> getString(R.string.browser_err_timeout)"))
        assertTrue(fragmentSource.contains("SmbErrorCode.NETWORK -> getString(R.string.browser_err_network)"))
        assertTrue(fragmentSource.contains("SmbErrorCode.PROTOCOL -> getString(R.string.browser_err_protocol)"))
        assertTrue(stringsSource.contains("<string name=\"browser_err_timeout\">"))
        assertTrue(stringsSource.contains("<string name=\"browser_err_protocol\">"))
    }
}
