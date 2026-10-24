"""按已审核范围原样归档证据；构建包与二进制保留在项目交付目录。"""
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
SOURCE = ROOT / 'tmp/data/delivery-20261021/s4-text-recreate'
TARGET = ROOT / 'docs/provenance/delivery-20261021/s4-text-recreate-local-closure'
ALLOWED = {'.json', '.xml', '.log', '.py', '.txt', '.kt', '.cpp', '.sh', '.diff', '.jsonl', '.conf', '.before', '.h'}


def digest(data):
    return hashlib.sha256(data).hexdigest().upper()


def save(path, value):
    with path.open('x', encoding='utf-8', newline='\n') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


assert ROOT == Path('E:/Qin/ai/redroid_player').resolve(), ROOT
assert not TARGET.exists(), 'ARCHIVE_ALREADY_EXISTS'
assert SOURCE.is_dir() and not SOURCE.is_symlink()
review = SOURCE / 'independent-final-evidence-review-v1.json'
closure = SOURCE / 's4-local-test-closure-1022.json'
assert digest(review.read_bytes()) == '44B4A81C5D6662B900EA8C58B5DC5F9F8CA4411D8BA171F96ACC7C3778072E48'
assert digest(closure.read_bytes()) == '8F95B8DEC94FC75CA71689271074E7E202C2F4FCE784BCEE33E1C8D7F36231AE'
assert json.loads(closure.read_text(encoding='utf-8'))['testWindow'] == 'CLOSED'
assert json.loads(review.read_text(encoding='utf-8'))['counts']['Required'] == 0

selected = []
retained = []
for path in sorted(SOURCE.rglob('*')):
    assert not path.is_symlink(), path
    if not path.is_file():
        continue
    relative = path.relative_to(SOURCE)
    if relative.parts[0] == 'doc-sync-preparation-1022' or path == Path(__file__).resolve():
        continue
    if path.suffix.lower() in ALLOWED:
        selected.append((path, Path('evidence') / relative))
    else:
        data = path.read_bytes()
        retained.append({'source': str(path.relative_to(ROOT)).replace('\\', '/'), 'bytes': len(data), 'sha256': digest(data), 'status': 'RETAINED_LOCAL_NOT_GIT_PAYLOAD'})

for name in ['product-priority-update-v1.json', 'live-git-baseline-v1.json']:
    path = ROOT / 'tmp/data/delivery-20261021/resume-20261022' / name
    selected.append((path, Path('context') / name))
path = ROOT / 'tmp/data/delivery-20261021/execution-policy-override-v1.json'
selected.append((path, Path('context') / path.name))
selected.append((Path(__file__).resolve(), Path('context') / Path(__file__).name))

TARGET.mkdir(parents=True)
payloads = []
for source, relative in selected:
    original = source.read_bytes()
    text = original.decode('utf-8')
    # 只隐去公开 Debug 默认签名参数；不改变密码测试正文或原始证据。
    text, changed = re.subn(r'(android\.injected\.signing\.(?:store|key)\.password=)android', r'\1[PUBLIC_DEBUG_DEFAULT_REDACTED]', text)
    data = text.encode('utf-8') if changed else original
    destination = TARGET / relative
    destination.parent.mkdir(parents=True, exist_ok=True)
    with destination.open('xb') as stream:
        stream.write(data)
    assert destination.read_bytes() == data
    assert source.read_bytes() == original
    payloads.append({'path': str(relative).replace('\\', '/'), 'bytes': len(data), 'sha256': digest(data), 'source': str(source.relative_to(ROOT)).replace('\\', '/'), 'originalBytes': len(original), 'originalSha256': digest(original), 'mode': 'PUBLIC_DEBUG_ARGUMENT_REDACTED' if changed else 'BYTE_EXACT', 'replacementCount': changed})

save(TARGET / 'retained-local-artifacts.json', retained)
data = (TARGET / 'retained-local-artifacts.json').read_bytes()
payloads.append({'path': 'retained-local-artifacts.json', 'bytes': len(data), 'sha256': digest(data), 'mode': 'LOCAL_ARTIFACT_HASH_INDEX_ONLY'})
save(TARGET / 'payload-index.json', payloads)
assert all((TARGET / row['path']).is_file() and digest((TARGET / row['path']).read_bytes()) == row['sha256'] for row in payloads)
xml = [row for row in payloads if row['path'].endswith('.xml')]
assert sum('/second-green-related-01/test-results/' in row['path'] for row in xml) == 8
assert sum('/full-jvm-01/test-results/' in row['path'] for row in xml) == 174
manifest = {
    'schemaVersion': 1,
    'date': '2026-10-22',
    'status': 'ARCHIVED_FOR_INDEPENDENT_DOCUMENT_REVIEW_NOT_GLOBAL_DELIVERY',
    'scope': 'S4_F03_LOCAL_CODE_TEST_BUILD_AND_OWNED_SAMBA',
    'payloadCount': len(payloads),
    'payloadBytes': sum(row['bytes'] for row in payloads),
    'payloadIndexSha256': digest((TARGET / 'payload-index.json').read_bytes()),
    'independentEvidenceReviewSha256': digest(review.read_bytes()),
    'testClosureSha256': digest(closure.read_bytes()),
    'allPayloadsVerified': True,
    'rawXmlFiles': len(xml),
    'targetedXmlFiles': 8,
    'fullJvmXmlFiles': 174,
    'retainedLocalArtifacts': len(retained),
    'binaryPayloads': 0,
    'sourceOriginalsUnmodified': True,
    'GATED_CANDIDATE_SHA': 'NOT_CREATED',
    'RC': 'NOT_COMPLETED',
    'FINAL_INTEGRATION': 'NOT_COMPLETED',
    'UNATTENDED_MULTI_ENDPOINT_DELIVERY': 'BLOCKED'
}
save(TARGET / 'manifest.json', manifest)
print(json.dumps({'manifestSha256': digest((TARGET / 'manifest.json').read_bytes()), **manifest}, ensure_ascii=False))
