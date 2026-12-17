#!/usr/bin/env bash
set -euo pipefail
out=ci-output/emulator/api-${EXPECTED_API:?Expected Android API is required}
mkdir -p "$out"
mapfile -t serials < <(adb devices | awk '$2 == "device" {print $1}')
[[ ${#serials[@]} == 1 && ${serials[0]} =~ ^emulator-[0-9]+$ ]]
serial=${serials[0]}
device() { adb -s "$serial" "$@"; }
api=$(device shell getprop ro.build.version.sdk | tr -d '\r')
package=org.munassiq.app.telegram.demo
apk=android/app/build/outputs/apk/telegramDemo/debug/app-telegram-demo-debug.apk
test_apk=android/app/build/outputs/apk/androidTest/telegramDemo/debug/app-telegram-demo-debug-androidTest.apk
cases=(
  org.munassiq.app.telegram.DemoDeviceTest#offlineCatalogAndHandoff
  org.munassiq.app.telegram.DemoWorkflowTest#persistsReviewHandoffRestoreAndReset
  org.munassiq.app.telegram.WorkspaceFileTest#failedCommitPreservesDraftAfterRestart
  org.munassiq.app.telegram.WorkspaceFileTest#legacyBackupTakesPrecedenceOverAnUnfinishedWrite
)
selected=$(IFS=,; printf '%s' "${cases[*]}")
printf '%s\n' "${#cases[@]}" > "$out/expected-tests.txt"
printf 'Source %s\nRun %s\nAttempt %s\nEmulator %s\nAPI %s\nCase %s\n' \
  "$GITHUB_SHA" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$serial" "$api" "$selected" > "$out/source.txt"
[[ "$api" == "$EXPECTED_API" ]]

capture() {
  timeout 10s adb -s "$serial" exec-out screencap -p > "$out/demo.png" || true
  timeout 10s adb -s "$serial" logcat -d -t 500 > "$out/logcat.txt" || true
}
restore_adb_shell=false
finish_evidence() {
  capture
  if [[ $restore_adb_shell == true ]]; then
    timeout 10s adb -s "$serial" unroot || true
  fi
}
trap finish_evidence EXIT

sha256sum "$apk" "$test_apk" > "$out/SHA256SUMS"
python3 -B .github/scripts/android-artifact.py inspect telegramDemo "$apk" > "$out/apk.json"

run_setup_command() {
  local attempt output status
  for attempt in 1 2 3; do
    printf 'API %s setup, attempt %s: %s\n' "$api" "$attempt" "$*" >&2
    if output=$(timeout --kill-after=2s 10s "$@"); then
      if [[ -n $output ]]; then
        printf '%s\n' "$output"
      fi
      return 0
    else
      status=$?
    fi
    printf 'API %s setup command exited %s: %s\n' "$api" "$status" "$*" >&2
    if (( attempt == 3 || ( status != 124 && status != 137 ) )); then
      return "$status"
    fi
    sleep 2
  done
}
run_setup_command "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs "$apk" > "$out/signer.txt"

radio_command() { run_setup_command adb -s "$serial" shell "$@"; }

set_adb_user() {
  local command=$1 expected_uid=$2 actual_uid
  run_setup_command adb -s "$serial" "$command"
  run_setup_command adb -s "$serial" wait-for-device
  actual_uid=$(radio_command id -u | tr -d '\r')
  if [[ $actual_uid != "$expected_uid" ]]; then
    printf 'ADB %s on API %s expected UID %s, got %s.\n' \
      "$command" "$api" "$expected_uid" "$actual_uid" >&2
    return 1
  fi
}

prepare_offline() {
  local wifi data airplane attempt settled=0
  if (( api == 24 )); then
    # This AOSP image denies CHANGE_WIFI_STATE to the ordinary shell user.
    restore_adb_shell=true
    set_adb_user root 0
  elif (( api >= 35 )); then
    radio_command cmd connectivity airplane-mode enable
  fi
  radio_command svc wifi disable
  radio_command svc data disable
  if (( api == 24 )); then
    set_adb_user unroot 2000
    restore_adb_shell=false
  elif (( api >= 35 )); then
    # The API 35 image can keep the mobile data preference on in airplane mode.
    radio_command settings put global mobile_data 0
  fi

  for attempt in {1..30}; do
    wifi=$(radio_command settings get global wifi_on | tr -d '\r')
    data=$(radio_command settings get global mobile_data | tr -d '\r')
    airplane=$(radio_command settings get global airplane_mode_on | tr -d '\r')
    printf 'Sample %s  wifi_on=%s  mobile_data=%s  airplane_mode_on=%s\n' \
      "$attempt" "$wifi" "$data" "$airplane" | tee -a "$out/network.txt"
    if [[ $wifi == 0 && $data == 0 && ( $api -lt 35 || $airplane == 1 ) ]]; then
      settled=$((settled + 1))
      if (( settled == 2 )); then
        return 0
      fi
    else
      settled=0
    fi
    sleep 1
  done
  printf 'Offline settings did not settle on API %s. See network.txt for observations.\n' "$api" >&2
  return 1
}
prepare_offline
device install "$apk"
device install -t "$test_apk"
device shell pm path "$package" > "$out/installation.txt"
device shell am instrument -w -r -e class "$selected" "$package.test/androidx.test.runner.AndroidJUnitRunner" |
  tee "$out/instrumentation.txt"
for case in "${cases[@]}"; do
  grep -Fq "INSTRUMENTATION_STATUS: test=${case##*#}" "$out/instrumentation.txt"
done
grep -q 'INSTRUMENTATION_CODE: -1' "$out/instrumentation.txt"
grep -Fq "OK (${#cases[@]} tests)" "$out/instrumentation.txt"
if grep -Eq 'FAILURES|INSTRUMENTATION_STATUS_CODE: -[1234]' "$out/instrumentation.txt"; then
  exit 1
fi
test "$(grep -c 'INSTRUMENTATION_STATUS_CODE: 0' "$out/instrumentation.txt")" -eq "${#cases[@]}"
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
python3 -B -c 'import sys; from pathlib import Path; p=Path(sys.argv[1]); assert p.read_bytes().startswith(bytes.fromhex("89504e470d0a1a0a")) and p.stat().st_size > 1000' "$out/demo.png"
trap - EXIT
