package org.munassiq.app.telegram

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executor

private const val workTag = "telegram-catalog"
private const val alertsWork = "telegram-catalog-alerts"
private const val reminderAction = "org.munassiq.telegram.DELIVER_REMINDER"
private const val exactReminderRequest = 1

private fun workerState(context: Context) = context.getSharedPreferences("telegram-work", Context.MODE_PRIVATE)

internal fun cancelTelegramNotifications(context: Context) {
    val persisted = workerState(context)
    persisted.getStringSet("reminder-ids", emptySet()).orEmpty().forEach { cancelReminderAlarm(context, it) }
    WorkManager.getInstance(context).cancelAllWorkByTag(workTag)
    context.getSystemService(NotificationManager::class.java).cancelAll()
    persisted.edit().clear().apply()
    TelegramPreferences(context).clearCatalogPreferences()
}

internal fun syncTelegramNotifications(
    context: Context, workspace: Workspace, restoreOverdue: Boolean = false, now: Instant = Instant.now()
) {
    val snapshot = workspace.published ?: return
    val project = workspace.connection?.project ?: return
    val settings = TelegramPreferences(context)
    workspace.reminderSourceProject?.let { source ->
        val events = snapshot.listings.filter { it.kind == ListingKind.EVENT && it.id in workspace.bookmarks }
        settings.importReplacementReminders(source, project, events.map(Listing::id).toSet())
    }
    val persisted = workerState(context)
    val work = WorkManager.getInstance(context)
    val previousProject = persisted.getString("project", null)
    if (previousProject != project) {
        persisted.getStringSet("reminder-ids", emptySet()).orEmpty().forEach { cancelReminderAlarm(context, it) }
        work.cancelAllWorkByTag(workTag)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        persisted.edit().clear().putString("project", project).apply()
    }
    syncSavedEventUpdateNotifications(context, project, workspace.savedEventUpdates.values)
    syncTurnAlert(context, workspace, now)

    val hours = settings.alertHours(project)
    val categories = settings.alertCategories(project)
    val currentConfig = "$hours:${categories.sorted().joinToString(",")}"
    if (persisted.getString("alert-config", null) != currentConfig) {
        persisted.edit().putString("alert-config", currentConfig)
            .putStringSet("seen-events", snapshot.listings.filter { it.kind == ListingKind.EVENT }.map(Listing::id).toSet()).apply()
        if (hours == 0) {
            work.cancelUniqueWork(alertsWork)
        } else {
            val request = PeriodicWorkRequestBuilder<TelegramWorker>(hours.toLong(), TimeUnit.HOURS)
                .setInputData(workDataOf("project" to project))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(hours.toLong(), TimeUnit.HOURS).addTag(workTag).build()
            work.enqueueUniquePeriodicWork(alertsWork, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
        }
    }

    val desired = settings.reminders(project)
    val previous = persisted.getStringSet("reminder-ids", emptySet()).orEmpty().toSet()
    val active = mutableSetOf<String>()
    val changes = persisted.edit()
    val alarms = context.getSystemService(AlarmManager::class.java)
    val exact = canUseExactAlarms(context)
    for (listing in snapshot.listings) {
        val offset = desired[listing.id] ?: continue
        val start = listing.start ?: continue
        if (listing.kind != ListingKind.EVENT || listing.id !in workspace.bookmarks || start <= now) continue
        val at = start.minusSeconds(offset * 60L)
        val id = listing.id
        val fingerprint = "$project:$id:$at:$start"
        active += id
        // An on-time alarm on top of the battery-friendly one below, which stays as the backup.
        // Delivery is recorded, so whichever arrives second does nothing.
        if (exact && at > now) runCatching {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(),
                reminderAlarm(context, id, exactReminderRequest, project, start, offset))
        }
        val unchanged = persisted.getString("reminder:$id", null) == fingerprint
        val delivered = persisted.getString("delivered:$id", null) == "$project:$start:$offset"
        val restoreMissed = restoreOverdue && unchanged && !delivered
        if (unchanged && (pendingReminderAlarm(context, id) != null || at <= now && !restoreMissed)) continue
        work.cancelUniqueWork("telegram-reminder:$id") // Retire delayed work from previous APKs.
        if (at <= now && !restoreMissed) {
            cancelReminderAlarm(context, id)
            changes.remove("reminder:$id")
            continue
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(now, at).toEpochMilli(),
            reminderAlarm(context, id, 0, project, start, offset))
        changes.putString("reminder:$id", fingerprint)
    }
    for (id in previous - active) {
        cancelReminderAlarm(context, id)
        work.cancelUniqueWork("telegram-reminder:$id")
        changes.remove("reminder:$id")
        changes.remove("delivered:$id")
    }
    changes.putStringSet("reminder-ids", active).apply()
}

private fun syncSavedEventUpdateNotifications(context: Context, project: String, updates: Collection<SavedEventUpdate>) {
    val persisted = workerState(context)
    val notified = persisted.getStringSet("saved-updates-notified", emptySet()).orEmpty()
    if (updates.isEmpty()) {
        if (notified.isNotEmpty()) {
            context.getSystemService(NotificationManager::class.java).cancel(telegramSavedUpdatesNotificationId)
            persisted.edit().remove("saved-updates-notified").apply()
        }
        return
    }
    fun key(update: SavedEventUpdate) = "${update.revision.length}:${update.revision}${update.listingId}"
    val keys = updates.map(::key).toSet()
    val pending = updates.filter { key(it) !in notified }
    val manager = context.getSystemService(NotificationManager::class.java)
    if (pending.isEmpty()) {
        if (keys != notified) {
            manager.cancel(telegramSavedUpdatesNotificationId)
            persisted.edit().putStringSet("saved-updates-notified", keys).apply()
        }
        return
    }
    pending.forEach { manager.cancel(it.listingId.hashCode()) }
    if (postTelegramSavedUpdates(context, project, pending)) {
        persisted.edit().putStringSet("saved-updates-notified", keys).apply()
    }
}

private fun syncTurnAlert(context: Context, workspace: Workspace, now: Instant, finishing: Boolean = false) {
    val connection = workspace.connection ?: return
    val snapshot = workspace.published ?: return
    val actor = connection.actor
    val persisted = workerState(context)
    val work = WorkManager.getInstance(context)
    val current = persisted.getString("turn-work", null)
    fun key(turn: Turn) = "telegram-turn:${connection.project}:${turn.editor}:${turn.from}:${turn.until}"
    val next = actor?.takeIf { TelegramPreferences(context).turnAlerts(connection.project, it) }?.let {
        val active = snapshot.rota.active(now)
        active?.takeIf { turn -> !finishing && turn.editor == it && key(turn) == current }
            ?: snapshot.rota.next(now, it)
    }
    val name = next?.let(::key)
    if (current != name) {
        if (!finishing) current?.let(work::cancelUniqueWork)
        persisted.edit().putString("turn-work", name).apply()
    }
    if (next != null && name != null) {
        val delayMillis = (next.from.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<TelegramWorker>().addTag(workTag)
            .setInputData(workDataOf("project" to connection.project, "turn-actor" to actor, "turn-start" to next.from.toString()))
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
    }
}

private fun reminderIntent(context: Context, id: String) = Intent(context, TelegramReminderReceiver::class.java)
    .setAction(reminderAction).setData(Uri.Builder().scheme("munassiq-reminder").appendPath(id).build())

private fun reminderAlarm(
    context: Context, id: String, request: Int, project: String, start: Instant, offset: Int
): PendingIntent {
    val intent = reminderIntent(context, id).putExtra("project", project)
        .putExtra("start", start.toString()).putExtra("offset", offset)
    return requireNotNull(PendingIntent.getBroadcast(context, request, intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_UPDATE_CURRENT))
}

internal fun pendingReminderAlarm(context: Context, id: String, request: Int = 0): PendingIntent? =
    PendingIntent.getBroadcast(context, request, reminderIntent(context, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_NO_CREATE)

private fun cancelReminderAlarm(context: Context, id: String) {
    for (request in listOf(0, exactReminderRequest)) pendingReminderAlarm(context, id, request)?.let {
        context.getSystemService(AlarmManager::class.java).cancel(it)
        it.cancel()
    }
}

internal fun markTelegramEventsShown(context: Context, shown: Snapshot, current: Snapshot) {
    if (shown.project != current.project) return
    val persisted = workerState(context)
    if (persisted.getString("project", null) != current.project) return
    val visible = shown.listings.filter { it.kind == ListingKind.EVENT }.map(Listing::id)
    val available = current.listings.filter { it.kind == ListingKind.EVENT }.map(Listing::id).toSet()
    val seen = persisted.getStringSet("seen-events", emptySet()).orEmpty()
    val updated = (seen + visible).intersect(available)
    if (updated != seen) persisted.edit().putStringSet("seen-events", updated).apply()
}

class TelegramReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = WorkManager.getInstance(context)
        val request = OneTimeWorkRequestBuilder<TelegramWorker>().addTag(workTag)
        val operation = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ->
                manager.enqueueUniqueWork("telegram-restore-alarms", ExistingWorkPolicy.KEEP,
                    request.setInputData(workDataOf("restore" to true)).build())
            reminderAction -> {
                val project = intent.getStringExtra("project") ?: return
                val id = intent.data?.lastPathSegment ?: return
                val start = intent.getStringExtra("start") ?: return
                val offset = intent.getIntExtra("offset", 0)
                request.setInputData(workDataOf("project" to project, "listing" to id, "start" to start, "offset" to offset))
                if (Build.VERSION.SDK_INT >= 31) request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                manager.enqueueUniqueWork("telegram-delivery:$project:$id:$start:$offset", ExistingWorkPolicy.KEEP, request.build())
            }
            else -> return
        }
        val pending = goAsync()
        operation.result.addListener({ pending.finish() }, Executor { it.run() })
    }
}

class TelegramWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        telegramOperationLock.withLock {
            val context = applicationContext
            val mode = try {
                createTelegramMode(applicationContext)
            } catch (_: Exception) {
                return@withLock Result.success()
            }
            if (inputData.getBoolean("restore", false)) {
                syncTelegramNotifications(context, mode.session.state, restoreOverdue = true)
                return@withLock Result.success()
            }
            val project = inputData.getString("project") ?: return@withLock Result.success()
            if (mode.session.state.connection?.project != project) return@withLock Result.success()
            val preference = TelegramPreferences(context)
            val actor = inputData.getString("turn-actor")
            if (actor != null) {
                val scheduled = inputData.getString("turn-start")
                if (mode.session.state.connection?.actor != actor || !preference.turnAlerts(project, actor))
                    return@withLock Result.success()
                try {
                    mode.session.refresh()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A cached schedule can still be used while this turn is current.
                }
                val now = Instant.now()
                val workspace = mode.session.state
                val active = workspace.published?.rota?.active(now)
                if (active != null && active.editor == actor && active.from.toString() == scheduled &&
                    preference.turnAlerts(project, actor)) postTelegramTurnAlert(context, active)
                syncTurnAlert(context, workspace, now, finishing = true)
                return@withLock Result.success()
            }
            val id = inputData.getString("listing")
            if (id != null) {
                val start = inputData.getString("start") ?: return@withLock Result.success()
                val offset = inputData.getInt("offset", 0)
                deliverTelegramReminder(context, mode, project, id, start, offset)
                return@withLock Result.success()
            }
            if (preference.alertHours(project) == 0) return@withLock Result.success()
            try {
                mode.session.refresh()
            } catch (failure: CatalogFailure) {
                return@withLock if (failure.problem in setOf(Problem.RATE_LIMIT, Problem.CONNECTION)) Result.retry()
                    else Result.success()
            }
            val events = mode.session.state.published?.listings.orEmpty().filter { it.kind == ListingKind.EVENT }
            val persisted = workerState(context)
            val seen = persisted.getStringSet("seen-events", emptySet()).orEmpty()
            val categories = preference.alertCategories(project)
            val news = newTelegramEvents(events, seen, categories, Instant.now())
            persisted.edit().putStringSet("seen-events", events.map(Listing::id).toSet()).apply()
            postTelegramNewEvents(context, news.size)
            mode.updateNotifications()
            Result.success()
        }
    }
}

internal suspend fun deliverTelegramReminder(
    context: Context, mode: TelegramMode, project: String, id: String, start: String, offset: Int,
    now: () -> Instant = Instant::now,
    notify: (Listing, Boolean) -> Unit = { listing, cached -> postTelegramReminder(context, listing, cached) }
) {
    val preferences = TelegramPreferences(context)
    fun eligible() = telegramReminderListing(mode.session.state, project, id, start, offset,
        preferences.reminders(project)[id], now())
    val persisted = workerState(context)
    val delivery = "$project:$start:$offset"
    if (persisted.getString("delivered:$id", null) == delivery || eligible() == null) return
    val cached = try {
        mode.session.refresh()
        false
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        true
    }
    eligible()?.let {
        notify(it, cached)
        persisted.edit().putString("delivered:$id", delivery).apply()
    }
    mode.updateNotifications()
}
