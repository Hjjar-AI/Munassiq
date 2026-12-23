# Handoff for the next conversation or agent

Updated 2026-12-23. Read this, `../original.propmpt.md`, `plan.md`, `work-log.md`,
and applicable AGENTS.md before work. Verify current source: this records a
snapshot, not an automatic guarantee about subsequent edits.

## Where the project stands

Milestones 1-5 are implemented, and the Android apps and Telegram client have
complete source under milestone 6. The UI-review pass (Google Doc "Munassiq UI
review", 2026-12-21) is implemented on branch `arena/55eccdac-munassiq`, based on
`Final` at `eb006e3`: localized API errors and a readable bilingual website,
event-time/registration/reminder fixes in both Android apps, and the dashboard
redesign. The server suite passes with 197 tests. GitHub Actions (all manual
workflows): 02 `review` compiles all three Android variants and runs the
Telegram JVM tests (passing); 02 `preview` builds installable debug APKs; 03
runs 76 device tests on API 24 and 35 emulators; both levels pass (one API 35
demo-test timeout was traced to an off-screen tap in the test and fixed;
verified green in run 51226794222); 02 `lint` passes (errors fixed;
remaining warnings to be frozen by a lint baseline — one local step, see
below); 11 `- Verify backend` runs the server
suite in CI (passing). No physical-device acceptance yet; real Firebase/SMTP/production
deployment remain unverified. The user runs Gradle builds personally on their
machine; CI builds happen only through the manual workflows. Ship the new
server and new app builds together: older apps send no `Accept-Language`, and
the new server answers them in Arabic. Tool downloads/installs belong beside
existing versions under /opt/android-shared without changing defaults. Use
setup_android_tools.py and build_android.sh described in android.md. Dashboard
behavior/limits are in `dashboard.md`. Notification backend setup/policies are
in `notifications.md`; real FCM/phone integration is unverified. CI failures
name themselves in job annotations (see `run-android-gradle.sh` and
`emulator-evidence.sh`), so read the annotations before downloading artifacts.

Historical milestone-3 revisions: root `1e0fd94`, backend `9212104`. Inspect current
Git logs/status for newer milestone-4 commits. Inspect git status/upstream before assuming newer commits are published.

## Existing source and behavior

| Area | Exists | Important limit |
| --- | --- | --- |
| Backend core | Django/DRF, environment config, health/schema/docs, daily logs, Gunicorn/dev helpers | No real internet deployment checked; Swagger uses CDN assets |
| Accounts | Email/password, Argon2, signup consent, verification/reset/email change, revocable rotating sessions, logout-all, bans/roles, first admin command | Real SMTP/inbox delivery unverified |
| Policies | Versioned bilingual placeholders, API/dashboard admin editing | Needs owner review |
| Organizer applications | Private 5 MB credentials, one open request, locks/decision, credential deletion | Credential exclusion verified in disposable backup/restore tests |
| Audit | Server-side staff records, admin read API and dashboard viewer | Metadata labels need final localization review |
| Content | Event/service APIs and dashboard forms/review/locks/hide/delete/restore/templates | Browser pass done 2026-12-21 (both languages, desktop/mobile; axe 0 violations on 22 pages); map tiles need a deployed instance |
| Registration | Four states, capacity transactions, FIFO promotion, overlap warning, cutoff, series signup, required-reason removal, reschedule/reconfirm | Configured worker attempts push; real delivery unverified |
| Archive/deletion | Local-midnight archive/snapshots, staff corrections, repeatable three-day purge, shared-file preservation | Timers are not installed |
| Files | Validated/resized images, private draft access, PDFs, profile photos | Real phone/external PDF viewer unverified; no malware scanner |
| Directory | Search/hours/filters/venue APIs; dashboard map, clusters, quick actions | Interactive maps/share need real browser verification |
| Locations | Syria seed: 10,816 GeoNames places, stable IDs, searchable picker API, admin corrections | 756 English fallback names; source completeness/quality needs review |
| Organizer tools | API/dashboard plus native forms/roster/export source | PDF needs configured Arabic font; Android builds in CI and is emulator-tested |
| Reports/feedback | API and dashboard submission/handling, warning intent | Actual push remains unverified |
| Calendar/views/reminders | ICS download, approximate daily view counts, reminder offsets/delivery worker | Native calendar integration source exists; actual phone/delivery unverified |
| Notifications | Server data-only messages plus native device-sync/quiet-channel source | Disabled until Firebase configured; Android receipt behavior unverified |
| Operations | Backup/restore with deletion journal, config preflight, IP-SAN/Nginx/systemd generator, cron and release helpers | Disposable restore drill passed; live data/Nginx/services/public deployment unverified |

Source map:

- `backend/config/`: environment, settings, routing, WSGI; SQLite write transactions
  use IMMEDIATE locking. Runtime path is configurable.
- `backend/accounts/`: models/security/permissions, account endpoints,
  organizer requests, private credentials, account email and cleanup commands.
- `backend/catalog/models.py`: reference locations/categories/currencies, items,
  revisions, occurrences, registrations/transitions, Notice, reports, feedback,
  assets, views, reminders, organizer profiles.
- `backend/catalog/services.py`: creation/revision/review/visibility, recurrence,
  normalization, venue snapshots, service open-now.
- `backend/catalog/registration.py`: allocation/transitions/promotion/cancellation/
  reschedule/reconfirmation/series. Preserve item → occurrence lock order.
- `backend/catalog/maintenance.py`: stewardship/account-deletion integration,
  archive/reconfirm/promotion/purge and file cleanup.
- `backend/catalog/views.py`, `urls.py`, `serializers.py`, `presentation.py`:
  API routes, validation, privacy and response projections. All API paths begin
  `/api/v1/`; route source is authoritative, not invented endpoint names.
- `backend/catalog/files.py`, `exports.py`, `search.py`: media, roster output,
  Arabic/English normalization. `data/` contains locations and attribution.
- `backend/notifications/`: models and APIs for devices/preferences/follows,
  announcements/settings/stats, queue generation, FCM adapter, delivery worker.
  `send_notifications` is the separate minute-by-minute job; see notifications.md.
- `backend/dashboard/`: cookie/session middleware, fixed local API bridge,
  serializer-derived HTML forms, role-specific views/templates, CSS/JavaScript,
  manual map selection and marker clustering. No model or migration was added.
- `android/`: Kotlin/Compose/MVVM/Room source tracked in the root repository,
  not a new submodule. `operations/scripts/prepare_android.py` prepares ignored
  HTTPS/public-certificate text configuration; check_android_source.py checks
  resources only. CI compiles all variants (workflow 02) and runs emulator tests (workflow 03); no physical-device run yet.
- `operations/scripts/`: runtime preparation, management/dev/server helpers,
  offline GeoNames converter. `operations/systemd/`: examples only.
- `docs/accounts.md`, `catalog.md`, `locations.md`: detailed existing API behavior.

## Remaining work — implementation checklist

### Milestone 4: backend implemented; integration remains

- [x] Device registration/revocation endpoints and FCM credentials through config.
- [x] Delivery worker consuming Notice intents; record attempts, deduplicate,
  bound retries/backoff, remove expired tokens, handle expired/missed reminders.
- [x] Ensure account bans/deletion suppress delivery, including already queued work.
- [x] Generate due reminder intents idempotently; handle rescheduling/cancellation.
- [x] Organizer/category follow models/APIs, instant new-event delivery and daily
  digest grouping, deduplication when both organizer/category are followed.
- [x] User preferences: optional push types, locale/time zone, quiet hours, digest
  choice, announcement mute; define correct cross-midnight behavior.
- [x] Announcements: audiences, country/city filtering, banner API and expiry,
  configurable daily sending limit, admin authorization and audit.
- [x] App-settings/admin-wide user/event/report statistics endpoints.
- [x] New endpoint/permission/queue tests, suppression/retry/duplicate-run coverage.
- [x] Document notification meaning without inventing guaranteed delivery.
- [ ] Configure real Firebase and verify receipt, channels, foreground/background,
  quiet hours, expired tokens and retries on the actual Android app.

### Milestone 5: dashboard source implemented; browser QA remains

- [x] Arabic/English server-rendered RTL navigation, authentication/session/CSRF
  integration, permission-based tools, error messages and accessibility.
- [x] Organizer content creation/editing/resubmission, uploads, map picking,
  recurrence, own statuses, cancel/reschedule, roster/removal/CSV/PDF and stats.
- [x] Moderator queues/locks/decisions, organizer credentials, reports, feedback,
  category management, archived corrections, hide/delete/restore/stewardship.
- [x] Admin accounts/roles/bans, audit, statistics, settings, policy editing,
  locations, announcement sending and review unlock.
- [x] Public event fallback pages and configured APK link, category lists/events and
  organizer public pages. Account email-link confirmation page already exists.
- [x] API error localization completed in the UI-review pass (`core/messages.py`); unknown server messages keep localized fallbacks, not invented translations.
  those settings do not prove all existing API errors are translated.
- [x] Real browser QA performed 2026-12-21: about 35 pages in both languages at desktop and mobile widths, plus axe accessibility checks (0 violations on 22 pages). Map tiles and live error pages still need a deployed instance.
  asynchronous uploads, downloads/share/clipboard and accessibility.
- [x] Android deep-link handoff implemented and emulator-tested (workflow 03).

### Milestone 6: validation build succeeded; latest changes/acceptance remain

- [x] Choose/document minimum Android version (7.0/API 24), structure and candidate dependencies.
The source for every item below is implemented. CI compiles all three variants
(workflow 02) and workflow 03 runs 76 device tests on API 24/35 emulators;
both levels pass (see the checkpoint at the end of this file). Physical-device
acceptance is still
pending. Local Gradle builds remain the user's to run; provide the command.
- [x] Compose/MVVM navigation, API/session client and safe token storage, Room
  cache, own-data cleanup on logout/deletion, refresh/offline/retry behavior.
- [x] Arabic/English strings, RTL, Arabic font, phone digits, accessibility,
  light/dark/extensible palette and placeholder icon.
- [x] Onboarding, upcoming events, standard country/city pickers, normalized
  search/filter/archive, multi-day/dual-zone event details.
- [x] Service list/filter/open-now/price, clustered OpenStreetMap, manual picking
  without GPS permission, call/directions/share/copy address.
- [x] Signup/verification/password/email flows, privacy/export/delete and feedback.
- [x] Registration/waitlist/reconfirm/cancel/overlap, my registrations/reminders.
- [x] Organizer content and request uploads, status/review reason, roster exports,
  cancellation/reschedule/template flow and organizer guide.
- [x] Follow/preferences/quiet hours, context-triggered notification permission,
  FCM token lifecycle, silent quiet-hour delivery and announcement banners.
- [x] Calendar integration (existing ICS may help), deep links, PDF external open,
  share text, Gregorian/Hijri display settings.
- [x] APK update metadata/check/install instructions, certificate trust scoped to
  intended server; explain moving to a real domain/certificate.
- [x] Emulator tests run in CI via workflow 03 (API 24/35, 76 tests), both levels passing. Physical-device acceptance still pending.

### Operations and final acceptance

- [x] Existing-version Linux/Python 3.14 dependency snapshot; no versions changed.
- [ ] Verify clean installation/platform portability of that snapshot.
- [x] IP-SAN/Nginx/systemd generator and configuration/renewal/firewall guidance.
- [ ] Actual IP/certificate, Nginx parsing, internet reachability and activation.
- [ ] Configure real SMTP, verify bilingual links/expiry and inbox arrival.
- [ ] Configure real FCM and verify delivery/quiet hours/invalid tokens/retries.
- [x] Weekly cron example, configured local backup destination, four-archive
  retention, SQLite snapshot, media/PDF coverage and credential/token exclusions.
- [x] Offline restore implementation and guide, current deletion-journal requirement
  with account stewardship and purged-item replay. No new database fields/migrations.
- [x] Six explicitly authorized integration tests with a disposable restore drill.
- [ ] First real backup/schedule/operational recovery acceptance.
- [x] Beginner deployment, backup/restore, update, signing/APK distribution and
  recovery guides; real operational/device acceptance remains separate.
- [ ] Review placeholder Terms/Privacy, location accuracy/Arabic labels and credit.
- [ ] Install/customize systemd units only in an explicitly authorized environment;
  no example has been activated here.
- [ ] Validate PostgreSQL portability before claiming it works there; current
  runtime/concurrency checks used SQLite only.
- [ ] Final cross-client permissions/privacy/language/accessibility/end-to-end
  review. Never equate source checks with successful deployment or phone behavior.

## Decisions to preserve and questions still open

Confirmed by user: Syria/all places; keep published items without personal
attribution after account deletion; banned queue position retained but promotion
suspended; organizer removal needs reason; whole-series signup covers published
future occurrences; staff archived corrections; short-notice reschedules retain
confirmed seats with optional reconfirmation. Do not ask these again.

Open or implementation-specific choices requiring review before dependent work:

- Confirmed: in-app registration is authoritative for seats and waitlists. External
  registration links are informational and do not reserve or consume seats.
- Confirmed: a user whose organizer role was removed may immediately request it
  again. Existing verified-email, active-account, one-open-request and upload rate
  limits still apply; approval is required again. Rejections also permit immediate
  reapplication. Existing server behavior already matches these decisions.
- Notification decisions confirmed: essential lifecycle/moderation pushes always
  enabled; digest 09:00 local; banners seven days; three announcements per admin
  per UTC day (configurable). Missed reminder expiry one hour after due, never
  after start; other occurrence pushes expire at start or after 24 hours.
  Quiet hours deliver silently rather than defer; client channel behavior awaits Android.
- Android minimum is now 7.0/API 24 under the user's original "you decide"
  delegation. Public-certificate preparation and scoped Network Security Config
  source exist, with actual Android TLS still unverified. Do not ask the same
  minimum-version question again unless new compatibility evidence requires it.
- Recurrence limit 52, skipping invalid monthly dates and rejecting DST ambiguity
  are current implementation policies; document or discuss before changing them.

## Verification and environment — do not overstate

Latest full backend run: 197 tests passed (33 added by the UI-review pass,
3 more on 2026-12-23), including localized API errors, dashboard coverage and
registration races. Configuration/OpenAPI validation passed. Android CI
evidence (2026-12-22/23): workflow 02 `review` passed (all three variants
compile; Telegram JVM tests pass), `preview` built debug APKs for all
variants, and `lint` passes (remaining warnings await a baseline — see
Suggested opening message). Workflow 03 runs the 76 listed device tests on
API 24 and 35
emulators; both levels pass (the API 35 demo timeout was an off-screen tap in
the test, fixed; see the checkpoint below). These validate compilation
and emulator behavior, not physical devices, real Firebase/SMTP, or production
deployment. This is dated evidence, not a guarantee about later source changes.

Supplied migrations were exercised in temporary databases only. Full Syria seed
in a disposable DB added 10,817 country/place rows; second run added zero. No
production database was migrated/seeded. No actual SMTP, FCM, browser dashboard,
Android device behavior, internet HTTPS, installed services or restore were verified.
Local Gradle builds are run by the user personally; CI builds run only through the manual GitHub workflows (02 and 03). Python dependencies were installed using
prebuilt wheels and no bytecode-writing checks.

Local `.venv` exists in this workspace; do not assume it transfers to another
computer. No production `.env`/secrets were created by the agent. Follow README
setup before management commands. Runtime files are ignored by Git. Tests use
`runtime/test.sqlite3`, not the live database. Never put real data there.

## Git layout

The active checkout tracks `origin/Final`; the December 2026 UI-review work
lives on branch `arena/55eccdac-munassiq`, based on `Final` at `eb006e3` (see
`work-log.md` for the commit list). The October 2026 consolidation and
publication to `master` are historical evidence. See [Git and GitHub](git.md)
for current branch and manual workflow instructions. The Android flavors and
their verification are described in [Telegram and demo](telegram.md).
their pending verification are described in [Telegram and demo](telegram.md).

## Suggested opening message for a new agent

> Continue Munassiq from this existing workspace. Read original.propmpt.md and
> docs/handoff.md, docs/plan.md and docs/work-log.md first, then verify current
> source and the root Git status. Backends 1-5 and the Android apps are
> implemented; the UI-review fixes are on branch arena/55eccdac-munassiq, and
> workflow 03 is green on API 24/35 and lint (workflow 02) passes. Next steps
> are physical-device acceptance, freezing the lint warnings in a baseline
> locally (add `lint { baseline = file("lint-baseline.xml") }` inside the
> `android {}` block of `android/app/build.gradle.kts`, then from the repo
> root run `android/gradlew -p android :app:lintBackendLiveDebug :app:lintTelegramDemoDebug :app:lintTelegramLiveDebug -Dlint.baselines.continue=true`
> and commit the block together with the generated
> `android/app/lint-baseline.xml` — config and file must land together, or
> CI lint fails in baseline-creation mode), and the merge
> decision. Local Gradle builds are mine to run; CI builds use the manual
> workflows 02/03, and their job annotations name any failure. Real
> browser/Firebase/production integration is still pending. Preserve confirmed
> decisions and local history. Git is already consolidated; do not recreate
> submodules, deploy, or run local builds. Ask about unresolved dependent
> policies, and follow my current AGENTS.md restrictions.

## UI-review checkpoint (2026-12-23)

The 2026-12-21 UI review is implemented (see `work-log.md`). Both Android apps
compile in CI: workflow 02 `review` (backendLive, telegramLive, telegramDemo
plus Telegram JVM tests) passed at `433da25`, and workflow 02 `preview` built
debug APKs for all three variants. Workflow 03 runs 76 device tests on API
24/35 emulators; run 51226794222 is green on both levels. The earlier API 35
timeout in `DemoDeviceTest#savedListingOpensFromYouAndCanBeRemoved` was an
off-screen tap in the test (the header button had scrolled out of the window),
not an app bug; the test now scrolls the button into view first. Workflow 03's
build step failed intermittently twice with no cause captured at the time -
`run-android-gradle.sh` now publishes the Gradle failure block as an annotation,
so read annotations first if it recurs. Real-device acceptance, real Firebase/SMTP and production deployment
remain unverified. Ship the server and app builds together (older apps receive
Arabic answers from the new server). The October 2026 finishing checkpoint is
superseded by this section; its detail remains in android.md and work-log.md.

## Operations implementation checkpoint (2026-10-16)

New operations scripts: backup_data.py, restore_data.py, prepare_deployment.py,
check_deployment.py, run_backend.py, publish_apk.py and prepare_app_links.py.
core/recovery.py syncs PII-free deletion intents before existing account/final-item
removals, without schema changes. Restore is conservative for rolled-back deletion
intents; see backup-restore.md. Never erase/truncate the current privacy journal.

Service account confirmed mhmmd; actual IP still not supplied. Generated disposable
reserved-IP systemd units passed syntax review after fixing paths with spaces.
Django check, pip consistency, Python/shell syntax and Android resource checks pass.
Nginx is not installed here. User explicitly approved temporary recovery tests;
all six passed including a real disposable backup/restore. No live-data recovery,
certificate/key generation, Gradle/build, release publishing, live credentials or
service activation occurred. Repeat with operations/scripts/check_recovery.py.
