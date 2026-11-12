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


class ProcessControls(unittest.TestCase):
    def folder(self):
        path = OUTPUT / self._testMethodName
        path.mkdir()
        return path

    def test_resource_rejections(self):
        good = {"availableMemoryBytes": 8 * controller.GIB, "dFreeBytes": 30 * controller.GIB,
                "eFreeBytes": 30 * controller.GIB, "vhdxHostFreeBytes": 30 * controller.GIB}
        controller.check_windows_resources(good)
        for key in good:
            bad = dict(good, **{key: 0})
            with self.assertRaises(RuntimeError):
                controller.check_windows_resources(bad)
        with self.assertRaises(RuntimeError):
            controller.check_linux_resources({"availableMemoryBytes": 3 * controller.GIB,
                                             "ownedDiskFreeBytes": 30 * controller.GIB, "projectDiskFreeBytes": 30 * controller.GIB, "ext4RootFreeBytes": 30 * controller.GIB})

    def test_heavy_exact_names(self):
        self.assertFalse(controller.is_heavy("cc-switch.exe", "cc-switch"))
        self.assertTrue(controller.is_heavy("cc.exe", "cc test.c"))
        self.assertTrue(controller.is_heavy("python.exe", "python materialize_and_build.py build"))
        self.assertTrue(controller.is_heavy("wsl.exe", 'wsl -d Ubuntu --exec /usr/bin/python3 -B -u "/x/root_owned_action.py"'))
        self.assertTrue(controller.is_heavy("wsl.exe", "wsl --exec python3 /x/root_execute_step.py"))
        for command in ("wsl --list", "wsl --exec echo root_owned_action.py",
                        'wsl --exec bash -lc "echo /x/root_owned_action.py"',
                        "wsl --exec python3 /x/root_owned_action.py.bak"):
            self.assertFalse(controller.is_heavy("wsl.exe", command), command)

    def outer_wait_control(self, phase, delayed_result=False):
        folder = self.folder()
        result_path = folder / "controlled-result.json"
        code = "import pathlib,time;time.sleep(.25);" + (
            "pathlib.Path(" + repr(str(result_path)) + ").write_text('{\"status\":\"PASS\"}');" if delayed_result else "") + "print('ORIGINAL_SESSION_OUTPUT',flush=True)"
        held = threading.Event()
        released = []
        record = {"status": "UNKNOWN_BLOCK_NEXT_HEAVY"}
        observation = []
        errors = []

        @contextmanager
        def lease():
            held.set()
            try:
                yield
            finally:
                released.append(True)
                held.clear()

        with (folder / "stdout.log").open("xb") as stdout, (folder / "stderr.log").open("xb") as stderr:
            process = subprocess.Popen([sys.executable, "-c", code], stdout=stdout, stderr=stderr)
            original_pid = process.pid

            def run():
                try:
                    with lease():
                        observation.append(controller.observe_process(process, .03, folder, phase, record,
                            {"stdout": folder / "stdout.log", "stderr": folder / "stderr.log"},
                            terminal=(lambda: result_path.exists()) if delayed_result else None))
                except BaseException as error:
                    errors.append(repr(error))

            with mock.patch.object(controller, "OBSERVER_POLL_SECONDS", .01), \
                    mock.patch.object(controller, "OBSERVER_HEARTBEAT_SECONDS", .02), \
                    mock.patch.object(controller.subprocess, "Popen", side_effect=AssertionError("观察器禁止重复启动")) as new_spawns:
                thread = threading.Thread(target=run)
                thread.start()
                until = time.monotonic() + 2
                while "firstCause" not in record and time.monotonic() < until:
                    time.sleep(.005)
                self.assertIn("firstCause", record)
                self.assertIsNone(process.poll())
                self.assertTrue(thread.is_alive() and held.is_set())
                self.assertEqual(released, [])
                thread.join(3)
                new_spawns.assert_not_called()
        self.assertFalse(thread.is_alive())
        self.assertEqual(errors, [])
        self.assertEqual(released, [True])
        self.assertEqual(process.pid, original_pid)
        self.assertEqual((observation[0]["processIdentity"]["pid"], observation[0]["exitCode"]), (original_pid, 0))
        self.assertTrue(observation[0]["timedOut"])
        self.assertEqual(record["firstCause"]["type"], "OUTER_OBSERVATION_TIMEOUT")
        self.assertEqual(record["status"], "UNKNOWN_BLOCK_NEXT_HEAVY")
        save(folder / "result.json", {"record": record, "observation": observation[0],
             "samePopenPid": original_pid, "spawnCount": 1, "leaseReleasedOnlyAfterExit": True,
             "observerNewSpawnCalls": new_spawns.call_count,
             "eventualControlResult": controller.read_json(result_path) if delayed_result else None})

    def test_outer_timeout_keeps_original_popen_and_mutex(self):
        self.outer_wait_control("action", delayed_result=True)

    def test_artifact_timeout_keeps_original_popen(self):
        self.outer_wait_control("artifact-recheck")

    def test_outer_exit_still_waits_for_late_result(self):
        folder = self.folder()
        result_path = folder / "controlled-result.json"
        held = threading.Event()
        record, observations = {}, []
        with (folder / "stdout.log").open("xb") as stdout, (folder / "stderr.log").open("xb") as stderr:
            process = subprocess.Popen([sys.executable, "-c", "print('EXIT_BEFORE_RESULT',flush=True)"], stdout=stdout, stderr=stderr)

            def run():
                held.set()
                observations.append(controller.observe_process(process, .03, folder, "action", record,
                    {"stdout": folder / "stdout.log", "stderr": folder / "stderr.log"}, terminal=lambda: result_path.exists()))
                held.clear()

            with mock.patch.object(controller, "OBSERVER_POLL_SECONDS", .01), \
                    mock.patch.object(controller, "OBSERVER_HEARTBEAT_SECONDS", .02), \
                    mock.patch.object(controller.subprocess, "Popen", side_effect=AssertionError("观察器禁止重复启动")) as new_spawns:
                thread = threading.Thread(target=run)
                thread.start()
                until = time.monotonic() + 2
                while (process.poll() is None or "firstCause" not in record) and time.monotonic() < until:
                    time.sleep(.005)
                self.assertEqual(process.poll(), 0)
                self.assertTrue(thread.is_alive() and held.is_set())
                save(result_path, {"status": "PASS", "fixture": "late result only"})
                thread.join(3)
                new_spawns.assert_not_called()
        self.assertFalse(thread.is_alive())
        self.assertFalse(held.is_set())
        self.assertTrue(observations[0]["timedOut"])
        self.assertEqual(record["firstCause"]["type"], "OUTER_OBSERVATION_TIMEOUT")
        save(folder / "result.json", {"record": record, "observation": observations[0], "samePid": process.pid,
             "leaseHeldAfterExitUntilResult": True, "spawnCount": 1})

    def test_fixed_wsl_strings_stay_posix(self):
        self.assertEqual(str(controller.WSL_PROJECT), "/mnt/e-meta/Qin/ai/redroid_player")
        self.assertEqual(str(controller.ROOT), controller.ROOT_TEXT)
        self.assertNotIn("\\", str(controller.WSL_SCOPE))

    def test_false_gone_record_rejected(self):
        with self.assertRaises((RuntimeError, KeyError)):
            controller.check_gone_result({"ownedTerminal": "GONE", "subreaper": True, "uncertainty": [],
                                          "goneProof": {"liveOwned": [{"pid": 10}]}})

    @unittest.skipUnless(sys.platform == "linux", "真实subreaper控制在Linux执行")
    def test_subreaper_failure_before_spawn(self):
        folder = self.folder()
        with mock.patch.object(supervisor, "enable_subreaper", side_effect=RuntimeError("UNSUPPORTED")), \
                mock.patch.object(supervisor.subprocess, "Popen") as spawn:
            with self.assertRaisesRegex(RuntimeError, "UNSUPPORTED"):
                supervisor.supervise([sys.executable, "-c", "pass"], folder, folder, 1)
            spawn.assert_not_called()
        self.assertEqual(list(folder.iterdir()), [])

    @unittest.skipUnless(sys.platform == "linux", "监督器CLI拒绝在Linux执行")
    def test_supervisor_cli_bad_go_hash_before_helper(self):
        folder = self.folder()
        go = folder / "fixture-go.json"
        save(go, {"fixture": "CONTROL_ONLY_NOT_ROOT_GO"})
        argv = [sys.executable, "-B", str(DIRECTORY / "root_owned_action.py"), "--action", "prepare-mpv",
                "--go", str(go), "--go-sha256", "0" * 64]
        result = subprocess.run(argv, capture_output=True, timeout=5)
        save(folder / "command-result.json", {"argv": argv, "exitCode": result.returncode,
             "stdout": result.stdout.decode(errors="replace"), "stderr": result.stderr.decode(errors="replace")})
        self.assertEqual(result.returncode, 1)
        self.assertIn("Go摘要不符", result.stderr.decode())
        self.assertFalse((folder / "helper-stdout.log").exists())

    @unittest.skipUnless(sys.platform == "linux", "真实subreaper控制在Linux执行")
    def test_real_normal_child(self):
        folder = self.folder()
        result = supervisor.supervise([sys.executable, "-c", "print('CONTROL_NORMAL')"], folder, folder, 2)
        save(folder / "result.json", result)
        self.assertEqual(result["status"], "PASS")
        controller.check_gone_result(result)
        self.assertLessEqual(result["helperCompletedMonotonic"], result["firstGoneMonotonic"])
        self.assertLess(result["firstGoneMonotonic"], result["monotonicDeadline"])

    @unittest.skipUnless(sys.platform == "linux", "root降权控制在Linux执行")
    def test_root_supervisor_drops_helper_to_frozen_user(self):
        from types import SimpleNamespace
        folder = self.folder()
        account = SimpleNamespace(pw_name="huang", pw_uid=1000, pw_gid=1000, pw_dir="/home/huang")
        tracker = mock.Mock()
        tracker.uncertain = []
        tracker.helper_exit = 0
        tracker.helper_reaped_at = time.monotonic()
        tracker.supervisor = {"pid": 100, "starttime": 1}
        tracker.known = {}
        tracker.groups = set()
        tracker.reaped = [{"pid": 200, "exitCode": 0}]
        tracker.gone.return_value = True
        tracker.sample.return_value = ({}, {})
        tracker.group_members.return_value = {}
        process = mock.Mock(pid=200)
        with mock.patch.object(supervisor.os, "geteuid", return_value=0), \
                mock.patch("pwd.getpwnam", return_value=account), \
                mock.patch.object(supervisor, "enable_subreaper"), \
                mock.patch.object(supervisor, "Descendants", return_value=tracker), \
                mock.patch.object(supervisor.subprocess, "Popen", return_value=process) as spawn:
            result = supervisor.supervise(["CONTROL_ONLY_NO_PROCESS"], folder, folder, 2)
        save(folder / "result.json", result)
        options = spawn.call_args.kwargs
        self.assertEqual((options["user"], options["group"], options["extra_groups"]), (1000, 1000, []))
        self.assertEqual((options["env"]["HOME"], options["env"]["USER"], options["env"]["LOGNAME"]),
                         ("/home/huang", "huang", "huang"))
        self.assertEqual((result["status"], result["ownedTerminal"]), ("PASS", "GONE"))

    def test_first_gone_before_deadline_survives_later_clock_crossing(self):
        folder = self.folder()
        tracker = mock.Mock()
        tracker.uncertain = []
        tracker.helper_exit = 0
        tracker.helper_reaped_at = 100.5
        tracker.supervisor = {"pid": 100, "starttime": 1}
        tracker.known = {(200, 2): {"pid": 200, "starttime": 2, "adopted": False}}
        tracker.groups = {(200, 200)}
        tracker.reaped = [{"pid": 200, "exitCode": 0}]
        tracker.gone.return_value = True
        tracker.sample.return_value = ({}, {})
        tracker.group_members.return_value = {}
        process = mock.Mock(pid=200)
        times = iter((100, 100.9))

        def clock():
            return next(times, 101.1)

        with mock.patch.object(supervisor, "enable_subreaper"), \
                mock.patch.object(supervisor, "Descendants", return_value=tracker), \
                mock.patch.object(supervisor.subprocess, "Popen", return_value=process), \
                mock.patch.object(supervisor.time, "monotonic", side_effect=clock):
            result = supervisor.supervise(["CONTROL_ONLY_NO_PROCESS"], folder, folder, 1)
        save(folder / "result.json", result)
        self.assertEqual((result["status"], result["helperExit"], result["ownedTerminal"]), ("PASS", 0, "GONE"))
        self.assertEqual(result["firstGoneMonotonic"], 100.9)
        self.assertEqual(result["monotonicDeadline"], 101)
        self.assertGreaterEqual(result["monotonicEnd"], result["monotonicDeadline"])
        tracker.signal_owned.assert_not_called()
        controller.check_gone_result(result)

    @unittest.skipUnless(sys.platform == "linux", "真实deadline控制在Linux执行")
    def test_zero_exit_gone_observed_after_deadline_is_timeout(self):
        folder = self.folder()
        original = supervisor.Descendants.gone
        delayed = []

        def late_gone(tracker):
            value = original(tracker)
            if value and not delayed:
                delayed.append(True)
                time.sleep(.6)
            return value

        with mock.patch.object(supervisor.Descendants, "gone", new=late_gone):
            result = supervisor.supervise([sys.executable, "-c", "print('ZERO_EXIT_CONTROL')"], folder, folder, .5)
        save(folder / "result.json", result)
        self.assertEqual((result["status"], result["helperExit"], result["ownedTerminal"]), ("TIMEOUT", 0, "GONE"))
        self.assertGreaterEqual(result["firstGoneMonotonic"], result["monotonicDeadline"])
        controller.check_gone_result(result)

    @unittest.skipUnless(sys.platform == "linux", "真实subreaper控制在Linux执行")
    def test_real_child_failure(self):
        folder = self.folder()
        result = supervisor.supervise([sys.executable, "-c", "raise SystemExit(7)"], folder, folder, 2)
        save(folder / "result.json", result)
        self.assertEqual((result["status"], result["helperExit"], result["ownedTerminal"]), ("FAILED", 7, "GONE"))

    @unittest.skipUnless(sys.platform == "linux", "真实subreaper控制在Linux执行")
    def test_real_nested_session_timeout(self):
        folder = self.folder()
        code = "import subprocess,sys,time;subprocess.Popen([sys.executable,'-c','import time;time.sleep(60)'],start_new_session=True);time.sleep(60)"
        result = supervisor.supervise([sys.executable, "-c", code], folder, folder, .3)
        save(folder / "result.json", result)
        self.assertEqual((result["status"], result["ownedTerminal"]), ("TIMEOUT", "GONE"))
        self.assertGreaterEqual(len(result["groups"]), 2)
        controller.check_gone_result(result)

    @unittest.skipUnless(sys.platform == "linux", "真实subreaper控制在Linux执行")
    def test_short_lived_session_leader_child_is_reaped(self):
        folder = self.folder()
        code = "import os,time\nif os.fork()==0:\n time.sleep(60)\nelse:\n os._exit(0)\n"
        start = time.monotonic()
        result = supervisor.supervise([sys.executable, "-c", code], folder, folder, 2)
        save(folder / "result.json", result)
        self.assertEqual((result["status"], result["helperExit"], result["ownedTerminal"]), ("FAILED", 0, "GONE"))
        self.assertEqual(result["firstCause"]["type"], "DESCENDANTS_OUTLIVED_HELPER")
        self.assertTrue(any(row["adopted"] for row in result["processes"]))
        self.assertGreaterEqual(len(result["reaped"]), 2)
        self.assertLess(time.monotonic() - start, 5)
        controller.check_gone_result(result)

    @unittest.skipUnless(sys.platform == "linux", "真实进程组控制在Linux执行")
    def test_unknown_group_member_is_not_signalled(self):
        tracker = supervisor.Descendants()
        known = {"pid": 999990, "ppid": tracker.pid, "pgid": 999990, "sid": 999990, "starttime": 1, "state": "S"}
        unknown = dict(known, pid=999991, ppid=1, starttime=2)
        snapshot = {tracker.pid: tracker.supervisor, known["pid"]: known, unknown["pid"]: unknown}
        tracker.helper_pid = known["pid"]
        tracker.known[supervisor.identity(known)] = known
        tracker.groups.add((999990, 999990))
        with mock.patch.object(supervisor, "process_snapshot", return_value=snapshot), \
                mock.patch.object(supervisor.os, "killpg") as kill:
            tracker.signal_owned(signal.SIGTERM)
            kill.assert_not_called()
        self.assertTrue(tracker.uncertain)

    @unittest.skipUnless(sys.platform == "linux", "真实进程身份控制在Linux执行")
    def test_reused_pid_is_not_signalled(self):
        tracker = supervisor.Descendants()
        original = {"pid": 999990, "ppid": 1, "pgid": 999990, "sid": 999990, "starttime": 1, "state": "S"}
        reused = dict(original, starttime=2)
        tracker.known[supervisor.identity(original)] = original
        tracker.groups.add((999990, 999990))
        with mock.patch.object(supervisor, "process_snapshot", return_value={tracker.pid: tracker.supervisor, reused["pid"]: reused}), \
                mock.patch.object(supervisor.os, "killpg") as kill:
            tracker.signal_owned(signal.SIGTERM)
            kill.assert_not_called()
        self.assertTrue(tracker.uncertain)


    def post_resource_records(self):
        linux = {'availableMemoryBytes': 8 * controller.GIB, 'ownedDiskFreeBytes': 30 * controller.GIB,
                 'projectDiskFreeBytes': 30 * controller.GIB, 'ext4RootFreeBytes': 30 * controller.GIB,
                 'observedMonotonic': 22}
        windows = {'availableMemoryBytes': 8 * controller.GIB, 'dFreeBytes': 30 * controller.GIB,
                   'eFreeBytes': 30 * controller.GIB, 'vhdxHostFreeBytes': 30 * controller.GIB,
                   'observedMonotonic': 22}
        step = {'postResources': {'wsl': dict(linux), 'windows': windows},
                'processObservations': [{'terminalObservedMonotonic': 21}]}
        result = {'ownedTerminal': 'GONE', 'firstGoneMonotonic': 20,
                  'postResources': linux, 'firstCause': None}
        return step, result

    def test_post_resources_missing_rejected(self):
        for location in ('supervisor', 'windows', 'wsl'):
            step, result = self.post_resource_records()
            if location == 'supervisor':
                del result['postResources']
            else:
                del step['postResources'][location]
            with self.assertRaises((RuntimeError, KeyError)):
                controller.check_post_resources(step, result)

    def test_post_resources_low_rejected(self):
        for location in ('supervisor', 'windows', 'wsl'):
            step, result = self.post_resource_records()
            target = result['postResources'] if location == 'supervisor' else step['postResources'][location]
            target['availableMemoryBytes'] = 0
            with self.assertRaises(RuntimeError):
                controller.check_post_resources(step, result)

    def test_post_resources_must_follow_gone(self):
        step, result = self.post_resource_records()
        controller.check_post_resources(step, result)
        for location in ('supervisor', 'windows', 'wsl'):
            step, result = self.post_resource_records()
            target = result['postResources'] if location == 'supervisor' else step['postResources'][location]
            target['observedMonotonic'] = 1
            with self.assertRaises(RuntimeError):
                controller.check_post_resources(step, result)

    def test_supervisor_post_sampler_low_retains_first_cause(self):
        step, result = self.post_resource_records()
        original = {'type': 'ORIGINAL_HELPER_FAILURE'}
        result['firstCause'] = original
        contract = mock.Mock()
        contract.linux_resources.return_value = dict(result['postResources'], ext4RootFreeBytes=0)
        contract.check_linux_resources.side_effect = controller.check_linux_resources
        with self.assertRaises(RuntimeError):
            supervisor.capture_post_resources(contract, result)
        self.assertIs(result['firstCause'], original)
        self.assertEqual(result['postResources']['ext4RootFreeBytes'], 0)
        self.assertIn('postResourcesError', result)

    def test_supervisor_post_sampler_requires_gone(self):
        contract = mock.Mock()
        with self.assertRaises(RuntimeError):
            supervisor.capture_post_resources(contract, {'ownedTerminal': 'UNKNOWN_BLOCK_NEXT_HEAVY'})
        contract.linux_resources.assert_not_called()

    def test_recovery_explicit_failure_types(self):
        for kind in ('REPLY_WINDOW_EXPIRED_UNKNOWN', 'TRANSPORT_ERROR', 'WIRE_SCHEMA_OR_FIELD_FAILURE',
                     'RECOVERY_BUSY_CANDIDATE', 'UNEXPECTED_NONBUSY_TERMINAL'):
            line = 'RECOVERY_STATUS status=' + kind + ' probe=1 userdata=3'
            result = runner.recovery_failure([line], 77 if kind in
                     ('REPLY_WINDOW_EXPIRED_UNKNOWN', 'RECOVERY_BUSY_CANDIDATE') else 1)
            self.assertEqual(result, {'type': kind, 'line': 1, 'raw': line, 'inferredFromStage': False})

    def test_recovery_wire_failure_stage_types(self):
        for stage in ('WIRE_VALIDATE', 'UNIQUE_REPLY', 'BUSY_FIELDS', 'SUCCESS_FIELDS'):
            begin = 'RECOVERY_STAGE phase=' + stage + '_BEGIN probe=1 userdata=3'
            result = runner.recovery_failure([begin, 'BUSINESS_ASSERTION: malformed field'], 1)
            self.assertEqual(result['type'], 'WIRE_SCHEMA_OR_FIELD_FAILURE')
            self.assertTrue(result['inferredFromStage'])
            self.assertIsNone(runner.recovery_failure([begin, begin.replace('_BEGIN', '_END')], 1))

    def test_recovery_transport_overrides_open_wire_stage(self):
        lines = ['RECOVERY_STAGE phase=WIRE_VALIDATE_BEGIN probe=1 userdata=3',
                 'RECOVERY_STATUS status=TRANSPORT_ERROR probe=1 userdata=3 error=-1']
        self.assertEqual(runner.recovery_failure(lines, 1)['type'], 'TRANSPORT_ERROR')

    def test_recovery_unknown_cannot_be_washed_into_success(self):
        for elapsed in ('8.000000000', '8.000000001'):
            lines = ['RECOVERY_STATUS status=REPLY_WINDOW_EXPIRED_UNKNOWN elapsed=' + elapsed,
                     'RECOVERY_STATUS status=SUCCESS probe=1 userdata=3']
            self.assertEqual(runner.recovery_failure(lines, 77)['type'], 'REPLY_WINDOW_EXPIRED_UNKNOWN')
        self.assertIsNone(runner.recovery_failure(['PREPARATION: PREPARATION_NOT_READY held gate'], 77))

    def test_recovery_c_deadline_and_stage_static_contract(self):
        source = (PROJECT / controller.C_REL).read_text(encoding='utf-8')
        helper = source.split('static void lifecycle_recover(', 1)[1].split('static void production_lifecycle_abort(', 1)[0]
        after_unique = helper.split('phase=UNIQUE_REPLY_END', 1)[1].split('if (value.outcome == 6)', 1)[0]
        self.assertIn('if (now() >= deadline)', after_unique)
        self.assertIn('REPLY_WINDOW_EXPIRED_UNKNOWN', after_unique)
        before_success = helper.split('phase=SUCCESS_FIELDS_END', 1)[1].split('status=SUCCESS', 1)[0]
        self.assertIn('if (now() >= deadline)', before_success)
        self.assertIn('deadline = started + 8', helper)
        self.assertIn('probe <= 8', helper)
        self.assertIn('event(other, fmin(.01', helper)
        self.assertNotIn('sleep(', helper)
        self.assertLess(helper.index('UNEXPECTED_NONBUSY_TERMINAL'), helper.index('production_success(value)'))
        self.assertIn('completed_busy++', helper)
        self.assertLess(helper.index('UNIQUE_REPLY_END'), helper.index('completed_busy++'))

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
