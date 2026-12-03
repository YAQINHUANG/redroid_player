package `is`.xyz.mpv.smb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class SmbSafetySourceContractTest {

    private fun source(path: String): String = String(
        Files.readAllBytes(Path.of(path)),
        Charsets.UTF_8
    ).replace("\r\n", "\n")

    @Test
    fun `native password bridge wipes the JNI input and its mutable copy`() {
        val main = source("src/main/jni/main.cpp")
        val bridge = source("src/main/jni/archive_7zip_bridge.cpp")
        assertTrue(main.contains("archive_password_from_java"))
        assertTrue(main.contains("ReleaseCharArrayElements(value, chars, 0)"))
        assertFalse(bridge.contains("const std::vector<wchar_t> value = make_password(password)"))
        assertTrue(bridge.contains("std::fill(value.begin(), value.end(), static_cast<wchar_t>(0))"))
    }

    @Test
    fun `native SMB path policy rejects reserved characters and unsafe components`() {
        val stream = source("src/main/jni/smb_stream.cpp")
        val pathGuard = source("src/main/jni/smb_root_path_guard.cpp")
        assertTrue(pathGuard.contains("*cursor == ':'"))
        assertTrue(pathGuard.contains("archive_utf8_component_is_safe"))
        assertTrue(pathGuard.contains("length > 255"))
        assertTrue(pathGuard.contains("segment[length - 1] == '.'"))
        assertTrue(pathGuard.contains("length == 0"))
        assertTrue(stream.contains("smb_is_safe_relative_path"))
    }

    @Test
    fun `storage identity keeps the SMB share root as an empty relative path`() {
        val stream = source("src/main/jni/smb_stream.cpp")
        assertTrue(stream.contains("const std::string root_path = cfg.subpath;"))
        assertFalse(stream.contains("cfg.subpath.empty() ? \".\" : cfg.subpath"))
    }

    @Test
    fun `browser native operations initialize the local recovery directory`() {
        val app = source("src/main/java/is/xyz/mpv/MpvApp.kt")
        val nativeApi = source("src/main/java/is/xyz/mpv/smb/SmbNative.kt")
        val mpvLib = source("src/main/java/is/xyz/mpv/MPVLib.kt")
        val native = source("src/main/jni/main.cpp")
        assertTrue(mpvLib.contains("external fun smbSetRecoveryDirectory(appctx: Context): Int"))
        assertTrue(app.contains("applicationContextInstance = applicationContext"))
        assertTrue(nativeApi.contains("MPVLib.smbSetRecoveryDirectory(context)"))
        assertTrue(nativeApi.contains("if (!ensureRecoveryDirectory()) return SmbErrorCode.PROTOCOL"))
        assertTrue(native.contains("jni_func(jint, smbSetRecoveryDirectory"))
        assertTrue(native.contains("set_recovery_directory(env, jappctx)"))
    }

    @Test
    fun `archive JNI declaration keeps the change time array in C linkage`() {
        val native = source("src/main/jni/main.cpp")
        assertTrue(
            native.split("jlongArray jmtimeTicks, jlongArray jchangeTimeTicks").size - 1 >= 2
        )
    }

    @Test
    fun `7zip input seek accepts an omitted output position`() {
        val bridge = source("src/main/jni/archive_7zip_bridge.cpp")
        assertFalse(bridge.contains("if (!newPosition) return E_INVALIDARG"))
        assertTrue(
            bridge.contains(
                "if (code == ARCHIVE_REMOTE_OK && newPosition) *newPosition = position"
            )
        )
    }

    @Test
    fun `SMB archive write handles request read attributes for transaction stat`() {
        val stream = source("src/main/jni/smb_stream.cpp")
        assertTrue(
            stream.contains(
                "SMB2_FILE_WRITE_DATA | SMB2_FILE_WRITE_EA | SMB2_FILE_WRITE_ATTRIBUTES |\n" +
                    "            SMB2_FILE_READ_ATTRIBUTES"
            )
        )
    }
}
