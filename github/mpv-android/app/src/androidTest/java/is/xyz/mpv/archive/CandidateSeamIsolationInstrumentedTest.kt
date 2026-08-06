package `is`.xyz.mpv.archive

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/** Candidate 的 seam 隔离由构建 manifest 和 Native 扫描门禁完成，设备调用需真实 Candidate。 */
@RunWith(AndroidJUnit4::class)
class CandidateSeamIsolationInstrumentedTest {
    @Test
    @Ignore("需要在 5556 安装本轮 Candidate 后执行")
    fun qaMutationEntrypointIsAbsent() = Unit
}
