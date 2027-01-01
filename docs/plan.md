# Current plan

Use the [handoff](handoff.md) for source coverage and confirmed decisions. The
[original Telegram review](history/telegram-review.md) defines the IDs below.

## Launch setup

- Fill in the [deployment examples](deployment.md#configuration-choices) after
  choosing the public IP or domain, SMTP provider, Firebase project, and runtime
  paths. Render the Nginx and systemd files, then install the services and backup
  cron when ready to deploy.
- Complete the operator and effective date in [the bilingual policy drafts](launch-content.md).
  Review proposed Syrian place names with local references and preserve GeoNames
  IDs and attribution. [Location guide](locations.md)
- Configure signing and distribution for the editions being released. Reuse an
  existing signer for updates. Set Django APK metadata after publishing the
  actual APK. Set up verified App Links when there is a domain.
  [Release guide](release.md) · [Hosted signing](git.md#signed-telegram-delivery)

## Telegram pilot decisions

- Keep the trusted pilot and existing GitHub Releases link. The app prepares
  reports for sharing through Android. The reader chooses the recipient.
- The approved map, editor, catalog, rota, service-type filter, and workspace
  transfer changes are recorded in the [work log](work-log.md). Listing detail
  shows the most recent change observed by that device in a verified publication.
- Possible later additions include a full publisher history, price sorting within
  one currency, recurring series, and photos. The pilot continues to use external
  registration links.

## Acceptance and evidence

- Build and run the Android acceptance flows on API 24/35 and physical devices.
  Use the [Django checklist](android.md#device-acceptance-and-remaining-work) and
  [Telegram checklist](telegram.md#pilot-acceptance). The user runs local Gradle.
- Verify Firebase and SMTP on the deployed system, live HTTPS and Android trust,
  scheduled tasks and disposable restore with the current privacy journal.
  [Deployment](deployment.md) · [Notifications](notifications.md)
- Complete the dashboard browser and phone map, upload, sharing, and accessibility
  checks. [Dashboard evidence](dashboard.md#maps-and-verification-limits)
- Qualify each signed release, including a signed update over an existing install
  where applicable. [Release guide](release.md)
