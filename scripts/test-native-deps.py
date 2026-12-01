#!/usr/bin/env python3
"""Exercise the release download and install path with two valid bundles."""

import hashlib
import json
import os
import runpy
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


SCRIPTS = Path(__file__).resolve().parent
TAG = "native-deps-x86_64-20990101"


class FetchNativeDepsTest(unittest.TestCase):
    def test_release_pin_rejects_a_replacement_with_its_own_valid_manifest(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            scripts = root / "scripts"
            scripts.mkdir()
            for name in ("fetch-native-deps.sh", "native-deps.py"):
                shutil.copyfile(SCRIPTS / name, scripts / name)

            deps = runpy.run_path(str(scripts / "native-deps.py"))
            smb2_archive = deps["SMB2_ARCHIVE"]
            smb2_archive.parent.mkdir(parents=True)
            smb2_archive.write_bytes(b"test libsmb2")

            inputs = root / "input"
            for name in deps["REQUIRED_FILES"]:
                path = inputs / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(name.encode())
            sources = root / "sources.json"
            sources.write_text(json.dumps({
                "prefix": dict.fromkeys([*deps["SOURCE_COMPONENTS"], "build"], "fixture"),
                "libsmb2": {"commit": "1" * 40, "patches": []},
            }))

            def pack(filename):
                archive = root / filename
                subprocess.run([sys.executable, scripts / "native-deps.py", "pack",
                                "--prefix", inputs, "--sources", sources, "--output", archive],
                               check=True, capture_output=True)
                return archive

            original = pack("original.tar.gz")
            (inputs / "lib/libmpv.so").write_bytes(b"replacement libmpv")
            replacement = pack("replacement.tar.gz")
            expected = hashlib.sha256(original.read_bytes()).hexdigest()
            (scripts / "native-deps.lock").write_text(f"{TAG} {expected}\n")

            bin_dir = root / "bin"
            bin_dir.mkdir()
            gh = bin_dir / "gh"
            gh.write_text("""#!/usr/bin/env bash
set -euo pipefail
[[ $1 == release && $2 == download && $3 == "$TEST_RELEASE_TAG" ]]
shift 3
while (($#)); do
    case "$1" in
        --repo) ;;
        --pattern) filename=$2 ;;
        --dir) destination=$2 ;;
        *) exit 2 ;;
    esac
    shift 2
done
cp -- "$TEST_RELEASE_ASSET" "$destination/$filename"
""")
            gh.chmod(0o700)
            env = dict(os.environ, PATH=f"{bin_dir}{os.pathsep}{os.environ['PATH']}", TEST_RELEASE_TAG=TAG)

            def fetch(archive):
                return subprocess.run(["bash", scripts / "fetch-native-deps.sh", TAG],
                                      env=dict(env, TEST_RELEASE_ASSET=str(archive)),
                                      capture_output=True, text=True)

            destination = deps["DESTINATION"]
            authenticated = fetch(original)
            self.assertEqual(authenticated.returncode, 0, authenticated.stderr)
            self.assertEqual((destination / "lib/libmpv.so").read_bytes(), b"lib/libmpv.so")
            shutil.rmtree(destination)

            swapped = fetch(replacement)
            self.assertNotEqual(swapped.returncode, 0, swapped.stdout)
            self.assertFalse(destination.exists())


if __name__ == "__main__":
    unittest.main()
