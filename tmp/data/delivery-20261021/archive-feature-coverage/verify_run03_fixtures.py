import hashlib,json
from pathlib import Path
out=Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/archive-feature-coverage/stage-a-run-03')
fixtures=out/'fixtures'
proof=[]
for case in ['A-V01','A-V02']:
    dirs=sorted(p for p in fixtures.glob(case+'-*') if p.is_dir())
    original=next(p for p in dirs if (p/'fixture.7z.001').exists())
    reference=next(p for p in dirs if (p/'reference.7z').exists())
    volumes=sorted(original.glob('fixture.7z.*'))
    logical=b''.join(p.read_bytes() for p in volumes)
    ref=(reference/'reference.7z').read_bytes()
    assert logical==ref
    assert 'FIXTURE_VALIDATED' in (original/'manifest.txt').read_text()
    assert 'FIXTURE_VALIDATED' in (reference/'manifest.txt').read_text()
    proof.append({'case':case,'volumes':[{'path':str(p.relative_to(out)),'bytes':p.stat().st_size,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in volumes],'reference':str((reference/'reference.7z').relative_to(out)),'referenceBytes':len(ref),'referenceSha256':hashlib.sha256(ref).hexdigest(),'concatenatedRawVolumesExactlyMatchReference':True,'actualSingleStreamDecode':'PASS_5_ITEMS_32773_BYTES_0_RESIDUALS','productMultiVolumeAcceptance':'FAIL_INSPECT_103' if case=='A-V01' else 'NOT_RUN_AFTER_FIRST_FAILURE'})
summary={'run':'stage-a-run-03','exitCode':1,'classification':'VALIDATED_RAW_MULTIVOLUME_INSPECT_PRODUCT_RED_CANDIDATE','rootCause':'PENDING_INDEPENDENT_FINDING_REVIEW_NO_PRODUCTION_AUTHORITY','legacyIdentityCases':56,'legacyIdentityFailures':0,'passed':['A-H01','A-C01','A-C02','A-C04','A-C05','A-V01','A-V02'],'failed':{'case':'A-C03','phase':'original_split_inspect','expected':0,'actual':103,'error':'ARCHIVE_EXTRACT_UNSUPPORTED_FORMAT'},'notRun':['A-C06','A-S01','A-S02'],'fixtureProof':proof,'sourceFiles':1926,'sourceWindowsMirrorZip':'UNCHANGED','sourceWindowClosed':True,'activeHeavy':False,'asanUbsanDiagnostics':'NONE_REPORTED_IN_THIS_RUN','singleChineseEvidence':'HOST_NATIVE_ONLY_NOT_JNI_UI_SMB_DEVICE','productionChanged':False,'next':'INDEPENDENT_FINDING_PLAN_REVIEW_NEW_PRODUCTION_FREEZE_REQUIRED','devicesGitFormalMd':'NOT_RUN','delivery':'BLOCKED'}
with (out/'classification.json').open('x') as f:json.dump(summary,f,ensure_ascii=False,indent=2)
print(json.dumps({'proofs':len(proof),'rawReferenceIdentity':'EXACT','exitCode':1,'productRed':'A-C03_INSPECT_103'}))