package `is`.xyz.mpv.fileoperation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileOperationServiceWiringTest {

    private val source: String by lazy {
        sequenceOf(
            File("src/main/java/is/xyz/mpv/fileoperation/FileOperationService.kt"),
            File("app/src/main/java/is/xyz/mpv/fileoperation/FileOperationService.kt")
        ).first { it.isFile }.readText()
    }

    @Test
    fun `通知服务必须展示排队中的任务`() {
        val filterBody = source.substring(
            source.indexOf("val active = tasks.filter"),
            source.indexOf("if (active.isEmpty())")
        )
        assertTrue(filterBody.contains("TaskState.QUEUED"))
    }
}
