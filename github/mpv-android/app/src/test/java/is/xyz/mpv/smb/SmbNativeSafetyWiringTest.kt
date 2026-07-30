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

    private val mainSource: String by lazy {
        sequenceOf(
            File("src/main/jni/main.cpp"),
            File("app/src/main/jni/main.cpp"),
            File("../src/main/jni/main.cpp")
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
    fun `Native重复根配置不得失效会话且失效必须在根锁外执行`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("bool config_changed"))
        assertTrue(addRootBody.contains("same_root_config"))
        val unlockIndex = addRootBody.indexOf("pthread_mutex_unlock(&g_roots_mutex)")
        val invalidateIndex = addRootBody.indexOf("invalidate_browse_session(rootId)")
        assertTrue(unlockIndex >= 0)
        assertTrue(invalidateIndex > unlockIndex)
        assertTrue(addRootBody.contains("if (config_changed)"))
    }

    @Test
    fun `Native临时文件清理失败不得静默吞掉`() {
        val cleanupBody = source.substring(
            source.indexOf("static bool cleanup_copy_temp"),
            source.indexOf("char *smb_sha256")
        )
        assertTrue(cleanupBody.contains("int cleanup_rc = smb2_unlink"))
        assertTrue(cleanupBody.contains("copy temp cleanup failed path='"))
        assertTrue(cleanupBody.contains("TEMP_CLEANUP_FAILED"))
        val copyBody = source.substring(source.indexOf("int smb_copy_file"))
        assertTrue(copyBody.contains("copy cleanup stale tmp"))
    }

    @Test
    fun `Native复制中断后必须用新目标会话清理临时文件`() {
        val helperStart = source.indexOf("static bool cleanup_copy_temp")
        assertTrue(helperStart >= 0)
        val helper = source.substring(
            helperStart,
            source.indexOf("int smb_copy_file")
        )
        assertTrue(helper.contains("copy_connect(dst_cfg, dst_root_id)"))
        assertTrue(helper.contains("smb2_unlink(cleanup_ctx, tmp_path.c_str())"))
        assertTrue(helper.contains("TEMP_CLEANUP_FAILED"))
        val copyCleanup = source.substring(
            source.indexOf("/* 清理：失败/取消时删除临时文件 */"),
            source.lastIndexOf("copy end id=%llu")
        )
        assertTrue(copyCleanup.contains("cleanup_copy_temp("))
        assertFalse(copyCleanup.contains("smb2_unlink(dst_ctx, tmp_smb.c_str())"))
        assertTrue(
            copyCleanup.indexOf("cleanup_copy_temp(") >
                copyCleanup.indexOf("smb2_destroy_context(dst_ctx)")
        )
    }

    @Test
    fun `Native取消后临时文件遇共享占用必须重试清理`() {
        val helperStart = source.indexOf("static bool cleanup_copy_temp")
        val helper = source.substring(
            helperStart,
            source.indexOf("char *smb_sha256")
        )
        assertTrue(helper.contains("ETXTBSY"))
        assertTrue(helper.contains("SMB_COPY_CLEANUP_RETRY"))
        assertTrue(helper.contains("usleep"))
    }

    @Test
    fun `Native网络中断后临时文件重连失败必须重试清理`() {
        val helperStart = source.indexOf("static bool cleanup_copy_temp")
        val helper = source.substring(
            helperStart,
            source.indexOf("char *smb_sha256")
        )
        assertTrue(helper.contains("copy cleanup reconnect retry"))
        assertTrue(helper.contains("original_err == SMB_ERR_CANCELED || original_err == 7"))
    }

    @Test
    fun `Native临时文件清理重试必须受十秒总预算限制`() {
        val helperStart = source.indexOf("static bool cleanup_copy_temp")
        val helper = source.substring(
            helperStart,
            source.indexOf("char *smb_sha256")
        )
        assertTrue(helper.contains("cleanup_deadline"))
        assertTrue(helper.contains("SMB_COPY_IO_STALL_TIMEOUT_MS"))
        assertTrue(helper.contains("const long long remaining_ms = cleanup_deadline - monotonic_millis()"))
        assertTrue(helper.contains("copy_connect(dst_cfg, dst_root_id, false, remaining_ms)"))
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
    fun `拷贝独立连接必须设置有限的PDU超时`() {
        val copyConnectBody = source.substring(
            source.indexOf("static struct smb2_context *copy_connect"),
            source.indexOf("int smb_copy_file")
        )
        assertTrue(copyConnectBody.contains("SMB_COPY_IO_STALL_TIMEOUT_MS"))
        assertTrue(
            copyConnectBody.contains(
                "long long timeout_ms = SMB_COPY_IO_STALL_TIMEOUT_MS"
            )
        )
        assertTrue(
            copyConnectBody.contains(
                "smb2_set_timeout(smb2, timeout_seconds)"
            )
        )
        assertTrue(
            copyConnectBody.contains(
                "copy I/O timeout rootId=%ld seconds=%d"
            )
        )
        assertTrue(
            copyConnectBody.contains(
                "copy connect timed out after seconds=%d\",\n                               timeout_seconds"
            )
        )
    }

    @Test
    fun `拷贝建连必须由异步轮询在十秒内超时或响应取消`() {
        val copyConnectBody = source.substring(
            source.indexOf("static struct smb2_context *copy_connect"),
            source.indexOf("int smb_copy_file")
        )
        assertTrue(copyConnectBody.contains("smb2_connect_share_async"))
        assertTrue(copyConnectBody.contains("poll(&pfd"))
        assertTrue(copyConnectBody.contains("SMB_COPY_IO_STALL_TIMEOUT_MS"))
        assertTrue(copyConnectBody.contains("g_copy_phase.load() != COPY_PHASE_TRANSFER"))
        assertFalse(copyConnectBody.contains("smb2_connect_share(smb2, srv.c_str()"))
    }

    @Test
    fun `浏览会话必须为复制预检设置有限PDU超时`() {
        val browseSessionBody = source.substring(
            source.indexOf("static SmbBrowseSession *get_or_create_browse_session"),
            source.indexOf("/* ============ 目录枚举与属性 ============ */")
        )
        assertTrue(
            browseSessionBody.contains(
                "smb2_set_timeout(sess->smb2, SMB_OPERATION_TIMEOUT_SECONDS)"
            )
        )
    }

    @Test
    fun `浏览属性查询必须按系统错误映射超时而非固定为不存在`() {
        val statBody = source.substring(
            source.indexOf("char *smb_stat"),
            source.indexOf("void smb_free_string")
        )
        assertTrue(statBody.contains("int code = errno_to_smb_error(rc);"))
        assertFalse(statBody.contains("int code = 3;  // NOT_FOUND"))
    }

    @Test
    fun `拷贝无进度看门狗必须关闭活动socket`() {
        assertTrue(source.contains("#include <sys/socket.h>"))
        assertTrue(source.contains("SMB_COPY_IO_STALL_TIMEOUT_MS"))
        assertTrue(source.contains("shutdown(src_fd, SHUT_RDWR)"))
        assertTrue(source.contains("shutdown(dst_fd, SHUT_RDWR)"))
        assertTrue(source.contains("copy I/O watchdog stalled"))
    }

    @Test
    fun `取消导致socket关闭时仍必须返回CANCELED`() {
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        assertTrue(
            copyBody.contains(
                "err = g_copy_canceled.load() ? SMB_ERR_CANCELED : 7;"
            )
        )
    }

    @Test
    fun `数据传输完成后必须先停止看门狗再执行原子落位`() {
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        val stopIndex = copyBody.indexOf("stop_copy_watchdog(")
        val finalizeIndex = copyBody.indexOf("关闭临时文件后原子落位")
        assertTrue(stopIndex >= 0)
        assertTrue(finalizeIndex > stopIndex)
    }

    @Test
    fun `覆盖复制提交阶段必须通过原子状态与取消互斥`() {
        assertTrue(source.contains("COPY_PHASE_TRANSFER"))
        assertTrue(source.contains("COPY_PHASE_COMMIT"))
        val cancelBody = source.substring(
            source.indexOf("void smb_cancel_copy"),
            source.indexOf("long long smb_get_copy_progress")
        )
        val phaseHelper = source.substring(
            source.indexOf("static bool interrupt_copy_transfer"),
            source.indexOf("static void *copy_io_watchdog")
        )
        assertTrue(cancelBody.contains("interrupt_copy_transfer"))
        assertTrue(phaseHelper.contains("compare_exchange_strong"))
        assertTrue(phaseHelper.contains("COPY_PHASE_CANCEL_REQUESTED"))
        assertFalse(cancelBody.contains("g_copy_canceled.store(true);\n    shutdown_active_copy_sockets();"))
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        val commitTransition = copyBody.indexOf("COPY_PHASE_COMMIT")
        val backupRename = copyBody.indexOf(
            "smb2_rename(dst_ctx, dst_smb.c_str(), bak_smb.c_str())"
        )
        assertTrue(commitTransition >= 0)
        assertTrue(backupRename > commitTransition)
    }

    @Test
    fun `复制取消必须以令牌跨越JNI启动前窗口`() {
        assertTrue(source.contains("g_active_copy_token"))
        assertTrue(source.contains("g_canceled_copy_token"))
        assertTrue(source.contains("unsigned long long copy_token"))
        assertTrue(source.contains("g_canceled_copy_token.load() == active_copy_token"))
        val cancelBody = source.substring(
            source.indexOf("void smb_cancel_copy"),
            source.indexOf("long long smb_get_copy_progress")
        )
        assertTrue(cancelBody.contains("g_canceled_copy_token"))
        assertTrue(cancelBody.contains("g_active_copy_token.load() == copy_token"))
        assertTrue(mainSource.contains("jlong jcopyToken"))
        assertTrue(mainSource.contains("(unsigned long long)jcopyToken"))
    }

    @Test
    fun `取消发生在SMB建连期间也必须返回CANCELED`() {
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.indexOf("char *smb_copy_file_result")
        )
        val sourceConnectBlock = copyBody.substring(
            copyBody.indexOf("struct smb2_context *src_ctx = copy_connect"),
            copyBody.indexOf("struct smb2_context *dst_ctx = src_ctx")
        )
        val destinationConnectBlock = copyBody.substring(
            copyBody.indexOf("dst_ctx = copy_connect"),
            copyBody.indexOf("g_copy_src_fd.store(smb2_get_fd")
        )
        assertTrue(sourceConnectBlock.contains("g_copy_phase.load() != COPY_PHASE_TRANSFER ? SMB_ERR_CANCELED : 7"))
        assertTrue(destinationConnectBlock.contains("g_copy_phase.load() != COPY_PHASE_TRANSFER ? SMB_ERR_CANCELED : 7"))
    }

    @Test
    fun `复制结果必须在单次JNI返回中携带提交状态和Native精确残留路径`() {
        assertTrue(source.contains("smb_copy_file_result"))
        assertTrue(source.contains("\"committed\""))
        assertTrue(source.contains("\"residualPaths\""))
        assertTrue(mainSource.contains("jni_func(jstring, smbCopyFileResult"))
        assertFalse(mainSource.contains("jni_func(jint, smbCopyFile,"))
    }

    @Test
    fun `覆盖回滚与备份清理失败必须用新会话重试并上报备份路径`() {
        assertTrue(source.contains("rollback_copy_backup"))
        assertTrue(source.contains("cleanup_copy_backup"))
        val copyBody = source.substring(
            source.indexOf("int smb_copy_file"),
            source.length
        )
        assertTrue(source.contains("residual_paths.push_back(bak_path)"))
        assertTrue(copyBody.contains("committed = true"))
    }

    @Test
    fun `全局错误缓冲必须加锁并返回线程本地快照`() {
        assertTrue(source.contains("g_smb_error_mutex"))
        assertTrue(source.contains("thread_local char g_smb_last_error_snapshot"))
        val getErrorBody = source.substring(
            source.indexOf("const char *smb_get_last_error"),
            source.indexOf("/* ============ V1 多根管理")
        )
        assertTrue(getErrorBody.contains("pthread_mutex_lock(&g_smb_error_mutex)"))
        assertTrue(getErrorBody.contains("g_smb_last_error_snapshot"))
        assertFalse(getErrorBody.contains("return g_smb_last_error[0]"))
    }

    @Test
    fun `SMB认证字段不得进入Native日志`() {
        assertFalse(source.contains("pass_len"))
        assertFalse(source.contains("user=%s"))
        assertFalse(source.contains("user='%s'"))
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

    @Test
    fun `SHA256 必须只读校验路径并关闭独立 SMB 会话`() {
        assertTrue(mainSource.contains("jni_func(jstring, smbSha256, jlong jrootId, jstring jpath)"))
        assertTrue(mainSource.contains("char *hash = smb_sha256"))
        assertTrue(source.contains("char *smb_sha256(long rootId, const char *path)"))
        val hashBody = source.substring(
            source.indexOf("char *smb_sha256(long rootId, const char *path)"),
            source.indexOf("int smb_copy_file")
        )
        assertTrue(hashBody.contains("validate_operation_path(path)"))
        assertTrue(hashBody.contains("copy_connect(cfg, rootId)"))
        assertTrue(hashBody.contains("smb2_open(smb2, full_path.c_str(), O_RDONLY)"))
        assertTrue(hashBody.contains("smb2_read(smb2, fh"))
        assertTrue(hashBody.contains("smb2_close(smb2, fh)"))
        assertTrue(hashBody.contains("smb2_disconnect_share(smb2)"))
        assertTrue(hashBody.contains("smb2_destroy_context(smb2)"))
        assertTrue(hashBody.contains("sha256_final"))
        assertTrue(hashBody.contains("after.smb2_ino != before.smb2_ino"))
        assertTrue(hashBody.contains("after.smb2_mtime != before.smb2_mtime"))
        assertTrue(hashBody.contains("after.smb2_mtime_nsec != before.smb2_mtime_nsec"))
        assertTrue(hashBody.contains("after.smb2_ctime != before.smb2_ctime"))
        assertTrue(hashBody.contains("after.smb2_ctime_nsec != before.smb2_ctime_nsec"))
    }
}
