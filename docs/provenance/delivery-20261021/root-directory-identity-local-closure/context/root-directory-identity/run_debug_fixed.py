"""固定Root源码的单次Debug构建及产物身份检查，不重编Native。"""
import hashlib,json,os,re,shutil,subprocess,time,traceback,zipfile
from pathlib import Path
ARCHIVE=Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/root-directory-identity')
BASE=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/root-directory-identity/related-02')
ORIGIN=ARCHIVE/'related-02'
OUT=ARCHIVE/'debug-01'
APP=BASE/'snapshot/github/mpv-android'
KEY=Path('/mnt/c/Users/huang/.android/debug.keystore')
EXPECTED='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
def sha(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024),b''): h.update(b)
    return h.hexdigest()
def save(n,v):
    with (OUT/n).open('x',encoding='utf8') as f: json.dump(v,f,ensure_ascii=False,indent=2)
def meta():
    s=KEY.stat();return {'resolvedPath':str(KEY.resolve()),'bytes':s.st_size,'mtimeNs':s.st_mtime_ns}
def main():
    OUT.mkdir(exist_ok=False)
    rows=json.loads((ORIGIN/'source-before.json').read_text())
    binding=json.loads((ORIGIN/'package-binding.json').read_text())
    assert sha(ORIGIN/'source-before.json')==binding['manifestSha256']=='53407e8345cfb68eb6a9e5016463ef038e29d685ed42a930f63ae871fb76d944'
    assert sha(ORIGIN/'source.zip')==binding['packageSha256']
    for name in ['source-before.json','package-binding.json']:shutil.copyfile(ORIGIN/name,OUT/name)
    def verify():
        for row in rows:
            p=BASE/'snapshot'/row['path']
            assert p.is_file() and not p.is_symlink() and p.stat().st_size==row['bytes'] and sha(p)==row['sha256'],row['path']
        actual={str(p.relative_to(BASE/'snapshot')) for p in (APP/'app/src').rglob('*') if p.is_file()}
        assert actual=={r['path'] for r in rows if r['path'].startswith('github/mpv-android/app/src/')}
        assert sha(ORIGIN/'source.zip')==binding['packageSha256']
        return {'files':len(rows),'allMatch':True,'packageMatch':True}
    save('source-before-validation.json',verify())
    mem=Path('/proc/meminfo').read_text()
    assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:')))>=4*1024**2
    assert shutil.disk_usage(BASE).free>5*1024**3
    save('resources-before.json',{'linuxMeminfo':mem,'diskFree':shutil.disk_usage(BASE).free})
    before=meta();assert before['bytes']==2602
    save('key-metadata-before.json',before)
    apks=APP/'app/build/outputs/apk/default/debug'
    assert not apks.exists(),'fresh Debug outputs required'
    env=json.loads((ORIGIN/'command.json').read_text())['environment']
    process_env=os.environ.copy();process_env.update(env)
    command=['bash','./gradlew',':app:assembleDefaultDebug','--offline','--no-daemon','--rerun-tasks','--no-build-cache','--no-configuration-cache','--max-workers=1','--info','--stacktrace','-Pandroid.injected.signing.store.file='+str(KEY),'-Pandroid.injected.signing.store.password=android','-Pandroid.injected.signing.key.alias=AndroidDebugKey','-Pandroid.injected.signing.key.password=android']
    save('command.json',{'argv':command,'cwd':str(APP),'environment':env,'runnerSha256':sha(Path(__file__)),'startedEpoch':time.time(),'sourceManifestSha256':binding['manifestSha256']})
    with (OUT/'gradle.log').open('x') as log: result=subprocess.run(command,cwd=APP,env=process_env,stdout=log,stderr=subprocess.STDOUT)
    save('execution-result.json',{'exitCode':result.returncode,'endedEpoch':time.time(),'nativeRecompiled':False})
    after=meta();save('key-metadata-after.json',after);assert before==after,'key metadata drift'
    save('source-after-validation.json',verify())
    if result.returncode:return result.returncode
    native=[r for r in rows if r['path'].startswith('github/mpv-android/app/src/main/jniLibs/') and r['path'].endswith('.so')]
    assert len(native)==17
    assert {r['path'].split('/jniLibs/')[1].split('/')[0] for r in native}=={'x86_64'}
    outputs=sorted(apks.glob('*.apk'));assert outputs
    artifacts=[]
    tools=Path('/home/huang/android-sdk/build-tools/36.0.0')
    for apk in outputs:
        sign=subprocess.run([str(tools/'apksigner'),'verify','--verbose','--print-certs',str(apk)],env=process_env,capture_output=True,text=True)
        (OUT/(apk.stem+'-signer.txt')).write_text(sign.stdout+sign.stderr)
        assert sign.returncode==0
        certs=re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)',sign.stdout)
        assert len(certs)==1 and certs[0].upper()==EXPECTED
        badging=subprocess.run([str(tools/'aapt'),'dump','badging',str(apk)],env=process_env,capture_output=True,text=True)
        (OUT/(apk.stem+'-badging.txt')).write_text(badging.stdout+badging.stderr)
        assert badging.returncode==0 and 'application-debuggable' in badging.stdout
        checked=[]
        with zipfile.ZipFile(apk) as z:
            so={n for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')}
            expected={'lib/'+r['path'].split('/jniLibs/')[1] for r in native}
            assert so==expected
            for r in native:
                rel='lib/'+r['path'].split('/jniLibs/')[1]
                digest=hashlib.sha256(z.read(rel)).hexdigest();assert digest==r['sha256'],rel
                checked.append({'apkPath':rel,'sourcePath':r['path'],'sourceMirrorApkSha256':digest})
        dst=OUT/apk.name;shutil.copyfile(apk,dst);assert sha(dst)==sha(apk)
        artifacts.append({'name':apk.name,'sourceApk':str(apk),'sha256':sha(apk),'bytes':apk.stat().st_size,'signerCertificateSha256':EXPECTED,'badgingPackage':next(x for x in badging.stdout.splitlines() if x.startswith('package:')),'abis':['x86_64'],'debuggable':True,'nativeLibraries':checked})
    if (apks/'output-metadata.json').exists():shutil.copyfile(apks/'output-metadata.json',OUT/'output-metadata.json')
    log=(OUT/'gradle.log').read_text()
    tasks=[line for line in log.splitlines() if line.startswith('> Task ')]
    assert any(':app:assembleDefaultDebug' in x for x in tasks)
    assert not any(re.search(r':(externalNativeBuild|configureCMake|buildCMake|ndkBuild)',x,re.I) for x in tasks)
    save('artifact-binding.json',{'status':'PASS_DEBUG_ONLY_PENDING_WINDOWS_POST_HASH','artifacts':artifacts,'sourceManifestSha256':binding['manifestSha256'],'sourcePackageSha256':binding['packageSha256'],'nativeRecompiled':False,'keyMetadataUnchanged':True,'tasks':tasks,'candidate':'NOT_CREATED','release':'NOT_BUILT'})
    print(json.dumps({'exitCode':0,'apks':len(artifacts),'nativeLibrariesPerApk':17,'status':'PASS_DEBUG_ONLY_PENDING_WINDOWS_POST_HASH'}),flush=True)
    return 0
try:raise SystemExit(main())
except Exception:
    if OUT.exists():save('first-error.json',{'traceback':traceback.format_exc()})
    raise