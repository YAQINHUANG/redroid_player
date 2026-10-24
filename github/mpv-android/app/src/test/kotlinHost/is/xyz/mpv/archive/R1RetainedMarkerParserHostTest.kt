package `is`.xyz.mpv.archive

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** 直接执行实际采样共用的解析器，不借用 Android 或测试 runner。 */
object R1RetainedMarkerParserHostTest {
    private val token = "12".repeat(16)
    private val storage = "34".repeat(32)
    private var checks = 0

    private fun hex(raw: ByteArray) = raw.joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun fixture(key: ByteArray, complete: Boolean = false, index: Long = 0,
        directory: String = "dir", temporary: String = "dir/.$token.tmp.7z",
        final: String = "dir/file.7z", backup: String = "dir/.$token.backup-file.7z",
        flags: Int = if (complete) 1 else 0, wire: Int = 1, count: Int = 1,
        root: Long = 7, epoch: Long = 8, generation: Long = 9,
        extra: Boolean = false, size: Long = 123, originalSize: Long = 0): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            fun text(value: String) { val b = value.toByteArray(); out.writeShort(b.size); out.write(b); b.fill(0) }
            out.writeLong(root); out.writeLong(epoch); out.writeLong(generation)
            out.write(ByteArray(16) { 0x12 }); text(directory); out.write(ByteArray(32) { 0x34 })
            out.writeShort(count); text(temporary); text(final); text(backup)
            out.writeByte(wire); out.writeByte(flags); out.writeLong(size); out.writeLong(2); out.writeLong(3)
            out.writeLong(index); out.write(ByteArray(32) { if (complete) 1 else 0 })
            out.writeLong(originalSize); repeat(3) { out.writeLong(0) }; out.write(ByteArray(32))
            if (extra) out.writeByte(0)
        }
        val payload = bytes.toByteArray()
        val signed = ByteArrayOutputStream()
        DataOutputStream(signed).use { out ->
            out.writeBytes("SMK1"); out.writeByte(2); out.writeByte(1); out.writeByte(1)
            out.writeByte(0); out.writeInt(payload.size); out.write(payload)
        }
        val raw = signed.toByteArray()
        val mac = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(raw) }
        return try { raw + mac } finally { payload.fill(0); raw.fill(0); mac.fill(0) }
    }

    private fun resign(raw: ByteArray, key: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256")); update(raw, 0, raw.size - 32); doFinal()
        }
        try { mac.copyInto(raw, raw.size - 32); return raw } finally { mac.fill(0) }
    }

    @JvmStatic fun main(args: Array<String>) {
        val group = args.singleOrNull() ?: "all"
        check(args.size <= 1 && group in setOf("all", "process", "deadline", "business", "arguments"))
        if (group != "all") { admissionCases(group); return }
        val key = ByteArray(32) { 7 }
        try {
            fun verify(raw: ByteArray, expected: Boolean, badDigest: Boolean = false, wrongKey: Boolean = false,
                alter: (R1RetainedMarkerParser.Record) -> R1RetainedMarkerParser.Record = { it }) {
                val digest = MessageDigest.getInstance("SHA-256").digest(raw)
                val record = alter(R1RetainedMarkerParser.Record(7, storage, "dir", token, 8, 9, 1, 1,
                    if (badDigest) "00".repeat(32) else hex(digest), "0000000000000001", 1))
                val ownedKey = key.copyOf().also { if (wrongKey) it[0] = 1 }
                val result = try { R1RetainedMarkerParser.parse(raw, ownedKey, record) } finally { ownedKey.fill(0) }
                check((result != null) == expected) { "case_${checks}_unexpected" }
                if (result != null) check(result.mtime == 2L && result.change == 3L && !result.hadOriginal)
                check(raw.all { it == 0.toByte() }) { "raw_not_cleared" }
                digest.fill(0); checks++
            }
            verify(fixture(key), true)
            verify(fixture(key, complete = true, index = 55), true)
            verify(fixture(key, index = 55), true)
            verify(fixture(key, temporary = "dir/.$token.tmp.7z.001", final = "dir/file.7z.001",
                backup = "dir/.$token.backup-file.7z.001.001"), true)
            verify(fixture(key, complete = true), false)
            verify(fixture(key), false, badDigest = true)
            verify(fixture(key), false, wrongKey = true)
            verify(fixture(key).also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }, false)
            val valid = fixture(key)
            try { for (size in listOf(0, 1, 11, 43, valid.size - 1)) verify(valid.copyOf(size), false) }
            finally { valid.fill(0) }
            verify(fixture(key) + byteArrayOf(0), false)
            verify(fixture(key, extra = true), false)
            verify(fixture(key).also { it[8] = 0x7f; it[9] = -1; it[10] = -1; it[11] = -1 }, false)
            verify(fixture(key, root = 6), false); verify(fixture(key, epoch = 6), false)
            verify(fixture(key, generation = 6), false); verify(fixture(key, directory = "other"), false)
            verify(fixture(key, epoch = 0), false); verify(fixture(key, generation = 0), false)
            verify(fixture(key), false, alter = { it.copy(token = "56".repeat(16)) })
            verify(fixture(key), false, alter = { it.copy(storage = "56".repeat(32)) })
            verify(fixture(key), false, alter = { it.copy(kind = 2) })
            verify(fixture(key), false, alter = { it.copy(phase = 2) })
            verify(fixture(key), false, alter = { it.copy(targetIndex = "00".repeat(8)) })
            verify(fixture(key), false, alter = { it.copy(mappingCount = 2) })
            verify(fixture(key, size = -1), false)
            verify(fixture(key, originalSize = 1), false)
            verify(fixture(key, flags = 2), false)
            verify(fixture(key, count = 0), false); verify(fixture(key, count = 2), false)
            verify(fixture(key, flags = 4), false); verify(fixture(key, wire = 2), false)
            for (path in listOf("other/.$token.tmp.7z", "dir/../.$token.tmp.7z", "dir/.$token.bak", "dir/" + "x".repeat(256)))
                verify(fixture(key, temporary = path), false)
            verify(fixture(key, backup = "dir/.$token.backup-other.7z"), false)
            verify(fixture(key, final = "dir/.$token.tmp.7z"), false)
            verify(resign(fixture(key).also { it[54] = 0xff.toByte() }, key), false)
            verify(resign(fixture(key).also { it[52] = 0x7f; it[53] = 0xff.toByte() }, key), false)
            println("R1_PARSER_HOST_PASS cases=$checks")
        } finally { key.fill(0) }
        admissionCases("all")
    }

    private fun admissionCases(group: String) {
        var count = 0
        fun expect(actual: Boolean, expected: Boolean, name: String) {
            check(actual == expected) { "admission_$name" }; count++
        }
        val exact = R1RetainedAdmission.Identity("5361", "13219078", "10100", "0",
            "4c69afd1-16e1-4c18-8509-8c1903427cde", listOf("is.xyz.mpv"))
        if (group == "all" || group == "arguments") {
            val names = setOf("nonce", "manifestHash", "expectedPid", "expectedStartTicks", "expectedUid", "expectedUser",
                "expectedBootId", "expectedCmdline", "deadlineElapsedRealtimeMs", "nativeBudgetMs", "expectedKeySha256",
                "expectedLockSha256", "expectedKeyIdentity", "expectedLockIdentity", "expectedApkPath", "expectedNativeIdentity")
            expect(R1RetainedAdmission.arguments(names), true, "exact_argument_names")
            expect(R1RetainedAdmission.arguments(names + "unknown"), false, "unknown_argument")
            for (name in names) expect(R1RetainedAdmission.arguments(names - name), false, "missing_argument")
        }
        if (group == "all" || group == "process") {
            expect(R1RetainedAdmission.process(exact, exact), true, "exact_current_process")
            val wrong = listOf(exact.copy(pid = "9073"), exact.copy(startTicks = "6527093"),
                exact.copy(uid = "10101"), exact.copy(user = "1"), exact.copy(bootId = "wrong"),
                exact.copy(cmdline = listOf("other")), exact.copy(cmdline = listOf("is.xyz.mpv", "other")),
                exact.copy(cmdline = emptyList()),
                exact.copy(pid = "55760", startTicks = "6527092"),
                exact.copy(pid = "55760"), exact.copy(startTicks = "6527092"))
            for ((index, identity) in wrong.withIndex()) {
                expect(R1RetainedAdmission.process(identity, exact), false, "actual_identity_$index")
                expect(R1RetainedAdmission.process(exact, identity), false, "expected_identity_$index")
                expect(R1RetainedAdmission.process(identity, identity), false, "frozen_identity_$index")
            }
            for (value in listOf("", "0", "-1", "+55760", "055760", " 55760", "55760 ",
                    "55760.0", "2147483648", "9223372036854775808")) {
                expect(R1RetainedAdmission.process(exact.copy(pid = value), exact), false, "pid_format")
            }
            for (value in listOf("", "0", "-1", "+6527092", "06527092", " 6527092", "6527092 ",
                    "6527092.0", "9223372036854775808")) {
                expect(R1RetainedAdmission.process(exact.copy(startTicks = value), exact), false, "ticks_format")
            }
        }
        if (group == "all" || group == "deadline") {
            val deadline = checkNotNull(R1RetainedAdmission.deadline(9_010_000, 10_000, 9_000_000, 1_000_000)) {
                "admission_boottime_monotonic_conversion"
            }
            expect(deadline.elapsedMs == 9_010_000L && deadline.uptimeMs == 1_010_000L, true, "offset_preserved")
            expect(R1RetainedAdmission.withinDeadline(deadline, 9_009_999, 1_009_999), true, "before_deadlines")
            expect(R1RetainedAdmission.withinDeadline(deadline, 9_010_000, 1_000_001), false, "suspend_elapsed_expiry")
            expect(R1RetainedAdmission.withinDeadline(deadline, 9_000_001, 1_010_000), false, "uptime_expiry")
            for ((end, budget) in listOf(9_000_000L to 10_000L, 8_999_999L to 10_000L,
                    9_010_001L to 10_000L, 9_000_001L to 0L, 9_120_001L to 120_001L)) {
                expect(R1RetainedAdmission.deadline(end, budget, 9_000_000, 1_000_000) == null, true, "invalid_deadline")
            }
            expect(R1RetainedAdmission.deadline(9_000_001, 1, 9_000_000, Long.MAX_VALUE) == null, true, "uptime_overflow")
            var nextJni = 0
            var cleaned = false
            // 已进入的Native可以晚返；只验证返回后不再开始下一JNI且清理仍完成。
            try {
                if (R1RetainedAdmission.withinDeadline(deadline, 9_010_001, 1_000_002)) nextJni++
            } finally { cleaned = true }
            expect(nextJni == 0 && cleaned, true, "late_return_no_next_jni_and_cleanup")
        }
        if (group == "all" || group == "business") {
            expect(R1RetainedAdmission.business(false, true, null, null, null), true, "manager_absent")
            expect(R1RetainedAdmission.business(true, true, null, null, emptyList()), true, "manager_empty")
            expect(R1RetainedAdmission.business(true, true, null, null, listOf("COMPLETED", "FAILED", "CANCELED")), true, "terminal_idle")
            for (state in listOf("QUEUED", "RUNNING", "AWAITING_CONFLICT", "UNKNOWN")) {
                expect(R1RetainedAdmission.business(true, true, null, null, listOf(state)), false, "busy_or_unknown_state")
            }
            expect(R1RetainedAdmission.business(true, true, "task", "task", listOf("CANCELED")), false, "canceled_but_active")
            expect(R1RetainedAdmission.business(true, true, null, "task", listOf("CANCELED")), false, "active_changed")
            expect(R1RetainedAdmission.business(true, false, null, null, emptyList()), false, "instance_changed")
            expect(R1RetainedAdmission.business(true, true, null, null, null), false, "snapshot_unreadable")
            expect(R1RetainedAdmission.business(false, true, null, null, null, false), false, "reflection_failure")
        }
        println("R1_ADMISSION_HOST_PASS group=$group cases=$count")
    }
}
