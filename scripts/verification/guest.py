"""Runs only inside the disposable namespace created by mbrc-check."""

import json
import re
import socket
import subprocess as sp
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.kelsos.mbrc.dev"
SERIAL = "emulator-5554"
ADB = "/sdk/platform-tools/adb"
IMAGE = "system-images/android-35/google_apis/x86_64/"
HOME = Path("/tmp/home")
BOOT_TIMEOUT = 180
UI_TIMEOUT = 45


def require(condition, reason):
    if not condition:
        raise RuntimeError(reason)


def validate_apk():
    output = sp.check_output(
        ["/tools/aapt2", "dump", "badging", "/input.apk"],
        text=True,
        timeout=15,
        stderr=sp.DEVNULL,
    )
    require(output.startswith(f"package: name='{PACKAGE}' "), "wrong-package")
    require("application-debuggable" in output.splitlines(), "not-debuggable")


def create_avd():
    directory = HOME / ".android/avd"
    avd = directory / "check.avd"
    avd.mkdir(parents=True)
    (directory / "check.ini").write_text(f"path={avd}\ntarget=android-35\n")
    (avd / "config.ini").write_text(
        f"image.sysdir.1={IMAGE}\n"
        "AvdId=check\nabi.type=x86_64\nhw.cpu.arch=x86_64\n"
        "tag.id=google_apis\nhw.lcd.width=1080\nhw.lcd.height=1920\n"
        "hw.lcd.density=420\nhw.keyboard=yes\nhw.gpu.enabled=yes\n"
        "hw.camera.back=none\nhw.camera.front=none\ndisk.dataPartition.size=2G\n"
    )


def adb(*args, check=True):
    result = sp.run([ADB, *args], timeout=25, text=True, capture_output=True, check=False)
    if check:
        require(result.returncode == 0, "adb-" + (args[2] if args[0] == "-s" else args[0]))
    return result.stdout.strip()


def device(*args, check=True):
    return adb("-s", SERIAL, *args, check=check)


def exclusive_guest():
    devices = adb("devices").splitlines()[1:]
    require(len(devices) == 1 and devices[0].split() == [SERIAL, "device"], "unexpected-device")


def boot(emulator):
    deadline = time.monotonic() + BOOT_TIMEOUT
    while time.monotonic() < deadline:
        require(emulator.poll() is None, "emulator-exited")
        devices = adb("devices").splitlines()[1:]
        if devices:
            require(len(devices) == 1 and devices[0].split()[0] == SERIAL, "unexpected-device")
            if device("shell", "getprop", "sys.boot_completed", check=False) == "1":
                require(device("shell", "getprop", "ro.kernel.qemu") == "1", "not-emulator")
                require(device("shell", "getprop", "ro.build.version.sdk") == "35", "wrong-api")
                if device("shell", "pm", "path", "android", check=False).startswith("package:"):
                    return device("shell", "cat", "/proc/sys/kernel/random/boot_id")
        time.sleep(1)
    raise RuntimeError("boot-timeout")


def target(xml):
    nodes = [node for node in ET.fromstring(xml).iter("node") if node.get("package") == PACKAGE]
    labels = {node.get("text") for node in nodes}
    if {"Tracks", "Albums", "Artists", "Genres"} <= labels:
        return "library", None
    for action, attribute, value in (
        ("dismiss", "text", "Got it"),
        ("navigate", "text", "Library"),
        ("drawer", "content-desc", "Open navigation drawer"),
    ):
        for node in nodes:
            if node.get(attribute) == value:
                bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
                require(bounds, "invalid-bounds")
                x, y, right, bottom = map(int, bounds.groups())
                require(right > x and bottom > y, "empty-bounds")
                return action, (str((x + right) // 2), str((y + bottom) // 2))
    return "wait", None


def focused():
    output = device("shell", "dumpsys", "window")
    lines = [line for line in output.splitlines() if "mCurrentFocus=" in line]
    require(lines, "no-focus-record")
    return len(lines) == 1 and re.search(r"\s" + re.escape(PACKAGE) + "/", lines[0]) is not None


def journey(boot_id):
    def assert_guest():
        exclusive_guest()
        require(
            boot_id and device("shell", "cat", "/proc/sys/kernel/random/boot_id") == boot_id,
            "guest-changed",
        )

    assert_guest()
    require("Success" in device("install", "-g", "/input.apk"), "install-failed")
    assert_guest()
    device("shell", "am", "start", "-W", "-n", PACKAGE + "/com.kelsos.mbrc.ui.MainActivity")
    deadline = time.monotonic() + UI_TIMEOUT
    actions = []
    while time.monotonic() < deadline:
        assert_guest()
        path = "/data/local/tmp/screen.xml"
        output = device("shell", "uiautomator", "dump", path, check=False)
        if "dumped" not in output:
            time.sleep(0.5)
            continue
        action, point = target(device("exec-out", "cat", path))
        assert_guest()
        require(focused(), "foreground-lost")
        if action == "library":
            require(
                actions in (["drawer", "navigate"], ["dismiss", "drawer", "navigate"]),
                "unexpected-start",
            )
            return actions + [action]
        if point:
            require(action not in actions, "stuck-" + action)
            device("shell", "input", "tap", *point)
            actions.append(action)
        time.sleep(0.5)
    raise RuntimeError("navigation-timeout")


def main():
    require(
        socket.if_nameindex() == [(1, "lo")] and Path("/input.apk").is_file(), "network-isolation"
    )
    validate_apk()
    create_avd()
    adb("start-server")
    with open("/tmp/boot.log", "w") as log:
        process = sp.Popen(
            [
                "/sdk/emulator/emulator",
                "-avd",
                "check",
                "-port",
                "5554",
                "-no-snapshot",
                "-no-window",
                "-no-audio",
                "-no-boot-anim",
                "-gpu",
                "swiftshader_indirect",
                "-accel",
                "on",
                "-memory",
                "2048",
                "-cores",
                "2",
                "-no-metrics",
            ],
            stdout=log,
            stderr=sp.STDOUT,
        )
        try:
            actions = journey(boot(process))
        finally:
            process.terminate()
            try:
                process.wait(timeout=5)
            except sp.TimeoutExpired:
                process.kill()
                process.wait()
    print(json.dumps({"api": 35, "actions": actions}))
