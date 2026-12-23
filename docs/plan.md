# Remaining work

Read [the detailed handoff](handoff.md) for the feature-by-feature remaining
checklist, source map, unresolved decisions, Git handling and verification limits.
The consolidated target requirements are in [the updated prompt](../original.propmpt.md).

- Build and accept the changes from the UI review of 21 December 2026. The Kotlin was
  written without a compiler, so expect to fix build errors first. Then run workflow 03
  and check both apps on a phone, in Arabic and English, light and dark. Start with
  registration, reconfirmation, rotation inside a form, and notification taps.
- Verify real milestone-4 integration: configure Firebase and check delivery,
  invalid tokens, quiet-hour channels and foreground/background behavior with Android.
  Worker/APIs, follows/digests, announcements and settings/stats source exists.
- Finish the dashboard's browser checks: map tiles, city search, a failed upload,
  sharing, a real screen reader and real phones. Pages, both languages and automated
  accessibility checks were covered in December 2026 (see dashboard.md).
- Finish milestone 6: user runs setup/build commands personally (see docs/android.md).
  Do not run Gradle/builds on the user's behalf unless instructed again. Verify
  toolchain/dependencies from their output, fix build errors and run device/native
  tests. Complete the acceptance/gap checklist in docs/android.md. User's validation
  APK build succeeded after the nullable-value corrections. Latest native finishing
  source (gallery, localized errors/input, map accessibility and paged pickers) awaits
  the user's rebuild and phone acceptance. The HTML-inspired native design refresh
  also needs light/dark, RTL/LTR, large-font and navigation acceptance (android-design.md).
  Real server connections remain unverified.
- Verify the hosted Android review and Telegram emulator workflows. For the
  Telegram pilot, run the disposable smoke and signed-candidate acceptance
  checklist in [the Telegram guide](telegram.md#pilot-acceptance) before using
  real data. Measure APK size before trialling R8/resource shrinking. Local
  Gradle cache and parallelism tuning remain separate from this pilot.
- Generate final Nginx/IP-SAN HTTPS configuration after the user supplies the static
  IP (service account mhmmd). Tooling/guides exist; Nginx parsing, public deployment,
  real SMTP/FCM and Android TLS still need verification.
- Install reviewed backup cron only after deployment approval; verify first live
  backup/restore acceptance and protect current privacy journal. Six isolated
  integration tests/disposable restore drill passed; no live data was touched.
- Verify a clean install from the existing-version Linux/Python 3.14 lock snapshot;
  pip consistency passed, but other platforms need their own reviewed snapshot.
- Verify signed release/APK publishing and future domain App Links with the user's
  chosen key/server. Tooling exists; no key generation/release build/publishing ran.
- Review GeoNames location quality/Arabic fallbacks; preserve attribution in client pickers.
- Obtain explicit permission before builds, compilation, Gradle or packaging.
- Install additional Android tools side by side under /opt/android-shared, preserve
  other versions and defaults; select exact tools with command-scoped settings.

Shared-workstation source/configuration changes are source-only. Future authorized builds must verify managed output lookup, IDE cache/JDK selection, wrappers and preserved export/version behavior; no build or test execution is granted by these records. Existing generated data remains unmoved.
