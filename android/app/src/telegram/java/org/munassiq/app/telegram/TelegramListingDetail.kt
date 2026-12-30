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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    val pin = listing.mapPin
    fun directions() {
        val target = pin ?: return
        val coordinates = "${target.latitudeText},${target.longitudeText}"
        val geo = "geo:$coordinates?q=" + Uri.encode("$coordinates(${listing.location.ifBlank { listing.title }})", ",")
        launch(Intent(Intent.ACTION_VIEW, Uri.parse(geo)), Intent(Intent.ACTION_VIEW, Uri.parse(target.link)))
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppGlyph(listing.kind.glyph(), Modifier.size(22.dp))
                Text(telegramListingTitle(listing.title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                if (!unpublished) ListingFavorite(saved, !view.busy, onBookmark, inHeader = true)
            }
            if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), tone = Tone.Warning)
            else if (listing.isOngoing(now)) StatusPill(stringResource(R.string.tg_ongoing), tone = Tone.Success)
            EventHeader(listing.start?.let { catalogEventTime(context, it, listing.end, catalogZone, weekday = true) }, listing.location, damascusNotes(listing))
            listing.start?.let { TelegramHijriCaption(it.atZone(catalogZone).toLocalDate()) }
        }
    }
    val start = listing.start
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (pin != null) QuickAction(Glyph.MAP, stringResource(R.string.tg_directions), onClick = ::directions)
        ListingAction(Glyph.SHARE, stringResource(R.string.share)) {
            val time = start?.let {
                catalogEventTime(context, it, listing.end, catalogZone, dayOnOwnLine = false) +
                    " · " + context.getString(R.string.tg_damascus)
            }.orEmpty()
            share(listOf(listing.title, time, listing.location, pin?.link.orEmpty()).filter(String::isNotBlank).joinToString("\n"))
        }
        if (event && start != null) ListingAction(Glyph.EVENTS, stringResource(R.string.add_calendar)) {
            launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, listing.title)
                .putExtra(CalendarContract.Events.DESCRIPTION, listOf(listing.description, listing.online).filter(String::isNotBlank).joinToString("\n\n"))
                .putExtra(CalendarContract.Events.EVENT_LOCATION, listing.location)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (listing.end ?: start.plusSeconds(3600)).toEpochMilli()), null)
        }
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
    if (listing.description.isNotBlank()) ExpandableText(listing.description)
    val descriptionLinks = remember(listing.description) {
        Regex("https://[^\\s<>]+").findAll(listing.description).map { it.value.trimEnd('.', ',', ')', '…') }
            .filter(::validHttps).distinct().take(6).toList()
    }
    val labels = categories.filter { it.id in listing.categoryIds }.joinToString { it.name }
    val facts = listOf(
        R.string.tg_category to labels,
        R.string.tg_service_type to listing.serviceType?.let { stringResource(it.labelId()) }.orEmpty(),
        R.string.tg_service_note to listing.serviceTypeNote,
        R.string.tg_speaker to listing.speaker,
        R.string.tg_topic to listing.topic,
        R.string.tg_price to if (listing.price.isBlank()) "" else technicalText("${listing.price} ${listing.currency}")
    ).filter { it.second.isNotBlank() }
    if (facts.isNotEmpty()) GroupCard(title = stringResource(R.string.tg_listing_info)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((caption, value) in facts) Column {
                Text(stringResource(caption), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        }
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
    if (pin != null || listing.location.isNotBlank()) GroupCard(title = stringResource(R.string.tg_place)) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (pin != null) 12.dp else 0.dp)) {
            if (pin != null) ListingMap(pin, view.demo, load, open, onDirections = ::directions, place = listing.location.ifBlank { listing.title })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (listing.location.isNotBlank()) TextButton(onClick = { copy(listing.location) }) {
                    Text(stringResource(R.string.tg_copy_address))
                }
                if (pin != null) TextButton(onClick = { copy("${pin.latitudeText}, ${pin.longitudeText}") }) {
                    Text(stringResource(R.string.tg_copy_coordinates))
                }
            }
        }
    }
    val links = listOf(listing.online to R.string.tg_online_link, listing.pdf to R.string.tg_pdf_link)
        .filter { it.first.isNotBlank() }
    val extraLinks = descriptionLinks - (listing.contactLinks + links.map { it.first } + listing.registration)
    if (listing.contactLinks.isNotEmpty() || links.isNotEmpty() || extraLinks.isNotEmpty()) {
        GroupCard(title = stringResource(R.string.tg_contact_and_links)) {
            listing.contactLinks.forEachIndexed { index, link ->
                if (index > 0) RowDivider()
                val (glyph, action) = when {
                    link.startsWith("tel:") -> Glyph.PHONE to R.string.call
                    link.startsWith("mailto:") -> Glyph.MAIL to R.string.email
                    else -> Glyph.LINK to R.string.tg_contact
                }
                ActionRow(glyph, stringResource(action), subtitle = technicalText(link.substringAfter(':').removePrefix("//"))) { open(link) }
            }
            links.forEachIndexed { index, (link, title) ->
                if (index > 0 || listing.contactLinks.isNotEmpty()) RowDivider()
                ActionRow(Glyph.LINK, stringResource(title)) { open(link) }
            }
            extraLinks.forEachIndexed { index, link ->
                if (index > 0 || links.isNotEmpty() || listing.contactLinks.isNotEmpty()) RowDivider()
                TextButton(onClick = { open(link) }, modifier = Modifier.fillMaxWidth()) {
                    Text(link, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    if (canEdit) GroupCard(title = stringResource(R.string.tg_admin_tools)) {
        ActionRow(Glyph.EDIT, stringResource(R.string.edit), reason = busyReason(view), onClick = onEdit)
        RowDivider()
        ActionRow(Glyph.COPY, stringResource(R.string.tg_duplicate), reason = busyReason(view), onClick = onDuplicate)
        RowDivider()
        ActionRow(Glyph.TRASH, stringResource(R.string.tg_remove), destructive = true, reason = busyReason(view), onClick = onRemove)
    }
}

@Composable
private fun ListingAction(glyph: Glyph, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        AppGlyph(glyph, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
