#!/usr/bin/env python3
"""Run the signer handoff against disposable GitHub API responses."""

import hashlib
import json
import os
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path


SIGNER = Path(__file__).with_name("prepare-apk.py")
REPO_ID = 1329596598
WORKFLOW = "repos/YAQINHUANG/redroid_player/actions"
RUN = f"{WORKFLOW}/runs/1234"
HEAD = "a" * 40
APK = "redroid-player-x86_64-unsigned.apk"
ARTIFACT = f"redroid-player-x86_64-unsigned-{HEAD}-1"
PULL = "repos/YAQINHUANG/redroid_player/pulls/42"
MAIN = "repos/YAQINHUANG/redroid_player/branches/main"
PR_RUNS = f"{WORKFLOW}/runs?head_sha={HEAD}&event=pull_request"
MAIN_RUNS = f"{WORKFLOW}/runs?head_sha={HEAD}&event=push"
PR_BRANCH = "stage/1-trunk"
APK_JOB = {"name": "Build unsigned APK (x86_64)", "status": "completed", "conclusion": "success",
           "run_id": 1234, "head_sha": HEAD, "run_attempt": 1}


class PrepareApkTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.archive = self.root / "artifact.zip"
        with zipfile.ZipFile(self.archive, "w") as archive:
            archive.writestr(APK, b"built app fixture")
        self.responses = {
            RUN: {
                "id": 1234, "head_sha": HEAD, "run_attempt": 1, "path": ".github/workflows/ci.yml",
                "run_number": 17, "head_branch": PR_BRANCH, "pull_requests": [{"number": 42}],
                "status": "completed", "conclusion": "success", "event": "pull_request",
                "repository": {"id": REPO_ID}, "head_repository": {"id": REPO_ID},
            },
            f"{RUN}/attempts/1/jobs": {"jobs": [APK_JOB.copy()]},
            f"{RUN}/artifacts?name={ARTIFACT}": {"artifacts": [{
                "id": 5678, "name": ARTIFACT, "expired": False,
                "digest": "sha256:" + hashlib.sha256(self.archive.read_bytes()).hexdigest(),
                "workflow_run": {"id": 1234, "head_sha": HEAD, "repository_id": REPO_ID,
                                 "head_repository_id": REPO_ID},
            }]},
        }
        stub = self.root / "gh"
        stub.write_text("""#!/usr/bin/env python3
import json
import os
import sys
from pathlib import Path

mode, endpoint = sys.argv[1:]
assert mode == "api"
root = Path(os.environ["CI_SIGNING_FIXTURE"])
if endpoint == "repos/YAQINHUANG/redroid_player/actions/artifacts/5678/zip":
    (root / "downloaded").touch()
    sys.stdout.buffer.write((root / "artifact.zip").read_bytes())
else:
    print(json.dumps(json.loads((root / "responses.json").read_text())[endpoint]))
""")
        stub.chmod(0o700)

    def invoke(self, *args):
        (self.root / "responses.json").write_text(json.dumps(self.responses))
        env = dict(os.environ, PATH=f"{self.root}{os.pathsep}{os.environ['PATH']}",
                   CI_SIGNING_FIXTURE=str(self.root))
        return subprocess.run(
            [sys.executable, SIGNER, *args],
            capture_output=True, text=True, env=env,
        )

    def prepare(self, head=HEAD):
        return self.invoke("--run-id", "1234", "--head-sha", head, "--output", self.root / "prepared")

    def open_pr(self):
        self.responses[PULL] = {
            "number": 42, "state": "open", "head": {"sha": HEAD, "ref": PR_BRANCH, "repo": {"id": REPO_ID}},
            "base": {"ref": "main", "repo": {"id": REPO_ID}},
        }
        self.responses[f"{PR_RUNS}&status=success"] = {"workflow_runs": [self.responses[RUN].copy()]}

    def test_automatic_selection_resolves_the_successful_run_for_the_current_pr_head(self):
        self.open_pr()
        passed = self.responses[RUN]
        self.responses[PR_RUNS] = {"workflow_runs": [
            {**passed, "id": 2345, "run_number": 18, "head_branch": "another-pr",
             "pull_requests": [{"number": 87}]}, passed,
        ]}
        result = self.invoke("--pull-request", "42")
        self.assertEqual(result.returncode, 0, result.stderr)
        source = json.loads(result.stdout)
        self.assertEqual(source["commit"], HEAD)
        self.assertEqual(source["buildRunId"], 1234)
        self.assertEqual(source["artifactId"], 5678)
        self.assertFalse((self.root / "downloaded").exists())

    def test_newest_pr_ci_must_pass_before_automatic_signing(self):
        self.open_pr()
        passed = self.responses[RUN]
        for status, conclusion in (("completed", "failure"), ("in_progress", None)):
            with self.subTest(status=status, conclusion=conclusion):
                self.responses[PR_RUNS] = {"workflow_runs": [passed, {
                    **passed, "id": 2345, "run_number": 18,
                    "status": status, "conclusion": conclusion,
                }]}
                result = self.invoke("--pull-request", "42")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIsNone(json.loads(result.stdout))
                self.assertFalse((self.root / "downloaded").exists())

    def test_automatic_selection_can_sign_main_after_the_pr_closes(self):
        self.responses[PULL] = {"number": 42, "state": "closed"}
        self.responses[MAIN] = {"name": "main", "commit": {"sha": HEAD}}
        self.responses[RUN].update(event="push", head_branch="main", pull_requests=[])
        self.responses[MAIN_RUNS] = {"workflow_runs": [self.responses[RUN].copy()]}
        result = self.invoke("--main")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(json.loads(result.stdout)["artifactId"], 5678)
        self.assertFalse((self.root / "downloaded").exists())

    def test_automatic_selection_skips_a_closed_pull_request(self):
        self.responses[PULL] = {"number": 42, "state": "closed"}
        result = self.invoke("--pull-request", "42")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIsNone(json.loads(result.stdout))
        self.assertFalse((self.root / "downloaded").exists())

    def test_matching_build_artifact_is_staged(self):
        result = self.prepare()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual((self.root / "prepared" / APK).read_bytes(), b"built app fixture")
        receipt = json.loads((self.root / "prepared/source.json").read_text())
        self.assertEqual(receipt["commit"], HEAD)
        self.assertEqual(receipt["buildRunId"], 1234)
        self.assertEqual(receipt["artifactId"], 5678)

    def test_jvm_only_rerun_keeps_the_apk_from_the_original_attempt(self):
        self.responses[RUN]["run_attempt"] = 2
        self.responses[f"{RUN}/attempts/2/jobs"] = {"jobs": [{
            **APK_JOB, "name": "JVM unit tests", "run_attempt": 2,
        }]}
        self.responses[f"{RUN}/artifacts?name={ARTIFACT[:-1]}2"] = {"artifacts": []}

        result = self.prepare()
        self.assertEqual(result.returncode, 0, result.stderr)
        receipt = json.loads((self.root / "prepared/source.json").read_text())
        self.assertEqual(receipt["artifactId"], 5678)
        self.assertEqual(receipt["buildRunAttempt"], 1)
        self.assertEqual(receipt["verifiedRunAttempt"], 2)

    def test_newer_apk_job_requires_its_own_artifact(self):
        self.responses[RUN]["run_attempt"] = 2
        self.responses[f"{RUN}/attempts/2/jobs"] = {"jobs": [{**APK_JOB, "run_attempt": 2}]}
        self.responses[f"{RUN}/artifacts?name={ARTIFACT[:-1]}2"] = {"artifacts": []}

        result = self.prepare()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse((self.root / "downloaded").exists())

    def test_wrong_run_commit_is_rejected_before_artifact_download(self):
        result = self.prepare(head="b" * 40)
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse((self.root / "downloaded").exists())

    def test_artifact_from_a_different_run_is_rejected_before_download(self):
        self.responses[f"{RUN}/artifacts?name={ARTIFACT}"]["artifacts"][0]["workflow_run"]["id"] = 9
        result = self.prepare()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse((self.root / "downloaded").exists())

    def test_artifact_with_wrong_digest_never_reaches_signing(self):
        self.archive.write_bytes(b"wrong artifact content")
        result = self.prepare()
        self.assertNotEqual(result.returncode, 0)
        self.assertTrue((self.root / "downloaded").exists())
        self.assertFalse((self.root / "prepared" / APK).exists())


if __name__ == "__main__":
    unittest.main()
