package `is`.xyz.mpv

import org.junit.Assert.assertEquals
import org.junit.Test

class SurfaceLifecycleCoordinatorTest {

    @Test
    fun `初始化先观察属性再注册回调并补偿已存在的 Surface`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.playFile("nassmb://smb/r1/video.mp4")

        coordinator.initialize(validSurface(1920, 1080))

        assertEquals(
            listOf("observe", "callback", "size:1920x1080", "attach", "force:true", "load:nassmb://smb/r1/video.mp4"),
            operations.events,
        )
    }

    @Test
    fun `Surface 晚于初始化创建时只挂载和加载一次`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.playFile("video.mp4")
        coordinator.initialize(invalidSurface())

        coordinator.onSurfaceCreated(validSurface())
        coordinator.onSurfaceCreated(validSurface())

        assertEquals(1, operations.attachments)
        assertEquals(listOf("video.mp4"), operations.loadedFiles)
    }

    @Test
    fun `已挂载后 playFile 立即加载且不留下待处理文件`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(validSurface())

        coordinator.playFile("first.mp4")
        coordinator.onSurfaceDestroyed()
        coordinator.onSurfaceCreated(validSurface())

        assertEquals(listOf("first.mp4"), operations.loadedFiles)
    }

    @Test
    fun `无效 Surface 不挂载并在变为有效后消费最新文件`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(invalidSurface())
        coordinator.playFile("old.mp4")
        coordinator.playFile("new.mp4")

        coordinator.onSurfaceChanged(validSurface(1280, 720))

        assertEquals(1, operations.attachments)
        assertEquals(listOf("new.mp4"), operations.loadedFiles)
        assertEquals(listOf(1280 to 720), operations.sizes)
    }

    @Test
    fun `没有待播放文件时调用恢复当前 VO 操作`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)

        coordinator.initialize(validSurface())

        assertEquals(1, operations.restoreVoCalls)
        assertEquals(emptyList<String>(), operations.loadedFiles)
    }

    @Test
    fun `未挂载时 Surface 销毁不执行 detach`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)

        coordinator.onSurfaceDestroyed()

        assertEquals(0, operations.detachments)
    }

    @Test
    fun `Surface 销毁和重建各执行一次 detach 与 attach`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(validSurface())

        coordinator.onSurfaceDestroyed()
        coordinator.onSurfaceDestroyed()
        coordinator.onSurfaceCreated(validSurface())

        assertEquals(2, operations.attachments)
        assertEquals(1, operations.detachments)
    }

    @Test
    fun `Surface 销毁先关闭强制窗口再分离`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(validSurface())
        operations.events.clear()

        coordinator.onSurfaceDestroyed()

        assertEquals(listOf("vo:null", "force:false", "detach"), operations.events)
    }

    @Test
    fun `销毁后迟到事件与 playFile 不调用播放器`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.playFile("pending.mp4")
        coordinator.destroy()
        operations.events.clear()

        coordinator.playFile("late.mp4")
        coordinator.onSurfaceCreated(validSurface())
        coordinator.onSurfaceChanged(validSurface())
        coordinator.onSurfaceDestroyed()

        assertEquals(emptyList<String>(), operations.events)
    }

    @Test
    fun `销毁后重新初始化可以恢复正常生命周期`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(validSurface())
        coordinator.destroy()
        operations.events.clear()

        coordinator.playFile("ignored-before-init.mp4")
        coordinator.initialize(validSurface())
        coordinator.playFile("after-init.mp4")

        assertEquals(2, operations.attachments)
        assertEquals(listOf("after-init.mp4"), operations.loadedFiles)
    }

    @Test
    fun `SurfaceChanged 对已挂载 Surface 只更新尺寸`() {
        val operations = FakeOperations()
        val coordinator = SurfaceLifecycleCoordinator(operations)
        coordinator.initialize(validSurface())
        operations.events.clear()

        coordinator.onSurfaceChanged(validSurface(640, 360))

        assertEquals(listOf("size:640x360"), operations.events)
        assertEquals(1, operations.attachments)
    }

    private fun validSurface(width: Int = 0, height: Int = 0) =
        SurfaceLifecycleState(valid = true, width = width, height = height)

    private fun invalidSurface() =
        SurfaceLifecycleState(valid = false, width = 0, height = 0)

    private class FakeOperations : SurfaceLifecycleCoordinator.Operations {
        val events = mutableListOf<String>()
        val loadedFiles = mutableListOf<String>()
        val sizes = mutableListOf<Pair<Int, Int>>()
        var attachments = 0
        var detachments = 0
        var restoreVoCalls = 0

        override fun observeProperties() {
            events += "observe"
        }

        override fun addCallback() {
            events += "callback"
        }

        override fun attachSurface() {
            attachments++
            events += "attach"
        }

        override fun setSurfaceSize(width: Int, height: Int) {
            sizes += width to height
            events += "size:${width}x$height"
        }

        override fun enableForceWindow() {
            events += "force:true"
        }

        override fun disableForceWindow() {
            events += "force:false"
        }

        override fun loadFile(path: String) {
            loadedFiles += path
            events += "load:$path"
        }

        override fun setVo(vo: String) {
            events += "vo:$vo"
        }

        override fun restoreVo() {
            restoreVoCalls++
            events += "restore-vo"
        }

        override fun detachSurface() {
            detachments++
            events += "detach"
        }
    }
}
