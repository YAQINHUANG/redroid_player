#!/usr/bin/env python3
"""仅测试08入口的身份/拒绝/进程控制；不运行mpv或构建。"""

import argparse
from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
import importlib.util
import json
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import threading
import time
import unittest
from unittest import mock


DIRECTORY = Path(__file__).absolute().parent
PROJECT = DIRECTORY.parents[4]
OUTPUT = None


def load(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


controller = load("controlled_root_controller", DIRECTORY / "root_execute_step.py")
supervisor = load("controlled_root_supervisor", DIRECTORY / "root_owned_action.py")
runner = load("controlled_core_runner", PROJECT / controller.RUNNER_REL)


def save(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


class FixtureTests(unittest.TestCase):
    def setUp(self):
        self.project = OUTPUT / self._testMethodName / "project"
        self.scope = self.project / controller.SCOPE_REL
        self.root = OUTPUT / self._testMethodName / "owned08"
        self.scope.mkdir(parents=True)
        self.original = json.loads((DIRECTORY / "source-lock-07-before-08-v1.json").read_text(encoding="utf-8-sig"))
        for relative in (controller.HELPER_REL, controller.RUNNER_REL, controller.C_REL,
                         controller.CONTROLLER_REL, controller.SUPERVISOR_REL, *controller.PATCH_RELS):
            destination = self.project / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(PROJECT / relative, destination)
        archive = self.scope / "source-lock-07-before-08-v1.json"
        # 快照副本只供控制夹具，不改变真实保护快照。
        shutil.copyfile(DIRECTORY / "source-lock-07-before-08-v1.json", archive)
        self.patches = [mock.patch.object(controller, "metadata_view_gate"), mock.patch.multiple(controller, PROJECT=self.project, EXPECTED_PROJECT=self.project,
                                          SCOPE=self.scope, ROOT=self.root),
                        mock.patch.multiple(runner, PROJECT=self.project, ASSETS=self.project / "build_assets/mpv_seek_completion",
                                            CANDIDATE=self.project / controller.C_REL, CORE08_ROOT=self.root),
                        mock.patch.object(runner, "load_core08_controller", return_value=controller)]
        for patch in self.patches:
            patch.start()
            self.addCleanup(patch.stop)
        self.lock = json.loads(json.dumps(self.original))
        self.lock["ownedRoots"] = {"windows": controller.WINDOWS_ROOT, "wsl": str(self.root)}
        self.lock["heavyExecution"]["goRecordFields"]["ownedRoot"] = str(self.root)
        self.lock['wslExistingAnchor'] = str(controller.WSL_PROJECT / 'tmp/data')
        for row in self.lock["productionInputs"]:
            if row["path"] in (controller.RUNNER_REL, controller.C_REL):
                row.update(controller.file_record(self.project / row["path"], row["path"]))
        save(self.project / controller.LOCK_REL, self.lock)

    def go(self, action="prepare-mpv"):
        value = {"status": "GO_CORE_S1_HEAVY", "freezeReference": controller.PARENT_FREEZE,
                 "supplementReference": controller.SUPPLEMENT, "ownedRoot": str(self.root),
                 "windowsRoot": controller.WINDOWS_ROOT, "allowedActions": [action],
                 "actionDeadlineSeconds": controller.BUDGETS[action],
                 "expiresUtc": (datetime.now(timezone.utc) + timedelta(seconds=controller.BUDGETS[action] + 600)).isoformat(),
                 "controllerPath": controller.CONTROLLER_REL, "supervisorPath": controller.SUPERVISOR_REL,
                 "controllerSha256": controller.digest(self.project / controller.CONTROLLER_REL),
                 "supervisorSha256": controller.digest(self.project / controller.SUPERVISOR_REL),
                 "inputIdentities": controller.input_identities(),
                 "sourceLockSha256": controller.digest(self.project / controller.LOCK_REL)}
        path = self.scope / ("root-" + action + "-go-v1.json")
        save(path, value)
        return path, value

    def completed(self):
        self.root.mkdir(parents=True)
        lock = self.lock
        save(self.root / "logs/mpv-export-receipt-v1.json", {"status": "PREPARATION_BASE_EXPORT_ONLY_PATCH_NOT_APPLIED",
             "freezeReference": controller.PARENT_FREEZE, "commit": lock["mpv"]["commit"]})
        sources = {name: {"entries": []} for name in lock["sourceDirectories"].values()}
        sources["mpv"]["commit"] = lock["mpv"]["commit"]
        save(self.root / "logs/materialized-sources-v1.json", {"status": "MATERIALIZED_PATCHED_NOT_BUILT",
             "freezeReference": controller.PARENT_FREEZE, "patches": lock["patches"], "originalSourceUnchanged": True,
             "sources": sources})
        library = self.root / "prefix/lib/libmpv.so.2.5.0"
        library.parent.mkdir(parents=True)
        library.write_bytes(b"CONTROL_FIXTURE_NOT_A_BUILT_LIBRARY")
        save(self.root / "logs/build-receipt-v1.json", {"status": "BUILT_LINKED_BEHAVIOR_NOT_RUN",
             "freezeReference": controller.PARENT_FREEZE, "library": str(library),
             "librarySha256": controller.digest(library), "sourcesReceipt": str(self.root / "logs/materialized-sources-v1.json"),
             "originalSourceUnchanged": True})
        inputs = controller.input_identities()
        artifacts = controller.linux_artifacts("build")
        previous = None
        for action in controller.ACTIONS:
            path, go = self.go(action)
            if previous:
                go["predecessorBindingSha256"] = previous
                save(path, go)
            folder = controller.action_output(action)
            action_artifacts = controller.linux_artifacts(action)
            result = {"status": "PASS", "ownedTerminal": "GONE", "subreaper": True, "helperExit": 0,
                      "firstCause": None, "uncertainty": [], "inputIdentities": inputs,
                      "goSha256": controller.digest(path), "controllerSha256": go["controllerSha256"],
                      "supervisorSha256": go["supervisorSha256"], "artifacts": action_artifacts,
                      "helperPid": 222, "processes": [{"pid": 222, "starttime": 444}], "groups": [[222, 222]],
                      "reaped": [{"pid": 222, "exitCode": 0}],
                      "goneProof": {"liveOwned": [], "groupMembers": {"222:222": []}, "helperReaped": True}}
            result.update(monotonicStart=10, monotonicEnd=10.3, monotonicDeadline=10 + controller.BUDGETS[action],
                          helperCompletedMonotonic=10.1, firstGoneMonotonic=10.2, deadlineSeconds=controller.BUDGETS[action])
            result['postResources'] = {'availableMemoryBytes': 8 * controller.GIB,
                'ownedDiskFreeBytes': 30 * controller.GIB, 'projectDiskFreeBytes': 30 * controller.GIB,
                'ext4RootFreeBytes': 30 * controller.GIB, 'observedMonotonic': 22}
            result["postcheck"] = {"inputIdentities": inputs, "goSha256": controller.digest(path),
                                   "controllerSha256": go["controllerSha256"], "supervisorSha256": go["supervisorSha256"]}
            result_path = folder / "supervisor-result.json"
            save(result_path, result)
            step = {"action": action, "status": "PASS", "ownedTerminal": "GONE", "helperExit": 0,
                    "outerExit": 0, "inputIdentities": inputs, "controllerSha256": go["controllerSha256"],
                    "supervisorSha256": go["supervisorSha256"], "helperConsumedGo": action != "prepare-mpv",
                    "actionDeadlineSeconds": controller.BUDGETS[action], "elapsedSeconds": 1,
                    "startedUtc": datetime.now(timezone.utc).isoformat(), "artifacts": action_artifacts,
                    "go": controller.file_record(path, controller.SCOPE_REL + "/" + path.name),
                    "supervisorResult": controller.file_record(result_path, result_path.relative_to(self.project).as_posix())}
            step['postResources'] = {'wsl': dict(result['postResources']),
                'windows': {'availableMemoryBytes': 8 * controller.GIB, 'dFreeBytes': 30 * controller.GIB,
                            'eFreeBytes': 30 * controller.GIB, 'vhdxHostFreeBytes': 30 * controller.GIB,
                            'observedMonotonic': 22}}
            step["postcheck"] = result["postcheck"]
            step["processObservations"] = [{"phase": phase, "timedOut": False, "exitCode": 0,
                "outputErrors": [], "observationStart": 20, "observationDeadline": 20 + seconds,
                "observationSeconds": seconds, "terminalObservedMonotonic": 21}
                for phase, seconds in (("action", controller.BUDGETS[action] + 60), ("artifact-recheck", 30))]
            save(folder / "step-binding-v1.json", step)
            previous = controller.digest(folder / "step-binding-v1.json")
        binding = {"status": "PASS_CORE08_BUILD_BOUND_NOT_BEHAVIOR", "freezeReference": controller.PARENT_FREEZE,
                   "supplementReference": controller.SUPPLEMENT, "ownedRoot": str(self.root),
                   "windowsRoot": controller.WINDOWS_ROOT, "inputIdentities": inputs,
                   "controller": controller.file_record(self.project / controller.CONTROLLER_REL, controller.CONTROLLER_REL),
                   "supervisor": controller.file_record(self.project / controller.SUPERVISOR_REL, controller.SUPERVISOR_REL),
                   "artifacts": artifacts, "lockTransition": controller.lock_transition()}
        binding["actions"] = [{"action": action, **controller.file_record(controller.action_output(action) / "step-binding-v1.json",
                               controller.SCOPE_REL + "/actions/" + action + "-v1/step-binding-v1.json")} for action in controller.ACTIONS]
        save(self.scope / "build-binding-v1.json", binding)
        return {"supplementReference": controller.SUPPLEMENT, "buildReceipt": "logs/build-receipt-v1.json", "sourceLockSha256": inputs[controller.LOCK_REL]["sha256"],
                "buildBinding": controller.SCOPE_REL + "/build-binding-v1.json",
                "buildBindingSha256": controller.digest(self.scope / "build-binding-v1.json"),
                "controllerPath": controller.CONTROLLER_REL, "supervisorPath": controller.SUPERVISOR_REL,
                "controllerSha256": binding["controller"]["sha256"], "supervisorSha256": binding["supervisor"]["sha256"],
                "buildReceiptSha256": artifacts["buildReceipt"]["sha256"],
                "sourcesReceiptSha256": artifacts["sourcesReceipt"]["sha256"], "librarySha256": artifacts["library"]["sha256"]}

    def test_lock_exact_eight_scalars(self):
        self.assertEqual(len(controller.lock_transition()["changedScalars"]), 8)

    def test_lock_extra_field_rejected(self):
        self.lock["extra"] = True
        save(self.project / controller.LOCK_REL, self.lock)
        with self.assertRaisesRegex(RuntimeError, "八个"):
            controller.lock_transition()

    def test_lock_type_change_rejected(self):
        self.lock["schemaVersion"] = True
        save(self.project / controller.LOCK_REL, self.lock)
        with self.assertRaises(RuntimeError):
            controller.lock_transition()

    def test_valid_single_action_go(self):
        path, go = self.go()
        self.assertEqual(controller.validate_go(path, "prepare-mpv")[0], go)

    def test_go_wrong_script_rejected(self):
        path, go = self.go()
        go["supervisorSha256"] = "0" * 64
        save(path, go)
        with self.assertRaisesRegex(RuntimeError, "控制器/监督器"):
            controller.validate_go(path, "prepare-mpv")

    def test_go_wrong_root_rejected(self):
        path, go = self.go()
        go["ownedRoot"] = str(runner.CORE06_ROOT)
        save(path, go)
        with self.assertRaises(RuntimeError):
            controller.validate_go(path, "prepare-mpv")

    def test_go_multiple_actions_rejected(self):
        path, go = self.go()
        go["allowedActions"].append("build")
        save(path, go)
        with self.assertRaises(RuntimeError):
            controller.validate_go(path, "prepare-mpv")

    def test_go_short_expiry_rejected(self):
        path, go = self.go()
        go["expiresUtc"] = (datetime.now(timezone.utc) + timedelta(seconds=900)).isoformat()
        save(path, go)
        with self.assertRaisesRegex(RuntimeError, "有效窗"):
            controller.validate_go(path, "prepare-mpv")

    def test_go_rebind_rejected(self):
        path, go = self.go()
        go["testOnlyRebindMode"] = "old"
        save(path, go)
        with self.assertRaisesRegex(RuntimeError, "重绑"):
            controller.validate_go(path, "prepare-mpv")

    def test_go_arbitrary_path_rejected(self):
        path, _ = self.go()
        with self.assertRaisesRegex(RuntimeError, "固定Go"):
            controller.validate_go(path.with_name("other.json"), "prepare-mpv")

    def test_input_change_rejected(self):
        path, _ = self.go()
        with (self.project / controller.RUNNER_REL).open("a") as stream:
            stream.write("\n")
        with self.assertRaisesRegex(RuntimeError, "生产输入"):
            controller.validate_go(path, "prepare-mpv")

    def test_previous_unknown_blocks_next(self):
        save(controller.action_output("prepare-mpv") / "step-binding-v1.json", {"status": "UNKNOWN_BLOCK_NEXT_HEAVY"})
        with self.assertRaises(RuntimeError):
            controller.check_predecessor("materialize-deps")

    def test_completed_predecessors_accepted(self):
        self.completed()
        controller.check_predecessor("materialize-deps")
        controller.check_predecessor("build")

    def test_predecessor_missing_postcheck_rejected(self):
        self.completed()
        path = controller.action_output("prepare-mpv") / "step-binding-v1.json"
        step = controller.read_json(path)
        del step["postcheck"]
        save(path, step)
        with self.assertRaisesRegex(RuntimeError, "动作后身份"):
            controller.check_predecessor("materialize-deps")

    @unittest.skipUnless(sys.platform == "linux", "前序Linux产物重核在Linux执行")
    def test_predecessor_artifact_change_rejected(self):
        self.completed()
        with (self.root / "logs/mpv-export-receipt-v1.json").open("a") as stream:
            stream.write("\n")
        with self.assertRaisesRegex(RuntimeError, "前序产物"):
            controller.check_predecessor("materialize-deps")

    def test_prepare_go_not_passed_to_helper(self):
        path, _ = self.go()
        self.assertNotIn("--heavy-go", controller.helper_command("prepare-mpv", path))
        self.assertIn("--heavy-go", controller.helper_command("build", path))

    def test_wsl_python_command_uses_root_identity(self):
        self.assertEqual(controller.wsl_root_python("-B", "-u", "script.py"),
                         ["wsl.exe", "-d", "Ubuntu", "--user", "root", "--exec",
                          "/usr/bin/python3", "-B", "-u", "script.py"])

    def test_runner_legal_bound_chain(self):
        go = self.completed()
        receipt, library = runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])
        self.assertEqual(receipt["librarySha256"], controller.digest(library))

    def test_runner_old_receipt_rejected(self):
        go = self.completed()
        go["buildReceipt"] = "logs/build-receipt-no-load-coupling-v1.json"
        with self.assertRaisesRegex(RuntimeError, "固定普通receipt"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_arbitrary_root_rejected(self):
        with self.assertRaisesRegex(RuntimeError, "任意owned"):
            runner.validated_build_receipt(self.root / "arbitrary", {}, {}, "x")

    def test_runner_rebind_rejected(self):
        go = self.completed()
        go["buildSourceLock"] = "old.json"
        with self.assertRaisesRegex(RuntimeError, "重绑"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_binding_tamper_rejected(self):
        go = self.completed()
        with (self.scope / "build-binding-v1.json").open("a") as stream:
            stream.write("\n")
        with self.assertRaisesRegex(RuntimeError, "binding摘要"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_source_receipt_changed_rejected(self):
        go = self.completed()
        with (self.root / "logs/materialized-sources-v1.json").open("a") as stream:
            stream.write("\n")
        with self.assertRaises(RuntimeError):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_library_changed_rejected(self):
        go = self.completed()
        (self.root / "prefix/lib/libmpv.so.2.5.0").write_bytes(b"DIFFERENT_CONTROL")
        with self.assertRaises(RuntimeError):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_go_script_mismatch_rejected(self):
        go = self.completed()
        go["controllerSha256"] = "0" * 64
        with self.assertRaisesRegex(RuntimeError, "控制脚本"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def changed_build_timing(self, go, **changes):
        folder = controller.action_output("build")
        result_path = folder / "supervisor-result.json"
        result = controller.read_json(result_path)
        result.update(changes)
        post_at = max(22, result["firstGoneMonotonic"] + 1)
        result["postResources"]["observedMonotonic"] = post_at
        save(result_path, result)
        step_path = folder / "step-binding-v1.json"
        step = controller.read_json(step_path)
        step["postResources"]["wsl"]["observedMonotonic"] = post_at
        step["postResources"]["windows"]["observedMonotonic"] = post_at
        step["supervisorResult"] = controller.file_record(result_path, result_path.relative_to(self.project).as_posix())
        save(step_path, step)
        binding_path = self.scope / "build-binding-v1.json"
        binding = controller.read_json(binding_path)
        binding["actions"][-1] = {"action": "build", **controller.file_record(step_path, step_path.relative_to(self.project).as_posix())}
        save(binding_path, binding)
        go["buildBindingSha256"] = controller.digest(binding_path)

    def test_runner_late_zero_gone_timing_rejected(self):
        go = self.completed()
        self.changed_build_timing(go, helperCompletedMonotonic=10 + controller.BUDGETS["build"],
                                  firstGoneMonotonic=11 + controller.BUDGETS["build"])
        with self.assertRaisesRegex(RuntimeError, "动作deadline"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    def test_runner_cleanup_window_cannot_extend_action_deadline(self):
        go = self.completed()
        self.changed_build_timing(go, deadlineSeconds=controller.BUDGETS["build"] + 60,
                                  monotonicDeadline=70 + controller.BUDGETS["build"])
        with self.assertRaisesRegex(RuntimeError, "动作deadline"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])

    @unittest.skipUnless(sys.platform == "linux", "链接控制在Linux执行")
    def test_runner_symlink_library_rejected(self):
        go = self.completed()
        library = self.root / "prefix/lib/libmpv.so.2.5.0"
        target = library.with_name("fixture-real")
        library.rename(target)
        library.symlink_to(target)
        with self.assertRaisesRegex(RuntimeError, "链接"):
            runner.validated_build_receipt(self.root, self.lock, go, go["sourceLockSha256"])


    def test_go_old_supplement_rejected(self):
        path, go = self.go()
        go['supplementReference'] = 'C5-CORE-S1-VO-TRACE-DRAIN-07-20261026-V1'
        save(path, go)
        with self.assertRaises(RuntimeError):
            controller.validate_go(path, 'prepare-mpv')

    def test_lock_wrong_anchor_rejected(self):
        self.lock['wslExistingAnchor'] = '/mnt/e/Qin/ai/redroid_player/tmp/data'
        save(self.project / controller.LOCK_REL, self.lock)
        with self.assertRaisesRegex(RuntimeError, 'anchor'):
            controller.lock_transition()

    def test_runner_mixed_07_root_rejected(self):
        old = Path('/home/huang/build/redroid_player-delivery-20261018-01/seek-completion-core-s1-20261023-07/host')
        with self.assertRaisesRegex(RuntimeError, '任意owned'):
            runner.validated_build_receipt(old, {}, {}, 'x')

    def test_go_old_freeze_rejected(self):
        path, go = self.go()
        go['freezeReference'] = 'C5-CORE-S1-VO-TRACE-DRAIN-07-20261026-V1'
        save(path, go)
        with self.assertRaises(RuntimeError):
            controller.validate_go(path, 'prepare-mpv')

    def test_runner_old_supplement_binding_rejected(self):
        go = self.completed()
        path = self.scope / 'build-binding-v1.json'
        binding = controller.read_json(path)
        binding['supplementReference'] = 'C5-CORE-S1-VO-TRACE-DRAIN-07-20261026-V1'
        save(path, binding)
        go['buildBindingSha256'] = controller.digest(path)
        with self.assertRaises(RuntimeError):
            runner.validated_build_receipt(self.root, self.lock, go, go['sourceLockSha256'])

    def test_runner_old_go_supplement_rejected(self):
        go = self.completed()
        go['supplementReference'] = 'C5-CORE-S1-VO-TRACE-DRAIN-07-20261026-V1'
        with self.assertRaisesRegex(RuntimeError, '补充冻结'):
            runner.validated_build_receipt(self.root, self.lock, go, go['sourceLockSha256'])

    def test_recovery_unclosed_stage_preparation_77_not_wire(self):
        for stage in ('WIRE_VALIDATE', 'UNIQUE_REPLY', 'BUSY_FIELDS', 'SUCCESS_FIELDS'):
            lines = ['RECOVERY_STAGE phase=' + stage + '_BEGIN probe=1 userdata=3',
                     'PREPARATION: event overflow or unexpected shutdown']
            self.assertIsNone(runner.recovery_failure(lines, 77))

    def test_recovery_unclosed_stage_signal_exit_not_wire(self):
        for code in (-9, -15):
            for stage in ('WIRE_VALIDATE', 'UNIQUE_REPLY', 'BUSY_FIELDS', 'SUCCESS_FIELDS'):
                lines = ['RECOVERY_STAGE phase=' + stage + '_BEGIN probe=1 userdata=3']
                self.assertIsNone(runner.recovery_failure(lines, code))

def main():
    global OUTPUT
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run-id", required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,63}", args.run_id):
        raise RuntimeError("控制输出run-id不合法")
    OUTPUT = DIRECTORY / "controls" / args.run_id
    OUTPUT.mkdir(parents=True, exist_ok=False)
    suite = unittest.defaultTestLoader.loadTestsFromModule(sys.modules[__name__])
    result = unittest.TextTestRunner(verbosity=2, failfast=True).run(suite)
    summary = {"status": "PASS_CONTROL_FIXTURES_ONLY" if result.wasSuccessful() else "FAILED_CONTROLS",
               "testsRun": result.testsRun, "failures": len(result.failures), "errors": len(result.errors),
               "skipped": len(result.skipped), "build": "NOT_RUN", "mpvBehavior": "NOT_RUN"}
    save(OUTPUT / "summary.json", summary)
    print(json.dumps(summary))
    return 0 if result.wasSuccessful() else 1


if __name__ == "__main__":
    sys.exit(main())
