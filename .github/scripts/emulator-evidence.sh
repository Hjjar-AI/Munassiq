#!/usr/bin/env bash
set -euo pipefail
out=ci-output/emulator/api-${EXPECTED_API:?Expected Android API is required}
mkdir -p "$out"
adb_with_timeout() {
  local limit=$1
  shift
  timeout --kill-after=5s "$limit" adb "$@"
}
devices=$(adb_with_timeout 15s devices)
mapfile -t serials < <(awk '$2 == "device" {print $1}' <<< "$devices")
[[ ${#serials[@]} == 1 && ${serials[0]} =~ ^emulator-[0-9]+$ ]]
serial=${serials[0]}
device() { adb_with_timeout 30s -s "$serial" "$@"; }
api=$(device shell getprop ro.build.version.sdk | tr -d '\r')
package=org.munassiq.app.telegram.demo
apk=android/app/build/outputs/apk/telegramDemo/debug/app-telegram-demo-debug.apk
test_apk=android/app/build/outputs/apk/androidTest/telegramDemo/debug/app-telegram-demo-debug-androidTest.apk
live_package=org.munassiq.app.telegram.preview
live_apk=android/app/build/outputs/apk/telegramLive/debug/app-telegram-live-debug.apk
live_test_apk=android/app/build/outputs/apk/androidTest/telegramLive/debug/app-telegram-live-debug-androidTest.apk
backend_package=org.munassiq.app
backend_apk=android/app/build/outputs/apk/backendLive/debug/app-backend-live-debug.apk
backend_test_apk=android/app/build/outputs/apk/androidTest/backendLive/debug/app-backend-live-debug-androidTest.apk
backend_cases=(
  org.munassiq.app.ui.BackendPresentationTest#validationSettingsShowsCreditsAndReturnsToBrowse
  org.munassiq.app.ui.BackendPresentationTest#listingCardKeepsOpenAndOrganizerEditIndependent
  org.munassiq.app.ui.BackendPresentationTest#submitLabelsDistinguishAccountActionsFromEdits
  org.munassiq.app.ui.BackendPresentationTest#notificationDeepLinkOpensOccurrenceAndBackRestoresThePreviousDestination
  org.munassiq.app.ui.BackendPresentationTest#noticesWithoutAnEventPageOpenTheListThatExplainsThem
  org.munassiq.app.ui.BackendPresentationTest#cancelledOccurrenceKeepsItsScheduleAndHidesRegistrationAndReminderActions
  org.munassiq.app.ui.BackendPresentationTest#organizerFormRejectsBothMissingAndAmbiguousLocalTimes
  org.munassiq.app.ui.BackendPresentationTest#applyingSearchKeepsArabicAndQueryPunctuationTogetherAndBackRestoresBrowse
  org.munassiq.app.ui.BackendPresentationTest#guestRegistrationsOfferSignInAndLeaveLoginDisabledUntilBothFieldsAreFilled
  org.munassiq.app.ui.BackendPresentationTest#registrationActionsFollowWaitlistReconfirmationAndCancellationStates
  org.munassiq.app.ui.BackendPresentationTest#optionalCityCanBeClearedWhenTheReferenceLookupIsUnavailable
  org.munassiq.app.ui.BackendEventRulesTest#eventTimesUseTheEventsOwnZoneAndNeverADash
  org.munassiq.app.ui.BackendEventRulesTest#aSeriesShowsItsNextDateAndSaysWhenItIsOverOrCancelled
  org.munassiq.app.ui.BackendEventRulesTest#theServersClockWinsOverOutdatedRulesOnThePhone
  org.munassiq.app.ui.BackendEventRulesTest#registrationButtonsDisappearWhenTheirDeadlineHasPassed
  org.munassiq.app.ui.BackendEventRulesTest#filtersSurviveTheirOwnAddress
  org.munassiq.app.ui.BackendEventRulesTest#aSearchCanHaveSeveralWordsAndIsSentWithoutTheSpacesAroundIt
  org.munassiq.app.ui.BackendEventRulesTest#workingHoursKeepOvernightRangesAndTheApisDayNumbers
  org.munassiq.app.ui.BackendEventRulesTest#publishedEventsLeaveTheirDatesToReschedulingWhichKeepsTheLength
  org.munassiq.app.ui.BackendLocalDataTest#cachedQueriesAreIsolatedByAccountAndOnlyMatchingRowsAreReplaced
  org.munassiq.app.ui.BackendLocalDataTest#cacheExpiresOldRowsAndKeepsTheNewest250
  org.munassiq.app.ui.BackendLocalDataTest#signingOutWithNoServerStillClearsSessionPrivateCacheAndExports
  org.munassiq.app.ui.BackendLocalDataTest#nestedServerErrorsLocalizeKnownMessagesAndKeepUserAuthoredReasons
  org.munassiq.app.ui.BackendDeviceActionsTest#calendarHandoffPreservesBothInstantsForAnOvernightLecture
  org.munassiq.app.ui.BackendDeviceActionsTest#sharingKeepsTheBilingualTitleAndLinkAndFileViewingGrantsReadAccess
)
cases=(
  org.munassiq.app.telegram.DemoDeviceTest#offlineCatalogAndHandoff
  org.munassiq.app.telegram.DemoDeviceTest#catalogStateSurvivesNavigationAndTabs
  org.munassiq.app.telegram.DemoDeviceTest#damascusWeekAndDisplayStatusBoundaries
  org.munassiq.app.telegram.DemoDeviceTest#mapPinProjectsBackIntoTheDisplayedViewport
  org.munassiq.app.telegram.DemoDeviceTest#mapFilterHidesUnmappedEventsAndClearingRestoresThem
  org.munassiq.app.telegram.DemoDeviceTest#searchFindsArabicAndEnglishLectureNumbersAndRecoversFromNoResults
  org.munassiq.app.telegram.DemoDeviceTest#archiveShowsPastLecturesAndCanReturnToUpcomingLectures
  org.munassiq.app.telegram.DemoDeviceTest#readerInviteEnablesBrowsingAndFavoritesWithoutShowingEditorControls
  org.munassiq.app.telegram.DemoDeviceTest#savedListingOpensFromYouAndCanBeRemoved
  org.munassiq.app.telegram.DemoDeviceTest#manualReminderCanBeChangedAndRemovedWithoutRemovingTheFavorite
  org.munassiq.app.telegram.DemoDeviceTest#openingNotificationsSettingsIsQuietAndTestButtonPostsAnAndroidNotification
  org.munassiq.app.telegram.DemoDeviceTest#cancellingDiscardKeepsEditsAndConfirmingReturnsToCatalog
  org.munassiq.app.telegram.SharedComposeTest#cancellingTimeDoesNotCommitDate
  org.munassiq.app.telegram.SharedComposeTest#pullToRefreshRequiresAFullyPulledGesture
  org.munassiq.app.telegram.SharedComposeTest#pullToRefreshIgnoresScrollingWithinResultsAndRepeatPullsWhileBusy
  org.munassiq.app.telegram.SharedComposeTest#eventCrossingDamascusMidnightShowsTheEndDateInBothCardLayouts
  org.munassiq.app.telegram.SharedComposeTest#splashAndCatalogBackgroundsAgreeAndCardsStayDistinctWithDynamicColor
  org.munassiq.app.telegram.SharedComposeTest#draftReviewShowsChangedFieldsAndRevealsUnchangedFieldsOnRequest
  org.munassiq.app.telegram.SharedComposeTest#staleDraftOffersReapplyAndRequiresReviewBeforePublishIsAvailable
  org.munassiq.app.telegram.SharedComposeTest#removingTheSelectedCategoryRestoresTheUnfilteredResults
  org.munassiq.app.telegram.SharedComposeTest#serviceFiltersCombineAndUpdateWhenPublishedHoursEnd
  org.munassiq.app.telegram.SharedComposeTest#refreshTurnNoticeInvokesRefreshAndHidesTheActionWhileBusy
  org.munassiq.app.telegram.SharedComposeTest#removedDraftCategoryCanBeClearedBeforeReapplying
  org.munassiq.app.telegram.SharedComposeTest#listingActionsOpenDirectionsShareAndCalendar
  org.munassiq.app.telegram.SharedComposeTest#savedEventUpdatesOpenMovedListingsAndAllowRemovedListingsToBeDismissed
  org.munassiq.app.telegram.CatalogWorkbookTest#workbookAcceptsInlineAndSharedTextCells
  org.munassiq.app.telegram.CatalogWorkbookTest#workbookRejectsFormulasInsteadOfImportingCachedResults
  org.munassiq.app.telegram.SharedComposeTest#manualDateEntrySurvivesSwitchingBackToPicker
  org.munassiq.app.telegram.SharedComposeTest#searchImeKeepsQueryAndClearResetsIt
  org.munassiq.app.telegram.SharedComposeTest#warningCanBeDismissedAndBusySubmitCannotRun
  org.munassiq.app.telegram.SharedComposeTest#dismissingAConfirmationDoesNotInvokeItsAction
  org.munassiq.app.telegram.SharedComposeTest#dropdownSelectionAndPasswordVisibilityExposeCurrentState
  org.munassiq.app.telegram.DemoEditorPresentationTest#malformedCoordinatesBlockSaveAndClearingThemRecovers
  org.munassiq.app.telegram.DemoEditorPresentationTest#contactAndDescriptionLineBreaksSurviveSave
  org.munassiq.app.telegram.DemoEditorPresentationTest#filteringOfflinePlacesHandlesNoMatchesAndLeavesPinUnchanged
  org.munassiq.app.telegram.DemoEditorPresentationTest#endBeforeStartCannotSaveAnEvent
  org.munassiq.app.telegram.DemoEditorPresentationTest#copyingSplitHoursReplacesOnlySelectedDays
  org.munassiq.app.telegram.DemoEditorPresentationTest#servicePriceRequiresCurrencyAndNormalizesArabicDigits
  org.munassiq.app.telegram.DemoEditorPresentationTest#enteringOnlyAnEventStartFillsAnEndAcrossDamascusMidnight
  org.munassiq.app.telegram.DemoEditorPresentationTest#turningOffOptionalServiceDatesClearsThemEvenAfterInvalidInput
  org.munassiq.app.telegram.DemoEditorPresentationTest#panningTheMapKeepsThePinUntilTheUserChoosesANewPoint
  org.munassiq.app.telegram.DemoEditorPresentationTest#restoredListingFormKeepsOriginalListingAndUnfinishedInput
  org.munassiq.app.telegram.DemoWorkflowTest#persistsReviewHandoffRestoreAndReset
  org.munassiq.app.telegram.DemoWorkflowTest#competingPublicationKeepsLocalDraftForExplicitReviewAfterRestart
  org.munassiq.app.telegram.DemoWorkflowTest#invalidBackupLeavesEnrollmentIntactAndAValidBackupCanStillBeOpened
  org.munassiq.app.telegram.DemoNotificationsTest#advancedClockPostsOfflineReminderAndChecksNewEventsOnReconnection
  org.munassiq.app.telegram.DemoNotificationsTest#rescheduledLectureRemindsAtItsNewDueTimeExactlyOnce
  org.munassiq.app.telegram.DemoNotificationsTest#removingFavoriteOrTurningItsReminderOffSuppressesDueAlerts
  org.munassiq.app.telegram.DemoNotificationsTest#changingDefaultAffectsOnlyNewFavoritesAndOnlyTheCurrentCatalog
  org.munassiq.app.telegram.WorkspaceFileTest#failedCommitPreservesDraftAfterRestart
  org.munassiq.app.telegram.WorkspaceFileTest#legacyBackupTakesPrecedenceOverAnUnfinishedWrite
)
live_cases=(
  org.munassiq.app.telegram.LiveFixturesTest#ownerVerificationPersistsInSealedWorkspaceAndResetRemovesIt
  org.munassiq.app.telegram.LiveFixturesTest#tileResponseIsCachedWithinItsFreshnessWindow
  org.munassiq.app.telegram.LiveFixturesTest#expiredTilesRevalidateAndReuseTheImageWhenProviderReturnsNotModified
  org.munassiq.app.telegram.LiveFixturesTest#throttledMapDoesNotImmediatelyRetryAndNoStoreTilesAreNeverSaved
  org.munassiq.app.telegram.LiveFixturesTest#unusableTileCanBeRetriedWithoutCachingTheFailedResponse
  org.munassiq.app.telegram.LiveFixturesTest#sharedInviteExposesTheInviteMimeTypeAndExactFileContents
  org.munassiq.app.telegram.LiveSchedulingTest#replacementRemindersUseTheNewStartAndAreImportedOnlyOnce
  org.munassiq.app.telegram.LiveSchedulingTest#unchangedReminderIsReusedAndReschedulingOrRemovingFavoriteUpdatesAlarm
  org.munassiq.app.telegram.LiveSchedulingTest#changingAlertCategoriesSeedsExistingEventsAndTurningAlertsOffCancelsPolling
  org.munassiq.app.telegram.LiveSchedulingTest#reminderWhoseLeadTimeHasPassedWaitsForANewFutureStart
  org.munassiq.app.telegram.LiveSchedulingTest#lostAlarmIsRecreatedFromTheSavedReminder
  org.munassiq.app.telegram.LiveSchedulingTest#bootRestoresAnUndeliveredAlarmWhoseEventHasNotStarted
  org.munassiq.app.telegram.LiveSchedulingTest#foregroundCatalogMarksOnlyShownEventsForTheCurrentProject
  org.munassiq.app.telegram.LiveSchedulingTest#deliveryRefreshesAndSkipsMovedOrRemovedEvents
  org.munassiq.app.telegram.LiveSchedulingTest#offlineDeliveryLabelsCachedDetailsAndDoesNotNotifyTwice
  org.munassiq.app.telegram.LiveSchedulingTest#deliveryUsesCurrentDetailsAndSkipsEarlyOrDisabledReminders
)
selected=$(IFS=,; printf '%s' "${cases[*]}")
printf '%s\n' "$((${#cases[@]} + ${#live_cases[@]} + ${#backend_cases[@]}))" > "$out/expected-tests.txt"
printf 'Source %s\nRun %s\nAttempt %s\nEmulator %s\nAPI %s\nDemo cases %s\nLive cases %s\nBackend cases %s\n' \
  "$GITHUB_SHA" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$serial" "$api" "$selected" "${live_cases[*]}" "${backend_cases[*]}" > "$out/source.txt"
[[ "$api" == "$EXPECTED_API" ]]

capture() {
  adb_with_timeout 10s -s "$serial" exec-out screencap -p > "$out/demo.png" || true
  adb_with_timeout 10s -s "$serial" logcat -d -t 500 > "$out/logcat.txt" || true
}
restore_adb_shell=false
finish_evidence() {
  capture
  if [[ $restore_adb_shell == true ]]; then
    adb_with_timeout 10s -s "$serial" unroot || true
  fi
}
trap finish_evidence EXIT

sha256sum "$apk" "$test_apk" "$live_apk" "$live_test_apk" "$backend_apk" "$backend_test_apk" > "$out/SHA256SUMS"
python3 -B .github/scripts/android-artifact.py inspect telegramDemo "$apk" > "$out/apk.json"
python3 -B .github/scripts/android-artifact.py inspect telegramLive "$live_apk" preview > "$out/live-apk.json"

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
  local wifi data airplane wifi_status offline attempt settled=0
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
    offline=false
    if (( api >= 35 )); then
      # Android 15 also records 3 when airplane mode turns Wi-Fi off.
      wifi_status=$(radio_command cmd wifi status | tr -d '\r')
      wifi_status=${wifi_status%%$'\n'*}
      printf 'Sample %s  %s\n' "$attempt" "$wifi_status" | tee -a "$out/network.txt"
      if [[ $airplane == 1 && $data == 0 && ( $wifi == 0 || $wifi == 3 ) && $wifi_status == 'Wifi is disabled' ]]; then
        offline=true
      fi
    elif [[ $wifi == 0 && $data == 0 ]]; then
      offline=true
    fi
    if [[ $offline == true ]]; then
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

install_apk() {
  local file=$1 attempt status
  shift
  for attempt in 1 2; do
    printf 'API %s installing %s (attempt %s).\n' "$api" "${file##*/}" "$attempt"
    # Push the APK first so Package Manager does not depend on a live install stream.
    if adb_with_timeout 90s -s "$serial" install --no-streaming -r "$@" "$file"; then
      return 0
    else
      status=$?
    fi
    printf 'API %s install of %s exited %s.\n' "$api" "${file##*/}" "$status" >&2
    if (( attempt == 2 || ( status != 124 && status != 137 ) )); then
      return "$status"
    fi
    device wait-for-device || return
  done
}

# Name the failing tests in a workflow annotation, so the run page shows them
# even when nobody downloads the evidence artifacts.
report_suite_failure() {
  local target=$1 log=$2 expected=$3 passed=0 failed_names=''
  if [[ -f $log ]]; then
    passed=$(tr -d '\r' < "$log" | awk '/^INSTRUMENTATION_STATUS_CODE: 0[[:space:]]*$/ {n++} END {print n+0}')
    failed_names=$(tr -d '\r' < "$log" | awk '
      /^INSTRUMENTATION_STATUS: class=/ { cls = $0; sub(/^.*class=/, "", cls) }
      /^INSTRUMENTATION_STATUS: test=/ { tst = $0; sub(/^.*test=/, "", tst) }
      /^INSTRUMENTATION_STATUS: stack=/ {
        if (stack == "") { stack = $0; sub(/^.*stack=/, "", stack); sub(/^[[:space:]]+/, "", stack) }
      }
      /\.kt:[0-9]+\)/ {
        if (frame == "" && index($0, cls) > 0) { frame = $0; sub(/^[[:space:]]*at /, "", frame); sub(/^.*\(/, "(", frame) }
      }
      /^INSTRUMENTATION_STATUS_CODE: / {
        code = $0; sub(/^.*CODE: /, "", code); gsub(/[[:space:]]/, "", code)
        if (code == "0") { stack = ""; frame = "" }
        else if (code != "1") {
          c++
          if (c <= 8) {
            if (c > 1) sep = ", "
            printf "%s%s#%s", sep, cls, tst
            if (stack != "") printf " (%s)", substr(stack, 1, 140)
            if (frame != "") printf " %s", frame
          }
          stack = ""; frame = ""
        }
      }
      END { if (c > 8) printf ", +%d more", c - 8 }
    ')
  fi
  [[ -n $failed_names ]] || failed_names='no completed test results in the log'
  failed_names=${failed_names//%/%25}
  printf '::error title=API %s %s::Passed %s of %s tests. Failed: %s
' \
    "$api" "$target" "$passed" "$expected" "$failed_names"
}

run_suite() {
  local target=$1 log=$2 case selectors runner status
  shift 2
  selectors=$(IFS=,; printf '%s' "$*")
  printf 'API %s running %s (%s tests).\n' "$api" "$target" "$#"
  runner=$(device shell pm list instrumentation | tr -d '\r' | awk -v target="(target=$target)" '
    $2 == target && $1 ~ /\/androidx.test.runner.AndroidJUnitRunner$/ {
      sub(/^instrumentation:/, "", $1); print $1
    }') || return
  if [[ -z "$runner" || "$runner" == *$'\n'* ]]; then
    printf 'API %s expected one instrumentation runner for %s.\n' "$api" "$target" >&2
    report_suite_failure "$target" "$log" "$#"
    return 1
  fi
  adb_with_timeout 300s -s "$serial" shell am instrument -w -r -e class "$selectors" "$runner" |
    tee "$log" || {
    status=$?
    printf 'API %s instrumentation for %s exited %s.\n' "$api" "$target" "$status" >&2
    report_suite_failure "$target" "$log" "$#"
    return "$status"
  }
  for case in "$@"; do
    if ! grep -Fxq "INSTRUMENTATION_STATUS: test=${case##*#}" "$log"; then
      report_suite_failure "$target" "$log" "$#"
      return 1
    fi
  done
  if ! grep -q 'INSTRUMENTATION_CODE: -1' "$log"; then
    report_suite_failure "$target" "$log" "$#"
    return 1
  fi
  if ! grep -Fq "OK ($# tests)" "$log"; then
    report_suite_failure "$target" "$log" "$#"
    return 1
  fi
  if grep -Eq 'FAILURES|INSTRUMENTATION_STATUS_CODE: -[1234]' "$log"; then
    report_suite_failure "$target" "$log" "$#"
    return 1
  fi
  if ! test "$(grep -c 'INSTRUMENTATION_STATUS_CODE: 0' "$log")" -eq "$#"; then
    report_suite_failure "$target" "$log" "$#"
    return 1
  fi
}

suite_failed=0
if ! (install_apk "$live_apk" &&
      install_apk "$live_test_apk" -t &&
      run_suite "$live_package" "$out/live-instrumentation.txt" "${live_cases[@]}"); then
  printf 'API %s Telegram Live checks failed.\n' "$api" >&2
  printf '::error title=API %s Telegram Live checks::The suite did not pass.\n' "$api"
  suite_failed=1
fi
if ! (install_apk "$backend_apk" &&
      install_apk "$backend_test_apk" -t &&
      run_suite "$backend_package" "$out/backend-instrumentation.txt" "${backend_cases[@]}"); then
  printf 'API %s backend validation checks failed.\n' "$api" >&2
  printf '::error title=API %s backend validation checks::The suite did not pass.\n' "$api"
  suite_failed=1
fi
if ! (install_apk "$apk" &&
      install_apk "$test_apk" -t &&
      device shell pm path "$package" > "$out/installation.txt" &&
      run_suite "$package" "$out/instrumentation.txt" "${cases[@]}"); then
  printf 'API %s Telegram demo checks failed.\n' "$api" >&2
  printf '::error title=API %s Telegram demo checks::The suite did not pass.\n' "$api"
  exit 1
fi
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
exit "$suite_failed"
