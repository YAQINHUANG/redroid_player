"""Stage A单次固定输入Host执行，失败保留现场与原退出。"""
import hashlib,json,os,re,shutil,subprocess,time,traceback,zipfile,sys
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
NAME=sys.argv[1]
FILTER=sys.argv[2]
CORE_ONLY=len(sys.argv)>3 and sys.argv[3]=='--core-only'
assert FILTER in ['archive_qa_seam','archive_recovery_marker','archive_volume_transaction','archive_compress','all']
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