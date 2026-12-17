# Munassiq Telegram and offline demo

| APK | Package | Builds with |
| --- | --- | --- |
| Backend Android | `org.munassiq.app` | `bash operations/scripts/build_android.sh --validation` |
| منسق | `org.munassiq.app.telegram` | `bash operations/scripts/build_android.sh --telegram` |
| منسق (تجريبي) | `org.munassiq.app.telegram.demo` | `bash operations/scripts/build_android.sh --telegram-demo` |

Both Telegram APKs are designed to run on Android 7.0 and later without Google
Play services or Google sign-in. The live edition uses Android HTTPS to reach
Telegram. The demo has no Internet permission and uses fictional data. Firebase
configuration belongs to the backend edition. Both Telegram editions open in Arabic
by default. Choose **English** under **الإعدادات → اللغة** to switch the interface.
The launcher names stay in Arabic. [Android builds](android.md) ·
[Manual CI and signing](git.md)

The editions share the catalog theme, search, listing cards, title cards, basic
form fields, and Arabic/English resources. `android/app/src/telegram` owns the
Telegram workflows and catalog model. `src/telegramLive` and `src/telegramDemo`
provide transport and storage adapters. A later backend demo can use the
`backend` UI with a simulated adapter.

## Set up the live catalog

1. Create a dedicated private Telegram group and a bot via BotFather. Add the bot
   as a group administrator with pin permission. Leave existing group pins empty.
2. Open **Create catalog** in Munassiq and enter the bot token and numeric group ID.
   The device becomes the super admin and publishes the initial empty catalog.
3. In **Settings → Admin rota**, add admins and assign turns. The initial rota
   reserves every day for the super admin. Change upcoming turns first so the
   current turn can finish. Publish the rota.
4. Export individual reader or admin invites after the rota is confirmed. Send
   the protected invite and its password privately. Every invite, including a
   reader invite, carries the bot token and snapshot key. Anyone who holds one can
   change the catalog directly through Telegram and bypass the rota, because turns
   and roles are enforced by the app and not by Telegram. Distribute invites only
   among trusted participants.
5. During the super admin's turn, use **Settings → Save super-admin backup**.
   Enter a password and keep the exported file and password somewhere you can
   access after losing the device. It preserves access to the existing catalog.
   Update all Telegram installations before saving the first backup. It publishes
   a new snapshot schema with a verifier for the recovery credential.

A recurring rota uses Damascus time, fixed at UTC+03 so older Android timezone
data cannot apply a different offset. Each day's dated override replaces that
weekday's schedule. A slot of 0 to 24 covers a full day. The super admin keeps a
recurring turn and uses it to update access and schedule future slots.
[IANA Damascus timezone update](https://lists.iana.org/hyperkitty/list/tz-announce%40iana.org/2022/10/)

## Browse, edit, and publish

- Readers browse the last verified snapshot offline. Refresh is manual or when
  returning to the live app. The catalog shows publication and refresh times.
- Admins edit and save local drafts during their turn. Editing, exporting an
  invite, and restoring first confirm the current version with Telegram, so they
  need a connection. When the pinned snapshot ID and Telegram file reference
  match the verified local copy, the app reuses it. Publishing reviews those
  edits against the current pinned version. The live app uses Telegram's HTTPS
  response time to check the turn and briefly closes publishing before handoff.
- A changed Telegram version leaves the draft available for review. Review the
  current and local content before explicitly applying the draft to the current
  version. The app preserves a publication attempt until a read-back establishes
  which snapshot is current. The super admin can re-publish the previous catalog
  while retaining the current admin list and rota.
- The app verifies the pinned index and encrypted snapshots. A second writer can
  still race a Telegram edit. Keep one active device per admin invitation and
  avoid changing the pin through Telegram during normal publication.
- Each publication uploads a new encrypted file to the group. Older uploads
  stay in the group. If cleaning up manually, pause publishing, verify the latest
  pin, and keep both files it references. Telegram limits bot deletion to
  messages sent less than 48 hours ago.
- If the data saved on a device cannot be opened, for example after the Android
  Keystore key is lost, **Settings → Delete local data** removes that device's
  drafts and catalog link. The app confirms the workspace files are gone before
  removing the Keystore key. A connected super admin must save an owner backup
  before using this action. Use **Open invite or super-admin backup** to reconnect.
  Readers and admins use an invite. The super admin needs the backup file and
  its password. A lost owner workspace with no backup has no in-app owner recovery.

The demo opens with sample events, services, and two editing turns. **Demo
controls** switches roles, advances time, simulates connection loss, inserts a
competing publication, or interrupts the next write after it reaches the fake pin.
Verify an interrupted publication, review a stale draft, or restore the previous
catalog through the same screens as the live edition. **Try setup or an invite**
opens demo enrollment, and **Reset demo** restores the sample catalog in the
selected language. Switching languages preserves the current catalog and drafts.

## Listing maps

Admins can enter both optional pin coordinates in decimal degrees, keeping the
human-readable location in its own field. Telegram Live fetches the visible
OpenStreetMap tiles when a reader opens the listing detail. The **Open in
OpenStreetMap** button sits below the preview and remains available during loading
or if the preview fails. Tile files are cached on the device using the server
headers. On the offline demo, a sample map appears instead, with a button to copy
its link. **Reset demo** adds sample pins to an existing demo installation.
[OpenStreetMap tile policy](https://operations.osmfoundation.org/policies/tiles/)

Existing text-only catalogs remain readable. Update all Telegram installations
before publishing map pins. Pinned listings use a newer snapshot schema so older
writers cannot discard the coordinates during publication.

## Verification to run

Build and install all three APKs alongside one another. On a de-Googled phone,
browse, search, and open details in both Telegram editions. With airplane mode
enabled, edit and publish a demo listing, switch to a reader, refresh, and restore.
Relaunch and verify the demo retains changes, then reset it. Use a disposable
Telegram group and two admin devices plus a reader for a real handoff, overlapping
drafts, an expiring turn, uncertain publication recovery, and offline browsing.
Also run the live APK on an API 24 emulator or device to exercise Keystore storage,
TLS to Telegram and OpenStreetMap, and **Delete local data**. In the disposable
group, save a super-admin backup, delete local data, and recover the same role
with the backup. Verify that invites still recover their original roles and that
the current and previous snapshots both remain reachable after publication.
