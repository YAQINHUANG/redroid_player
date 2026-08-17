package `is`.xyz.mpv.smb

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbConfigWiringTest {

    private val activitySource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/SmbConfigActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/SmbConfigActivity.kt")
        ).first { it.isFile }.readText()
    }

    private val layoutSource: String by lazy {
        sequenceOf(
            File("src/main/res/layout/activity_smb_config.xml"),
            File("app/src/main/res/layout/activity_smb_config.xml")
        ).first { it.isFile }.readText()
    }

    private val baseViewSource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/BaseMPVView.kt"),
            File("app/src/main/java/is/xyz/mpv/BaseMPVView.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `配置界面读写共享内根子路径并在保存前规范化`() {
        assertTrue(layoutSource.contains("@+id/subpathEdit"))
        assertTrue(activitySource.contains("findViewById(R.id.subpathEdit)"))
        assertTrue(activitySource.contains("SmbPathPolicy.normalizeSubpath"))
        assertTrue(activitySource.contains("subpath = subpath"))
        assertTrue(activitySource.contains("MPVLib.smbAddRoot"))
    }

    @Test
    fun `保存配置通过协调器在IO线程更新Native根并处理失败返回码`() {
        assertTrue(activitySource.contains("withContext(Dispatchers.IO)"))
        assertTrue(activitySource.contains("SmbConfigWriteCoordinator"))
        assertTrue(activitySource.contains("MPVLib.smbAddRoot("))
        assertTrue(activitySource.contains("SmbConfigApplyException"))
        assertTrue(activitySource.contains("catch (e: LinkageError)"))
        assertTrue(activitySource.contains("smb_save_failed_native"))
    }

    @Test
    fun `播放器配置加载不得在UI线程runBlocking等待Native根`() {
        assertTrue(baseViewSource.contains("suspend fun initialize("))
        assertTrue(baseViewSource.contains("withContext(Dispatchers.IO)"))
        assertTrue(baseViewSource.contains("SmbConfigRuntimeGate.withExclusive"))
        assertTrue(!baseViewSource.contains("runBlocking"))
    }
}
