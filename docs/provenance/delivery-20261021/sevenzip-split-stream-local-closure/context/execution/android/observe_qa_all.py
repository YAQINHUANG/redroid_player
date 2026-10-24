"""一次采齐既有三包实际字段，不做安装或重建，也不作产物接受裁决。"""
import hashlib,json,os,subprocess,zipfile,re
from pathlib import Path
BASE=Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261021/sevenzip-split-stream/android-qa-01')
OUT=BASE/'observation-01'
OUT.mkdir(exist_ok=False)
env=os.environ.copy();env.update(json.loads((BASE/'gradle-command.json').read_text())['environment'])
tools=Path('/home/huang/android-sdk/build-tools/36.0.0')
rows=[]
for original in json.loads((BASE/'raw-apk-output-identities.json').read_text()):
    apk=Path(original['path']);row={'original':original,'sha256Before':hashlib.sha256(apk.read_bytes()).hexdigest(),'bytes':apk.stat().st_size}
    for name,command in [('signer',[str(tools/'apksigner'),'verify','--verbose','--print-certs',str(apk)]),('badging',[str(tools/'aapt'),'dump','badging',str(apk)]),('manifest',[str(tools/'aapt'),'dump','xmltree',str(apk),'AndroidManifest.xml'])]:
        r=subprocess.run(command,env=env,capture_output=True,text=True)
        (OUT/(apk.stem+'-'+name+'.txt')).write_text(r.stdout+r.stderr)
        row[name]={'command':command,'exitCode':r.returncode,'stdout':r.stdout,'stderr':r.stderr}
    metadata=apk.parent/'output-metadata.json';row['metadata']=json.loads(metadata.read_text())
    row['metadataElement']=[x for x in row['metadata']['elements'] if x['outputFile']==apk.name]
    with zipfile.ZipFile(apk) as z:
        row['native']=[{'path':n,'bytes':len(z.read(n)),'sha256':hashlib.sha256(z.read(n)).hexdigest(),'qaSeam':b'NASPLAYER_TEST_SEAMS' in z.read(n),'hostProbe':b'archive_host_probe_raw_input' in z.read(n)} for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')]
    row['sha256After']=hashlib.sha256(apk.read_bytes()).hexdigest()
    rows.append(row)
with (OUT/'observations.json').open('x') as f:json.dump(rows,f,ensure_ascii=False,indent=2)
summary=[]
for r in rows:
    badge=r['badging']['stdout'];manifest=r['manifest']['stdout']
    summary.append({'name':Path(r['original']['path']).name,'sameBytes':r['sha256Before']==r['sha256After']==r['original']['sha256'],'toolsExit':{k:r[k]['exitCode'] for k in ['signer','badging','manifest']},'packageLine':next((x for x in badge.splitlines() if x.startswith('package:')),None),'nativeLine':next((x for x in badge.splitlines() if x.startswith('native-code:')),None),'debuggable':'application-debuggable' in badge,'metadataVariant':r['metadata']['variantName'],'metadataElement':r['metadataElement'],'versionAttributes':[x for x in manifest.splitlines() if 'android:version' in x],'instrumentation':[x for x in manifest.splitlines() if 'targetPackage' in x or 'AndroidJUnitRunner' in x],'nativeCount':len(r['native']),'native':r['native']})
with (OUT/'summary.json').open('x') as f:json.dump(summary,f,ensure_ascii=False,indent=2)
assert all(r['sha256Before']==r['sha256After']==r['original']['sha256'] and all(r[k]['exitCode']==0 for k in ['signer','badging','manifest']) for r in rows)
print(json.dumps({'status':'OBSERVATIONS_COMPLETE_NOT_ACCEPTANCE','outputs':len(rows),'summary':str(OUT/'summary.json')}),flush=True)
