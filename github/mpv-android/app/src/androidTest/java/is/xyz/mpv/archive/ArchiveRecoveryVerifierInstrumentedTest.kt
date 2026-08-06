package `is`.xyz.mpv.archive

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/** 进程死亡后的恢复必须由真实 QA 注入产生状态；没有夹具时保持 BLOCKED。 */
@RunWith(AndroidJUnit4::class)
class ArchiveRecoveryVerifierInstrumentedTest {
    @Test @Ignore(REASON) fun backupRecoveryIsAtomic() = blocked()
    @Test @Ignore(REASON) fun candidateRecoversPreparedState() = blocked()
    @Test @Ignore(REASON) fun committedCleanupIsSafe() = blocked()
    @Test @Ignore(REASON) fun firstPublishRecoveryIsAtomic() = blocked()
    @Test @Ignore(REASON) fun registryCleanupIsIdempotent() = blocked()
    @Test @Ignore(REASON) fun tailPublishRecoveryIsAtomic() = blocked()
    @Test @Ignore(REASON) fun tempBeforeIdentityIsPreserved() = blocked()
    @Test @Ignore(REASON) fun tempPartialWriteIsPreserved() = blocked()

    private fun blocked() = Unit

    private companion object {
        const val REASON = "需要安全 5556 SMB 夹具和真实进程死亡恢复状态"
    }
}
