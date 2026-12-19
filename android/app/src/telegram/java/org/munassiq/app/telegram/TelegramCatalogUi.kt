package org.munassiq.app.telegram

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.text.Collator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TelegramCatalogList(
    view: TelegramView, kind: ListingKind, turn: Turn?, now: Instant, trusted: Boolean, draft: Draft?,
    archiveDelay: Int, archiveVisible: Boolean, onArchive: (Boolean) -> Unit, preferenceVersion: Int,
    onRefresh: () -> Unit, onDetails: (String) -> Unit, onReview: () -> Unit,
    onVerify: () -> Unit, onAbandon: () -> Unit
) {
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var filter by rememberSaveable(kind) { mutableStateOf("all") }
    var category by rememberSaveable(kind) { mutableStateOf("") }
    var hasMap by rememberSaveable(kind) { mutableStateOf(false) }
    var savedOnly by rememberSaveable(kind) { mutableStateOf(false) }
    val workspace = view.workspace
    val current = workspace.published
    val today = now.atZone(catalogZone).toLocalDate()
    val bucket = now.epochSecond / 30
    val shown = remember(current, draft, kind) {
        val all = current?.listings.orEmpty().associateBy(Listing::id).toMutableMap()
        draft?.changes?.forEach { (id, value) -> if (value == null) all.remove(id) else all[id] = value }
        all.values.filter { it.kind == kind }
    }
    val visible = remember(shown, filter, category, hasMap, savedOnly, workspace.bookmarks, bucket,
        archiveDelay, archiveVisible, query, preferenceVersion) {
        val key = catalogSearchKey(query)
        val collator = Collator.getInstance(Locale.forLanguageTag("ar"))
        val sortTitle = Comparator<Listing> { first, second ->
            collator.compare(first.title, second.title).takeIf { it != 0 } ?: first.id.compareTo(second.id)
        }
        shown.filter { entry ->
            val date = entry.start?.atZone(catalogZone)?.toLocalDate()
            val archive = archiveAt(entry, archiveDelay)?.let { it <= now } == true
            (kind != ListingKind.EVENT || archive == archiveVisible) &&
                (!hasMap || entry.mapPin != null) && (!savedOnly || entry.id in workspace.bookmarks) &&
                (category.isBlank() || category in entry.categoryIds) &&
                (filter == "all" || date != null && if (filter == "today") date == today else sameCatalogWeek(date, today)) &&
                (key.isEmpty() || listOf(entry.title, entry.description, entry.location, entry.speaker, entry.topic)
                    .any { catalogSearchKey(it).contains(key) })
        }.sortedWith(when {
            kind == ListingKind.SERVICE -> sortTitle
            archiveVisible -> compareByDescending<Listing> { it.end ?: it.start }.then(sortTitle)
            else -> compareBy<Listing> { it.start }.then(sortTitle)
        })
    }
    val offline = view.error == Problem.CONNECTION && current != null
    val pending = workspace.attempt != null || workspace.move != null
    PullToRefreshBox(isRefreshing = view.busy && !view.demo, onRefresh = onRefresh,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (offline) item {
                val date = workspace.refreshed?.let { telegramDate(it) } ?: current?.let { telegramDate(it.published) }.orEmpty()
                InlineBanner(stringResource(R.string.tg_saved_copy, date), Tone.Info, actionLabel = stringResource(R.string.retry),
                    onAction = onRefresh, live = true)
            }
            if (pending) item {
                InlineBanner(stringResource(R.string.tg_uncertain), Tone.Warning,
                    actionLabel = stringResource(R.string.tg_verify).takeUnless { view.busy }, onAction = onVerify, live = true)
                if (current == null && workspace.attempt?.commitStarted == false && !view.busy)
                    TextButton(onClick = onAbandon) { Text(stringResource(R.string.tg_abandon)) }
            }
            if (workspace.connection?.actor != null && current != null) stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val actor = workspace.connection.actor
                        val assigned = turn?.let { current.editorName(it.editor) }
                        val turnLine = when {
                            !trusted -> stringResource(R.string.tg_turn_unknown)
                            turn == null || assigned == null -> stringResource(R.string.tg_no_turn)
                            else -> stringResource(R.string.tg_active_turn, assigned, telegramDate(turn.until))
                        }
                        StatusPill(turnLine, if (actor == turn?.editor) Tone.Success else Tone.Neutral)
                        if (trusted && actor == turn?.editor && turn != null && Duration.between(now, turn.until).toMinutes() < 10)
                            Text(stringResource(R.string.tg_turn_ends_soon), style = MaterialTheme.typography.labelMedium)
                        if (trusted && actor != turn?.editor) current.rota.next(now, actor)?.let { next ->
                            Text(stringResource(R.string.tg_next_turn, current.editorName(next.editor).orEmpty(), telegramDate(next.from)),
                                style = MaterialTheme.typography.labelMedium)
                        }
                        if (draft != null) TextButton(onClick = onReview) {
                            Text(stringResource(R.string.tg_review_draft, draft.changes.size))
                        }
                    }
                }
            }
            if (current != null) {
                item {
                    if (!offline) StatusPill(stringResource(R.string.tg_verified), Tone.Success, glyph = "check")
                    val refreshTime = workspace.refreshed?.let { telegramDate(it) }.orEmpty()
                    if (refreshTime.isNotEmpty()) {
                        val minutes = Duration.between(workspace.refreshed, now).toMinutes().coerceAtLeast(0)
                        Text(if (minutes < 60) stringResource(R.string.tg_updated_minutes, minutes)
                            else stringResource(R.string.tg_last_refresh, refreshTime), style = MaterialTheme.typography.labelSmall)
                    }
                    SectionHeader(stringResource(if (kind == ListingKind.EVENT) R.string.tg_events_title else R.string.tg_services_title))
                    Text(stringResource(R.string.tg_results_count, visible.size), style = MaterialTheme.typography.labelMedium)
                    CatalogSearch(query) { query = it }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (kind == ListingKind.EVENT) {
                            FilterChip(archiveVisible, { onArchive(!archiveVisible); filter = "all" }, { Text(stringResource(R.string.archive)) })
                            if (!archiveVisible) {
                                FilterChip(filter == "today", { filter = if (filter == "today") "all" else "today" },
                                    { Text(stringResource(R.string.tg_today)) })
                                FilterChip(filter == "week", { filter = if (filter == "week") "all" else "week" },
                                    { Text(stringResource(R.string.tg_this_week)) })
                            }
                        }
                        FilterChip(hasMap, { hasMap = !hasMap }, { Text(stringResource(R.string.tg_has_map)) })
                        FilterChip(savedOnly, { savedOnly = !savedOnly }, { Text(stringResource(R.string.tg_saved)) })
                    }
                    if (current.categories.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_category),
                        listOf("" to stringResource(R.string.tg_all_categories)) + current.categories.map { it.id to it.name }, category) { category = it }
                }
                if (visible.isEmpty()) item {
                    EmptyState(kind.glyph(), stringResource(R.string.empty), body = stringResource(R.string.tg_empty_list_hint))
                }
                if (kind == ListingKind.EVENT) {
                    for ((date, entries) in visible.groupBy { it.start?.atZone(catalogZone)?.toLocalDate() }) {
                        if (date != null) item(key = "date:$date") { SectionHeader(telegramDay(date)) }
                        items(entries, key = { "listing:" + it.id }) { listing ->
                            ListingCard(listing, now, listing.id in workspace.bookmarks,
                                draft?.changes?.containsKey(listing.id) == true) { onDetails(listing.id) }
                        }
                    }
                } else items(visible, key = { "listing:" + it.id }) { listing ->
                    ListingCard(listing, now, listing.id in workspace.bookmarks,
                        draft?.changes?.containsKey(listing.id) == true) { onDetails(listing.id) }
                }
            } else if (!pending) item {
                EmptyState("alert", stringResource(R.string.tg_empty), actionLabel = stringResource(R.string.tg_refresh), onAction = onRefresh)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListingCard(listing: Listing, now: Instant, saved: Boolean, unpublished: Boolean, open: () -> Unit) {
    CatalogCard(onClick = open) {
        Text(listing.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (listing.location.isNotBlank()) InfoLine("map", listing.location)
        listing.start?.let { InfoLine("clock", telegramDate(it)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (listing.kind == ListingKind.EVENT) listing.start?.let { StatusPill(telegramDay(it.atZone(catalogZone).toLocalDate(), true)) }
            if (listing.kind == ListingKind.EVENT && listing.start?.let { it <= now } == true && listing.end?.let { it > now } == true)
                StatusPill(stringResource(R.string.tg_ongoing), Tone.Success)
            if (listing.hours?.isOpen(now) == true) StatusPill(stringResource(R.string.tg_open_now), Tone.Success)
            if (saved) StatusPill(stringResource(R.string.tg_saved))
            if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), Tone.Warning)
        }
    }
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
    CatalogDetailTitle(listing.kind.glyph(), listing.title) {
        if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), Tone.Warning)
    }
    if (listing.description.isNotBlank()) {
        var expanded by rememberSaveable(listing.id) { mutableStateOf(false) }
        val body = if (expanded || listing.description.length <= 420) listing.description else listing.description.take(420).trimEnd() + "…"
        SelectionContainer { Text(body) }
        if (listing.description.length > 420) TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.tg_read_less else R.string.tg_read_more))
        }
        val links = remember(listing.description, body.length) {
            Regex("https://[^\\s<>]+").findAll(listing.description).filter { it.range.last < body.length - 1 || body == listing.description }
                .map { it.value.trimEnd('.', ',', ')', '…') }
                .filter(::validHttps).distinct().take(6).toList()
        }
        for (link in links) TextButton(onClick = { open(link) }) { Text(link, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    val labels = categories.filter { it.id in listing.categoryIds }.joinToString { it.name }
    GroupCard(stringResource(R.string.tg_listing_info)) {
        listing.start?.let { InfoRow("clock", stringResource(R.string.tg_starts), telegramDate(it)) }
        listing.end?.let { InfoRow("clock", stringResource(R.string.tg_ends), telegramDate(it)) }
        if (listing.start != null) {
            InfoRow("clock", stringResource(R.string.tg_timezone), stringResource(R.string.tg_damascus))
            val localZone = ZoneId.systemDefault()
            if (localZone.rules.getOffset(listing.start) != catalogZone ||
                listing.end?.let { localZone.rules.getOffset(it) != catalogZone } == true)
                InfoRow("clock", stringResource(R.string.your_local_time), listOfNotNull(listing.start, listing.end)
                    .joinToString(" – ") { instant -> formatTelegramDate(instant, localZone, context.resources.configuration.locales[0]) })
        }
        if (listing.location.isNotBlank()) InfoRow("map", stringResource(R.string.tg_place), listing.location)
        if (labels.isNotBlank()) InfoRow("tag", stringResource(R.string.tg_category), labels)
        listing.serviceType?.let { InfoRow("services", stringResource(R.string.tg_service_type), stringResource(it.labelId())) }
        if (listing.serviceTypeNote.isNotBlank()) InfoRow("services", stringResource(R.string.tg_service_note), listing.serviceTypeNote)
        if (listing.speaker.isNotBlank()) InfoRow("profile", stringResource(R.string.tg_speaker), listing.speaker)
        if (listing.topic.isNotBlank()) InfoRow("info", stringResource(R.string.tg_topic), listing.topic)
        if (listing.price.isNotBlank()) InfoRow("info", stringResource(R.string.tg_price), "${listing.price} ${listing.currency}")
        listing.hours?.let { hours ->
            InfoRow("clock", stringResource(R.string.tg_service_hours), hours.zone)
            val locale = context.resources.configuration.locales[0]
            for ((day, windows) in hours.weekly.toSortedMap()) if (windows.isNotEmpty()) InfoRow("clock",
                day.getDisplayName(java.time.format.TextStyle.FULL, locale), windows.joinToString { "${clockMinutes(it.start)}–${clockMinutes(it.end)}" })
            StatusPill(stringResource(if (hours.isOpen(now)) R.string.tg_open_now else R.string.tg_closed_now), Tone.Info,
                Modifier.padding(12.dp))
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
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (link in listing.contactLinks) {
            val action = when { link.startsWith("tel:") -> R.string.call; link.startsWith("mailto:") -> R.string.email; else -> R.string.tg_contact }
            TextButton(onClick = { open(link) }) { Text(stringResource(action) + " · " + link.substringAfter(':').removePrefix("//")) }
        }
        for ((link, label) in listOf(listing.online to R.string.tg_online_link, listing.registration to R.string.tg_registration_link,
            listing.pdf to R.string.tg_pdf_link)) if (link.isNotBlank()) TextButton(onClick = { open(link) }) { Text(stringResource(label)) }
        if (listing.location.isNotBlank()) TextButton(onClick = { copy(listing.location) }) { Text(stringResource(R.string.tg_copy_address)) }
        val time = listing.start?.let { telegramDate(it) + " · " + stringResource(R.string.tg_damascus) }.orEmpty()
        TextButton(onClick = { share(listOf(listing.title, time, listing.location, listing.mapPin?.link.orEmpty()).filter(String::isNotBlank).joinToString("\n")) }) {
            Text(stringResource(R.string.share))
        }
        if (listing.kind == ListingKind.EVENT && listing.start != null) {
            TextButton(onClick = {
                launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, listing.title)
                    .putExtra(CalendarContract.Events.DESCRIPTION, listing.description)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, listing.location)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, listing.start.toEpochMilli())
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (listing.end ?: listing.start.plusSeconds(3600)).toEpochMilli()), null)
            }) { Text(stringResource(R.string.add_calendar)) }
        }
    }
    if (!unpublished) OutlinedButton(enabled = !view.busy, onClick = onBookmark) {
        Text(stringResource(if (saved) R.string.tg_remove_bookmark else R.string.tg_bookmark))
    }
    val project = view.workspace.connection?.project
    if (saved && !view.demo && !unpublished && project != null && listing.kind == ListingKind.EVENT &&
        listing.start?.isAfter(now) == true) {
        val offset = remember(preferenceVersion, project, listing.id) { preferences.reminders(project)[listing.id] }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPreference() }
        TelegramChoice(stringResource(R.string.tg_event_reminder), listOf("0" to stringResource(R.string.tg_disabled)) +
            listOf(15, 30, 60, 1440).map { it.toString() to stringResource(R.string.tg_minutes_before, it) },
            (offset ?: 0).toString()) { key ->
            val minutes = key.toInt().takeIf { it != 0 }
            preferences.reminder(project, listing.id, minutes)
            onPreference()
            if (minutes != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    if (canEdit) {
        FilledTonalButton(enabled = !view.busy, onClick = onEdit) { Text(stringResource(R.string.edit)) }
        OutlinedButton(enabled = !view.busy, onClick = onDuplicate) { Text(stringResource(R.string.tg_duplicate)) }
        if (!view.busy) ActionRow("trash", stringResource(R.string.tg_remove), destructive = true, onClick = onRemove)
    }
}

@Composable
internal fun TelegramDraftReview(draft: Draft, snapshot: Snapshot, canPublish: Boolean, idle: Boolean,
                                 onPublish: (String) -> Unit, onResolve: (Boolean) -> Unit) {
    val stale = draft.base != snapshot.id
    val published = snapshot.listings.associateBy(Listing::id)
    val removed = draft.changes.count { it.value == null }
    val added = draft.changes.count { it.value != null && it.key !in published }
    val changed = draft.changes.size - removed - added
    val summary = stringResource(R.string.tg_change_counts, added, changed, removed)
    SectionHeader(summary)
    if (stale) InlineBanner(stringResource(R.string.tg_conflict), Tone.Warning)
    for ((id, local) in draft.changes) {
        val remote = published[id]
        var expanded by rememberSaveable(id) { mutableStateOf(false) }
        CatalogCard {
            Text(local?.title ?: remote?.title ?: id, style = MaterialTheme.typography.titleMedium)
            StatusPill(stringResource(if (local == null) R.string.tg_removed else if (remote == null) R.string.tg_added else R.string.tg_edited))
            TextButton(onClick = { expanded = !expanded }) { Text(stringResource(if (expanded) R.string.tg_read_less else R.string.tg_compare)) }
            if (expanded) for ((label, value) in listOf(R.string.tg_yours to local, R.string.tg_current_version to remote)) {
                SectionHeader(stringResource(label))
                if (value == null) Text(stringResource(R.string.tg_no_entry)) else {
                    val other = if (value == local) remote else local
                    fun mark(changedField: Boolean) = if (changedField) "• " else ""
                    Text(mark(value.title != other?.title) + value.title)
                    Text(mark(value.description != other?.description) + value.description)
                    if (value.location.isNotBlank()) Text(mark(value.location != other?.location) + value.location)
                    value.start?.let { Text(mark(it != other?.start) + telegramDate(it)) }
                    value.end?.let { Text(mark(it != other?.end) + telegramDate(it)) }
                    value.mapPin?.let { Text(mark(it != other?.mapPin) + it.link) }
                    value.contactLinks.forEach { Text(mark(value.contactLinks != other?.contactLinks) + it) }
                    if (value.copy(title = "", description = "", location = "", start = null, end = null,
                            contact = "", contacts = emptyList(), mapPin = null).hasExtendedFields) {
                        Text(listOf(value.speaker, value.topic, value.serviceTypeNote, value.price, value.currency,
                            value.online, value.registration, value.pdf).filter(String::isNotBlank).joinToString(" · "))
                    }
                }
            }
        }
    }
    if (stale) OutlinedButton(enabled = idle, onClick = { onResolve(true) }) { Text(stringResource(R.string.tg_reapply)) }
    else {
        val formatChange = snapshot.schema < catalogSchema && draft.changes.values.any { it?.hasExtendedFields == true }
        val mapChange = snapshot.schema == 1 && draft.changes.values.any { it?.mapPin != null }
        val message = stringResource(R.string.tg_publish_question) + "\n" + summary +
            if (formatChange || mapChange) "\n\n" + stringResource(R.string.tg_confirm_updated) else ""
        ProgressButton(stringResource(R.string.tg_publish), { onPublish(message) }, enabled = canPublish, busy = !idle)
    }
    TextButton(enabled = idle, onClick = { onResolve(false) }) { Text(stringResource(R.string.tg_discard)) }
}

@Composable
internal fun telegramDate(value: Instant): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    val date = formatTelegramDate(value, catalogZone, locale)
    return if (LocalTelegramHijri.current) date + hijriCaption(value.atZone(catalogZone).toLocalDate(), locale) else date
}

private fun formatTelegramDate(value: Instant, zone: ZoneId, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        .withDecimalStyle(DecimalStyle.STANDARD).format(value.atZone(zone))

@Composable
private fun telegramDay(date: LocalDate, short: Boolean = false): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    val format = DateTimeFormatter.ofPattern(if (short) "d MMM" else "EEEE، d MMM", locale).withDecimalStyle(DecimalStyle.STANDARD)
    val value = format.format(date)
    return if (LocalTelegramHijri.current) value + hijriCaption(date, locale) else value
}

private fun hijriCaption(date: LocalDate, locale: Locale): String = runCatching {
    " · " + DateTimeFormatter.ofPattern("d MMM yyyy G", locale).withDecimalStyle(DecimalStyle.STANDARD).format(HijrahDate.from(date))
}.getOrDefault("")

internal fun ServiceType.labelId() = when (this) {
    ServiceType.CLINIC -> R.string.tg_clinic
    ServiceType.CONTACT -> R.string.tg_contact_person
    ServiceType.AT_PLACE -> R.string.tg_at_place
    ServiceType.OTHER -> R.string.tg_other
}
