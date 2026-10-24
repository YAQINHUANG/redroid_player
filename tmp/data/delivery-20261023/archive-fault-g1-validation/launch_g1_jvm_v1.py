"""重建既有启动包装逻辑的待用版本；不是原执行记录，不自动重启旧目录。"""
import json
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT = Path('/mnt/e/Qin/ai/redroid_player/tmp/data/delivery-20261023/archive-fault-g1-validation')
PROJECT = Path('/home/huang/build/redroid_player-delivery-20261018-01')
NAME = sys.argv[1]
assert NAME and '/' not in NAME and NAME not in ('.', '..')
OUT = ROOT / NAME
assert OUT.is_dir() and not (OUT/'launch.json').exists()
assert not (PROJECT/'tmp/data/delivery-20261023/archive-fault-g1-validation'/NAME).exists()
POWERSHELL = '/mnt/d/Dev/PowerShell/7.6.4/pwsh.exe'
windows_free = int(subprocess.check_output([POWERSHELL, '-NoProfile', '-NonInteractive', '-Command', '(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory'], text=True).strip())
host_d_free = int(subprocess.check_output([POWERSHELL, '-NoProfile', '-NonInteractive', '-Command', '(Get-Volume -DriveLetter D).SizeRemaining'], text=True).strip())
guest_available = int(next(line.split()[1] for line in Path('/proc/meminfo').read_text().splitlines() if line.startswith('MemAvailable:')))
guest_disk = shutil.disk_usage(PROJECT).free
processes = subprocess.check_output(['ps', '-eo', 'pid,args'], text=True).splitlines()
heavy = [line for line in processes if any(name in line for name in ['GradleDaemon', 'GradleWrapperMain', 'KotlinCompileDaemon', 'ndk-build', 'cc1plus', 'smbd', 'run_g1_jvm_v1.py', 'run_s6_jvm_v1.py', 'run_ui_android_debug_v1.py', 'run_s6_android_debug_v1.py', 'run_g1_native_v1.py', 'run_s5_jvm_v1.py', 'run_s5_jvm_v2.py', 'run_s5_android_debug_v1.py', 'run_s5_android_debug_v2.py'])]
sample = {'epoch': time.time(), 'windowsFreeKiB': windows_free, 'wslMemAvailableKiB': guest_available, 'guestDiskFree': guest_disk, 'heavy': heavy, 'hostDSizeRemaining': host_d_free, 'hostDMinimumBytes': 10*1024**3}
print(json.dumps(sample), flush=True)
with (OUT/'launch-resource-before.json').open('x') as stream:
    json.dump(sample, stream, indent=2)
assert host_d_free >= 10*1024**3 and windows_free >= 4194304 and guest_available >= 4194304 and guest_disk > 5*1024**3 and not heavy, 'RESOURCE_OR_SINGLE_HEAVY_GATE_NOT_MET'
args = ['python3', '-u', str(ROOT/'run_g1_jvm_v1.py'), NAME] + sys.argv[2:]
child = subprocess.Popen(args)
identity = {'argv': args, 'pid': child.pid, 'starttime': (Path('/proc')/str(child.pid)/'stat').read_text().rsplit(')', 1)[1].split()[19], 'epoch': time.time()}
with (OUT/'launch.json').open('x') as stream:
    json.dump(identity, stream, indent=2)
print(json.dumps(identity), flush=True)
code = child.wait()
with (OUT/'raw-helper-exit.json').open('x') as stream:
    json.dump({'exitCode': code}, stream)
print(json.dumps({'rawHelperExit': code}), flush=True)
raise SystemExit(code)
