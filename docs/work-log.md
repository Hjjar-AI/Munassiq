# Work log
## 2026-10-13 — backend core source
- Started Django/DRF following the recommendation and user instruction to begin code.
- Added environment configuration, UTC storage settings, Arabic/English localization foundation,
  public liveness endpoint, OpenAPI schema/docs, daily rotating logs, runtime preparation,
  development/production run scripts and systemd example.
- Added configuration and core endpoint tests; no database schema or migration actions.
- Product decisions remain pending; no account or content behavior implemented yet.
- Runtime verification pending dependency installation. Source completion is not runtime verification.
- Lightweight checks passed: AST syntax parsing of all 10 Python files and bash syntax checks for both run scripts; no compilation.
- Endpoint tests and server startup were not run: DRF, dotenv and drf-spectacular are missing.
- Milestone commit unavailable: .git is a read-only placeholder, not a usable Git repository.

## Backend core verification
- Installed binary-only backend dependencies in .venv; no builds or compilation.
- Django configuration check and all 7 core tests passed using isolated temporary runtime paths.
- Git initialized after approved sandbox escalation. Core milestone is ready for commit.

## 2026-10-13 — authentication and roles milestone
- Added custom email accounts, Argon2 passwords, current-policy consent, rotating/revocable
  opaque sessions, temporary login lockout, verification/reset/email-change flows,
  own account export/deletion, admin role/ban/delete controls and minimal audit metadata.
- Added private 5 MB image/PDF organizer applications, single-open-request constraint,
  atomic reviewer claims, admin unlock, decisions and post-commit credential deletion.
- Added bilingual email queue, SMTP retry command, repeatable seven-day account cleanup,
  job-run records and optional systemd schedule examples; no real email was sent.
- Supplied requested initial account migration. Tests apply migrations only in temporary
  test databases; no production database was created or altered.
- Django check, migration drift check, OpenAPI validation (warnings fatal), and all
  45 core/account tests passed. After adding the streaming upload size guard, all
  3 affected upload integration tests passed. Shell syntax and whitespace checks passed.
- First run exposed 403/401 mismatch on public credential endpoints; corrected and retested.
- Installed binary-only dependencies, with bytecode writing disabled during checks.
  No builds, packaging, Gradle or explicit compilation ran.
- Real SMTP, HTTPS, scheduled services and Android runtime remain unverified.
  Push decisions and banned-device suppression belong to milestone 4. Content stewardship
  must be added to account deletion before content models become available.
- Preserved pre-existing backend Git history/remote; root records backend as a submodule.
  Milestone commits are local only; no publishing or remote pushes.

## 2026-10-14 — backend content and registration milestone
- Added event/service revisions, review locks, moderation, private attachments, recurring
  occurrences, archive snapshots, search/location APIs, reminders and roster CSV/PDF exports.
- Implemented atomic registration transitions, FIFO eligible promotion, cancellation,
  rescheduling, capacity checks, transition logs and durable notification intents.
- Applied user decisions: short-notice changes retain confirmed seats; banned users keep
  queue positions without promotion; account deletion retains published items without
  personal attribution; organizer removal requires a reason; series signup covers published
  future occurrences; staff may auditably correct archived details.
- Bundled 10,816 Syrian GeoNames populated places with source/license attribution;
  756 names use English fallback. Disposable database import added 10,817 country/place
  records, then zero on repeat. No production database was changed.
- Full run passed 106 core/account/catalog tests, including three concurrent registration
  tests. After the final attachment permission change, three targeted tests passed,
  including one new regression case; the complete 107-test suite was not rerun.
- Django configuration, migration drift, OpenAPI validation, Python AST, shell syntax and
  whitespace checks passed. Requested migrations were exercised in temporary databases.
- Push delivery, dashboard, Android, actual SMTP/HTTPS and scheduled service deployment
  remain unfinished or unverified. No builds, compilation, packaging or Gradle ran.

## 2026-10-15 — continuation handoff
- Filled original.propmpt.md with consolidated requirements and confirmed later
  decisions, distinguishing implementation policies and undecided behavior.
- Added docs/handoff.md with source/status map, detailed missing-feature checklist,
  unresolved questions, historical verification limits and new-agent instructions.
- Explained why the existing backend became a submodule, the two-commit workflow
  and risk of unpublished backend commits being absent from a remote clone.
- Linked handoff from README and plan. Documentation only; no application source,
  migrations, test suite, builds, repository layout or deployment changed.

## 2026-10-15 — notification backend milestone
- Added private session-bound device registration/rotation, user preferences,
  organizer/category follows, first-publication deduplication and local daily digests.
- Added due-reminder generation, FCM HTTP v1 OAuth adapter, durable per-device
  attempts/retries/expiry, invalid-token cleanup and ban/logout suppression.
- Added bilingual segmented announcements/banners, configurable daily admin cap,
  public app settings and audited admin-wide statistics APIs; supplied migrations
  and optional notification service/timer examples, not installed.
- User confirmed essential pushes always enabled; digest 09:00 local, banners
  seven days, three announcements per admin per day (UTC implementation), reminder
  grace one hour bounded by start, other occurrence messages start/24-hour expiry.
- Installed new dependencies as prebuilt wheels only; configuration, migration
  drift and OpenAPI validation passed. Full core/account/catalog/notification run
  passed 131 tests, including 24 notification tests and existing registration races.
- Subsequent source review rejected zero-minute reminders, which cannot deliver
  under the approved expiry rule. Two targeted tests passed (the new boundary and
  existing reminder/reschedule flow); the complete 132-test suite was not rerun.
  Python AST, shell syntax, Markdown links and whitespace checks passed.
  No production database changes, real push, deployment,
  compilation, builds, packaging or Gradle ran. Firebase/Android channel/receipt
  integration, dashboard, backup/restore and Android implementation remain pending.

## 2026-10-15 — web dashboard milestone
- Added server-rendered Arabic/English RTL/LTR browsing/account/organizer/staff
  dashboard, public event/service fallbacks, configured APK links, profiles and
  category event filters. No dashboard model or migration was introduced.
- Added fixed local API dispatch, HttpOnly session cookies/rotation, CSRF-protected
  forms and confirmation pages, private downloads, role/IP guards and no-store
  responses. APIs remain bearer-only; no browser tokens appear in page scripts.
- Added human-readable content forms, local-date conversion, image/PDF handling,
  service hours, searchable country/city choices, duplicate warning confirmation,
  manual OpenStreetMap picker, service clusters and existing-item management.
- Connected review locks/decisions, applications/credentials, reports/feedback,
  rosters/exports, admin users/roles/bans/audit/settings/stats/policies/announcements.
- Fixed evidenced current-policy failure with multiple policy versions; signup
  now rejects consent to an outdated displayed version. Allowed audited reviewer
  attachment uploads for corrections without granting item-creation privileges.
- All 153 tests passed, including 21 dashboard integration/security/workflow cases.
  Configuration/OpenAPI checks passed. Python AST, JavaScript parse-only and
  whitespace checks passed; no builds, compilation, packaging or Gradle ran.
- The final coincident-marker link list and preserving stricter response referrer
  policy received source checks; no browser runtime verification. No supported
  preview/browser tool was available. Layout/RTL/mobile/a11y/maps/share/async file
  UX and complete Arabic server-error copy remain acceptance work. Production
  deployment, real SMTP/FCM, Android and backup/restore remain pending.

## 2026-10-15 — Android source / first-build checkpoint (milestone 6 in progress)
- Added a root-tracked native Kotlin/Compose/MVVM/Room project (no new submodule),
  API-24 minimum, candidate pinned toolchain, Arabic/English resources, RTL/theme/
  calendar settings, onboarding and placeholder vector icon. No app APK exists.
- Added HTTPS/bearer refresh client, Android-Keystore session encryption, bounded
  account-scoped recent cache, logout cleanup, native browsing/filter/details,
  registration/reminders, organizer forms/uploads/roster/export and account settings.
- Added Compose manual OSM picker/marker grouping, calendar/share/file-provider
  actions, FCM device sync/receipt source, contextual notification permission,
  local quiet-hour checks, deduplication/expiry and update metadata handling.
- Added text-only deployment preparation for a configured HTTPS host/public PEM,
  scoped Network Security Config and source/resource checking instructions.
- Extended server app settings with APK version code and migration; changed FCM
  payloads to data-only title/body/expiry plus item-kind routing for receipt-time
  quiet handling. Full backend run passed 155 tests; config/OpenAPI checks passed.
- Android XML, matching 233 Arabic/English resource keys, literal references,
  no-location-permission/disabled-backup checks and disposable public-CA/self-signed
  text preparation checks passed. No Gradle, dependency resolution, compilation,
  native tests, device/emulator, TLS handshake, APK packaging or deployment ran.
- docs/android.md records exact source coverage, first-build setup and acceptance
  gaps, including staff tools staying browser-based, verified App Links/signing,
  native validation/gallery/a11y/map/picker/UI work and real FCM/TLS verification.
  Do not mark Android complete or equate backend tests with Android verification.

## 2026-10-15 — user-run build workflow and side-by-side tools
- Read installed tools: Java 21, shared SDK at /opt/android-shared/Sdk, existing
  Gradle 8.7 under the user's wrapper cache; the pinned Gradle 8.13/SDK 35 were absent.
- Began temporary official archive downloads after "continue" to the build question;
  the interrupted job stopped with partial archives only. No Gradle/build ran,
  no tools were installed and no defaults were changed.
- User clarified: tools belong beside existing Android versions, defaults stay
  unchanged, and the user will run builds personally. Recorded this as current
  policy; do not treat earlier build authorization as permission to run it now.
- Added checksum-verified/resumable side-by-side setup script and an explicit-path
  build script. They are supplied for the user's terminal and were not executed.
- Moved the stopped job's partial archives and official checksum/metadata into
  /opt/android-shared/downloads/munassiq, without overwriting existing files.
  The user-run installer will resume/verify them; no versions were installed.
- Added a labelled validation configuration that blocks API calls until real IP
  HTTPS settings are supplied. A domain is not required; actual IP/certificate
  remain unspecified. Validation source/resources were checked without a build.

## 2026-10-15 — first user-run Android build correction
- User's Gradle 8.13 build reached KSP, then reported a missing closing brace in
  AppScreen.kt. Closed the FollowsScreen LazyColumn and expanded its nested lambdas
  so each scope is visible. No dependency or version changes.
- Lightweight resource/source checks passed; no agent-run Gradle, compilation,
  packaging or tests. Compilation and APK creation await the user's next build.

## 2026-10-15 — successful user build and nullable-value warnings
- User reported assembleDebug BUILD SUCCESSFUL after the brace correction.
  This verifies validation APK compilation/packaging, not server/device behavior.
- Fixed the three reported warnings: nullable JSON form values and absent roles
  arrays now use safe calls with empty-string fallbacks instead of direct calls.
- Resource/source checks and diff whitespace checks passed. No Gradle, compilation
  or tests run by the agent; warning-free compilation awaits the user's rebuild.

## 2026-10-16 — shared Android tools organization
- User confirmed the corrected validation build succeeded; device/server acceptance
  remains pending.
- Grouped the five existing download archives/checksum/metadata files under
  /opt/android-shared/downloads/gradle and downloads/android-sdk. Verified SHA-256
  before and after each move; removed the now-empty downloads/munassiq folder.
- Updated the installer to use these tool-specific directories, with legacy archive
  reuse. Preserved installed tools, SDK structure, versions, caches, defaults and
  unrelated /opt applications. Documented the layout in docs/android.md.
- Python syntax/help and diff checks passed; no downloads, builds or tests ran.

## 2026-10-16 — multi-account access inspection
- Host inspection confirms mhmmd/work already share android-dev, developer and
  pnpm-users groups. Sandbox nobody/nogroup mappings were misleading: the shared
  Gradle daemon directory is owned by work with mode 700, not corrupt ownership.
- Corrected mhmmd .bashrc ANDROID_HOME to /opt/android-shared/Sdk; private backup
  .bashrc.before-android-sdk-fix-20261016 retained. Shell syntax check pending.
- Project Android/build directories belong to mhmmd:mhmmd and are not writable by
  work. Shared tools are readable/executable. No new group or tool version needed.
- Automatic approval review rejected recursive group/ACL changes to android because
  they could expose deployment secrets. No project permissions were changed.
- work home configuration remains inaccessible without authentication. Await exact
  failing command/error and approval of shared-checkout access or separate checkout.
  No Gradle/build/tests ran; no caches were deleted or merged.

## 2026-10-16 — approved shared Android checkout access
- User explicitly approved write sharing between mhmmd/work, including Android
  deployment configuration. Applied developer-group read/write ACLs within android
  only and default directory ACLs for future build files. Verified 1,575 entries.
- Preserved file ownership, system/tool permissions, backend and Git metadata.
  Both users already belong to developer; no group creation/change was needed.
- mhmmd .bashrc syntax check passed. work shell configuration still not inspected;
  use command-scoped GRADLE_USER_HOME=$HOME/.gradle for its build and a home-folder
  log, since the project root is not shared for writing. No Gradle/build was run.

## 2026-10-16 — work account configuration helper
- Direct work home access still denied; sudo requires interactive authentication.
  No attempt made to bypass account isolation or request a password in chat.
- Added configure_android_account.py for work to run itself: backs up .bashrc,
  configures shared SDK and personal Gradle cache in a repeatable managed block.
  Preserves Java/Gradle versions and unrelated settings; refuses root execution.
- Python syntax and diff checks passed; helper not executed against work's private
  settings. User must run it as work. No Gradle/build/tests ran.

## 2026-10-16 — authorized work setup attempt
- User explicitly authorized authenticated account configuration. sudo authentication
  failed once; cancelled the prompt without repeated guesses. work .bashrc was not
  changed and its configuration checks did not run. Existing project ACL fix remains.
- No credential recorded in project files. work can run configure_android_account.py
  directly from its own session, without sudo. No Gradle/build/tests ran.

## 2026-10-16 — five native finishing areas
- Implemented memory-only sampled photo gallery (including profile photos), larger
  view, per-photo removal and event/service upload limits; preserved API file access.
- Added localized structured errors, known account/catalog/registration translations,
  field/status fallbacks, preserved user-authored ban reasons and spoken errors.
- Added native date/time controls, localized digit/decimal normalization, appropriate
  keyboards, exact decimal price serialization and field-labelled parse errors.
- Added paged/searchable city/venue pickers. Verified production backend city array
  responses use X-Next-Page; client adapts that header without changing backend API.
- Added spoken map controls, coordinate selection, accessible places list, retry,
  existing-coordinate initialization and bounded embedded scrolling.
- XML/304 bilingual keys/literal references/manifest and whitespace checks passed.
  No Gradle, builds, compilation, tests or device run. Prior user APK success predates
  these changes. Docs record precise fallback and acceptance limitations.
- User confirmed work account helper ran and SDK/personal-cache outputs are correct.

## 2026-10-16 — both accounts' Bash configuration organization
- Organized /home/mhmmd/.bashrc and /home/work/.bashrc with consistent sections
  for history, terminal/prompt, aliases, completion and installed development tools.
- Replaced old prose comments; preserved disabled options and managed Android
  markers. Exact executable lines and their order are unchanged, verified before
  writing; bash -n passed for both files. No shell startup commands were executed.
- Created private timestamped .bashrc.before-organization-* backups in each home.
  work retains its final personal-cache override; its earlier assignment is labelled
  legacy. No Java/SDK/Gradle versions, PATH behavior, permissions or caches changed.
- Used direct work-account authentication successfully; no credential stored in
  project files. No Gradle, builds, compilation or tests ran.

## 2026-10-16 — HTML-inspired Android design refresh
- Reviewed 17 local Downloads HTML themes; primary inspiration was Material You
  light/dark, One UI spacing and minimal typography. Original files left untouched.
- Added shared native teal/sage theme tokens/shapes/type and dependency-free Canvas
  glyphs, bottom navigation, secondary chips, spacious header/cards, browse intros,
  pill search/collapsible advanced filters, detail heroes and settings sections.
- Preserved prior native finishing edits, APIs, roles and Arabic/English behavior.
  No WebView/sample business data, font downloads or tool/dependency versions added.
- XML/313 bilingual keys/literal references/manifest/whitespace checks passed.
  No Gradle/build/compilation/tests or rendered visual QA; user rebuild and device
  acceptance required. Design rationale and limits recorded in android-design.md.

## 2026-10-16 — consolidate Git into one repository
- User requested fixing the nested/submodule layout after choosing one repository.
- Saved current Android/tooling/docs edits in checkpoint dee7218. Created verified
  full bundles, Git metadata archive and 158-file working snapshot/checksum manifest
  in private ignored .repo-backups/20261016-monorepo before conversion.
- Imported backend main (37f686f) unchanged into archive/backend-main and joined
  histories with an ours-strategy merge plus the exact backend files under backend/.
  Retained the original backend .git in recovery storage; removed the active gitlink,
  .gitmodules and submodule configuration. No histories were rewritten.
- Kept root master and sole active origin=https://github.com/Hjjar-AI/Munassiq.git.
  No network fetch/push, remote deletion or build/test/migration work performed.
- Updated README, handoff, consolidated prompt and Git/recovery guide. Historical
  log entries retain the previous two-repository arrangement as history only.

## 2026-10-16 — user-authorized publication
- User explicitly requested pushes. Fetched origin and verified origin/master was
  an ancestor of the consolidated local branch; no concurrent remote changes needed
  merging. Normal push advanced master from 8824194 to df2a14c, including original
  backend history, and established upstream tracking.
- Recovery snapshots/credentials/runtime/build outputs stayed ignored. No force push,
  old-backend remote changes, deployment or build/test work performed.
- Updated current Git documentation to reflect publication; historical records of
  the conversion remaining local at that time are retained.

## 2026-10-16 — branch cleanup
- User requested fixing branch clutter. Fetched origin, verified the backend archive
  tip was an ancestor of master and safely deleted local archive/backend-main with
  git branch -d. No force deletion or remote branch removal.
- Original backend tip 37f686f remains reachable through the consolidation merge;
  bundles and metadata recovery snapshots remain unchanged. master is the sole
  local/permanent remote branch. Updated history commands and branch guidance.
- No source, versions, builds, tests or migration changes.

## 2026-10-16 — remaining product decisions confirmed
- User chose authoritative in-app seat/waitlist registration and immediate organizer
  reapplication after role removal. Updated prompt, account docs, handoff and plan.
- Production ApplyView already checks current organizer role, verified-account
  permission, one pending request and upload rate limits, with no historic-role
  cooldown. Role removal deletes the grant. No code change was necessary.
- No build, tests or migration inspection/work performed; whitespace check passed.

## 2026-10-16 — missing operations/release implementations
- User confirmed mhmmd as service account; actual static IP still pending.
- Added online SQLite/media backup, exclusions/scrub/VACUUM, checksums, private
  retention/lock/logging and weekly cron example. Added new-target offline restore,
  current-journal validation, deletion replay/stewardship, cleared auth/queues and
  credential reapplication. core/recovery.py journals existing deletions before
  removal; no database fields or migrations changed. Conservative rollback policy
  and persistent journal requirements are documented in backup-restore.md.
- Added IP-SAN/self-signed certificate and Nginx/systemd generator, loopback proxy,
  public static/APK paths, preflight, safe .env-based backend launcher and complete
  deployment/update guides. No generated production configuration was installed.
- Added environment-only Android release signing, validation-release rejection,
  signed APK verification/publication helper, domain assetlinks generation/opt-in
  and native HTTPS service routing. No versions or installed tools changed.
- Pinned 35 already-installed runtime distributions for Linux/Python 3.14. pip check
  passed. Python/shell/resource/whitespace checks and Django configuration check
  passed without DB creation. Disposable reserved-IP generated systemd units passed
  host syntax verification after fixing WorkingDirectory/EnvironmentFile quoting;
  sandbox socket restrictions required read-only host verification. Host xfs units
  emit unrelated CPUAccounting warnings; no generated-unit warnings remained.
- No Nginx executable exists here. No real backup/restore drill, test-suite work,
  certificate/signing-key generation, Gradle/build, APK publication, SMTP/FCM,
  firewall change or service installation/start. Explicit permission for temporary
  integration tests/restore drill was asked under AGENTS.md; answer pending.

## 2026-10-16 — authorized recovery verification
- User explicitly approved backup/restore integration tests and disposable restore
  drill. Added core.tests_operations and isolated check_recovery.py runner.
- All six tests passed in 7.210 seconds: real SQLite/media backup and four-archive
  retention; credential/token/queue scrub including freed pages; current-journal
  account/final-item deletion replay with stewardship and waitlist promotion;
  missing-credential reapplication; refusal of existing targets, foreign/missing
  journals and tar traversal/checksum tampering; journal permission failure blocks
  account deletion before any changes. Duplicate deletion intents replay safely.
- Temporary test databases used existing supplied migrations automatically. No
  migration files inspected/changed, live database opened or outbound SMTP/FCM sent.
- Updated current guides/plan/handoff to distinguish successful disposable recovery
  from still-unverified production scheduling/storage/HTTPS/device acceptance.

- Re-ran the six checks through the new isolated check_recovery.py entry point:
  all passed in 7.256 seconds, with no non-test DB created. Final source syntax,
  shell syntax, 313-key Android resource/manifest and whitespace checks passed.

## Shared workstation paths — 2026-11-14

[The shared Android guide](/opt/android-shared/AGENTS.md) and [current layout](/opt/android-shared/README.md) own workstation paths. All five projects select their pinned wrappers, common Gradle home, JDK 21 and registered future work directories; helpers retain portable CI defaults. Project-local `.gradle`/`.kotlin` caches and two stale old-account JDK configuration files were removed after retention/verification; `.idea`, current project build outputs, exports, credentials, signing and version counters remain unchanged. Aqaqeer's pinned 9.8.2 distribution was downloaded with authorization, verified against the official/project SHA-256 and prepared without invoking Gradle.

The separately authorized retained-data consolidation verified 4,977 dependency files and four extracted distribution trees as byte-identical to their canonical active-cache copies, then removed redundant copies and regeneratable caches (97,856 readable files, 11,478,857,070 bytes). No artifacts were missing and no identity conflicts were found; binary resolver/cache metadata was never merged. Keystores, configuration and original verification/APK outputs are preserved privately under `maintenance/organization-20261114/retained-consolidation/preserved`. The current result/administrator receipt there records the remaining old-account daemon cleanup status. Public dependency hashes, wrapper/cache paths, distribution availability, document references and whitespace are checked separately from runtime. No Gradle/build/test/lint/device command accompanied this maintenance; compilation, IDE sync, cache reuse and runtime behavior remain unverified. Earlier stage inventories are historical; removed regeneratable caches are no longer available for byte-for-byte rollback.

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

## 2027-01-01 — design-system consolidation and state hardening (backend edition)
- A three-part UI review of both editions produced a prioritized list; this entry covers the
  first implementation batch. Android Gradle verification stays with the user's machine and the
  manual workflows; local source checks were run here.
- DesignSystem.kt: the light/dark/black palettes moved into pure `catalogLightColors()`,
  `catalogDarkColors()` and `catalogBlackColors()` functions; `CatalogThemeMode.background()`
  reads the same factories, so the splash can no longer drift from the app. Success and Warning
  tone colors moved from hex checks on `LocalCatalogDark` into a provided `LocalCatalogTones`
  (`CatalogTones`); the pairs stay fixed on purpose so the tones keep their meaning under a
  dynamic wallpaper palette. Recurring radius literals now use the theme `Shapes` roles and two
  new tokens (`CatalogPillShape`, `CatalogBannerShape`); no visual values changed.
- AppScreen: the backend edition now animates screen switches the way the Telegram edition
  already did — `AnimatedContent` on the screen entry, a 190 ms direction-aware slide for push
  and pop, and no transition involving the map, which is too heavy to compose twice. The
  outgoing screen is drawn from a short `render(entry)` snapshot kept by the view model
  (`leaving`), so the animation shows the page that left.
- The compose animation dependency moved from the telegram flavor to the common dependencies.
- AppViewModel: the visited screen trail and the current screen persist through process death
  in a `SavedStateHandle` (screen paths only; data refetches on return), matching the Telegram
  edition's existing pattern. The open form's typed values persist the same way through a
  saved-state provider, restored when the same form opens again; a field the form spec fills in
  itself (import drafts, edits) keeps its prefilled value. Back history is capped at 15, and
  unreachable entries' saveable slots are released by AppScreen through `evictedEntries`.
- Choosing a theme no longer restarts the activity: the preference is held as state in
  AppScreen and passed to SettingsScreen as `theme`/`onTheme`, so it applies at once. Language
  changes still restart, because the locale lives in the activity base context.
- MapScreen: marker clustering moved out of the draw phase into a `remember(markers, zoom)`
  cluster list; tiles download six at a time instead of sequentially; tap detection no longer
  restarts when markers refresh; the marker fetch stops after ten pages.
- PhotoGallery: one download and decode per picture per gallery with quiet prefetch of the
  neighbouring picture; the fullscreen dialog uses half the screen height instead of a fixed
  440 dp that clipped on small and landscape phones. `CatalogDetailTitle` marks its title as a
  screen-reader heading. AppGlyph draws from a cached stroke and cached heart/star paths
  (`drawWithCache`) instead of rebuilding them every draw.
- Data layer: `SessionVault` caches its Keystore key instead of looking it up per request;
  `ApiClient.download` no longer pays an extra "me/" roundtrip per file — it retries once with
  a refreshed session on 401, which is safe for read-only transfers. Uploads keep their
  preflight refresh, since a consumed upload must not be retried blindly.
- Backend: `MeView.patch` derives `save(update_fields=...)` from the validated keys instead of
  the hardcoded `['name', 'language']`, so new profile fields cannot be silently dropped.
- Local source checks passed: repository check, Android source check, CI policy check and the
  script unit tests. Kotlin compilation, lint, device tests and emulator acceptance remain
  pending with the user's Gradle runs. Deferred for later batches: sealed UiState.data, the
  backend machine-readable error codes, catalog query push-down, pagination unification, and
  the Components.kt file split.

## 2027-01-01 — second batch: component split, backend query count, error contract
- Components.kt (466 lines) split by responsibility into Tone.kt, Banners.kt, States.kt, Rows.kt,
  Inputs.kt, Buttons.kt and Dialogs.kt in the same package; signatures are unchanged, so callers
  and device tests needed no edits. Components.kt is gone.
- Detail and occurrence screens no longer return a blank page when a response has an unexpected
  shape; they show the load-failed empty state with Retry.
- Backend catalog listings prefetch occurrences with their revisions and events (one extra query
  per page instead of one per item). item_data now reads occurrences through .all(), which the
  prefetch cache serves; Occurrence gained Meta.ordering = ['starts_at', 'pk'] so the un-prefetched
  single-item reads keep the chronological order (migration 0004, options only). A new regression
  test pins the occurrence query count for a multi-event page.
- Error wording is now a checked contract: check-repository.py compares the sentences the Android
  app maps (InputSupport.kt) against the backend's Arabic table (core/messages.py), so the two
  places can no longer drift apart silently. Two dead Android mappings were removed along with
  their now-unused strings (reconfirmation_closed, incorrect_credentials). Django/DRF built-ins
  stay on a small client-only allowlist, since the server translates those itself.
- Deliberately not done: unifying the cities X-Next-Page header with the body-based next_page.
  The header is consumed by the dashboard (locations and city search) and pinned by tests, and
  the Android adaptation is a single documented function; migrating the protocol would touch a
  tested contract for no user-visible gain.
- Verification: all 202 backend tests pass locally (including the new query-count test); the
  repository, Android source, CI policy and script checks pass. Kotlin compilation, lint and
  emulator suites remain with the user's Gradle runs.
