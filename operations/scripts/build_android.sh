#!/usr/bin/env bash
# Run manually by the user. Select exact tools for this command only.
set -euo pipefail
project_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
android_tools_root="${MUNASSIQ_ANDROID_TOOLS_ROOT:-/opt/android-shared}"
android_sdk="$android_tools_root/Sdk"
android_gradle="$project_dir/android/gradlew"
if [[ ! -x "$android_gradle" || ! -f "$android_sdk/platforms/android-35/android.jar" || ! -x "$android_sdk/build-tools/35.0.0/aapt2" ]]; then
  echo 'Required wrapper or SDK components are missing. Check the shared tool guide before installing.' >&2
  exit 1
fi
variant=BackendLive
build_type=Debug
validation=false
while [[ $# -gt 0 ]]; do
  case "$1" in
    --telegram) variant=TelegramLive ;;
    --telegram-demo) variant=TelegramDemo ;;
    --release) build_type=Release ;;
    --validation) validation=true ;;
    *) break ;;
  esac
  shift
done
android_task=":app:assemble${variant}${build_type}"
if [[ $validation == true && ( $variant != BackendLive || $build_type == Release ) ]]; then
  echo '--validation selects the backend debug app.' >&2
  exit 1
fi
if [[ $variant == BackendLive ]]; then
  if [[ $validation == true ]]; then
    validation_config="$(mktemp /tmp/munassiq-validation-XXXXXX.properties)"
    trap 'rm -f "$validation_config"' EXIT
    printf '%s\n' 'server.origin=https://192.0.2.1' > "$validation_config"
    python3 -B "$project_dir/operations/scripts/prepare_android.py" --config "$validation_config" --validation
  elif [[ -f "$project_dir/android/deployment.properties" ]]; then
    python3 -B "$project_dir/operations/scripts/prepare_android.py"
  elif [[ $build_type == Release || ! -f "$project_dir/android/app/src/deployment/server.properties" ]]; then
    echo 'Configure android/deployment.properties, or explicitly use --validation for a non-connecting APK.' >&2
    exit 1
  fi
fi
# These environment values apply only to Gradle and its child processes.
env ANDROID_HOME="$android_sdk" ANDROID_SDK_ROOT="$android_sdk" \
  "$android_gradle" --project-dir "$project_dir/android" "$android_task" "$@"
