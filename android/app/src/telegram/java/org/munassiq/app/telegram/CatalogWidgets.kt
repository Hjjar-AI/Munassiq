package org.munassiq.app.telegram

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.munassiq.app.R
import org.munassiq.app.ui.CatalogThemeMode
import org.munassiq.app.ui.catalogEventTime
import org.munassiq.app.withDisplayLanguage
import java.time.Instant
import java.time.ZoneId

class SavedEventsWidget : CatalogWidgetProvider(saved = true)
class UpcomingEventsWidget : CatalogWidgetProvider(saved = false)

abstract class CatalogWidgetProvider(private val saved: Boolean) : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            CatalogWidgets.refreshAction -> updateInBackground(context)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> CatalogWidgets.schedule(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        updateInBackground(context, mapOf(saved to ids))

    override fun onDisabled(context: Context) = CatalogWidgets.schedule(context)

    private fun updateInBackground(context: Context, targets: Map<Boolean, IntArray>? = null) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                CatalogWidgets.schedule(app)
                CatalogWidgets.render(app, targets)
            } finally {
                pending?.finish()
            }
        }
    }
}

internal object CatalogWidgets {
    private val renderLock = Any()
    const val refreshAction = "org.munassiq.app.telegram.REFRESH_WIDGETS"

    private fun ids(context: Context, manager: AppWidgetManager) = mapOf(
        true to manager.getAppWidgetIds(ComponentName(context, SavedEventsWidget::class.java)),
        false to manager.getAppWidgetIds(ComponentName(context, UpcomingEventsWidget::class.java))
    )

    fun schedule(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, UpcomingEventsWidget::class.java).setAction(refreshAction)
        if (ids(context, manager).values.all { it.isEmpty() }) {
            PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                ?.let {
                    alarms.cancel(it)
                    it.cancel()
                }
            return
        }
        val alarm = PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val refresh = nextWidgetRefresh(Instant.now(), ZoneId.systemDefault())
        // A non-waking, inexact alarm avoids running the app just to refresh the launcher.
        alarms.setWindow(AlarmManager.RTC, refresh.toEpochMilli(), 90 * 60_000L, alarm)
    }

    fun render(context: Context, targets: Map<Boolean, IntArray>? = null) = synchronized(renderLock) {
        val manager = AppWidgetManager.getInstance(context) ?: return@synchronized
        val destinations = targets ?: ids(context, manager)
        if (destinations.values.all { it.isEmpty() }) return@synchronized
        val cached = runCatching { readWidgetWorkspace(context) }.getOrNull()
        update(context, manager, destinations, cached?.first, cached?.second ?: Instant.now())
    }

    fun clear(context: Context) = synchronized(renderLock) {
        val manager = AppWidgetManager.getInstance(context) ?: return@synchronized
        val destinations = ids(context, manager)
        if (destinations.values.all { it.isEmpty() }) return@synchronized
        update(context, manager, destinations, null, Instant.now(), cleared = true)
    }

    private fun update(context: Context, manager: AppWidgetManager, destinations: Map<Boolean, IntArray>,
                       workspace: Workspace?, now: Instant, cleared: Boolean = false) {
        val words = context.withDisplayLanguage(westernDigits = true)
        val preferences = TelegramPreferences(context)
        val project = workspace?.connection?.project
        for ((saved, instances) in destinations) {
            if (instances.isEmpty()) continue
            val events = workspace?.let { widgetEvents(it, saved, now) }.orEmpty()
            val first = events.firstOrNull()
            val second = events.getOrNull(1)
            val reminder = if (saved && project != null && first != null) {
                preferences.reminders(project)[first.id]?.let { offset ->
                    first.start?.minusSeconds(offset * 60L)?.takeIf { it > now }
                }
            } else null
            val views = RemoteViews(context.packageName, R.layout.telegram_event_widget)
            views.applyAppTheme(context)
            views.setTextViewText(R.id.widget_heading, words.getString(if (saved) R.string.tg_widget_saved else R.string.tg_widget_upcoming))
            views.setTextViewText(R.id.widget_first, first?.title ?: words.getString(when {
                cleared -> R.string.tg_widget_wait_for_update
                workspace?.published == null -> R.string.tg_widget_load_catalog
                saved -> R.string.tg_widget_no_saved
                else -> R.string.tg_widget_no_upcoming
            }))
            views.visibleText(R.id.widget_first_time, first?.start?.let {
                catalogEventTime(words, it, null, catalogZone, dayOnOwnLine = false)
            })
            views.visibleText(R.id.widget_second, second?.title)
            views.visibleText(R.id.widget_second_time, when {
                reminder != null -> words.getString(R.string.tg_widget_reminder_time,
                    catalogEventTime(words, reminder, null, catalogZone, dayOnOwnLine = false))
                second?.start != null -> catalogEventTime(words, second.start, null, catalogZone, dayOnOwnLine = false)
                else -> null
            })
            val open = Intent(context, TelegramActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (saved && project != null) open.putExtra(telegramSavedUpdatesExtra, project)
            views.setOnClickPendingIntent(R.id.widget_content, PendingIntent.getActivity(context, if (saved) 401 else 402, open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            manager.updateAppWidget(instances, views)
        }
    }

    fun updateTheme(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val instances = ids(context, manager).values.flatMap { it.asIterable() }.toIntArray()
        if (instances.isEmpty()) return
        val appearance = RemoteViews(context.packageName, R.layout.telegram_event_widget)
        appearance.applyAppTheme(context)
        runCatching { manager.partiallyUpdateAppWidget(instances, appearance) }
    }

    private fun RemoteViews.applyAppTheme(context: Context) {
        val display = context.getSharedPreferences("display", Context.MODE_PRIVATE)
        val theme = CatalogThemeMode.fromPreference(display.getString("theme", null))
        val systemDark = (Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val dark = theme.isDark(systemDark)
        val background = when {
            theme == CatalogThemeMode.BLACK -> R.drawable.telegram_widget_surface_black
            dark -> R.drawable.telegram_widget_surface_dark
            else -> R.drawable.telegram_widget_surface
        }
        val ink = context.getColor(if (dark) R.color.telegram_widget_text_dark else R.color.telegram_widget_text)
        val accent = if (Build.VERSION.SDK_INT >= 31 && TelegramPreferences(context).dynamicColor) {
            (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary.toArgb()
        } else context.getColor(if (dark) R.color.telegram_widget_accent_dark else R.color.telegram_widget_accent)
        setInt(R.id.widget_content, "setBackgroundResource", background)
        setTextColor(R.id.widget_heading, accent)
        for (id in listOf(R.id.widget_first, R.id.widget_first_time, R.id.widget_second, R.id.widget_second_time)) {
            setTextColor(id, ink)
        }
    }

    private fun RemoteViews.visibleText(id: Int, text: String?) {
        setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
        if (text != null) setTextViewText(id, text)
    }
}

internal fun nextWidgetRefresh(now: Instant, zone: ZoneId): Instant {
    val day = now.atZone(zone).toLocalDate()
    val morning = day.atTime(8, 0).atZone(zone).toInstant()
    val evening = day.atTime(18, 0).atZone(zone).toInstant()
    return when {
        now < morning -> morning
        now < evening -> evening
        else -> day.plusDays(1).atTime(8, 0).atZone(zone).toInstant()
    }
}

internal fun widgetEvents(workspace: Workspace, saved: Boolean, now: Instant): List<Listing> =
    workspace.published?.listings.orEmpty().asSequence()
        .filter { it.kind == ListingKind.EVENT && it.start?.isAfter(now) == true && (!saved || it.id in workspace.bookmarks) }
        .sortedBy { it.start }.take(if (saved) 1 else 2).toList()
