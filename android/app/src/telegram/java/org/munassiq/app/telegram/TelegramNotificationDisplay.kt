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

@android.annotation.SuppressLint("MissingPermission")
private fun postTelegramNotification(
    context: Context, channel: String, id: Int, title: Int, message: (Context) -> String
) {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED) return
    val notifications = NotificationManagerCompat.from(context)
    if (!notifications.areNotificationsEnabled()) return
    val localized = context.withDisplayLanguage(westernDigits = true)
    val heading = localized.getString(title)
    if (Build.VERSION.SDK_INT >= 26) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, heading, NotificationManager.IMPORTANCE_DEFAULT))
    }
    val open = PendingIntent.getActivity(context, id, Intent(context, TelegramActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(heading).setContentText(message(localized)).setContentIntent(open).setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    try {
        notifications.notify(id, notification)
    } catch (_: SecurityException) {
        // Android permission may change between checking it and posting.
    }
}
