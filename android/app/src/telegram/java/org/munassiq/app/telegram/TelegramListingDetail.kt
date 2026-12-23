package org.munassiq.app.telegram

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Instant
import java.time.ZoneId

internal fun ServiceType.labelId() = when (this) {
    ServiceType.CLINIC -> R.string.tg_clinic
    ServiceType.CONTACT -> R.string.tg_contact_person
    ServiceType.AT_PLACE -> R.string.tg_at_place
    ServiceType.OTHER -> R.string.tg_other
}

internal fun ServiceHours.byDay() = weekly.mapValues { (_, windows) -> windows.map { DayHours(it.start, it.end) } }

/** Catalog times are Damascus times. Say so, and add the reader's own time, only when the two differ. */
@Composable
private fun damascusNotes(listing: Listing): List<String> {
    val start = listing.start ?: return emptyList()
    val here = ZoneId.systemDefault()
    if (here.rules.getOffset(start) == catalogZone && listing.end?.let { here.rules.getOffset(it) != catalogZone } != true) return emptyList()
    val local = catalogEventTime(LocalContext.current, start, listing.end, here, weekday = true, dayOnOwnLine = false)
    return listOf(stringResource(R.string.tg_damascus), stringResource(R.string.your_local_time) + ": " + local)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListingDetail(
    listing: Listing, categories: List<Category>, view: TelegramView, now: Instant, unpublished: Boolean, canEdit: Boolean,
    preferences: TelegramPreferences, preferenceVersion: Int, onPreference: () -> Unit, onBookmark: () -> Unit,
    onEdit: () -> Unit, onDuplicate: () -> Unit, onRemove: () -> Unit, load: suspend (MapPin) -> ImageBitmap?,
    open: (String) -> Unit, launch: (Intent, Intent?) -> Unit, copy: (String) -> Unit, share: (String) -> Unit
) {
    val context = LocalContext.current
    val saved = listing.id in view.workspace.bookmarks
    val event = listing.kind == ListingKind.EVENT
    val favoriteAction: (@Composable () -> Unit)? = if (event && !unpublished) ({
        ListingFavorite(saved, !view.busy, onBookmark, inHeader = true)
    }) else null
    CatalogDetailTitle(listing.kind.glyph(), telegramListingTitle(listing.title), titleAction = favoriteAction) {
        if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), tone = Tone.Warning)
        else if (listing.isOngoing(now)) StatusPill(stringResource(R.string.tg_ongoing), tone = Tone.Success)
        EventHeader(listing.start?.let { catalogEventTime(context, it, listing.end, catalogZone, weekday = true) }, listing.location, damascusNotes(listing))
        listing.start?.let { TelegramHijriCaption(it.atZone(catalogZone).toLocalDate()) }
    }
    val project = view.workspace.connection?.project
    if (saved && !unpublished && project != null && event && listing.start?.isAfter(now) == true) {
        if (view.demo) Text(stringResource(R.string.tg_demo_reminder_hint), style = MaterialTheme.typography.bodySmall)
        val offset = remember(preferenceVersion, project, listing.id) { preferences.reminders(project)[listing.id] }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPreference() }
        TelegramReminderChoice(stringResource(R.string.tg_event_reminder), offset, listing.start, now) { minutes ->
            preferences.reminder(project, listing.id, minutes)
            onPreference()
            if (minutes != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (offset != null) BlockedNotifications(listOf(reminderChannel), preferenceVersion)
    }
    if (listing.description.isNotBlank()) {
        ExpandableText(listing.description)
        val links = remember(listing.description) {
            Regex("https://[^\\s<>]+").findAll(listing.description).map { it.value.trimEnd('.', ',', ')', '…') }
                .filter(::validHttps).distinct().take(6).toList()
        }
        for (link in links) TextButton(onClick = { open(link) }) { Text(link, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    val labels = categories.filter { it.id in listing.categoryIds }.joinToString { it.name }
    val facts = listOf(
        Triple(Glyph.TAG, R.string.tg_category, labels),
        Triple(Glyph.SERVICES, R.string.tg_service_type, listing.serviceType?.let { stringResource(it.labelId()) }.orEmpty()),
        Triple(Glyph.SERVICES, R.string.tg_service_note, listing.serviceTypeNote),
        Triple(Glyph.USER, R.string.tg_speaker, listing.speaker),
        Triple(Glyph.INFO, R.string.tg_topic, listing.topic),
        Triple(Glyph.INFO, R.string.tg_price, if (listing.price.isBlank()) "" else technicalText("${listing.price} ${listing.currency}"))
    ).filter { it.third.isNotBlank() }
    if (facts.isNotEmpty()) GroupCard(title = stringResource(R.string.tg_listing_info)) {
        for ((glyph, caption, value) in facts) InfoRow(glyph, stringResource(caption), value)
    }
    listing.hours?.let { hours ->
        val locale = LocalConfiguration.current.locales[0]
        val zone = if (hours.zone == "Asia/Damascus") catalogZone else ZoneId.of(hours.zone)
        GroupCard(title = stringResource(R.string.tg_service_hours)) {
            GroupCardBody {
                Text(if (hours.zone == "Asia/Damascus") stringResource(R.string.tg_damascus) else zone.getDisplayName(java.time.format.TextStyle.FULL, locale))
                val openNow = hours.isOpen(now)
                StatusPill(stringResource(if (openNow) R.string.tg_open_now else R.string.tg_closed_now), tone = if (openNow) Tone.Success else Tone.Neutral)
                WeeklyHoursTable(hours.byDay(), now.atZone(zone).dayOfWeek)
            }
        }
    }
    listing.mapPin?.let { pin ->
        fun directions() {
            val coordinates = "${pin.latitudeText},${pin.longitudeText}"
            val geo = "geo:$coordinates?q=" + Uri.encode("$coordinates(${listing.location.ifBlank { listing.title }})", ",")
            launch(Intent(Intent.ACTION_VIEW, Uri.parse(geo)), Intent(Intent.ACTION_VIEW, Uri.parse(pin.link)))
        }
        ListingMap(pin, view.demo, load, open, onDirections = ::directions, place = listing.location.ifBlank { listing.title })
        TextButton(onClick = { copy("${pin.latitudeText}, ${pin.longitudeText}") }) { Text(stringResource(R.string.tg_copy_coordinates)) }
    }
    val links = listOf(listing.online to R.string.tg_online_link, listing.pdf to R.string.tg_pdf_link)
        .filter { it.first.isNotBlank() }
    if (listing.contactLinks.isNotEmpty() || links.isNotEmpty() || listing.location.isNotBlank()) {
        GroupCard {
            for (link in listing.contactLinks) {
                val (glyph, action) = when {
                    link.startsWith("tel:") -> Glyph.PHONE to R.string.call
                    link.startsWith("mailto:") -> Glyph.MAIL to R.string.email
                    else -> Glyph.LINK to R.string.tg_contact
                }
                ActionRow(glyph, stringResource(action), subtitle = technicalText(link.substringAfter(':').removePrefix("//"))) { open(link) }
            }
            for ((link, title) in links) ActionRow(Glyph.LINK, stringResource(title)) { open(link) }
            if (listing.location.isNotBlank()) ActionRow(Glyph.COPY, stringResource(R.string.tg_copy_address)) { copy(listing.location) }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val time = listing.start?.let { catalogEventTime(context, it, listing.end, catalogZone, dayOnOwnLine = false) + " · " + stringResource(R.string.tg_damascus) }.orEmpty()
        QuickAction(Glyph.SHARE, stringResource(R.string.share)) {
            share(listOf(listing.title, time, listing.location, listing.mapPin?.link.orEmpty())
                .filter(String::isNotBlank).joinToString("\n"))
        }
        if (event && listing.start != null) QuickAction(Glyph.EVENTS, stringResource(R.string.add_calendar)) {
            launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, listing.title)
                .putExtra(CalendarContract.Events.DESCRIPTION, listOf(listing.description, listing.online).filter(String::isNotBlank).joinToString("\n\n"))
                .putExtra(CalendarContract.Events.EVENT_LOCATION, listing.location)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, listing.start.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (listing.end ?: listing.start.plusSeconds(3600)).toEpochMilli()), null)
        }
    }
    if (!unpublished && !event) OutlinedButton(enabled = !view.busy, onClick = onBookmark) {
        Text(stringResource(if (saved) R.string.tg_remove_bookmark else R.string.tg_bookmark))
    }
    if (canEdit) {
        FilledTonalButton(enabled = !view.busy, onClick = onEdit) { Text(stringResource(R.string.edit)) }
        OutlinedButton(enabled = !view.busy, onClick = onDuplicate) { Text(stringResource(R.string.tg_duplicate)) }
        ActionRow(Glyph.TRASH, stringResource(R.string.tg_remove), destructive = true, reason = busyReason(view), onClick = onRemove)
    }
}
