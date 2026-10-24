"""只读核验本轮既有 QA 产物，不调用 Gradle 或 NDK。"""
import hashlib,json,os,re,shutil,subprocess,sys,traceback,zipfile
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
ARCHIVE=ROOT/'tmp/data/delivery-20261021/sevenzip-split-stream'
BASE=ARCHIVE/'android-qa-01'
OUT=BASE/'post-validation-03'
SNAP=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/sevenzip-split-stream/android-qa-01/snapshot')
APP=SNAP/'github/mpv-android'
REVIEW=ARCHIVE/'qa-dependency-admission-review-v1.json'
EXPECTED_REVIEW=sys.argv[1].lower()
CERT='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(n,v):
    with (OUT/n).open('x') as f:json.dump(v,f,ensure_ascii=False,indent=2)
def main():
    OUT.mkdir(exist_ok=False)
    assert sha(REVIEW)==EXPECTED_REVIEW
    contract=ARCHIVE/'qa-postvalidation-contract-review-v1.json'
    assert sha(contract)=='4830b8b7e025e5029ccd49efcf7c7bb641df7e0e3277b17ba6a33c4465731932'
    save('contract-review-binding.json',{'path':str(contract),'sha256':sha(contract),'review':json.loads(contract.read_text())})
    review=json.loads(REVIEW.read_text())
    assert review['counts']['critical']==0 and review['counts']['required']==0
    for binding in review['binding'].values():assert sha(ROOT/binding['path'])==binding['sha256'].lower()
    save('dependency-review-binding.json',{'path':str(REVIEW),'sha256':sha(REVIEW),'review':review})
    rows=json.loads((BASE/'source-before.json').read_text());binding=json.loads((BASE/'package-binding.json').read_text())
    def verify():
        assert sha(BASE/'source-before.json')==binding['manifestSha256'] and sha(BASE/'source.zip')==binding['packageSha256']
        for r in rows:
            for base in [ROOT,SNAP]:
                p=base/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256'],r['path']
        return {'sourceFiles':len(rows),'windowsMirrorZipMatch':True}
    save('source-before-validation.json',verify())
    assert json.loads((BASE/'native-execution-result.json').read_text())['exitCode']==0
    assert json.loads((BASE/'gradle-execution-result.json').read_text())['exitCode']==0
    native=json.loads((BASE/'native-identity.json').read_text());ndk=Path(native['packaged']['path'])
    assert sha(ndk)==native['packaged']['sha256']=='744133b07246e9cba54248f5b72da5804458d18a253e379b43612bbf1279af89'
    key=Path('/mnt/c/Users/huang/.android/debug.keystore');s=key.stat();keybefore={'path':str(key.resolve()),'bytes':s.st_size,'mtimeNs':s.st_mtime_ns}
    assert keybefore==json.loads((BASE/'key-before.json').read_text())
    env=os.environ.copy();env.update(json.loads((BASE/'gradle-command.json').read_text())['environment'])
    tools=Path('/home/huang/android-sdk/build-tools/36.0.0')
    raw=json.loads((BASE/'raw-apk-output-identities.json').read_text());assert len(raw)==3
    metadata={}
    for p in (APP/'app/build/outputs/apk').rglob('output-metadata.json'):
        value=json.loads(p.read_text());assert value['variantName']==('defaultQaAndroidTest' if 'androidTest' in str(p) else 'defaultQa')
        for element in value['elements']:metadata[str(p.parent/element['outputFile'])]={'variant':value['variantName'],'element':element}
        shutil.copyfile(p,OUT/(('androidTest-' if 'androidTest' in str(p) else 'app-')+'output-metadata.json'))
    mainso=[r for r in rows if r['path'].startswith('github/mpv-android/app/src/main/jniLibs/x86_64/') and r['path'].endswith('.so')];assert len(mainso)==17
    testso=[r for r in rows if r['path'].startswith('github/mpv-android/app/src/androidTest/jniLibs/') and r['path'].endswith('.so')]
    assert len(testso)==1 and testso[0]['path'].endswith('/x86_64/libr1_retained_readonly.so') and testso[0]['bytes']==313152 and testso[0]['sha256']=='d69fbcea7c123771fd5a5bc55e03f7e346eb64d9a67bb8332eb65a7c3d389448'
    save('native-set-preflight.json',{'mainCount':17,'testCount':1,'testSource':testso,'testProvenance':'PREBUILT_NOT_REBUILT_THIS_SCOPE'})
    expected={'lib/x86_64/'+Path(r['path']).name:(sha(ndk) if Path(r['path']).name=='libplayer.so' else r['sha256']) for r in mainso}
    artifacts=[]
    for original in raw:
        apk=Path(original['path']);assert sha(apk)==original['sha256'] and apk.stat().st_size==original['bytes']
        meta=metadata[str(apk)]
        sign=subprocess.run([str(tools/'apksigner'),'verify','--verbose','--print-certs',str(apk)],env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-signer.txt')).write_text(sign.stdout+sign.stderr);assert sign.returncode==0
        certs=re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)',sign.stdout);assert len(certs)==1 and certs[0].upper()==CERT
        badge=subprocess.run([str(tools/'aapt'),'dump','badging',str(apk)],env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-badging.txt')).write_text(badge.stdout+badge.stderr);assert badge.returncode==0
        version=re.search(r"versionCode='([^']*)'",badge.stdout);version_name=re.search(r"versionName='([^']*)'",badge.stdout)
        assert version and version_name
        manifest=subprocess.run([str(tools/'aapt'),'dump','xmltree',str(apk),'AndroidManifest.xml'],env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-manifest.txt')).write_text(manifest.stdout+manifest.stderr);assert manifest.returncode==0
        with zipfile.ZipFile(apk) as z:
            inventory={n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')}
            test=meta['variant']=='defaultQaAndroidTest'
            if test:
                assert meta['element']['versionCode']==0 and meta['element']['versionName']=='' and version[1]=='' and version_name[1]==''
                assert not any('android:versionCode' in line or 'android:versionName' in line for line in manifest.stdout.splitlines())
                assert "name='is.xyz.mpv.test'" in badge.stdout and inventory=={'lib/x86_64/libr1_retained_readonly.so':testso[0]['sha256']}
                assert len(z.read('lib/x86_64/libr1_retained_readonly.so'))==313152
                assert 'androidx.test.runner.AndroidJUnitRunner' in manifest.stdout
                assert any('targetPackage' in line and '="is.xyz.mpv"' in line for line in manifest.stdout.splitlines())
                reason='QA_TEST_MATCHING_CERT';accepted=True
            else:
                assert version[1].isdigit() and int(version[1])>0 and int(version[1])==meta['element']['versionCode']
                assert version_name[1] and version_name[1]==meta['element']['versionName']
                assert "name='is.xyz.mpv'" in badge.stdout and 'application-debuggable' in badge.stdout
                assert all(inventory.get(p)==h for p,h in expected.items())
                player=z.read('lib/x86_64/libplayer.so');assert b'NASPLAYER_TEST_SEAMS' in player and b'archive_host_probe_raw_input' not in player
                accepted='x86_64' in apk.name
                if accepted:assert inventory==expected
                reason='QA_X86_64_ONLY' if accepted else 'UNIVERSAL_NOT_ACCEPTED'
        artifacts.append(dict(original,metadata=meta,signer=CERT,native=inventory,accepted=accepted,reason=reason,badging=badge.stdout))
    assert len([x for x in artifacts if x['reason']=='QA_X86_64_ONLY'])==1 and len([x for x in artifacts if x['reason']=='QA_TEST_MATCHING_CERT'])==1
    for a in artifacts:
        p=Path(a['path']);assert sha(p)==a['sha256']
        if a['accepted']:shutil.copyfile(p,OUT/p.name);assert sha(OUT/p.name)==a['sha256']
    save('artifacts.json',artifacts)
    save('source-after-validation.json',verify())
    s=key.stat();assert {'path':str(key.resolve()),'bytes':s.st_size,'mtimeNs':s.st_mtime_ns}==keybefore
    assert sha(REVIEW)==EXPECTED_REVIEW
    assert sha(contract)=='4830b8b7e025e5029ccd49efcf7c7bb641df7e0e3277b17ba6a33c4465731932'
    save('result.json',{'exitCode':0,'status':'PASS_QA_X86_64_AND_TEST_ONLY','originalPostprocessExit':1,'keyUnchanged':True,'sourceWindow':'CLOSED','artifacts':artifacts,'devices':'NOT_RUN'})
    print(json.dumps({'exitCode':0,'accepted':[{'name':Path(x['path']).name,'sha256':x['sha256'],'bytes':x['bytes']} for x in artifacts if x['accepted']]}),flush=True)
    return 0
try:raise SystemExit(main())
except Exception:
    save('first-error.json',{'traceback':traceback.format_exc()});raise
