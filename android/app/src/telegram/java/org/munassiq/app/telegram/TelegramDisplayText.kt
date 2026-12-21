package org.munassiq.app.telegram

import org.munassiq.app.ui.technicalText
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

private val time24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val time12 = DateTimeFormatter.ofPattern("h:mm", Locale.ROOT)
private val numberedTitle = Regex("""^\p{Nd}+(?:\.\p{Nd}+)+(?=\s|$)""")

internal fun telegramListingTitle(title: String): String {
    val prefix = numberedTitle.find(title)?.value ?: return title
    return technicalText(prefix) + title.substring(prefix.length)
}

internal fun telegramCalendarDate(date: LocalDate, locale: Locale): String {
    val pattern = if (locale.language == "ar") DateTimeFormatter.ofPattern("d MMMM uuuu", locale)
        else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    return pattern.withDecimalStyle(DecimalStyle.STANDARD).format(date)
}

internal fun telegramClockText(time: LocalTime, locale: Locale, twentyFourHours: Boolean): String {
    if (twentyFourHours) return technicalText(time24.format(time))
    val hour = time12.format(time)
    val period = DateTimeFormatter.ofPattern("a", locale).format(time)
    // Keep digits in reading order and keep the Arabic day period with this endpoint.
    return if (locale.language == "ar") "\u2067${technicalText(hour)}\u00a0$period\u2069"
        else technicalText("$hour\u00a0$period")
}
