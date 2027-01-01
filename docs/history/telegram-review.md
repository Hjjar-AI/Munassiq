# Telegram pilot review · historical record

See [the current plan](../plan.md) for decisions made since this review.

This note covers **Telegram Live and its offline demo**. Telegram Live uses Telegram for the shared catalog and OpenStreetMap for map previews. The Django backend edition has its own deployment and release plan. No external catalog backend is part of this review.

**Current direction:** Keep automatic in-app updates with the current invites for a trusted Telegram pilot. There is no fixed reader cap. The trust requirement comes from the invite: it gives a reader the shared credentials used to publish changes. Removing a reader in the app does not revoke credentials they already received. Wider readership can be revisited later.

## Status on 2026-12-31

| Review IDs | Status |
| --- | --- |
| P1 | The trusted-pilot invite decision still applies. |
| P2–P6 | Implemented in source. Live acceptance covers in-place refresh with edits preserved, idle and reboot reminders, refresh before delivery, and foreground seen tracking. The privacy and contact notices are in both languages. |
| P7–P9 | Pilot release gates remain open in the project records. Smoke-test with a disposable Telegram group, confirm the signer, and verify the signed candidate and in-place update on phones. |
| C4, C7, F3, F4 | Saved-event move and removal notices, removed-category handling in draft review, city filtering, and Open now filtering are implemented. |
| C5, C6, C16 | Implemented in source. Stale drafts ask for one decision per conflicting listing, date filters use overlap in Damascus time, and overnight hours save as two supported windows. |
| C11 | Live verifies the replacement invite and destination before switching. A verified continuation carries over matching saved listings and their reminders. |
| C12, C13, F11 | The catalog now shows updates observed during the session. Import warns about similar names and accepts Excel and Markdown. Per-listing change history, warnings on manual creation, and direct CSV import remain separate choices. |

The December 31 checks at `0b52874` cover repository checks, Android JVM tests,
and a debug preview. Use [the current handoff](../handoff.md) and
[the pilot checklist](../telegram.md#pilot-acceptance) for release evidence
and next steps.

The tables below preserve the original review at `39c207f`. They record findings
and options from that review. Rows outside the status table remain review
follow-ups rather than confirmed pilot gates.

## Pilot fixes and release gates

The **Recorded** column captures your earlier answers. We can revisit any of them when we cover the list.

| ID | Verified issue or open check | Recommendation | Recorded choice or options |
|---|---|---|---|
| P1 | Reader invites contain the shared bot token and catalog key. Invite export already warns about this. Removing a reader in the app leaves their underlying access intact. | Keep current invites within the trusted pilot. Keep a separate catalog export because in-app restore goes back one published version. | **Recorded:** Keep automatic updates for the trusted pilot. Revisit wider readership later. |
| P2 | After about 60 seconds without a fresh Telegram time check, publish and export controls can become unavailable. Some screens offer no refresh in place. | Refresh from the affected screen while preserving rota edits and typed passwords. Keep the existing publication checks. | **Recorded:** Fix before the pilot. |
| P3 | Android can delay a reminder until after the event starts, when the app discards it. | Use idle-capable alarms, reschedule after reboot, and keep delivery best-effort. | **Recorded:** Improve idle delivery and restore reminders after restart. |
| P4 | A reminder uses its cached catalog, so it can fire for a moved or removed event. | Attempt a refresh before delivery. If the refresh fails, show that the cached details may be outdated. | **Recorded:** Send the cached reminder with an offline warning when refresh fails. |
| P5 | A background alert can count new events already shown during a foreground refresh. | Mark events as seen when the refreshed catalog is shown in the foreground. | **Recorded:** Mark seen when shown. |
| P6 | The general privacy text omits invite access and OpenStreetMap requests. The listing editor has no contact-permission reminder. | Explain invite access and map requests in both languages. Remind editors to get permission before listing someone’s contact details. | **Recorded:** Add all three. |
| P7 | The project records emulator passes and a pending live Telegram acceptance test. | Smoke-test a debug preview with a disposable bot and group. Repeat with a signed candidate on physical phones using owner, admin, and reader sessions. Include interrupted publication and owner recovery. | **Recorded:** Preview smoke test, then signed physical-phone acceptance. |
| P8 | Signing readiness and the existence of a previous distribution signer are unverified. | Inventory existing signing first. Use the backed-up original signer if the Live APK has shipped. Create and back up a signer if this is the first release. | **Recorded:** Inventory first, then reuse or create as appropriate. |
| P9 | Hosted evidence for the intended release commit is unverified. | On the final candidate commit, run 02 `review`, 04, 08, and 03. Then run 07 as a draft and test an in-place update with the same signer and a higher version code. | **Recorded:** Run those checks, draft the release, and test the update. |

[Telegram pilot checklist](../telegram.md#pilot-acceptance) · [Signing and release workflow](../git.md#signed-telegram-delivery) · [Android alarm guidance](https://developer.android.com/develop/background-work/services/alarms)

## Catalog and editor fixes

| ID | Verified finding | Recommendation | Choices for later |
|---|---|---|---|
| C1 | The map picker has one zoom level and button-only panning. Moving across Syria takes many taps. | Add drag and zoom while retaining accessible buttons. | Drag and zoom / wider zoom only / defer |
| C2 | The pin field accepts coordinates, `geo:` and OpenStreetMap links. Google Maps URLs are unsupported. | Accept Google Maps URLs that include coordinates. Explain the limitation of shortened links. | Add coordinate-bearing URLs / keep current formats |
| C3 | Phone fields reject Arabic digits and parentheses. | Normalize Arabic digits and common phone formatting before validation. | Fix / defer |
| C4 | Saved-event reminders disappear after removal. Readers receive no move or removal alert. | Notify readers who saved an event when a refresh detects a move or removal. | Alerts on refresh / explicit cancellation status and alerts / defer |
| C5 | Reapplying a stale draft can overwrite another admin’s edits to the same listing. | Show the current listing and require confirmation for each conflict. | Review per listing / field-level merge / clearer overwrite warning |
| C6 | **Today** and **This week** look only at the event start, so they can miss an ongoing multi-day event. | Include events that overlap the selected period in Damascus time. | Include overlaps / keep start-date filtering |
| C7 | A draft can retain a category the owner removed, which makes publication fail. | Identify the removed category and let the editor remove or replace it. | Editor review / drop with notice / defer |
| C8 | Rota changes live in memory and can disappear if Android closes the process. | Restore the draft after process death and honor explicit discard. | Restore after process death / save across later visits / defer |
| C9 | Event dates are interpreted in Damascus time. The editor does not label the zone. | Add a visible Damascus time label next to the date fields. | Add label / defer |
| C10 | Listing share text leaves out phone numbers, registration, and online links. | Let the sender choose whether to include published contact and event links. | Opt-in links / include by default / keep current text |
| C11 | A connected device must clear its workspace before joining an ordinary replacement invite, losing local data. | Verify the replacement before switching. Preserve saved items and reminder settings for matching IDs only when the replacement is linked to the old catalog. | Verified switch with matching local data / verified switch with a clean workspace / defer |
| C12 | The snapshot has a publication time. Individual listings lack an update date and publisher attribution. | Show when a listing last changed. Consider app-reported publisher history separately. | Date only / date and admin history / defer |
| C13 | New listings with matching names can be saved without a warning. | Warn for normalized title matches within the same listing type. Allow intentional duplicates. | Warn / keep current behavior |
| C14 | List cards omit category labels. | Show category labels where they help distinguish listings. | Add labels / keep current cards |
| C15 | Search does not match category names or phone numbers. | Search category names and normalized published phone numbers. | Both / category names only / keep current search |
| C16 | Overnight hours such as `20:00–02:00` fail validation. | Save overnight hours as two adjacent-day windows and check overlaps on both days. | Support overnight hours / show a specific same-day-only error / defer |
| C17 | The read-only admin timeline can show the weekly schedule for today even when a dated override applies. | Show today’s effective rota and upcoming dated overrides. | Fix today and show overrides / fix today only / defer |
| C18 | Admins see upcoming turns in the app and receive no turn-start alert. | Consider opt-in turn alerts after the rota display is corrected. | Add opt-in alerts / defer |
| C19 | Changing the start leaves an existing end unchanged, including for copied events. | Preserve duration when rescheduling a copy. Keep the end editable. | Shift for copies / shift for all event edits / keep separate |
| C20 | The encrypted workspace depends on a device-local key. Some Android devices can transfer app files despite `allowBackup=false`. The failure has not been reproduced on a Munassiq phone. | Exclude the encrypted workspace from device transfer and verify on a phone. | Add exclusions and test / reproduce first / defer |

[Android backup and device-transfer behavior](https://developer.android.com/identity/data/autobackup)

## Feature choices for later

These are additions or launch tasks for the Telegram edition. The backend edition’s feature list stays separate.

| ID | Current state | Recommendation | Choices for later |
|---|---|---|---|
| F1 | Settings links to GitHub Releases. The app does not check for a newer version. | Keep the release link for the pilot. | Keep link / add a manual check / add an automatic check |
| F2 | The repository has an English Telegram guide and no dedicated Arabic pilot guide was found. | Add a short Arabic walkthrough for APK installation, opening an invite, and entering its password. | Add before the pilot / defer |
| F3 | Location is free text. There is no city filter. | Defer until we decide how to represent cities. | Defer / structured city field / filter by existing location labels |
| F4 | Service details can show whether a service is open. The list has no open-now filter. | Reuse the existing opening-hours calculation when adding the filter. | Add in follow-up / defer |
| F5 | Listings store service type. Readers cannot filter by it. | Use the existing service type field for a filter. | Add in follow-up / defer |
| F6 | Service prices can use multiple currencies. There is no price sort. | Sort within a selected currency. | Add currency-scoped sorting / defer |
| F7 | Editors can duplicate events. There is no recurring series. | Use duplication for the pilot. | Keep duplication / design recurrence later |
| F8 | Telegram listings have no photo field. | Defer until we decide how to store and deliver photos. | Defer / design photos later |
| F9 | Readers have no built-in way to report a wrong number. | Let readers share a prepared report with a catalog contact. | Share to a catalog contact / design managed reporting / defer |
| F10 | Telegram listings support external registration links. Seat allocation and waitlists are features of the backend edition. | Keep external registration links in Telegram Live. | Keep links / discuss a separate change in scope later |
| F11 | The app exports CSV and imports Munassiq JSON for catalog setup. It has no CSV import. | Use existing JSON import. If the catalog starts in a spreadsheet, use an offline converter once the column layout is known. | Keep JSON import / offline converter / in-app CSV import |

For current implementation and acceptance, see [the Telegram guide](../telegram.md) and [work log](../work-log.md).