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
    private var voDisabled = false
    private var pendingPlayback: (() -> Unit)? = null

    fun initialize(surface: SurfaceLifecycleState) {
        destroyed = false
        operations.observeProperties()
        operations.addCallback()
        attachIfReady(surface)
    }

    fun playFile(path: String) = whenAttached { operations.loadFile(path) }

    fun whenAttached(play: () -> Unit) {
        if (destroyed) return
        if (attached) {
            play()
        } else {
            pendingPlayback = play
        }
    }

    fun clearPendingPlayback() {
        pendingPlayback = null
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
        voDisabled = true
        operations.disableForceWindow()
        operations.detachSurface()
        attached = false
    }

    fun destroy() {
        destroyed = true
        clearPendingPlayback()
        attached = false
        voDisabled = false
    }

    private fun attachIfReady(surface: SurfaceLifecycleState) {
        if (destroyed || attached || !surface.valid) return

        applySurfaceSize(surface)
        operations.attachSurface()
        attached = true
        operations.enableForceWindow()

        val play = pendingPlayback
        clearPendingPlayback()
        if (voDisabled || play == null) operations.restoreVo()
        voDisabled = false
        play?.invoke()
    }

    private fun applySurfaceSize(surface: SurfaceLifecycleState) {
        if (surface.width > 0 && surface.height > 0) {
            operations.setSurfaceSize(surface.width, surface.height)
        }
    }
}
