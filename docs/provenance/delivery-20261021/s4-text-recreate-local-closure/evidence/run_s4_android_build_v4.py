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

def main():
    assert OUT.is_dir() and not RUN.exists()
    save('resources-before.json',resource())
    admitted=ROOT/'tmp/data/delivery-20261021/sevenzip-split-stream'
    assert sha(admitted/'qa-dependency-admission-review-v1.json')=='4d1c4d4cf57333dc3afbb674187dfc3947712f6de30980e05e3aebf52b43222c'
    assert sha(admitted/'qa-postvalidation-contract-review-v1.json')=='4830b8b7e025e5029ccd49efcf7c7bb641df7e0e3277b17ba6a33c4465731932'
    save('prior-admission-binding.json',{'dependencyReviewSha256':sha(admitted/'qa-dependency-admission-review-v1.json'),'postContractSha256':sha(admitted/'qa-postvalidation-contract-review-v1.json'),'cache':str(CACHE)})

    binding=json.loads((OUT/'package-binding.json').read_text());rows=json.loads((OUT/'source-before.json').read_text())
    assert len(rows)==1927 and sha(OUT/'source-before.json')==binding['manifestSha256']=='15cdc4d43b7166bc73586a1bd6c1e112cdbd1605882b5bfd09a34ab71f3e1c23'
    assert sha(OUT/'source.zip')==binding['packageSha256']
    SNAP.mkdir(parents=True)
    with zipfile.ZipFile(OUT/'source.zip') as z:
        assert set(z.namelist())=={r['path'] for r in rows}
        for r in rows:
            rel=Path(r['path']);assert not rel.is_absolute() and '..' not in rel.parts
            p=SNAP/rel;p.parent.mkdir(parents=True,exist_ok=True)
            with z.open(r['path']) as src,p.open('xb') as dst:shutil.copyfileobj(src,dst)
    def verify(expected):
        for r in expected:
            p=SNAP/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256'],r['path']
        assert sha(OUT/'source.zip')==binding['packageSha256']
        return {'files':len(expected),'mirrorMatchesExpectedInputs':True,'zipMatchesOriginal':True}
    save('mirror-original-before.json',verify(rows))
    source_script=SNAP/'github/mpv-android/app/src/test/scripts/build_archive_variants.ps1'
    assert sha(source_script)=='d2196e54810cefb2bfd4944765f059f933b224f234a12070b9a7a5af9df37abc'
    original=source_script.read_text().split("    $nativeScript = @'\n",1)[1].split("\n'@",1)[0]+'\n'
    addition='''unstripped="$workdir/obj/local/x86_64/libplayer.so"
test -s "$unstripped"
test -n "$NATIVE_EVIDENCE_DIR"
test ! -e "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so"
cp -- "$unstripped" "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so"
test "$(sha256sum "$unstripped" | awk '{print $1}')" = "$(sha256sum "$NATIVE_EVIDENCE_DIR/libplayer-unstripped.so" | awk '{print $1}')"
printf 'NATIVE_UNSTRIPPED path=%s bytes=%s sha256=%s\\n' "$unstripped" "$(stat -c '%s' "$unstripped")" "$(sha256sum "$unstripped" | awk '{print $1}')"
printf 'NATIVE_PACKAGED path=%s bytes=%s sha256=%s\\n' "$native" "$(stat -c '%s' "$native")" "$(sha256sum "$native" | awk '{print $1}')"
'''
    marker='destination_parent=$(dirname "$destination")'
    assert original.count(marker)==1
    instrumented=original.replace(marker,addition+'\n'+marker)
    (OUT/'native-original.sh').write_text(original)
    (OUT/'native-observed.sh').write_text(instrumented)
    (OUT/'native-observation.diff').write_text(''.join(difflib.unified_diff(original.splitlines(True),instrumented.splitlines(True),fromfile='original',tofile='observed')))
    save('native-script-binding.json',{'sourceScriptSha256':sha(source_script),'originalBlockSha256':sha(OUT/'native-original.sh'),'observedBlockSha256':sha(OUT/'native-observed.sh'),'insertionOnly':instrumented.replace(addition+'\n','',1)==original})
    env=json.loads((JVM/'command.json').read_text())['environment']
    old_run=str(PROJECT/'tmp/data/delivery-20261021/s4-text-recreate/full-jvm-01')
    env={k:v.replace(old_run,str(RUN)) for k,v in env.items()}
    for k in ['HOME','ANDROID_USER_HOME','TMPDIR','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME']:Path(env[k]).mkdir(parents=True,exist_ok=True)
    env['MAKEFLAGS']='-j1';env['NATIVE_EVIDENCE_DIR']=str(OUT)
    process_env=os.environ.copy();process_env.update(env)
    prebuilt=[]
    for p in sorted((Path('/home/huang/build/prefix-x86_64')/'lib').glob('*.so*')):
        if p.is_file():prebuilt.append({'path':str(p),'bytes':p.stat().st_size,'sha256':sha(p)})
    assert prebuilt
    save('prebuilt-inputs.json',{'files':prebuilt,'sourceProvenance':'NOT_PROVEN'})
    destination=APP/('app/build/generated/archiveQaJniLibs/qa/x86_64/libplayer.so' if MODE=='qa' else 'app/src/main/jniLibs/x86_64/libplayer.so')
    temporary=RUN/'native-temp';temporary.mkdir()
    command=['bash','-s','--',str(APP/'app/src/main/jni'),str(destination),str(APP/'app/src/qa/jni/qa_seam.cpp'),'1' if MODE=='qa' else '0',str(temporary)]
    save('native-command.json',{'argv':command,'environment':env,'cwd':str(APP),'epoch':time.time()})
    with (OUT/'native.log').open('x') as log:r=subprocess.run(command,input=instrumented,text=True,cwd=APP,env=process_env,stdout=log,stderr=subprocess.STDOUT)
    save('native-execution-result.json',{'exitCode':r.returncode})
    for row in prebuilt:
        assert sha(Path(row['path']))==row['sha256'] and Path(row['path']).stat().st_size==row['bytes']
    save('prebuilt-after-native.json',{'unchanged':True,'files':prebuilt})
    save('mirror-after-native.json',verify(rows if MODE=='qa' or r.returncode else [dict(x,bytes=destination.stat().st_size,sha256=sha(destination)) if x['path']==LIB else x for x in rows]))
    if r.returncode:return r.returncode
    log=(OUT/'native.log').read_text();sentinels=re.findall(r'^V19_NDK_NATIVE_SHA256=([A-F0-9]{64})$',log,re.M)
    assert len(sentinels)==1 and sha(destination)==sentinels[0].lower()
    assert b'archive_host_probe_raw_input' not in destination.read_bytes()
    assert (b'NASPLAYER_TEST_SEAMS' in destination.read_bytes())==(MODE=='qa')
    newrows=[dict(x,bytes=destination.stat().st_size,sha256=sha(destination)) if MODE=='debug' and x['path']==LIB else x for x in rows]
    delta=[{'before':a,'after':b} for a,b in zip(rows,newrows) if a!=b]
    assert (MODE=='qa' and not delta) or (len(delta)==1 and delta[0]['before']['path']==LIB)
    save('build-input-manifest.json',newrows);save('build-input-delta.json',delta)
    native_identity={'packaged':{'path':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination)},'unstripped':{'path':str(OUT/'libplayer-unstripped.so'),'bytes':(OUT/'libplayer-unstripped.so').stat().st_size,'sha256':sha(OUT/'libplayer-unstripped.so')},'seam':MODE=='qa','hostProbeAbsent':True}
    save('native-identity.json',native_identity)
    cache_inputs=[]
    for directory in ['gradle-home/caches/modules-2','gradle-home/wrapper']:
        for src in sorted((CACHE/directory).rglob('*')):
            if not src.is_file():continue
            assert not src.is_symlink();h=sha(src);dst=RUN/src.relative_to(CACHE);dst.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(src,dst)
            assert sha(dst)==h==sha(src);cache_inputs.append({'path':str(src.relative_to(CACHE)),'sha256':h,'bytes':src.stat().st_size})
    save('cache-inputs.json',cache_inputs)
    before_cache=cachevector();save('cache-before.json',before_cache)
    before_key=keymeta();save('key-before.json',before_key)
    (APP/'local.properties').write_text('sdk.dir=/home/huang/android-sdk\n')
    assert not (APP/'app/build/outputs/apk').exists()
    tasks=[':app:assembleDefaultQa',':app:assembleDefaultQaAndroidTest'] if MODE=='qa' else [':app:assembleDefaultDebug']
    command=['bash','./gradlew']+tasks+['--no-daemon','--rerun-tasks','--no-build-cache','--no-configuration-cache','--max-workers=1','--info','--stacktrace','-Pandroid.injected.signing.store.file='+str(KEY),'-Pandroid.injected.signing.store.password=[PUBLIC_DEBUG_DEFAULT_REDACTED]','-Pandroid.injected.signing.key.alias=AndroidDebugKey','-Pandroid.injected.signing.key.password=[PUBLIC_DEBUG_DEFAULT_REDACTED]']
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
