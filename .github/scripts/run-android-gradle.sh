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
# Name the failure in a workflow annotation, so it is readable without the raw logs.
report_gradle_failure() {
  local log=$1 status=$2 failure_details='' part
  local exec_failed lint_found lint_errors kotlin_errors top_warnings
  exec_failed=$(grep -m 3 "Execution failed for task" "$log" || true)
  lint_found=$(grep -m 3 "Lint found" "$log" || true)
  lint_errors=$(grep -m 40 ": Error:" "$log" | sed 's#.*/##' | awk '!seen[$0]++ { print; if (++n >= 6) exit }' | cut -c 1-180 || true)
  kotlin_errors=$(grep -m 40 "^e: " "$log" | awk '!seen[$0]++ { print; if (++n >= 6) exit }' | cut -c 1-200 || true)
  top_warnings=$(top_warning_checks "$log")
  for part in "$exec_failed" "$lint_found" "$lint_errors" "$kotlin_errors"; do
    [[ -n $part ]] || continue
    failure_details+="${failure_details:+$'\n'}$part"
  done
  if [[ -n $top_warnings ]]; then
    failure_details+="${failure_details:+$'\n'}Top warning checks: $top_warnings"
  fi
  if [[ -z $failure_details ]]; then
    failure_details=$(awk '
      /FAILURE: Build failed/ { grab = 1 }
      grab { print; if (++lines >= 8) exit }
    ' "$log")
  fi
  [[ -n $failure_details ]] || failure_details=$(tail -n 6 "$log")
  failure_details=${failure_details//%/%25}
  failure_details=${failure_details//$'\n'/%0A}
  printf '::error title=Android build failed::Gradle exited with status %s. %s\n' "$status" "$failure_details"
}

# Tally lint warning checks as "[Check]=count" pairs, most frequent first.
top_warning_checks() {
  local log=$1
  grep ": Warning:" "$log" | sed -n 's/.*\(\[[A-Za-z0-9]*\]\).*$/\1/p' | sort | uniq -c | sort -rn | head -8 | awk '{ printf "%s=%s ", $2, $1 }' || true
}

# Count lint and Kotlin compiler warnings so a successful build still reports them.
# Lint counts come from the XML reports when present, because cached lint tasks
# replay no warning lines to the log.
report_gradle_warnings() {
  local log=$1 lint_warnings=0 kotlin_warnings top_warnings='' ids=''
  local reports=(android/app/build/reports/lint-results-*.xml)
  if [[ -e ${reports[0]} ]]; then
    ids=$(awk '/<issue/{id=""} /id="/{match($0,/id="[^"]+"/); if(RSTART) id=substr($0,RSTART+4,RLENGTH-5)} /severity="Warning"/{if(id!="") print id}' "${reports[@]}" 2>/dev/null || true)
  fi
  if [[ -n $ids ]]; then
    lint_warnings=$(printf '%s\n' "$ids" | wc -l)
    top_warnings=$(printf '%s\n' "$ids" | sort | uniq -c | sort -rn | head -8 | awk '{ printf "[%s]=%s ", $2, $1 }')
  else
    lint_warnings=$(grep -c ": Warning:" "$log" || true)
    top_warnings=$(top_warning_checks "$log")
  fi
  kotlin_warnings=$(grep -c "^w: " "$log" || true)
  if (( lint_warnings > 0 || kotlin_warnings > 0 )); then
    printf '::notice title=Gradle warnings::%s lint warnings (%s) and %s Kotlin warnings in the build log.\n' \
      "$lint_warnings" "$top_warnings" "$kotlin_warnings"
  fi
}

duration=$((SECONDS - start))
restored_tasks=$(awk '/^> Task .* FROM-CACHE[[:space:]]*$/ {hits++} END {print hits+0}' "$gradle_log")
{
  printf '### Android build\n\n'
  printf -- '- Commit `%s`.\n' "$GITHUB_SHA"
  printf -- '- Gradle ran for %s seconds and exited with status %s.\n' "$duration" "$status"
  printf -- '- Gradle restored %s tasks from its build cache.\n\n' "$restored_tasks"
} >> "$GITHUB_STEP_SUMMARY"
if (( status != 0 )); then
  report_gradle_failure "$gradle_log" "$status"
else
  report_gradle_warnings "$gradle_log"
fi
exit "$status"
