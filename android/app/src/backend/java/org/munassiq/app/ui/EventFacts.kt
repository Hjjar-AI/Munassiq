package org.munassiq.app.ui

import android.content.Context
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

// What the API's rows mean, with the rules and wording of the website (backend/dashboard/cards.py).

fun rows(value: Any?): List<JSONObject> {
    val array = value as? JSONArray ?: (value as? JSONObject)?.optJSONArray("results") ?: JSONArray()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

/** Android's own optString() turns a JSON null into the word "null". */
internal fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)

internal fun JSONObject.instant(key: String): Instant? =
    runCatching { OffsetDateTime.parse(text(key)).toInstant() }.getOrNull()

/** One date of an event, always shown in the event's own time zone. */
internal class EventDate(val row: JSONObject) {
    val id = row.optLong("id")
    val zoneId = row.text("time_zone").ifBlank { "UTC" }
    val start = row.instant("starts_at")
    val end = row.instant("ends_at")
    /** The phone's own rules, unless the server says they are out of date. */
    val zone: ZoneId = run {
        val rules = runCatching { zoneRules(zoneId) }.getOrNull()
        val served = runCatching { OffsetDateTime.parse(row.text("event_local_start")).offset }.getOrNull()
        if (rules != null && (served == null || start == null || rules.rules.getOffset(start) == served)) rules else served ?: ZoneOffset.UTC
    }
    val cancelled = row.optBoolean("cancelled")
    val archived = row.optBoolean("archived")
    val registration: JSONObject? = row.optJSONObject("registration")

    fun isAhead(now: Instant) = !cancelled && start?.isAfter(now) == true
    fun isUpcoming(now: Instant) = !cancelled && (end ?: start)?.isAfter(now) == true

    /** A new registration is possible: open, and this person holds no place already. */
    fun canRegister(now: Instant) = isAhead(now) && !archived && row.optBoolean("registration_open", true) &&
        (registration == null || registration.text("state") == "cancelled")

    fun words(context: Context, dayOnOwnLine: Boolean = true): String =
        start?.let { catalogEventTime(context, it, end, zone, weekday = true, dayOnOwnLine = dayOnOwnLine) }.orEmpty()

    fun moment(context: Context, value: Instant): String =
        catalogEventTime(context, value, null, zone, weekday = true, dayOnOwnLine = false)
}

/** Names the zone, and repeats the time on the reader's own clock, only when the two clocks differ. */
@Composable
internal fun zoneNotes(date: EventDate): List<String> {
    val start = date.start ?: return emptyList()
    val here = ZoneId.systemDefault()
    if (here.rules.getOffset(start) == date.zone.rules.getOffset(start)) return emptyList()
    val local = catalogEventTime(LocalContext.current, start, date.end, here, weekday = true, dayOnOwnLine = false)
    return listOf(zoneLabel(date.zoneId), stringResource(R.string.your_local_time) + ": " + local)
}

internal fun eventDates(item: JSONObject): List<EventDate> = rows(item.optJSONArray("occurrences")).map(::EventDate)

/** The date people mean: the next one still ahead, or else the most recent. */
internal fun mainDate(dates: List<EventDate>, now: Instant): EventDate? = dates.firstOrNull { it.isUpcoming(now) } ?: dates.lastOrNull()

/** An unpublished event has no dates of its own yet, only the start its organizer entered. */
internal fun proposedDate(payload: JSONObject): EventDate? {
    val start = payload.instant("starts_at") ?: return null
    return EventDate(JSONObject().put("starts_at", start.toString()).put("time_zone", payload.text("time_zone"))
        .put("ends_at", start.plusSeconds(payload.optLong("duration_minutes") * 60).toString()))
}

@Composable
internal fun moreDates(dates: List<EventDate>, now: Instant): String? {
    val count = dates.count { it.isUpcoming(now) } - 1
    return if (count < 1) null else pluralStringResource(R.plurals.more_dates, count, count)
}

internal fun placeText(context: Context, payload: JSONObject): String = listOfNotNull(
    payload.text("address").takeIf(String::isNotBlank),
    context.getString(R.string.online).takeIf { payload.text("mode") in listOf("online", "both") }
).joinToString(" · ")

/** Names arrive as `ar`/`en` beside an event and as `name_ar`/`name_en` in the reference lists. */
internal fun localName(row: JSONObject?, arabic: Boolean): String {
    if (row == null) return ""
    return row.text(if (arabic) "ar" else "en").ifBlank { row.text(if (arabic) "name_ar" else "name_en") }
}

internal fun priceText(payload: JSONObject, currency: String): String? {
    val amount = payload.text("price").takeIf(String::isNotBlank)?.toBigDecimalOrNull() ?: return null
    val number = if (amount.signum() == 0) "0" else amount.stripTrailingZeros().toPlainString()
    return if (currency.isBlank()) technicalText(number) else "${technicalText(number)} $currency"
}

/** What one person's registration means now, with only the actions that can still work. */
internal class RegistrationNote(val state: String, val text: String, val reconfirm: Boolean = false, val cancel: Boolean = false)

internal fun registrationNote(context: Context, record: JSONObject, date: EventDate, now: Instant): RegistrationNote {
    val state = record.text("state")
    val ahead = date.isAhead(now)
    val cutoff = date.start?.minusSeconds(date.row.optLong("cancellation_cutoff_minutes") * 60)
    val cancellable = ahead && cutoff != null && now < cutoff
    return when {
        state == "pending_reconfirm" -> {
            val limit = record.instant("reconfirm_deadline")
            val open = ahead && limit != null && now < limit
            RegistrationNote(state, if (limit == null) context.getString(R.string.state_pending_reconfirm)
                else context.getString(R.string.reconfirm_before, date.moment(context, limit)), reconfirm = open, cancel = open)
        }
        state == "waitlisted" -> RegistrationNote(state, context.getString(R.string.waitlist_note), cancel = cancellable)
        state == "registered" && ahead -> RegistrationNote(state,
            context.getString(if (cancellable) R.string.state_registered else R.string.registered_too_late), cancel = cancellable)
        else -> RegistrationNote(state, "")
    }
}

/** Why a cancelled registration was cancelled, including an organizer's own words. */
internal fun cancellationNote(context: Context, row: JSONObject): String = when (row.text("cancel_reason")) {
    "reconfirm.expired" -> context.getString(R.string.cancelled_unconfirmed)
    "event.cancelled" -> context.getString(R.string.cancelled_event)
    "event.deleted" -> context.getString(R.string.cancelled_removed)
    "organizer.removed" -> context.getString(R.string.cancelled_by_organizer, row.text("removal_reason"))
    else -> ""
}

/** The website's presets: 15 minutes, 1 and 3 hours, 1 and 2 days, 1 week. */
internal val reminderPresets = listOf(15, 60, 180, 1440, 2880, 10080)

internal fun reminderText(context: Context, minutes: Int): String {
    val (size, words) = listOf(10080 to R.plurals.weeks_before, 1440 to R.plurals.days_before, 60 to R.plurals.hours_before,
        1 to R.plurals.minutes_before).first { minutes % it.first == 0 }
    return context.resources.getQuantityString(words, minutes / size, minutes / size)
}

/** The API counts days from Monday (0) and writes times as HH:MM. */
internal fun weeklyHours(value: JSONArray?): Map<DayOfWeek, List<DayHours>> = rows(value).mapNotNull { row ->
    fun minutes(key: String) = row.text(key).split(':').let { (hour, minute) -> hour.toInt() * 60 + minute.toInt() }
    runCatching { DayOfWeek.of(row.getInt("day") + 1) to DayHours(minutes("start"), minutes("end")) }.getOrNull()
}.groupBy({ it.first }, { it.second })

internal fun hoursJson(hours: Map<DayOfWeek, List<DayHours>>): JSONArray = JSONArray().apply {
    for ((day, ranges) in hours) for (range in ranges)
        put(JSONObject().put("day", day.value - 1).put("start", clockMinutes(range.start)).put("end", clockMinutes(range.end)))
}

/** One labelled fact. Unknown API fields never reach the screen, because each one is listed below. */
internal class Fact(val glyph: Glyph, val caption: String, val value: String)

internal fun itemFacts(context: Context, payload: JSONObject, names: JSONObject?, arabic: Boolean): List<Fact> {
    val separator = if (arabic) "، " else ", "
    fun joined(values: List<JSONObject?>) = values.map { localName(it, arabic) }.filter(String::isNotBlank).joinToString(separator)
    val currency = localName(names?.optJSONObject("currency"), arabic)
    return listOf(
        Fact(Glyph.USER, context.getString(R.string.speaker_name), payload.text("speaker_name")),
        Fact(Glyph.INFO, context.getString(R.string.topic), payload.text("topic")),
        Fact(Glyph.INFO, context.getString(R.string.price), priceText(payload, currency).orEmpty()),
        Fact(Glyph.MAP, context.getString(R.string.city), joined(listOf(names?.optJSONObject("city"), names?.optJSONObject("country")))),
        Fact(Glyph.TAG, context.getString(R.string.category_ids), joined(rows(names?.optJSONArray("categories")))),
        Fact(Glyph.USER, context.getString(R.string.contact_person), payload.text("contact_person")),
        Fact(Glyph.PHONE, context.getString(R.string.phone_number), payload.text("phone").takeIf(String::isNotBlank)?.let(::technicalText).orEmpty()),
        Fact(Glyph.MAIL, context.getString(R.string.registration_contact), payload.text("registration_contact"))
    ).filter { it.value.isNotBlank() }
}

/** Seats and deadlines, which belong to one date rather than to the event. */
internal fun dateFacts(context: Context, date: EventDate): List<Fact> {
    val start = date.start ?: return emptyList()
    val seats = date.row.optInt("seat_limit")
    val deadline = date.row.instant("registration_deadline")
    val cutoff = date.row.optLong("cancellation_cutoff_minutes")
    return listOfNotNull(
        if (seats > 0) Fact(Glyph.USER, context.getString(R.string.seat_limit), seats.toString()) else null,
        deadline?.let { Fact(Glyph.CLOCK, context.getString(R.string.register_by), date.moment(context, it)) },
        if (cutoff > 0) Fact(Glyph.CLOCK, context.getString(R.string.cancel_by), date.moment(context, start.minusSeconds(cutoff * 60))) else null
    )
}

@Composable
internal fun FactGroup(facts: List<Fact>) {
    GroupCard(title = stringResource(R.string.details_section)) {
        facts.forEachIndexed { index, fact ->
            if (index > 0) RowDivider()
            InfoRow(fact.glyph, fact.caption, fact.value)
        }
    }
}

/** What people do with a place: go there, call it, or copy its address. */
@Composable
internal fun PlaceActions(payload: JSONObject) {
    val context = LocalContext.current
    val address = payload.text("address")
    val phone = payload.text("phone")
    if (!payload.isNull("latitude") && !payload.isNull("longitude")) QuickAction(Glyph.MAP, stringResource(R.string.directions)) {
        val point = "${payload.optDouble("latitude")},${payload.optDouble("longitude")}"
        DeviceActions.external(context, Uri.parse("geo:$point?q=" + Uri.encode("$point(${address.ifBlank { payload.text("name") }})", ",")))
    }
    if (phone.isNotBlank()) CatalogSecondaryAction(Glyph.PHONE, stringResource(R.string.call)) { DeviceActions.external(context, Uri.parse("tel:$phone")) }
    if (address.isNotBlank()) CatalogSecondaryAction(Glyph.COPY, stringResource(R.string.copy_address)) { DeviceActions.copy(context, address) }
}

/** The Hijri date beside the Gregorian one, for people who turned it on. */
@Composable
internal fun EventHijriCaption(date: EventDate) {
    val context = LocalContext.current
    val start = date.start ?: return
    if (!context.getSharedPreferences("display", Context.MODE_PRIVATE).getBoolean("hijri", false)) return
    val caption = catalogHijri(start.atZone(date.zone).toLocalDate(), LocalConfiguration.current.locales[0])
    if (caption.isNotBlank()) Text(caption, style = MaterialTheme.typography.labelMedium)
}
