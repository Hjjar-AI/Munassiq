package org.munassiq.app.telegram

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import org.munassiq.app.ui.DayHours
import org.munassiq.app.ui.clockMinutes
import org.munassiq.app.ui.normalizeCatalogPhone
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val listingInputFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
private fun Instant.localText() = listingInputFormat.format(atZone(catalogZone))
internal fun formInstant(input: String): Instant? = input.trim().asciiDigits().takeIf(String::isNotEmpty)?.let {
    LocalDateTime.parse(it.replace(' ', 'T')).toInstant(catalogZone)
}

/** Minutes after midnight, where 24:00 is the end of the day. */
internal fun parseClock(value: String): Int {
    val normalized = value.trim().asciiDigits()
    if (normalized == "24:00" || normalized == "24") return minutesPerDay
    val time = if (':' in normalized) LocalTime.parse(normalized.padStart(5, '0')) else LocalTime.of(normalized.toInt(), 0)
    require(time.second == 0 && time.nano == 0)
    return time.hour * 60 + time.minute
}

/** What the editor's fields hold, exactly as typed, and the listing they describe. [original] is what it started from. */
internal class ListingForm(val original: Listing, private val preserveDuration: Boolean = false) {
    var title by mutableStateOf(original.title)
    var description by mutableStateOf(original.description)
    var location by mutableStateOf(original.location)
    var start by mutableStateOf(original.start?.localText().orEmpty())
        private set
    var end by mutableStateOf(original.end?.localText().orEmpty())
    var dated by mutableStateOf(original.kind == ListingKind.EVENT || original.start != null)
    var pin by mutableStateOf(original.mapPin?.coordinateText().orEmpty())
    var contacts by mutableStateOf(original.contactLinks.joinToString("\n"))
    var categories by mutableStateOf(original.categoryIds)
        private set
    var serviceType by mutableStateOf(original.serviceType?.name.orEmpty())
    var serviceNote by mutableStateOf(original.serviceTypeNote)
    var price by mutableStateOf(original.price)
    var currency by mutableStateOf(original.currency)
    var speaker by mutableStateOf(original.speaker)
    var topic by mutableStateOf(original.topic)
    var online by mutableStateOf(original.online)
    var registration by mutableStateOf(original.registration)
    var pdf by mutableStateOf(original.pdf)
    var hasHours by mutableStateOf(original.hours != null)
    var zone by mutableStateOf(original.hours?.zone ?: "Asia/Damascus")
    var hours by mutableStateOf(original.hours?.byDay().orEmpty())

    private var lastValidStart = original.start
    private val event get() = original.kind == ListingKind.EVENT
    private val first get() = runCatching { formInstant(start) }
    private val last get() = runCatching { formInstant(end) }
    val mapPin get() = runCatching { MapPin.fromText(pin) }
    private val workingHours get() = runCatching {
        if (!hasHours) null else ServiceHours(zone.trim(), splitWeeklyHours(hours)).also(ServiceHours::validate)
    }
    private val contactList get() = contacts.lineSequence().map(String::trim).filter(String::isNotBlank).map { value ->
        when {
            value.startsWith("tel:", ignoreCase = true) -> "tel:${normalizeCatalogPhone(value.substringAfter(':'))}"
            ':' in value -> value
            '@' in value -> "mailto:$value"
            else -> "tel:${normalizeCatalogPhone(value)}"
        }
    }.distinct().toList()

    /** A new event without an end gets one hour, which is easier to correct than an empty field. */
    fun begin(value: String) {
        val previousStart = lastValidStart
        val previousEnd = last.getOrNull()
        start = value
        val newStart = first.getOrNull()
        if (preserveDuration && event && previousStart != null && previousEnd != null &&
            previousEnd > previousStart && newStart != null) {
            end = newStart.plus(Duration.between(previousStart, previousEnd)).localText()
        }
        if (newStart != null) lastValidStart = newStart
        if (event && end.isBlank()) end = runCatching { formInstant(value)?.plusSeconds(3600)?.localText().orEmpty() }.getOrDefault("")
    }
    fun choose(category: String, checked: Boolean) {
        categories = if (checked) (categories + category).take(20).toSet() else categories - category
    }

    val candidate: Listing get() = original.copy(title = title.trim(), description = description.trim(), location = location.trim(),
        start = if (dated) first.getOrNull() else null, end = if (dated) last.getOrNull() else null,
        contact = "", contacts = contactList, mapPin = mapPin.getOrNull(), categoryIds = categories,
        serviceType = serviceType.takeIf(String::isNotEmpty)?.let(ServiceType::valueOf), serviceTypeNote = serviceNote.trim(),
        hours = workingHours.getOrNull(), price = price.trim().asciiDigits(), currency = currency.trim().uppercase(Locale.ROOT),
        speaker = speaker.trim(), topic = topic.trim(), online = online.trim(), registration = registration.trim(), pdf = pdf.trim())

    val dirty: Boolean get() = candidate.copy(contact = original.contact, contacts = original.contacts) != original ||
        contactList != original.contactLinks || mapPin.isFailure || workingHours.isFailure || first.isFailure || last.isFailure

    val valid: Boolean get() = mapPin.isSuccess && (!dated || first.isSuccess && last.isSuccess) && workingHours.isSuccess &&
        runCatching { candidate.validate() }.isSuccess

    val startInvalid: Boolean get() = first.isFailure || event && first.getOrNull() == null
    val endInvalid: Boolean get() = last.isFailure || last.getOrNull()?.let { until -> first.getOrNull()?.let { until <= it } ?: true } == true
    val hoursInvalid: Boolean get() = workingHours.isFailure
    val contactsInvalid: Boolean get() = contactList.size > 8 || contactList.any { !validContact(it) }
    val priceInvalid: Boolean get() = price.isNotBlank() && !price.asciiDigits().trim().matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?"))
    val currencyInvalid: Boolean get() = price.isNotBlank() != currency.isNotBlank() || currency.isNotBlank() &&
        runCatching { java.util.Currency.getInstance(currency.trim().uppercase(Locale.ROOT)) }.isFailure

    companion object {
        /** Keeps typed text through rotation and process death, including text that is not valid yet. */
        val Saver: Saver<ListingForm, Any> = listSaver<ListingForm, Any?>(
            save = { form ->
                listOf(form.title, form.description, form.location, form.start, form.end, form.dated, form.pin, form.contacts,
                    ArrayList(form.categories), form.serviceType, form.serviceNote, form.price, form.currency, form.speaker, form.topic,
                    form.online, form.registration, form.pdf, form.hasHours, form.zone,
                    ArrayList(form.hours.flatMap { (day, ranges) -> ranges.map { "${day.name} ${clockMinutes(it.start)} ${clockMinutes(it.end)}" } }),
                    form.original.encode().toString(), form.preserveDuration, form.lastValidStart?.toString())
            },
            restore = { saved ->
                fun text(index: Int) = saved[index] as String
                fun words(index: Int) = (saved[index] as List<*>).filterIsInstance<String>()
                val original = saved.getOrNull(21) as? String ?: return@listSaver null
                ListingForm(listing(org.json.JSONObject(original)), saved.getOrNull(22) == true).apply {
                    lastValidStart = (saved.getOrNull(23) as? String)?.let(Instant::parse) ?: lastValidStart
                    title = text(0); description = text(1); location = text(2); start = text(3); end = text(4)
                    dated = saved[5] as Boolean
                    pin = text(6); contacts = text(7); categories = words(8).toSet()
                    serviceType = text(9); serviceNote = text(10); price = text(11); currency = text(12)
                    speaker = text(13); topic = text(14); online = text(15); registration = text(16); pdf = text(17)
                    hasHours = saved[18] as Boolean
                    zone = text(19)
                    hours = words(20).map { it.split(' ') }.groupBy({ DayOfWeek.valueOf(it[0]) }, { DayHours(parseClock(it[1]), parseClock(it[2])) })
                }
            }
        )
    }
}

/** Store overnight ranges as two windows that existing Telegram editions can read. */
internal fun splitWeeklyHours(hours: Map<DayOfWeek, List<DayHours>>): Map<DayOfWeek, List<HoursWindow>> = buildMap {
    for ((day, ranges) in hours) for (range in ranges) {
        val overnight = range.end < range.start
        val window = HoursWindow(range.start, if (overnight) minutesPerDay else range.end)
        put(day, get(day).orEmpty() + window)
        if (overnight && range.end > 0) {
            val following = day.plus(1)
            put(following, get(following).orEmpty() + HoursWindow(0, range.end))
        }
    }
}
