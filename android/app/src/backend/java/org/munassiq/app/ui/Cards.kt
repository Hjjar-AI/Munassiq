package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.munassiq.app.R
import java.time.Instant

/** Maps item and registration statuses to a visual tone. */
internal fun statusTone(status: String): Tone = when (status) {
    "approved", "registered" -> Tone.Success
    "pending", "pending_changes", "pending_reconfirm", "waitlisted" -> Tone.Warning
    "rejected", "cancelled", "hidden", "soft_deleted" -> Tone.Error
    else -> Tone.Neutral
}

@Composable internal fun isArabic(): Boolean = LocalConfiguration.current.locales[0].language == "ar"

/** Returns the localized string for [key], or null when no such resource exists (label() would fall back to "Details"). */
@Composable internal fun labelOrNull(key: String): String? {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(key, "string", context.packageName)
    return if (id != 0) context.getString(id) else null
}

/** What is unusual about a published event: cancelled, over, or closed. Null while people can still register. */
internal fun eventState(dates: List<EventDate>, now: Instant): Pair<Int, Tone>? {
    val first = mainDate(dates, now) ?: return null
    val ahead = dates.filter { it.isUpcoming(now) }
    return when {
        first.cancelled -> R.string.cancelled to Tone.Error
        first.archived -> R.string.archived to Tone.Neutral
        ahead.isEmpty() -> R.string.finished to Tone.Neutral
        ahead.none { it.row.optBoolean("registration_open", true) } -> R.string.registration_closed_state to Tone.Neutral
        else -> null
    }
}

/** An event or service in a list. In My items ([owned]) it also shows its review state and any reviewer feedback. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ListingCard(
    row: JSONObject, payload: JSONObject, heading: String, onOpen: () -> Unit, onEdit: (() -> Unit)?,
    owned: Boolean = false, currency: String = "", now: Instant = Instant.now(),
    categoryLabels: List<String> = emptyList()
) {
    val context = LocalContext.current
    val event = row.text("kind") != "service"
    val dates = eventDates(row)
    val date = mainDate(dates, now) ?: proposedDate(payload)
    val status = row.text("status")
    val state = eventState(dates, now)
    val hours = weeklyHours(payload.optJSONArray("hours")).isNotEmpty()
    CatalogListingCard(onClick = onOpen) {
        if (owned || state != null || hours) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (owned) StatusPill(stringResource(if (event) R.string.event_kind else R.string.service_kind),
                glyph = if (event) Glyph.EVENTS else Glyph.SERVICES)
            if (state != null && (!owned || status == "approved")) StatusPill(stringResource(state.first), tone = state.second)
            else if (owned && status.isNotBlank()) StatusPill(label(status), tone = statusTone(status))
            if (hours) OpenPill(row.optBoolean("open_now"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            AppGlyph(Glyph.FORWARD, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        EventHeader(date?.words(context), placeText(context, payload), date?.let { zoneNotes(it) }.orEmpty().take(1), moreDates(dates, now))
        ListingCategoryLabels(categoryLabels)
        payload.text("speaker_name").takeIf(String::isNotBlank)?.let { InfoLine(Glyph.USER, it) }
        val type = payload.text("type").takeIf(String::isNotBlank)?.let { label(it) }
        listOfNotNull(type, priceText(payload, currency)).joinToString(" · ").takeIf(String::isNotBlank)?.let { InfoLine(Glyph.SERVICES, it) }
        ReviewNotes(row)
        if (onEdit != null) OutlinedButton(onClick = onEdit) { Text(label("edit")) }
    }
}

@Composable internal fun OpenPill(open: Boolean) =
    StatusPill(stringResource(if (open) R.string.open_now else R.string.closed_now), tone = if (open) Tone.Success else Tone.Neutral)

/** A moderator's own words to the organizer. */
@Composable internal fun ReviewNotes(row: JSONObject) {
    val rejection = row.text("rejection_reason")
    val warning = row.text("warning")
    if (rejection.isNotBlank()) InlineBanner(stringResource(R.string.rejection_note, rejection), Tone.Error)
    if (warning.isNotBlank()) InlineBanner(stringResource(R.string.warning_note, warning), Tone.Warning)
}

/** One registration, with only the buttons that can still work. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RegistrationCard(
    heading: String, state: String, onOpen: (() -> Unit)?, onCancel: (() -> Unit)?, onReconfirm: (() -> Unit)?,
    time: String? = null, place: String = "", zones: List<String> = emptyList(), note: String = "", finished: Boolean = false
) {
    CatalogCard(onClick = onOpen) {
        if (finished) StatusPill(stringResource(R.string.finished)) else StatusPill(label(state), tone = statusTone(state))
        Text(heading, style = MaterialTheme.typography.titleMedium)
        EventHeader(time, place, zones)
        RegistrationText(state, note)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (state == "pending_reconfirm" && onReconfirm != null) Button(onClick = onReconfirm) { Text(label("reconfirm")) }
            if (onOpen != null) FilledTonalButton(onClick = onOpen) { Text(label("open_details")) }
            if (state != "cancelled" && onCancel != null) CancelRegistration(onCancel)
        }
    }
}

/** A seat that is about to be lost stands out; everything else is plain text. */
@Composable private fun RegistrationText(state: String, note: String) {
    if (note.isBlank()) return
    if (state == "pending_reconfirm") InlineBanner(note, Tone.Warning)
    else Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun CancelRegistration(onCancel: () -> Unit) {
    TextButton(onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Text(label("cancel_registration"))
    }
}

/** The reader's own registration at the top of an event. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RegistrationStatus(note: RegistrationNote, onCancel: () -> Unit, onReconfirm: () -> Unit) {
    CatalogCard {
        StatusPill(label(note.state), tone = statusTone(note.state), glyph = Glyph.REGISTRATIONS)
        RegistrationText(note.state, note.text)
        if (note.reconfirm || note.cancel) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (note.reconfirm) Button(onClick = onReconfirm) { Text(label("reconfirm")) }
            if (note.cancel) CancelRegistration(onCancel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CategoryCard(heading: String, followed: Boolean, onEvents: () -> Unit, onToggleFollow: () -> Unit) {
    CatalogCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                AppGlyph(Glyph.TAG, Modifier.padding(10.dp).size(22.dp), MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onEvents) { Text(label("events")) }
            FollowButton(followed, onToggleFollow)
        }
    }
}

@Composable internal fun FollowButton(followed: Boolean, onToggle: () -> Unit) {
    if (followed) OutlinedButton(onClick = onToggle) {
        AppGlyph(Glyph.CHECK, Modifier.size(16.dp), LocalContentColor.current)
        Spacer(Modifier.width(6.dp))
        Text(label("unfollow"))
    } else Button(onClick = onToggle) { Text(label("follow")) }
}

/** An application to become an organizer, as its sender sees it. */
@Composable internal fun RequestCard(row: JSONObject) {
    val status = row.text("status")
    CatalogCard {
        // "Approved" means published for a listing, and accepted for a person.
        if (status.isNotBlank()) StatusPill(if (status == "approved") stringResource(R.string.accepted) else label(status), tone = statusTone(status), glyph = Glyph.REQUESTS)
        Text(row.text("name").ifBlank { label("requests") }, style = MaterialTheme.typography.titleMedium)
        row.text("workplace").takeIf(String::isNotBlank)?.let { InfoLine(Glyph.SERVICES, it) }
        row.instant("created_at")?.let {
            InfoLine(Glyph.CLOCK, catalogEventTime(LocalContext.current, it, null, java.time.ZoneId.systemDefault(), dayOnOwnLine = false))
        }
        row.text("decision_reason").takeIf(String::isNotBlank)?.let {
            InlineBanner(stringResource(R.string.reviewer_note, it), if (status == "rejected") Tone.Error else Tone.Info)
        }
    }
}

@Composable internal fun AnnouncementCard(title: String, body: String, onDismiss: () -> Unit) {
    val content = MaterialTheme.colorScheme.onTertiaryContainer
    val close = label("close")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = content) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 16.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppGlyph(Glyph.BELL, Modifier.padding(top = 10.dp).size(22.dp), content)
            Column(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleSmall)
                if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.semantics { contentDescription = close }) {
                AppGlyph(Glyph.CLOSE, Modifier.size(18.dp), content)
            }
        }
    }
}
