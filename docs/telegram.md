# Munassiq Telegram and offline demo

| APK | Package | Build command |
| --- | --- | --- |
| Backend Android | `org.munassiq.app` | `bash operations/scripts/build_android.sh --validation` |
| Telegram Live signed delivery | `org.munassiq.app.telegram` | [Workflow 07](git.md#signed-telegram-delivery) |
| Telegram Live debug preview | `org.munassiq.app.telegram.preview` | `bash operations/scripts/build_android.sh --telegram` |
| Telegram offline demo | `org.munassiq.app.telegram.demo` | `bash operations/scripts/build_android.sh --telegram-demo` |

Telegram editions support Android 7.0 and later. They open in Arabic. Under **الإعدادات → اللغة**, select **English** to switch. Live reaches Telegram and OpenStreetMap over HTTPS and uses Android background work for optional alerts. The demo has no Internet permission and uses fictional data. Its sharing and calendar actions hand off to other apps only when you tap them.

Use Live debug previews with disposable groups. Preview and signed Live have separate installation identities and private workspaces. Distribute signed APKs for real catalogs from [GitHub Releases](https://github.com/Hjjar-AI/Munassiq/releases). In Settings, check the installed version, version code and supported catalog formats before upgrading a shared catalog. [Build workflow](android.md) · [Signing](git.md#signed-telegram-delivery)

## Set up, verify, and share

1. In BotFather, make a dedicated bot. Create a private **supergroup** without a public username or existing pinned message. Give the bot administrator and pin permissions. Leave auto-delete off and restrict ordinary members from posting or pinning. Munassiq readers can join with an invite file without joining the Telegram group.
2. Open **Create catalog**, enter the token and negative numeric supergroup ID, or use **Detect private supergroup** after adding the bot and sending a command mentioning it in the group. Detection reads pending bot updates. Use manual ID entry if a webhook or another client already consumes the updates. Setup checks the group and bot before attempting to publish. If setup is interrupted, use **Verify publication**. **Abandon setup** is available when a commit was never attempted and Telegram confirms there is no pin.
3. While the owner is on duty, open **Settings → Invites and backup**. Choose **Save super-admin backup** and confirm the password. Store the file somewhere you can access if you lose the device and keep its password separately. Choose **Verify backup**, select the saved file, and re-enter its password. A successful check clears the catalog warning and enables owner local deletion. A backup saved in an older build can be verified without making another file.
4. Review the admin rota. Damascus time uses UTC+03. Enter slots in half-hour increments, with `00:00–24:00` for a full day. A dated override replaces that day's weekly schedule. Keep a recurring owner turn and preserve today's active turn when publishing. The owner can prepare changes any time and publish during their turn. Publishing offers removal of expired dated overrides.
5. Export an encrypted `.mnsq` invite for each admin or reader and send its password privately, separately from the file. The recipient can open it in Munassiq or use **Open invite or super-admin backup**. Tap-to-open depends on the sending app and its file type. The in-app picker also accepts older `.json` invites. Use invitations only with trusted people. Each contains the bot token and snapshot key, including reader invitations. Removing an admin removes their app turns. Replacing the shared credentials and reissuing invites is required to remove their underlying access.

A signed release that supports the new format should be installed on all devices before the first format-changing publication. Existing data in schemas 1–3 remains readable by the pilot. Older APKs cannot interpret fields introduced by later formats. Keep one active editing device per admin invitation. Telegram does not offer an atomic compare-and-set for the pinned index, so a second writer can still race a publication.

Use the catalog for professional directory information only. Keep patient and clinical data out. Live stores the catalog encrypted in the private Telegram group. Avoid putting bot tokens, invite passwords, recovery files or other credentials into support requests.

## Browse, edit, and publish

Swipe or tap the **Events** and **Services** tabs. Search and filters appear above the list. Tab counts stay steady while you type and show additions and edits seen during the session. Open **You** for Saved, Reminders, and Settings. Times default to AM/PM. Choose **You → Settings → Appearance → Use 24-hour time** to switch.

Editors can use **You → Settings → Admin tools → Import listings** to preview Excel, Markdown, or CSV entries and save selected entries as drafts. Share the [listing templates and contributor instructions](catalog-import/README.md) with people collecting events and services.

- Readers can browse their last verified copy offline. Refresh from the toolbar, pull to refresh, or return to the app. Rapid repeated refresh attempts are limited. The app shows verified status and explains when its trusted turn clock needs another refresh. Events move to Archive at midnight in Damascus by default. Change the timing, delay, or remembered Archive view in Settings. Search supports normalized Arabic text. **Today** and **This week** include events that overlap the selected period in Damascus time.
- In **Filters**, enter a city to match its name in the listing's Location field. Include the city in Location when creating or importing an in-person listing. In Services, turn on **Open now** to show services whose published hours include the current time. A service needs published hours to appear with this filter on.
- Admins can prepare and save drafts offline or outside a turn. Anything that needs a turn says when the next one starts. Publication requires a fresh verified catalog and a trusted current turn. For a stale draft, review each conflicting listing and choose to keep the published version or your draft. Edits whose published versions stayed the same can be reapplied together. If a publication is interrupted, use **Verify publication** and review the outcome before trying another write. The owner can restore previous listings while retaining current access and scheduling.
- Event details show Damascus time and device-local time when they differ. Service details show availability and the next opening when hours are available. An earlier closing time in the editor means the service closes the next day. In **Location**, use **Directions** or copy the map coordinates, or open the link for an online service. Map previews use OpenStreetMap. Directions tries a maps app, then OpenStreetMap. [Tile policy](https://operations.osmfoundation.org/policies/tiles/)
- Readers, admins, and Super admins can save events under **You → Saved**. Bookmarks and notification choices are local to the device. When you save an event more than an hour before it starts, Munassiq sets a reminder for one hour before the event. Change this default or turn it off under **You → Settings → Notifications**. Each existing reminder keeps its own time. Removing an event from Saved silences its reminder, and Undo restores the previous setting. Tapping a reminder opens the event. Live can check for new events every 1, 6, or 24 hours with optional category filtering. Android may defer those checks. Local event reminders are best-effort, and Add to calendar is available when users want their calendar app to handle timing. On Android 13 and later, Munassiq asks for notification permission when you first save an event that gets a default reminder or when you enable alerts or a reminder yourself.
- Demo starts as **Reader** on first launch and after **Reset demo**. Open **Demo → Your role** to try Demo admin or Super admin. Switching roles keeps the device’s Saved list. The panel also simulates time advance, connection loss, and competing or interrupted publication. **Try setup or an invite** opens demo enrollment. **Reset demo** restores the fictional catalog in the selected language and clears its alerts and reminders.
- In Demo, **You → Settings → Invites and backup** can save and verify an unencrypted Demo backup. The file contains the published fictional catalog and demo clock. To practise recovery, open **Try setup or an invite** and choose that file. This workflow uses the offline catalog and its own file format.

Live schedules event reminders with an idle-capable Android alarm and restores pending reminders after reboot. Delivery remains best-effort. The app checks Telegram before showing a reminder. A removed event or superseded start time suppresses the old reminder. If the check fails, the reminder warns that its saved details may be outdated. Events shown in the foreground Events catalog are counted as seen for later new-event alerts.

When a verified refresh finds that a saved event moved or was removed, **You → Saved** shows an update until you dismiss it. A move shows both schedules. Telegram Live can also post an Android notification when it detects the change. Background delivery depends on an existing catalog check or reminder refresh and Android notification settings.

## Home-screen widgets

Add **Next saved event** or **Upcoming events** from the Android launcher. The saved
widget shows one event and its reminder time when available. The upcoming widget
shows the next two events. Both use the last published catalog saved on the device.
Android schedules updates around 8 a.m. and 6 p.m. in phone time and can deliver them
later. An event that has started stays, marked **Ongoing**, until it ends. Widgets
also redraw after changes in the app and around a shown event’s start or end. Event times use Damascus time. The widgets follow the app’s appearance
settings; with **System** on Android 12 or later, they switch with the phone.
Tap an event card to open that event. Tap **Refresh** at the top left to fetch the latest Telegram catalog
in Live or refresh from the fictional catalog in Demo. A failed manual refresh
keeps the saved widget data and offers **Retry**.

Saving a listing gives a short vibration when Android touch feedback is on.
New notification categories start with vibration enabled. For existing categories,
open **You → Settings → Notifications → Android notification settings**.
Enable **Ring for saved-event reminders** in Notifications for a call-style
alert that plays the ringtone five times. Choose **Mellow ring** (the default), **Classic phone**, or **Soft chime**.
Android’s ring, vibrate, and silent modes still apply. **Send test notification**
previews the current choice.

On Android 12 or later, reminder settings can show **Allow on-time reminders**.
Allowing exact alarms gets reminders to you on time. A battery-friendly alarm is
always scheduled as a backup, and without access it is the only one, so reminders
can arrive late or be skipped if the event has already started.

## Recover or move a catalog

- **Delete local data** removes the device workspace and drafts. Restore reader or admin access with an invite, or restore owner access using the owner backup and its password. Owner backup preserves access to the existing Telegram catalog. Keep a separate catalog export to recover listings if the group or bot becomes unavailable.
- Owners and editors can export the last verified catalog to readable JSON or export listing rows to CSV. These files contain professional data and exclude credentials, recovery secrets, and unpublished drafts. To move, use the JSON file with **Create a replacement catalog** in a new private supergroup and choose new bot credentials. A verified destination replaces the source connection locally. The imported schedule remains a draft until the owner verifies a new backup and publishes the schedule. Give participants fresh invites. To link the replacement to the same catalog, create it while still connected as owner and use a fresh JSON export of that catalog.
- In Live, use **You → Settings → Switch catalog** to join a replacement with an ordinary reader or admin invite. Munassiq verifies the invite and destination before replacing the active workspace. Resolve pending drafts and publications first. Owners also need a verified backup. A verified replacement carries over saved listings that still match by ID and type. Reminders use the destination event times. An unrelated invite starts with a separate Saved list.
- **Repair missing pin** first tries the known verified index. If the index is gone, it can republish the verified local catalog and retain its prior snapshot. An owner may explicitly replace a demonstrably older pin from the same catalog after reviewing the warning. Resolve foreign pins in Telegram. Before cleaning up old uploads manually, pause publication, verify the current index, and retain every file referenced by its current and previous entries. Munassiq keeps older uploads by default.

## Editor and reader tools

- The map picker supports drag, pinch, zoom buttons, and directional buttons.
  Paste coordinates, `geo:`, OpenStreetMap, or a full Google Maps URL with
  coordinates. Copy coordinates from a shortened link before pasting.
- The editor labels dates as Damascus time and keeps a copied event's duration
  when its start moves. It asks for confirmation before saving a new listing
  with a similar name. Catalog search includes category names and phone numbers,
  and Services can be filtered by service type.
- Details show the last listing change this device saw in a verified publication.
  Share starts with the title, date, and location. Add published contacts or event
  links explicitly. **Report incorrect information** (the flag icon) prepares a text report for
  the reader to share with their chosen recipient.
- Admin settings show today's effective rota and later dated overrides. Live
  admins can opt into best-effort turn alerts. Encrypted workspace files and their
  temporary copies are excluded by the app's Android backup and transfer rules.
- Live updates are distributed through the existing GitHub Releases link.
  [Arabic quick-start guide](telegram-quickstart-ar.md)

## Pilot acceptance

1. Run workflow 03 on API 24 and API 35. It runs the offline demo suite and Live fixtures for Keystore-backed recovery, reset, and tile cache reuse without contacting Telegram.
2. Use a disposable bot and private supergroup for a live preview smoke test. Try invalid token and group, missing pin permission, and a pre-existing pin. Check app startup, TLS to Telegram and OpenStreetMap, and owner backup verification with unreadable files, mismatched passwords, and the correct file. Measure password verification time on API 24.
3. Repeat with the signed candidate before real data. Use an owner, a separate admin session, and a reader. Check group discovery, invite file handoff, role changes, half-hour turns, stale and offline drafts, interrupted publication and pinned read-back, owner reset and recovery, restore, missing-pin repair, export, and replacement import. Test a signed in-place update with the same signer and a higher version code.
4. Check both device API levels for Arabic and English, light and dark, rotation and language changes, large text, TalkBack, toast or banner feedback, notification permission and denial, calendar and map handoffs, and local reminder cancellation. Exercise a large catalog and a near-limit encrypted workspace, and confirm space-limit errors preserve the last committed workspace. Record the results against the signed APK and source commit before making the release public.
5. On a physical phone, check a saved-event reminder while idle and after a reboot. Publish a move or removal from a second device before the reminder fires, then repeat with connectivity unavailable to check the cached warning. Open the Events catalog after publishing a new event and confirm that the next background check does not alert for it again. In the signed candidate, leave a rota and a listing edit unfinished, let Android reclaim the background process, and reopen them. Let the publishing clock expire while on draft review or typing an invite password and verify that an in-place refresh preserves the work.
