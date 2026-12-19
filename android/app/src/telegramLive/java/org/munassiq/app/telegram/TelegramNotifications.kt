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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.sync.withLock
import org.munassiq.app.R
import org.munassiq.app.withDisplayLanguage
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

private const val workTag = "telegram-catalog"
private const val alertsWork = "telegram-catalog-alerts"
private const val reminderChannel = "telegram-event-reminders"
private const val alertsChannel = "telegram-new-events"

private fun workerState(context: Context) = context.getSharedPreferences("telegram-work", Context.MODE_PRIVATE)
private fun canNotify(context: Context) =
    (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(context).areNotificationsEnabled()

internal fun cancelTelegramNotifications(context: Context) {
    WorkManager.getInstance(context).cancelAllWorkByTag(workTag)
    context.getSystemService(NotificationManager::class.java).cancelAll()
    workerState(context).edit().clear().apply()
    TelegramPreferences(context).clearCatalogPreferences()
}

internal fun syncTelegramNotifications(context: Context, workspace: Workspace) {
    val snapshot = workspace.published ?: return
    val project = workspace.connection?.project ?: return
    val settings = TelegramPreferences(context)
    val persisted = workerState(context)
    val work = WorkManager.getInstance(context)
    val previousProject = persisted.getString("project", null)
    if (previousProject != project) {
        work.cancelAllWorkByTag(workTag)
        context.getSystemService(NotificationManager::class.java).cancelAll()
        persisted.edit().clear().putString("project", project).apply()
    }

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
    val now = Instant.now()
    for (listing in snapshot.listings) {
        val offset = desired[listing.id] ?: continue
        val start = listing.start ?: continue
        if (listing.kind != ListingKind.EVENT || listing.id !in workspace.bookmarks || start <= now) continue
        val at = start.minusSeconds(offset * 60L)
        val id = listing.id
        val fingerprint = "$project:$id:$at:$start"
        active += id
        if (persisted.getString("reminder:$id", null) == fingerprint) continue
        if (at <= now) {
            work.cancelUniqueWork("telegram-reminder:$id")
            changes.putString("reminder:$id", fingerprint)
            continue
        }
        val request = OneTimeWorkRequestBuilder<TelegramWorker>()
            .setInputData(workDataOf("project" to project, "listing" to id, "start" to start.toString(), "offset" to offset))
            .setInitialDelay(Duration.between(now, at).toMillis(), TimeUnit.MILLISECONDS).addTag(workTag).build()
        work.enqueueUniqueWork("telegram-reminder:$id", ExistingWorkPolicy.REPLACE, request)
        changes.putString("reminder:$id", fingerprint)
    }
    for (id in previous - active) {
        work.cancelUniqueWork("telegram-reminder:$id")
        changes.remove("reminder:$id")
    }
    changes.putStringSet("reminder-ids", active).apply()
}

class TelegramWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        telegramOperationLock.withLock {
            val context = applicationContext.withDisplayLanguage(westernDigits = true)
            val project = inputData.getString("project") ?: return@withLock Result.success()
            val mode = try {
                createTelegramMode(applicationContext)
            } catch (_: Exception) {
                return@withLock Result.success()
            }
            if (mode.session.state.connection?.project != project) return@withLock Result.success()
            val preference = TelegramPreferences(context)
            val id = inputData.getString("listing")
            if (id != null) {
                val state = mode.session.state
                val listing = state.published?.listings?.firstOrNull { it.id == id }
                val start = listing?.start
                if (listing != null && id in state.bookmarks && start != null && start > Instant.now() &&
                    start.toString() == inputData.getString("start") &&
                    preference.reminders(project)[id] == inputData.getInt("offset", 0)) {
                    show(context, reminderChannel, id.hashCode(), context.getString(R.string.tg_event_reminder), listing.title)
                }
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
            val news = events.filter { it.id !in seen && (it.end ?: it.start)?.isAfter(Instant.now()) == true &&
                (categories.isEmpty() || it.categoryIds.any(categories::contains)) }
            persisted.edit().putStringSet("seen-events", events.map(Listing::id).toSet()).apply()
            if (news.isNotEmpty()) {
                show(context, alertsChannel, alertsChannel.hashCode(), context.getString(R.string.tg_new_events),
                    context.resources.getQuantityString(R.plurals.tg_new_listings, news.size, news.size))
            }
            mode.updateNotifications()
            Result.success()
        }
    }
}

@android.annotation.SuppressLint("MissingPermission")
private fun show(context: Context, channel: String, id: Int, title: String, text: String) {
    if (!canNotify(context)) return
    val name = context.getString(if (channel == alertsChannel) R.string.tg_new_events else R.string.tg_event_reminder)
    if (Build.VERSION.SDK_INT >= 26) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, name, NotificationManager.IMPORTANCE_DEFAULT))
    }
    val open = PendingIntent.getActivity(context, id, Intent(context, TelegramActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, channel).setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    try {
        NotificationManagerCompat.from(context).notify(id, notification)
    } catch (_: SecurityException) {
        // Android permission may change between checking it and posting.
    }
}
