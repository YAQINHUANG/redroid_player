"""核对已完成门禁，保存本地接纳记录并准入下一片；不修改应用源码。"""
import hashlib
import json
import shutil
import subprocess
from datetime import datetime
from pathlib import Path

ROOT = Path('E:/Qin/ai/redroid_player')
S4 = ROOT / 'tmp/data/delivery-20261021/s4-text-recreate'
S5 = ROOT / 'tmp/data/delivery-20261021/s5-timeline-window'
GATE = ROOT / 'docs/provenance/delivery-20261021/s4-text-recreate-local-gate'
HEAD = '32db9a0440f7a5ba237477dafdacb7399239a961'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest().upper()


def read(path):
    return json.loads(path.read_text(encoding='utf-8-sig'))


def save(path, data):
    with path.open('x', encoding='utf-8', newline='\n') as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


def git(*args):
    result = subprocess.run(['git', *args], cwd=ROOT, capture_output=True, text=True, encoding='utf-8')
    assert result.returncode == 0, (args, result.returncode, result.stderr)
    return result.stdout.strip()


assert git('rev-parse', 'HEAD') == git('rev-parse', '@{u}') == HEAD
assert not git('diff', '--cached', '--name-only')
assert not GATE.exists()
assert not (S4 / 'local-acceptance-final-v1.json').exists()
assert not (S5 / 'local-c4-c7-entry-v1.json').exists()
doc_review = S4 / 'independent-document-archive-review-v1.json'
assert sha(doc_review) == '121D2065626B75C2CAE2864B6A6EEE576D06DDC05744BEC9FE569F50D2597FF6'
assert read(doc_review)['counts'] == {'Critical': 0, 'Required': 0, 'Optional': 0}
docs = [ROOT / 'docs/PROJECT-PROGRESS.md', ROOT / 'docs/superpowers/plans/2026-10-11-delivery-remediation-plan.md']
assert [sha(path) for path in docs] == ['C8E004BE8C3EC73D7BF386F1A6455BEE22542341739556D8D27726D3BE3747ED', '6B2BEA4AC88D28F8D00D21BBF15F6AA3BF8B000AF03951B9DC0CC8C430B918C5']
closure = read(S4 / 's4-local-test-closure-1022.json')
assert closure['testWindow'] == 'CLOSED' and closure['source1927Preserved'] and not closure['sourceMismatches']
assert not closure['activeMatchingProcesses'] and not closure['listeners1445']

app = 'github/mpv-android/app/src/'
paths = [app + 'main/' + path for path in ['java/is/xyz/mpv/smb/SmbRepository.kt', 'java/is/xyz/mpv/text/TextSaveCoordinator.kt', 'jni/smb_text_file.cpp', 'jni/smb_text_file.h', 'jni/main.cpp']]
paths += [app + 'test/' + path for path in ['cpp/smb_text_file_test.cpp', 'cpp/archive_recovery_marker_test.cpp', 'java/is/xyz/mpv/text/TextSaveCoordinatorTest.kt', 'java/is/xyz/mpv/text/TextSaveOutcomeMapperTest.kt', 'java/is/xyz/mpv/text/TextNativeWireTest.kt', 'java/is/xyz/mpv/smb/SmbRepositoryTextRecoveryTest.kt']]
command = ['git', 'diff', '--check', '--', *paths]
result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, encoding='utf-8')
whitespace = [{'path': path, 'line': number} for path in paths for number, line in enumerate((ROOT / path).read_text(encoding='utf-8-sig').splitlines(), 1) if line.rstrip(' \t') != line]
save(S4 / 'diff-check-s4-local-1022-v2.json', {'argv': command, 'exitCode': result.returncode, 'stdout': result.stdout, 'stderr': result.stderr, 'allElevenPathsTrailingWhitespace': whitespace, 'previousMetadataAttempt': 'local-gate-helper-error-1022.json'})
assert result.returncode == 0 and not whitespace

acceptance = {
    'schemaVersion': 1, 'date': datetime.now().astimezone().isoformat(),
    'status': 'PASS_LIMITED_S4_LOCAL_SOFTWARE', 'scopeLocalSoftwareComplete': True,
    'head': HEAD, 'parentFreeze': 'C5-DELIVERY-REMEDIATION-20261011-32db9a04-V1',
    'sequenceFreeze': 'C5-DELIVERY-LOCAL-COMPLETION-20261021-32db9a04-V2',
    'testedInputManifestSha256': closure['sourceManifestSha256'],
    'tests': {'relatedJvm': '47/0F/0E/0S', 'fullJvm': '174 suites/1202 tests/0F/0E/0S; added18/removed0 identities', 'nativeFull': '16 distinct HOST_PASS; A11 PASS', 'qa': 'NDK/Gradle/post exit0', 'debug': 'NDK0; original RAM gate failure preserved; same-snapshot Gradle/post resume0', 'ownedSamba': 'runner/helper0; 172 owned loopback samples; no residual'},
    'codeEvidenceReviewOriginalSha256': '44B4A81C5D6662B900EA8C58B5DC5F9F8CA4411D8BA171F96ACC7C3778072E48',
    'documentArchiveReviewSha256': sha(doc_review),
    'closureManifestSha256': '93ED2CAC6492B497D85C88192B150C5DF5C587588A7725E8993676C3399776FB',
    'documents': [{'path': path.relative_to(ROOT).as_posix(), 'sha256': sha(path)} for path in docs],
    'lintReportSha256': sha(S4 / 'doc-sync-preparation-1022/markdownlint-exact-files-v3.json'),
    'diffCheckExit': 0, 'allElevenPathsWhitespacePass': True,
    'sourceWindow': 'CLOSED',
    'limits': ['QA精确Gradle前Windows样本NOT_OBSERVED，不追补', 'owned Samba仅stream/guard/trash Host集成；真实F03 JNI/SMB/设备/IME/NAS尚未通过', '其它ABI/正式Release/候选/RC/Final及剩余冻结软件门保留'],
    'next': 'S5/T01按精确当前源与测试先行准入；不代替S5业务RED或完整验证',
    'GATED_CANDIDATE_SHA': 'NOT_CREATED', 'RC': 'NOT_COMPLETED', 'FINAL_INTEGRATION': 'NOT_COMPLETED', 'UNATTENDED_MULTI_ENDPOINT_DELIVERY': 'BLOCKED', 'gitWrites': 'NOT_RUN'
}
save(S4 / 'local-acceptance-final-v1.json', acceptance)
GATE.mkdir()
copies = [(S4 / 'local-acceptance-final-v1.json', 'local-acceptance-final-v1.json'), (doc_review, doc_review.name), (S4 / 'doc-sync-preparation-1022/markdownlint-exact-files-v3.json', 'markdownlint-exact-files-v3.json'), (ROOT / '.markdownlint-cli2.jsonc', 'markdownlint-config.jsonc'), (docs[0], 'PROJECT-PROGRESS.md.snapshot.txt'), (docs[1], 'delivery-remediation-plan.md.snapshot.txt'), (S4 / 'diff-check-s4-local-1022-v2.json', 'diff-check-s4-local-1022-v2.json'), (S4 / 'local-gate-helper-error-1022.json', 'local-gate-helper-error-1022.json'), (Path(__file__), Path(__file__).name)]
index = []
for source, name in copies:
    target = GATE / name
    shutil.copyfile(source, target)
    assert sha(target) == sha(source)
    index.append({'path': name, 'bytes': target.stat().st_size, 'sha256': sha(target), 'originalPath': source.relative_to(ROOT).as_posix(), 'mode': 'BYTE_EXACT'})
save(GATE / 'payload-index.json', index)
save(GATE / 'manifest.json', {'schemaVersion': 1, 'status': acceptance['status'], 'payloadCount': len(index), 'payloadIndexSha256': sha(GATE / 'payload-index.json'), 'localAcceptanceSha256': sha(S4 / 'local-acceptance-final-v1.json'), 'closureManifestSha256': acceptance['closureManifestSha256'], 'allCopiesVerified': True, 'GATED_CANDIDATE_SHA': 'NOT_CREATED', 'UNATTENDED_MULTI_ENDPOINT_DELIVERY': 'BLOCKED'})

before = read(S5 / 'source-preflight-before-admission-1022.json')
assert all(sha(ROOT / row['path']) == row['sha256'] for row in before['files'])
assert not git('diff', '--name-only', '--', *[row['path'] for row in before['files']])
assert sha(S5 / 'plan-v1.json') == '1E48AF94BE95825E8BF72123B72CAAE4FEE70E626B729FC1E3511591910A3EEB'
assert sha(S5 / 'independent-plan-review-v2.json') == '279468B02B23DC97323AFDF5A0B45372F2BFF1753B24DE38E80CADCBB4F73508'
entry = {
    'schemaVersion': 1, 'date': datetime.now().astimezone().isoformat(), 'status': 'IMPLEMENTABLE_AND_ADMITTED_TESTS_FIRST',
    'parentFreeze': acceptance['parentFreeze'], 'sequenceFreeze': acceptance['sequenceFreeze'],
    's4LocalAcceptanceSha256': sha(S4 / 'local-acceptance-final-v1.json'), 's4FormalGateManifestSha256': sha(GATE / 'manifest.json'),
    'planSha256': sha(S5 / 'plan-v1.json'), 'independentPlanReviewSha256': sha(S5 / 'independent-plan-review-v2.json'),
    'head': HEAD, 'sourceBindings': before['files'],
    'firstWriter': 'Sol6.1medium仅两既有测试路径及owned helper/证据，先真实View业务RED；生产不写',
    'productionWriter': 'Sol6.1high仅TimelineStripView.kt；真实RED和Root交接后最小移动drift',
    'conditionalMetrics': 'TimelineMetrics.kt当前只读；测试spy实测不可用时先作者外复核并Root另准最小seam，不能把准备失败当业务RED',
    'O01': '单线程单次时钟锁存；probe非哨兵且无绑定；finally先放行再有界join并传播异常',
    'required': ['直接断W1 healthy local=true/drift0、W2 abnormal local=false/drift1', '拒绝准入仍绘制；seal/drain/reset/nested边界', '两类target→完整timeline包→无过滤全QA JVM→fresh Debug→独审0R→正式同步'],
    'debugNativePolicy': '本片纯Kotlin不重NDK；新owned快照打包已闭窗S4 Native 5A68A0184BB9599F48F5EE10AC9C0D74DF31FAD60BCF07C55B2E9355CF7322E2，核完整Native输入仍一致，唯一生成物delta为快照libplayer；不得打回根目录旧预制libplayer而撤销S4修复，不改根仓二进制。',
    'resourceGate': '每次heavy前fresh Windows/WSL均>=4GiB，单heavy，offline/max-workers1/项目tmp，不kill用户进程或改系统',
    'sourceRebind': '两MD已改，必须新当前源镜像，不沿15CDC旧snapshot；四代码源逐hash同计划且既有diff为空',
    'forbidden': ['提前修生产或降低断言', 'Native/JNI/Controller/RenderNode7-8/依赖/Graph同步/设备/NAS/Git写/正式交付声明'],
    'GATED_CANDIDATE_SHA': 'NOT_CREATED', 'UNATTENDED_MULTI_ENDPOINT_DELIVERY': 'BLOCKED'
}
save(S5 / 'local-c4-c7-entry-v1.json', entry)
print(json.dumps({'s4LocalAcceptanceSha256': sha(S4 / 'local-acceptance-final-v1.json'), 's4FormalGateManifestSha256': sha(GATE / 'manifest.json'), 's4FormalGateIndexSha256': sha(GATE / 'payload-index.json'), 's5EntrySha256': sha(S5 / 'local-c4-c7-entry-v1.json')}, ensure_ascii=False))
