"""Sideload upgrade and process-memory comparison on a fresh hosted emulator."""
import json
import os
from pathlib import Path
import re
import statistics
import time
from release_smoke import adb, shell, find, view

APP = "dev.folio.voice"


def click(label):
    x, y, right, bottom = find(label)
    shell("input", "tap", str((x + right) // 2), str((y + bottom) // 2))


def position():
    dump = shell("dumpsys", "media_session")
    for line in dump.splitlines():
        if "PlaybackState" in line and "position=" in line:
            return int(re.search(r"position=(-?[0-9]+)", line).group(1))
    raise AssertionError(dump)


def measure(label, apk, earlier):
    print(adb("install", "-r", apk))
    if earlier is None:
        print(adb("install", "-r", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"))
        view("Long-benchmark", "application/epub+zip")
        find("Long reading")
    # Start each app from a stopped process, with the same single EPUB present.
    shell("am", "force-stop", APP)
    launch = shell("am", "start", "-W", "-n", APP + "/.MainActivity")
    print(launch)
    click("Read Fixture Long-benchmark")
    click("Play")
    find("Pause")
    shell("input", "keyevent", "KEYCODE_HOME")
    shell("input", "keyevent", "KEYCODE_SLEEP")
    readings = []
    try:
        for sample in range(7):
            time.sleep(5)
            dump = shell("dumpsys", "meminfo", APP)
            Path(f"device-reports/{label}-{sample}.txt").write_text(dump)
            total = re.search(r"TOTAL(?: PSS:)? +([0-9]+)", dump)
            snapshot = dict(pssKiB=int(total.group(1)), position=position())
            print(label, snapshot)
            readings.append(snapshot)
        shell("input", "keyevent", "KEYCODE_MEDIA_PAUSE")
        time.sleep(2)
        end = position()
        assert end > readings[0]["position"]
        if earlier is not None:
            assert readings[0]["position"] >= earlier["pausedPosition"], "Upgrade lost reading position"
        return dict(version=label, launch=launch, readings=readings, pausedPosition=end,
                    medianPssKiB=statistics.median(x["pssKiB"] for x in readings))
    finally:
        shell("input", "keyevent", "KEYCODE_WAKEUP")
        shell("wm", "dismiss-keyguard")


if __name__ == "__main__":
    if os.getenv("GITHUB_ACTIONS") != "true" or shell("getprop", "ro.kernel.qemu").strip() != "1":
        raise SystemExit("Requires the disposable CI emulator")
    baseline = measure("1.0.5", "baseline/app/build/outputs/apk/debug/app-debug.apk", None)
    updated = measure("update", "app/build/outputs/apk/release/app-release.apk", baseline)
    Path("device-reports/comparison.json").write_text(json.dumps([baseline, updated], indent=2))
