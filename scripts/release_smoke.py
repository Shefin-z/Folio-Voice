"""Exercise the minified app on the disposable GitHub Android emulator."""
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=60)


def shell(*args):
    return adb("shell", *args)


def find(label, timeout=50):
    deadline = time.monotonic() + timeout
    labels = []
    while time.monotonic() < deadline:
        result = shell("uiautomator", "dump", "/sdcard/folio-ui.xml")
        if "dumped" not in result:
            continue
        root = ET.fromstring(shell("cat", "/sdcard/folio-ui.xml"))
        # Fresh emulator profiles show Android's own one-time immersive hint.
        if any(n.get("text") == "Viewing full screen" for n in root.iter("node")):
            for node in root.iter("node"):
                if node.get("text", "").casefold() == "got it":
                    x, y, right, bottom = map(int, re.findall(r"[0-9]+", node.get("bounds")))
                    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))
                    break
            continue
        labels = []
        for node in root.iter("node"):
            attrs = node.attrib
            labels.extend([attrs["text"], attrs["content-desc"]])
            if label in (attrs["content-desc"], attrs["text"]):
                return list(map(int, re.findall(r"[0-9]+", attrs["bounds"])))
    raise AssertionError((label, [x for x in labels if x]))


def view(name, mime):
    print(shell("am", "start", "-W", "-n", "dev.folio.voice/.MainActivity",
                "-a", "android.intent.action.VIEW", "-t", mime, "-d",
                "content://dev.folio.voice.test.fixtures/" + name))


def position():
    dump = shell("dumpsys", "media_session")
    start = dump.find("dev.folio.voice/Folio")
    if start < 0:
        start = dump.find("package=dev.folio.voice")
    match = re.search(r"state=PlaybackState \{state=(?:PLAYING\(3\)|3), position=([0-9]+)", dump[start:])
    if not match:
        raise AssertionError(dump)
    return int(match.group(1))


if __name__ == "__main__":
    if os.getenv("GITHUB_ACTIONS") != "true" or shell("getprop", "ro.kernel.qemu").strip() != "1":
        raise SystemExit("Requires the disposable CI emulator")
    Path("device-reports").mkdir(exist_ok=True)
    print(adb("install", "-r", "app/build/outputs/apk/release/app-release.apk"))
    print(adb("install", "-r", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"))
    if int(shell("getprop", "ro.build.version.sdk").strip()) >= 33:
        shell("pm", "grant", "dev.folio.voice", "android.permission.POST_NOTIFICATIONS")
    view("Mixed-release", "application/pdf")
    find("Printed river page 1", 100)
    print("Minified PDF opened")
    view("Long-release", "application/epub+zip")
    def tap(label):
        x, y, right, bottom = find(label)
        shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))
    tap("Long reading")
    tap("Full screen")
    tap("Long reading")
    find("Exit full screen")
    Path("device-reports/sentence-menu.png").write_bytes(
        subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=15))
    tap("Read from here")
    find("Pause")
    shell("input", "keyevent", "KEYCODE_BACK")
    find("Contents")
    find("Pause")
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("input", "keyevent", "KEYCODE_SLEEP")
    try:
        time.sleep(4)
        first = position()
        time.sleep(15)
        second = position()
        assert second > first, (first, second)
        print("Minified playback advanced", first, second)
        Path("device-reports/release-meminfo.txt").write_text(shell("dumpsys", "meminfo", "dev.folio.voice"))
        def capture(stage):
            for name in ["media_session", "power"]:
                Path(f"device-reports/{stage}-{name}.txt").write_text(shell("dumpsys", name))
        # The emulator modem receives a synthetic incoming call. This script
        # refuses to run outside a CI emulator and never dials out.
        def await_state(code):
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                dump = shell("dumpsys", "media_session")
                name = {2: "PAUSED", 3: "PLAYING"}[code]
                if "dev.folio.voice/Folio" in dump and any(f"state=PlaybackState {{state={state}," in dump for state in (code, f"{name}({code})")):
                    return
                time.sleep(.4)
            raise AssertionError(dump)
        try:
            print(adb("emu", "gsm", "call", "5550199"))
            time.sleep(2)
            capture("ringing")
            await_state(2)
            print("Incoming emulator call paused the book")
        finally:
            print(adb("emu", "gsm", "cancel", "5550199"))
        await_state(3)
        resumed = position()
        time.sleep(7)
        assert position() > resumed
        print("Narration resumed after the call")
        capture("playing")
        shell("input", "keyevent", "KEYCODE_MEDIA_STOP")
        time.sleep(3)
        capture("stopped")
        def held(stage):
            dump = Path(f"device-reports/{stage}-power.txt").read_text()
            return any("PARTIAL_WAKE_LOCK" in line and "folio:narration" in line for line in dump.splitlines())
        assert held("playing") and not held("stopped")
        services = shell("dumpsys", "activity", "services", "dev.folio.voice")
        Path("device-reports/stopped-services.txt").write_text(services)
        assert not any("ServiceRecord{" in line and ".Playback" in line for line in services.splitlines())
    finally:
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("wm", "dismiss-keyguard")
