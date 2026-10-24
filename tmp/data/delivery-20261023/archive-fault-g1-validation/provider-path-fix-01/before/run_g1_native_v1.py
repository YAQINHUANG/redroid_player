"""Stage A单次固定输入Host执行，失败保留现场与原退出。"""
import hashlib,json,os,re,shutil,subprocess,time,traceback,zipfile,sys
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
NAME=sys.argv[1]
FILTER=sys.argv[2]
CORE_ONLY=len(sys.argv)>3 and sys.argv[3]=='--core-only'
assert FILTER in ['archive_qa_seam','archive_recovery_marker','archive_volume_transaction','archive_compress','all','prepare-build']
OUT=ROOT/'tmp/data/delivery-20261023/archive-fault-g1-validation'/NAME
RUN=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261023/archive-fault-g1-validation')/NAME
SNAP=RUN/'snapshot'
IDS=[]
def sha(p):
    h=hashlib.sha256()
    with p.open('rb') as f:
        for b in iter(lambda:f.read(1024*1024),b''):h.update(b)
    return h.hexdigest()
def save(n,v):
    with (OUT/n).open('x') as f:json.dump(v,f,ensure_ascii=False,indent=2)
def main():
    assert not RUN.exists()
    assert subprocess.check_output(['findmnt','-n','-o','FSTYPE','-T',str(RUN.parent.parent)],text=True).strip()=='ext4'
    assert shutil.disk_usage(RUN.parent.parent).free>5*1024**3
    mem=Path('/proc/meminfo').read_text()
    assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:')))>=4*1024**2
    windows_command=['/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe','-NoProfile','-NonInteractive','-Command']
    windows_free=int(subprocess.check_output(windows_command+['(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory'],text=True).strip())
    disk_free=int(subprocess.check_output(windows_command+['(Get-Volume -DriveLetter D).SizeRemaining'],text=True).strip())
    heavy=[]
    for proc in Path('/proc').iterdir():
        if proc.name.isdigit() and (proc/'comm').exists():
            try:
                comm=(proc/'comm').read_text().strip()
                if comm in ['java','javac','cc1plus','smbd','ndk-build']:heavy.append({'pid':proc.name,'comm':comm})
            except FileNotFoundError:pass
    save('resources-before.json',{'windowsFreeKiB':windows_free,'hostDFreeBytes':disk_free,'heavy':heavy,'meminfo':mem,'diskFree':shutil.disk_usage(RUN.parent.parent).free})
    assert windows_free>=4194304 and disk_free>=10*1024**3 and not heavy
    rows=json.loads((OUT/'source-before.json').read_text());binding=json.loads((OUT/'package-binding.json').read_text())
    assert sha(OUT/'source-before.json')==binding['manifestSha256'] and sha(OUT/'source.zip')==binding['packageSha256']
    SNAP.mkdir(parents=True)
    with zipfile.ZipFile(OUT/'source.zip') as z:
        assert set(z.namelist())=={r['path'] for r in rows}
        for r in rows:
            rel=Path(r['path']);assert not rel.is_absolute() and '..' not in rel.parts
            p=SNAP/rel;p.parent.mkdir(parents=True,exist_ok=True)
            with z.open(r['path']) as src,p.open('xb') as dst:shutil.copyfileobj(src,dst)
    def verify():
        for r in rows:
            p=SNAP/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256']
        assert sha(OUT/'source.zip')==binding['packageSha256']
        return {'files':len(rows),'mirrorMatch':True,'packageMatch':True}
    save('mirror-before-validation.json',verify())
    if FILTER=='prepare-build':
        stages={'build-qa-01':'QaSeam','build-candidate-01':'Candidate','build-release-01':'ReleaseCheck'}
        assert NAME in stages and not CORE_ONLY
        old=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261018/recovery-startup/jvm-linux-ext4-map-01')
        cache_rows=[]
        for directory in ['gradle-home/caches/modules-2','gradle-home/wrapper','robolectric-jars']:
            for src in sorted(p for p in (old/directory).rglob('*') if p.is_file()):
                assert not src.is_symlink()
                digest=sha(src); dst=RUN/src.relative_to(old);dst.parent.mkdir(parents=True,exist_ok=True)
                with src.open('rb') as stream,dst.open('xb') as output:shutil.copyfileobj(stream,output)
                assert sha(dst)==digest==sha(src)
                cache_rows.append({'path':str(src.relative_to(old)),'sha256':digest,'bytes':src.stat().st_size})
        save('cache-inputs.json',cache_rows)
        environment={k:v.replace(str(old),str(RUN)) for k,v in json.loads((old/'runtime-env.json').read_text()).items()}
        for key in ['HOME','ANDROID_USER_HOME','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME','TMPDIR']:
            Path(environment[key]).mkdir(exist_ok=True)
        golden=Path('/mnt/c/Users/huang/.android/debug.keystore')
        assert golden.is_file() and not golden.is_symlink(), '缺既有 debug key，禁止生成替代身份'
        golden_hash=sha(golden)
        keytool=Path(environment['JAVA_HOME'])/'bin/keytool'
        # 默认调试密码只传子进程私有环境，不进入 argv、命令或输出归档。
        def certificate(path):
            private_env=os.environ.copy();private_env['G1_DEBUG_KEY_PASSWORD']='android'
            result=subprocess.run([str(keytool),'-list','-v','-keystore',str(path),'-storepass:env','G1_DEBUG_KEY_PASSWORD','-alias','androiddebugkey'],capture_output=True,text=True,env=private_env)
            assert result.returncode==0, '既有 debug key 证书读取失败'
            matches=re.findall(r'SHA256:\s*([0-9A-Fa-f:]{95})',result.stdout)
            assert len(matches)==1
            return matches[0].replace(':','').upper()
        cert=certificate(golden)
        assert cert=='09105C54ED0BB5ED979C5AC18BD3BE5CF5506C7C18FE2813527FDC87CFE41347', '既有 debug key 证书不符'
        key_copies=[]
        if stages[NAME]!='ReleaseCheck':
            for dst in sorted({Path(environment['ANDROID_USER_HOME'])/'debug.keystore',Path(environment['HOME'])/'.android/debug.keystore'}):
                dst.parent.mkdir(parents=True,exist_ok=True)
                with golden.open('rb') as source,dst.open('xb') as output:shutil.copyfileobj(source,output)
                dst.chmod(0o600)
                assert sha(dst)==golden_hash and certificate(dst)==cert
                key_copies.append({'path':str(dst),'sha256':golden_hash})
        assert sha(golden)==golden_hash
        (SNAP/'github/mpv-android/local.properties').write_text('sdk.dir=/home/huang/android-sdk\n')
        save('build-environment.json',{'mode':stages[NAME],'stage':NAME,'environment':environment,'snapshot':str(SNAP),'sourceManifestSha256':binding['manifestSha256'],'packageSha256':binding['packageSha256'],'goldenSigning':{'source':str(golden),'sha256':golden_hash,'certificateSha256':cert,'copies':key_copies}})
        save('preparation-result.json',{'status':'PREPARED_ONLY_NOT_TEST_PASS','mode':stages[NAME],'sourceFiles':len(rows),'cacheInputs':len(cache_rows),'build':'NOT_RUN'})
        return 0
    env=os.environ.copy()
    if CORE_ONLY:env['NASPLAYER_G1_CORE_ONLY']='1'
    for key,name in [('HOME','home'),('TMPDIR','temp'),('TMP','temp'),('TEMP','temp'),('XDG_CACHE_HOME','xdg-cache'),('XDG_CONFIG_HOME','xdg-config'),('XDG_DATA_HOME','xdg-data')]:
        p=RUN/name;p.mkdir(exist_ok=True);env[key]=str(p)
    command=['bash',str(SNAP/'github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh')]+([] if FILTER=='all' else ['--filter',FILTER])
    save('command.json',{'argv':command,'cwd':str(SNAP),'environment':{k:env[k] for k in ['HOME','TMPDIR','TMP','TEMP','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME']},'coreOnly':CORE_ONLY,'startedEpoch':time.time(),'runnerSha256':sha(Path(__file__)),'sourceManifestSha256':binding['manifestSha256']})
    with (OUT/'host.log').open('x') as log:result=subprocess.run(command,cwd=SNAP,env=env,stdout=log,stderr=subprocess.STDOUT)
    save('execution-result.json',{'exitCode':result.returncode,'endedEpoch':time.time()})
    save('mirror-after-validation.json',verify())
    text=(OUT/'host.log').read_text()
    g1_cases=[{'id':name,'status':'PASS'} for name in re.findall(r'^G1_CASE ([A-Za-z0-9_]+) PASS$',text,re.M)]
    save('g1-case-ledger.json',g1_cases)
    host_targets=re.findall(r'^HOST_PASS ([A-Za-z0-9_]+)$',text,re.M)
    save('host-target-ledger.json',host_targets)
    cases=g1_cases if FILTER in ['archive_qa_seam','all'] else []
    for case in IDS:
        terminal=re.findall(r'EXTRACTION_(?:CASE|SUPPLEMENT) id='+re.escape(case)+r' status=(PASS|FAIL|FAIL_UNTERMINATED|NOT_RUN)\b',text)
        assert len(terminal)<=1,(case,terminal)
        cases.append({'id':case,'started':bool(re.search(r'EXTRACTION_CASE id='+re.escape(case)+r' status=START',text)),'status':terminal[0] if terminal else 'NOT_RUN'})
    save('case-ledger.json',cases)
    locations=re.findall(r'HOST_(?:WORK |EVIDENCE work=)(\S+)',text)
    preserved=[]
    for loc in sorted(set(locations)):
        p=Path(loc);assert p.resolve().is_relative_to(RUN.resolve())
        if p.exists():
            preserved.append(str(p))
            if (p/'temp').exists():shutil.copytree(p/'temp',OUT/'fixtures')
            if (p/'archive_inspect.log').exists():shutil.copyfile(p/'archive_inspect.log',OUT/'archive_inspect.log')
    fixtures=[{'path':str(p.relative_to(OUT)),'bytes':p.stat().st_size,'sha256':sha(p)} for p in (OUT/'fixtures').rglob('*') if p.is_file()] if (OUT/'fixtures').exists() else []
    save('fixture-manifest.json',fixtures)
    save('result.json',{'exitCode':result.returncode,'cases':cases,'preservedExt4Work':preserved,'sourceMirrorZipUnchanged':True,'windowsSourceValidation':'PENDING_POST_HASH','status':'PASS_PENDING_REVIEW' if result.returncode==0 and all(x['status']=='PASS' for x in cases) else 'FAILED_STOPPED','devices':'NOT_RUN','productionChanged':False})
    print(json.dumps({'exitCode':result.returncode,'cases':cases,'preservedWork':preserved}),flush=True)
    return result.returncode
try:raise SystemExit(main())
except Exception:
    save('first-error.json',{'traceback':traceback.format_exc()});raise
