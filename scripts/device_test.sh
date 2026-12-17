#!/usr/bin/env bash
set -euo pipefail
mkdir -p device-reports
capture() {
  timeout 15 adb logcat -d > device-reports/logcat.txt || true
  [[ -s device-reports/device-reader.png ]] || timeout 15 adb exec-out run-as dev.folio.voice cat cache/device-reader.png > device-reports/device-reader.png || true
}
if [[ "${GITHUB_ACTIONS:-}" != true || "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" != 1 ]]; then
  echo "Run this script only on the disposable CI emulator."
  exit 1
fi
trap capture EXIT
chmod +x gradlew
curl --fail --location --retry 3 https://f-droid.org/repo/com.reecedunn.espeak_22.apk --output "$RUNNER_TEMP/espeak.apk"
adb install -r "$RUNNER_TEMP/espeak.apk"
adb shell am start -W -n com.reecedunn.espeak/.DownloadVoiceData
sleep 10
adb shell monkey -p com.reecedunn.espeak -c android.intent.category.LAUNCHER 1
sleep 10
adb shell settings put secure tts_default_synth com.reecedunn.espeak
adb shell svc wifi disable
adb shell svc data disable
if [[ "${COMPARE:-}" == true ]]; then
  python3 -u scripts/compare_playback.py
  exit 0
fi
adb shell locksettings set-disabled false
adb shell settings put secure lock_screen_lock_after_timeout 0
if [[ "${MODERN:-}" == true ]]; then
  ./gradlew :app:assembleDebugAndroidTest
else
  ./gradlew connectedDebugAndroidTest --stacktrace -Pandroid.testInstrumentationRunnerArguments.requireKeyguard=true "-Pandroid.testInstrumentationRunnerArguments.screenOffSeconds=${SCREEN_OFF_SECONDS:-24}"
  capture
fi
./gradlew :app:assembleRelease -PfolioUpdate --stacktrace
python3 -u scripts/release_smoke.py
