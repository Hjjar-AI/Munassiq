# Android source and build guide

The Android source is under `android/`. Follow [AGENTS.md](../AGENTS.md)
for build authorization and [the handoff](handoff.md) for current CI evidence
and acceptance status.

For reusable toolchain setup and resource checks, see [Android toolchains](https://github.com/Hjjar-AI/Notes/blob/Final/android/build-and-toolchains/android-toolchains-shared-sdks-and-gradle-caches.md) and [Android string locale preflight](https://github.com/Hjjar-AI/Notes/blob/Final/tools/android/string-locales.md).

## Shared tool layout

The project wrapper pins Gradle 8.14.9 and its official distribution checksum.
On the shared workstation it selects the existing shared Gradle home and JDK 21.
Munassiq is absent from the current workstation project registry. Until it has a
Munassiq registration, builds use this checkout's own project cache and output
folder. Use the Android project directory in this checkout when reading paths.
[Shared Android workstation](/opt/android-shared/README.md)

## Commands for your terminal (current workflow)

Run from the project directory:

```bash
python3 -B operations/scripts/setup_android_tools.py
```

Downloads/checks the pinned archives and installs alongside existing versions:
`/opt/android-shared/Sdk/platforms/android-35`,
`/opt/android-shared/Sdk/build-tools/35.0.0`, and
`/opt/android-shared/gradle/distributions/gradle-8.14.9`. Download archives stay in
`/opt/android-shared/downloads/gradle` and `downloads/android-sdk`, grouped by tool
rather than project. Partial downloads resume when the provider supports it. Existing installations are preserved. It does not run a build,
change PATH/Java/SDK defaults or accept licenses. The shared SDK already has an
accepted license record; this command does not change it. You need write access
to those shared directories. If permission fails, report the error rather than
running the whole toolchain as root. You may use `--root` for a different explicit
shared installation directory if desired.

Until your actual IP HTTPS server and public certificate are ready:

```bash
bash operations/scripts/build_android.sh --validation --console=plain 2>&1 | tee android-build.log
```

Builds a **validation-only debug APK**, with a visible warning and API networking
blocked. A reserved, non-connecting address is used only to validate compilation.
`tee` displays and saves the output so you can share compiler errors. The build
script selects the checksum-pinned wrapper and SDK paths for this process; shell and
Android Studio defaults remain unchanged. A successful build should place the APK
under `android/app/build/outputs/apk/backendLive/debug/` on an unmanaged
checkout. If the correct checkout is registered, the shared workstation selects
its registered output path. The earlier validation build predates this toolchain
and source-set layout.

When `android/deployment.properties` contains your actual HTTPS IP origin and
public certificate, use the connecting build instead:

```bash
bash operations/scripts/build_android.sh --console=plain 2>&1 | tee android-build.log
```

No domain is required. The server certificate must include the static IP as an IP
Subject Alternative Name. These scripts do not set up the server's HTTPS for you.
JDK 21 is currently installed and selected on this machine; the source targets
Java 17 bytecode. No Java installation/default was changed. Installation/build
commands above have not been executed; syntax/source checks alone have passed.

## Decisions and source layout

Minimum Android 7.0 (API 24) keeps declarative Network Security Config available
and avoids a separate Android 6 trust implementation. Compile/target SDK 35,
Java 17 bytecode, Gradle 8.14.9, AGP 8.13.2, Kotlin/Compose compiler 2.4.21,
D8/R8 9.1.57, Compose BOM 2025.04.01, Room 2.7.1 and KSP 2.3.15 are pinned in
source. KSP 2.3.15 requires AGP 8.12 or later. D8/R8 uses the published override
for Kotlin 2.4 support. See [current build evidence](handoff.md#where-the-project-stands).
[KSP requirements](https://github.com/google/ksp#compatibility-and-minimum-requirements)
· [Android Kotlin support](https://developer.android.com/build/kotlin-support)
Initial package/version placeholders are `org.munassiq.app`, code 1, name 0.1.0;
review package/signing identity before the first real distribution.

- `data/SessionVault.kt`: AES-GCM session storage with Android Keystore.
- `data/ApiClient.kt`: HTTPS JSON/multipart/download client, bearer sessions,
  serialized refresh, no redirect forwarding, bounded file handling.
- `data/Cache.kt`, `Repository.kt`: Room response cache scoped by account, bounded
  to 250 recent entries/seven days, mutation invalidation and logout cleanup.
- `ui/AppViewModel.kt`: navigation with each earlier screen's data, API actions, and
  the open form, so rotation neither loses typed text nor stops a submission.
- `ui/EventFacts.kt`: what API rows mean, in the website's words. Keep it in step with
  `backend/dashboard/cards.py`. `ui/AppScreen.kt` holds navigation, notices and dialogs;
  lists, filters, login, follows, event, date and settings screens have their own files.
- `ui/NativeForms.kt`, `FormSession.kt`, `FormsScreen.kt`, `FormFields.kt`: form
  definitions, typed values with their conversion, and the fields themselves.
- `ui/MapScreen.kt`: Compose OpenStreetMap canvas, manual pan/zoom/pick and service
  marker grouping; no WebView, GPS, or location permission.
- `notifications/`: session-bound FCM device sync and receipt-time quiet-hour
  selection, deduplication, expiry and foreground/background service source.
- `res/values/`, `values-en/`: Arabic default and matching English strings.
  Display preferences include theme/language and Gregorian/Hijri formatting.

Backend UI paths above are under `android/app/src/backend`. Django transport,
cache, session storage, and Firebase are under `src/backendLive`. Shared resources
and Compose catalog components are under `src/main`. See [Telegram](telegram.md)
for the other editions. Native moderator/admin tools are not implemented as
dedicated screens: Settings can open the existing browser dashboard. Organizer
tools have native forms. Do not describe this as complete feature/device parity.

## Prepare server configuration without a build

```bash
cp android/deployment.properties.example android/deployment.properties
```

Creates your ignored Android configuration. Preserve an existing file instead of
overwriting it. Edit `server.origin` to your actual HTTPS IP/domain origin, e.g.
the scheme plus host and optional port, without `/api/v1/` or any other path.
Do not put the Django secret, SMTP credentials or a Firebase service-account key
in Android configuration.

For self-signed HTTPS, set `server.certificate` to the **public PEM certificate**
or public issuing-CA certificate, never a private key. Relative certificate paths
are relative to deployment.properties. Leave it empty for a normal public CA.
`maps.tiles` selects the HTTPS tile provider; preserve provider attribution/policy.

```bash
python3 -B operations/scripts/prepare_android.py
```

Reads that configuration and writes ignored text resources under
`android/app/src/deployment/`. It creates the origin/host constants input and
Network Security Config, and copies only the public certificate when configured.
It does not run Gradle, compile code or create an APK. The generated deployment
directory is intentionally absent from Git; recreate it on another computer.

Trust is scoped to the exact server host; other hosts use system CAs. Cleartext
is rejected. Normal certificate validity and hostname verification remain enabled;
an IP-address certificate must contain that IP as an IP Subject Alternative Name.
Do not replace this with a trust-all manager or hostname-verification bypass.

A self-signed certificate does not automatically prove server ownership: verify
the certificate through a trusted channel before distributing it. Trusting your
own issuing CA allows routine server-leaf renewal without an app update; replacing
the trusted root or directly trusted self-signed leaf requires an app trust update
before the server switch. Moving to a real domain/CA means changing the origin,
clearing the custom certificate setting, rerunning preparation and distributing
the rebuilt app. Actual Android 7/IP trust must still be verified on a device.

For FCM, register this Android package in Firebase and place its **Android client**
`google-services.json` in `android/app/src/backendLive/` (ignored). If an older ignored copy exists in
`android/app/`, move it to the new location yourself. This is different from the
private server service-account JSON; never bundle that server key. Without Android
client configuration the Firebase plugin is skipped and device sync exits safely.
Configure the backend separately as described in notifications.md.

## Verification

Run `python3 -B operations/scripts/check_android_source.py` for bilingual
resources, XML, and manifest checks. Use manual workflow 02 for compilation,
JVM tests, lint, or APK previews, and workflow 03 for emulator tests. See
[the handoff](handoff.md) for run results and [the Git guide](git.md) for CI usage.

## Device acceptance and remaining work

Verify every written flow, then finish gaps found by the build/device run:

- Intro on the first launch only; Arabic/English RTL/LTR, Arabic glyphs, phone digits, light/dark,
  Hijri/Gregorian, keyboard behavior, screen-reader labels and rotation/back navigation.
- Reach the real IP HTTPS server; reject wrong host/certificate/HTTP. Test Android
  7 and a recent Android version. Verify Google Play services/FCM availability.
- Browse without login; contacts hidden. Login/signup/current-policy consent,
  email verification/reset/change through existing browser links, password changes,
  bans, refresh races, logout/all, export/deletion and cache cleanup.
- Lists refresh on opening/pull; paginate/archive/search; cached offline banner
  with retry; no private cached data visible after switching accounts/logout.
- Standard country/city search, service hours/open-now/price/currency, map tiles,
  clusters/coincident places, manual selection, external directions/call/share.
- Event times in both zones, multi-day/series, calendar insert, registrations,
  overlap warning, waitlist promotion, cutoff/reconfirmation and short-notice rules.
- Organizer creation/edit/rejected resubmission/template, duplicate warning,
  photo/PDF/credential pick/upload/removal, roster/statistics/CSV/PDF external open,
  cancellation/reschedule, My items and application statuses.
- Notification permission on first reminder/registration without blocking the
  action if refused, token rotation/session binding, data-message receipts,
  duplicates/expiry, quiet hours at receipt, mute/bans/logout and banner targeting.
- HTTPS event deep links currently use a normal browser/app chooser intent filter.
  Verified Android App Links need the eventual signing fingerprint and a served
  `/.well-known/assetlinks.json`; neither is supplied yet. Account email links use
  the existing web confirmation page. Notification taps open the event, listing or
  list that explains them.
- Update check compares public `apk_version_code` to the installed code and offers
  the configured HTTPS APK link. Browser downloads/install instructions are used;
  a debug validation APK was built by the user; release signing and installation remain unverified. Set matching metadata only
  after a real APK exists; do not fabricate an update.
- Verify the native finishing work on a real device. Specialized
  staff tools remain browser-based; follow/profile displays still need acceptance.
- Check the AM/PM default and the **Use 24-hour time** toggle under **Settings →
  Display** in the Django edition and **Settings → Appearance** in Telegram Live
  and Demo. Verify event times, opening hours, and time pickers after switching.

Android milestone remains **in progress** until compilation and acceptance pass.
Production HTTPS, backup/restore, real SMTP/FCM and browser dashboard QA also remain.

Primary references used for source choices:
[AGP compatibility](https://developer.android.com/build/releases/agp-8-11-0-release-notes?hl=en),
[Compose April BOM](https://android-developers.googleblog.com/2025/04/whats-new-in-jetpack-compose-april-25.html),
[Room releases](https://developer.android.com/jetpack/androidx/releases/room),
[Android trust configuration](https://developer.android.com/privacy-and-security/security-config),
[FCM receive behavior](https://firebase.google.com/docs/cloud-messaging/android/receive-messages).

## Implementation history

See the [work log](work-log.md) for the native finishing work, release tooling,
and shared-workstation changes. The [design notes](android-design.md) cover the
shared UI and [the release guide](release.md) covers signing and App Links.
