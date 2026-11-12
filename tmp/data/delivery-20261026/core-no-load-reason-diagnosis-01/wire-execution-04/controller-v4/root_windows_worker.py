#!/usr/bin/env python3
"""V4受父进程绑定许可控制的Windows worker；不取得Root mutex。"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import sys

def main(argv=None):
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--action-id",required=True)
    parser.add_argument("--go",type=Path,required=True)
    parser.add_argument("--launch",type=Path,required=True)
    parser.add_argument("--launch-sha256",required=True)
    args=parser.parse_args(argv)
    if os.name != "nt":raise RuntimeError("worker仅Windows")
    raw=args.go.read_bytes();go=json.loads(raw.decode("utf-8-sig"))
    directory=Path(__file__).absolute().parent
    for name,key in (("root_execute_step.py","controllerSha256"),("root_windows_worker.py","workerSha256"),
                     ("root_owned_action.py","supervisorSha256")):
        path=directory/name
        if path.is_symlink() or hashlib.sha256(path.read_bytes()).hexdigest()!=go[key]:
            raise RuntimeError("worker导入前源码身份不符")
    import root_execute_step as contract
    contract.require(Path(__file__).absolute()==contract.WINDOWS_PROJECT/contract.WORKER_REL,
                     "worker不是固定根仓文件")
    return contract.worker_entry(args.go,args.action_id,args.launch,args.launch_sha256)

if __name__=="__main__":
    try:sys.exit(main())
    except BaseException as error:
        print(str(error),file=sys.stderr);sys.exit(1)
