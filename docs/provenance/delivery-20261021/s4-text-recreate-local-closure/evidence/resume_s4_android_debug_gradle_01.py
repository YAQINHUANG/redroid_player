"""固定源码的顺序 Android 构建及实际产物取证。"""
import hashlib,json,os,re,shutil,subprocess,sys,time,traceback,zipfile,difflib
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
ARCHIVE=ROOT/'tmp/data/delivery-20261021/s4-text-recreate'
PROJECT=Path('/home/huang/build/redroid_player-delivery-20261018-01')
MODE=sys.argv[1]
assert MODE in ['qa','debug']
NAME='android-'+MODE+'-01'
OUT=ARCHIVE/NAME
RUN=PROJECT/'tmp/data/delivery-20261021/s4-text-recreate'/NAME
SNAP=RUN/'snapshot'
APP=SNAP/'github/mpv-android'
CACHE=PROJECT/'tmp/data/delivery-20261021/sevenzip-split-stream/android-qa-01'
JVM=ARCHIVE/'full-jvm-01'
KEY=Path('/mnt/c/Users/huang/.android/debug.keystore')
CERT='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347'
LIB='github/mpv-android/app/src/main/jniLibs/x86_64/libplayer.so'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(n,v):
    with (OUT/n).open('x') as f:json.dump(v,f,ensure_ascii=False,indent=2)
def resource():
    windows_command=['/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe','-NoLogo','-NoProfile','-NonInteractive','-Command','(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory']
    windows_free_kib=int(subprocess.check_output(windows_command,text=True).strip())
    assert windows_free_kib>=4*1024**2, 'WINDOWS_RAM_LT_4GIB'
    mem=Path('/proc/meminfo').read_text()
    assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:')))>=4*1024**2
    assert shutil.disk_usage(PROJECT).free>5*1024**3
    return {'windowsFreeKiB':windows_free_kib,'windowsResourceCommand':windows_command,'meminfo':mem,'diskFree':shutil.disk_usage(PROJECT).free,'epoch':time.time()}
def keymeta():
    s=KEY.stat();return {'path':str(KEY.resolve()),'bytes':s.st_size,'mtimeNs':s.st_mtime_ns}
def cachevector():
    rows=[]
    for p in sorted((RUN/'gradle-home/caches/modules-2').rglob('*')):
        if not p.is_file():continue
        rel=str(p.relative_to(RUN));r={'path':rel,'bytes':p.stat().st_size,'sha256':sha(p)}
        if '/files-2.1/' in rel:
            r['coordinate']=':'.join(rel.split('/files-2.1/')[1].split('/')[:3]);r['sha1']=hashlib.sha1(p.read_bytes()).hexdigest()
        rows.append(r)
    return rows
def validate_instrumentation(text):
    blocks=[]
    current=None
    depth=0
    for line in text.splitlines():
        indentation=len(line)-len(line.lstrip(' '))
        if current is not None and line.strip() and indentation<=depth:
            blocks.append(current)
            current=None
        match=re.match(r'^( *)E: instrumentation\b',line)
        if match:
            assert current is None
            current=[]
            depth=len(match[1])
        elif current is not None and indentation==depth+2:
            current.append(line)
    if current is not None:blocks.append(current)
    actual=[]
    for block in blocks:
        name=[m[1] for line in block if (m:=re.match(r'^ +A: android:name(?:\([^)]*\))?="([^"]*)"',line))]
        target=[m[1] for line in block if (m:=re.match(r'^ +A: android:targetPackage(?:\([^)]*\))?="([^"]*)"',line))]
        assert len(name)==len(target)==1
        actual.append((name[0],target[0]))
    expected={('androidx.test.runner.AndroidJUnitRunner','is.xyz.mpv'),
              ('is.xyz.mpv.archive.R1RetainedReadOnlyInstrumentation','is.xyz.mpv')}
    assert len(actual)==2 and len(set(actual))==2 and set(actual)==expected
    return actual

ORIGINAL_OUT=OUT
OUT=ARCHIVE/'android-debug-resume-01'
assert MODE=='debug'

def main():
    assert not OUT.exists() and RUN.is_dir()
    OUT.mkdir()
    assert sha(ARCHIVE/'run_s4_android_build_v4.py')=='7b73df305eb6c7937e99de9f6bd8e0a0da310ac3dba9053e47bbc7cf0d511d98'
    rows=json.loads((ORIGINAL_OUT/'source-before.json').read_text())
    binding=json.loads((ORIGINAL_OUT/'package-binding.json').read_text())
    assert len(rows)==1927 and sha(ORIGINAL_OUT/'source-before.json')==binding['manifestSha256']=='15cdc4d43b7166bc73586a1bd6c1e112cdbd1605882b5bfd09a34ab71f3e1c23'
    assert sha(ORIGINAL_OUT/'source.zip')==binding['packageSha256']=='c6eaf58792ebd5426e2c5b0b61bd309d105b011cff311c99212f819bdea80d70'
    for row in rows:
        p=ROOT/row['path']
        assert p.is_file() and not p.is_symlink() and p.stat().st_size==row['bytes'] and sha(p)==row['sha256'],row['path']
    assert json.loads((ORIGINAL_OUT/'native-execution-result.json').read_text())=={'exitCode':0}
    assert not (ORIGINAL_OUT/'gradle-command.json').exists() and not (ORIGINAL_OUT/'gradle-execution-result.json').exists()
    original_error_sha=sha(ORIGINAL_OUT/'first-error.json')
    assert 'WINDOWS_RAM_LT_4GIB' in (ORIGINAL_OUT/'first-error.json').read_text()
    destination=APP/LIB.removeprefix('github/mpv-android/')
    identity=json.loads((ORIGINAL_OUT/'native-identity.json').read_text())
    assert identity['seam'] is False and identity['hostProbeAbsent'] is True
    for label in ['packaged','unstripped']:
        record=identity[label];p=Path(record['path'])
        assert p.is_file() and p.stat().st_size==record['bytes'] and sha(p)==record['sha256']
    assert identity['packaged']['sha256']=='5a68a0184bb9599f48f5ee10ac9c0d74df31fad60bcf07c55b2e9355cf7322e2'
    assert identity['unstripped']['sha256']=='5ca408cd3faed8e97a97d39fdd416c5058419d8a59d18babe7d345248ad69265'
    assert b'NASPLAYER_TEST_SEAMS' not in destination.read_bytes() and b'archive_host_probe_raw_input' not in destination.read_bytes()
    newrows=[dict(x,bytes=destination.stat().st_size,sha256=sha(destination)) if x['path']==LIB else x for x in rows]
    delta=[{'before':a,'after':b} for a,b in zip(rows,newrows) if a!=b]
    assert len(delta)==1 and delta[0]['before']['path']==LIB
    assert newrows==json.loads((ORIGINAL_OUT/'build-input-manifest.json').read_text())
    assert delta==json.loads((ORIGINAL_OUT/'build-input-delta.json').read_text())
    def verify(expected):
        for row in expected:
            p=SNAP/row['path']
            assert p.is_file() and not p.is_symlink() and p.stat().st_size==row['bytes'] and sha(p)==row['sha256'],row['path']
        assert sha(ORIGINAL_OUT/'source.zip')==binding['packageSha256']
        assert sha(ORIGINAL_OUT/'first-error.json')==original_error_sha
        return {'files':len(expected),'mirrorMatchesExpectedInputs':True,'zipMatchesOriginal':True,'originalErrorPreserved':True}
    verified=verify(newrows)
    before_cache=json.loads((ORIGINAL_OUT/'cache-before.json').read_text())
    assert cachevector()==before_cache
    before_key=json.loads((ORIGINAL_OUT/'key-before.json').read_text())
    assert keymeta()==before_key
    prebuilt=json.loads((ORIGINAL_OUT/'prebuilt-inputs.json').read_text())['files']
    for row in prebuilt:
        p=Path(row['path']);assert p.stat().st_size==row['bytes'] and sha(p)==row['sha256']
    env=json.loads((ORIGINAL_OUT/'native-command.json').read_text())['environment']
    env['NATIVE_EVIDENCE_DIR']=str(OUT)
    process_env=os.environ.copy();process_env.update(env)
    assert (APP/'local.properties').read_text()=='sdk.dir=/home/huang/android-sdk\n'
    assert not (APP/'app/build/outputs/apk').exists()
    save('resume-preflight.json',{'sourceFiles':len(rows),'sourceUnchanged':True,'derivedMirror':verified,'cacheUnchanged':True,'keyUnchanged':True,'prebuiltUnchanged':True,'native':identity,'originalErrorSha256':original_error_sha,'ndkRerun':False,'cacheRecopied':False,'offline':True})
    tasks=[':app:assembleDefaultQa',':app:assembleDefaultQaAndroidTest'] if MODE=='qa' else [':app:assembleDefaultDebug']
    command=['bash','./gradlew']+tasks+['--offline','--no-daemon','--rerun-tasks','--no-build-cache','--no-configuration-cache','--max-workers=1','--info','--stacktrace','-Pandroid.injected.signing.store.file='+str(KEY),'-Pandroid.injected.signing.store.password=[PUBLIC_DEBUG_DEFAULT_REDACTED]','-Pandroid.injected.signing.key.alias=AndroidDebugKey','-Pandroid.injected.signing.key.password=[PUBLIC_DEBUG_DEFAULT_REDACTED]']
    save('resources-before-gradle.json',resource());save('build-input-before-gradle.json',verify(newrows))
    save('gradle-command.json',{'argv':command,'environment':env,'cwd':str(APP),'epoch':time.time()})
    with (OUT/'gradle.log').open('x') as log:r=subprocess.run(command,cwd=APP,env=process_env,stdout=log,stderr=subprocess.STDOUT)
    save('gradle-execution-result.json',{'exitCode':r.returncode})
    save('key-after.json',keymeta());assert keymeta()==before_key
    save('build-input-after-gradle.json',verify(newrows))
    after_cache=cachevector();save('cache-after.json',after_cache)
    old={x['path']:x for x in before_cache};new={x['path']:x for x in after_cache}
    added=[x for p,x in new.items() if p not in old];changed=[{'before':old[p],'after':x} for p,x in new.items() if p in old and old[p]!=x]
    new_coordinates=sorted({x['coordinate'] for x in after_cache if 'coordinate'in x}-{x['coordinate'] for x in before_cache if 'coordinate'in x})
    save('dependency-delta.json',{'added':added,'changed':changed,'removed':[x for p,x in old.items() if p not in new],'newCoordinates':new_coordinates,'sourceLines':[x for x in (OUT/'gradle.log').read_text().splitlines() if 'Downloading ' in x or 'Cached resource ' in x]})
    if r.returncode:return r.returncode
    assert not new_coordinates and not any('/files-2.1/' in x['after']['path'] for x in changed)
    jars=[x for x in after_cache if x.get('coordinate')=='com.google.guava:listenablefuture:1.0' and x['path'].endswith('.jar')]
    assert len(jars)==1 and jars[0]['bytes']==3149 and jars[0]['sha256']=='e4ad7607e5c0477c6f890ef26a49cb8d1bb4dffb650bab4502afee64644e3069'
    tools=Path('/home/huang/android-sdk/build-tools/36.0.0');artifacts=[]
    native=[x for x in newrows if x['path'].startswith('github/mpv-android/app/src/main/jniLibs/x86_64/') and x['path'].endswith('.so')];assert len(native)==17
    test_native=[x for x in rows if x['path'].startswith('github/mpv-android/app/src/androidTest/jniLibs/') and x['path'].endswith('.so')]
    assert len(test_native)==1 and test_native[0]['path'].endswith('/x86_64/libr1_retained_readonly.so')
    assert test_native[0]['bytes']==313152 and test_native[0]['sha256']=='d69fbcea7c123771fd5a5bc55e03f7e346eb64d9a67bb8332eb65a7c3d389448'
    save('test-native-source-binding.json',{'files':test_native,'classification':'PREBUILT_NOT_REBUILT_THIS_SCOPE'})
    expected_so={'lib/x86_64/'+Path(x['path']).name:(sha(destination) if Path(x['path']).name=='libplayer.so' else x['sha256']) for x in native}
    metadata={}
    for mp in (APP/'app/build/outputs/apk').rglob('output-metadata.json'):
        value=json.loads(mp.read_text())
        for element in value['elements']:metadata[str(mp.parent/element['outputFile'])]={'variant':value['variantName'],'element':element}
    for apk in sorted((APP/'app/build/outputs/apk').rglob('*.apk')):
        sign=subprocess.run([str(tools/'apksigner'),'verify','--verbose','--print-certs',str(apk)],env=process_env,capture_output=True,text=True)
        (OUT/(apk.stem+'-signer.txt')).write_text(sign.stdout+sign.stderr);assert sign.returncode==0
        certs=re.findall(r'Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)',sign.stdout);assert len(certs)==1 and certs[0].upper()==CERT
        badge=subprocess.run([str(tools/'aapt'),'dump','badging',str(apk)],env=process_env,capture_output=True,text=True)
        (OUT/(apk.stem+'-badging.txt')).write_text(badge.stdout+badge.stderr);assert badge.returncode==0
        test_apk='androidTest' in str(apk)
        meta=metadata[str(apk)]
        version=re.search(r"versionCode='([^']*)'",badge.stdout)
        version_name=re.search(r"versionName='([^']*)'",badge.stdout)
        assert version and version_name
        if not test_apk:
            assert version[1].isdigit() and int(version[1])>0 and int(version[1])==meta['element']['versionCode']
            assert version_name[1] and version_name[1]==meta['element']['versionName']
            assert meta['variant']==('defaultQa' if MODE=='qa' else 'defaultDebug')
        with zipfile.ZipFile(apk) as z:
            inventory={n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')}
            if test_apk:
                assert "name='is.xyz.mpv.test'" in badge.stdout and inventory=={'lib/x86_64/libr1_retained_readonly.so':'d69fbcea7c123771fd5a5bc55e03f7e346eb64d9a67bb8332eb65a7c3d389448'}
                assert len(z.read('lib/x86_64/libr1_retained_readonly.so'))==313152
                assert meta['element']['versionCode']==0 and meta['element']['versionName']=='' and version[1]=='' and version_name[1]==''
                xml=subprocess.run([str(tools/'aapt'),'dump','xmltree',str(apk),'AndroidManifest.xml'],env=process_env,capture_output=True,text=True)
                (OUT/(apk.stem+'-manifest.txt')).write_text(xml.stdout+xml.stderr)
                assert xml.returncode==0
                instrumentation=validate_instrumentation(xml.stdout)
                (OUT/(apk.stem+'-instrumentation.json')).write_text(json.dumps(instrumentation,indent=2))
                assert 'android:versionCode' not in xml.stdout and 'android:versionName' not in xml.stdout
                accepted=True
            elif 'x86_64' in apk.name:
                assert inventory==expected_so and 'application-debuggable' in badge.stdout
                assert "name='is.xyz.mpv'" in badge.stdout
                assert (b'NASPLAYER_TEST_SEAMS' in z.read('lib/x86_64/libplayer.so'))==(MODE=='qa')
                accepted=True
            else:accepted=False
        record={'path':str(apk),'sha256':sha(apk),'bytes':apk.stat().st_size,'signer':certs[0].upper(),'metadata':meta,'badgingVersionCode':version[1],'badgingVersionName':version_name[1],'native':inventory,'accepted':accepted,'reason':'ANDROID_TEST' if test_apk else ('X86_64_ONLY' if accepted else 'UNIVERSAL_NOT_ACCEPTED'),'badging':badge.stdout}
        artifacts.append(record)
        if accepted:shutil.copyfile(apk,OUT/apk.name);assert sha(OUT/apk.name)==record['sha256']
    save('artifacts.json',artifacts)
    assert len([x for x in artifacts if x['reason']=='X86_64_ONLY'])==1
    assert MODE!='qa' or len([x for x in artifacts if x['reason']=='ANDROID_TEST'])==1
    for p in sorted((APP/'app/build/outputs/apk').rglob('output-metadata.json')):shutil.copyfile(p,OUT/(('androidTest-' if 'androidTest' in str(p) else 'app-')+p.parent.name+'-output-metadata.json'))
    save('result.json',{'exitCode':0,'mode':MODE,'nativeFresh':True,'originalSourceManifestPreserved':MODE=='qa','authorizedGeneratedDelta':delta,'zipUnchanged':True,'buildInputsUnchangedAfterGradle':True,'artifacts':artifacts,'devices':'NOT_RUN','releaseCandidate':'NOT_CREATED'})
    print(json.dumps({'status':'PASS_PENDING_REVIEW','mode':MODE,'artifacts':[{k:x[k] for k in ['path','sha256','bytes','accepted','reason']} for x in artifacts]}),flush=True)
    return 0
try:raise SystemExit(main())
except Exception:
    save('first-error.json',{'traceback':traceback.format_exc()});raise
