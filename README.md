# مُنسِّق / Munassiq

A professional directory and event app. Never submit patient or clinical data.

[Telegram edition and offline demo](docs/telegram.md) cover the invite-only
Android pilot. [GitHub workflows](docs/git.md) cover manual CI and signed delivery.

## What is available now

| Area | Guide |
| --- | --- |
| Django accounts, permissions, and bilingual web dashboard | [Accounts](docs/accounts.md), [Dashboard](docs/dashboard.md) |
| Events, service points, reviews, registration, and exports | [Catalog](docs/catalog.md) |
| Native Android builds and device checks | [Android](docs/android.md), [Telegram and Demo](docs/telegram.md) |
| Push notifications, reminders, and preferences | [Notifications](docs/notifications.md) |
| HTTPS, scheduled jobs, backups, and releases | [Deployment](docs/deployment.md), [Backup and restore](docs/backup-restore.md), [Release](docs/release.md) |

See [the handoff](docs/handoff.md) for verified results and pending acceptance.

## Local setup (Linux, Python 3.10+)

Run each command from the project directory. Development uses your computer only;
do not expose the development server to the internet.

```bash
python3 -m venv .venv
```
Creates an isolated Python environment so dependencies do not affect other programs.

```bash
.venv/bin/python -m pip install --only-binary=:all: --no-compile -r backend/requirements.txt
```
Downloads backend libraries as ready-made packages, without building packages.
For the existing Linux/Python 3.14 environment, use
`backend/requirements-linux-py314.lock.txt` instead to reproduce the installed
versions. This snapshot does not install or change versions by itself. Other
Python/platforms need their own reviewed snapshot. If binary packages are
unavailable, stop and report the error rather than enabling builds.

```bash
cp .env.example .env
chmod 600 .env
```
Creates private configuration and restricts access to your Linux user.
If `.env` already exists, preserve it and add any missing settings from the example.

```bash
.venv/bin/python -c 'import secrets; print(secrets.token_urlsafe(64))'
```
Generates a random secret. Paste it after `DJANGO_SECRET_KEY=` in `.env`.
Keep that key private. The example local development settings include
`APP_PUBLIC_URL=http://127.0.0.1:8000`; deployment needs your actual HTTPS origin.

```bash
bash operations/scripts/run_management.sh migrate
```
Creates database tables from the supplied migration records. Back up an existing
database before applying future migrations. The helper creates private runtime
folders first; it does not run migrations unless you explicitly supply `migrate`.

```bash
bash operations/scripts/run_management.sh bootstrap_admin
```
Asks for your first administrator's email, name, and password. Password input is
hidden. It creates a verified admin and placeholder Arabic/English policies, and
refuses to run again if an admin exists. Admin does not automatically receive the
organizer role. Review the placeholder policies before launch.

```bash
bash operations/scripts/run_dev.sh
```
Starts the local development server. Visit:

- `http://127.0.0.1:8000/api/v1/health/`: expect `{"status":"ok","service":"munassiq"}`.
- `http://127.0.0.1:8000/api/v1/docs/`: interactive API documentation.
- `http://127.0.0.1:8000/api/v1/policies/current/`: current bilingual terms/privacy.
- `http://127.0.0.1:8000/dashboard/`: Arabic/English browser dashboard.

The health response proves only that the API answers, not SMTP or push delivery.
Press Ctrl+C to stop. API paths include a trailing slash; use the displayed paths.
The API documentation UI currently uses CDN assets. Dashboard CSS/JavaScript is local.
See [dashboard screens and verification limits](docs/dashboard.md).

## Try accounts using API documentation

1. Open the documentation and expand `POST /api/v1/auth/login/`.
2. Choose **Try it out**, enter your admin email/password, and execute.
3. A successful response contains an access token and a refresh token. Keep both private.
4. Click **Authorize** and paste only the access token to try authorized endpoints.
5. An ordinary signup supplies the current policy ID and `consent: true`, which
   means accepting both displayed Terms and Privacy. The resulting account is unverified.
6. Unverified users cannot apply to become organizers. Verify through the email link.

Access tokens last 15 minutes; refresh sessions last 30 days by default. Refresh
rotates both tokens, making the old pair unusable. Logout revokes the current session;
logout-all, password reset/change and confirmed email changes revoke all sessions.

See [account API notes](docs/accounts.md) for permission and file-handling details.

## Email and account cleanup

Set `EMAIL_HOST`, `EMAIL_PORT`, `EMAIL_HOST_USER`, `EMAIL_HOST_PASSWORD`, and
`EMAIL_FROM` in `.env` using your SMTP provider's details. The default is SMTP STARTTLS.
No real provider is configured by the example.

```bash
bash operations/scripts/run_management.sh send_account_emails
```
Sends up to 20 queued bilingual messages. Temporary failures schedule retries;
rerun the command after the retry time. Sent message bodies are cleared to avoid
retaining verification/reset link secrets. SMTP acceptance does not prove inbox delivery.
A crash after SMTP acceptance can produce a duplicate email on retry.
Links open a bilingual confirmation page; merely opening a link does not change an account.

```bash
bash operations/scripts/run_management.sh cleanup_accounts
```
Deletes accounts never verified within seven days, expired security records and
old orphaned private files. It is safe to repeat. Existing verified accounts remain.
The scheduled-service examples in `operations/systemd/` process mail each minute
and cleanup hourly; they are not installed or activated automatically.

## Checks and tests

```bash
bash operations/scripts/run_management.sh check
bash operations/scripts/run_management.sh test core accounts catalog notifications dashboard --noinput
```
`check` examines Django configuration. `test` creates and destroys a separate test
database in `runtime/test.sqlite3`, exercising security rules, API endpoints and
real two-connection registration races. Use local debug settings. This named test
file is separate from `runtime/database.sqlite3`; do not use it for real data.
These commands do not build the Android app. Builds, compilation, Gradle and
packaging require separate authorization.

See [the Git guide](docs/git.md#manual-actions-catalog) for manual CI and
[AGENTS.md](AGENTS.md#verification) for the local source checks.

## Try events and services

After installing the updated requirements and configuring `.env`, run:

```bash
bash operations/scripts/run_management.sh migrate
bash operations/scripts/run_management.sh seed_locations
```

Use development data for this walkthrough. The seed loads Syria and 10,816
bundled GeoNames places and preserves existing records when rerun.
[Location data and attribution](docs/locations.md)

Using the API documentation with your admin access token:

1. Create at least one category through `POST /api/v1/categories/`. For a service
   with prices, also create the currencies you want enabled through `/currencies/`.
2. Grant the organizer role to the creating account through the admin role endpoint.
   Admin/moderator status alone never authorizes creation.
3. Create an event or service. Expect `status: pending`; guests should not see it.
4. Sign in as a moderator/admin, claim its review, then submit an approved decision.
   It should now appear in the public event/service list.
5. Sign in as a verified regular user and register for an occurrence. With one seat,
   the first user is `registered`, the next is `waitlisted`. Cancelling the first
   before cutoff should promote the waiting user automatically.
6. Try an organizer edit: expect `pending_changes`, while guests still see the
   previous published version. Approval swaps in the new version.

Dates must include a UTC offset or `Z`; the `time_zone` field uses an IANA name such
as `Asia/Damascus`. Series registration operates on currently open future occurrences.
Choose cities through the searchable `/cities/?country=<id>&q=<name>&page=1` endpoint.

For Arabic-capable PDF exports, set `EXPORT_FONT_PATH` to an installed TrueType font.
The [content guide](docs/catalog.md) explains fields, privacy, state transitions,
exports, archive behavior, files and scheduled jobs.

```bash
bash operations/scripts/run_management.sh run_content_jobs
```

Runs archive, reconfirmation-expiry, promotion and three-day deletion work once.
Notification delivery uses the separate `send_notifications` command after Firebase
configuration; see [notification setup and policies](docs/notifications.md).
The content-job timer examples are not activated automatically.

## Deployment and recovery

- Configure Gunicorn behind Nginx with HTTPS. The deployment guide covers the
  service account, proxy headers, systemd, cron, SMTP, and Firebase.
  [Deployment](docs/deployment.md)
- Keep the runtime and private credentials out of Git. Restore to a new offline
  runtime using the current deletion journal. The backup guide covers retention,
  credential exclusions, and restore drills. [Backup and restore](docs/backup-restore.md)
- Keep the original Android signing key for updates. The release guide covers
  APK verification, publication, and domain App Links. [Android releases](docs/release.md)

## Work records and Git

- [Current status, evidence, and confirmed decisions](docs/handoff.md)
- [Remaining work](docs/plan.md)
- [Dated work log](docs/work-log.md)
- [Project requirements](original.propmpt.md)
- [Branch, recovery, and workflow instructions](docs/git.md)
- [Agent instructions](AGENTS.md)

## Shared references on this workstation

The shared guide root is `/mnt/Common/General Pograming and IDE Related Guides`. Paths below start there.

- Hosting and activation at `Operations/hosting.md`.
- Database setup and restore rehearsal at `Operations/postgresql.md`.
- Backup and restore design at `Verification and Recovery/Encrypted Backups - Format and Recovery Design.md`.
