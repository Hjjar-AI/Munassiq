package org.munassiq.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

private val clock24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val clock12 = DateTimeFormatter.ofPattern("h:mm", Locale.ROOT)

/**
 * The clock rules of a time zone. Syria has stayed on UTC+03 since October 2022, but Android versions that no longer get
 * updates still change its clocks twice a year. Throws a [java.time.DateTimeException] for a name that is not a zone.
 */
internal fun zoneRules(id: String): ZoneId = if (id == "Asia/Damascus") ZoneOffset.ofHours(3) else ZoneId.of(id)

/** A calendar date with Western digits, optionally led by its weekday. */
internal fun catalogCalendarDate(date: LocalDate, locale: Locale, weekday: Boolean = false): String {
    val pattern = if (locale.language == "ar") DateTimeFormatter.ofPattern(if (weekday) "EEEE d MMMM uuuu" else "d MMMM uuuu", locale)
        else DateTimeFormatter.ofLocalizedDate(if (weekday) FormatStyle.FULL else FormatStyle.MEDIUM).withLocale(locale)
    return pattern.withDecimalStyle(DecimalStyle.STANDARD).format(date)
}

private const val clockFormatKey = "use_24_hour_clock"

private fun clockPreferences(context: Context) = context.getSharedPreferences("display", Context.MODE_PRIVATE)

internal fun uses24HourClock(context: Context): Boolean = clockPreferences(context).getBoolean(clockFormatKey, false)

@Composable
internal fun CatalogClockSetting(onChange: () -> Unit = {}) {
    val context = LocalContext.current
    var use24Hours by remember(context) { mutableStateOf(uses24HourClock(context)) }
    ToggleRow(stringResource(R.string.use_24_hour_clock), use24Hours) { enabled ->
        clockPreferences(context).edit().putBoolean(clockFormatKey, enabled).apply()
        use24Hours = enabled
        onChange()
    }
}

internal fun catalogClock(time: LocalTime, locale: Locale, twentyFourHours: Boolean): String {
    if (twentyFourHours) return technicalText(clock24.format(time))
    val hour = clock12.format(time)
    val period = DateTimeFormatter.ofPattern("a", locale).format(time)
    // Keep digits in reading order and keep the Arabic day period with this endpoint.
    return if (locale.language == "ar") "\u2067${technicalText(hour)}\u00a0$period\u2069"
        else technicalText("$hour\u00a0$period")
}

/** 1440 represents midnight at the end of the selected day. */
internal fun catalogMinuteClock(context: Context, minutes: Int): String {
    val twentyFourHours = uses24HourClock(context)
    if (twentyFourHours && minutes == 1440) return technicalText("24:00")
    val time = LocalTime.ofSecondOfDay((minutes % 1440) * 60L)
    val clock = catalogClock(time, context.resources.configuration.locales[0], twentyFourHours)
    return if (minutes == 1440) context.getString(R.string.end_of_day_clock, clock) else clock
}

/**
 * One moment or range in words, always in the [zone] it is given: an event's own zone unless a caption says otherwise.
 * Arabic ranges are spelled out ("من … إلى …"), because right-to-left layout reorders a dash between dates.
 * Leave [showDay] off under a heading that already names the day.
 */
internal fun catalogEventTime(
    context: Context, start: Instant, end: Instant?, zone: ZoneId,
    showDay: Boolean = true, weekday: Boolean = false, dayOnOwnLine: Boolean = true
): String {
    val locale = context.resources.configuration.locales[0]
    val twentyFourHours = uses24HourClock(context)
    val first = start.atZone(zone)
    val last = end?.atZone(zone)
    val day = catalogCalendarDate(first.toLocalDate(), locale, weekday)
    val time = catalogClock(first.toLocalTime(), locale, twentyFourHours)
    if (last != null && first.toLocalDate() != last.toLocalDate()) {
        val finalDay = catalogCalendarDate(last.toLocalDate(), locale, weekday)
        val finalTime = catalogClock(last.toLocalTime(), locale, twentyFourHours)
        return context.getString(R.string.time_range, if (showDay) "$day · $time" else time, "$finalDay · $finalTime")
    }
    val range = if (last == null) time
        else context.getString(R.string.time_range, time, catalogClock(last.toLocalTime(), locale, twentyFourHours))
    return if (showDay) day + (if (dayOnOwnLine) "\n" else " · ") + range else range
}

/** The two facts people look for first, date and place, together on cards and at the top of details. */
@Composable
internal fun EventHeader(time: String?, place: String, zones: List<String> = emptyList(), more: String? = null, placeGlyph: Glyph = Glyph.MAP) {
    if (time.isNullOrBlank() && place.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!time.isNullOrBlank()) InfoLine(Glyph.CLOCK, time, maxLines = Int.MAX_VALUE)
        for (zone in zones) InfoLine(Glyph.GLOBE, zone)
        if (more != null) InfoLine(Glyph.EVENTS, more)
        if (place.isNotBlank()) InfoLine(placeGlyph, place, maxLines = Int.MAX_VALUE)
    }
}
