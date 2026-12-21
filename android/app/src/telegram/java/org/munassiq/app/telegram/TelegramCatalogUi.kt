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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.text.Collator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TelegramCatalogList(
    view: TelegramView, kind: ListingKind, turn: Turn?, now: Instant, trusted: Boolean, draft: Draft?,
    archiveDelay: Int, archiveVisible: Boolean, onArchive: (Boolean) -> Unit, preferenceVersion: Int,
    onRefresh: () -> Unit, onDetails: (String) -> Unit, onBookmark: (String) -> Unit, onReview: () -> Unit,
    onVerify: () -> Unit, onAbandon: () -> Unit, onNewListing: (() -> Unit)?, canCreateDraft: Boolean
) {
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var filter by rememberSaveable(kind) { mutableStateOf("all") }
    var category by rememberSaveable(kind) { mutableStateOf("") }
    var hasMap by rememberSaveable(kind) { mutableStateOf(false) }
    var savedOnly by rememberSaveable(kind) { mutableStateOf(false) }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val workspace = view.workspace
    val current = workspace.published
    val today = now.atZone(catalogZone).toLocalDate()
    val shown = remember(current, draft, kind) {
        val all = current?.listings.orEmpty().associateBy(Listing::id).toMutableMap()
        draft?.changes?.forEach { (id, value) -> if (value == null) all.remove(id) else all[id] = value }
        all.values.filter { it.kind == kind }
    }
    val matches = remember(shown, filter, category, hasMap, savedOnly, workspace.bookmarks, today,
        archiveVisible, query, preferenceVersion) {
        val key = catalogSearchKey(query)
        val collator = Collator.getInstance(Locale.forLanguageTag("ar"))
        val sortTitle = Comparator<Listing> { first, second ->
            collator.compare(first.title, second.title).takeIf { it != 0 } ?: first.id.compareTo(second.id)
        }
        shown.filter { entry ->
            val date = entry.start?.atZone(catalogZone)?.toLocalDate()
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
    val visible = if (kind == ListingKind.EVENT) matches.filter {
        (archiveAt(it, archiveDelay)?.let { boundary -> boundary <= now } == true) == archiveVisible
    } else matches
    val filterCount = listOf(filter != "all", category.isNotBlank(), hasMap, savedOnly,
        kind == ListingKind.EVENT && archiveVisible).count { it }
    fun clearFilters() {
        filter = "all"; category = ""; hasMap = false; savedOnly = false
        if (kind == ListingKind.EVENT && archiveVisible) onArchive(false)
    }
    val refreshLabel = stringResource(R.string.tg_kb_refresh)
    val offline = view.error == Problem.CONNECTION && current != null
    val pending = workspace.attempt != null || workspace.move != null
    PullToRefreshBox(isRefreshing = view.refreshing, onRefresh = onRefresh,
        modifier = Modifier.widthIn(max = CatalogWidth).fillMaxSize().semantics {
            customActions = listOf(CustomAccessibilityAction(refreshLabel) { onRefresh(); true })
        }) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = CatalogGutter), state = listState,
            contentPadding = PaddingValues(vertical = CatalogGap), verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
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
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!offline) {
                            val refreshed = workspace.refreshed
                            val minutes = refreshed?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) }
                            val time = when {
                                minutes == null -> null
                                minutes == 0L -> stringResource(R.string.tg_just_now)
                                minutes < 60 -> pluralStringResource(R.plurals.tg_minutes_ago, minutes.toInt(), minutes)
                                else -> telegramDate(refreshed!!)
                            }
                            Text(if (time == null) stringResource(R.string.tg_verified)
                                else stringResource(R.string.tg_verified_at, time),
                                style = MaterialTheme.typography.labelMedium, color = toneContent(Tone.Success))
                        }
                        CatalogSearch(query) { query = it }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { filtersOpen = true }) {
                                AppGlyph("filter", Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (filterCount == 0) stringResource(R.string.tg_filters)
                                    else stringResource(R.string.tg_filters_count, filterCount))
                            }
                            if (onNewListing != null) {
                                Button(onClick = onNewListing, enabled = canCreateDraft && !view.busy,
                                    modifier = Modifier.testTag(telegramNewListingTag)) {
                                    AppGlyph("plus", Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(kind.newLabel()))
                                }
                            }
                            if (filterCount > 0) TextButton(onClick = ::clearFilters) {
                                Text(stringResource(R.string.tg_clear_filters))
                            }
                        }
                        Text(pluralStringResource(R.plurals.tg_listing_count, visible.size, visible.size),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (visible.isEmpty()) item {
                    EmptyState(kind.glyph(), stringResource(R.string.empty), body = stringResource(R.string.tg_empty_list_hint),
                        actionLabel = stringResource(R.string.tg_clear_filters).takeIf { filterCount > 0 },
                        onAction = ::clearFilters)
                }
                if (kind == ListingKind.EVENT) {
                    for ((date, entries) in visible.groupBy { it.start?.atZone(catalogZone)?.toLocalDate() }) {
                        if (date != null) item(key = "date:$date") {
                            Column {
                                SectionHeader(telegramDay(date))
                                TelegramHijriCaption(date)
                            }
                        }
                        items(entries, key = { "listing:" + it.id }) { listing ->
                            val unpublished = draft?.changes?.containsKey(listing.id) == true
                            ListingCard(listing, listing.isOngoing(now), listing.hours?.isOpen(now) == true,
                                listing.id in workspace.bookmarks, unpublished, groupedDay = date != null,
                                bookmarkEnabled = !view.busy,
                                onBookmark = if (unpublished) null else ({ onBookmark(listing.id) })) { onDetails(listing.id) }
                        }
                    }
                } else items(visible, key = { "listing:" + it.id }) { listing ->
                    ListingCard(listing, false, listing.hours?.isOpen(now) == true,
                        listing.id in workspace.bookmarks, draft?.changes?.containsKey(listing.id) == true) {
                        onDetails(listing.id)
                    }
                }
            } else if (!pending) item {
                EmptyState("alert", stringResource(R.string.tg_empty), actionLabel = stringResource(R.string.tg_refresh), onAction = onRefresh)
            }
        }
    }
    if (filtersOpen && current != null) {
        ModalBottomSheet(onDismissRequest = { filtersOpen = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CatalogGutter),
                verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
                SectionHeader(stringResource(R.string.tg_filters))
                if (kind == ListingKind.EVENT) {
                    ToggleRow(stringResource(R.string.archive), archiveVisible) { onArchive(it); filter = "all" }
                    if (!archiveVisible) ChoiceChips(listOf(
                        "all" to stringResource(R.string.all), "today" to stringResource(R.string.tg_today),
                        "week" to stringResource(R.string.tg_this_week)), filter) { filter = it }
                }
                ToggleRow(stringResource(R.string.tg_has_map), hasMap) { hasMap = it }
                ToggleRow(stringResource(R.string.tg_saved), savedOnly) { savedOnly = it }
                if (current.categories.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_category),
                    listOf("" to stringResource(R.string.tg_all_categories)) +
                        current.categories.map { it.id to it.name }, category) { category = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = ::clearFilters) { Text(stringResource(R.string.tg_clear_filters)) }
                    Button(onClick = { filtersOpen = false }) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListingCard(listing: Listing, ongoing: Boolean, openNow: Boolean, saved: Boolean,
                         unpublished: Boolean, groupedDay: Boolean = false, bookmarkEnabled: Boolean = true,
                         onBookmark: (() -> Unit)? = null, open: () -> Unit) {
    CatalogCard(onClick = open) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(telegramListingTitle(listing.title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (onBookmark != null) ListingFavorite(saved, bookmarkEnabled, onBookmark)
        }
        if (listing.location.isNotBlank()) InfoLine("map", listing.location)
        listing.start?.let { start ->
            InfoLine("clock", telegramEventTime(start, listing.end, catalogZone, groupedDay), maxLines = Int.MAX_VALUE)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (ongoing)
                StatusPill(stringResource(R.string.tg_ongoing), Tone.Success)
            if (openNow) StatusPill(stringResource(R.string.tg_open_now), Tone.Success)
            if (saved && onBookmark == null) StatusPill(stringResource(R.string.tg_saved))
            if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), Tone.Warning)
        }
    }
}

@Composable
private fun ListingFavorite(saved: Boolean, enabled: Boolean, onBookmark: () -> Unit, inHeader: Boolean = false) {
    val action = stringResource(if (saved) R.string.tg_remove_bookmark else R.string.tg_bookmark)
    val scheme = MaterialTheme.colorScheme
    val color = if (inHeader) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val checkedColor = if (inHeader) color else scheme.primary
    IconToggleButton(checked = saved, onCheckedChange = { onBookmark() }, enabled = enabled,
        modifier = Modifier.semantics { contentDescription = action },
        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = color, checkedContentColor = checkedColor)) {
        AppGlyph(if (saved) "heart_filled" else "heart")
    }
}

internal fun Listing.isOngoing(now: Instant): Boolean =
    kind == ListingKind.EVENT && start?.let { it <= now } == true && end?.let { it > now } == true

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
    val favoriteAction: (@Composable () -> Unit)? = if (listing.kind == ListingKind.EVENT && !unpublished) ({
        ListingFavorite(saved, !view.busy, onBookmark, inHeader = true)
    }) else null
    CatalogDetailTitle(listing.kind.glyph(), telegramListingTitle(listing.title), titleAction = favoriteAction) {
        if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), Tone.Warning)
        listing.start?.let { TelegramHijriCaption(it.atZone(catalogZone).toLocalDate()) }
    }
    val project = view.workspace.connection?.project
    if (saved && !unpublished && project != null && listing.kind == ListingKind.EVENT &&
        listing.start?.isAfter(now) == true) {
        if (view.demo) Text(stringResource(R.string.tg_demo_reminder_hint), style = MaterialTheme.typography.bodySmall)
        val offset = remember(preferenceVersion, project, listing.id) { preferences.reminders(project)[listing.id] }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPreference() }
        TelegramChoice(stringResource(R.string.tg_event_reminder), listOf("0" to stringResource(R.string.tg_disabled)) +
            listOf(15, 30, 60, 1440).map {
                it.toString() to when (it) {
                    60 -> stringResource(R.string.tg_one_hour_before)
                    1440 -> stringResource(R.string.tg_one_day_before)
                    else -> pluralStringResource(R.plurals.tg_reminder_minutes, it, it)
                }
            },
            (offset ?: 0).toString()) { key ->
            val minutes = key.toInt().takeIf { it != 0 }
            preferences.reminder(project, listing.id, minutes)
            onPreference()
            if (minutes != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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
    if (listing.start != null || listing.end != null || listing.location.isNotBlank() || labels.isNotBlank() ||
        listing.serviceType != null || listing.serviceTypeNote.isNotBlank() || listing.speaker.isNotBlank() ||
        listing.topic.isNotBlank() || listing.price.isNotBlank()) GroupCard(stringResource(R.string.tg_listing_info)) {
        listing.start?.let { InfoRow("clock", stringResource(R.string.tg_starts), telegramDate(it)) }
        listing.end?.let { InfoRow("clock", stringResource(R.string.tg_ends), telegramDate(it)) }
        if (listing.start != null) {
            InfoRow("clock", stringResource(R.string.tg_timezone), stringResource(R.string.tg_damascus))
            val localZone = ZoneId.systemDefault()
            if (localZone.rules.getOffset(listing.start) != catalogZone ||
                listing.end?.let { localZone.rules.getOffset(it) != catalogZone } == true)
                InfoRow("clock", stringResource(R.string.your_local_time),
                    telegramEventTime(listing.start, listing.end, localZone, groupedDay = false))
        }
        if (listing.location.isNotBlank()) InfoRow("map", stringResource(R.string.tg_place), listing.location)
        if (labels.isNotBlank()) InfoRow("tag", stringResource(R.string.tg_category), labels)
        listing.serviceType?.let { InfoRow("services", stringResource(R.string.tg_service_type), stringResource(it.labelId())) }
        if (listing.serviceTypeNote.isNotBlank()) InfoRow("services", stringResource(R.string.tg_service_note), listing.serviceTypeNote)
        if (listing.speaker.isNotBlank()) InfoRow("profile", stringResource(R.string.tg_speaker), listing.speaker)
        if (listing.topic.isNotBlank()) InfoRow("info", stringResource(R.string.tg_topic), listing.topic)
        if (listing.price.isNotBlank()) InfoRow("info", stringResource(R.string.tg_price), technicalText("${listing.price} ${listing.currency}"))
    }
    listing.hours?.let { hours ->
        val locale = context.resources.configuration.locales[0]
        val zone = if (hours.zone == "Asia/Damascus") catalogZone else ZoneId.of(hours.zone)
        val today = now.atZone(zone).dayOfWeek
        val openNow = hours.isOpen(now)
        GroupCard(stringResource(R.string.tg_service_hours)) {
            GroupCardBody {
                Text(if (hours.zone == "Asia/Damascus") stringResource(R.string.tg_damascus) else zone.getDisplayName(java.time.format.TextStyle.FULL, locale))
                StatusPill(stringResource(if (openNow) R.string.tg_open_now else R.string.tg_closed_now),
                    if (openNow) Tone.Success else Tone.Neutral)
                for (offset in 0L..6L) {
                    val day = java.time.DayOfWeek.SATURDAY.plus(offset)
                    val windows = hours.weekly[day].orEmpty()
                    val label = day.getDisplayName(java.time.format.TextStyle.FULL, locale)
                    val time = if (windows.isEmpty()) stringResource(R.string.tg_closed_day) else
                        windows.joinToString { technicalText("${clockMinutes(it.start)}–${clockMinutes(it.end)}") }
                    Row(horizontalArrangement = Arrangement.spacedBy(CatalogGap)) {
                        Text(if (day == today) "$label · ${stringResource(R.string.tg_compact_today)}" else label,
                            Modifier.weight(1f), style = if (day == today) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                        Text(time, Modifier.weight(1.3f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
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
    if (listing.registration.isNotBlank()) Button(onClick = { open(listing.registration) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.tg_registration_action))
    }
    val links = listOf(listing.online to R.string.tg_online_link, listing.pdf to R.string.tg_pdf_link)
        .filter { it.first.isNotBlank() }
    if (listing.contactLinks.isNotEmpty() || links.isNotEmpty() || listing.location.isNotBlank()) {
        GroupCard {
            for (link in listing.contactLinks) {
                val (glyph, action) = when {
                    link.startsWith("tel:") -> "phone" to R.string.call
                    link.startsWith("mailto:") -> "mail" to R.string.email
                    else -> "link" to R.string.tg_contact
                }
                ActionRow(glyph, stringResource(action), subtitle = technicalText(link.substringAfter(':').removePrefix("//"))) { open(link) }
            }
            for ((link, title) in links) ActionRow("link", stringResource(title)) { open(link) }
            if (listing.location.isNotBlank()) ActionRow("copy", stringResource(R.string.tg_copy_address)) { copy(listing.location) }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val time = listing.start?.let { telegramDate(it) + " · " + stringResource(R.string.tg_damascus) }.orEmpty()
        QuickAction("share", stringResource(R.string.share)) {
            share(listOf(listing.title, time, listing.location, listing.mapPin?.link.orEmpty())
                .filter(String::isNotBlank).joinToString("\n"))
        }
        if (listing.kind == ListingKind.EVENT && listing.start != null) {
            QuickAction("events", stringResource(R.string.add_calendar), onClick = {
                launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, listing.title)
                    .putExtra(CalendarContract.Events.DESCRIPTION, listing.description)
                    .putExtra(CalendarContract.Events.EVENT_LOCATION, listing.location)
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, listing.start.toEpochMilli())
                    .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, (listing.end ?: listing.start.plusSeconds(3600)).toEpochMilli()), null)
            })
        }
    }
    if (!unpublished && listing.kind != ListingKind.EVENT) OutlinedButton(enabled = !view.busy, onClick = onBookmark) {
        Text(stringResource(if (saved) R.string.tg_remove_bookmark else R.string.tg_bookmark))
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
        key(id) {
            var showUnchanged by rememberSaveable { mutableStateOf(false) }
            val before = draftFields(remote, snapshot.categories)
            val after = draftFields(local, snapshot.categories)
            val fields = (before.keys + after.keys).distinct()
            val changes = fields.filter { before[it] != after[it] }
            val same = fields.filter { it !in changes }
            CatalogCard {
                Text(local?.title ?: remote?.title ?: id, style = MaterialTheme.typography.titleMedium)
                val tone = when { local == null -> Tone.Error; remote == null -> Tone.Success; else -> Tone.Info }
                StatusPill(stringResource(if (local == null) R.string.tg_removed else if (remote == null) R.string.tg_added else R.string.tg_edited), tone)
                for (field in changes) {
                    SectionHeader(stringResource(field))
                    Text(stringResource(R.string.tg_current_version), style = MaterialTheme.typography.labelMedium)
                    Text(before[field] ?: stringResource(R.string.tg_current_value_missing))
                    Text(stringResource(R.string.tg_yours), style = MaterialTheme.typography.labelMedium)
                    Text(after[field] ?: stringResource(R.string.tg_current_value_missing),
                        color = MaterialTheme.colorScheme.primary)
                }
                if (same.isNotEmpty()) TextButton(onClick = { showUnchanged = !showUnchanged }) {
                    Text(stringResource(if (showUnchanged) R.string.tg_read_less else R.string.tg_unchanged_fields))
                }
                if (showUnchanged) for (field in same) {
                    SectionHeader(stringResource(field))
                    before[field]?.let { Text(it) }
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
private fun draftFields(listing: Listing?, categories: List<Category>): Map<Int, String> {
    if (listing == null) return emptyMap()
    val locale = LocalContext.current.resources.configuration.locales[0]
    val hours = listing.hours?.let { hours ->
        val days = (0L..6L).map(java.time.DayOfWeek.SATURDAY::plus)
        listOf(hours.zone) + days.mapNotNull { day ->
            hours.weekly[day]?.takeIf { it.isNotEmpty() }?.let { ranges ->
                day.getDisplayName(java.time.format.TextStyle.FULL, locale) + " · " +
                    ranges.joinToString { technicalText("${clockMinutes(it.start)}–${clockMinutes(it.end)}") }
            }
        }
    }.orEmpty().joinToString("\n")
    return linkedMapOf(
        R.string.title to listing.title,
        R.string.description to listing.description,
        R.string.tg_place to listing.location,
        R.string.tg_starts to (listing.start?.let { telegramDate(it) } ?: ""),
        R.string.tg_ends to (listing.end?.let { telegramDate(it) } ?: ""),
        R.string.tg_pick_map to (listing.mapPin?.link?.let(::technicalText) ?: ""),
        R.string.tg_contacts to listing.contactLinks.joinToString("\n", transform = ::technicalText),
        R.string.tg_category to listing.categoryIds.map { id -> categories.firstOrNull { it.id == id }?.name ?: id }.sorted().joinToString(),
        R.string.tg_service_type to (listing.serviceType?.let { stringResource(it.labelId()) } ?: ""),
        R.string.tg_service_note to listing.serviceTypeNote,
        R.string.tg_service_hours to hours,
        R.string.tg_price to listOf(listing.price, listing.currency).filter(String::isNotBlank).joinToString(" "),
        R.string.tg_speaker to listing.speaker, R.string.tg_topic to listing.topic,
        R.string.tg_online_link to listing.online, R.string.tg_registration_link to listing.registration,
        R.string.tg_pdf_link to listing.pdf
    ).filterValues(String::isNotBlank)
}

@Composable
internal fun telegramDate(value: Instant): String =
    telegramEventTime(value, null, catalogZone, groupedDay = false, dateOnOwnLine = false)

@Composable
private fun telegramEventTime(
    start: Instant, end: Instant?, zone: ZoneId, groupedDay: Boolean, dateOnOwnLine: Boolean = true
): String {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    val use24Hour = android.text.format.DateFormat.is24HourFormat(context)
    val first = start.atZone(zone)
    val last = end?.atZone(zone)
    val date = first.toLocalDate()
    val time = telegramClockText(first.toLocalTime(), locale, use24Hour)
    val dateText = telegramCalendarDate(date, locale)
    if (last != null && date != last.toLocalDate()) {
        val finalDate = telegramCalendarDate(last.toLocalDate(), locale)
        val finalTime = telegramClockText(last.toLocalTime(), locale, use24Hour)
        val firstEndpoint = if (groupedDay) time else "$dateText · $time"
        return stringResource(R.string.tg_time_range, firstEndpoint, "$finalDate · $finalTime")
    }
    val range = if (last == null) time
        else stringResource(R.string.tg_time_range, time, telegramClockText(last.toLocalTime(), locale, use24Hour))
    val separator = if (dateOnOwnLine) "\n" else " · "
    return if (groupedDay) range else dateText + separator + range
}

@Composable
private fun telegramDay(date: LocalDate): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMM"),
            locale).withDecimalStyle(DecimalStyle.STANDARD)
    }
    return formatter.format(date)
}

@Composable
private fun TelegramHijriCaption(date: LocalDate) {
    if (!LocalTelegramHijri.current) return
    val locale = LocalContext.current.resources.configuration.locales[0]
    val text = remember(date, locale) { catalogHijri(date, locale) }
    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.labelMedium)
}

internal fun ServiceType.labelId() = when (this) {
    ServiceType.CLINIC -> R.string.tg_clinic
    ServiceType.CONTACT -> R.string.tg_contact_person
    ServiceType.AT_PLACE -> R.string.tg_at_place
    ServiceType.OTHER -> R.string.tg_other
}
