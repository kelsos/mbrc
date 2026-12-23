import json
from pathlib import Path
import runpy
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch

SCRIPTS = Path(__file__).resolve().parents[1]
PERF = SCRIPTS / "mbrc-performance"
runner = runpy.run_path(str(PERF))
run = runner["run"]
APP = runner["APP"]
TEST = runner["TEST"]
METRICS = '{"benchmarks":[{"name":"jump","sampledMetrics":{"frameOverrunMs":{"runs":[[1]],"P95":1}}}]}'
SUCCESS = "OK (1 test)\nINSTRUMENTATION_CODE: -1"


class PerformanceTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.out = Path(folder.name)
        self.files = {"test-benchmarkData.json": METRICS}
        self.adb = Mock(side_effect=self.device)
        self.result = SUCCESS
        self.digests = {APP: "a" * 64, TEST: "b" * 64}
        self.artifacts = Mock(return_value=self.digests)
        patcher = patch.dict(run.__globals__, artifacts=self.artifacts)
        patcher.start()
        self.addCleanup(patcher.stop)

    def device(self, *args):
        if args == ("get-devpath",):
            return "usb:1-1"
        if args[:3] == ("shell", "pm", "path"):
            return f"package:/data/app/{args[-1]}/base.apk"
        if args[:2] == ("shell", "sha256sum"):
            return self.digests[Path(args[-1]).parent.name] + "  base.apk"
        if args[:2] == ("shell", "mkdir"):
            return ""
        if args[:3] == ("shell", "am", "instrument"):
            return self.result
        if args[:2] == ("shell", "ls"):
            return "\n".join(self.files)
        if args[:2] == ("shell", "cat"):
            return self.files[Path(args[-1]).name]
        self.fail(args)

    def test_build_only(self):
        for command, variant in (("benchmark", "BenchmarkRelease"), ("profiles", "NonMinifiedRelease")):
            plan = json.loads(subprocess.check_output(
                [SCRIPTS / "mbrc-check", "build", command, "--dry-run"]
            ))
            self.assertFalse(plan["emulator"])
            self.assertEqual(plan["tasks"], [
                f":{module}:assembleGithub{variant}" for module in ("app", "baselineprofile")
            ])

    def test_both_variants_share_a_single_build(self):
        plan = json.loads(subprocess.check_output(
            [SCRIPTS / "mbrc-check", "build", "performance", "--dry-run"]
        ))
        self.assertFalse(plan["emulator"])
        self.assertEqual(plan["tasks"], [
            f":{module}:assembleGithub{variant}Release"
            for variant in ("Benchmark", "NonMinified")
            for module in ("app", "baselineprofile")
        ])

    def test_reject_implicit_device_and_unknown_suites(self):
        for args in (["queue"], ["profiles", "--transport", "0"],
                     ["fast-scroll", "--transport", "-1"], ["shell", "--transport", "1"]):
            self.assertEqual(subprocess.run([PERF, *args], capture_output=True).returncode, 2)

    def test_reject_remote_or_mismatched_device_before_instrumentation(self):
        for bad in ("remote", APP, TEST):
            def wrong(*args):
                if bad == "remote":
                    return "unknown"
                if args[1:2] == ("sha256sum",) and Path(args[-1]).parent.name == bad:
                    return "wrong hash"
                return self.device(*args)

            adb = Mock(side_effect=wrong)
            with self.assertRaises(ValueError):
                run(adb, "fast-scroll", self.out)
            self.assertFalse(any("instrument" in call.args for call in adb.call_args_list))

    def test_wireless_requires_explicit_paired_transport(self):
        for serial in ("emulator-5554", "192.0.2.1:5555", "unknown", "usb:1-1"):
            with self.assertRaises(ValueError):
                run(Mock(return_value=serial), "fast-scroll", self.out, paired=True)

        def paired_device(*args):
            if args == ("get-serialno",):
                return "adb-test-device._adb-tls-connect._tcp"
            if args == ("get-devpath",):
                return "unknown"
            return self.device(*args)

        with self.assertRaises(ValueError):
            run(paired_device, "fast-scroll", self.out)
        run(paired_device, "fast-scroll", self.out, paired=True)
        self.assertTrue((self.out / "run.json").exists())

    def test_benchmark(self):
        run(self.adb, "fast-scroll", self.out)
        self.artifacts.assert_called_once_with("benchmarkRelease")
        self.assertEqual((self.out / "benchmarkData.json").read_text(), METRICS)
        summary = json.loads((self.out / "timings.json").read_text())
        self.assertEqual(summary["jump"]["frameOverrunMs"], {"P95": 1})
        self.assertTrue(any(TEST + ".LibraryFastScrollBenchmark" in c.args
                            for c in self.adb.call_args_list))

    def test_reject_ambiguous_or_incomplete_profiles(self):
        self.result = SUCCESS.replace("1 test", "2 tests")
        for names in (["suite-baseline-prof.txt"],
                      ["suite-baseline-prof.txt", "other-baseline-prof.txt", "suite-startup-prof.txt"]):
            self.files = {name: "HLcom/example/Main;" for name in names}
            with self.assertRaises(ValueError):
                run(self.adb, "profiles", self.out)
            self.assertFalse((self.out / "run.json").exists())

            self.assertFalse((self.out / "baseline-prof.txt").exists())

    def test_profiles_are_staged(self):
        self.result = SUCCESS.replace("1 test", "2 tests")
        self.files = {"suite-baseline-prof.txt": "HLcom/example/Main;",
                      "suite-baseline-prof-2026-12-23.txt": "other",
                      "suite-startup-prof-2026-12-23.txt": "other",
                      "suite-startup-prof.txt": "SLcom/example/Main;"}
        run(self.adb, "profiles", self.out)
        self.artifacts.assert_called_once_with("nonMinifiedRelease")
        for name in ("baseline-prof.txt", "startup-prof.txt"):
            self.assertEqual((self.out / name).read_text(), self.files["suite-" + name])

    def test_count_late_frames_across_unequal_runs(self):
        data = METRICS.replace("[[1]]", "[[-1,0],[1]]")
        summary = runner["summarize"](data, "fast-scroll")
        self.assertEqual(summary["jump"]["frames"], {"total": 3, "late": 1, "latePercent": 33.33})

    def test_reject_empty_frame_run(self):
        with self.assertRaises(ValueError):
            runner["summarize"](METRICS.replace("[[1]]", "[[]]"), "fast-scroll")

    def test_missing_percentiles_fail(self):
        self.files = {"test-benchmarkData.json": METRICS.replace('"P95"', '"unknown"')}
        with self.assertRaises(ValueError):
            run(self.adb, "fast-scroll", self.out)
        self.assertFalse((self.out / "timings.json").exists())

    def test_missing_metrics_and_partial_suite_fail(self):
        with self.assertRaises(ValueError):
            run(self.adb, "queue", self.out)
        self.result = "OK (2 tests)\nINSTRUMENTATION_CODE: -1"
        self.files = {"test-benchmarkData.json": '{"benchmarks":[]}'}
        with self.assertRaises(ValueError):
            run(self.adb, "queue", self.out)
        self.assertFalse((self.out / "run.json").exists())


if __name__ == "__main__":
    unittest.main()
