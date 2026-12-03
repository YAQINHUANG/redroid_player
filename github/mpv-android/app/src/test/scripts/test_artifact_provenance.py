import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
import zipfile


class ArtifactProvenanceTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.repo = self.root / "checkout"
        self.writer = self.repo / "app/src/test/scripts/write_artifact_provenance.ps1"
        self.writer.parent.mkdir(parents=True)
        shutil.copyfile(Path(__file__).with_name(self.writer.name), self.writer)
        self.git("init", "--quiet")
        self.git("config", "user.name", "Provenance Test")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        self.git("config", "core.hooksPath", str(self.root / "no-hooks"))
        self.source = self.repo / "source.txt"
        self.source.write_text("old source\n", encoding="utf-8")
        self.commit("old source")
        self.apk = self.root / "old.apk"
        self.native = self.root / "libplayer.so"
        self.record = self.root / "record.json"
        self.native.write_bytes(b"synthetic old native bytes")
        with zipfile.ZipFile(self.apk, "w") as package:
            package.write(self.native, "lib/x86_64/libplayer.so")
        self.source.write_text("new source\n", encoding="utf-8")
        self.commit("new source")

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.repo), *args], text=True).strip()

    def commit(self, message):
        self.git("add", "source.txt", self.writer.relative_to(self.repo).as_posix())
        self.git("commit", "--quiet", "-m", message)

    def run_writer(self, *flags):
        return subprocess.run(
            [
                os.environ.get("PWSH", "pwsh"),
                "-NoLogo", "-NoProfile", "-NonInteractive", "-File", str(self.writer),
                "-Variant", "defaultDebug", "-ApkPath", str(self.apk),
                "-NativePath", str(self.native), "-OutputPath", str(self.record), *flags,
            ],
            cwd=self.root, capture_output=True, text=True,
        )

    def read_record(self, result):
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        return json.loads(self.record.read_text(encoding="utf-8-sig"))

    def test_matching_old_artifacts_are_unbound_in_a_clean_new_checkout(self):
        record = self.read_record(self.run_writer())
        self.assertEqual(record["schemaVersion"], 2)
        self.assertEqual(record["source"]["headCommit"], self.git("rev-parse", "HEAD"))
        self.assertFalse(record["source"]["worktreeDirty"])
        self.assertEqual(record["source"]["binding"], "UNBOUND")
        self.assertEqual(record["source"]["bindingReason"], "BUILD_RECEIPT_NOT_VERIFIED")
        self.assertFalse(record["source"]["releaseEligible"])
        self.assertEqual(record["binary"]["apkSha256"], hashlib.sha256(self.apk.read_bytes()).hexdigest().upper())
        self.assertTrue(record["binary"]["apkNativeMatchesExternal"])

    def test_dirty_override_records_checkout_without_binding_the_artifact(self):
        self.source.write_text("uncommitted source\n", encoding="utf-8")
        rejected = self.run_writer()
        self.assertNotEqual(rejected.returncode, 0)
        self.assertIn("SOURCE_DIRTY", rejected.stderr)
        self.assertFalse(self.record.exists())
        record = self.read_record(self.run_writer("-AllowDirtyWorktree"))
        self.assertTrue(record["source"]["worktreeDirty"])
        self.assertEqual(record["source"]["binding"], "UNBOUND")
        self.assertFalse(record["source"]["releaseEligible"])
        self.assertIn(" M source.txt", record["source"]["statusLines"])

    def test_mismatched_native_is_rejected_without_a_record(self):
        self.native.write_bytes(b"synthetic different native bytes")
        rejected = self.run_writer()
        self.assertNotEqual(rejected.returncode, 0)
        self.assertIn("APK/Native", rejected.stderr)
        self.assertFalse(self.record.exists())


if __name__ == "__main__":
    unittest.main()
