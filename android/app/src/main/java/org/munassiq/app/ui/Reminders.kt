package org.munassiq.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.munassiq.app.R
import java.time.Instant

/** Whether a reminder set [minutes] before [start] can still arrive. Without a start, as in settings, every choice is open. */
internal fun reminderAhead(minutes: Int, start: Instant?, now: Instant): Boolean = start == null || start.minusSeconds(minutes * 60L) > now

/** Offsets in minutes that can still arrive before [start]. The [saved] one always stays visible. */
internal fun openReminders(presets: List<Int>, saved: Int?, start: Instant?, now: Instant): List<Int> =
    (presets.filter { reminderAhead(it, start, now) } + listOfNotNull(saved)).distinct().sorted()

/** Reminder presets in a menu that shows the current choice. */
@Composable
internal fun ReminderPicker(
    caption: String, off: String, presets: List<Int>, saved: Int?, start: Instant?, now: Instant,
    describe: @Composable (Int) -> String, onSelect: (Int?) -> Unit
) {
    val open = openReminders(presets, saved, start, now)
    if (open.isEmpty()) {
        DisabledReason(stringResource(R.string.reminder_too_late))
        return
    }
    val choices = listOf("0" to off) + open.map { it.toString() to describe(it) }
    CatalogDropdown(caption, (saved ?: 0).toString(), choices) { key -> onSelect(key.toInt().takeIf { it != 0 }) }
    // It has arrived already, or the event was moved closer after it was set.
    if (saved != null && !reminderAhead(saved, start, now)) DisabledReason(stringResource(R.string.reminder_passed))
}

/** Whether Android shows what this app posts, on each of the [channels] that exist already. */
internal fun notificationsAllowed(context: Context, channels: List<String> = emptyList()): Boolean {
    val notifications = NotificationManagerCompat.from(context)
    return notifications.areNotificationsEnabled() && channels.none {
        notifications.getNotificationChannelCompat(it)?.importance == NotificationManagerCompat.IMPORTANCE_NONE
    }
}

internal fun notificationSettings(context: Context): Intent = if (Build.VERSION.SDK_INT >= 26) {
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
} else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

/** Says so when Android is blocking what was turned on beside it, and opens the setting that does it. */
@Composable
internal fun BlockedNotifications(channels: List<String> = emptyList(), version: Any? = null) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context, channels)) }
    // The permission dialog and Android's settings both pause this screen, so check again when it returns.
    LifecycleResumeEffect(channels, version) {
        allowed = notificationsAllowed(context, channels)
        onPauseOrDispose { }
    }
    if (!allowed) InlineBanner(stringResource(R.string.notifications_blocked), Tone.Warning,
        actionLabel = stringResource(R.string.notification_settings), onAction = {
            runCatching { context.startActivity(notificationSettings(context)) }
        }, live = true)
}
