#!/usr/bin/env python3
"""Reproduce the fixed-baseline Host evidence, never a product or Release PASS.

Linux/POSIX + Python 3.9+ + g++ with C++17 are required. No downloads, Android,
JNI execution, SMB, NAS, device operations, or sanitizer claims are performed.
Only the eleven byte-identical baseline inputs in source-inputs.json are accepted.
Builds and synthetic files live in a newly-created private temporary directory.
"""
from pathlib import Path
import argparse
import datetime
import hashlib
import json
import os
import shlex
import subprocess
import tempfile

BASELINE = "ccba27f067d138cd4b6b9cd92bc27125f8aa723f"
JNI = "github/mpv-android/app/src/main/jni"
CPP_TEST = "github/mpv-android/app/src/test/cpp"
SOURCE_PATHS = (
    f"{JNI}/archive_volume_transaction.cpp",
    f"{JNI}/archive_volume_transaction.h",
    f"{JNI}/archive_transaction.h",
    f"{JNI}/archive_smb_io.h",
    f"{JNI}/archive_utf8.h",
    f"{JNI}/archive_transaction.cpp",
    f"{JNI}/archive_sha256.cpp",
    f"{JNI}/archive_sha256.h",
    f"{JNI}/archive_extract.h",
    f"{JNI}/smb_directory_handle_guard.h",
    f"{CPP_TEST}/archive_volume_transaction_test.cpp",
)
HERE = Path(__file__).resolve().parent
REPO = next((p for p in HERE.parents if (p / SOURCE_PATHS[0]).is_file()), None)
if REPO is None:
    raise SystemExit("Run this evidence script from its location inside redroid_player.")
EVIDENCE = HERE.relative_to(REPO).as_posix()


def identity(path):
    data = path.read_bytes()
    return {
        "size": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "git_blob": hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest(),
    }


def verify_sources(manifest):
    if manifest["baseline"] != BASELINE:
        raise SystemExit("BASELINE_MISMATCH: this detector only accepts the documented fixed baseline.")
    if tuple(row["path"] for row in manifest["repository_inputs"]) != SOURCE_PATHS:
        raise SystemExit("INPUT_MANIFEST_MISMATCH: expected the exact eleven baseline inputs.")
    checked = []
    for row in manifest["repository_inputs"]:
        actual = identity(REPO / row["path"])
        if any(actual[key] != row[key] for key in ("size", "sha256", "git_blob")):
            raise SystemExit("BASELINE_MISMATCH: " + row["path"])
        checked.append({"path": row["path"], **actual, "match": True})
    return checked


def execute(argv, env=None):
    try:
        done = subprocess.run(argv, cwd=REPO, env=env, text=True, capture_output=True, timeout=60)
        return {"argv": argv, "shell_command": shlex.join(argv), "exit_code": done.returncode,
                "stdout": done.stdout, "stderr": done.stderr}
    except (OSError, subprocess.TimeoutExpired) as error:
        return {"argv": argv, "shell_command": shlex.join(argv), "exit_code": None,
                "stdout": "", "stderr": str(error), "status": "INFRASTRUCTURE_FAILURE"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, help="New result directory; default is a fresh temporary directory.")
    args = parser.parse_args()
    manifest = json.loads((HERE / "source-inputs.json").read_text())
    verified_before = verify_sources(manifest)
    output = args.output_dir.resolve() if args.output_dir else Path(
        tempfile.mkdtemp(prefix="redroid-archive-probe-results-"))
    output.mkdir(parents=True, exist_ok=True)
    json_path = output / "portable-host-results.json"
    log_path = output / "portable-host-results.log"
    if json_path.exists() or log_path.exists():
        raise SystemExit("Refusing to overwrite earlier evidence; choose a new --output-dir.")
    result = {
        "baseline": BASELINE,
        "branch_at_audit": manifest["branch_at_audit"],
        "run_kind": "PORTABLE_RERUN",
        "created_utc_from_host_clock": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "working_directory": str(REPO),
        "scope": "Host local-file fixture + unmodified production transaction C++; no Android, JNI execution, SMB, NAS, device, sanitizer or release verification",
        "interpretation": "EXPECTED_DEFECT_OBSERVED means the detector observed incorrect product behavior; it is not product PASS",
        "repository_inputs_before": verified_before,
        "evidence_inputs": [
            {"path": str((HERE / name).relative_to(REPO)), **identity(HERE / name)}
            for name in ("source-inputs.json", "archive_foreign_temp_probe.cpp",
                         "archive_replaced_temp_probe.cpp", "run-host-probes.py")
        ],
        "compiler": execute(["g++", "--version"]),
        "cases": [],
    }
    common = ["g++", "-std=c++17", "-Wall", "-Wextra", "-Werror", "-O0", "-g",
              "-I", JNI, "-I", CPP_TEST]
    with tempfile.TemporaryDirectory(prefix="redroid-archive-probe-work-") as workspace:
        work = Path(workspace)
        fixtures = work / "fixtures"
        fixtures.mkdir()
        env = os.environ.copy()
        env["TMPDIR"] = str(fixtures)
        specs = [
            ("existing_volume_suite",
             [f"{CPP_TEST}/archive_volume_transaction_test.cpp", f"{JNI}/archive_volume_transaction.cpp"],
             [], "HOST_ONLY_PASS", ""),
            ("unowned_planned_temp",
             [f"{EVIDENCE}/archive_foreign_temp_probe.cpp", f"{JNI}/archive_volume_transaction.cpp"],
             [], "EXPECTED_DEFECT_OBSERVED",
             "prepared=0 exclusive_create=7 before=1 after=0 aborted=7 residuals=0\n"),
            ("replacement_after_close",
             [f"{EVIDENCE}/archive_replaced_temp_probe.cpp", f"{JNI}/archive_transaction.cpp",
              f"{JNI}/archive_sha256.cpp"],
             ["-ffunction-sections", "-fdata-sections", "-Wl,--gc-sections"],
             "EXPECTED_DEFECT_OBSERVED",
             "prepared=0 replacement_injected=1 foreign_after=0 owned_after=1 aborted=12 residuals=0\n"),
        ]
        for name, sources, options, expected_status, expected_stdout in specs:
            binary = work / name
            build = execute(common + options + sources + ["-o", str(binary)])
            case = {"name": name, "build": build, "expected_stdout": expected_stdout}
            if build["exit_code"] != 0:
                case["status"] = "BUILD_FAILED"
            else:
                run = execute([str(binary)], env=env)
                run["environment_override"] = {"TMPDIR": str(fixtures)}
                run["shell_command"] = "TMPDIR=" + shlex.quote(str(fixtures)) + " " + run["shell_command"]
                case["run"] = run
                case["status"] = expected_status if (
                    run["exit_code"] == 0 and run["stdout"] == expected_stdout
                ) else "UNEXPECTED_RESULT"
            result["cases"].append(case)
        result["temporary_build_and_fixture_directory"] = workspace
    result["temporary_build_and_fixture_directory_removed"] = True
    result["repository_inputs_after"] = verify_sources(manifest)
    result["all_repository_inputs_unchanged"] = (
        result["repository_inputs_before"] == result["repository_inputs_after"])
    result["success_means_evidence_reproduced_only"] = all(
        row["status"] in ("HOST_ONLY_PASS", "EXPECTED_DEFECT_OBSERVED") for row in result["cases"])
    json_path.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    lines = [
        "BASELINE " + BASELINE,
        "PORTABLE_RERUN; original evidence is retained separately.",
        "HOST ONLY; EXPECTED_DEFECT_OBSERVED IS NOT PRODUCT OR RELEASE PASS.",
        "WORKING_DIRECTORY " + str(REPO),
        "All eleven source inputs verified before and after execution.",
        "$ " + result["compiler"]["shell_command"],
        "compiler_exit=" + str(result["compiler"]["exit_code"]),
        result["compiler"]["stdout"], result["compiler"]["stderr"], "",
    ]
    for row in result["cases"]:
        lines += [row["name"] + ": " + row["status"], "$ " + row["build"]["shell_command"],
                  "build_exit=" + str(row["build"]["exit_code"]),
                  row["build"]["stdout"], row["build"]["stderr"]]
        if "run" in row:
            lines += ["$ " + row["run"]["shell_command"], "run_exit=" + str(row["run"]["exit_code"]),
                      row["run"]["stdout"], row["run"]["stderr"]]
        lines.append("")
    log_path.write_text("\n".join(lines))
    print(json.dumps({"baseline": BASELINE, "run_kind": "PORTABLE_RERUN",
                      "verified_inputs_before_and_after": len(verified_before),
                      "cases": [{"name": row["name"], "status": row["status"]} for row in result["cases"]],
                      "json": str(json_path), "log": str(log_path)}, ensure_ascii=False, indent=2))
    return 0 if result["success_means_evidence_reproduced_only"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

