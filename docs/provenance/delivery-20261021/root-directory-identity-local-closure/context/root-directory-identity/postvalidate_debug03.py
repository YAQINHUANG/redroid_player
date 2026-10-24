"""只读验证debug03已有输出；只接纳既定x86_64分包，不调用Gradle。"""
import hashlib,json,os,re,shutil,subprocess,time,traceback,zipfile
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
ARCHIVE=ROOT/'tmp/data/delivery-20261021/root-directory-identity'
RUN=ARCHIVE/'debug-03'
OUT=RUN/'post-validation-01'
BASE=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/root-directory-identity/related-02')
SNAP=BASE/'snapshot'
KEY=Path('/mnt/c/Users/huang/.android/debug.keystore')
EXPECTED='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
def sha(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
    return h.hexdigest()
def save(n,data):
    with (OUT/n).open('x') as f:json.dump(data,f,ensure_ascii=False,indent=2)
def keymeta():
    s=KEY.stat();return {'resolvedPath':str(KEY.resolve()),'bytes':s.st_size,'mtimeNs':s.st_mtime_ns}
def main():
    OUT.mkdir(exist_ok=False)
    rows=json.loads((RUN/'source-before.json').read_text())
    binding=json.loads((RUN/'package-binding.json').read_text())
    assert sha(RUN/'source-before.json')==binding['manifestSha256']=='53407e8345cfb68eb6a9e5016463ef038e29d685ed42a930f63ae871fb76d944'
    origin=ARCHIVE/'related-02'
    assert sha(origin/'source.zip')==binding['packageSha256']
    for n in ['source-before.json','package-binding.json']:shutil.copyfile(RUN/n,OUT/n)
    def verify():
        for r in rows:
            for base in [ROOT,SNAP]:
                p=base/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256'],r['path']
        assert sha(origin/'source.zip')==binding['packageSha256']
        return {'files':len(rows),'windowsMatch':True,'mirrorMatch':True,'packageMatch':True}
    save('source-before-validation.json',verify())
    before=keymeta();assert before==json.loads((RUN/'key-metadata-before.json').read_text())
    save('key-metadata-before.json',before)
    command=json.loads((RUN/'command.json').read_text())
    env=os.environ.copy();env.update(command['environment'])
    assert '--offline' not in command['argv'] and len([x for x in command['argv'] if x.startswith('-Pandroid.injected.signing.')])==4
    assert json.loads((RUN/'execution-result.json').read_text())['exitCode']==0
    delta=json.loads((RUN/'dependency-resolution-delta.json').read_text())
    assert not delta['newCoordinates'] and not delta['removed'] and len(delta['added'])==1
    assert not any('/files-2.1/' in r['after']['path'] for r in delta['changed'])
    jar=json.loads((RUN/'required-artifact-identity.json').read_text());assert jar['match'] and sha(Path(jar['path']))==jar['sha256']
    assert jar['bytes']==3149 and jar['sha1']=='c949a840a6acbc5268d088e47b04177bf90b3cad' and jar['sha256']=='e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069'
    source_native=[r for r in rows if r['path'].startswith('github/mpv-android/app/src/main/jniLibs/') and r['path'].endswith('.so')]
    assert len(source_native)==17
    apkdir=SNAP/'github/mpv-android/app/build/outputs/apk/default/debug'
    outputs=sorted(apkdir.glob('*.apk'));assert {p.name for p in outputs}=={'app-default-universal-debug.apk','app-default-x86_64-debug.apk'}
    before_apks={p.name:{'sha256':sha(p),'bytes':p.stat().st_size} for p in outputs}
    save('apk-before.json',before_apks)
    tools=Path('/home/huang/android-sdk/build-tools/36.0.0')
    artifacts=[]
    for apk in outputs:
        sign=subprocess.run([str(tools/'apksigner'),'verify','--verbose','--print-certs',str(apk)],env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-signer.txt')).write_text(sign.stdout+sign.stderr)
        assert sign.returncode==0
        certs=re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)',sign.stdout)
        assert len(certs)==1 and certs[0].upper()==EXPECTED
        badge=subprocess.run([str(tools/'aapt'),'dump','badging',str(apk)],env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-badging.txt')).write_text(badge.stdout+badge.stderr)
        assert badge.returncode==0 and 'application-debuggable' in badge.stdout
        package=next(x for x in badge.stdout.splitlines() if x.startswith('package:'))
        native_code=next(x for x in badge.stdout.splitlines() if x.startswith('native-code:'))
        checked=[]
        with zipfile.ZipFile(apk) as z:
            actual={n for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')}
            expected={'lib/'+r['path'].split('/jniLibs/')[1] for r in source_native}
            if 'x86_64' in apk.name:
                assert actual==expected
                for r in source_native:
                    rel='lib/'+r['path'].split('/jniLibs/')[1];digest=hashlib.sha256(z.read(rel)).hexdigest()
                    assert digest==r['sha256'],rel
                    checked.append({'apkPath':rel,'sourcePath':r['path'],'bytes':r['bytes'],'sourceMirrorApkSha256':digest})
                assert "native-code: 'x86_64'"==native_code
                accepted='PASS_DEBUG_X86_64_ONLY'
            else:
                extra=sorted(actual-expected)
                assert extra==['lib/arm64-v8a/libdatastore_shared_counter.so','lib/armeabi-v7a/libdatastore_shared_counter.so','lib/x86/libdatastore_shared_counter.so']
                accepted='UNIVERSAL_NOT_ACCEPTED'
        artifacts.append({'name':apk.name,'sourceApk':str(apk),'sha256':sha(apk),'bytes':apk.stat().st_size,'signerCertificateSha256':EXPECTED,'package':package,'nativeCode':native_code,'debuggable':True,'status':accepted,'nativeSet':sorted(actual),'verifiedSourceNative':checked})
    after_apks={p.name:{'sha256':sha(p),'bytes':p.stat().st_size} for p in outputs};assert before_apks==after_apks
    save('apk-after.json',after_apks)
    after=keymeta();assert before==after;save('key-metadata-after.json',after)
    save('source-after-validation.json',verify())
    accepted=next(a for a in artifacts if a['status']=='PASS_DEBUG_X86_64_ONLY')
    src=Path(accepted['sourceApk']);dst=OUT/src.name;shutil.copyfile(src,dst);assert sha(dst)==accepted['sha256']
    shutil.copyfile(apkdir/'output-metadata.json',OUT/'output-metadata.json')
    save('artifact-binding.json',{'status':'PASS_DEBUG_X86_64_ONLY_PENDING_ROOT_REVIEW','selectedArtifact':str(dst),'selectionBasis':'Frozen runnable ABI x86_64; universal extra ABI output remains unaccepted; no rebuild, package alteration or test omission','artifacts':artifacts,'sourceManifestSha256':binding['manifestSha256'],'sourcePackageSha256':binding['packageSha256'],'dependencyDeltaSha256':sha(RUN/'dependency-resolution-delta.json'),'keyMetadataUnchanged':True,'apkBeforeAfterUnchanged':True,'nativeRecompiled':False,'gradleCalledByPostprocessor':False,'candidate':'NOT_CREATED','release':'NOT_BUILT','device':'NOT_RUN','epoch':time.time()})
    print(json.dumps({'status':'PASS_DEBUG_X86_64_ONLY','artifact':str(dst),'sha256':accepted['sha256'],'bytes':accepted['bytes'],'package':accepted['package'],'nativeLibraries':17}),flush=True)
try:main()
except Exception:
    if OUT.exists():save('first-error.json',{'traceback':traceback.format_exc()})
    raise