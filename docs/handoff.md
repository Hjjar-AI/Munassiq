# Handoff for the next conversation or agent

Updated 2026-12-31. Start with [AGENTS.md](../AGENTS.md), then use
[the project requirements](../original.propmpt.md), [remaining work](plan.md),
and [work log](work-log.md).

## Where the project stands

Milestones 1–5 are implemented, and the Android editions are in milestone 6
acceptance. On `Final` at `1a52986`, repository checks, Android review, and
emulator tests on API 24 and 35 passed. Android lint found one Compose locale
read error shared by Telegram Live and Demo. The local fix uses
`LocalConfiguration`. Hosted lint on the fix and physical-device acceptance
remain pending. [Repository checks](https://github.com/Hjjar-AI/Munassiq/actions/runs/53016713905)
· [Android review](https://github.com/Hjjar-AI/Munassiq/actions/runs/53016718627)
· [Emulator tests](https://github.com/Hjjar-AI/Munassiq/actions/runs/53016723074)
· [Lint findings](https://github.com/Hjjar-AI/Munassiq/actions/runs/53016762150)

Real Firebase, SMTP, and production deployment still need verification. Ship the
server and app updates together because older apps send no `Accept-Language` and
the new server answers them in Arabic. See the [Android guide](android.md) for
user-run builds and [the Git guide](git.md) for manual CI.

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

## Remaining work

- [Current checklist](plan.md) for Android acceptance, dashboard QA, and operational work.
- [Notification delivery](notifications.md) for real Firebase receipt, quiet-hour
  channels, foreground/background delivery, expired tokens, and retries.
- [Android device acceptance](android.md#device-acceptance-and-remaining-work)
  and [Telegram pilot acceptance](telegram.md#pilot-acceptance).
- [Dashboard browser evidence](dashboard.md#maps-and-verification-limits).
- [Deployment](deployment.md) and [backup/restore](backup-restore.md) for live
  HTTPS, SMTP, scheduling, and recovery. Confirm PostgreSQL portability before
  relying on it. Existing runtime and concurrency checks used SQLite.
- Final review of placeholder Terms and Privacy, location accuracy and attribution,
  and cross-client permissions, privacy, language, and accessibility.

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
variants, and `lint` passes with the committed baseline. Workflow 03 runs the 76 listed device tests on
API 24 and 35
emulators; both levels pass (the API 35 demo timeout was an off-screen tap in
the test, fixed; see the checkpoint below). These validate compilation
and emulator behavior, not physical devices, real Firebase/SMTP, or production
deployment. This is dated evidence, not a guarantee about later source changes.

Supplied migrations were exercised in temporary databases only. Full Syria seed
in a disposable DB added 10,817 country/place rows; second run added zero. Production migrations, seeding, SMTP, FCM, public HTTPS, installed services,
and live restore still need verification. Python dependencies were installed
from prebuilt wheels.

Local `.venv` exists in this workspace; do not assume it transfers to another
computer. No production `.env`/secrets were created by the agent. Follow README
setup before management commands. Runtime files are ignored by Git. Tests use
`runtime/test.sqlite3`, not the live database. Never put real data there.

## Git layout

The active checkout tracks `origin/Final`. The December 2026 UI-review work
originated on branch `arena/55eccdac-munassiq`, based on `Final` at `eb006e3` (see
`work-log.md` for the commit list). The October 2026 consolidation and
publication to `master` are historical evidence. See [Git and GitHub](git.md)
for current branch and manual workflow instructions. The Android flavors and
their verification are described in [Telegram and demo](telegram.md).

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
