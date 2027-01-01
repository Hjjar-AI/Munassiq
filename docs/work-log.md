# Work log

Current entries begin with the December 2026 Telegram rollout. Earlier backend,
Android, and operations milestones are in the [October–November archive](history/work-log-2026-10-to-11.md).
Use the [handoff](handoff.md) for current status and the [plan](plan.md) for open work.

## 2026-12-12 — Telegram editions and manual GitHub workflows

- Pinned Gradle 8.14.9 and checked the wrapper JAR against Gradle's published
  checksum. Split Android source sets into backend live, Telegram live, and
  offline demo. Added the catalog, admin rota, and guarded publication workflows
  alongside the shared Compose presentation.
- Added ten manual GitHub workflows covering source checks, Android verification,
  emulator evidence, dependency and security scans, signed Telegram delivery,
  release inspection, maintenance, and tool updates. GitHub settings and signing
  environments still need owner configuration before hosted delivery.
- Source validation covered Kotlin syntax, bilingual resources and per-variant
  manifests, Python and shell syntax, workflow policy, and Git whitespace.
  Version reservation and its branch guard were checked with isolated inputs.
  Gradle compilation, Android tests, emulator checks, live Telegram, and hosted
  workflows remain pending.

## 2026-12-12 — Munassiq launcher icon

- Added the supplied Arabic wordmark with the app's light mint theme color as
  the shared launcher icon for Backend, Telegram Live, and Telegram Demo.
- All three editions use the flattened PNG in five Android display densities.
  The wordmark spans about 96% of the icon width. Checked manifest references,
  PNG dimensions, and side padding at each density.
  The launcher appearance on a device awaits a rebuilt APK.

## Android UI polish pass (backend edition)

- Reviewed the Compose UI and added a shared component layer (`Components.kt`),
  extended the design system (glyphs, shapes, tertiary colors, system-bar contrast),
  and rewrote AppScreen, Cards, DetailScreens, SettingsScreen, FormsScreen,
  MapScreen and PhotoGallery on top of it; InputSupport date/time fields embed the
  picker icon. Details are in `docs/android-design.md`.
- Fixed layout/behavior issues: header under the status bar on edge-to-edge devices,
  Back intercepted at the root destination, dark-theme status-bar icon contrast,
  missing IME insets, always-on Reconfirm/Cancel registration actions.
- Added 26 bilingual string keys. Checked bracket balance, key parity and
  `label()`/`R.string` references with a script. Gradle was not run and nothing was
  compiled or rendered: rebuild, then check light/dark, Arabic/English, large text,
  keyboard/insets, Back behavior, map drag and form Save on a device.
- Telegram edition screens were not redesigned; they inherit the new theme, cards,
  search field and glyphs through the shared source set.

## 2026-12-17 — Telegram edition review fixes

- Reviewed the Telegram editions by reading the source; nothing was compiled or run.
  `TelegramActivity` now calls `enableEdgeToEdge()` like the backend activity. The bot
  token and invite password fields use a password keyboard. The catalog list no longer
  recomposes every second: the clock ticks at turn handoffs (at most every 30 s) and
  the visible listings are memoized.
- Settings gained **Delete local data**, which also works when the saved workspace
  cannot be opened (new `STORAGE` problem). The live edition removes the workspace
  file first, then the Keystore key and the tile cache. Invite export warns that every
  invite, reader invites included, carries the bot token.
- Refreshing skips the snapshot download when the pinned snapshot id matches the
  verified local copy. Documents now record their Telegram message id in the index
  (older apps ignore it). After a verified publication the app deletes the file the
  index no longer references, best effort.
- Telegram screens use their own intro strings instead of the backend ones. The
  backend-only strings in `main` were left in place: they add a few KB, and moving
  them without a build risks breaking shared code.
- Added tests: PBKDF2 known-answer and AES-GCM tamper checks (`SealedCatalogTest`),
  and snapshot reuse and retirement cases in `CatalogSessionTest`. Telegram response
  parsing, the tile cache and the live storage path remain untested. Gradle was not
  run; the API 24 live check in `docs/telegram.md` is still pending.

## Telegram recovery review and hosted Android reuse

- Added password-protected super-admin backup and recovery. The first export
  publishes a recovery verifier in snapshot schema 3. Existing catalogs remain
  readable before this upgrade. A connected owner must save a backup before
  deleting local data. Workspace deletion checks the base and atomic side files
  before deleting the Keystore key.
- Cache reuse now requires the verified Telegram file reference as well as the
  snapshot ID. Older workspaces download once to establish that reference.
  Removed automatic remote deletion because the pin and message deletion cannot
  be checked together atomically. Extended session test cases for recovery and
  a changed file with the same snapshot ID.
- Shared Gradle startup, runner sizing, and cache across Android workflows, with
  a combined compile and JVM review option. The emulator workflow reuses one
  build for both API levels on one runner and keeps per-API evidence. Source and
  workflow policy checks passed. Android builds, emulator runs, and hosted timing
  measurements are pending.

## Telegram workspace save failures

- Stage and sync workspace writes before replacing the committed file with a
  checked atomic rename. The app reports an unsuccessful save in Arabic and
  English and keeps the last committed workspace available on restart. Reads
  still recover the legacy Android atomic-file backup.
- Added emulator cases for a failed commit followed by a restart and retry, and
  for legacy backup recovery with an unfinished write. Both cases are selected
  on API 24 and API 35. Android execution is pending.

## Android workflow delivery and evidence

- Preview dispatches build the selected edition and upload APKs only after
  signature verification. Receipts include checksums and signing fingerprints.
  Inspection and unsigned delivery bundles now use an explicitly unsigned name.
- Signing requires successful Android review, dependency scan and release
  inspection runs for the exact default-branch commit before version reservation.
  The delivery run summary links the matching checks.
- Gradle summaries report duration and task-cache hits. The emulator summaries
  show results, pass counts, image cache status and evidence links per API level.

## Telegram pilot implementation

- Moved owner recovery completion to explicit file verification. Added portable
  JSON and CSV, replacement catalog import, pin repair, setup diagnostics, safe setup
  abandonment, invite file sharing, and a separate Live debug package.
- Added draft-anytime editing, schema 4 for richer listings and half-hour turns,
  refreshed Arabic and English catalog and admin screens, map controls, bookmarks,
  and opt-in best-effort local reminders and background new-event alerts.
- Added host regression tests and offline Live emulator fixtures. Hosted signing,
  Gradle compilation, Android instrumentation, live Telegram acceptance, signed
  update installation, and physical-device behavior await their verification runs.

## 2026-12-21 — UI review, implemented

- Backend: Arabic wording for every API error, event times in words (`core/dates.py`),
  pushes and emails that name the event, essential emails for people without the app,
  and written reasons that reach the person concerned. The API gained registration
  details, place and category names, date filters and lookups by ID. No migration.
- Dashboard: one card builder per section (`cards.py`), readable pages in place of raw
  data, named confirmations, a date filter, error pages, and restyled account links.
  Full suite passed: 194 tests, 33 of them new. Viewed in headless Chromium with no
  axe-core violations; limits are listed in dashboard.md.
- Backend Android app: event times in the event's own zone, registration state and
  reconfirmation, guest and unverified-email prompts, Retry for failed loads, Back that
  keeps its place, forms that survive rotation, searchable city and zone pickers,
  reminder presets, and notification taps that lead to the right screen.
- Telegram app: undo for removed favourites, reasons and next-turn times on actions
  that need a turn, a rota timeline with a colour per admin, rename dialogs, sorted
  Saved and Reminders, and reminders that show the time and place and open the event.
- Split the large screen files, shared their pickers and states in `main`, and gave
  both apps one icon enum. Removed 45 unused or duplicated Telegram strings.
- Added 14 Android tests: six JVM tests for filtering, ordering and reminder rules, and
  eight device tests listed for workflow 03.
- Kotlin was checked for syntax, imports, call arguments and resources only. Nothing
  was compiled and no emulator ran. The build is the user's next step.
- Follow-up: the forms split further (`FormFields.kt`); a multi-word
  search can be typed without the app sending the spaces around it; scroll positions
  are kept per model, not borrowed across restarts; a failed download now carries the
  server's message; and the blocked-notification warnings name the channel in use, so
  turning off new-event alerts alone does not warn about reminders. Two more tests
  (reminder boundary, multi-word search). Still nothing compiled.

## 2026-12-23 — CI evidence, dead strings, link previews, handoff refresh

- CI now names its own failures in job annotations: `emulator-evidence.sh`
  publishes the failing test names, the first failure line and the test's own
  source line; `run-android-gradle.sh` publishes the Gradle failure block.
  This exposed one real failure: `savedListingOpensFromYouAndCanBeRemoved`
  timed out on API 35 (API 24 passes; backend and live suites pass on both).
  Root cause: the test tapped the detail header's remove button after scrolling
  it off-screen; on API 35's profile the tap landed outside the window and
  silently did nothing. The test now scrolls the button into view first.
  Verified: workflow 03 run 51226794222 passed on API 24 and 35 (all 76 device
  tests), so both emulator levels are green.
- Workflow 03's build step failed intermittently twice (2 of 5 attempts) with
  no cause captured then; the new annotation will name the next occurrence.
- Removed 8 strings from `main/res` that no code path uses in either language
  (`city_search`, `image_files`, `logout_all`, `pdf_file`, `photo_file`,
  `warn`, `attachment_image_limit`, `time_hint`). Kept after checking:
  `audience` (a server field name resolved at runtime) and the four
  `export_*` labels built by string template in `OccurrenceScreen.kt`.
- Website pages now carry description and Open Graph/Twitter link-preview
  tags (`base.html`); dashboard tests still pass (34).
- `handoff.md` refreshed to the December state (194 server tests, CI compile
  and emulator evidence, the one API 35 timeout, ship-server-and-apps-together
  deployment coupling). Confirmed decisions section unchanged.

## 2026-12-23 — Lint green, backend workflow, assertion counts stay honest

- Test/workflow audit: three backend tests added (event `starts_until` range,
  `registration_open` across deadline/start/cancellation, dashboard link-preview
  tags) — server suite now 197. New manual workflow 11 `- Verify backend`
  (`backend.yml`) runs the full Django suite in CI; first real run 51231392450
  passed. `test_emulator_evidence.py` no longer hardcodes suite sizes (16/67):
  counts are derived from the script's own case arrays, so workflow 01 stays
  green as suites grow (run 51231586609 passed).
- Workflow 02 `lint` is green (first pass run 51234237318). Two real lint
  *errors* were fixed on the way: an API-28 zone overload on minSdk 24
  (`SearchSheet.kt`, now the API-14 overload) and reading the configuration
  through `LocalContext` in composition (`EventFacts.kt`, now
  `LocalConfiguration`). The Gradle failure annotation now also carries the
  Kotlin `e:` compiler lines, and lint warning counts are read from the XML
  reports (cached tasks replay nothing to the log).
- Warning triage (1,032 across the three variant reports): fixed
  `ModifierParameter` (modifier-first in `StatusPill`/`GroupCard` with named
  arguments at all call sites; `AppGlyph` now has a plain `Modifier` default
  with explicit `Modifier.size(24.dp)` at the nine sites that relied on the
  implicit one) and `ViewConstructor` (inflation constructors on the splash
  view). The rest is to be frozen by a lint baseline: mostly
  `UnusedResources` (887, largely string/drawable names the server or code
  resolves at runtime), `UseKtx` style notes, and dependency-version
  suggestions that belong to the dependency-update workflows, not lint.
  Run 51237770651 (at `61b7778`) passed with 1,023 warnings before the
  `AppGlyph` fix. Sequencing note: the baseline `lint {}` config was added
  and immediately reverted — with no committed `lint-baseline.xml`, CI lint
  fails in baseline-creation mode (run 51243461421) unless the continue flag
  is passed, which would mask new warnings. So the config lands together
  with the generated baseline file, in one local step (see `handoff.md`).

## 2026-12-23 — Targeted workflow inputs, agent guidance, doc fixes

- Workflow 11 gained an optional `tests` input (space-separated Django labels;
  empty = full suite) for fast targeted re-runs. Workflow 03 gained an `api`
  input (`both`/`24`/`35`, default `both`): the unselected level's step is
  skipped and the gate treats `skipped` as pass, so single-level regressions
  can be re-checked in half the time. Both verified by policy/actionlint and
  dispatched runs.
- `AGENTS.md` expanded from the shared-workstation note into a full agent
  brief: read-first docs, branch/manual-CI policy, bilingual-string rule,
  local verification commands, and the lint-baseline sequencing rule.
- Doc fixes: removed a duplicated fragment in `handoff.md` (Git layout),
  current CI evidence (197 tests, lint/emulator greens) in `android.md`,
  a CI paragraph in `README.md`, the lint-baseline procedure in `git.md`,
  and a verification checklist in the PR template.

## 2026-12-23 — Workflow 12 generates the lint baseline in CI

- New manual workflow 12 `- Generate lint baseline` (read-only): adds the
  lint baseline config in the runner only, runs all three lint tasks with
  `-Dlint.baselines.continue=true`, verifies the generated file, and uploads
  it as a one-day `lint-baseline` artifact. No write permissions, no bot
  commits — the file still lands via a human commit together with the
  config block, per the sequencing rule above. This removes the need for a
  local Gradle setup just to produce the baseline.

## 2026-12-23 — Lint baseline via workflow 02 selection (no merge needed)

- Workflow 12 `- Generate lint baseline` was committed but GitHub never
  registered it from the branch (dispatch stayed 404; no registration ping
  run, unlike workflow 11). Rather than merge the branch just to register a
  workflow, generation moved into the already-registered workflow 02 as
  `selection=baseline`: runner-only config insertion, all three lint tasks
  with `-Dlint.baselines.continue=true`, verified file uploaded as a one-day
  `lint-baseline` artifact. Workflow 12 file removed; docs updated to match.
- Baseline generation correction: one Gradle invocation with all three lint
  tasks does not merge — the first variant creates the file and the rest
  filter against it (first generated file held only backendLive's 230
  issues). Generation now runs per variant and merges the three baselines
  by issue identity in the runner.

## 2026-12-23 — Baseline selection commits itself to the branch

- Sandbox artifact downloads keep failing (blob storage is outside the
  sandbox allowlist: 0-byte EOF), so the generated baseline could not be
  fetched from here. Workflow 02 `selection=baseline` now finishes the job
  in CI: after uploading the artifact it commits `lint-baseline.xml` and
  the `build.gradle.kts` config block to the dispatched branch as
  `github-actions[bot]` (feature branches only — never the default branch).
  The `verify` job carries `contents: write` solely for this step; it is
  the one deliberate exception in `WRITE_JOBS` (`check-ci-policy.py`).

## 2026-12-23 — Arena integration fixes

- Deadline-only API edits keep the original schedule as their reference. The
  dashboard sends the occurrence start shown in the form and asks organizers to
  review the deadline if the schedule changed before submission.
- Essential email checks the same active device sessions as push fanout.
  Expired or revoked sessions no longer suppress the email fallback.
- Android workflow 02 uploads generated lint baselines for review and uses
  read-only repository permissions for every selection.

## Telegram reminder default

- The owner chose a one-hour reminder for newly saved events in Telegram Live
  and Demo. The default applies when the reminder time is still in the future.
  Readers can choose another interval or turn the default off. On Android 13
  and later, saving an eligible event can prompt for notification permission.

## Shared Android interface and contributor import

- The user confirmed that shared Android presentation applies to the
  Django-backed edition as well as Telegram Live and Demo. The icon,
  catalog cards, listing action styles, and top-bar You control now share
  components. Both catalogs support swiping between Events and Services.
- The user chose one contributor template for Excel and Markdown. Each file
  can contain multiple events and services. Review and selection happen before
  drafts are saved. Exact and similar names trigger a warning within a batch
  and against existing listings of the same type.

## Telegram saved-event updates

- Verified publications now record schedule changes and removals for saved
  Telegram events. Saved shows the previous and current schedule or the
  removal notice. Live can also post an Android notification when an existing
  refresh detects the change. Draft edits never create these notices.
- The Django backend continues to send lifecycle notices to active
  registrants and waitlisted users. A reminder by itself does not subscribe
  a backend user to those registration notices.

## 2026-12-31 — Android clock format and Telegram catalog polish

- The Android apps now default to AM/PM. The display settings in the Django
  edition and Appearance settings in Telegram Live and Demo offer a local
  24-hour switch. Event times, weekly hours, schedules, and time pickers use
  the chosen format. Manual date/time entry and stored values keep their
  existing formats.
- The Telegram Events and Services tabs show localized counts that stay steady
  during search. They count additions and edits observed in verified publications
  during the current app session. Detail pages group location and contact actions
  and show service availability and its next opening in the service's time zone.
- Source checks passed. Android compilation and device acceptance are pending.


## 2026-12-31 — Telegram pilot follow-ups

- Stale draft review requires one choice per conflicting listing. Older drafts
  with an unknown original require a choice when their version differs from the
  published one. The app verifies the reviewed revision again before applying.
- Today and This week use event overlap in Damascus time. Overnight service hours
  split into adjacent-day windows in the existing catalog format.
- Telegram Live verifies replacement invites before switching catalogs. The
  destination carries matching bookmarks and reminders when the owner creates it
  from the active catalog export and the new invite verifies the link. Reminder
  alarms are scheduled against the destination start times.
- The shared Android theme uses warmer surfaces, a tonal You button, and a
  softer title treatment across the backend and Telegram editions.
- Source checks passed. Android JVM and emulator execution and Live acceptance
  of these changes remain pending.

## 2027-01-01 — Review of arena/71073f06-munassiq

- Integrated selected changes from `83ebece` and `cf841fb`. The shared Android
  components were split by purpose. The backend edition applies theme changes
  immediately and offers Retry for malformed listing details. Map tile requests
  run in small batches, and the photo gallery caches up to four decoded images.
- Catalog lists prefetch chronological occurrences and their revisions. The
  same prefetched rows supply the organizer editing payload. The ordering is
  scoped to those reads and requires no migration. A regression test checks
  that a three-event list uses one occurrence query.
- Profile PATCH writes the validated fields. An empty PATCH issues no update.
  The source checker verifies that Android's mapped project error messages
  have server translations.
- Left out the proposed navigation snapshots, form persistence, Keystore key
  caching, and map marker cap. The form draft included password fields, and
  the cap silently omitted services past the first ten pages.
- Verified 202 Django tests against a temporary SQLite database using the
  Linux/Python 3.14 dependency snapshot. Django detected no missing migrations.
  Repository checks, Android source checks, CI policy and 17 script tests
  passed. Android compile, lint and device verification remain pending.

## 2027-01-01 — Shared contributor workflow and Telegram follow-ups

- Both Android editions now read the same CSV contributor template alongside
  Excel and Markdown. Shared phone normalization applies to native listing
  forms, and both catalog card implementations use the same category labels.
- Telegram adds drag and zoom, full coordinate-bearing Google Maps URLs,
  explicit Damascus date labels, and duration preservation for event copies.
  Manual draft creation uses the same similar-name comparison as contributor
  import. Catalog search covers category names and phone numbers, and Services
  exposes the service-type filter.
- Telegram detail offers optional published links and contacts in shares,
  displays the most recent listing change seen in a verified publication on
  that device, and prepares incorrect-information reports for Android sharing.
  The user chooses the recipient. The existing GitHub Releases link stays.
- The rota shows today's effective schedule and upcoming dated overrides.
  Live admins can opt into best-effort turn alerts. Transfer rules exclude
  the encrypted workspace and its recovery files. An Arabic quick start is
  available for the trusted pilot.
- The configuration examples describe deployment choices. The bilingual
  policy drafts use the owner's supplied public contact, with the operating
  name and date still open. An offline review sheet covers the 756 candidate
  Arabic place names. The documentation index, active plan, and archives make
  current and historical material easier to find.
- Repository source, bilingual resource, and CI policy checks passed, along
  with 17 repository script tests. Relative Markdown links, both CSV sheets,
  and deployment generation with a reserved example IP were checked. Android
  compile, lint, JVM, and device runs remain open for this batch.

## 2027-01-01 — Hosted checks and category-filter test fix

- Repository checks, Android compile/JVM, Android lint, and the Django suite
  passed on `332671e`. [Repository](https://github.com/Hjjar-AI/Munassiq/actions/runs/53109876601) ·
  [Android review](https://github.com/Hjjar-AI/Munassiq/actions/runs/53109884050) ·
  [Lint](https://github.com/Hjjar-AI/Munassiq/actions/runs/53109892007) ·
  [Django](https://github.com/Hjjar-AI/Munassiq/actions/runs/53109880340)
- Both Telegram Demo emulator runs stopped at the category-filter selection,
  with 50 of 51 tests passing on each API. The category name is now also shown
  on the listing card. The test targets the clickable option in the filter
  sheet. [Emulator failure](https://github.com/Hjjar-AI/Munassiq/actions/runs/53109888216)
