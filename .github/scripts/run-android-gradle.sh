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
if (( status != 0 )); then
  retry_reason=
  retry_options=()
  if grep -Eq "^[[:space:]]*> Could not (GET|HEAD) 'https?://[^']+'.*Received status code (429|502|503|504)([^0-9]|$)" "$gradle_log"; then
    retry_reason='A dependency download failed with a temporary HTTP error. Retrying once with cached dependencies.'
  elif ! grep -q '^> Task ' "$gradle_log" &&
       grep -Eq 'could not resolve plugin artifact|Received status code (429|502|503|504)' "$gradle_log"; then
    retry_reason='Dependency resolution failed before any Gradle task. Retrying once with refreshed dependencies.'
    retry_options=(--refresh-dependencies)
  fi
  if [[ -n "$retry_reason" ]]; then
    printf '%s\n' "$retry_reason"
    sleep 15
    status=0
    "${gradle_command[@]}" "${retry_options[@]}" 2>&1 | tee -a "$gradle_log" || status=$?
  fi
fi
duration=$((SECONDS - start))
restored_tasks=$(awk '/^> Task .* FROM-CACHE[[:space:]]*$/ {hits++} END {print hits+0}' "$gradle_log")
{
  printf '### Android build\n\n'
  printf -- '- Commit `%s`.\n' "$GITHUB_SHA"
  printf -- '- Gradle ran for %s seconds and exited with status %s.\n' "$duration" "$status"
  printf -- '- Gradle restored %s tasks from its build cache.\n\n' "$restored_tasks"
} >> "$GITHUB_STEP_SUMMARY"
exit "$status"
