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

    @Test
    fun `配置界面读写共享内根子路径并在保存前规范化`() {
        assertTrue(layoutSource.contains("@+id/subpathEdit"))
        assertTrue(activitySource.contains("findViewById(R.id.subpathEdit)"))
        assertTrue(activitySource.contains("SmbPathPolicy.normalizeSubpath"))
        assertTrue(activitySource.contains("subpath = subpath"))
        assertTrue(activitySource.contains("MPVLib.smbAddRoot"))
    }

    @Test
    fun `保存配置在IO线程更新Native根并处理失败返回码`() {
        assertTrue(activitySource.contains("val nativeResult = withContext(Dispatchers.IO)"))
        assertTrue(activitySource.contains("MPVLib.smbAddRoot("))
        assertTrue(activitySource.contains("if (nativeResult != 0)"))
        assertTrue(activitySource.contains("smb_save_failed_native"))
    }
}
