"""Opt-in Linux integration test. Installs only in a disposable Git repository."""

import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROBE = """#!/usr/bin/python3 -I
from pathlib import Path
import os
import socket
import sys

assert sys.argv[1:] == ["--offline", "--no-daemon", "--max-workers=5", "testAll"]
assert socket.if_nameindex() == [(1, "lo")]
assert not Path("/dev/kvm").exists()
assert not Path("/dev/bus/usb").exists()
assert "MBRC_TEST_SENTINEL" not in os.environ
for folder in (".claude", ".codex", ".agents"):
    assert not list(Path(folder).iterdir()), folder
    assert os.statvfs(folder).f_flag & os.ST_RDONLY, folder
assert not (Path.home() / ".android/adbkey").exists()
assert Path(os.environ["JAVA_HOME"], "bin/java").is_file()
assert Path(os.environ["ANDROID_HOME"], "platform-tools/adb").is_file()
for path in [".git", "/deps/modules-2", "/distributions", os.environ["ANDROID_HOME"]]:
    assert os.statvfs(path).f_flag & os.ST_RDONLY, path
cache = Path.home() / ".gradle"
assert list((cache / "wrapper/dists").glob("gradle-*-bin"))
owner = cache / "test-owner"
if owner.exists():
    assert owner.read_text() == str(Path.cwd())
else:
    owner.write_text(str(Path.cwd()))
Path("probe-completed").write_text(str(cache.stat().st_ino))
"""


def run(work, *args, expected=0):
    result = subprocess.run(
        args,
        cwd=work,
        text=True,
        capture_output=True,
        timeout=120,
        check=False,
        env={
            "HOME": str(Path.home()),
            "PATH": "/usr/bin",
            "LANG": "C.UTF-8",
            "GIT_CONFIG_NOSYSTEM": "1",
            "GIT_CONFIG_GLOBAL": "/dev/null",
            "MBRC_TEST_SENTINEL": "host-only",
        },
    )
    if result.returncode != expected:
        raise RuntimeError(
            f"{Path(args[0]).name} exited {result.returncode}: {result.stderr[-300:]}"
        )
    return result.stdout


def check(root, resources):
    run(root, "git", "init", "-q", "-b", "main")
    for name in (".java-version", "gradle.properties"):
        shutil.copyfile(HERE.parents[1] / name, root / name)
    wrapper = root / "gradlew"
    wrapper.write_text(PROBE)
    wrapper.chmod(0o700)
    run(root, "git", "add", ".java-version", "gradle.properties", "gradlew")
    run(
        root,
        "git",
        "-c",
        "user.name=Local",
        "-c",
        "user.email=local@example.invalid",
        "commit",
        "-qm",
        "test: create disposable probe",
    )
    run(root, "/usr/bin/python3", "-I", HERE / "install.py")
    cli = root / ".codex/mbrc-check"
    backend = root / ".codex/verify"
    trees = [root]
    for folder in (".claude", ".codex"):
        tree = root / folder / "worktrees/probe"
        tree.parent.mkdir(parents=True)
        run(root, "git", "worktree", "add", "--detach", "-q", tree, "HEAD")
        trees.append(tree)
    for work in trees:
        for folder in (".claude", ".codex", ".agents"):
            (work / folder).mkdir(exist_ok=True)
            (work / folder / "private-marker").touch()
        ident = hashlib.sha256(os.fsencode(work)).hexdigest()[:16]
        state = Path.home() / ".cache/mbrc-check" / ident
        state.mkdir(mode=0o700, parents=True, exist_ok=False)
        resources.append(state)
        report = json.loads(run(work, cli, "doctor"))
        assert report["ok"] and report["checkout"] == ident
        assert report == json.loads(run(work, cli, "report", "latest"))
        run(work, backend, ":app:installGithubDebug", expected=2)
        assert not (work / "probe-completed").exists()
    impostor = trees[1].parent / "unregistered"
    impostor.mkdir()
    run(impostor, backend, "testAll", expected=2)
    print("PASS installation, registration, doctor, reports and rejected tasks", flush=True)

    def verify(work):
        run(work, backend, "testAll")
        return (work / "probe-completed").read_text()

    with ThreadPoolExecutor(max_workers=2) as pool:
        first = list(pool.map(verify, trees[1:]))
        assert len(set(first)) == 2
        assert first == list(pool.map(verify, trees[1:]))
    assert verify(root) not in first
    print("PASS three isolated caches, concurrent worktrees and warm reuse", flush=True)
    print("PASS isolated network, hidden agent folders, no USB/KVM, read-only dependencies")


if __name__ == "__main__":
    if not __debug__:
        raise SystemExit("Assertions required")
    os.umask(0o077)
    cache = Path.home() / ".cache/mbrc-check"
    cache.mkdir(parents=True, exist_ok=True)
    resources = []
    with tempfile.TemporaryDirectory(prefix="host-check-", dir=cache) as tmp:
        try:
            check(Path(tmp), resources)
        finally:
            for owned in resources:
                shutil.rmtree(owned)
