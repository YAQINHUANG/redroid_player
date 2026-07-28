package `is`.xyz.mpv.smb

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbNativeSafetyWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/jni/smb_stream.cpp"),
            File("app/src/main/jni/smb_stream.cpp"),
            File("../src/main/jni/smb_stream.cpp")
        ).first { it.isFile }.readText()
    }

    private val activitySource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVActivity.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `URI解码必须携带目标容量并检查失败`() {
        assertTrue(source.contains("size_t dst_capacity"))
        assertTrue(
            source.contains(
                "url_decode(decoded_uri, sizeof(decoded_uri), uri)"
            )
        )
        assertTrue(source.contains("if (!url_decode("))
        assertFalse(source.contains("url_decode(decoded_uri, uri)"))
    }

    @Test
    fun `活跃播放路径只允许主播放器按所有者写入`() {
        assertFalse(source.contains("g_active_play_uri = decoded_uri"))
        assertFalse(source.contains("简单清除——同时刻只有一个活跃播放"))
        assertTrue(source.contains("smb_set_active_play_path"))
        assertTrue(source.contains("g_active_play_owner"))
        assertTrue(
            activitySource.contains(
                "MPVLib.smbSetActivePlayPath(activePlaybackOwnerId"
            )
        )
    }

    @Test
    fun `覆盖复制必须先备份目标并在落位失败时回滚`() {
        assertTrue(source.contains("SMB_COPY_BAK_SUFFIX"))
        assertTrue(
            source.contains(
                "smb2_rename(dst_ctx, dst_smb.c_str(), bak_smb.c_str())"
            )
        )
        assertTrue(
            source.contains(
                "smb2_rename(dst_ctx, bak_smb.c_str(), dst_smb.c_str())"
            )
        )
        assertFalse(
            source.contains(
                "smb2_unlink(dst_ctx, dst_smb.c_str());  /* 忽略不存在错误 */"
            )
        )
    }

    @Test
    fun `外部SMB播放路径必须拒绝父目录穿越`() {
        assertTrue(source.contains("is_safe_smb_relative_path"))
        assertTrue(source.contains("unsafe SMB path"))
    }

    @Test
    fun `Native路径策略必须直接拒绝反斜杠`() {
        val helper = source.substring(
            source.indexOf("static bool is_safe_smb_relative_path"),
            source.indexOf("static bool validate_operation_path")
        )
        assertTrue(helper.contains("if (*cursor == '\\\\')"))
        assertTrue(helper.contains("if (*cursor == '\\0' || *cursor == '/')"))
    }

    @Test
    fun `Native注册根时必须校验子路径`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("is_safe_smb_relative_path(subpath)"))
    }

    @Test
    fun `Native更新根配置必须失效旧浏览会话`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("invalidate_browse_session(rootId)"))
    }

    @Test
    fun `Native临时文件清理失败不得静默吞掉`() {
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        assertTrue(copyBody.contains("int cleanup_rc = smb2_unlink"))
        assertTrue(copyBody.contains("temp cleanup failed path='"))
        assertTrue(copyBody.contains("copy cleanup stale tmp"))
    }

    @Test
    fun `Native拷贝日志必须带任务序号和单调时间`() {
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        assertTrue(copyBody.contains("g_copy_sequence"))
        assertTrue(copyBody.contains("copy end id=%llu"))
        assertTrue(copyBody.contains("start_ms=%lld"))
    }

    @Test
    fun `SMB读取期间必须持有cookie锁直到pread结束`() {
        val readBody = source.substring(
            source.indexOf("static int64_t smb_read_cb"),
            source.indexOf("static int64_t smb_seek_cb")
        )
        assertTrue(
            "close 回调不得在 smb2_pread 使用连接时销毁 cookie",
            readBody.contains("int n = smb2_pread(\n            c->smb2")
        )
        assertTrue(
            readBody.contains(
                "c->offset += n;\n        pthread_mutex_unlock(&c->mutex);"
            )
        )
    }
}
