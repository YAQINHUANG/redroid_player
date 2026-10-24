import hashlib,json,os,re,shutil,subprocess,time
from pathlib import Path
RUN=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01')
PROJECT=RUN/'project';SCRIPT=PROJECT/'github/mpv-android/app/src/test/cpp/run_smb_real_host_fixture.sh'
E=Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01')
assert hashlib.sha256(SCRIPT.read_bytes()).hexdigest().upper()=='40CFCD6AA6B18DE43C4BB918CDBB17DCB2D7A7502587F73B8AC0ED704B53E491'
def save(name,obj): (RUN/name).write_text(json.dumps(obj,ensure_ascii=False,indent=2),encoding='utf-8')
def sockets():
 q=subprocess.run(['ss','-H','-ltnp','sport = :1445'],capture_output=True,text=True)
 assert q.returncode==0,q.stderr
 return q.stdout.splitlines()
def process(pid):
 try:
  d=Path('/proc')/str(pid);fields=(d/'stat').read_text().rsplit(')',1)[1].split()
  return {'pid':pid,'ppid':int(fields[1]),'starttime':fields[19],'state':fields[0],'argv':(d/'cmdline').read_bytes().replace(bytes([0]),b' ').decode(errors='replace')}
 except (FileNotFoundError,ProcessLookupError,PermissionError):return None
assert not sockets(),'PORT1445_ALREADY_LISTENING'
env=os.environ.copy()
for k,n in [('HOME','home'),('XDG_CACHE_HOME','xdg-cache'),('XDG_CONFIG_HOME','xdg-config'),('XDG_DATA_HOME','xdg-data'),('TMPDIR','temp'),('TMP','temp'),('TEMP','temp')]:env[k]=str(RUN/n)
env['PYTHONDONTWRITEBYTECODE']='1'
env['UBSAN_OPTIONS']='halt_on_error=1'
env['ASAN_OPTIONS']='detect_leaks=1'
command={'argv':['bash',str(SCRIPT)],'cwd':str(PROJECT),'environment':{k:env[k] for k in ['HOME','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME','TMPDIR','TMP','TEMP']},'started_epoch':time.time(),'purpose':'原本地Samba fixture，新增回环conf两行，独立ext4映射；无NAS/设备'}
save('command.json',command)
observed=[];known={};effective=None;conf=None;main_pid=None;security_error=None
with (RUN/'runner.log').open('xb') as log:
 p=subprocess.Popen(command['argv'],cwd=PROJECT,env=env,stdout=log,stderr=subprocess.STDOUT)
 save('runner-process.json',{'pid':p.pid,'state':process(p.pid)})
 while p.poll() is None:
  if conf is None:
   candidates=list((PROJECT/'tmp/data').glob('v19-smb-real-host.*/smb.conf'))
   if candidates:
    conf=candidates[0]
  if conf is not None and conf.exists():
   body=conf.read_text()
   if effective is None and 'nt acl support = no' in body:
    values={}
    for name in ['interfaces','bind interfaces only']:
     q=subprocess.run(['testparm','-s','--parameter-name='+name,str(conf)],capture_output=True,text=True,env=env)
     values[name]={'exit_code':q.returncode,'value':q.stdout.strip(),'stderr':q.stderr}
    effective={'conf':str(conf),'sha256':hashlib.sha256(conf.read_bytes()).hexdigest().upper(),'values':values}
    shutil.copyfile(conf,RUN/'observed-smb.conf');save('testparm-effective.json',effective)
   pidfile=conf.parent/'pid/smbd.pid'
   if pidfile.exists():
    text=pidfile.read_text().strip().splitlines()
    if text and text[0].isdigit():main_pid=int(text[0])
  if main_pid:
   allproc={}
   for entry in Path('/proc').iterdir():
    if entry.name.isdigit():
     item=process(int(entry.name))
     if item:allproc[item['pid']]=item
   owned={main_pid}
   for _ in range(4):owned.update(pid for pid,item in allproc.items() if item['ppid'] in owned)
   for pid in owned:
    if pid in allproc:known[(pid,allproc[pid]['starttime'])]=allproc[pid]
   rows=sockets()
   if rows:
    locals_=[row.split()[3] for row in rows];socket_pids={int(x) for row in rows for x in re.findall(r'pid=(\d+)',row)}
    snapshot={'epoch':time.time(),'conf':str(conf),'pidfile':str(pidfile),'main_pid':main_pid,'main_process':allproc.get(main_pid),'owned_processes':[allproc[x] for x in sorted(owned) if x in allproc],'ss':rows,'local_endpoints':locals_,'socket_pids':sorted(socket_pids),'owned_socket_pids':bool(socket_pids) and socket_pids.issubset(owned)}
    observed.append(snapshot)
    if any(x!='127.0.0.1:1445' for x in locals_) or not snapshot['owned_socket_pids']:
     security_error='LISTENER_NOT_EXACT_OWNED_LOOPBACK'
     original=known.get((main_pid,allproc.get(main_pid,{}).get('starttime')))
     current=process(main_pid)
     if original and current and current['starttime']==original['starttime']:os.kill(main_pid,15)
  time.sleep(0.1)
 code=p.wait()
remaining=[]
for _ in range(10):
 remaining=[now for (pid,start),old in known.items() if (now:=process(pid)) and now['starttime']==start and now['state']!='Z']
 if not remaining:break
 time.sleep(0.1)
after_sockets=sockets()
rows=json.loads((RUN/'source-mapping-manifest.json').read_text());same=True
for row in rows:
 sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest().upper()
 if sha(Path(row['source']))!=row['sha256'] or sha(PROJECT/row['path'])!=row['sha256']:same=False
values=effective['values'] if effective else {}
valid_values=bool(values) and values['interfaces']['exit_code']==0 and values['interfaces']['value']=='127.0.0.1' and values['bind interfaces only']['exit_code']==0 and values['bind interfaces only']['value'].lower()=='yes'
pass_=code==0 and valid_values and bool(observed) and not security_error and not after_sockets and not remaining and same
save('runtime-listener-evidence.json',observed)
save('result.json',{'runner_exit_code':code,'ended_epoch':time.time(),'pass':pass_,'effective_loopback_values':valid_values,'runtime_socket_snapshots':len(observed),'security_error':security_error,'observed_owned_processes':list(known.values()),'remaining_owned_processes':remaining,'listeners_after':after_sockets,'source_and_mapped_inputs_after_identical':same,'source_files':len(rows),'fixture_scope':'owned local share only, no NAS/device','runner_log_sha256':hashlib.sha256((RUN/'runner.log').read_bytes()).hexdigest().upper()})
for f in RUN.iterdir():
 if f.is_file():shutil.copyfile(f,E/('samba-ext4-'+f.name))
print((RUN/'result.json').read_text())
raise SystemExit(0 if pass_ else 1)
