#!/usr/bin/env bash
set -euo pipefail
out=ci-output/emulator
mkdir -p "$out"
mapfile -t serials < <(adb devices | awk '$2 == "device" {print $1}')
[[ ${#serials[@]} == 1 && ${serials[0]} =~ ^emulator-[0-9]+$ ]]
serial=${serials[0]}
device() { adb -s "$serial" "$@"; }
package=org.munassiq.app.telegram.demo
apk=android/app/build/outputs/apk/telegramDemo/debug/app-telegram-demo-debug.apk
test_apk=android/app/build/outputs/apk/androidTest/telegramDemo/debug/app-telegram-demo-debug-androidTest.apk
case_ui=org.munassiq.app.telegram.DemoDeviceTest#offlineCatalogAndHandoff
case_workflow=org.munassiq.app.telegram.DemoWorkflowTest#persistsReviewHandoffRestoreAndReset
selected="$case_ui,$case_workflow"
printf 'Source %s\nRun %s\nAttempt %s\nEmulator %s\nAPI %s\nCase %s\n' \
  "$GITHUB_SHA" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$serial" \
  "$(device shell getprop ro.build.version.sdk | tr -d '\r')" "$selected" > "$out/source.txt"
sha256sum "$apk" "$test_apk" > "$out/SHA256SUMS"
python3 -B .github/scripts/android-artifact.py inspect telegramDemo "$apk" > "$out/apk.json"
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$apk" > "$out/signer.txt"
device shell settings put global airplane_mode_on 1
device shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true
device shell svc wifi disable
device shell svc data disable
[[ $(device shell settings get global airplane_mode_on | tr -d '\r') == 1 ]]
device install "$apk"
device install -t "$test_apk"
device shell pm path "$package" > "$out/installation.txt"
capture() {
  device exec-out screencap -p > "$out/demo.png" || true
  device logcat -d -t 500 > "$out/logcat.txt" || true
}
trap capture EXIT
device shell am instrument -w -r -e class "$selected" "$package.test/androidx.test.runner.AndroidJUnitRunner" |
  tee "$out/instrumentation.txt"
grep -q 'INSTRUMENTATION_STATUS: test=offlineCatalogAndHandoff' "$out/instrumentation.txt"
grep -q 'INSTRUMENTATION_STATUS: test=persistsReviewHandoffRestoreAndReset' "$out/instrumentation.txt"
grep -q 'INSTRUMENTATION_CODE: -1' "$out/instrumentation.txt"
grep -q 'OK (2 tests)' "$out/instrumentation.txt"
if grep -Eq 'FAILURES|INSTRUMENTATION_STATUS_CODE: -[1234]' "$out/instrumentation.txt"; then
  exit 1
fi
test "$(grep -c 'INSTRUMENTATION_STATUS_CODE: 0' "$out/instrumentation.txt")" -eq 2
device shell am start -W -n "$package/org.munassiq.app.telegram.TelegramActivity"
package_process() {
  device shell ps | tr -d '\r' | awk -v package="$package" '$NF == package {print; found=1} END {exit !found}'
}
for attempt in {1..15}; do
  package_process > "$out/process.txt" && break
  sleep 1
done
test -s "$out/process.txt"
sleep 2
capture
python3 -B -c 'from pathlib import Path; p=Path("ci-output/emulator/demo.png"); assert p.read_bytes().startswith(bytes.fromhex("89504e470d0a1a0a")) and p.stat().st_size > 1000'
trap - EXIT
