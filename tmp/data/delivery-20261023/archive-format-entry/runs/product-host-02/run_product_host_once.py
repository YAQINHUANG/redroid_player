"""复用G1的固定zip镜像、清单核验和单次子进程方式；仅本product-host-02。"""
import hashlib,json,os,shutil,subprocess,time,traceback,zipfile
from pathlib import Path
SOURCE=Path('/mnt/e/Qin/ai/redroid_player')
OUT=SOURCE/'tmp/data/delivery-20261023/archive-format-entry/runs/product-host-02'
BUILD=Path('/home/huang/build/redroid_player-delivery-20261018-01')
RUN=BUILD/'tmp/data/delivery-20261023/archive-format-entry/runs/product-host-02'
SNAP=RUN/'snapshot'
def save(name,value):
    with (OUT/name).open('x',encoding='utf-8') as f:json.dump(value,f,ensure_ascii=False,indent=2)
def sha(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for b in iter(lambda:f.read(1048576),b''):h.update(b)
    return h.hexdigest()
def verify(rows,base):
    for r in rows:
        p=base/r['path'];assert p.is_file() and not p.is_symlink(),p
        assert p.stat().st_size==r['bytes'] and sha(p)==r['sha256'],p
    return {'status':'PASS_FIXED_HOST_SOURCE_AND_INPUT_LOCK','files':len(rows),'base':str(base)}
rows=[];process=None;stage='resource'
try:
    ps='/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe'
    win=int(subprocess.check_output([ps,'-NoProfile','-NonInteractive','-Command','(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory'],text=True).strip())
    d=int(subprocess.check_output([ps,'-NoProfile','-NonInteractive','-Command','(Get-Volume -DriveLetter D).SizeRemaining'],text=True).strip())
    mem=int(next(x.split()[1] for x in Path('/proc/meminfo').read_text().splitlines() if x.startswith('MemAvailable:')))
    heavy=[]
    for p in Path('/proc').iterdir():
        if p.name.isdigit():
            try:
                if (p/'comm').read_text().strip() in ['java','javac','cc1','cc1plus','ndk-build','smbd']:
                    heavy.append({'pid':int(p.name),'cmdline':(p/'cmdline').read_bytes().replace(b'\0',b' ').decode(errors='replace')})
            except FileNotFoundError:pass
    resource={'windowsAvailableKiB':win,'wslAvailableKiB':mem,'hostDFreeBytes':d,'guestFreeBytes':shutil.disk_usage(BUILD).free,'heavy':heavy,'epoch':time.time()}
    save('resource-before.json',resource)
    assert win>=4194304 and mem>=4194304 and d>=10*1024**3 and resource['guestFreeBytes']>=5*1024**3 and not heavy,'RESOURCE_OR_SINGLE_HEAVY_GATE'
    assert subprocess.check_output(['findmnt','-n','-o','FSTYPE','-T',str(BUILD)],text=True).strip()=='ext4'
    stage='locked_source_unpack'
    binding=json.loads((OUT/'package-binding.json').read_text())
    assert sha(OUT/'source-before.json')==binding['manifestSha256'] and sha(OUT/'source.zip')==binding['packageSha256']
    rows=json.loads((OUT/'source-before.json').read_text())
    save('original-before-validation.json',verify(rows,SOURCE))
    assert not RUN.exists();SNAP.mkdir(parents=True)
    with zipfile.ZipFile(OUT/'source.zip') as z:
        assert set(z.namelist())=={r['path'] for r in rows}
        for r in rows:
            rel=Path(r['path']);assert not rel.is_absolute() and '..' not in rel.parts and '\\' not in str(rel)
            dst=SNAP/rel;dst.parent.mkdir(parents=True,exist_ok=True)
            with z.open(r['path']) as src,dst.open('xb') as dest:shutil.copyfileobj(src,dest)
    save('mirror-before-validation.json',verify(rows,SNAP))
    stage='real_host_compile_and_matrix'
    argv=['bash',str(SNAP/'github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh'),'--filter','archive_inspect']
    env=os.environ.copy();env['NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT']=str(SNAP)
    save('command.json',{'argv':argv,'cwd':str(SNAP),'environmentOverrides':{'NASPLAYER_ARCHIVE_FORMAT_PROJECT_ROOT':str(SNAP)},'timeoutSeconds':1800,'startedEpoch':time.time(),'sourceManifestSha256':binding['manifestSha256'],'packageSha256':binding['packageSha256']})
    with (OUT/'host.log').open('xb') as log:
        process=subprocess.Popen(argv,cwd=SNAP,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
        save('process.json',{'pid':process.pid,'procStartTime':(Path('/proc')/str(process.pid)/'stat').read_text().rsplit(')',1)[1].split()[19]})
        try:code=process.wait(timeout=1800)
        except subprocess.TimeoutExpired:
            # 仅终止本脚本建立的owned会话，不碰其它进程。
            import signal
            os.killpg(process.pid,signal.SIGTERM);process.wait(timeout=10);raise
    save('execution-result.json',{'exitCode':code,'endedEpoch':time.time()})
    stage='source_input_after'
    save('mirror-after-validation.json',verify(rows,SNAP))
    save('original-after-validation.json',verify(rows,SOURCE))
    text=(OUT/'host.log').read_text(errors='replace')
    lines=text.splitlines();formats=[x for x in lines if x.startswith('FORMAT_CASE ') or x.startswith('FORMAT_SUPPLEMENT ') or x.startswith('FORMAT_MATRIX ')]
    save('format-ledger.json',{'exitCode':code,'observedLines':formats,'matrixPass':code==0 and 'FORMAT_MATRIX status=PASS cases=32' in lines,'disabledNotRunObserved':'FORMAT_MATRIX status=NOT_RUN reason=INPUT_DISABLED' in lines})
    if code:
        start=max(0,next((i for i,x in enumerate(lines) if 'error:' in x or 'Assertion' in x or 'status=FAIL' in x),len(lines)-40)-3)
        save('first-error.json',{'stage':'real_host_compile_or_test','exitCode':code,'firstErrorContext':lines[start:start+35],'lastLines':lines[-45:],'productOrPreparationClassification':'Root根据完整首错和合法输入链裁决；未重试或改生产'})
    save('result.json',{'status':'PASS_32_FIXED_FORMAT_CASES_AND_ORIGINAL_INSPECT' if code==0 and 'FORMAT_MATRIX status=PASS cases=32' in lines else 'STOPPED_FIRST_ERROR','exitCode':code,'originalSourceAndInputsUnchanged':True,'snapshotSourceAndInputsUnchanged':True,'productMatrixPass':code==0 and 'FORMAT_MATRIX status=PASS cases=32' in lines,'fullHostRegression':'NOT_RUN_PENDING_TARGETED_PASS','GATED_CANDIDATE_SHA':'NOT_CREATED','RC_FINAL_INTEGRATION':'NOT_COMPLETED','UNATTENDED_MULTI_ENDPOINT_DELIVERY':'BLOCKED'})
    print(json.dumps({'status':'TERMINAL','exitCode':code,'output':str(OUT)}),flush=True)
    raise SystemExit(code)
except Exception:
    if not (OUT/'first-error.json').exists():save('first-error.json',{'stage':stage,'trace':traceback.format_exc(),'noRetry':True})
    # 编译或业务首错后仍补原件/镜像后验；只读验证不会重跑失败链。
    if rows:
        for label,base in [('original',SOURCE),('mirror',SNAP)]:
            name=label+'-after-validation.json'
            if not (OUT/name).exists():
                try:save(name,verify(rows,base))
                except Exception:save(label+'-after-first-error.json',{'trace':traceback.format_exc()})
    if not (OUT/'result.json').exists():save('result.json',{'status':'STOPPED_FIRST_ERROR','stage':stage,'trace':traceback.format_exc(),'GATED_CANDIDATE_SHA':'NOT_CREATED','UNATTENDED_MULTI_ENDPOINT_DELIVERY':'BLOCKED'})
    raise