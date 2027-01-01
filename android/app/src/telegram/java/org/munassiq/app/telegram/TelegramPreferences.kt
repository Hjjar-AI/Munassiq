package org.munassiq.app.telegram

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek
import java.text.Normalizer
import java.util.Locale

internal val telegramReminderOffsets = listOf(15, 30, 60, 1440)

internal class TelegramPreferences(context: Context) {
    private val values = context.getSharedPreferences("telegram-reader", Context.MODE_PRIVATE)
    var archiveDelay: Int
        get() = values.getInt("archive-delay", 0).coerceIn(-1, 7)
        set(value) { values.edit().putInt("archive-delay", value.coerceIn(-1, 7)).apply() }
    var archiveVisible: Boolean
        get() = values.getBoolean("archive-visible", false)
        set(value) { values.edit().putBoolean("archive-visible", value).apply() }
    var hijri: Boolean
        get() = values.getBoolean("hijri", false)
        set(value) { values.edit().putBoolean("hijri", value).apply() }
    var dynamicColor: Boolean
        get() = values.getBoolean("dynamic-color", false)
        set(value) { values.edit().putBoolean("dynamic-color", value).apply() }
    var privacySeen: Boolean
        get() = values.getBoolean("privacy-seen", false)
        set(value) { values.edit().putBoolean("privacy-seen", value).apply() }
    var reminderRinging: Boolean
        get() = values.getBoolean("reminder-ringing", false)
        set(value) { values.edit().putBoolean("reminder-ringing", value).apply() }
    var reminderRingtone: ReminderRingtone
        get() {
            val selected = values.getString("reminder-ringtone", null)
            return ReminderRingtone.entries.firstOrNull { it.name == selected } ?: ReminderRingtone.MELLOW
        }
        set(value) { values.edit().putString("reminder-ringtone", value.name).apply() }
    var favoriteReminderPermissionRequested: Boolean
        get() = values.getBoolean("favorite-reminder-permission-requested", false)
        set(value) { values.edit().putBoolean("favorite-reminder-permission-requested", value).apply() }

    fun turnAlerts(project: String, actor: String) = values.getBoolean("turn-alerts:$project:$actor", false)
    fun setTurnAlerts(project: String, actor: String, enabled: Boolean) {
        values.edit().putBoolean("turn-alerts:$project:$actor", enabled).apply()
    }

    fun alertHours(project: String) = values.getInt("alerts:$project", 0)
    fun alertCategories(project: String) = values.getStringSet("alert-categories:$project", emptySet()).orEmpty().toSet()
    fun setAlerts(project: String, hours: Int, categories: Set<String>) {
        require(hours in setOf(0, 1, 6, 24))
        values.edit().putInt("alerts:$project", hours).putStringSet("alert-categories:$project", categories).apply()
    }

    fun reminders(project: String): Map<String, Int> =
        values.getStringSet("reminders:$project", emptySet()).orEmpty().mapNotNull { item ->
            val id = item.substringBeforeLast(':')
            val offset = item.substringAfterLast(':').toIntOrNull()
            if (offset in telegramReminderOffsets) id to requireNotNull(offset) else null
        }.toMap()

    fun reminder(project: String, id: String, minutes: Int?) {
        val intents = reminders(project).toMutableMap()
        if (minutes == null) intents.remove(id) else intents[id] = minutes
        values.edit().putStringSet("reminders:$project", intents.map { (key, value) -> "$key:$value" }.toSet()).apply()
    }

    /** Seed the destination once. Later edits to its reminders take precedence, even after restart. */
    fun importReplacementReminders(source: String, destination: String, eventIds: Set<String>) {
        val marker = "reminders-imported:$destination"
        if (source == destination || values.contains(marker)) return
        val imported = reminders(source).filterKeys { it in eventIds }
        val combined = imported + reminders(destination)
        values.edit().putStringSet("reminders:$destination", combined.map { (id, offset) -> "$id:$offset" }.toSet())
            .putBoolean(marker, true).apply()
    }

    fun favoriteReminder(project: String): Int? =
        values.getInt("favorite-reminder:$project", 60).takeIf { it in telegramReminderOffsets }

    fun setFavoriteReminder(project: String, minutes: Int?) {
        require(minutes == null || minutes in telegramReminderOffsets)
        values.edit().putInt("favorite-reminder:$project", minutes ?: 0).apply()
    }

    fun applyFavoriteReminder(project: String, listing: Listing, now: Instant) {
        if (listing.kind != ListingKind.EVENT) return
        val minutes = favoriteReminder(project) ?: return
        val start = listing.start ?: return
        if (!start.isAfter(now.plusSeconds(minutes * 60L)) || listing.id in reminders(project)) return
        reminder(project, listing.id, minutes)
    }

    fun clearCatalogPreferences() {
        val edit = values.edit()
        values.all.keys.filter { it.startsWith("turn-alerts:") || it.startsWith("alerts:") || it.startsWith("alert-categories:") ||
            it.startsWith("reminders:") || it.startsWith("reminders-imported:") || it.startsWith("favorite-reminder:") }.forEach(edit::remove)
        edit.apply()
    }
}

internal fun archiveAt(listing: Listing, days: Int): Instant? = (listing.end ?: listing.start)?.let { boundary ->
    if (days < 0) boundary else boundary.atZone(catalogZone).toLocalDate()
        .plusDays(days.toLong() + 1L).atStartOfDay().toInstant(catalogZone)
}

internal fun catalogWeekStart(date: LocalDate): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))

internal fun sameCatalogWeek(date: LocalDate, today: LocalDate): Boolean {
    val start = catalogWeekStart(today)
    return date >= start && date < start.plusDays(7)
}

internal fun String.asciiDigits() = map { char ->
    val digit = Character.digit(char, 10)
    if (digit >= 0) ('0'.code + digit).toChar() else char
}.joinToString("")

internal fun catalogSearchKey(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKD)
    .lowercase(Locale.ROOT).asciiDigits().mapNotNull { letter ->
        when (letter) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ة' -> 'ه'
            'ى', 'ئ' -> 'ي'
            'ؤ' -> 'و'
            'ـ' -> null
            else -> letter.takeUnless {
                val type = Character.getType(it)
                type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() ||
                    type == Character.ENCLOSING_MARK.toInt()
            }
        }
    }.joinToString("").trim().replace(Regex("\\s+"), " ")
