"""Stage A单次固定输入Host执行，失败保留现场与原退出。"""
import hashlib,json,os,re,shutil,subprocess,time,traceback,zipfile
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
OUT=ROOT/'tmp/data/delivery-20261021/s4-text-recreate/native-full-01'
RUN=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/s4-text-recreate/native-full-01')
SNAP=RUN/'snapshot'
IDS=['A-H01','A-C01','A-C02','A-C04','A-C05','A-V01','A-V02','A-C03','A-C06','A-S01','A-S02']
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
    save('resources-before.json',{'meminfo':mem,'diskFree':shutil.disk_usage(RUN.parent.parent).free})
    rows=json.loads((OUT/'source-before.json').read_text());binding=json.loads((OUT/'package-binding.json').read_text())
    assert sha(OUT/'source-before.json')==binding['manifestSha256'] and sha(OUT/'source.zip')==binding['packageSha256']
    SNAP.mkdir(parents=True)
    with zipfile.ZipFile(OUT/'source.zip') as z:
        assert set(z.namelist())=={r['path'] for r in rows}
        for r in rows:
            rel=Path(r['path']);assert not rel.is_absolute() and '..' not in rel.parts
            p=SNAP/rel;p.parent.mkdir(parents=True,exist_ok=True)
            with z.open(r['path']) as src,p.open('xb') as dst:shutil.copyfileobj(src,dst)
    support=ROOT/'tmp/data/delivery-20261021/sevenzip-split-stream/native-host-support-01'
    expected_support='b2928b4294144ce0507784273de57b393ec109b18c2aae6504afc9039647cd43'
    assert sha(support/'mapping-correction-v2.json')==expected_support
    support_rows=json.loads((support/'mapping-correction-v2.json').read_text())['files']
    for row in support_rows:
        src=support/row['copy'];origin=ROOT/row['origin'];dst=RUN/row['runDestination']
        assert sha(src)==sha(origin)==row['sha256'].lower() and src.stat().st_size==row['bytes']
        assert not src.is_symlink() and not dst.exists()
        dst.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dst)
        assert sha(dst)==row['sha256'].lower()
    save('support-before.json',{'manifestSha256':sha(support/'mapping-correction-v2.json'),'files':support_rows})
    script_dir=(SNAP/'github/mpv-android/app/src/test/cpp').resolve()
    app_root=(script_dir/'../../..').resolve()
    actual_include=(app_root/'../../libmpv/include').resolve()
    assert actual_include==(SNAP/'github/libmpv/include').resolve()
    actual_headers=[]
    for row in support_rows:
        p=actual_include/'mpv'/Path(row['copy']).name
        assert p.is_file() and not p.is_symlink() and sha(p)==row['sha256'].lower()
        actual_headers.append({'path':str(p),'sha256':sha(p),'bytes':p.stat().st_size})
    save('actual-include-preflight.json',{'scriptDir':str(script_dir),'appRoot':str(app_root),'actualInclude':str(actual_include),'headers':actual_headers,'passed':True})
    runner=(SNAP/'github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh').read_text()
    mapping={'work/tests/':SNAP/'github/mpv-android/app/src/test/cpp','work/jni/':SNAP/'github/mpv-android/app/src/main/jni','app_root/':SNAP/'github/mpv-android/app'}
    inputs=[]
    for prefix,rel in re.findall(r'\$(work/tests/|work/jni/|app_root/)([^"$]+)',runner):
        if not rel.endswith(('.cpp','.a')):continue
        p=mapping[prefix]/rel;assert p.is_file(),str(p);inputs.append(str(p))
    libs=subprocess.check_output(['ldconfig','-p'],text=True)
    assert all(x in libs for x in ['libcrypto.so.3','libssl.so.3','libz.so.1','libdl.so.2'])
    save('dependency-preflight.json',{'literalInputs':inputs,'systemLibrariesPresent':True,'headerClosure':['stream_cb.h -> client.h','client.h -> stddef.h,stdint.h']})
    def verify():
        for r in rows:
            p=SNAP/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256']
        assert sha(OUT/'source.zip')==binding['packageSha256']
        assert sha(support/'mapping-correction-v2.json')==expected_support
        for row in support_rows:
            assert sha(support/row['copy'])==sha(ROOT/row['origin'])==sha(RUN/row['runDestination'])==row['sha256'].lower()
        return {'files':len(rows),'mirrorMatch':True,'packageMatch':True,'supportOriginCopyMirrorMatch':True}
    save('mirror-before-validation.json',verify())
    env=os.environ.copy()
    for key,name in [('HOME','home'),('TMPDIR','temp'),('TMP','temp'),('TEMP','temp'),('XDG_CACHE_HOME','xdg-cache'),('XDG_CONFIG_HOME','xdg-config'),('XDG_DATA_HOME','xdg-data')]:
        p=RUN/name;p.mkdir(exist_ok=True);env[key]=str(p)
    command=['bash',str(SNAP/'github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh')]
    save('command.json',{'argv':command,'cwd':str(SNAP),'environment':{k:env[k] for k in ['HOME','TMPDIR','TMP','TEMP','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME']},'startedEpoch':time.time(),'runnerSha256':sha(Path(__file__)),'sourceManifestSha256':binding['manifestSha256']})
    with (OUT/'host.log').open('x') as log:result=subprocess.run(command,cwd=SNAP,env=env,stdout=log,stderr=subprocess.STDOUT)
    save('execution-result.json',{'exitCode':result.returncode,'endedEpoch':time.time()})
    save('mirror-after-validation.json',verify())
    save('support-after.json',{'manifestSha256':sha(support/'mapping-correction-v2.json'),'files':support_rows,'unchanged':True})
    text=(OUT/'host.log').read_text()
    cases=[]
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