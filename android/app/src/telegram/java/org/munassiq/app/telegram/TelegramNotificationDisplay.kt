package org.munassiq.app.telegram

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.munassiq.app.R
import org.munassiq.app.ui.catalogEventTime
import org.munassiq.app.withDisplayLanguage
import java.time.Instant

internal const val reminderChannel = "telegram-event-reminders"
private const val dismissReminderExtra = "org.munassiq.app.telegram.DISMISS_REMINDER"
private val reminderRingVibration = longArrayOf(0, 240, 170, 240)
internal const val turnAlertsChannel = "telegram-admin-turns"
internal const val alertsChannel = "telegram-new-events"
internal const val savedUpdatesChannel = "telegram-saved-event-updates"
internal const val telegramSavedUpdatesNotificationId = 0x4D4F
internal const val telegramTestNotificationId = 0x4D4E
/** The listing a notification is about, so that opening it leads there. */
internal const val telegramListingExtra = "org.munassiq.app.telegram.LISTING"
internal const val telegramSavedUpdatesExtra = "org.munassiq.app.telegram.SAVED_UPDATES"

internal fun newTelegramEvents(listings: List<Listing>, seen: Set<String>, categories: Set<String>, now: Instant) =
    listings.filter { it.kind == ListingKind.EVENT && it.id !in seen &&
        (it.end ?: it.start)?.isAfter(now) == true && (categories.isEmpty() || it.categoryIds.any(categories::contains)) }

internal fun telegramReminderListing(
    workspace: Workspace, project: String, id: String, start: String, offset: Int, selectedOffset: Int?, now: Instant
): Listing? {
    if (workspace.connection?.project != project || id !in workspace.bookmarks || selectedOffset != offset) return null
    return workspace.published?.listings?.firstOrNull {
        val begins = it.start
        it.id == id && it.kind == ListingKind.EVENT && begins != null && begins.toString() == start &&
            begins > now && begins.minusSeconds(offset * 60L) <= now
    }
}

internal enum class ReminderRingtone(val channel: String, @get:StringRes val label: Int, @get:RawRes val sound: Int) {
    MELLOW("telegram-event-reminder-mellow", R.string.tg_ringtone_mellow, R.raw.telegram_reminder_mellow),
    CLASSIC("telegram-event-reminder-ring", R.string.tg_ringtone_classic, R.raw.telegram_reminder_ring),
    CHIME("telegram-event-reminder-chime", R.string.tg_ringtone_chime, R.raw.telegram_reminder_chime)
}

internal fun reminderNotificationChannels(preferences: TelegramPreferences): List<String> =
    if (preferences.reminderRinging) listOf(reminderChannel, preferences.reminderRingtone.channel) else listOf(reminderChannel)

private fun reminderSound(context: Context, ringtone: ReminderRingtone): Uri = Uri.Builder()
    .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
    .authority(context.packageName)
    .appendPath("raw")
    .appendPath(context.resources.getResourceEntryName(ringtone.sound))
    .build()

/** Names the event, and says when and where it is, without opening the app. */
internal fun postTelegramReminder(context: Context, listing: Listing, cached: Boolean = false) {
    postReminderNotification(context, listing.id.hashCode(), listing.id) { words, ringing ->
        val time = listing.start?.let { catalogEventTime(words, it, listing.end, catalogZone, dayOnOwnLine = false) }
        val details = listOfNotNull(time, listing.location.takeIf(String::isNotBlank)).joinToString(" · ")
        val warning = words.getString(R.string.tg_reminder_cached).takeIf { cached }
        words.getString(if (ringing) R.string.tg_reminder_call_title else R.string.tg_reminder_title, listing.title) to
            listOfNotNull(details.ifBlank { listing.title }, warning).joinToString("\n")
    }
}

internal fun postTelegramTurnAlert(context: Context, turn: Turn) {
    postTelegramNotification(context, turnAlertsChannel, R.string.tg_turn_alerts, turnAlertsChannel.hashCode()) { words ->
        val time = catalogEventTime(words, turn.from, turn.until, catalogZone, dayOnOwnLine = false)
        words.getString(R.string.tg_turn_alert_title) to words.getString(R.string.tg_turn_alert_body, time)
    }
}

internal fun postTelegramNewEvents(context: Context, count: Int) {
    if (count > 0) postTelegramNotification(context, alertsChannel, R.string.tg_new_events, alertsChannel.hashCode()) { words ->
        words.getString(R.string.tg_new_events) to words.resources.getQuantityString(R.plurals.tg_new_listings, count, count)
    }
}

internal fun postTelegramSavedUpdates(context: Context, project: String, updates: List<SavedEventUpdate>): Boolean =
    postTelegramNotification(context, savedUpdatesChannel, R.string.tg_saved_updates_title,
        telegramSavedUpdatesNotificationId, savedUpdatesProject = project) { words ->
        val update = updates.singleOrNull()
        if (update == null) {
            words.getString(R.string.tg_saved_updates_title) to words.getString(R.string.tg_saved_updates_hint)
        } else {
            val newTime = update.newStart?.let { catalogEventTime(words, it, update.newEnd, catalogZone, dayOnOwnLine = false) }
            val title = words.getString(if (update.removed) R.string.tg_saved_event_removed else R.string.tg_saved_event_moved)
            title to listOfNotNull(update.title, newTime?.let { words.getString(R.string.tg_saved_event_new_time, it) })
                .joinToString("\n")
        }
    }

internal fun postTelegramTestNotification(context: Context): Boolean =
    postReminderNotification(context, telegramTestNotificationId) { words, ringing ->
        val title = words.getString(R.string.tg_test_notification)
        (if (ringing) words.getString(R.string.tg_reminder_call_title, title) else title) to
            words.getString(R.string.tg_test_notification_body)
    }

private fun postReminderNotification(context: Context, id: Int, listing: String? = null,
                                     message: (Context, Boolean) -> Pair<String, String>): Boolean {
    val preferences = TelegramPreferences(context)
    val ringtone = preferences.reminderRingtone.takeIf { preferences.reminderRinging }
    return postTelegramNotification(context, ringtone?.channel ?: reminderChannel, R.string.tg_event_reminder,
        id, listing, ringtone = ringtone) { words -> message(words, ringtone != null) }
}

/** The alert's dismiss action only clears this notification. */
class TelegramReminderDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.hasExtra(dismissReminderExtra)) {
            NotificationManagerCompat.from(context).cancel(intent.getIntExtra(dismissReminderExtra, 0))
        }
    }
}

/** [message] returns the title and the text in the app's own language. */
@android.annotation.SuppressLint("MissingPermission")
private fun postTelegramNotification(
    context: Context, channel: String, channelTitle: Int, id: Int, listing: String? = null,
    savedUpdatesProject: String? = null, ringtone: ReminderRingtone? = null, message: (Context) -> Pair<String, String>
): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED) return false
    val notifications = NotificationManagerCompat.from(context)
    if (!notifications.areNotificationsEnabled()) return false
    val words = context.withDisplayLanguage(westernDigits = true)
    val ringing = ringtone != null
    val sound = ringtone?.let { reminderSound(context, it) }
    if (Build.VERSION.SDK_INT >= 26) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (ringing && manager.getNotificationChannel(reminderChannel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val importance = if (ringing) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
        val category = if (ringtone == null) words.getString(channelTitle)
            else words.getString(R.string.tg_ringtone_channel, words.getString(ringtone.label))
        manager.createNotificationChannel(NotificationChannel(channel, category, importance).apply {
            if (sound == null) {
                enableVibration(true)
            } else {
                vibrationPattern = reminderRingVibration
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            }
        })
        if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    }
    val open = Intent(context, TelegramActivity::class.java).putExtra(telegramListingExtra, listing)
        .putExtra(telegramSavedUpdatesExtra, savedUpdatesProject)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val (title, text) = message(words)
    val openPending = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification).setColor(0xFF216B56.toInt())
        .setDefaults(if (ringing) 0 else android.app.Notification.DEFAULT_VIBRATE)
        .setContentTitle(title)
        .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(openPending).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    if (ringing) {
        val mode = context.getSystemService(AudioManager::class.java)?.ringerMode
        if (mode == AudioManager.RINGER_MODE_SILENT) {
            notification.setSilent(true)
        } else if (Build.VERSION.SDK_INT < 26) {
            notification.setVibrate(reminderRingVibration)
            if (mode == AudioManager.RINGER_MODE_NORMAL) notification.setSound(sound)
        }
        val dismiss = Intent(context, TelegramReminderDismissReceiver::class.java).putExtra(dismissReminderExtra, id)
        notification.setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, words.getString(if (listing != null) R.string.tg_open_reminder_event else R.string.open_details), openPending)
            .addAction(0, words.getString(R.string.tg_dismiss_reminder),
                PendingIntent.getBroadcast(context, id, dismiss, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
    return try {
        notifications.notify(id, notification.build())
        true
    } catch (_: SecurityException) {
        // Android permission may change between checking it and posting.
        false
    }
}
