package `is`.xyz.mpv

internal data class SurfaceLifecycleState(
    val valid: Boolean,
    val width: Int,
    val height: Int,
)

internal class SurfaceLifecycleCoordinator(
    private val operations: Operations,
) {
    interface Operations {
        fun observeProperties()
        fun addCallback()
        fun attachSurface()
        fun setSurfaceSize(width: Int, height: Int)
        fun enableForceWindow()
        fun disableForceWindow()
        fun loadFile(path: String)
        fun setVo(vo: String)
        fun restoreVo()
        fun detachSurface()
    }

    private var destroyed = false
    private var attached = false
    private var pendingFile: String? = null

    fun initialize(surface: SurfaceLifecycleState) {
        destroyed = false
        operations.observeProperties()
        operations.addCallback()
        attachIfReady(surface)
    }

    fun playFile(path: String) {
        if (destroyed) return
        if (attached) {
            operations.loadFile(path)
        } else {
            pendingFile = path
        }
    }

    fun onSurfaceCreated(surface: SurfaceLifecycleState) {
        if (destroyed) return
        attachIfReady(surface)
    }

    fun onSurfaceChanged(surface: SurfaceLifecycleState) {
        if (destroyed || !surface.valid) return
        if (!attached) {
            attachIfReady(surface)
        } else {
            applySurfaceSize(surface)
        }
    }

    fun onSurfaceDestroyed() {
        if (destroyed || !attached) return
        operations.setVo("null")
        operations.disableForceWindow()
        operations.detachSurface()
        attached = false
    }

    fun destroy() {
        destroyed = true
        pendingFile = null
        attached = false
    }

    private fun attachIfReady(surface: SurfaceLifecycleState) {
        if (destroyed || attached || !surface.valid) return

        applySurfaceSize(surface)
        operations.attachSurface()
        attached = true
        operations.enableForceWindow()

        val file = pendingFile
        pendingFile = null
        if (file != null) {
            operations.loadFile(file)
        } else {
            operations.restoreVo()
        }
    }

    private fun applySurfaceSize(surface: SurfaceLifecycleState) {
        if (surface.width > 0 && surface.height > 0) {
            operations.setSurfaceSize(surface.width, surface.height)
        }
    }
}
