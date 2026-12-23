import io
import runpy
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

HERE = Path(__file__).resolve().parent
CLI = HERE.parent / "mbrc-check"
host = runpy.run_path(str(CLI))
installer = runpy.run_path(str(HERE / "install.py"))
guest = runpy.run_path(str(HERE / "guest.py"))


class VerificationTest(unittest.TestCase):
    def setUp(self):
        mock_adb = Mock(return_value="List of devices attached\nemulator-5554 device")
        patcher = patch.dict(guest["journey"].__globals__, adb=mock_adb)
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_refuse_arbitrary_operations(self):
        for args in (
            ["shell"],
            ["build", "--scan"],
            ["verify", "smoke", "-s", "phone"],
            ["install", "other.apk"],
            ["publish"],
            ["verify", "full", "release"],
            ["build", "benchmark", "--transport", "1"],
            ["profiles", "run"],
        ):
            result = subprocess.run([CLI, *args], capture_output=True, check=False)
            self.assertEqual(result.returncode, 2, args)

    def test_no_host_bridge(self):
        cmd = host["sandbox"](Path("/staged.apk"))
        for flag in ("--unshare-all", "--die-with-parent", "--clearenv", "--new-session"):
            self.assertIn(flag, cmd)
        self.assertNotIn("--share-net", cmd)
        self.assertNotIn("--bind", cmd)
        self.assertEqual([cmd[i + 1] for i, v in enumerate(cmd) if v == "--dev-bind"], ["/dev/kvm"])
        self.assertNotIn(str(Path.home()), cmd)
        self.assertNotIn("/etc", cmd)

    def test_fixture_never_overwrites_or_follows_links(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / "app").mkdir()
            (root / "config").mkdir()
            (root / "config/dummy-google-services.json").write_text("dummy")
            dest = root / "app/google-services.json"
            host["fixture"](root)
            self.assertEqual(dest.read_text(), "dummy")
            dest.write_text("existing")
            host["fixture"](root)
            self.assertEqual(dest.read_text(), "existing")
            dest.unlink()
            dest.symlink_to(root / "outside")
            with self.assertRaises(host["Failure"]):
                host["fixture"](root)
            self.assertFalse((root / "outside").exists())

    def test_reject_wrong_package_and_release(self):
        for package, tag in (("com.kelsos.mbrc", "application-debuggable"), (guest["PACKAGE"], "")):
            with (
                patch(
                    "subprocess.check_output",
                    return_value=f"package: name='{package}' versionCode='1'\n{tag}",
                ),
                self.assertRaises(RuntimeError),
            ):
                guest["validate_apk"]()

    def test_reject_unexpected_transport(self):
        with (
            patch.dict(guest["boot"].__globals__, adb=lambda *args: "devices\nother device"),
            self.assertRaisesRegex(RuntimeError, "unexpected-device"),
        ):
            guest["boot"](Mock(**{"poll.return_value": None}))

    def test_focus_requires_full_window_record_and_exact_package(self):
        for package in (guest["PACKAGE"], "other." + guest["PACKAGE"], "android"):
            with patch.dict(guest["focused"].__globals__) as env:
                env["device"] = Mock(return_value=f"mCurrentFocus=Window{{abc u0 {package}/Main}}")
                self.assertEqual(guest["focused"](), package == guest["PACKAGE"])
                env["device"].assert_called_once_with("shell", "dumpsys", "window")
                env["device"].return_value = ""
                with self.assertRaisesRegex(RuntimeError, "no-focus-record"):
                    guest["focused"]()

    def test_boot_deadline_stops_before_querying_a_device(self):
        with patch.dict(guest["boot"].__globals__, BOOT_TIMEOUT=0, adb=Mock()) as env:
            with self.assertRaisesRegex(RuntimeError, "boot-timeout"):
                guest["boot"](Mock())
            env["adb"].assert_not_called()

    def test_changed_boot_id_prevents_install(self):
        with patch.dict(
            guest["journey"].__globals__, device=Mock(return_value="replacement")
        ) as env:
            with self.assertRaisesRegex(RuntimeError, "guest-changed"):
                guest["journey"]("expected")
            env["device"].assert_called_once_with("shell", "cat", "/proc/sys/kernel/random/boot_id")

    def test_rejected_install_does_not_uninstall_or_launch(self):
        calls = Mock(side_effect=["same-boot", "Failure"])
        with patch.dict(guest["journey"].__globals__, device=calls):
            with self.assertRaisesRegex(RuntimeError, "install-failed"):
                guest["journey"]("same-boot")
            self.assertEqual(calls.call_count, 2)

    def test_foreground_loss_prevents_tap(self):
        calls = Mock(side_effect=["id", "Success", "id", "", "id", "dumped", "<node/>", "id"])
        with patch.dict(
            guest["journey"].__globals__,
            device=calls,
            focused=lambda: False,
            target=lambda xml: ("drawer", ("10", "20")),
        ):
            with self.assertRaisesRegex(RuntimeError, "foreground-lost"):
                guest["journey"]("id")
            self.assertEqual(calls.call_count, 8)

    def test_select_by_app_and_bounds(self):
        xml = '<node package="com.kelsos.mbrc.dev" text="Library" bounds="[10,20][110,100]"/>'
        self.assertEqual(guest["target"](xml), ("navigate", ("60", "60")))
        self.assertEqual(guest["target"](xml.replace(".dev", "")), ("wait", None))
        with self.assertRaisesRegex(RuntimeError, "empty-bounds"):
            guest["target"](xml.replace("110", "10"))

    def test_library_needs_all_four_tabs(self):
        nodes = [
            f'<node package="com.kelsos.mbrc.dev" text="{label}"/>'
            for label in ("Tracks", "Albums", "Artists", "Genres")
        ]
        for n in range(5):
            xml = "<hierarchy>" + "".join(nodes[:n]) + "</hierarchy>"
            self.assertEqual(guest["target"](xml)[0], "library" if n == 4 else "wait")


class LauncherTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        (self.root / ".git").mkdir()

    def test_debug_key_uses_project_root_not_worktree(self):
        for tree in (
            self.root,
            self.root / ".claude/worktrees/a",
            self.root / ".codex/worktrees/b",
        ):
            verifier = self.root / ".codex/verify"
            with patch.dict(
                host["execute"].__globals__,
                checkout=Mock(return_value=(tree, verifier)),
                git=lambda *a: "",
                fixture=Mock(),
                run_build=Mock(),
                regular=lambda _: CLI,
                sign_debug=Mock(return_value="test"),
            ) as env:
                host["execute"]("build", {}, self.root)
                self.assertEqual(env["sign_debug"].call_args.args[1], self.root)
        self.assertNotEqual(
            host["signing_directory"](self.root), host["signing_directory"](self.root / "other")
        )

    def test_bad_manifest_stops_before_key_access(self):
        with patch.dict(host["sign_debug"].__globals__, debug_identity=Mock()) as env:
            with (
                patch("subprocess.run", return_value=subprocess.CompletedProcess([], 1)),
                self.assertRaisesRegex(host["Failure"], "invalid-debug-apk"),
            ):
                host["sign_debug"](self.root / "untrusted.apk", self.root)
            env["debug_identity"].assert_not_called()

    def test_signing_tool_formats_require_one_certificate(self):
        legacy = b"Signer #1 certificate SHA-256 digest: " + b"a" * 64
        current = b"V2 Signer: certificate SHA-256 digest: " + b"a" * 64
        for line in (legacy, current, current + b"\n" + current.replace(b"V2", b"V3")):
            self.assertEqual(host["signer_fingerprint"](line), "a" * 64)
        for data in (b"", legacy + b"\n" + current[:-1] + b"b"):
            with self.assertRaises(host["Failure"]):
                host["signer_fingerprint"](data)

    def test_guest_and_validation_do_not_mount_key(self):
        for command in ("sandbox", "isolated_tools"):
            self.assertNotIn("/identity", host[command](self.root / "debug.apk"))

    def test_damaged_identity_is_not_silently_replaced(self):
        identity = self.root / "debug"
        identity.mkdir()
        (identity / "debug.p12").touch(mode=0o600)
        with (
            patch.dict(host["debug_identity"].__globals__, signing_directory=lambda _: self.root),
            self.assertRaises(FileNotFoundError),
        ):
            host["debug_identity"](self.root)
        self.assertEqual((identity / "debug.p12").stat().st_size, 0)

    def test_existing_verifier_preserved(self):
        folder = self.root / ".codex"
        folder.mkdir()
        verifier = folder / "verify"
        verifier.write_text("existing")
        verifier.chmod(0o700)
        installer["install"](self.root)
        self.assertEqual(verifier.read_text(), "existing")
        self.assertEqual((folder / "mbrc-check").read_bytes(), CLI.read_bytes())
        with self.assertRaises(ValueError):
            installer["install"](self.root)

    def test_fresh_install_rejects_non_build_commands(self):
        installer["install"](self.root)
        backend = self.root / ".codex/verify"
        self.assertEqual(backend.read_bytes(), (HERE / "verify").read_bytes())
        for arg in (
            "publish", "--init-script", ":app:installGithubDebug", "assembleRelease",
            ":app:installGithubBenchmarkRelease", ":app:assemblePlayBenchmarkRelease",
            ":baselineprofile:connectedGithubBenchmarkReleaseAndroidTest",
            ":app:generateBaselineProfile",
        ):
            result = subprocess.run([backend, arg], cwd=self.root, capture_output=True, check=False)
            self.assertEqual(result.returncode, 2, arg)

    def test_refuse_redirected_install(self):
        (self.root / ".codex").symlink_to(self.root / ".git")
        with self.assertRaises(ValueError):
            installer["install"](self.root)
        self.assertEqual(list((self.root / ".git").iterdir()), [])

    def test_report_requires_valid_sequence(self):
        good = {"api": 35, "actions": ["drawer", "navigate", "library"]}
        self.assertEqual(host["validate_guest"](good), good)
        for data in (
            None,
            {},
            dict(good, api=1),
            dict(good, actions=[]),
            dict(good, actions=["library"]),
            dict(good, extra="unexpected"),
        ):
            with self.assertRaises(host["Failure"]):
                host["validate_guest"](data)

    def test_expired_guest_before_tap(self):
        with (
            patch.dict(
                guest["journey"].__globals__,
                adb=Mock(
                    side_effect=["devices\nemulator-5554 device"] * 3 + ["devices\nother device"]
                ),
                device=Mock(side_effect=["id", "Success", "id", "", "id", "dumped", "<node/>"]),
                target=lambda xml: ("drawer", ("10", "20")),
            ),
            self.assertRaisesRegex(RuntimeError, "unexpected-device"),
        ):
            guest["journey"]("id")

    def test_must_have_task_and_non_skipped_results(self):
        task = ":core:ui:testDebugUnitTest"
        folder = self.root / "core/ui/build/test-results/testDebugUnitTest"
        folder.mkdir(parents=True)
        path = folder / "TEST-example.FastScrollbarTest.xml"
        xml = '<testsuite tests="1" failures="0" errors="0" skipped="0"><testcase/></testsuite>'
        path.write_text(xml)
        for status in ("", "> Task " + task + " NO-SOURCE", "> Task " + task + " SKIPPED"):
            with self.assertRaises(host["Failure"]):
                host["test_results"](self.root, [task], io.BytesIO(status.encode()), {})
        current = io.BytesIO(("> Task " + task + " FROM-CACHE").encode())
        report = {}
        host["test_results"](self.root, [task], current, report)
        self.assertEqual(report, {"passed": 1, "skipped": 0})
        path.write_text(
            xml.replace('skipped="0"', 'skipped="1"').replace(
                "<testcase/>", "<testcase><skipped/></testcase>"
            )
        )
        with self.assertRaisesRegex(host["Failure"], "no-executed-tests"):
            host["test_results"](self.root, [task], current, {})

    def test_cleanup_leaves_other_files_and_symlinks(self):
        for name in ("stage-abcdefgh", "stage-ijklmnop", "unrelated"):
            folder = self.root / name
            folder.mkdir()
            (folder / "debug.apk").touch()
        (self.root / "stage-ijklmnop/other").touch()
        (self.root / "stage-12345678").symlink_to(self.root / "unrelated")
        self.assertEqual(host["cleanup"](self.root), 1)
        self.assertTrue((self.root / "unrelated/debug.apk").exists())
        self.assertTrue((self.root / "stage-ijklmnop/other").exists())

    def test_quick_selects_modules_and_falls_back_for_shared_changes(self):
        def changed(*args):
            return "core/ui/src/example.kt" if "HEAD" in args else ""

        with patch.dict(
            host["plan"].__globals__, git=changed, modules=lambda _: ["app", "core:ui"]
        ):
            self.assertEqual(
                host["plan"]("verify quick", self.root),
                [":core:ui:testDebugUnitTest", host["BUILD"]],
            )
        with patch.dict(
            host["plan"].__globals__, git=lambda *a: "gradle.properties", modules=lambda _: ["app"]
        ):
            self.assertEqual(host["plan"]("verify quick", self.root), ["testAll", host["BUILD"]])

    def test_quick_runs_everything_for_changes_outside_modules(self):
        source = "core/ui/src/example.kt"
        focused = [":core:ui:testDebugUnitTest", host["BUILD"]]
        everything = ["testAll", host["BUILD"]]
        for other, expected in (
            ("docs/guide.md", focused),
            ("scripts/mbrc-check", focused),
            ("CHANGELOG.md", focused),
            ("config/detekt/detekt.yml", everything),
            ("baselineprofile/src/Journeys.kt", everything),
            ("gradlew", everything),
        ):
            files = source + "\0" + other + "\0"
            with patch.dict(
                host["plan"].__globals__,
                git=lambda *a, files=files: files,
                modules=lambda _: ["app", "core:ui"],
            ):
                self.assertEqual(host["plan"]("verify quick", self.root), expected, other)

    def test_unregistered_directory_leaves_no_state(self):
        for command in (["doctor"], ["cleanup"], ["cleanup", "cache"], ["report", "latest"]):
            with patch.dict("os.environ", HOME=str(self.root)):
                result = subprocess.run(
                    [CLI, *command], cwd=self.root, capture_output=True, check=False
                )
            self.assertEqual(result.returncode, 2 if command[0] == "report" else 3, command)
            self.assertFalse((self.root / ".cache").exists(), command)

    def test_cache_cleanup_is_limited_to_own_gradle_directory(self):
        outside = self.root / "outside"
        outside.mkdir()
        (outside / "keep").touch()
        state = self.root / "state"
        state.mkdir()
        (state / "latest.json").touch()
        self.assertEqual(host["cleanup_cache"](state), 0)
        (state / "gradle").symlink_to(outside)
        with self.assertRaisesRegex(host["Failure"], "unsafe-cache-directory"):
            host["cleanup_cache"](state)
        self.assertTrue((outside / "keep").exists())
        (state / "gradle").unlink()
        (state / "gradle/caches").mkdir(parents=True)
        self.assertEqual(host["cleanup_cache"](state), 1)
        self.assertFalse((state / "gradle").exists())
        self.assertTrue((state / "latest.json").exists())


if __name__ == "__main__":
    unittest.main()
