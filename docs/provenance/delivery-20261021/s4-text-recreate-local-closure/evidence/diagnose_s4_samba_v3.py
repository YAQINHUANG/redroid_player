import hashlib,json,os,signal,subprocess,time,shutil
from pathlib import Path
R=Path('/home/huang/build/redroid_player-delivery-20261018-01/tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01')
E=Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/s4-text-recreate/samba-loopback-01/startup-diagnostic-02')
D=R/'startup-diagnostic-02'
C=R/'project/tmp/data/v19-smb-real-host.XRj2dt/smb.conf'
OLD=R/'project/tmp/data/v19-smb-real-evidence.hIhHHf/smbd.log'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest().upper()
def proc(pid):
 try:
  d=Path('/proc')/str(pid);v=(d/'stat').read_text().rsplit(')',1)[1].split()
  return {'pid':pid,'ppid':int(v[1]),'state':v[0],'starttime':v[19]}
 except (FileNotFoundError,ProcessLookupError):return None
def sockets():return subprocess.check_output(['ss','-H','-ltnp','sport = :1445'],text=True)
assert sha(C)=='CDCBBB0A1ABA6ECC8FBA72A68D0A84116138928ED35B0AC27BCB707EEC4FECB0'
assert not sockets()
for entry in Path('/proc').iterdir():
 if not entry.name.isdigit():continue
 try:argv=(entry/'cmdline').read_bytes().split(bytes([0]))
 except (FileNotFoundError,ProcessLookupError,PermissionError):continue
 assert str(C).encode() not in argv, 'SAME_CONFIG_PROCESS_ALREADY_ACTIVE'

mem=Path('/proc/meminfo').read_text();assert int(next(x.split()[1] for x in mem.splitlines() if x.startswith('MemAvailable:')))>=4*1024**2
assert not D.exists() and not E.exists();D.mkdir();E.mkdir()
old_hash=sha(OLD);shutil.copyfile(OLD,D/'original-smbd.log.before')
env=os.environ.copy()
for k,n in [('HOME','home'),('TMPDIR','temp'),('TMP','temp'),('TEMP','temp'),('XDG_CACHE_HOME','xdg-cache'),('XDG_CONFIG_HOME','xdg-config'),('XDG_DATA_HOME','xdg-data')]:
 q=D/n;q.mkdir(exist_ok=True);env[k]=str(q)
args=['/usr/sbin/smbd','-F','--no-process-group','--debug-stdout','-d','3','-s',str(C)]
(D/'command.json').write_text(json.dumps({'argv':args,'cwd':str(R),'environment':{k:env[k] for k in ['HOME','TMPDIR','TMP','TEMP','XDG_CACHE_HOME','XDG_CONFIG_HOME','XDG_DATA_HOME']},'originalConfigSha256':sha(C),'timeoutSeconds':20,'cleanup':'SIGTERM only PID/starttime matching owned process and observed children'},indent=2))
known={};observed=[];first=None;timed_out=False;violation=None;start=time.monotonic()
with (D/'daemon-d3.log').open('xb') as log:
 p=subprocess.Popen(args,cwd=R,env=env,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
 try:
  first=proc(p.pid)
  if first:known[(p.pid,first['starttime'])]=first
  (D/'spawn.json').write_text(json.dumps({'pid':p.pid,'observed':first},indent=2))
  while p.poll() is None:
   allproc={}
   for f in Path('/proc').iterdir():
    if f.name.isdigit():
     item=proc(int(f.name))
     if item:allproc[item['pid']]=item
   owned={pid for pid,st in known if (now:=allproc.get(pid)) and now['starttime']==st}
   for _ in range(8):owned.update(pid for pid,v in allproc.items() if v['ppid'] in owned)
   for pid in owned:
    if pid in allproc:known[(pid,allproc[pid]['starttime'])]=allproc[pid]
   rows=sockets()
   if rows:
    import re
    endpoints=[x.split()[3] for x in rows.splitlines()]
    ids={int(x) for x in re.findall(r'pid=(\d+)',rows)}
    observed.append({'ss':rows,'ownedPids':sorted(owned)})
    if any(x!='127.0.0.1:1445' for x in endpoints) or not ids or not ids.issubset(owned):violation='NOT_EXACT_OWNED_LOOPBACK';break
   if time.monotonic()-start>=20:timed_out=True;break
   time.sleep(.1)
 finally:
  for (pid,st),was in sorted(known.items(),reverse=True):
   now=proc(pid)
   if now and now['starttime']==st and now['state']!='Z':
    try:os.kill(pid,signal.SIGTERM)
    except ProcessLookupError:pass
  try:code=p.wait(timeout=5)
  except subprocess.TimeoutExpired:code=None
remaining=[]
for _ in range(20):
 remaining=[now for (pid,st) in known if (now:=proc(pid)) and now['starttime']==st and now['state']!='Z']
 if not remaining:break
 time.sleep(.1)
after=sockets()
owner_observed=bool(first and first['pid']==p.pid and first.get('starttime') and (p.pid,first['starttime']) in known)
r={'argv':args,'daemonExitCode':code,'timedOut':timed_out,'violation':violation,'spawn':first,'ownedObserved':list(known.values()),'listenerSnapshots':observed,'remainingOwned':remaining,'listenersAfter':after,'configUnchanged':sha(C)=='CDCBBB0A1ABA6ECC8FBA72A68D0A84116138928ED35B0AC27BCB707EEC4FECB0','oldLogUnchanged':sha(OLD)==old_hash,'diagnosticLogSha256':sha(D/'daemon-d3.log'),'businessTestRun':False,'ownerObserved':owner_observed,'lifecycleClosed':owner_observed and code is not None and not remaining and not after}
r['diagnosticStatus']='OBSERVATION_COMPLETE' if r['lifecycleClosed'] and not timed_out else 'UNKNOWN'
(D/'result.json').write_text(json.dumps(r,indent=2))
for f in D.iterdir():
 if f.is_file():shutil.copyfile(f,E/f.name)
print(json.dumps(r),flush=True);print((D/'daemon-d3.log').read_text(),flush=True)
raise SystemExit(0 if r['lifecycleClosed'] and r['configUnchanged'] and r['oldLogUnchanged'] and not violation and not timed_out else 1)
