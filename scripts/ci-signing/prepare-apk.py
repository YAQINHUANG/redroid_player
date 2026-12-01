#!/usr/bin/env python3
"""Resolve and stage the immutable APK for a Redroid Player CI run."""

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path


REPOSITORY = "YAQINHUANG/redroid_player"
REPOSITORY_ID = 1329596598
API = f"repos/{REPOSITORY}/actions"
CI_WORKFLOW = ".github/workflows/ci.yml"
APK = "redroid-player-x86_64-unsigned.apk"
APK_JOB = "Build unsigned APK (x86_64)"
MAX_APK_BYTES = 256 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def query(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", endpoint]))


def sha256(path):
    with path.open("rb") as data:
        return hashlib.file_digest(data, "sha256").hexdigest()


def apk_job_attempt(run_endpoint, run):
    latest_attempt = run["run_attempt"]
    require(type(latest_attempt) is int and latest_attempt > 0, "Build run attempt is invalid")
    for attempt in range(latest_attempt, 0, -1):
        jobs = query(f"{run_endpoint}/attempts/{attempt}/jobs")["jobs"]
        matching = [job for job in jobs if job["name"] == APK_JOB and job["run_attempt"] == attempt]
        if not matching:
            continue
        require(len(matching) == 1, "Expected one APK job in its producing attempt")
        job = matching[0]
        require(job["run_id"] == run["id"] and job["head_sha"] == run["head_sha"] and
                job["status"] == "completed" and job["conclusion"] == "success",
                "The latest APK job must have succeeded for the requested commit")
        return attempt
    raise ValueError("No successful APK job was found for this build run")


def select_artifact(run_id, head_sha):
    require(run_id is not None and run_id > 0 and head_sha is not None and
            re.fullmatch(r"[0-9a-f]{40}", head_sha),
            "Provide a positive run ID and a full lowercase Git commit SHA")
    run_endpoint = f"{API}/runs/{run_id}"
    run = query(run_endpoint)
    require(run["id"] == run_id and run["head_sha"] == head_sha,
            "Build run does not match the requested commit")
    require(run["repository"]["id"] == run["head_repository"]["id"] == REPOSITORY_ID and
            run["path"] == CI_WORKFLOW and
            (run["event"] == "pull_request" or
             (run["event"] in ("push", "workflow_dispatch") and run["head_branch"] == "main")),
            "Build run is outside the signing source policy")
    require(run["status"] == "completed" and run["conclusion"] == "success",
            "Build run must have completed successfully")
    attempt = apk_job_attempt(run_endpoint, run)

    name = f"redroid-player-x86_64-unsigned-{head_sha}-{attempt}"
    matches = query(f"{run_endpoint}/artifacts?name={name}")["artifacts"]
    require(len(matches) == 1 and matches[0]["name"] == name,
            "Expected one unsigned APK artifact for this build attempt")
    artifact = matches[0]
    source = artifact["workflow_run"]
    require(artifact["expired"] is False and source["id"] == run_id and
            source["head_sha"] == head_sha and
            source["repository_id"] == source["head_repository_id"] == REPOSITORY_ID,
            "Artifact does not belong to the requested build run")
    artifact_id = artifact["id"]
    digest = artifact["digest"]
    require(type(artifact_id) is int and artifact_id > 0 and
            re.fullmatch(r"sha256:[0-9a-f]{64}", digest),
            "Artifact ID or GitHub digest is invalid")
    return {
        "repository": REPOSITORY, "commit": head_sha, "buildRunId": run_id, "buildRunAttempt": attempt,
        "verifiedRunAttempt": run["run_attempt"],
        "artifactId": artifact_id, "artifactSha256": digest.removeprefix("sha256:"),
    }


def newest_passed_artifact(head, event, branch, pr_number=None):
    require(re.fullmatch(r"[0-9a-f]{40}", head), "Build source has an invalid Git commit SHA")
    builds = query(f"{API}/runs?head_sha={head}&event={event}")["workflow_runs"]
    candidates = []
    for run in builds:
        if (run["path"] != CI_WORKFLOW or run["head_sha"] != head or run["event"] != event or
                run["head_branch"] != branch or
                (run["head_repository"] or {}).get("id") != REPOSITORY_ID):
            continue
        pull_numbers = {pull["number"] for pull in run["pull_requests"]}
        if pr_number is not None and pull_numbers and pr_number not in pull_numbers:
            continue
        candidates.append(run)

    latest = max(candidates, key=lambda run: run["run_number"], default=None)
    if latest is None or latest["status"] != "completed" or latest["conclusion"] != "success":
        return None
    if pr_number is not None and not any(pull["number"] == pr_number for pull in latest["pull_requests"]):
        return None
    return select_artifact(latest["id"], head)


def discover_artifact(pr_number):
    require(pr_number > 0, "Provide a positive pull request number")
    pull = query(f"repos/{REPOSITORY}/pulls/{pr_number}")
    require(pull["number"] == pr_number, "Pull request does not match the configured number")
    if pull["state"] != "open":
        return None
    require(pull["base"]["ref"] == "main" and
            pull["base"]["repo"]["id"] == pull["head"]["repo"]["id"] == REPOSITORY_ID,
            "Automatic signing requires a same-repository pull request targeting main")
    return newest_passed_artifact(pull["head"]["sha"], "pull_request", pull["head"]["ref"], pr_number)


def discover_main_artifact():
    branch = query(f"repos/{REPOSITORY}/branches/main")
    require(branch["name"] == "main", "Branch metadata does not match main")
    return newest_passed_artifact(branch["commit"]["sha"], "push", "main")


def prepare(source, output):
    require(not output.exists() and not output.is_symlink(), "Signing input directory already exists")

    with tempfile.TemporaryDirectory(dir=output.parent) as directory:
        work = Path(directory)
        archive_path = work / "build.zip"
        with archive_path.open("xb") as archive_file:
            subprocess.run(["gh", "api", f"{API}/artifacts/{source['artifactId']}/zip"],
                           stdout=archive_file, check=True)
        require(sha256(archive_path) == source["artifactSha256"], "Downloaded artifact SHA-256 mismatch")
        staged = work / "prepared"
        staged.mkdir()
        apk = staged / APK
        with zipfile.ZipFile(archive_path) as archive:
            entries = archive.infolist()
            require(len(entries) == 1 and entries[0].filename == APK and
                    0 < entries[0].file_size <= MAX_APK_BYTES,
                    "Expected an artifact containing one x86_64 APK")
            with archive.open(entries[0]) as content, apk.open("xb") as target:
                shutil.copyfileobj(content, target)
        source["unsignedApkSha256"] = sha256(apk)
        (staged / "source.json").write_text(json.dumps(source, indent=2) + "\n", encoding="utf-8")
        staged.rename(output)
    print(f"Verified build {source['buildRunId']}, run attempt {source['verifiedRunAttempt']}, "
          f"commit {source['commit']}, "
          f"APK attempt {source['buildRunAttempt']}, artifact {source['artifactId']}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    selection = parser.add_mutually_exclusive_group(required=True)
    selection.add_argument("--run-id", type=int)
    selection.add_argument("--pull-request", type=int)
    selection.add_argument("--main", action="store_true")
    parser.add_argument("--head-sha")
    parser.add_argument("--artifact-id", type=int, help="Require the previously resolved artifact ID")
    parser.add_argument("--output", type=Path, help="Stage the APK. Omit to print its metadata.")
    args = parser.parse_args()
    try:
        require(args.head_sha is None or args.run_id is not None, "Specify a commit only with a run ID")
        if args.pull_request is not None:
            source = discover_artifact(args.pull_request)
        elif args.main:
            source = discover_main_artifact()
        else:
            source = select_artifact(args.run_id, args.head_sha)
        if args.artifact_id is not None:
            require(source is not None and source["artifactId"] == args.artifact_id,
                    "The resolved signing artifact has changed")
        if args.output is None:
            print(json.dumps(source))
        else:
            require(source is not None, "The newest CI run has not passed for the current source")
            prepare(source, args.output)
    except (KeyError, OSError, TypeError, ValueError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        print(f"Signing input rejected: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
