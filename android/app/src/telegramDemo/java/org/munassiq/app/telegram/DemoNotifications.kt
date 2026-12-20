package org.munassiq.app.telegram

import android.app.NotificationManager
import android.content.Context
import java.time.Instant
import java.time.temporal.ChronoUnit

internal fun clearDemoNotifications(context: Context) {
    context.getSystemService(NotificationManager::class.java).cancelAll()
    context.getSharedPreferences("demo-notifications", Context.MODE_PRIVATE).edit().clear().apply()
    TelegramPreferences(context).clearCatalogPreferences()
}

internal class DemoNotifications(private val context: Context) {
    private val preferences = TelegramPreferences(context)
    private val state = context.getSharedPreferences("demo-notifications", Context.MODE_PRIVATE)

    fun sync(workspace: Workspace, now: Instant) {
        val project = workspace.connection?.project ?: return
        val events = workspace.published?.listings?.filter { it.kind == ListingKind.EVENT } ?: return
        val config = "$project:${preferences.alertHours(project)}:${preferences.alertCategories(project).sorted()}"
        if (state.getString("alert-config", null) != config) {
            state.edit().putString("alert-config", config).putLong("last-check", now.epochSecond)
                .putStringSet("seen-events", events.map(Listing::id).toSet()).apply()
        }
    }

    fun advance(workspace: Workspace, before: Instant, after: Instant, online: Boolean) {
        val project = workspace.connection?.project ?: return
        val listings = workspace.published?.listings ?: return
        sync(workspace, before)
        val reminders = preferences.reminders(project)
        for (listing in listings) {
            if (listing.kind != ListingKind.EVENT || listing.id !in workspace.bookmarks) continue
            val offset = reminders[listing.id] ?: continue
            val due = listing.start?.minus(offset.toLong(), ChronoUnit.MINUTES) ?: continue
            if (due > before && due <= after) postTelegramReminder(context, listing)
        }

        val hours = preferences.alertHours(project)
        if (!online || hours == 0) return
        val lastCheck = Instant.ofEpochSecond(state.getLong("last-check", before.epochSecond))
        val checkAt = maxOf(before, lastCheck.plus(hours.toLong(), ChronoUnit.HOURS))
        if (checkAt > after) return
        val seen = state.getStringSet("seen-events", emptySet()).orEmpty()
        val news = newTelegramEvents(listings, seen, preferences.alertCategories(project), checkAt)
        state.edit().putLong("last-check", after.epochSecond)
            .putStringSet("seen-events", listings.filter { it.kind == ListingKind.EVENT }.map(Listing::id).toSet()).apply()
        postTelegramNewEvents(context, news.size)
    }
}
