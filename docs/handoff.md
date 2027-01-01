# Handoff

Updated 2027-01-01. Read [AGENTS.md](../AGENTS.md) and use the [plan](plan.md)
for open work, the [work log](work-log.md) for recent changes, and the
[requirements](requirements.md) for product scope.

## Where the project stands

Milestones 1–5 have source implementations. Native Android acceptance remains
open for the Django edition, Telegram Live, and Demo. The active branch is
`Final`. The two agent commits entered its history through merge `9dd39d9`
with reviewed files from `97bc628`.

On `332671e`, repository checks, Android compile/JVM tests, lint, and the Django
suite passed. Workflow 03 found one Telegram Demo test failure on both API levels.
The test searched for a category by text shared by the new card label and the
filter option. The follow-up scopes the tap to the filter sheet.
[Work log](work-log.md) · [Earlier Android evidence](history/handoff-2026-12-31.md)

Production setup still needs a public endpoint, SMTP, Firebase, service activation,
and launch content. Ship the Django server and Android update together when
changing API language behavior. [Deployment](deployment.md) · [Launch content](launch-content.md)

## Source map

| Area | Source and guide |
| --- | --- |
| Settings, health, schema, runtime | `backend/config/`, `backend/core/` and `operations/scripts/`. [Deployment](deployment.md) |
| Accounts and consent | `backend/accounts/`. [Accounts](accounts.md) |
| Catalog and registration | `backend/catalog/`; preserve item → occurrence lock order. [Catalog](catalog.md) |
| Notifications | `backend/notifications/`; delivery runs in the separate worker. [Notifications](notifications.md) |
| Dashboard | `backend/dashboard/`, with its local API bridge and bilingual templates. [Dashboard](dashboard.md) |
| Android apps | `android/app/src/`; shared UI and contributor imports in `main`, Django in `backend` and `backendLive`, and Telegram in `telegram` with Live and Demo variants. [Android](android.md) · [Telegram](telegram.md) |
| Backup and recovery | `operations/scripts/` and the deletion journal logic in `backend/core/recovery.py`. [Backup and restore](backup-restore.md) |

## Confirmed decisions and implementation policies

Confirmed by user: Syria/all places; keep published items without personal
attribution after account deletion; banned queue position retained but promotion
suspended; organizer removal needs reason; whole-series signup covers published
future occurrences; staff archived corrections; short-notice reschedules retain
confirmed seats with optional reconfirmation. Do not ask these again.

Other recorded decisions and current policies:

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
