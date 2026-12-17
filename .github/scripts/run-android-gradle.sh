#!/usr/bin/env bash
set -euo pipefail
gradle_command=(./android/gradlew --project-dir android --no-daemon --console=plain "$@")
if [[ -z "${GITHUB_STEP_SUMMARY:-}" ]]; then
  exec "${gradle_command[@]}"
fi

gradle_log=$(mktemp)
trap 'rm -f -- "$gradle_log"' EXIT
start=$SECONDS
status=0
"${gradle_command[@]}" 2>&1 | tee "$gradle_log" || status=$?
duration=$((SECONDS - start))
restored_tasks=$(awk '/^> Task .* FROM-CACHE[[:space:]]*$/ {hits++} END {print hits+0}' "$gradle_log")
{
  printf '### Android build\n\n'
  printf -- '- Commit `%s`.\n' "$GITHUB_SHA"
  printf -- '- Gradle ran for %s seconds and exited with status %s.\n' "$duration" "$status"
  printf -- '- Gradle restored %s tasks from its build cache.\n\n' "$restored_tasks"
} >> "$GITHUB_STEP_SUMMARY"
exit "$status"
