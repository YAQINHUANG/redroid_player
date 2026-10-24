package `is`.xyz.mpv.archive

import `is`.xyz.mpv.smb.SmbFileIdentity
import `is`.xyz.mpv.smb.SmbEntry
import `is`.xyz.mpv.smb.SmbTimestamp
import `is`.xyz.mpv.smb.SmbWireFileType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveExecutionPayloadTest {
    @Test
    fun `close clears password and string does not contain secret`() {
        val secret = ArchivePasswordSecret(charArrayOf('p', 'a', 's', 's'))
        val inspection = ArchiveInspection(
            ArchiveFormat.ZIP, "/a.zip", listOf("/a.zip"), emptyList(), 0, 0,
            listOf(ArchiveVolumeSnapshot(
                "/a.zip", SmbWireFileType.REGULAR_FILE, 0L,
                SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
                SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)
            ))
        )
        val payload = ArchiveExecutionPayload(inspection, emptyList(), scope(targets = emptyList()), secret)
        val copy = payload.copyPasswordForNative()
        assertTrue(copy!!.contentEquals(charArrayOf('p', 'a', 's', 's')))
        copy.fill('\u0000')
        assertFalse(secret.isCleared())
        assertFalse(payload.toString().contains("pass"))
        payload.close()
        assertTrue(secret.isCleared())
        assertTrue(payload.copyPasswordForNative() == null)
    }

    @Test
    fun `present path requires an entry`() {
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, null)
        }
    }

    @Test
    fun `present path requires available file identity`() {
        val entry = present("/Movies/a.mkv").entry!!.copy(fileIdentity = SmbFileIdentity.unavailable())
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, entry)
        }
    }

    @Test
    fun `present path requires valid storage identity`() {
        for (storage in listOf(null, "", "invalid")) {
            val entry = present("/Movies/a.mkv").entry!!.copy(storageIdentity = storage)
            assertThrows(IllegalArgumentException::class.java) {
                ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, entry)
            }
        }
    }

    @Test
    fun `absent path cannot carry an entry`() {
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.ABSENT, present("/Movies/a.mkv").entry)
        }
    }

    @Test
    fun `target path must match expected snapshot path`() {
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveTargetSnapshot(0, "/Movies/a.mkv", absent("/Movies/b.mkv"))
        }
    }

    @Test
    fun `target native index cannot be negative`() {
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveTargetSnapshot(-1, "/Movies/a.mkv", absent("/Movies/a.mkv"))
        }
    }

    @Test
    fun `scope root must use root relative slash`() {
        assertThrows(IllegalArgumentException::class.java) {
            scope(root = present("/Other", directory = true))
        }
    }

    @Test
    fun `scope root must be present`() {
        assertThrows(IllegalArgumentException::class.java) { scope(root = absent("/")) }
    }

    @Test
    fun `scope root must be a directory`() {
        assertThrows(IllegalArgumentException::class.java) { scope(root = present("/")) }
    }

    @Test
    fun `present parent must be a directory`() {
        assertThrows(IllegalArgumentException::class.java) {
            scope(parents = listOf(present("/Movies")))
        }
    }

    @Test
    fun `present parent must belong to root storage`() {
        assertThrows(IllegalArgumentException::class.java) {
            scope(parents = listOf(present("/Movies", directory = true, storage = "c".repeat(64))))
        }
    }

    @Test
    fun `scope cannot contain duplicate parent paths`() {
        val parent = present("/Movies", directory = true)
        assertThrows(IllegalArgumentException::class.java) { scope(parents = listOf(parent, parent.copy())) }
    }

    @Test
    fun `scope cannot contain duplicate target native indices`() {
        assertThrows(IllegalArgumentException::class.java) {
            scope(targets = listOf(target(0, "/Movies/a.mkv"), target(0, "/Movies/b.mkv")))
        }
    }

    @Test
    fun `scope cannot contain duplicate target paths`() {
        assertThrows(IllegalArgumentException::class.java) {
            scope(targets = listOf(target(0, "/Movies/a.mkv"), target(1, "/Movies/a.mkv")))
        }
    }

    @Test
    fun `present target must belong to root storage`() {
        val expected = present("/Movies/a.mkv", storage = "c".repeat(64))
        assertThrows(IllegalArgumentException::class.java) {
            scope(targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected)))
        }
    }

    @Test
    fun `scope accepts absent parents and a new target`() {
        val target = target(0, "/Movies/a.mkv")
        val value = scope(parents = listOf(absent("/Movies")), targets = listOf(target))
        assertEquals(ArchivePathPresence.ABSENT, value.parents.single().presence)
        assertEquals(target, value.targets.single())
    }

    @Test
    fun `scope accepts existing directory target for directory merge`() {
        val expected = present("/Movies/folder", directory = true)
        val target = ArchiveTargetSnapshot(1, expected.path, expected)
        val value = scope(targets = listOf(target))
        assertEquals(ArchivePathPresence.PRESENT, value.targets.single().expected.presence)
        assertTrue(value.targets.single().expected.entry!!.isDirectory)
    }

    @Test
    fun `scope retains existing file target full version`() {
        val expected = present("/Movies/a.mkv")
        val value = scope(targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected)))
        assertEquals(expected.entry, value.targets.single().expected.entry)
        assertEquals(1L, value.rootId)
        assertEquals("/Movies", value.destinationDirectory)
    }

    @Test
    fun `directory parent and target may have different size and timestamps for same identity`() {
        val parent = present("/Movies/folder", directory = true)
        val expected = parent.copy(entry = parent.entry!!.copy(
            size = 8L,
            mtime = 99L,
            mtimeTicks = SmbTimestamp(true, 990L),
            changeTimeTicks = SmbTimestamp(true, 1_000L)
        ))
        val value = scope(
            parents = listOf(present("/Movies", directory = true), parent),
            targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected))
        )
        assertEquals(parent, value.parents.last())
        assertEquals(expected, value.targets.single().expected)
    }

    @Test
    fun `directory parent and target at same path cannot have different file identities`() {
        val parent = present("/Movies/folder", directory = true)
        val expected = parent.copy(entry = parent.entry!!.copy(
            fileIdentity = SmbFileIdentity(true, "0000000000000002")
        ))
        assertThrows(IllegalArgumentException::class.java) {
            scope(
                parents = listOf(present("/Movies", directory = true), parent),
                targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected))
            )
        }
    }

    @Test
    fun `directory parent and target at same path cannot have different storage identities`() {
        val parent = present("/Movies/folder", directory = true)
        val expected = parent.copy(entry = parent.entry!!.copy(storageIdentity = "c".repeat(64)))
        assertThrows(IllegalArgumentException::class.java) {
            scope(
                parents = listOf(present("/Movies", directory = true), parent),
                targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected))
            )
        }
    }

    @Test
    fun `present path rejects unknown file type`() {
        val entry = present("/Movies/a.mkv").entry!!.copy(wireType = SmbWireFileType.OTHER)
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, entry)
        }
    }

    @Test
    fun `present path rejects symbolic link file type`() {
        val entry = present("/Movies/a.mkv").entry!!.copy(wireType = SmbWireFileType.SYMLINK)
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, entry)
        }
    }

    @Test
    fun `present regular file rejects negative size`() {
        val entry = present("/Movies/a.mkv").entry!!.copy(size = -1L)
        assertThrows(IllegalArgumentException::class.java) {
            ArchivePathSnapshot("/Movies/a.mkv", ArchivePathPresence.PRESENT, entry)
        }
    }

    @Test
    fun `present parent cannot also be an absent target at same path`() {
        val parent = present("/Movies/folder", directory = true)
        val target = target(0, parent.path)
        assertThrows(IllegalArgumentException::class.java) {
            scope(
                parents = listOf(present("/Movies", directory = true), parent),
                targets = listOf(target)
            )
        }
    }

    @Test
    fun `absent parent cannot also be a present target at same path`() {
        val parent = absent("/Movies/folder")
        val target = ArchiveTargetSnapshot(0, parent.path, present(parent.path, directory = true))
        assertThrows(IllegalArgumentException::class.java) {
            scope(
                parents = listOf(present("/Movies", directory = true), parent),
                targets = listOf(target)
            )
        }
    }

    @Test
    fun `directory parent cannot also be a regular file target with same identity`() {
        val parent = present("/Movies/folder", directory = true)
        val target = ArchiveTargetSnapshot(0, parent.path, present(parent.path))
        assertThrows(IllegalArgumentException::class.java) {
            scope(
                parents = listOf(present("/Movies", directory = true), parent),
                targets = listOf(target)
            )
        }
    }

    @Test
    fun `载荷复制父目录和目标列表且禁止外部修改`() {
        val parents = mutableListOf(present("/Movies", directory = true))
        val targets = mutableListOf(target(0, "/Movies/a.mkv"))
        val value = ArchiveExecutionPayload(inspection(), listOf(plan()),
            scope(parents = parents, targets = targets), null)
        parents.clear()
        targets.clear()
        assertEquals(listOf("/Movies"), value.targetScope.parents.map { it.path })
        assertEquals(listOf("/Movies/a.mkv"), value.targetScope.targets.map { it.outputPath })
        assertThrows(UnsupportedOperationException::class.java) {
            (value.targetScope.parents as MutableList<ArchivePathSnapshot>).clear()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            (value.targetScope.targets as MutableList<ArchiveTargetSnapshot>).clear()
        }
        assertEquals(1, value.targetScope.parents.size)
        assertEquals(1, value.targetScope.targets.size)
    }

    @Test
    fun `有效计划必须与目标索引和路径一一对应`() {
        val invalidScopes = listOf(
            scope(targets = emptyList()),
            scope(targets = listOf(target(0, "/Movies/a.mkv"), target(1, "/Movies/b.mkv"))),
            scope(targets = listOf(target(1, "/Movies/a.mkv"))),
            scope(targets = listOf(target(0, "/Movies/b.mkv")))
        )
        for (invalidScope in invalidScopes) {
            assertThrows(IllegalArgumentException::class.java) {
                ArchiveExecutionPayload(inspection(), listOf(plan()), invalidScope, null)
            }
        }
        val validScope = scope()
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(inspection(), listOf(plan(), plan()), validScope, null)
        }
    }

    @Test
    fun `普通文件新建必须不存在而覆盖必须绑定现存普通文件`() {
        val existing = scope(targets = listOf(ArchiveTargetSnapshot(0, "/Movies/a.mkv", present("/Movies/a.mkv"))))
        val missing = scope()
        val directory = scope(targets = listOf(ArchiveTargetSnapshot(0, "/Movies/a.mkv",
            present("/Movies/a.mkv", directory = true))))
        ArchiveExecutionPayload(inspection(), listOf(plan()), missing, null).close()
        ArchiveExecutionPayload(inspection(), listOf(plan(mode = ArchiveConflictMode.OVERWRITE)), existing, null).close()
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(inspection(), listOf(plan()), existing, null)
        }
        for (invalidScope in listOf(missing, directory)) {
            assertThrows(IllegalArgumentException::class.java) {
                ArchiveExecutionPayload(inspection(), listOf(plan(mode = ArchiveConflictMode.OVERWRITE)), invalidScope, null)
            }
        }
    }

    @Test
    fun `目录新建允许不存在或合并现存目录并保留完整父身份`() {
        val path = "/Movies/folder"
        for (expected in listOf(absent(path), present(path, directory = true))) {
            val targetScope = scope(
                parents = listOf(present("/Movies", directory = true), expected),
                targets = listOf(ArchiveTargetSnapshot(0, path, expected))
            )
            val value = ArchiveExecutionPayload(inspection(listOf(entry(directory = true))),
                listOf(plan(path, directory = true)), targetScope, null)
            assertEquals(expected, value.targetScope.targets.single().expected)
            assertEquals(expected, value.targetScope.parents.last())
            value.close()
        }
    }

    @Test
    fun `目录新建不能绑定现存普通文件也不能使用覆盖模式`() {
        val path = "/Movies/folder"
        val fileScope = scope(targets = listOf(ArchiveTargetSnapshot(0, path, present(path))))
        val directoryScope = scope(
            parents = listOf(present("/Movies", directory = true), present(path, directory = true)),
            targets = listOf(ArchiveTargetSnapshot(0, path, present(path, directory = true)))
        )
        val source = inspection(listOf(entry(directory = true)))
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(source, listOf(plan(path, directory = true)), fileScope, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(source, listOf(plan(path, ArchiveConflictMode.OVERWRITE, true)), directoryScope, null)
        }
    }

    @Test
    fun `所有计划包括跳过计划都须属于完整源索引并匹配目录类型`() {
        val validScope = scope(targets = emptyList())
        for (invalid in listOf(
            plan(mode = ArchiveConflictMode.SKIP).copy(nativeIndex = 1),
            plan(mode = ArchiveConflictMode.SKIP).copy(isDirectory = true)
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                ArchiveExecutionPayload(inspection(), listOf(invalid), validScope, null)
            }
        }
    }

    @Test
    fun `完整源索引不能重复或为负数`() {
        val validScope = scope(targets = emptyList())
        for (entries in listOf(listOf(entry(), entry()), listOf(entry().copy(nativeIndex = -1)))) {
            val source = inspection(entries)
            assertThrows(IllegalArgumentException::class.java) {
                ArchiveExecutionPayload(source, emptyList(), validScope, null)
            }
        }
    }

    @Test
    fun `有效输出不可重复但跳过输出可重复且完整源元数据保留`() {
        val skipped = entry().copy(nativeIndex = 1, encrypted = true, packedBytes = 7, rawPath = "原始名称.mkv")
        val source = inspection(listOf(entry(), skipped))
        val targetScope = scope()
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(source, listOf(plan(), plan().copy(nativeIndex = 1)), targetScope, null)
        }
        val value = ArchiveExecutionPayload(source,
            listOf(plan(), plan(mode = ArchiveConflictMode.SKIP).copy(nativeIndex = 1)), targetScope, null)
        assertEquals(source.entries, value.inspection.entries)
        assertEquals(skipped, value.inspection.entries.last())
        assertEquals(1, value.targetScope.targets.size)
        value.close()
    }

    @Test
    fun `空计划允许保留完整源条目而不携带目标授权`() {
        val source = inspection()
        val value = ArchiveExecutionPayload(source, emptyList(), scope(targets = emptyList()), null)
        assertEquals(source.entries, value.inspection.entries)
        assertTrue(value.plans.isEmpty())
        assertTrue(value.targetScope.targets.isEmpty())
        value.close()
    }

    @Test
    fun `目标目录及全部父前缀和显式目录本身必须有身份`() {
        val path = "/Movies/Sub/folder"
        val source = inspection(listOf(entry(directory = true)))
        val expected = absent(path)
        val parents = listOf(present("/Movies", directory = true), absent("/Movies/Sub"), expected)
        val targetScope = scope(parents = parents, targets = listOf(ArchiveTargetSnapshot(0, path, expected)))
        ArchiveExecutionPayload(source, listOf(plan(path, directory = true)), targetScope, null).close()
        for (missingPath in parents.map { it.path }) {
            val incomplete = scope(parents = parents.filter { it.path != missingPath }, targets = targetScope.targets)
            assertThrows(IllegalArgumentException::class.java) {
                ArchiveExecutionPayload(source, listOf(plan(path, directory = true)), incomplete, null)
            }
        }
        val noDestination = scope(parents = emptyList(), targets = emptyList())
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(inspection(), emptyList(), noDestination, null)
        }
    }

    @Test
    fun `普通文件输出不能成为另一个输出的父目录`() {
        val source = inspection(listOf(entry(), entry().copy(nativeIndex = 1)))
        val child = "/Movies/a.mkv/child.mkv"
        val targetScope = scope(parents = listOf(present("/Movies", directory = true), absent("/Movies/a.mkv")),
            targets = listOf(target(0, "/Movies/a.mkv"), target(1, child)))
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(source, listOf(plan(), plan(child).copy(nativeIndex = 1)), targetScope, null)
        }
    }

    @Test
    fun `重命名输出不能继承原文件覆盖授权`() {
        val renamed = "/Movies/a(1).mkv"
        val targetScope = scope(targets = listOf(ArchiveTargetSnapshot(0, renamed, present(renamed))))
        val renamedCreate = scope(targets = listOf(target(0, renamed)))
        val originalOverwrite = scope(targets = listOf(ArchiveTargetSnapshot(0, "/Movies/a.mkv",
            present("/Movies/a.mkv"))))
        val source = inspection()
        ArchiveExecutionPayload(source, listOf(plan(renamed)), renamedCreate, null).close()
        ArchiveExecutionPayload(source, listOf(plan(mode = ArchiveConflictMode.OVERWRITE)),
            originalOverwrite, null).close()
        assertThrows(IllegalArgumentException::class.java) {
            ArchiveExecutionPayload(source, listOf(plan(renamed, ArchiveConflictMode.OVERWRITE)), targetScope, null)
        }
    }

    @Test
    fun `缺失时间戳能力仍合法并保留零刻度`() {
        val expected = present("/Movies/a.mkv").let {
            it.copy(entry = it.entry!!.copy(mtimeTicks = SmbTimestamp(false, 0L),
                changeTimeTicks = SmbTimestamp(false, 0L)))
        }
        val targetScope = scope(targets = listOf(ArchiveTargetSnapshot(0, expected.path, expected)))
        val value = ArchiveExecutionPayload(inspection(), listOf(plan(mode = ArchiveConflictMode.OVERWRITE)),
            targetScope, null)
        assertEquals(SmbTimestamp(false, 0L), value.targetScope.targets.single().expected.entry!!.mtimeTicks)
        assertEquals(SmbTimestamp(false, 0L), value.targetScope.targets.single().expected.entry!!.changeTimeTicks)
        assertEquals(SmbTimestamp(false, 0L), value.inspection.volumeSnapshots.single().mtime)
        value.close()
    }

    private fun entry(directory: Boolean = false) = ArchiveEntryInfo(
        0, if (directory) "/Movies/folder" else "/Movies/a.mkv", directory, 2, 2, false,
        if (directory) "folder" else "a.mkv"
    )

    private fun plan(path: String = "/Movies/a.mkv", mode: ArchiveConflictMode = ArchiveConflictMode.CREATE,
        directory: Boolean = false) = ArchiveEntryPlan(0, path, mode, directory)

    private fun inspection(entries: List<ArchiveEntryInfo> = listOf(entry())) = ArchiveInspection(
        ArchiveFormat.ZIP, "/a.zip", listOf("/a.zip"), entries, 2, 2,
        listOf(ArchiveVolumeSnapshot("/a.zip", SmbWireFileType.REGULAR_FILE, 2,
            SmbFileIdentity(true, "0000000000000001"), "b".repeat(64),
            SmbTimestamp(false, 0L), SmbTimestamp(false, 0L)))
    )

    private fun scope(
        root: ArchivePathSnapshot = present("/", directory = true),
        parents: List<ArchivePathSnapshot> = listOf(present("/Movies", directory = true)),
        targets: List<ArchiveTargetSnapshot> = listOf(target(0, "/Movies/a.mkv"))
    ) = ArchiveTargetScope(1L, "/Movies", root, parents, targets)

    private fun target(index: Int, path: String) = ArchiveTargetSnapshot(index, path, absent(path))

    private fun absent(path: String) = ArchivePathSnapshot(path, ArchivePathPresence.ABSENT, null)

    private fun present(path: String, directory: Boolean = false, storage: String = "b".repeat(64)) =
        ArchivePathSnapshot(
            path, ArchivePathPresence.PRESENT,
            SmbEntry(
                name = path.substringAfterLast('/').ifEmpty { "root" },
                isDirectory = directory,
                size = if (directory) 0L else 2L,
                mtime = 3L,
                mtimeTicks = SmbTimestamp(true, 30L),
                changeTimeTicks = SmbTimestamp(true, 40L),
                fileIdentity = SmbFileIdentity(true, "0000000000000001"),
                storageIdentity = storage
            )
        )
}
