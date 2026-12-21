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
import org.munassiq.app.withDisplayLanguage
import java.time.Instant

private const val reminderChannel = "telegram-event-reminders"
private const val alertsChannel = "telegram-new-events"
internal const val telegramTestNotificationId = 0x4D4E

internal fun newTelegramEvents(listings: List<Listing>, seen: Set<String>, categories: Set<String>, now: Instant) =
    listings.filter { it.kind == ListingKind.EVENT && it.id !in seen &&
        (it.end ?: it.start)?.isAfter(now) == true && (categories.isEmpty() || it.categoryIds.any(categories::contains)) }

internal fun postTelegramReminder(context: Context, listing: Listing) {
    postTelegramNotification(context, reminderChannel, listing.id.hashCode(), R.string.tg_event_reminder) { listing.title }
}

internal fun postTelegramNewEvents(context: Context, count: Int) {
    if (count > 0) postTelegramNotification(context, alertsChannel, alertsChannel.hashCode(), R.string.tg_new_events) {
        it.resources.getQuantityString(R.plurals.tg_new_listings, count, count)
    }
}

internal fun postTelegramTestNotification(context: Context): Boolean =
    postTelegramNotification(context, reminderChannel, telegramTestNotificationId, R.string.tg_test_notification,
        channelTitle = R.string.tg_event_reminder) { it.getString(R.string.tg_test_notification_body) }

@android.annotation.SuppressLint("MissingPermission")
private fun postTelegramNotification(
    context: Context, channel: String, id: Int, title: Int, channelTitle: Int = title, message: (Context) -> String
): Boolean {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED) return false
    val notifications = NotificationManagerCompat.from(context)
    if (!notifications.areNotificationsEnabled()) return false
    val localized = context.withDisplayLanguage(westernDigits = true)
    val heading = localized.getString(title)
    if (Build.VERSION.SDK_INT >= 26) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(channel, localized.getString(channelTitle), NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
    }
    val open = PendingIntent.getActivity(context, id, Intent(context, TelegramActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(heading).setContentText(message(localized)).setContentIntent(open).setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    return try {
        notifications.notify(id, notification)
        true
    } catch (_: SecurityException) {
        // Android permission may change between checking it and posting.
        false
    }
}
