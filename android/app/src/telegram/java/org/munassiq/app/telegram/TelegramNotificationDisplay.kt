package org.munassiq.app.telegram

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.munassiq.app.R
import org.munassiq.app.ui.catalogEventTime
import org.munassiq.app.withDisplayLanguage
import java.time.Instant

internal const val reminderChannel = "telegram-event-reminders"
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

/** Names the event, and says when and where it is, without opening the app. */
internal fun postTelegramReminder(context: Context, listing: Listing, cached: Boolean = false) {
    postTelegramNotification(context, reminderChannel, R.string.tg_event_reminder, listing.id.hashCode(), listing.id) { words ->
        val time = listing.start?.let { catalogEventTime(words, it, listing.end, catalogZone, dayOnOwnLine = false) }
        val details = listOfNotNull(time, listing.location.takeIf(String::isNotBlank)).joinToString(" · ")
        val warning = words.getString(R.string.tg_reminder_cached).takeIf { cached }
        words.getString(R.string.tg_reminder_title, listing.title) to
            listOfNotNull(details.ifBlank { listing.title }, warning).joinToString("\n")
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
    postTelegramNotification(context, reminderChannel, R.string.tg_event_reminder, telegramTestNotificationId) { words ->
        words.getString(R.string.tg_test_notification) to words.getString(R.string.tg_test_notification_body)
    }

/** [message] returns the title and the text in the app's own language. */
@android.annotation.SuppressLint("MissingPermission")
private fun postTelegramNotification(
    context: Context, channel: String, channelTitle: Int, id: Int, listing: String? = null,
    savedUpdatesProject: String? = null, message: (Context) -> Pair<String, String>
): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED) return false
    val notifications = NotificationManagerCompat.from(context)
    if (!notifications.areNotificationsEnabled()) return false
    val words = context.withDisplayLanguage(westernDigits = true)
    if (Build.VERSION.SDK_INT >= 26) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(channel, words.getString(channelTitle), NotificationManager.IMPORTANCE_DEFAULT).apply {
                enableVibration(true)
            })
        if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    }
    val open = Intent(context, TelegramActivity::class.java).putExtra(telegramListingExtra, listing)
        .putExtra(telegramSavedUpdatesExtra, savedUpdatesProject)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val (title, text) = message(words)
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification).setColor(0xFF216B56.toInt())
        .setDefaults(android.app.Notification.DEFAULT_VIBRATE)
        .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    return try {
        notifications.notify(id, notification)
        true
    } catch (_: SecurityException) {
        // Android permission may change between checking it and posting.
        false
    }
}
