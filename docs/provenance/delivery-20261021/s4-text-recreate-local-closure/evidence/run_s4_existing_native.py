"""同一固定源码镜像的下一 Native 目标，独立记录与运行环境。"""
import hashlib,json,os,shutil,subprocess,sys,re,traceback
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
ARCHIVE=ROOT/'tmp/data/delivery-20261021/s4-text-recreate'
PROJECT=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/s4-text-recreate')
NAME,FILTER,ORIGIN=sys.argv[1:4]
OUT=ARCHIVE/NAME;RUN=PROJECT/NAME;SOURCE=ARCHIVE/ORIGIN;SNAP=PROJECT/ORIGIN/'snapshot'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def save(n,v):
    with (OUT/n).open('x') as f:json.dump(v,f,ensure_ascii=False,indent=2)
def main():
    assert FILTER in ['smb_text_file','archive_recovery_marker']
    OUT.mkdir(exist_ok=False);RUN.mkdir(exist_ok=False)
    rows=json.loads((SOURCE/'source-before.json').read_text());binding=json.loads((SOURCE/'package-binding.json').read_text())
    for name in ['source-before.json','package-binding.json']:shutil.copyfile(SOURCE/name,OUT/name)
    def verify():
        for r in rows:
            p=SNAP/r['path'];assert p.is_file() and not p.is_symlink() and p.stat().st_size==r['bytes'] and sha(p)==r['sha256']
        assert sha(SOURCE/'source-before.json')==binding['manifestSha256'] and sha(SOURCE/'source.zip')==binding['packageSha256']
        return {'files':len(rows),'mirrorMatch':True,'originalPackageMatch':True}
    save('mirror-before.json',verify())
    mem=Path('/proc/meminfo').read_text();assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:')))>=4*1024**2
    save('resources-before.json',{'meminfo':mem,'freeDisk':shutil.disk_usage(RUN).free})
    env=os.environ.copy()
    for k,n in [('HOME','home'),('TMPDIR','temp'),('TMP','temp'),('TEMP','temp'),('XDG_CACHE_HOME','xdg-cache'),('XDG_CONFIG_HOME','xdg-config'),('XDG_DATA_HOME','xdg-data')]:
        p=RUN/n;p.mkdir(exist_ok=True);env[k]=str(p)
    command=['bash',str(SNAP/'github/mpv-android/app/src/test/cpp/run_archive_host_tests.sh'),'--filter',FILTER]
    save('command.json',{'argv':command,'cwd':str(SNAP),'environment':{k:env[k] for k in ['HOME','TMPDIR','TMP','TEMP','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME']},'sourcePackage':str(SOURCE/'source.zip'),'sourceManifestSha256':binding['manifestSha256']})
    with (OUT/'host.log').open('x') as log:r=subprocess.run(command,cwd=SNAP,env=env,stdout=log,stderr=subprocess.STDOUT)
    save('execution-result.json',{'exitCode':r.returncode});save('mirror-after.json',verify())
    text=(OUT/'host.log').read_text()
    for loc in re.findall(r'HOST_EVIDENCE work=(\S+)',text):
        work=Path(loc);assert work.resolve().is_relative_to(SNAP.resolve())
        if (work/'temp').exists():shutil.copytree(work/'temp',OUT/'fixtures')
    save('result.json',{'exitCode':r.returncode,'target':FILTER,'sourceWindow':'PENDING_WINDOWS_POST_HASH','snapshot':str(SNAP),'sourceMirrorZipUnchanged':True})
    print(json.dumps({'exitCode':r.returncode,'target':FILTER}),flush=True);return r.returncode
try:raise SystemExit(main())
except Exception:
    if OUT.exists():save('first-error.json',{'traceback':traceback.format_exc()})
    raise
