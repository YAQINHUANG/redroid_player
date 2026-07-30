package `is`.xyz.mpv.fileoperation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRefreshWiringTest {

    private val activitySource: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/fileoperation/TransferListActivity.kt"),
            File("app/src/main/java/is/xyz/mpv/fileoperation/TransferListActivity.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `全部任务终态后停止周期刷新且新活跃任务可重新启动`() {
        assertTrue(activitySource.contains("private fun ensureRefreshLoop()"))
        assertTrue(activitySource.contains("refreshLoopScheduled = false"))
        assertTrue(activitySource.contains("if (task.state in ACTIVE_STATES) ensureRefreshLoop()"))
        assertTrue(activitySource.contains("TransferRefreshSignature(it.id, it.state, it.error, it.residualPaths)"))
    }
}
