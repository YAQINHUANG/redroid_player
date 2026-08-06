package `is`.xyz.mpv.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 需要真实 SMB 夹具和受控故障注入能力；没有安全注入条件时不得把 Host 结果冒充设备结果。
 */
@RunWith(AndroidJUnit4::class)
class TextSaveFaultInjectionInstrumentedTest {
    @Test @Ignore(REASON) fun authorizedMarkerMissingIsRejected() = blocked()
    @Test @Ignore(REASON) fun backupRenamedReady() = blocked()
    @Test @Ignore(REASON) fun committedBeforeCleanupReady() = blocked()
    @Test @Ignore(REASON) fun finalBeforeCommitReady() = blocked()
    @Test @Ignore(REASON) fun guardAtBackupRenameRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtFinalRenameRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtFirstMarkerRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtRecoveryRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun guardAtTempCreateRejectsCurrentAndAncestorRename() = blocked()
    @Test @Ignore(REASON) fun markerCopyIsRejected() = blocked()
    @Test @Ignore(REASON) fun markerReplayIsRejected() = blocked()
    @Test @Ignore(REASON) fun markerTamperIsRejected() = blocked()
    @Test @Ignore(REASON) fun parentRebindBeforeMarkerIsRejected() = blocked()
    @Test @Ignore(REASON) fun readHandleRejectsExternalMutation() = blocked()
    @Test @Ignore(REASON) fun registryUnavailableIsRejected() = blocked()
    @Test @Ignore(REASON) fun remoteCleanupBeforeRegistryRemovalReady() = blocked()
    @Test @Ignore(REASON) fun tempBeforeIdentityReady() = blocked()
    @Test @Ignore(REASON) fun tempPartialWriteReady() = blocked()
    @Test @Ignore(REASON) fun preparedForCandidateReady() = blocked()
    @Test @Ignore(REASON) fun preparedReady() = blocked()

    private fun blocked() = Unit

    private companion object {
        const val REASON = "需要安全 5556 SMB 夹具、第二客户端或专用 QA 注入能力"
    }
}
