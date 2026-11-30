package `is`.xyz.mpv.smb

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbNativeSafetyWiringTest {

    private fun readSource(file: File): String = file.readText().replace("\r\n", "\n")

    private val source: String by lazy {
        sequenceOf(
            File("src/main/jni/smb_stream.cpp"),
            File("app/src/main/jni/smb_stream.cpp"),
            File("../src/main/jni/smb_stream.cpp")
        ).first { it.isFile }.let(::readSource)
    }

    private val pathGuardSource: String by lazy {
        sequenceOf(
            File("src/main/jni/smb_root_path_guard.cpp"),
            File("app/src/main/jni/smb_root_path_guard.cpp"),
            File("../src/main/jni/smb_root_path_guard.cpp")
        ).first { it.isFile }.let(::readSource)
    }

    private val activitySource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/MPVActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/MPVActivity.kt")
        ).first { it.isFile }.let(::readSource)
    }

    private val mainSource: String by lazy {
        sequenceOf(
            File("src/main/jni/main.cpp"),
            File("app/src/main/jni/main.cpp"),
            File("../src/main/jni/main.cpp")
        ).first { it.isFile }.let(::readSource)
    }

    private val mappingSource: String by lazy {
        sequenceOf(
            File("src/main/jni/smb_error_mapping.cpp"),
            File("app/src/main/jni/smb_error_mapping.cpp"),
            File("../src/main/jni/smb_error_mapping.cpp")
        ).first { it.isFile }.let(::readSource)
    }

    @Test
    fun `URI解码必须携带目标容量并检查失败`() {
        assertTrue(pathGuardSource.contains("size_t dst_capacity"))
        assertTrue(source.contains("smb_decode_uri(decoded_uri, sizeof(decoded_uri), uri)"))
        assertTrue(pathGuardSource.contains("if (decoded == '\\0')"))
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
        assertTrue(pathGuardSource.contains("smb_is_safe_relative_path"))
        assertTrue(source.contains("unsafe SMB path"))
    }

    @Test
    fun `Native路径策略必须直接拒绝反斜杠`() {
        val helper = pathGuardSource
        assertTrue(helper.contains("if (*cursor == '\\\\' || *cursor == ':')"))
        assertTrue(helper.contains("if (*cursor == '\\0' || *cursor == '/')"))
    }

    @Test
    fun `Native注册根时必须校验子路径`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("smb_is_safe_relative_path(subpath)"))
    }

    @Test
    fun `Native更新根配置必须失效旧浏览会话`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("invalidate_browse_session(rootId,"))
    }

    @Test
    fun `Native重复根配置不得失效会话且会话失效不得持有根配置锁`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("bool config_changed"))
        assertTrue(addRootBody.contains("same_root_config"))
        val updateIndex = addRootBody.indexOf("g_roots[rootId] = cfg")
        val unlockIndex = addRootBody.indexOf("pthread_mutex_unlock(&g_roots_mutex)")
        val invalidateIndex = addRootBody.indexOf("invalidate_browse_session(rootId,")
        assertTrue(updateIndex >= 0)
        assertTrue(unlockIndex > updateIndex)
        assertTrue(invalidateIndex > unlockIndex)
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
        val statStart = source.indexOf("char *smb_stat")
        val statBody = source.substring(
            statStart,
            source.indexOf("#ifdef NASPLAYER_HOST_TEST", statStart)
        )
        assertTrue(statBody.contains("smb_stat_with_status"))
        assertTrue(statBody.contains("const int code = smb_browse_error(rc, nterror);"))
        assertFalse(statBody.contains("int code = 3;  // NOT_FOUND"))
    }

    @Test
    fun `浏览会话错误必须使用稳定NT状态映射且网络失败要失效连接`() {
        val browseSessionBody = source.substring(
            source.indexOf("static SmbBrowseSession *get_or_create_browse_session"),
            source.indexOf("/* ============ 目录枚举与属性 ============ */")
        )
        assertTrue(source.contains("#include \"smb_error_mapping.h\""))
        assertTrue(source.contains("smb2_get_nterror"))
        assertTrue(source.contains("smb_error_from_failure"))
        assertTrue(source.contains("sess->connected = false"))
        assertTrue(source.contains("destroy_browse_session_locked"))
        assertFalse(browseSessionBody.contains("(rc == -EACCES || rc == -ECONNREFUSED) ? 1 : 7"))
        assertFalse(browseSessionBody.contains("int code = 8;  // PROTOCOL"))

        val asyncWaitBody = source.substring(
            source.indexOf("struct SmbAsyncResult"),
            source.indexOf("static int smb_browse_error"),
        )
        assertTrue(asyncWaitBody.contains("status == -ENOMEM || status == -EINVAL"))
        assertTrue(asyncWaitBody.contains("status_as_nt == SMB2_STATUS_IO_TIMEOUT"))
        assertTrue(
            Regex("if \\(nterror\\) \\*nterror = result\\.nterror;")
                .findAll(asyncWaitBody)
                .count() >= 2
        )
    }

    @Test
    fun `播放读取必须有有限超时并由取消关闭socket`() {
        val openBody = source.substring(
            source.indexOf("static int smb_open_real"),
            source.indexOf("static int smb_open_cb")
        )
        val cancelBody = source.substring(
            source.indexOf("static void smb_cancel_cb"),
            source.indexOf("static int local_open")
        )
        assertTrue(openBody.contains("smb2_set_timeout(smb2, SMB_OPERATION_TIMEOUT_SECONDS)"))
        assertTrue(source.contains("std::atomic<int> smb_fd"))
        assertTrue(cancelBody.contains("smb_fd.exchange(-1)"))
        assertFalse(cancelBody.contains("smb_fd.load()"))
        assertTrue(cancelBody.contains("shutdown(fd, SHUT_RDWR)"))
        assertTrue(source.contains("c->smb_fd.exchange(-1);"))
    }

    @Test
    fun `拷贝建连失败必须复用统一错误映射`() {
        val copyConnectBody = source.substring(
            source.indexOf("static struct smb2_context *copy_connect"),
            source.indexOf("static bool cleanup_copy_temp")
        )
        assertTrue(copyConnectBody.contains("smb_error_from_failure"))
        assertTrue(copyConnectBody.contains("int *error_code"))
        assertTrue(copyConnectBody.contains("write_copy_connect_error"))
        assertFalse(copyConnectBody.contains("rc == -EACCES || rc == -ECONNREFUSED"))
        assertFalse(copyConnectBody.contains("state.status == -EACCES || state.status == -ECONNREFUSED"))

        val copyBody = source.substring(
            source.indexOf("static int smb_copy_file_impl"),
            source.indexOf("char *smb_copy_file_result"),
        )
        assertTrue(copyBody.contains("int source_connect_error = SMB_ERROR_UNKNOWN;"))
        assertTrue(copyBody.contains("&source_connect_error"))
        assertTrue(copyBody.contains("int destination_connect_error = SMB_ERROR_UNKNOWN;"))
        assertTrue(copyBody.contains("&destination_connect_error"))
        assertTrue(copyBody.contains(": source_connect_error;"))
        assertTrue(copyBody.contains(": destination_connect_error;"))
        assertFalse(copyBody.contains("? SMB_ERR_CANCELED : 7;"))
    }

    @Test
    fun `JNI必须在同一次调用内携带list和stat错误码`() {
        assertTrue(mainSource.contains("smb_list_dir(rootId, path, &error_code)"))
        assertTrue(mainSource.contains("smb_stat(rootId, path, &error_code)"))
        assertTrue(mainSource.contains("{\\\"errorCode\\\":%d}"))
    }

    @Test
    fun `JNI输入必须把Java UTF16转换为标准UTF8`() {
        assertTrue(mainSource.contains("static bool jstring_to_utf8"))
        assertTrue(mainSource.contains("GetStringChars"))
        assertTrue(mainSource.contains("smb_utf16_to_utf8"))
        val listStart = mainSource.indexOf("jni_func(jstring, smbListDir")
        val listEnd = mainSource.indexOf("jni_func(jstring, smbStat", listStart)
        assertFalse(mainSource.substring(listStart, listEnd).contains("GetStringUTFChars"))
        val commandStart = mainSource.indexOf("jni_func(void, command, jobjectArray jarray) {")
        val commandEnd = mainSource.indexOf("jni_func(void, smbSetConfig, jstring jhost", commandStart)
        val commandBody = mainSource.substring(commandStart, commandEnd)
        val argumentsStart = mainSource.indexOf("static bool command_arguments(")
        assertTrue(argumentsStart in 0 until commandStart)
        val argumentsBody = mainSource.substring(argumentsStart, commandStart)
        assertTrue(argumentsBody.contains("for (size_t i = 0; i < storage.size(); ++i)"))
        assertTrue(argumentsBody.contains("GetObjectArrayElement(jarray, i)"))
        assertTrue(argumentsBody.contains("arguments[i] = storage[i].c_str()"))
        val rejectInvalidArgument = Regex(
            """if \(!value \|\| !jstring_to_utf8\(env, value, storage\[i\]\)\)\s*\{[^}]*return false\s*;\s*\}""",
        )
        assertTrue(rejectInvalidArgument.containsMatchIn(argumentsBody))
        val guardedDispatch = Regex(
            """if \(command_arguments\(env, jarray, storage, arguments\)\)\s*mpv_command\(g_mpv, arguments\);""",
        )
        assertTrue(guardedDispatch.containsMatchIn(commandBody))
        assertTrue(Regex("""\bmpv_command\s*\(""").findAll(commandBody).count() == 1)
    }

    @Test
    fun `目录遍历不得把会话残留NT状态误判为readdir失败`() {
        val listBody = source.substring(
            source.indexOf("char *smb_list_dir"),
            source.indexOf("char *smb_stat")
        )
        assertTrue(listBody.contains("smb2_closedir(sess->smb2, dir)"))
        val readdirStart = listBody.indexOf("while ((ent = smb2_readdir")
        val closeDir = listBody.indexOf("smb2_closedir(sess->smb2, dir)", readdirStart)
        assertTrue(readdirStart >= 0)
        assertTrue(closeDir > readdirStart)
        assertFalse(
            listBody.substring(readdirStart, closeDir)
                .contains("smb2_get_nterror(sess->smb2)")
        )
        val openFailure = listBody.substringAfter("if (!dir)")
            .substringBefore("/* 构建 JSON 数组 */")
        assertTrue(listBody.contains("smb2_opendir_with_status"))
        assertTrue(openFailure.contains("smb_browse_error(open_rc, open_nterror)"))
        assertFalse(openFailure.contains("smb_browse_error(-1"))
        assertTrue(openFailure.contains("reset_browse_session_after_failure(sess, code)"))
    }

    @Test
    fun `opendir包装必须保留异步状态并由libsmb2管理PDU`() {
        val wrapper = source.substring(
            source.indexOf("static struct smb2dir *smb2_opendir_with_status"),
            source.indexOf("struct SmbRawCompoundResult")
        )
        assertTrue(wrapper.contains("smb2_opendir_async"))
        assertTrue(source.contains("smb2_service"))
        assertTrue(wrapper.contains("smb_wait_for_async"))
        assertTrue(source.contains("return result.status"))
        assertFalse(wrapper.contains("smb2_opendir_async_pdu"))
        assertFalse(wrapper.contains("smb2_free_pdu"))
        assertFalse(wrapper.contains("smb2_opendir(sess->smb2"))
    }

    @Test
    fun `同步等待裸负一必须按错误来源归一化且不得覆盖EPERM`() {
        val helper = source.substring(
            source.indexOf("static int smb_copy_error_from_sync_result"),
            source.indexOf("static int check_file_in_use")
        )
        assertFalse(mappingSource.contains("if (rc == -1)"))
        assertTrue(mappingSource.contains("case EPERM:"))
        assertFalse(source.contains("Poll failed"))
        assertFalse(source.contains("smb2_service failed"))
        assertFalse(source.contains("Timeout expired"))
        assertFalse(helper.contains("smb2_get_error"))
        assertTrue(helper.contains("SMB_ERROR_NETWORK"))
    }

    @Test
    fun `复合文件操作必须使用栈状态低层PDU避免销毁路径泄漏`() {
        assertTrue(source.contains("smb_wait_for_raw_compound"))
        assertTrue(source.contains("smb2_cmd_create_async("))
        assertTrue(source.contains("smb2_cmd_query_info_async("))
        assertTrue(source.contains("smb2_cmd_set_info_async("))
        assertTrue(source.contains("smb2_cmd_close_async("))
        assertTrue(source.contains("smb2_add_compound_pdu("))
        assertTrue(source.contains("smb2_queue_pdu("))
        assertFalse(source.contains("smb2_stat_async("))
        assertFalse(source.contains("smb2_rename_async("))
        assertFalse(source.contains("smb2_unlink_async("))
        assertFalse(source.contains("smb2_rmdir_async("))
        assertFalse(source.contains("smb2_mkdir_async("))
        assertFalse(source.contains("strstr(message"))

        val statusHelper = source.substring(
            source.indexOf("static void record_raw_status"),
            source.indexOf("static void smb_raw_step_cb"),
        )
        assertTrue(statusHelper.contains("smb2_set_error"))
        assertTrue(statusHelper.contains("nterror_to_str"))
    }

    @Test
    fun `Native破坏性操作必须双层拒绝空路径和共享根`() {
        val helper = source.substring(
            source.indexOf("static bool validate_mutation_path"),
            source.indexOf("static std::string build_full_path"),
        )
        assertTrue(helper.contains("normalized.empty()"))

        val mutationStart = source.indexOf("int smb_rename")
        val mutationEnd = source.indexOf("char *smb_sha256", mutationStart)
        val mutationBody = source.substring(mutationStart, mutationEnd)
        listOf(
            "smb_rename",
            "smb_unlink",
            "smb_rmdir",
            "smb_mkdir",
            "smb_move_to_trash",
            "smb_restore_from_trash",
            "smb_purge_from_trash",
            "smb_verify_trash",
        ).forEach { functionName ->
            val start = mutationBody.indexOf("int $functionName")
            assertTrue("缺少函数：$functionName", start >= 0)
            val next = mutationBody.indexOf("\nint smb_", start + 1).let {
                if (it < 0) mutationBody.length else it
            }
            assertTrue(
                "$functionName 未调用破坏性路径校验",
                mutationBody.substring(start, next).contains("validate_mutation_path"),
            )
        }
        val copyBody = source.substring(source.indexOf("int smb_copy_file"))
        assertTrue(copyBody.contains("validate_mutation_path(srcPath)"))
        assertTrue(copyBody.contains("validate_mutation_path(dstPath)"))
    }

    @Test
    fun `目录JSON必须动态构造并通过标准UTF8桥接到Java字符串`() {
        val listBody = source.substring(
            source.indexOf("char *smb_list_dir"),
            source.indexOf("char *smb_stat"),
        )
        assertFalse(listBody.contains("char entry[512]"))
        assertTrue(listBody.contains("smb_build_entry_json"))
        assertTrue(mainSource.contains("new_string_from_utf8(env, json)"))
        assertFalse(mainSource.contains("NewStringUTF(json)"))
    }

    @Test
    fun `容忍回收站已存在后必须继续执行rename`() {
        val moveBody = source.substring(
            source.indexOf("int smb_move_to_trash"),
            source.indexOf("int smb_restore_from_trash")
        )
        val collisionIndex = moveBody.indexOf("mkdir_error == SMB_ERROR_ALREADY_EXISTS")
        val renameIndex = moveBody.indexOf("smb_rename_with_status", collisionIndex)
        assertTrue(collisionIndex >= 0)
        assertTrue(renameIndex > collisionIndex)
    }

    @Test
    fun `根配置更新必须以代次阻止旧会话复用`() {
        val addRootBody = source.substring(
            source.indexOf("int smb_add_root"),
            source.indexOf("void smb_remove_root")
        )
        assertTrue(addRootBody.contains("cfg.generation"))
        assertTrue(addRootBody.contains("invalidate_browse_session(rootId, config_generation)"))
        assertTrue(source.contains("uint64_t config_generation"))
        assertTrue(source.contains("sess->config_generation != cfg.generation"))
    }

    @Test
    fun `list和stat路径配置必须与锁定的浏览会话来自同一快照`() {
        val listBody = source.substring(
            source.indexOf("char *smb_list_dir"),
            source.indexOf("char *smb_stat")
        )
        val statStart = source.indexOf("char *smb_stat")
        val statBody = source.substring(
            statStart,
            source.indexOf("#ifdef NASPLAYER_HOST_TEST", statStart)
        )
        for (body in listOf(listBody, statBody)) {
            val compactBody = body.replace(Regex("\\s+"), "")
            val sessionIndex = compactBody.indexOf("get_or_create_browse_session(rootId,session_error,cfg)")
            val pathIndex = compactBody.indexOf("build_full_path(cfg")
            assertTrue("缺少锁定浏览会话调用: " + sessionIndex, sessionIndex >= 0)
            assertTrue(
                "路径构建未发生在会话锁定之后: session=" + sessionIndex + " path=" + pathIndex,
                pathIndex > sessionIndex
            )
            assertFalse(
                "函数体不应直接查 root map，命中=" +
                    compactBody.indexOf("autoroot_it=g_roots.find(rootId)"),
                compactBody.contains("autoroot_it=g_roots.find(rootId)")
            )
        }
    }

    @Test
    fun `浏览成功必须忽略libsmb2残留NT状态`() {
        assertTrue(source.contains("result->nterror = status == 0"))
    }

    @Test
    fun `回收站不存在后mkdir必须复用同一会话状态链`() {
        val verifyBody = source.substring(
            source.indexOf("int smb_verify_trash"),
            source.indexOf("/* ============ V1.5 文件复制 ============ */")
        )
        val openIndex = verifyBody.indexOf("smb2_opendir_with_status")
        val mkdirIndex = verifyBody.indexOf("smb_mkdir_with_status", openIndex)
        val verifyIndex = verifyBody.indexOf("smb2_opendir_with_status", mkdirIndex)
        assertTrue(openIndex >= 0)
        assertTrue(mkdirIndex > openIndex)
        assertTrue(verifyIndex > mkdirIndex)
        assertFalse(
            verifyBody.substring(openIndex, mkdirIndex)
                .contains("get_or_create_browse_session")
        )
    }

    @Test
    fun `回收站操作必须遵循根subpath`() {
        val moveBody = source.substring(
            source.indexOf("int smb_move_to_trash"),
            source.indexOf("int smb_restore_from_trash")
        )
        val verifyBody = source.substring(
            source.indexOf("int smb_verify_trash"),
            source.indexOf("/* ============ V1.5 文件复制 ============ */")
        )
        assertTrue(moveBody.contains("build_full_path(cfg, trashPath)"))
        assertTrue(verifyBody.contains("build_full_path(cfg, trashRelPath)"))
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
            copyBody.contains("err = g_copy_canceled.load()")
        )
        assertTrue(copyBody.contains("? SMB_ERR_CANCELED"))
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
        assertTrue(sourceConnectBlock.contains("g_copy_phase.load() != COPY_PHASE_TRANSFER"))
        assertTrue(sourceConnectBlock.contains("? SMB_ERR_CANCELED"))
        assertTrue(sourceConnectBlock.contains(": source_connect_error"))
        assertTrue(destinationConnectBlock.contains("g_copy_phase.load() != COPY_PHASE_TRANSFER"))
        assertTrue(destinationConnectBlock.contains("? SMB_ERR_CANCELED"))
        assertTrue(destinationConnectBlock.contains(": destination_connect_error"))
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
    fun `归档与文本文件操作必须保留建连稳定错误码`() {
        val archiveBody = source.substring(
            source.indexOf("class SmbArchiveFileOps"),
            source.indexOf("archive::ArchiveRemoteFileOps *smb_create_archive_file_ops")
        )

        assertTrue(archiveBody.contains("int connect_code = SMB_ERROR_UNKNOWN"))
        assertTrue(archiveBody.contains("&connect_code"))
        assertFalse(archiveBody.contains("if (!smb2) return archive::ArchiveRemoteStatus(SMB_ERROR_NETWORK)"))
        assertTrue(archiveBody.contains("return archive::ArchiveRemoteStatus(connect_code)"))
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

    @Test
    fun `复制和SHA256失败必须保留统一rc errno NT状态映射`() {
        val copyBody = source.substring(
            source.indexOf("static int smb_copy_file_impl"),
            source.indexOf("char *smb_copy_file_result"),
        )
        val sourceOpen = copyBody.substring(
            copyBody.indexOf("src_fh = smb2_open"),
            copyBody.indexOf("dst_fh = smb2_open"),
        )
        val transfer = copyBody.substring(
            copyBody.indexOf("int n = smb2_pread"),
            copyBody.indexOf("stop_copy_watchdog"),
        )
        val destinationOpen = copyBody.substring(
            copyBody.indexOf("dst_fh = smb2_open"),
            copyBody.indexOf("buf = (uint8_t*)malloc"),
        )
        val hashBody = source.substring(
            source.indexOf("char *smb_sha256(long rootId, const char *path)"),
            source.indexOf("static int smb_copy_file_impl"),
        )

        assertTrue(sourceOpen.contains("smb_copy_error_from_sync_result(src_ctx, -1)"))
        assertTrue(transfer.contains("smb_copy_error_from_sync_result(src_ctx"))
        assertTrue(transfer.contains("smb_copy_error_from_sync_result(dst_ctx"))
        assertTrue(destinationOpen.contains("smb_copy_error_from_sync_result(dst_ctx, -1)"))
        assertTrue(hashBody.contains("smb_copy_error_from_sync_result(smb2, rc)"))
        assertTrue(hashBody.contains("smb_copy_error_from_sync_result(smb2, -1)"))
        assertFalse(sourceOpen.contains("err = 7;"))
        assertFalse(transfer.contains("err = g_copy_canceled.load() ? SMB_ERR_CANCELED : 7;"))
        assertFalse(hashBody.contains("set_smb_error_code(7, \"sha256 stat"))
        assertFalse(hashBody.contains("set_smb_error_code(7, \"sha256 open"))
        assertFalse(hashBody.contains("set_smb_error_code(7, \"sha256 read"))
        assertFalse(hashBody.contains("set_smb_error_code(7, \"sha256 close"))
    }

    @Test
    fun `复制忽略预期缺失后必须清除旧NT状态`() {
        val copyBody = source.substring(
            source.indexOf("static int smb_copy_file_impl"),
            source.indexOf("char *smb_copy_file_result"),
        )
        val staleTempCleanup = copyBody.substring(
            copyBody.indexOf("rc = smb2_unlink(dst_ctx, tmp_smb.c_str())"),
            copyBody.indexOf("dst_fh = smb2_open(dst_ctx", copyBody.indexOf("rc = smb2_unlink(dst_ctx, tmp_smb.c_str())")),
        )
        val missingTargetRecovery = copyBody.substring(
            copyBody.indexOf("if (overwrite)"),
            copyBody.indexOf("rc = smb2_rename(dst_ctx, tmp_smb.c_str(), dst_smb.c_str())"),
        )

        assertTrue(staleTempCleanup.contains("smb2_set_error(dst_ctx, \"\")"))
        assertTrue(missingTargetRecovery.contains("smb2_set_error(dst_ctx, \"\")"))
    }
}
