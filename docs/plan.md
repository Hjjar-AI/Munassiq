# Remaining work

Read [the detailed handoff](handoff.md) for the feature-by-feature remaining
checklist, source map, unresolved decisions, Git handling and verification limits.
The consolidated target requirements are in [the updated prompt](../original.propmpt.md).

- Verify the Android clock and catalog changes on API 24 and 35 via workflow 03
  and on a physical phone. Check both languages and themes, large text, TalkBack,
  registration, and catalog state after Back. Follow the [Android acceptance
  checklist](android.md#device-acceptance-and-remaining-work) for the other native
  flows. The user runs local Gradle builds.
- Run the disposable Live smoke test and signed-candidate checks before using
  real catalogs. Measure APK size before trying R8 or resource shrinking.
  [Telegram pilot acceptance](telegram.md#pilot-acceptance)
- Verify real Firebase delivery, invalid tokens, quiet-hour channels, and
  foreground and background behavior.
- Finish dashboard browser checks for map tiles, city search, failed uploads,
  sharing, and accessibility on physical phones. [Dashboard evidence](dashboard.md)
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
- Verify managed output paths, IDE cache and JDK selection, wrappers, and export
  behavior during authorized shared-workstation builds. Follow [AGENTS.md](../AGENTS.md)
  for build permissions and shared tooling.
