import hashlib,json,os,shutil,stat,subprocess
from pathlib import Path
ROOT=Path('/mnt/e/Qin/ai/redroid_player')
L=Path('/home/huang/build/redroid_player-delivery-20261018-01')
RUN=L/'tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01'
PROJECT=RUN/'project'
E=ROOT/'tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01'
assert not RUN.exists(),'NATIVE_MAPPING_NOT_FRESH'
for p in [RUN,*RUN.parents]:assert not p.is_symlink(),str(p)
fs=subprocess.check_output(['findmnt','-n','-o','FSTYPE','-T',str(L)],text=True).strip()
assert fs=='ext4',fs
paths=[]
app=Path('github/mpv-android/app')
for name in ['smb_stream.cpp','smb_root_path_guard.cpp','smb_error_mapping.cpp','smb_text_codec.cpp','smb_trash_delete.cpp','archive_smb_io.cpp']:
 paths.append(ROOT/app/'src/main/jni'/name)
paths.extend((ROOT/app/'src/main/jni').glob('*.h'))
for name in ['run_smb_real_host_fixture.sh','smb_stream_real_samba_test.cpp','smb2_android_compat_host.cpp']:
 paths.append(ROOT/app/'src/test/cpp'/name)
for rel in [app/'src/main/jni/smb2/include',app/'src/test/cpp/host_include',Path('github/libmpv/include'),Path('github/libsmb2/cmake'),Path('github/libsmb2/include'),Path('github/libsmb2/lib')]:
 for directory,dirs,names in os.walk(ROOT/rel,followlinks=False):
  for name in list(dirs):
   p=Path(directory)/name
   assert not p.is_symlink(),str(p)
   if name.startswith('.git') or name=='build' or name.startswith('cmake-build'):dirs.remove(name)
  for name in names:
   if name.startswith('.git'):continue
   paths.append(Path(directory)/name)
for rel in ['github/libsmb2/CMakeLists.txt','github/libsmb2/libsmb2.pc.in']:paths.append(ROOT/rel)
paths=sorted(set(paths));rows=[]
def digest(p):return hashlib.sha256(p.read_bytes()).hexdigest().upper()
for p in paths:
 for a in [p,*p.parents]:assert not a.is_symlink(),str(a)
 assert stat.S_ISREG(p.lstat().st_mode),str(p)
 rel=p.relative_to(ROOT)
 assert not rel.is_absolute() and '..' not in rel.parts
 rows.append({'path':str(rel),'source':str(p),'bytes':p.stat().st_size,'sha256':digest(p),'category':'project_native_or_fixture' if str(rel).startswith(str(app)) else 'existing_third_party_source_readonly_copy'})
runner=next(r for r in rows if r['path'].endswith('/run_smb_real_host_fixture.sh'))
assert runner['sha256']=='40CFCD6AA6B18DE43C4BB918CDBB17DCB2D7A7502587F73B8AC0ED704B53E491'
assert shutil.disk_usage(L).free>sum(r['bytes'] for r in rows)*3+1024**3
RUN.mkdir(parents=True);PROJECT.mkdir()
for r in rows:
 source=Path(r['source']);target=PROJECT/r['path']
 target.parent.mkdir(parents=True,exist_ok=True)
 assert digest(source)==r['sha256']
 with source.open('rb') as src,target.open('xb') as dst:shutil.copyfileobj(src,dst,1024*1024)
 assert target.stat().st_size==r['bytes'] and digest(target)==r['sha256'] and digest(source)==r['sha256']
actual={str(p.relative_to(PROJECT)) for p in PROJECT.rglob('*') if p.is_file()}
assert actual=={r['path'] for r in rows},'MAPPED_INPUT_SET_CHANGED'
for name in ['home','xdg-cache','xdg-config','xdg-data','temp']: (RUN/name).mkdir()
summary={'mapping_scope':'独立Native Host环境补项，不引用JVM映射授权或缓存','run':str(RUN),'project':str(PROJECT),'filesystem':fs,'files':len(rows),'bytes':sum(r['bytes'] for r in rows),'runner_sha256':runner['sha256'],'source_before_after_identical':True,'mapped_bytes_identical':True,'mapped_file_set_exact':True,'third_party_modified':False,'jvm_snapshot_or_cache_touched':False,'tests_run':False}
for name,obj in [('source-mapping-manifest.json',rows),('preparation-result.json',summary)]:
 (RUN/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2),encoding='utf-8')
 shutil.copyfile(RUN/name,E/('samba-ext4-'+name))
print(json.dumps(summary,ensure_ascii=False,indent=2))
