package org.munassiq.app.telegram

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import org.munassiq.app.R
import org.munassiq.app.ui.*

/** Before Android 12 no access is needed; after that the person grants it in Android settings. */
internal fun canUseExactAlarms(context: Context) =
    Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/** Reminders for saved events, and checks for new ones. */
@Composable
internal fun NotificationSettings(scope: SettingsScope, snapshot: Snapshot) {
    val context = LocalContext.current
    val prefs = scope.preferences
    val hours = remember(snapshot.project, scope.version) { prefs.alertHours(snapshot.project) }
    val categories = remember(snapshot.project, scope.version) { prefs.alertCategories(snapshot.project) }
    val ringing = remember(scope.version) { prefs.reminderRinging }
    val ringtone = remember(scope.version) { prefs.reminderRingtone }
    val favoriteReminder = remember(snapshot.project, scope.version) { prefs.favoriteReminder(snapshot.project) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { scope.onPreference() }
    // Coming back from Android settings reschedules reminders and redraws this screen.
    val exactAccess = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { scope.onPreference() }
    val exact = remember(scope.version) { canUseExactAlarms(context) }
    var testResult by rememberSaveable { mutableStateOf<Int?>(null) }
    fun sendTest() {
        testResult = if (postTelegramTestNotification(context)) R.string.tg_test_notification_sent
            else R.string.tg_test_notification_blocked
    }
    val testPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendTest() else testResult = R.string.tg_test_notification_blocked
    }
    // Reminders and new events can be turned off one by one in Android, so only what is in use here counts.
    val actor = scope.workspace.connection?.actor.takeIf { !scope.view.demo && (scope.owner || scope.editor) }
    val turns = actor != null && prefs.turnAlerts(snapshot.project, actor)
    val channels = reminderNotificationChannels(prefs).takeIf { favoriteReminder != null || ringing }.orEmpty() +
        listOfNotNull(alertsChannel.takeIf { hours > 0 }, turnAlertsChannel.takeIf { turns })
    if (channels.isNotEmpty()) BlockedNotifications(channels, scope.version)
    GroupCard(title = stringResource(R.string.tg_reminders_section)) {
        GroupCardBody {
            Text(stringResource(R.string.tg_favorite_reminder_hint), style = MaterialTheme.typography.bodySmall)
            TelegramReminderChoice(stringResource(R.string.tg_favorite_reminder), favoriteReminder) { minutes ->
                prefs.setFavoriteReminder(snapshot.project, minutes)
                scope.onPreference()
                if (minutes != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (Build.VERSION.SDK_INT >= 31 && !scope.view.demo && !exact) {
            GroupCardBody { Text(stringResource(R.string.tg_exact_alarms_hint), style = MaterialTheme.typography.bodySmall) }
            ActionRow(Glyph.BELL, stringResource(R.string.tg_exact_alarms)) {
                // Some phones lack this screen; reminders then keep using the backup alarm.
                runCatching {
                    exactAccess.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")))
                }
            }
        }
        ToggleRow(stringResource(R.string.tg_reminder_ringing), ringing, subtitle = stringResource(R.string.tg_reminder_ringing_hint)) {
            prefs.reminderRinging = it
            testResult = null
            scope.onPreference()
            if (it && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ringing) GroupCardBody {
            TelegramChoice(stringResource(R.string.tg_reminder_ringtone),
                ReminderRingtone.entries.map { it.name to stringResource(it.label) }, ringtone.name) {
                prefs.reminderRingtone = ReminderRingtone.valueOf(it)
                testResult = null
                scope.onPreference()
            }
        }
    }
    GroupCard(title = stringResource(R.string.tg_new_events)) {
        GroupCardBody {
            Text(stringResource(if (scope.view.demo) R.string.tg_demo_notifications_hint else R.string.tg_background_alert_hint))
            TelegramChoice(stringResource(R.string.tg_alert_frequency), listOf("0" to stringResource(R.string.tg_disabled)) +
                listOf(1, 6, 24).map {
                    it.toString() to when (it) {
                        1 -> stringResource(R.string.tg_every_hour)
                        24 -> stringResource(R.string.tg_every_day)
                        else -> pluralStringResource(R.plurals.tg_alert_hours, it, it)
                    }
                }, hours.toString()) { key ->
                val value = key.toInt()
                prefs.setAlerts(snapshot.project, value, categories)
                scope.onPreference()
                if (value != 0 && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (hours > 0) {
                Text(stringResource(R.string.tg_alert_categories))
                MultiChoiceChips(snapshot.categories.map { it.id to it.name }, categories) { id, enabled ->
                    prefs.setAlerts(snapshot.project, hours, if (enabled) categories + id else categories - id)
                    scope.onPreference()
                }
            }
        }
    }
    if (actor != null) GroupCard(title = stringResource(R.string.tg_turn_alerts)) {
        ToggleRow(stringResource(R.string.tg_turn_alerts), turns,
            subtitle = stringResource(R.string.tg_turn_alerts_hint)) { enabled ->
            prefs.setTurnAlerts(snapshot.project, actor, enabled)
            scope.onPreference()
            if (enabled && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    GroupCard {
        GroupCardBody {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED) {
                    testPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else sendTest()
            }) { Text(stringResource(R.string.tg_send_test_notification)) }
            testResult?.let {
                InlineBanner(stringResource(it), if (it == R.string.tg_test_notification_sent) Tone.Success else Tone.Warning,
                    live = true)
            }
        }
        ActionRow(Glyph.BELL, stringResource(R.string.tg_device_notification_settings)) { scope.launch(notificationSettings(context)) }
    }
}
