from pathlib import Path
import subprocess, json, hashlib, os, time

base = Path('/workspace/scratch/1fcfb95f482a')
repo = base / 'redroid_player'
jni = repo / 'github/mpv-android/app/src/main/jni'
tests = repo / 'github/mpv-android/app/src/test/cpp'
out = base / 'audit_inputs/native_checks'
out.mkdir(parents=True, exist_ok=True)
cases = [
 ('archive_smb_io', ['archive_smb_io.cpp']),
 ('archive_transaction', ['archive_transaction.cpp','archive_sha256.cpp','smb_directory_handle_guard.cpp','archive_smb_io.cpp']),
 ('archive_volume_transaction', ['archive_volume_transaction.cpp']),
 ('smb_directory_handle_guard', ['smb_directory_handle_guard.cpp']),
 ('smb_root_path_guard', ['smb_root_path_guard.cpp']),
 ('smb_trash_delete', ['smb_trash_delete.cpp']),
 ('thumbnail_cancel_state', []),
 ('archive_recovery_marker', ['archive_recovery_marker.cpp','archive_sha256.cpp']),
 ('smb_error_mapping', ['smb_error_mapping.cpp']),
 ('smb_text_codec', ['smb_text_codec.cpp']),
 ('smb_text_file', ['smb_text_file.cpp','archive_transaction.cpp','archive_sha256.cpp','smb_directory_handle_guard.cpp','archive_smb_io.cpp']),
]
flags=['g++','-std=c++11','-Wall','-Wextra','-Werror','-pthread','-fsanitize=address,undefined','-fno-omit-frame-pointer','-ffunction-sections','-fdata-sections','-DNASPLAYER_HOST_TEST=1','-I'+str(tests/'host_include'),'-I'+str(jni)]
records=[]
failed=False
for name, source_names in cases:
 if failed:
  records.append({'name':name,'status':'NOT_RUN_AFTER_FIRST_FAILURE'})
  continue
 sources=[tests/(name+'_test.cpp')]+[jni/n for n in source_names]
 hashes={str(p.relative_to(repo)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
 command=flags+[str(p) for p in sources]+['-o',str(out/name)]
 start=time.monotonic()
 build=subprocess.run(command, capture_output=True, text=True, timeout=50)
 (out/(name+'-build.log')).write_text(build.stdout+build.stderr)
 result={'name':name,'compile_command':command,'compile_exit':build.returncode,'source_sha256':hashes}
 if build.returncode:
  result['status']='COMPILE_FAILED';failed=True
 else:
  env=dict(os.environ, ASAN_OPTIONS='detect_leaks=1', UBSAN_OPTIONS='halt_on_error=1')
  run=subprocess.run([str(out/name)],capture_output=True,text=True,env=env,timeout=30)
  (out/(name+'-run.log')).write_text(run.stdout+run.stderr)
  result.update({'run_exit':run.returncode,'status':'PASS_HOST_SELECTED_SUITE' if run.returncode==0 else 'FAIL_HOST_SELECTED_SUITE'})
  failed=run.returncode!=0
 result['duration_seconds']=round(time.monotonic()-start,3)
 result['source_unchanged']=all(hashlib.sha256((repo/p).read_bytes()).hexdigest()==h for p,h in hashes.items())
 records.append(result)
 print(json.dumps({k:v for k,v in result.items() if k not in ('compile_command','source_sha256')}),flush=True)
 (out/'results.json').write_text(json.dumps({'baseline':'ccba27f067d138cd4b6b9cd92bc27125f8aa723f','evidence_level':'SELECTED_NATIVE_HOST_SUITES_ONLY','not_run':['Android/JNI integration','7zip SDK format matrix','real SMB/NAS','device','APK build','Release'],'results':records},indent=2))
(out/'results.json').write_text(json.dumps({'baseline':'ccba27f067d138cd4b6b9cd92bc27125f8aa723f','evidence_level':'SELECTED_NATIVE_HOST_SUITES_ONLY','not_run':['Android/JNI integration','7zip SDK format matrix','real SMB/NAS','device','APK build','Release'],'results':records},indent=2))
