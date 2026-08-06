package `is`.xyz.mpv.smb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class SmbSafetySourceContractTest {
    @Test
    fun `native password bridge wipes the JNI input and its mutable copy`() {
        val root = Path.of("src/main/jni")
        val main = String(Files.readAllBytes(root.resolve("main.cpp")), Charsets.UTF_8)
        val bridge = String(Files.readAllBytes(root.resolve("archive_7zip_bridge.cpp")), Charsets.UTF_8)
        assertTrue(main.contains("archive_password_from_java"))
        assertTrue(main.contains("ReleaseCharArrayElements(value, chars, 0)"))
        assertFalse(bridge.contains("const std::vector<wchar_t> value = make_password(password)"))
        assertTrue(bridge.contains("std::fill(value.begin(), value.end(), static_cast<wchar_t>(0))"))
    }

    @Test
    fun `native SMB path policy rejects reserved characters and unsafe components`() {
        val source = String(
            Files.readAllBytes(Path.of("src/main/jni/smb_stream.cpp")),
            Charsets.UTF_8
        )
        assertTrue(source.contains("*cursor == ':'"))
        assertTrue(source.contains("archive_utf8_component_is_safe"))
        assertTrue(source.contains("length > 255"))
        assertTrue(source.contains("segment[length - 1] == '.'"))
        assertTrue(source.contains("length == 0"))
    }
}
