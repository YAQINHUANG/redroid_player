"""当前04源包的一次纯离线准备及独立离线验证；准备APK只作闭包副产物。"""
from collections import Counter
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import signal
import subprocess
import sys
import time
import traceback
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import prepare_android_native_v1 as stage_helper
from prepare_android_native_v1 import ROOT, PROJECT, RELATIVE_ROOT, SOURCE, sha, save, regular_file, verify_mirror, resource_gate, immutable_cache, load_tool_inputs, verify_tool_inputs, clean_environment, install_owned_tools, verify_prepared_mirror, GRADLE_DISTRIBUTION

ACTION = None
ACTION_DIRECTORIES = {'prepare':'cache-offline-preparation-01', 'validate':'cache-offline-validation-01'}
OUT = SEED = SNAPSHOT = INPUT_SNAPSHOT = None
ACQUIRED_CACHE = PROJECT / RELATIVE_ROOT / 'cache-offline-preparation-01'
ACQUIRED_OUT = ROOT / 'cache-offline-preparation-01'
INIT = ACQUIRED_OUT / 'resolve_build_dependencies_v2.gradle'
INITIAL_CACHE = PROJECT / 'tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01'
INITIAL_LOCK = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind/source-package-lock.json'
INITIAL_LOCK_SHA256 = '6c9ddb723b644570f922c73a4d7a2c109233e9dd61460073cf076c0f62640d49'
HISTORICAL_CACHE = PROJECT / 'tmp/data/delivery-20261025/android-native-rebind-03/cache-acquire-03'
BASE_LOCK = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-02/source-package-lock.json'
BASE_LOCK_SHA256 = '4a1e2b671aa046e62554779b0c2e6a7843404de855b23eae4a1030897233aca0'
FREEZE = 'C5-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
SCOPE = 'X-ANDROID-SOURCE-CLOSURE-04-S1-S4-20261030-V1'
REQUEST_SOURCE = SOURCE / 'tmp/data/delivery-20261026/dependency-request-diagnosis-01/finite-request-source-set-v1.json'
LEGACY_REQUEST_BINDING = SOURCE / 'tmp/data/delivery-20261025/android-native-rebind-03/cache-acquire-03/request-source-binding-v1.json'
REQUEST_BINDING = ROOT / 'request-source-binding-v2.json'
CONTEXTUAL_SOURCE = ROOT / 'contextual-request-sources-v1.json'
NATIVE_XML = ROOT / 'verification-metadata.xml'
REQUEST_SOURCE_SHA256 = '25cf722358a47fb4d66429e284e047e121da7b823887f7a3e0bec57101ef9117'
LEGACY_REQUEST_BINDING_SHA256 = '0076727616ffaf8598e314d52125420535656f1037ea36d8fba665e3adf5c7c5'
SOURCE_HASHES = None
TOOLS = None
JAR_RELATIVE = Path('gradle-home/caches/modules-2/files-2.1/com.google.guava/listenablefuture/1.0/c949a840a6acbc5268d088e47b04177bf90b3cad/listenablefuture-1.0.jar')
JAR_SHA256 = 'e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069'
LINUX_JAR = {'path':'gradle-home/caches/modules-2/files-2.1/com.android.tools.build/aapt2/9.1.1-14792394/d462fcfbc3386124d52e8cdffee6bee2f39b816e/aapt2-9.1.1-14792394-linux.jar', 'bytes':2331128, 'sha256':'e7ae17af6e4093c771243e82d66462353de87befaac206bfb43e557ac1c34440'}
GOLDEN_KEY = Path('/mnt/c/Users/huang/.android/debug.keystore')
GOLDEN_CERTIFICATE = '09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
CONFIGURATIONS = {'defaultQaRuntimeClasspath', 'defaultQaAndroidTestRuntimeClasspath', 'defaultDebugRuntimeClasspath', 'defaultReleaseRuntimeClasspath'}
COMPILE_CONFIGURATIONS = {'defaultQaCompileClasspath', 'defaultQaAndroidTestCompileClasspath', 'defaultDebugCompileClasspath', 'defaultReleaseCompileClasspath'}
CACHE_DIRECTORIES = ['gradle-home/caches/modules-2', 'gradle-home/wrapper', 'robolectric-jars']
ASSEMBLE_TASKS = [':app:assembleDefaultQa', ':app:assembleDefaultQaAndroidTest', ':app:assembleDefaultDebug', ':app:assembleDefaultRelease']


def remaining(deadline):
    seconds = deadline - time.monotonic()
    if seconds <= 0:
        raise TimeoutError('构建依赖准备总时限1800秒已到')
    return seconds


def select_action(action):
    global ACTION, OUT, SEED, SNAPSHOT, INPUT_SNAPSHOT
    assert action in ACTION_DIRECTORIES, '仅允许固定prepare或validate动作'
    ACTION = action
    OUT = ROOT / ACTION_DIRECTORIES[action]
    SEED = PROJECT / RELATIVE_ROOT / ACTION_DIRECTORIES[action]
    SNAPSHOT = SEED / 'snapshot'
    INPUT_SNAPSHOT = OUT / 'input-snapshot-v1.json'


def snapshot_sources(snapshot):
    assert snapshot['freezeReference'] == FREEZE and snapshot['action'] == ACTION
    sources = snapshot['sources']
    expected = [('historical03-coherent', HISTORICAL_CACHE)] if ACTION == 'prepare' else [('frozen-acquire', ACQUIRED_CACHE)]
    assert len(sources) == len(expected)
    for source, (identity, root) in zip(sources, expected):
        assert source['id'] == identity and source['sourceRoot'] == str(root)
        rows = source['rows']
        assert rows and [row['path'] for row in rows] == sorted(set(row['path'] for row in rows))
        for row in rows:
            path = PurePosixPath(row['path'])
            assert path.parts and path.as_posix() == row['path'] and not path.is_absolute() and '..' not in path.parts and '\\' not in row['path'] and ':' not in row['path']
            assert set(row) == {'path', 'bytes', 'sha256'} and type(row['bytes']) is int and row['bytes'] >= 0
            assert len(row['sha256']) == 64 and all(char in '0123456789abcdef' for char in row['sha256'])
            assert any(row['path'].startswith(directory + '/') for directory in CACHE_DIRECTORIES)
        if identity == 'historical03-coherent':
            assert len(rows) == 1632, '历史03完整只读数据来源必须1632行'
    return sources


def source_inventory(source, deadline):
    base = Path(source['sourceRoot'])
    assert base.is_dir() and not any(path.is_symlink() for path in [base, *base.parents])
    artifacts, metadata = cache_inventory(base, deadline)
    return sorted(artifacts + metadata, key=lambda row:row['path'])


def snapshot_cache_rows(snapshot):
    rows = []
    for source in snapshot_sources(snapshot):
        for row in source['rows']:
            name = PurePosixPath(row['path']).name
            if row['path'].startswith('gradle-home/caches/modules-2/') and (name.endswith('.lock') or name == 'gc.properties'):
                continue
            rows.append(row)
    return sorted(rows, key=lambda row:row['path'])


def expected_cache_inputs(initial, base):
    old_rows = initial['cacheInputs']; base_rows = base['cacheInputs']
    assert len(old_rows) == 1071 and len(base_rows) == 1092
    def multiset(rows):
        return Counter((row['path'], row['bytes'], row['sha256']) for row in rows)
    union = multiset(old_rows) | multiset(base_rows)
    assert sum(union.values()) == 1093 and len({row[0] for row in union}) == 1093, '旧新锁完整并集必须1093且无同路径冲突'
    rows = sorted([{'path':path, 'bytes':size, 'sha256':digest} for path, size, digest in union.elements()], key=lambda row:row['path'])
    assert [row for row in rows if row not in base_rows] == [LINUX_JAR]
    additional = [row for row in rows if row not in old_rows]
    assert len(additional) == 22 and all(row['path'].startswith('gradle-home/caches/modules-2/files-2.1/') for row in additional)
    return rows


def verify_request_source_binding(go):
    # 只验证冻结投影，不根据运行日志补白，也不扩大下载/selected集合。
    for path, field, digest in [(REQUEST_SOURCE, 'requestSourceSha256', REQUEST_SOURCE_SHA256),
                                (LEGACY_REQUEST_BINDING, 'legacyRequestBindingSha256', LEGACY_REQUEST_BINDING_SHA256)]:
        regular_file(path)
        assert sha(path) == go[field] == digest
    source = json.loads(REQUEST_SOURCE.read_text(encoding='utf-8'))
    binding = json.loads(LEGACY_REQUEST_BINDING.read_text(encoding='utf-8'))
    assert source['count']['lockedMetadataDocuments'] == 516 and source['count']['exactSourceEdges'] == 5190
    assert source['count']['unknownEdges'] == 0 and source['unknownEdges'] == []
    gavs = source['exactRequestGavs']
    assert len(gavs) == 743 and gavs == sorted(set(gavs)) and len(source['sourceEdges']) == 5190
    projection = {gav:[] for gav in gavs}
    for index, edge in enumerate(source['sourceEdges']):
        gav = edge['normalizedGav']; parts = gav.split(':')
        assert len(parts) == 3 and all(parts) and not re.search(r'[\s+*\[\](),{}$]', parts[2]) and not parts[2].startswith('latest.')
        assert edge['sourceSha256'] and edge['kind'] and edge['pointer']
        projection[gav].append(index)
    assert binding['schemaVersion'] == 1 and binding['status'] == 'REQUEST_ONLY_NOT_DOWNLOAD_AUTHORIZATION'
    assert binding['requestSourceSha256'] == REQUEST_SOURCE_SHA256 and binding['metadataDocuments'] == 516 and binding['sourceEdgeCount'] == 5190
    assert all(projection.values())
    assert binding['declarations'] == [{'gav':gav, 'sourceProofs':proofs} for gav, proofs in sorted(projection.items())]
    return projection


def verify_bootstrap_inputs(deadline):
    global SOURCE_HASHES, TOOLS
    go_path = OUT / 'supplement-source-go-v1.json'
    regular_file(go_path)
    go = json.loads(go_path.read_text(encoding='utf-8'))
    assert go['approved'] is True and go['freezeReference'] == FREEZE and go['scopeX'] == SCOPE
    assert go['action'] == ACTION and go['networkAllowed'] is False and go['timeoutSeconds'] == 1800
    assert go['runId'] == ('ANDROID04-OFFLINE-PREPARATION-V1' if ACTION == 'prepare' else 'ANDROID04-OFFLINE-VALIDATION-V1')
    assert go['sourceWritersClosed'] is True and type(go['maxAttempt']) is int and go['maxAttempt'] == 1 and go['noRetry'] is True
    assert go['notBeforeEpoch'] <= time.time() < go['expiresEpoch'] and 0 < go['expiresEpoch'] - go['notBeforeEpoch'] <= 1800
    assert go['packageRoot'] == go['snapshot'] == str(SNAPSHOT) and go['seedRoot'] == str(SEED)
    for path,field in [(INPUT_SNAPSHOT,'inputSnapshotSha256'),(Path(__file__),'preparerSha256'),(INIT,'initSha256'),
                       (Path(stage_helper.__file__),'prepareHelperSha256'),(REQUEST_BINDING,'requestBindingSha256'),
                       (CONTEXTUAL_SOURCE,'contextualManifestSha256'),(NATIVE_XML,'verificationMetadataSha256')]:
        regular_file(path)
        assert sha(path) == go[field], str(path)
    verify_request_source_binding(go)
    binding = json.loads((ROOT / 'package-binding.json').read_text(encoding='utf-8'))
    assert binding['packageRoot'] == 'E:/Qin/ai/redroid_player/' + RELATIVE_ROOT.as_posix()
    package_go = json.loads((ROOT / 'package-go.json').read_text(encoding='utf-8'))
    assert package_go['freezeReference'] == FREEZE and package_go['packageRoot'] == binding['packageRoot']
    assert package_go['sourceWritersClosed'] is True and package_go['helperReviewPassed'] is True
    assert sha(ROOT / 'package-go.json') == go['packageGoSha256']
    SOURCE_HASHES = {field:binding[field] for field in ['sourcePathsSha256','manifestSha256','packageSha256']}
    for name,field in [('source-paths.json','sourcePathsSha256'),('source-before.json','manifestSha256'),('source.zip','packageSha256')]:
        regular_file(ROOT / name)
        assert sha(ROOT / name) == go[field] == binding[field]
    for row in go['helpers']:
        path = ROOT / row['path']; regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    assert {row['path'] for row in go['helpers']} == set(stage_helper.HELPERS) and len(go['helpers']) == 3
    paths = json.loads((ROOT / 'source-paths.json').read_text(encoding='utf-8'))
    rows = json.loads((ROOT / 'source-before.json').read_text(encoding='utf-8'))
    assert paths == sorted(set(paths)) == [row['path'] for row in rows]
    assert len(rows) == binding['sourceFiles'] and sum(row['bytes'] for row in rows) == binding['sourceBytes']
    for row in rows:
        remaining(deadline)
        relative = PurePosixPath(row['path'])
        assert not relative.is_absolute() and '..' not in relative.parts and '\\' not in row['path'] and ':' not in row['path']
        path = SOURCE / row['path']; regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    initial = json.loads(INITIAL_LOCK.read_text(encoding='utf-8'))
    base = json.loads(BASE_LOCK.read_text(encoding='utf-8'))
    assert sha(INITIAL_LOCK) == go['initialCacheLockSha256'] == INITIAL_LOCK_SHA256
    assert sha(BASE_LOCK) == go['baseCacheLockSha256'] == BASE_LOCK_SHA256
    for row in initial['externalInputs']:
        remaining(deadline)
        path = Path(row['path']); regular_file(path)
        assert path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    snapshot = json.loads(INPUT_SNAPSHOT.read_text(encoding='utf-8'))
    expected = expected_cache_inputs(initial,base)
    assert [row for row in snapshot_cache_rows(snapshot) if immutable_cache(row['path'])] == expected
    if ACTION == 'validate':
        terminal_path = ACQUIRED_OUT / 'prepare-owned-cache-outer-result.json'
        frozen_path = ACQUIRED_OUT / 'frozen-acquired-cache-v1.json'
        assert sha(terminal_path) == go['acquireTerminalSha256'] and sha(frozen_path) == go['acquiredCacheSnapshotSha256']
        terminal = json.loads(terminal_path.read_text(encoding='utf-8'))
        frozen = json.loads(frozen_path.read_text(encoding='utf-8'))
        assert terminal['status'] == 'ACQUIRED_PREPARATION_ONLY' and terminal['action'] == 'prepare' and terminal['outerExitCode'] == 0
        assert terminal['descendantsStatus'] == 'GONE' and terminal['firstError'] is None and terminal['guardError'] is None and terminal['networkAllowed'] is False
        assert terminal['phaseExits'] == [{'phase':'phase1-gradle','exitCode':0},{'phase':'phase2-gradle','exitCode':0}]
        assert frozen['sourceRoot'] == str(ACQUIRED_CACHE) and frozen['rows'] == snapshot['sources'][0]['rows'] and frozen['artifacts'] == expected
        assert frozen['status'] == 'ACQUIRED_PREPARATION_ONLY' and frozen['action'] == 'prepare'
        assert frozen['sourceGoSha256'] == sha(ACQUIRED_OUT / 'supplement-source-go-v1.json') and frozen['packageSha256'] == SOURCE_HASHES['packageSha256']
    assert [row for row in snapshot_cache_rows(snapshot) if row['path'] == JAR_RELATIVE.as_posix()] == [{'path':JAR_RELATIVE.as_posix(),'bytes':3149,'sha256':JAR_SHA256}]
    regular_file(GOLDEN_KEY)
    assert sha(GOLDEN_KEY) == base['goldenSigning']['sha256'] and base['goldenSigning']['certificateSha256'] == GOLDEN_CERTIFICATE
    assert go['goldenSigning'] == base['goldenSigning']
    for source in snapshot_sources(snapshot):
        assert source_inventory(source,deadline) == source['rows'], '缓存输入集合或字节变化：' + source['id']
    if TOOLS is None:
        TOOLS = load_tool_inputs(go,deadline)
    return go,rows,initial,snapshot


def cache_inventory(base, deadline):
    artifacts = []; metadata = []
    for directory in CACHE_DIRECTORIES:
        cache_root = base / directory
        assert cache_root.is_dir() and not any(path.is_symlink() for path in [cache_root, *cache_root.parents])
        for path in sorted(cache_root.rglob('*')):
            remaining(deadline)
            assert not path.is_symlink(), str(path)
            if path.is_dir():
                continue
            regular_file(path)
            relative = path.relative_to(base).as_posix()
            row = {'path':relative, 'bytes':path.stat().st_size, 'sha256':sha(path)}
            (artifacts if immutable_cache(relative) else metadata).append(row)
    return sorted(artifacts, key=lambda row:row['path']), sorted(metadata, key=lambda row:row['path'])


def validate_unknown_dispositions(policy, receipt):
    graphs = receipt['graphResults']
    assert len(receipt['unknownDispositions']) == len(policy['unknownRequests'])
    for unknown in policy['unknownRequests']:
        assert unknown['runId'] == receipt['runId'] and unknown['buildId'] == receipt['buildId']
        assert unknown['deferred'] is True and unknown['fullAllowed'] is False
        assert unknown['source'] == 'dependencySubstitution.all' and unknown['group'] == 'org.jetbrains.kotlin' and unknown['module'] == 'kotlin-stdlib' and unknown['version'] == ''
        assert unknown['selectorKind'] == 'MODULE' and unknown['selectorType'] == 'org.gradle.api.artifacts.component.ModuleComponentSelector' and unknown['selectorClass']
        same = [graph for graph in graphs if graph['owner'] == unknown['owner'] and graph['configuration'] == unknown['configuration']
                and graph['configToken'] == unknown['configToken'] and graph['window'] == unknown['window']]
        assert len(same) == 1 and same[0]['activeEmpty'], 'deferred没有本配置/window的实际空边'
        dispositions = [row for row in receipt['unknownDispositions'] if row['unknownEvent'] == unknown['event']]
        assert len(dispositions) == 1
        disposition = dispositions[0]
        assert all(disposition[key] == unknown[key] for key in ['runId','buildId','owner','configuration','configToken'])
        assert disposition['disposition'] == 'CLOSED_BY_SAME_CONFIGURATION_ACTIVE_EDGES'
        assert set(disposition['candidateIds']) == {edge['candidateId'] for edge in same[0]['activeEmpty']}


def validate_vm_receipt(number, execution, go, prior=None):
    assert execution['childExitCode'] == 0 and execution['descendantsStatus'] == 'GONE'
    receipt = json.loads((OUT / f'phase{number}-source-closure-receipt-v1.json').read_text(encoding='utf-8'))
    assert not (OUT / f'phase{number}-source-closure-invalidation-v1.json').exists(), '本VM已发生晚消费'
    assert receipt['status'] == 'PASS' and receipt['phase'] == str(number) and receipt['runId'] == go['runId']
    assert receipt['freezeReference'] == FREEZE and receipt['scopeX'] == SCOPE and receipt['action'] == ACTION
    assert receipt['firstFailure'] is None and receipt['firstGate'] is True and receipt['sealed'] is True
    assert receipt['seedRoot'] == str(SEED) and receipt['snapshot'] == receipt['packageRoot'] == str(SNAPSHOT)
    for field in ['initSha256','inputSnapshotSha256','requestSourceSha256','legacyRequestBindingSha256',
                  'requestBindingSha256','contextualManifestSha256','verificationMetadataSha256']:
        assert receipt[field] == go[field]
    session = json.loads((OUT / f'phase{number}-session.json').read_text(encoding='utf-8'))
    assert receipt['pid'] > 0 and receipt['buildId'] and receipt['vmIdentity']
    assert receipt['vmStartEpochMillis'] >= int(session['launchEpoch'] * 1000), '收据VM早于本phase启动'
    if prior is not None:
        assert receipt['buildId'] != prior['buildId']
        assert (receipt['pid'],receipt['vmStartEpochMillis']) != (prior['pid'],prior['vmStartEpochMillis'])
    native = receipt['nativeVerification']
    assert native['mode'] == 'STRICT' and native['implementation'] == 'org.gradle.api.internal.artifacts.ivyservice.ivyresolve.verification.ChecksumAndSignatureVerificationOverride'
    assert [row['number'] for row in native['drains']] == [1,2] and all(row['status'] == 'PASS' for row in native['drains'])
    assert native['drains'][0]['returnNano'] < native['drains'][1]['returnNano']
    graphs = [graph for graph in receipt['graphResults'] if graph['owner'] == ':app' and graph['kind'] == 'project' and graph['configuration'] in CONFIGURATIONS | COMPILE_CONFIGURATIONS]
    assert len(graphs) == 8 and {graph['configuration'] for graph in graphs} == CONFIGURATIONS | COMPILE_CONFIGURATIONS
    assert len(receipt['compileCoverage']) == 4 and {row['configuration'] for row in receipt['compileCoverage']} == COMPILE_CONFIGURATIONS
    events = {event['event']:event for event in native['fileEvents']}
    assert len(events) == len(native['fileEvents'])

    def validate_source_coverage(graph, coverages):
        assert len(coverages) == len(graph['selectedModuleSources'])
        by_capture = {row['captureEvent']:row for row in coverages}
        assert len(by_capture) == len(coverages)
        for source in graph['selectedModuleSources']:
            coverage = by_capture[source['captureEvent']]
            assert coverage['runId'] == receipt['runId'] and coverage['buildId'] == receipt['buildId'] and coverage['configToken'] == graph['configToken']
            assert coverage['captureEvent'] == source['captureEvent'] and coverage['path'] == source['mainSource']['path'] and coverage['sha256'] == source['mainSource']['sha256']
            assert coverage['witnessEvents'] and len(set(coverage['witnessEvents'])) == len(coverage['witnessEvents'])
            for event_id in coverage['witnessEvents']:
                witness = events[event_id]
                assert witness['verificationMain'] is True and witness['path'] == coverage['path']
                assert witness['runId'] == receipt['runId'] and witness['buildId'] == receipt['buildId']
    for graph in receipt['graphResults']:
        assert graph['sourceStatus'] == 'PASS'
        assert len(graph['selectedModuleSources']) == len(graph['components'])
        validate_source_coverage(graph,[source['strictCoverage'] for source in graph['selectedModuleSources']])

    # 本地tested-app只连当前owned app的真实Project请求/选中边，不进入Maven域。
    local = receipt['localProject']
    assert local['status'] == 'PASS' and local['requests'] and local['edges'] and local['closures']
    identity = local['identity']
    assert identity['runId'] == receipt['runId'] and identity['buildId'] == receipt['buildId']
    assert identity['rootDir'] == str(SNAPSHOT / 'github/mpv-android') and identity['appDir'] == str(SNAPSHOT / 'github/mpv-android/app')
    assert identity['currentGradle'] is True and identity['sameRoot'] is True and identity['projectPath'] == ':app'
    assert identity['buildPath'] and identity['buildTreePath']
    project_requests = {row['event']:row for row in local['requests']}
    project_edges = {row['event']:row for row in local['edges']}
    assert len(project_requests) == len(local['requests']) and len(project_edges) == len(local['edges'])
    assert len({(row['configToken'],row['window']) for row in local['closures']}) == len(local['closures'])
    project_graphs = [row for row in graphs if row['configuration'] == 'defaultQaAndroidTestCompileClasspath']
    assert len(project_graphs) == 1
    project_graph = project_graphs[0]
    windows = [row for row in receipt['windows'] if row['event'] == project_graph['window'] and row['configToken'] == project_graph['configToken']]
    assert len(windows) == 1
    project_window = windows[0]
    registered = [row for row in receipt['configurations'] if row['token'] == project_graph['configToken']]
    assert len(registered) == 1 and (registered[0]['owner'],registered[0]['kind'],registered[0]['name']) == (':app','project','defaultQaAndroidTestCompileClasspath')
    for row in [*local['requests'],*local['edges'],*local['closures']]:
        assert row['runId'] == receipt['runId'] and row['buildId'] == receipt['buildId']
        assert (row['owner'],row['configuration'],row['configToken'],row['window']) == (':app',project_graph['configuration'],project_graph['configToken'],project_graph['window'])
        assert project_window['startNano'] <= row['nano'] <= project_window['endNano']
    for request in local['requests']:
        assert request['status'] == 'ADMITTED' and request['source'] == 'dependencySubstitution.all'
        assert request['selectorKind'] == 'PROJECT' and request['selectorType'] == 'org.gradle.api.artifacts.component.ProjectComponentSelector' and request['selectorClass']
        assert (request['buildPath'],request['projectPath']) == (identity['buildPath'],identity['projectPath'])
        assert request['edgeEvents'] and len(set(request['edgeEvents'])) == len(request['edgeEvents'])
        for edge_id in request['edgeEvents']:
            assert request['event'] in project_edges[edge_id]['requestEvents']
    for edge in local['edges']:
        assert edge['status'] == 'PASS' and edge['requestEvents'] and len(set(edge['requestEvents'])) == len(edge['requestEvents'])
        requested = edge['requested']
        assert requested['selectorKind'] == 'PROJECT' and requested['selectorType'] == 'org.gradle.api.artifacts.component.ProjectComponentSelector' and requested['selectorClass']
        assert (requested['buildPath'],requested['projectPath']) == (identity['buildPath'],identity['projectPath'])
        for component in [edge['selected'],edge['root']]:
            assert component['idType'] == 'org.gradle.api.artifacts.component.ProjectComponentIdentifier' and component['idClass']
            assert (component['buildPath'],component['projectPath'],component['buildTreePath']) == (identity['buildPath'],identity['projectPath'],identity['buildTreePath'])
        for request_id in edge['requestEvents']:
            assert edge['event'] in project_requests[request_id]['edgeEvents']
    for closure in local['closures']:
        assert closure['status'] == 'PASS'
        assert set(closure['requestEvents']) == set(project_requests) and len(closure['requestEvents']) == len(project_requests)
        assert set(closure['edgeEvents']) == set(project_edges) and len(closure['edgeEvents']) == len(project_edges)

    # root classpath另账：来源与metadata先闭合，实际binary原生见证及脚本关闭缺一不可。
    operations = {row['id']:row for row in native['operations']}
    assert len(operations) == len(native['operations'])
    scopes = receipt['bootstrapConsumptions']
    assert scopes and len({row['scriptOperationId'] for row in scopes}) == len(scopes)
    assert len({(row['configToken'],row['window']) for row in scopes}) == len(scopes)
    snapshot = json.loads(INPUT_SNAPSHOT.read_text(encoding='utf-8-sig'))
    raw_expected = {str(SEED / row['path']):row for source in snapshot['sources'] for row in source['rows']
                    if row['path'].startswith('gradle-home/caches/modules-2/files-2.1/') and not row['path'].endswith(('.pom','.module'))}
    for scope in scopes:
        assert scope['runId'] == receipt['runId'] and scope['buildId'] == receipt['buildId']
        assert (scope['owner'],scope['kind'],scope['configuration']) == (':','buildscript','classpath')
        registrations = [row for row in receipt['configurations'] if row['token'] == scope['configToken']]
        assert len(registrations) == 1 and (registrations[0]['owner'],registrations[0]['kind'],registrations[0]['name']) == (':','buildscript','classpath')
        matches = [row for row in receipt['graphResults'] if row['configToken'] == scope['configToken'] and row['window'] == scope['window']]
        assert len(matches) == 1 and (matches[0]['owner'],matches[0]['kind'],matches[0]['configuration']) == (':','buildscript','classpath')
        graph = matches[0]
        script = operations[scope['scriptOperationId']]
        resolve = operations[scope['resolveOperationId']]
        assert script['kind'] == 'SCRIPT_APPLICATION' and script['script'] == scope['scriptTypedDetails']
        assert script['script']['targetType'] and script['script']['targetPath'] == script['script']['buildPath'] == ':'
        assert script['script']['file'] == str(SNAPSHOT / 'github/mpv-android/build.gradle')
        assert resolve['kind'] == 'RESOLVE_CONFIGURATION' and resolve['parentId'] == script['id']
        assert resolve['configuration'] == {'name':'classpath','script':True,'projectPath':None,'buildPath':':'}
        assert scope['status'] == scope['sourceStatus'] == 'PASS' and scope['closeEvent'] > scope['event']
        assert script['finished'] is True and script['failure'] is None and scope['closeNano'] >= script['finishNano']
        metadata = scope['metadataDrain']
        assert metadata['number'] == 0 and metadata['status'] == 'PASS' and metadata['artifactCoverage'] == []
        assert metadata['runId'] == receipt['runId'] and metadata['buildId'] == receipt['buildId']
        assert resolve['nano'] < metadata['nano'] < metadata['returnNano'] <= resolve['finishNano']
        validate_source_coverage(graph,metadata['sourceCoverage'])
        assert all(row['drain'] == 0 for row in metadata['sourceCoverage'])
        assert all(events[event_id]['nano'] <= metadata['returnNano'] for row in metadata['sourceCoverage'] for event_id in row['witnessEvents'])
        artifact_ids = scope['artifactOperationIds']
        assert artifact_ids and len(set(artifact_ids)) == len(artifact_ids)
        for operation_id in artifact_ids:
            operation = operations[operation_id]
            assert operation['kind'] == 'RESOLVE_ARTIFACTS' and operation['bootstrapScopeId'] == script['id'] and operation['bootstrapArtifactOperationId'] == operation_id
            assert operation['finished'] is True and operation['failure'] is None
            assert metadata['returnNano'] < operation['nano'] <= operation['finishNano'] <= script['finishNano']
            parent_id = operation['parentId']
            if parent_id != script['id']:
                while 'bootstrapScopeId' not in operations[parent_id]:
                    parent_id = operations[parent_id]['parentId']
                assert operations[parent_id]['bootstrapScopeId'] == script['id']
        binary = scope['binaryNative']
        assert binary['status'] == 'PASS' and binary['rawInputs']
        raw_inputs = {row['path']:row for row in binary['rawInputs']}
        coverage = {row['path']:row for row in binary['coverage']}
        assert len(raw_inputs) == len(binary['rawInputs']) == len(coverage) == len(binary['coverage'])
        scoped_events = [row for row in events.values() if row['bootstrapScopeId'] == script['id'] and row['verificationMain'] and
                         row['path'].startswith(str(SEED / 'gradle-home/caches/modules-2/files-2.1') + '/') and not row['path'].endswith(('.pom','.module'))]
        assert {row['path'] for row in scoped_events} == set(raw_inputs) == set(coverage)
        for path, raw in raw_inputs.items():
            expected = raw_expected[path]
            assert raw['observedBytes'] == raw['expectedBytes'] == expected['bytes'] and raw['expectedSha256'] == expected['sha256']
            proof = coverage[path]
            witnesses = [events[event_id] for event_id in proof['witnessEvents']]
            assert len(witnesses) == len(set(proof['witnessEvents']))
            assert witnesses and {row['event'] for row in witnesses} == {row['event'] for row in scoped_events if row['path'] == path}
            assert set(proof['nativeOperationIds']) == {row['operationId'] for row in witnesses}
            assert set(proof['artifactOperationIds']) == {row['bootstrapArtifactOperationId'] for row in witnesses} <= set(artifact_ids)
            for witness in witnesses:
                assert witness['runId'] == receipt['runId'] and witness['buildId'] == receipt['buildId'] and witness['observedBytes'] == expected['bytes']
                native_operation = operations[witness['operationId']]
                assert native_operation['finished'] is True and native_operation['failure'] is None
                assert witness['nano'] <= native_operation['finishNano'] <= operations[witness['bootstrapArtifactOperationId']]['finishNano']
    assert len(receipt['runtimeResults']) == 4 and {row['name'] for row in receipt['runtimeResults']} == CONFIGURATIONS
    assert all(row['status'] == 'PASS' for row in receipt['runtimeResults'])
    validate_unknown_dispositions(receipt['networkPolicy'],receipt)
    assert receipt['toolControls']['status'] == 'PASS' and receipt['toolControls']['toolInputsSha256'] == go['toolInputsSha256']
    return receipt


def validate_network_policy(report, receipt):
    assert report['runId'] == receipt['runId'] and report['buildId'] == receipt['buildId']
    policy = report['networkPolicy']
    assert policy['status'] == 'PASS' and policy['action'] == ACTION
    assert policy['artifactViolations'] == [] and policy['networkAllowed'] is False
    validate_unknown_dispositions(policy,receipt)
    assert policy['requestSourceSha256'] == REQUEST_SOURCE_SHA256 and policy['requestBindingSha256'] == receipt['requestBindingSha256']
    assert policy['sourceCounts'] == {'locked':371, 'declared':743, 'allowed':808}
    go = json.loads((OUT / 'supplement-source-go-v1.json').read_text(encoding='utf-8-sig'))
    proofs = verify_request_source_binding(go)
    snapshot = json.loads(INPUT_SNAPSHOT.read_text(encoding='utf-8-sig'))
    locked = {':'.join(row['path'].split('/')[4:7]) for row in snapshot_cache_rows(snapshot)
              if row['path'].startswith('gradle-home/caches/modules-2/files-2.1/')}
    assert len(locked) == 371 and len(locked | set(proofs)) == 808
    assert policy['requestChecks']
    for check in policy['requestChecks']:
        assert check['source'] in ['dependencySubstitution.all', 'beforeResolve', 'fullGraph-selected']
        if check['source'] == 'dependencySubstitution.all':
            assert check['selectorKind'] == 'MODULE' and check['selectorType'] == 'org.gradle.api.artifacts.component.ModuleComponentSelector' and check['selectorClass']
        if check['fullAllowed'] is False:
            assert check['sourceClass'] == 'DEFERRED_VERSIONLESS' and check['source'] == 'dependencySubstitution.all'
            assert check['group'] == 'org.jetbrains.kotlin' and check['module'] == 'kotlin-stdlib' and check['version'] == ''
            assert any(row['event'] == check['event'] for row in policy['unknownRequests'])
            continue
        assert check['fullAllowed'] is True
        version = check['version']
        exact = version[1:-1] if version is not None and re.fullmatch(r'\[[^,\[\]()]+\]', version) else version
        normalized = ':'.join([check['group'], check['module'], exact])
        assert check['normalizedGav'] == normalized and check['sourceProofs'] == proofs.get(normalized, [])
        source_request = check['source'] == 'dependencySubstitution.all'
        assert check['allowDomain'] == ('request-sources' if source_request else 'locked')
        assert normalized in (locked | set(proofs) if source_request else locked)
        assert check['sourceClass'] == ('locked' if normalized in locked else 'finite-source')


def validate_runtime_report(report, receipt):
    validate_network_policy(report, receipt)
    assert report['configurations'] == receipt['runtimeResults'], '四runtime报告不是本VM收据的独立结果'
    assert report['status'] == 'PASS' and not report['failures'] and report['gradleVersion'] == '9.3.1' and report['javaVersion']
    configurations = report['configurations']
    assert len(configurations) == 4 and {item['name'] for item in configurations} == CONFIGURATIONS
    for item in configurations:
        assert item['status'] == 'PASS' and not item['failures'] and item['artifacts'] and item['artifactFiles']
        for row in item['artifactFiles']:
            path = Path(row['path']); regular_file(path)
            assert path.is_absolute() and path.resolve().is_relative_to(SEED.resolve())
            assert row['bytes'] > 0 and path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
        if item['name'] == 'defaultQaRuntimeClasspath':
            selected = item['selectedListenablefuture']
            assert (selected['group'], selected['module'], selected['version']) == ('com.google.guava', 'listenablefuture', '1.0')
            assert selected['bytes'] == 3149 and selected['sha256'] == JAR_SHA256
            path = Path(selected['path']); regular_file(path)
            assert path.resolve().is_relative_to(SEED.resolve()) and path.stat().st_size == 3149 and sha(path) == JAR_SHA256
            assert any(row['path'] == selected['path'] and row['sha256'] == JAR_SHA256 for row in item['artifactFiles'])
    tool = report['linuxAapt2']
    assert (tool['group'], tool['module'], tool['version'], tool['classifier'], tool['extension']) == ('com.android.tools.build', 'aapt2', '9.1.1-14792394', 'linux', 'jar')
    assert tool['bytes'] == LINUX_JAR['bytes'] and tool['sha256'] == LINUX_JAR['sha256']
    path = Path(tool['path']); regular_file(path)
    assert path == SEED / LINUX_JAR['path'] and path.stat().st_size == tool['bytes'] and sha(path) == tool['sha256']
    assert (tool['entry'], tool['elfMagic'], tool['elfClass'], tool['elfMachine']) == ('aapt2', '7f454c46', 2, 62)
    with zipfile.ZipFile(path) as package:
        assert package.namelist().count('aapt2') == 1
        with package.open('aapt2') as executable:
            header = executable.read(20)
        assert header[:4] == b'\x7fELF' and header[4] == 2 and header[5] == 1 and int.from_bytes(header[18:20], 'little') == 62
    return report


def validate_build_report(report, receipt):
    validate_network_policy(report, receipt)
    assert report['status'] == 'PASS' and not report['failures'] and report['gradleVersion'] == '9.3.1' and report['javaVersion']
    assert report['seedRoot'] == str(SEED) and report['snapshot'] == str(SNAPSHOT)
    assert report['requestedTasks'] == ASSEMBLE_TASKS and report['rerunTasks'] is True
    tasks = report['tasks']
    assert len(tasks) == 4 and {row['path'] for row in tasks} == set(ASSEMBLE_TASKS)
    for row in tasks:
        assert row['graphPresent'] is True and row['executed'] is True and row['failure'] is None and row['status'] == 'PASS'
    assert report['resolvedArtifacts']
    regular_file(INITIAL_LOCK)
    assert sha(INITIAL_LOCK) == INITIAL_LOCK_SHA256
    external = {row['path']:row for row in json.loads(INITIAL_LOCK.read_text(encoding='utf-8-sig'))['externalInputs']}
    for row in report['resolvedArtifacts']:
        path = Path(row['path']); regular_file(path)
        assert path.is_absolute()
        if not path.resolve().is_relative_to(SEED.resolve()):
            assert {'path':row['path'], 'bytes':row['bytes'], 'sha256':row['sha256']} == external[row['path']], '构建工件不在owned seed或原锁外部工具白名单'
        assert row['bytes'] > 0 and path.stat().st_size == row['bytes'] and sha(path) == row['sha256']
    return report


def key_certificate(path, environment, deadline):
    private_env = dict(environment, G1_DEBUG_KEY_PASSWORD='android')
    command = [environment['JAVA_HOME'] + '/bin/keytool', '-list', '-v', '-keystore', str(path), '-storepass:env', 'G1_DEBUG_KEY_PASSWORD', '-alias', 'androiddebugkey']
    result = subprocess.run(command, capture_output=True, text=True, env=private_env, timeout=min(30, remaining(deadline)))
    assert result.returncode == 0, '既有debug key证书读取失败'
    certificates = re.findall(r'SHA256:\s*([0-9A-Fa-f:]{95})', result.stdout)
    assert len(certificates) == 1
    return certificates[0].replace(':', '').upper()


def prepare_signing(environment, signing, deadline):
    regular_file(GOLDEN_KEY)
    assert sha(GOLDEN_KEY) == signing['sha256'] and key_certificate(GOLDEN_KEY, environment, deadline) == GOLDEN_CERTIFICATE
    copies = []
    for path in [SEED / 'android-user/debug.keystore', SEED / 'home/.android/debug.keystore']:
        path.parent.mkdir(parents=True, exist_ok=True)
        with GOLDEN_KEY.open('rb') as source, path.open('xb') as target:
            shutil.copyfileobj(source, target)
        path.chmod(0o600)
        assert path.stat().st_mode & 0o777 == 0o600
        assert sha(path) == signing['sha256'] and key_certificate(path, environment, deadline) == GOLDEN_CERTIFICATE
        copies.append({'path':str(path), 'sha256':sha(path), 'certificateSha256':GOLDEN_CERTIFICATE, 'mode':'0600'})
    assert sha(GOLDEN_KEY) == signing['sha256']
    return {'source':str(GOLDEN_KEY), **signing, 'copies':copies, 'newKeyGenerated':False, 'status':'EXISTING_GOLDEN_COPIED_PRIVATE_ONLY'}


def verify_preparation_signing(record, environment, deadline):
    assert sha(GOLDEN_KEY) == record['sha256'] and key_certificate(GOLDEN_KEY, environment, deadline) == GOLDEN_CERTIFICATE
    for row in record['copies']:
        path = Path(row['path']); regular_file(path)
        assert sha(path) == row['sha256'] and path.stat().st_mode & 0o777 == 0o600
        assert key_certificate(path, environment, deadline) == GOLDEN_CERTIFICATE


def preparation_apks(environment, deadline):
    apks = []
    for path in sorted((SNAPSHOT / 'github/mpv-android/app/build/outputs/apk').rglob('*.apk')):
        regular_file(path); remaining(deadline)
        command = [environment['ANDROID_HOME'] + '/build-tools/36.0.0/apksigner', 'verify', '--print-certs', str(path)]
        private_env = environment
        result = subprocess.run(command, capture_output=True, text=True, env=private_env, timeout=min(30, remaining(deadline)))
        unsigned = 'release' in path.parts
        certificates = re.findall(r'certificate SHA-256 digest:\s*([0-9A-Fa-f]{64})', result.stdout)
        if unsigned:
            assert result.returncode != 0 and not certificates, '准备Release必须保持unsigned'
        else:
            assert result.returncode == 0 and certificates and all(value.upper() == GOLDEN_CERTIFICATE for value in certificates)
        apks.append({'path':str(path), 'bytes':path.stat().st_size, 'sha256':sha(path), 'status':'PREPARATION_ONLY', 'unsigned':unsigned, 'certificateSha256':[value.upper() for value in certificates], 'signingCommand':command, 'signingExitCode':result.returncode, 'signingStdout':result.stdout, 'signingStderr':result.stderr})
    assert apks and any(row['unsigned'] for row in apks) and any(not row['unsigned'] for row in apks)
    return {'status':'PREPARATION_ONLY_NOT_CANDIDATE', 'nativeBuild':'NOT_RUN', 'installed':False, 'apks':apks}


def gradle_options(phase):
    return ['--init-script',str(INIT),'-PdeliveryCacheAction=' + ACTION,'-PdeliveryPhase=' + str(phase),
            '-PdeliveryRunId=' + ('ANDROID04-OFFLINE-PREPARATION-V1' if ACTION == 'prepare' else 'ANDROID04-OFFLINE-VALIDATION-V1'),
            '-Pandroid.builder.sdkDownload=false','--offline','--dependency-verification=strict','--no-daemon',
            '--no-build-cache','--no-configuration-cache','--max-workers=1','--stacktrace','--info','--console=plain']


def verify_command_binding(go, command, environment, phase):
    binding = go['phaseCommands'][phase]
    assert binding['argv'] == command and binding['cwd'] == str(SNAPSHOT / 'github/mpv-android')
    assert binding['environment'] == environment, '实际Gradle命令/环境不符合本次完整GO'


class DescendantsUnknownError(RuntimeError):
    pass


def session_processes(session):
    active = []
    for proc in Path('/proc').iterdir():
        if not proc.name.isdigit():
            continue
        try:
            if os.getsid(int(proc.name)) == session:
                status = (proc / 'status').read_text()
                state = next(line.split()[1] for line in status.splitlines() if line.startswith('State:'))
                if state != 'Z':
                    active.append({'pid':int(proc.name), 'state':state})
        except (FileNotFoundError, ProcessLookupError):
            pass
    return active


def process_identity(pid):
    fields = (Path('/proc') / str(pid) / 'stat').read_text().rpartition(') ')[2].split()
    assert len(fields) >= 20, '进程stat字段不足'
    return {'pid':pid, 'startTicks':int(fields[19]), 'group':int(fields[2]), 'session':int(fields[3]), 'state':fields[0]}


def owned_process_witness(deadline):
    # 只保存本次唯一owned路径的匹配事实，不输出其它进程的环境或命令。
    root = str(SNAPSHOT.parent.resolve())
    path_pattern = re.compile(r'(?:^|[=:\s])' + re.escape(root) + r'(?:/|$|\s)')
    environment_names = {'HOME', 'GRADLE_USER_HOME', 'ANDROID_USER_HOME', 'XDG_CACHE_HOME', 'XDG_CONFIG_HOME', 'XDG_DATA_HOME', 'TMPDIR', 'TMP', 'TEMP', 'JAVA_TOOL_OPTIONS'}
    active = []; unknown = []; inspected = 0
    for proc in Path('/proc').iterdir():
        remaining(deadline)
        if not proc.name.isdigit() or int(proc.name) == os.getpid():
            continue
        identity = None
        try:
            status = (proc / 'status').read_text()
            uid = int(next(line.split()[1] for line in status.splitlines() if line.startswith('Uid:')))
            if uid != os.getuid():
                continue
            inspected += 1
            identity = process_identity(int(proc.name))
            if identity['state'] == 'Z':
                continue
            cwd = os.readlink(proc / 'cwd')
            argv = (proc / 'cmdline').read_bytes().decode(errors='replace').split('\0')
            environment = (proc / 'environ').read_bytes().decode(errors='replace').split('\0')
            cwd_match = cwd == root or cwd.startswith(root + '/')
            argument_matches = [value for value in argv if path_pattern.search(value)]
            environment_matches = [value.split('=', 1)[0] for value in environment if '=' in value and value.split('=', 1)[0] in environment_names and path_pattern.search(value.split('=', 1)[1])]
            after = process_identity(int(proc.name))
            if any(after[key] != identity[key] for key in ['startTicks', 'group', 'session']):
                unknown.append({'pid':int(proc.name), 'reason':'PROCESS_IDENTITY_CHANGED_DURING_WITNESS'})
            elif cwd_match or argument_matches or environment_matches:
                active.append({**after, 'cwdMatch':cwd_match, 'cwd':cwd if cwd_match else None, 'argumentMatches':argument_matches, 'environmentKeys':environment_matches})
        except (FileNotFoundError, ProcessLookupError):
            if proc.exists():
                try:
                    after = process_identity(int(proc.name))
                    if after['state'] == 'Z':
                        continue
                except (FileNotFoundError, ProcessLookupError):
                    continue
                except Exception:
                    pass
                unknown.append({'pid':int(proc.name), 'identity':identity, 'reason':'LIVE_PROCESS_INSPECTION_INCOMPLETE'})
        except Exception as error:
            unknown.append({'pid':int(proc.name), 'identity':identity, 'reason':type(error).__name__})
    return {'status':'GONE' if not active and not unknown else 'UNKNOWN_BLOCK_NEXT_HEAVY', 'root':root, 'scopeUid':os.getuid(), 'sameUidInspected':inspected, 'active':active, 'unknown':unknown, 'epoch':time.time(), 'basis':'本次唯一owned-root的cwd/argv/受控环境交叉见证；session空不能单独通过'}


def require_owned_gone(name, deadline):
    try:
        witness = owned_process_witness(deadline)
        save(OUT, name, witness)
    except Exception as error:
        raise DescendantsUnknownError('owned见证获取或保存失败：' + name) from error
    if witness['status'] != 'GONE':
        raise DescendantsUnknownError('owned范围有存活进程或无法核对；见证：' + name)
    return witness


def run_gradle(command, environment, phase, deadline):
    # 先落真实child事实，再独立核对/记录后代守卫；后代异常不能覆盖原child首错。
    result = {'phase':phase + '-gradle', 'started':False, 'childExitCode':None, 'primaryError':None, 'guardError':None, 'descendantsStatus':'UNKNOWN_BLOCK_NEXT_HEAVY', 'cleanupActions':[]}
    current = environment
    process = None; identity = None; interrupted = False
    try:
        require_owned_gone(phase + '-owned-before.json', deadline)
        with (OUT / ('gradle-' + phase + '.log')).open('x', encoding='utf-8') as log:
            launch_epoch = time.time()
            process = subprocess.Popen(command, cwd=SNAPSHOT / 'github/mpv-android', env=current, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
            result['started'] = True
            try:
                identity = process_identity(process.pid)
                assert identity['group'] == process.pid and identity['session'] == process.pid
            except (FileNotFoundError, ProcessLookupError):
                # 极短child可在读取stat前退出；没有身份时不发任何组信号。
                assert process.poll() is not None
            save(OUT, phase + '-session.json', {'pid':process.pid, 'group':process.pid, 'session':process.pid, 'identity':identity, 'launchEpoch':launch_epoch, 'startEpoch':time.time()})
            code = process.wait(timeout=max(0.001, remaining(deadline) - 30))
            result['childExitCode'] = code
            if code != 0:
                result['primaryError'] = {'phase':phase + '-gradle', 'exitCode':code}
    except Exception as error:
        interrupted = process is not None
        failure = {'phase':phase + '-gradle', 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
        if process is None and isinstance(error, DescendantsUnknownError):
            result['guardError'] = failure
        else:
            result['primaryError'] = failure
        if process is not None:
            # 只在leader的PID/startTicks/group/session仍是本次身份时信号原pgid。
            # leader已退或身份未知时不按组号猜测，更不杀setsid逃逸或其它进程。
            try:
                for sig in [signal.SIGTERM, signal.SIGKILL]:
                    if process.poll() is not None:
                        break
                    assert identity is not None, '缺少本次leader身份，不发组信号'
                    actual = process_identity(process.pid)
                    assert all(actual[key] == identity[key] for key in ['pid', 'startTicks', 'group', 'session']), 'leader身份变化，不发组信号'
                    assert actual['group'] == process.pid and actual['session'] == process.pid
                    os.killpg(process.pid, sig)
                    result['cleanupActions'].append({'group':process.pid, 'leaderStartTicks':identity['startTicks'], 'signal':int(sig)})
                    try:
                        process.wait(timeout=min(5, remaining(deadline)))
                    except subprocess.TimeoutExpired:
                        continue
                result['childExitCode'] = process.poll()
            except Exception as cleanup_error:
                result['guardError'] = {'phase':phase + '-cleanup', 'type':type(cleanup_error).__name__, 'message':str(cleanup_error)}
    # 无论后代/写证据是否失败，result内已经取得的真实退出都返回main。
    try:
        save(OUT, 'raw-' + phase + '-gradle-exit.json', {'exitCode':result['childExitCode'], 'endEpoch':time.time(), 'interrupted':interrupted, 'started':result['started']})
        active = session_processes(process.pid) if process is not None else []
        session_status = 'SESSION_EMPTY' if not active else 'SESSION_ACTIVE'
        save(OUT, phase + '-session-after.json', {'status':session_status, 'active':active, 'directExitCode':result['childExitCode']})
        witness = owned_process_witness(deadline)
        save(OUT, phase + '-owned-after.json', witness)
        if active or witness['status'] != 'GONE':
            raise DescendantsUnknownError('session或owned范围有存活/未知；不会将空session提升为全部后代GONE')
        if not interrupted and result['started']:
            result['descendantsStatus'] = 'GONE'
    except Exception as error:
        result['guardError'] = result['guardError'] or {'phase':phase + '-descendants', 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
    try:
        save(OUT, phase + '-descendants.json', result)
    except Exception as error:
        result['guardError'] = result['guardError'] or {'phase':phase + '-descendant-record', 'type':type(error).__name__, 'message':str(error)}
        result['descendantsStatus'] = 'UNKNOWN_BLOCK_NEXT_HEAVY'
    return result



def phase_cache_guard(snapshot, original_before, deadline):
    assert cache_inventory(INITIAL_CACHE, deadline) == original_before, '原Linux缓存前后变化'
    for source in snapshot_sources(snapshot):
        assert source_inventory(source, deadline) == source['rows'], '输入缓存源前后变化：' + source['id']
    artifacts, metadata = cache_inventory(SEED, deadline)
    expected = [row for row in snapshot_cache_rows(snapshot) if immutable_cache(row['path'])]
    assert artifacts == expected, 'owned不可变工件缺失、新增或变字节；隔离失败不推广'
    return artifacts, metadata


def network_observations():
    observations = []
    locked = {}
    if INPUT_SNAPSHOT is not None and INPUT_SNAPSHOT.is_file():
        for row in snapshot_cache_rows(json.loads(INPUT_SNAPSHOT.read_text(encoding='utf-8-sig'))):
            parts = PurePosixPath(row['path']).parts
            if parts[:4] == ('gradle-home', 'caches', 'modules-2', 'files-2.1') and len(parts) == 9:
                group, module, version, _, filename = parts[4:]
                locked.setdefault('/'.join([group.replace('.', '/'), module, version, filename]), []).append(row)
    for phase in ['phase1', 'phase2']:
        path = OUT / ('gradle-' + phase + '.log')
        if path.exists():
            for number, line in enumerate(path.read_text(encoding='utf-8', errors='replace').splitlines(), 1):
                for url in re.findall(r"https://(?:repo\.maven\.apache\.org/maven2/|dl\.google\.com/dl/android/maven2/)[^\s\]\)>'\"]+", line):
                    url = url.rstrip('.,;')
                    maven_path = url.split('/maven2/', 1)[1].split('?', 1)[0]
                    selected = locked.get(maven_path, [])
                    observations.append({'phase':phase, 'line':number, 'url':url, 'file':maven_path.rsplit('/', 1)[-1], 'lockedArtifacts':selected, 'oldAndNewSha256':'UNCHANGED_LOCKED_ROWS' if selected else 'UNKNOWN_METADATA_OR_UNMAPPED', 'observation':'DOWNLOADING_OBSERVED_NOT_TRANSFER_COMPLETION' if 'Downloading' in line else 'RESOURCE_MISSING' if 'Resource missing' in line else 'OFFICIAL_URL_OBSERVED'})
    return {'action':ACTION, 'networkAllowed':False, 'observations':observations, 'unobservedSources':'UNKNOWN', 'exactHttpCount':'UNKNOWN', 'redirectChains':'UNKNOWN', 'seedArtifactDownloads':'UNKNOWN_NOT_INFERRED_FROM_SEED_EXISTENCE', 'boundary':'公共GAV与实际工件守卫；不保证未知classifier从未HTTP，未知内容发现即隔离失败'}


def main():
    start = time.time(); deadline = time.monotonic() + 1800
    first_error = None; guard_error = None; child_exit = None; outer_exit = 1
    descendants = 'NOT_STARTED'; before = None; source_rows = None; go_hash = None; input_snapshot = None
    phase1_receipt = phase2_receipt = None
    signing = None; environment = None; phase_exits = []; phase_executions = []; phase = 'prepare'; seed_started = False
    try:
        assert len(sys.argv) == 2 and sys.argv[1] in ACTION_DIRECTORIES
        select_action(sys.argv[1])
        assert OUT.is_dir() and not SEED.exists()
        assert not any(path.is_symlink() for base in [OUT, SEED] for path in [base, *base.parents])
        for name in ['prepare-owned-cache-outer-result.json', 'runtime-artifacts-report.json', 'build-dependencies-report.json', 'preflight-command.json', 'assemble-command.json', 'gradle-phase1.log', 'gradle-phase2.log', 'cache-original-before.json', 'cache-original-after.json', 'cache-inputs-after.json', 'cache-metadata-after.json', 'bootstrap-inputs.json', 'runtime-env.json', 'raw-phase1-gradle-exit.json', 'raw-phase2-gradle-exit.json', 'source-mirror-after.json', 'preparation-signing.json', 'preparation-apks.json', 'phase1-source-closure-receipt-v1.json', 'phase2-source-closure-receipt-v1.json', 'phase1-source-closure-invalidation-v1.json', 'phase2-source-closure-invalidation-v1.json', 'phase2-runtime-artifacts-report.json', 'owned-tool-overlays.json', 'attempt-consumed-v1.json', 'phase1-session.json', 'phase2-session.json', 'phase1-descendants.json', 'phase2-descendants.json', 'frozen-acquired-cache-v1.json', 'network-observations-v1.json', 'phase1-owned-before.json', 'phase1-owned-after.json', 'phase1-session-after.json', 'phase2-owned-before.json', 'phase2-owned-after.json', 'phase2-session-after.json', 'phase1-owned-boundary.json', 'freeze-owned-before.json']:
            assert not (OUT / name).exists(), '不覆盖准备证据：' + name
        go, source_rows, initial, input_snapshot = verify_bootstrap_inputs(deadline)
        remaining(deadline)
        save(OUT,'attempt-consumed-v1.json',{'freezeReference':FREEZE,'action':ACTION,'goSha256':sha(OUT / 'supplement-source-go-v1.json'),'startedEpoch':start})
        go_hash = sha(OUT / 'supplement-source-go-v1.json')
        resource_gate(OUT, 'cache-' + ACTION, go)
        assert subprocess.check_output(['findmnt', '-n', '-o', 'FSTYPE', '-T', str(PROJECT)], text=True, timeout=min(10, remaining(deadline))).strip() == 'ext4'
        before = cache_inventory(INITIAL_CACHE, deadline)
        assert before[0] == sorted(initial['cacheInputs'], key=lambda row:row['path'])
        save(OUT, 'cache-original-before.json', {'artifacts':before[0], 'metadata':before[1], 'source':str(INITIAL_CACHE)})
        save(OUT, 'bootstrap-inputs.json', {'sourceGoSha256':go_hash,'action':ACTION,'networkAllowed':False,
            'freezeReference':FREEZE,'requestSourceSha256':go['requestSourceSha256'],'legacyRequestBindingSha256':go['legacyRequestBindingSha256'],
            'requestBindingSha256':go['requestBindingSha256'],'contextualManifestSha256':go['contextualManifestSha256'],
            'verificationMetadataSha256':go['verificationMetadataSha256'],'toolInputsSha256':go['toolInputsSha256'],
            'initialCacheLockSha256':INITIAL_LOCK_SHA256,'baseCacheLockSha256':BASE_LOCK_SHA256,'inputSnapshotSha256':go['inputSnapshotSha256'],
            'preparerSha256':go['preparerSha256'],'initSha256':go['initSha256'],'prepareHelperSha256':go['prepareHelperSha256'],
            'sourcePathsSha256':go['sourcePathsSha256'],'manifestSha256':go['manifestSha256'],'packageSha256':go['packageSha256'],
            'goldenSigning':go['goldenSigning'],'cacheSources':input_snapshot['sources']})
        SNAPSHOT.mkdir(parents=True)
        seed_started = True
        with zipfile.ZipFile(ROOT / 'source.zip') as package:
            assert len(package.namelist()) == len(source_rows) and set(package.namelist()) == {row['path'] for row in source_rows}
            for row in source_rows:
                remaining(deadline)
                destination = SNAPSHOT / row['path']; destination.parent.mkdir(parents=True, exist_ok=True)
                with package.open(row['path']) as source, destination.open('xb') as target:
                    shutil.copyfileobj(source, target)
        verify_mirror(SNAPSHOT, source_rows)
        for cache_source in snapshot_sources(input_snapshot):
            for row in cache_source['rows']:
                remaining(deadline)
                name = PurePosixPath(row['path']).name
                if row['path'].startswith('gradle-home/caches/modules-2/') and (name.endswith('.lock') or name == 'gc.properties'):
                    continue
                source = Path(cache_source['sourceRoot']) / row['path']
                destination = SEED / row['path']
                regular_file(source)
                assert source.stat().st_size == row['bytes'] and sha(source) == row['sha256']
                destination.parent.mkdir(parents=True, exist_ok=True)
                with source.open('rb') as stream, destination.open('xb') as target:
                    shutil.copyfileobj(stream, target)
                assert destination.stat().st_size == row['bytes'] and sha(destination) == row['sha256'] == sha(source)
        for cache_source in snapshot_sources(input_snapshot):
            assert source_inventory(cache_source, deadline) == cache_source['rows'], '复制期间补充缓存源变化：' + cache_source['id']
        seed_before = cache_inventory(SEED, deadline)
        expected_rows = snapshot_cache_rows(input_snapshot)
        assert seed_before == ([row for row in expected_rows if immutable_cache(row['path'])], [row for row in expected_rows if not immutable_cache(row['path'])]), '完整seed复制集合不符'
        writable = {'HOME':'home', 'GRADLE_USER_HOME':'gradle-home', 'ANDROID_USER_HOME':'android-user', 'XDG_CACHE_HOME':'xdg-cache', 'XDG_CONFIG_HOME':'xdg-config', 'XDG_DATA_HOME':'xdg-data', 'TMPDIR':'tmp', 'TMP':'tmp', 'TEMP':'tmp'}
        environment = clean_environment(SEED)
        for directory in set(writable.values()):
            (SEED / directory).mkdir(exist_ok=True)
        overlays = install_owned_tools(SEED,TOOLS,deadline)
        verify_prepared_mirror(SNAPSHOT,source_rows,overlays)
        save(OUT,'runtime-env.json',environment)
        save(OUT,'owned-tool-overlays.json',overlays)
        assert key_certificate(GOLDEN_KEY,environment,deadline) == GOLDEN_CERTIFICATE
        phase = 'phase1-gradle'
        options = gradle_options(1)
        command = ['/bin/sh',str(GRADLE_DISTRIBUTION / 'bin/gradle'),':app:verifyDeliveryBuildDependencies'] + options
        verify_command_binding(go,command,environment,'phase1')
        save(OUT, 'preflight-command.json', {'argv':command, 'cwd':str(SNAPSHOT / 'github/mpv-android'), 'environment':environment, 'startEpoch':start, 'timeoutSeconds':remaining(deadline), 'networkAllowed':False, 'action':ACTION})
        descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
        execution = run_gradle(command, environment, 'phase1', deadline)
        phase_executions.append(execution)
        child_exit = execution['childExitCode']; descendants = execution['descendantsStatus']
        if execution['started']:
            phase_exits.append({'phase':phase, 'exitCode':child_exit})
        first_error = first_error or execution['primaryError'] or execution['guardError']
        guard_error = guard_error or execution['guardError']
        if child_exit == 0 and first_error is None and guard_error is None and descendants == 'GONE':
            phase1_receipt = validate_vm_receipt(1,execution,go)
            validate_runtime_report(json.loads((OUT / 'runtime-artifacts-report.json').read_text(encoding='utf-8')),phase1_receipt)
            phase = 'phase1-boundary'
            require_owned_gone('phase1-owned-boundary.json', deadline)
            phase_cache_guard(input_snapshot, before, deadline)
            verify_bootstrap_inputs(deadline)
            phase = 'phase2-signing'
            signing = prepare_signing(environment, go['goldenSigning'], deadline)
            save(OUT, 'preparation-signing.json', signing)
            resource_gate(OUT, 'cache-' + ACTION + '-assemble', go)
            phase = 'phase2-gradle'
            command = ['/bin/sh',str(GRADLE_DISTRIBUTION / 'bin/gradle'),':app:verifyDeliverySourceClosure'] + ASSEMBLE_TASKS + gradle_options(2) + ['--rerun-tasks']
            verify_command_binding(go,command,environment,'phase2')
            save(OUT, 'assemble-command.json', {'argv':command, 'cwd':str(SNAPSHOT / 'github/mpv-android'), 'environment':environment, 'startEpoch':time.time(), 'timeoutSeconds':remaining(deadline), 'networkAllowed':False, 'action':ACTION, 'outputs':'PREPARATION_ONLY_NOT_CANDIDATE', 'nativeBuild':'NOT_RUN'})
            child_exit = None
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
            execution = run_gradle(command, environment, 'phase2', deadline)
            phase_executions.append(execution)
            child_exit = execution['childExitCode']; descendants = execution['descendantsStatus']
            if execution['started']:
                phase_exits.append({'phase':phase, 'exitCode':child_exit})
            first_error = first_error or execution['primaryError'] or execution['guardError']
            guard_error = guard_error or execution['guardError']
            if child_exit == 0 and first_error is None and guard_error is None and descendants == 'GONE':
                phase = 'phase2-postbuild'
                phase2_receipt = validate_vm_receipt(2,execution,go,phase1_receipt)
                validate_runtime_report(json.loads((OUT / 'phase2-runtime-artifacts-report.json').read_text(encoding='utf-8')),phase2_receipt)
                validate_build_report(json.loads((OUT / 'build-dependencies-report.json').read_text(encoding='utf-8')),phase2_receipt)
                save(OUT, 'preparation-apks.json', preparation_apks(environment, deadline))
    except Exception as error:
        first_error = first_error or {'phase':phase, 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
        if type(error).__name__ in ['TimeoutExpired', 'TimeoutError', 'DescendantsUnknownError']:
            descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
    finally:
        try:
            if source_rows is not None:
                remaining(deadline)
                verify_bootstrap_inputs(deadline)
                assert sha(OUT / 'supplement-source-go-v1.json') == go_hash
                if SNAPSHOT.exists():
                    save(OUT, 'source-mirror-after.json', verify_mirror(SNAPSHOT, source_rows))
            if before is not None:
                after = cache_inventory(INITIAL_CACHE, deadline)
                save(OUT, 'cache-original-after.json', {'artifacts':after[0], 'metadata':after[1]})
                assert after == before, '原缓存前后变化'
            if TOOLS is not None:
                verify_tool_inputs(TOOLS,deadline)
            for number in [1,2]:
                assert not (OUT / ('phase' + str(number) + '-source-closure-invalidation-v1.json')).exists(), 'VM晚消费使收据失效'
            if input_snapshot is not None:
                for source in snapshot_sources(input_snapshot):
                    assert source_inventory(source, deadline) == source['rows'], '预检后补充缓存源变化：' + source['id']
            if seed_started:
                if signing is not None:
                    verify_preparation_signing(signing, environment, deadline)
                else:
                    for key in [SEED / 'android-user/debug.keystore', SEED / 'home/.android/debug.keystore']:
                        if key.exists():
                            regular_file(key)
                            assert sha(key) == go['goldenSigning']['sha256'] and key.stat().st_mode & 0o777 == 0o600
                artifacts, metadata = cache_inventory(SEED, deadline)
                save(OUT, 'cache-inputs-after.json', artifacts)
                save(OUT, 'cache-metadata-after.json', metadata)
                expected = [row for row in snapshot_cache_rows(input_snapshot) if immutable_cache(row['path'])]
                assert artifacts == expected, 'seed不可变工件变化或缺项'
            if child_exit == 0 and len(phase_exits) == 2:
                report = json.loads((OUT / 'runtime-artifacts-report.json').read_text())
                validate_runtime_report(report,phase1_receipt)
                validate_build_report(json.loads((OUT / 'build-dependencies-report.json').read_text()),phase2_receipt)
                assert (OUT / 'preparation-apks.json').is_file() and signing is not None
                remaining(deadline)
        except Exception as error:
            guard_error = guard_error or {'phase':'postguard', 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
            first_error = first_error or guard_error
            if type(error).__name__ in ['TimeoutExpired', 'TimeoutError', 'DescendantsUnknownError']:
                descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY'
        outer_exit = 0 if len(phase_exits) == 2 and all(row['exitCode'] == 0 for row in phase_exits) and first_error is None and guard_error is None else child_exit if child_exit is not None and child_exit > 0 else 1
        if descendants == 'UNKNOWN_BLOCK_NEXT_HEAVY':
            outer_exit = 124
        if OUT is not None and OUT.is_dir():
            try:
                save(OUT, 'network-observations-v1.json', network_observations())
            except Exception as error:
                guard_error = guard_error or {'phase':'network-observations', 'type':type(error).__name__, 'message':str(error)}
                first_error = first_error or guard_error
                outer_exit = outer_exit or 1
        if outer_exit == 0:
            try:
                assert descendants == 'GONE'
                require_owned_gone('freeze-owned-before.json', deadline)
                if ACTION == 'prepare':
                    artifacts, metadata = phase_cache_guard(input_snapshot, before, deadline)
                    save(OUT, 'frozen-acquired-cache-v1.json', {'status':'ACQUIRED_PREPARATION_ONLY', 'action':ACTION, 'sourceRoot':str(SEED), 'sourceGoSha256':go_hash, 'packageSha256':SOURCE_HASHES['packageSha256'], 'artifacts':artifacts, 'rows':sorted(artifacts + metadata, key=lambda row:row['path']), 'metadataOrigin':'HISTORICAL03_READ_ONLY_DATA_THEN_CURRENT04_INDEPENDENT_OFFLINE', 'ownedWitnessSha256':sha(OUT / 'freeze-owned-before.json'), 'descendantsStatus':'GONE'})
            except Exception as error:
                guard_error = {'phase':'freeze-acquired-input', 'type':type(error).__name__, 'message':str(error), 'traceback':traceback.format_exc()}
                first_error = first_error or guard_error
                descendants = 'UNKNOWN_BLOCK_NEXT_HEAVY' if isinstance(error, (DescendantsUnknownError, TimeoutError)) else descendants
                outer_exit = 124 if descendants == 'UNKNOWN_BLOCK_NEXT_HEAVY' else 1
        terminal = {'status':('ACQUIRED_PREPARATION_ONLY' if ACTION == 'prepare' else 'BUILD_DEPENDENCIES_VERIFIED_PREPARATION_ONLY') if outer_exit == 0 else 'FAILED_NOT_PUBLISHED', 'outerExitCode':outer_exit, 'childExitCode':child_exit, 'phaseExits':phase_exits, 'phaseExecutions':phase_executions, 'firstError':first_error, 'guardError':guard_error, 'descendantsStatus':descendants, 'startEpoch':start, 'endEpoch':time.time(), 'networkAllowed':False, 'action':ACTION, 'nativeBuild':'NOT_RUN', 'build':'PREPARATION_ASSEMBLE_ATTEMPTED' if len(phase_exits) == 2 or phase == 'phase2-gradle' else 'NOT_RUN', 'signing':'EXISTING_GOLDEN_PRIVATE_ONLY' if signing is not None else 'NOT_COMPLETED', 'candidate':'NOT_CREATED', 'installed':False}
        if OUT is not None and OUT.is_dir():
            try:
                save(OUT, 'prepare-owned-cache-outer-result.json', terminal)
            except Exception as error:
                terminal['recordError'] = {'type':type(error).__name__, 'message':str(error)}
                terminal['firstError'] = first_error or terminal['recordError']
                terminal['outerExitCode'] = outer_exit = outer_exit or 1
                terminal['status'] = 'FAILED_NOT_PUBLISHED'
        print(json.dumps(terminal, ensure_ascii=False), flush=True)
    return outer_exit


if __name__ == '__main__':
    raise SystemExit(main())
