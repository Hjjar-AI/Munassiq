package org.munassiq.app.telegram

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.temporal.ChronoUnit

internal const val telegramCatalogListTag = "telegram-catalog-list"
internal const val telegramCatalogFilterSheetTag = "telegram-catalog-filter-sheet"

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramCatalogList(
    view: TelegramView, kind: ListingKind, turn: Turn?, now: Instant, trusted: Boolean, draft: Draft?,
    archiveDelay: Int, archiveVisible: Boolean, preferenceVersion: Int, onArchive: (Boolean) -> Unit,
    onRefresh: () -> Unit, onDetails: (String) -> Unit, onBookmark: (Listing) -> Unit, onReview: () -> Unit,
    onAbandon: () -> Unit, onNewListing: (() -> Unit)?, canCreateDraft: Boolean, updates: Set<String> = emptySet()
) {
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var period by rememberSaveable(kind) { mutableStateOf("all") }
    var category by rememberSaveable(kind) { mutableStateOf("") }
    var categoryRemoved by rememberSaveable(kind) { mutableStateOf(false) }
    var hasMap by rememberSaveable(kind) { mutableStateOf(false) }
    var savedOnly by rememberSaveable(kind) { mutableStateOf(false) }
    var city by rememberSaveable(kind) { mutableStateOf("") }
    var serviceType by rememberSaveable(kind) { mutableStateOf<ServiceType?>(null) }
    var openNow by rememberSaveable(kind) { mutableStateOf(false) }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    val workspace = view.workspace
    val current = workspace.published
    val categories = current?.categories
    val validCategory = category.takeIf { selected -> categories?.any { it.id == selected } == true }.orEmpty()
    LaunchedEffect(categories, category) {
        if (categories != null && category.isNotEmpty() && validCategory.isEmpty()) {
            category = ""
            categoryRemoved = true
        }
    }
    val filter = remember(query, period, validCategory, hasMap, savedOnly, city, openNow, serviceType) {
        CatalogFilter(query, period, validCategory, hasMap, savedOnly, city, openNow, serviceType)
    }
    val event = kind == ListingKind.EVENT
    val today = now.atZone(catalogZone).toLocalDate()
    val shown = remember(current, draft, kind) { currentListings(current, draft, kind) }
    val hoursMinute = now.truncatedTo(ChronoUnit.MINUTES).takeIf { openNow }
    val matches = remember(shown, filter, workspace.bookmarks, today, archiveVisible, preferenceVersion, hoursMinute, categories) {
        matchingListings(shown, filter, workspace.bookmarks, now, archiveVisible, categories.orEmpty())
    }
    val visible = if (event) matches.filter { isArchived(it, archiveDelay, now) == archiveVisible } else matches
    val count = if (query.isBlank()) visible.size else {
        matchingListings(shown, filter.copy(query = ""), workspace.bookmarks, now, archiveVisible, categories.orEmpty())
            .count { !event || isArchived(it, archiveDelay, now) == archiveVisible }
    }
    val updated = shown.count { it.id in updates && (!event || isArchived(it, archiveDelay, now) == archiveVisible) }
    val filterCount = filter.count + if (event && archiveVisible) 1 else 0
    fun clearFilters() {
        period = "all"; category = ""; hasMap = false; savedOnly = false; categoryRemoved = false
        city = ""
        openNow = false
        serviceType = null
        if (event && archiveVisible) onArchive(false)
    }
    // One chip for each filter in use; tapping it removes just that one.
    val activeFilters = buildList<Pair<String, () -> Unit>> {
        if (event && archiveVisible) add(stringResource(R.string.archive) to { onArchive(false) })
        if (period != "all") add(stringResource(if (period == "today") R.string.tg_today else R.string.tg_this_week) to { period = "all" })
        categories?.firstOrNull { it.id == validCategory }?.let { add(it.name to { category = "" }) }
        if (filter.cityKey.isNotEmpty()) add(city to { city = "" })
        serviceType?.let { add(stringResource(it.labelId()) to { serviceType = null }) }
        if (openNow) add(stringResource(R.string.tg_open_now) to { openNow = false })
        if (hasMap) add(stringResource(R.string.tg_has_map) to { hasMap = false })
        if (savedOnly) add(stringResource(R.string.tg_saved) to { savedOnly = false })
    }
    val refreshLabel = stringResource(R.string.tg_kb_refresh)
    val pending = workspace.attempt != null || workspace.move != null
    CatalogPullToRefresh(isRefreshing = view.refreshing, onRefresh = onRefresh,
        modifier = Modifier.widthIn(max = CatalogWidth).fillMaxSize().semantics {
            customActions = listOf(CustomAccessibilityAction(refreshLabel) { onRefresh(); true })
        }) {
        LazyColumn(Modifier.fillMaxSize().testTag(telegramCatalogListTag).padding(horizontal = CatalogGutter), state = rememberLazyListState(),
            contentPadding = PaddingValues(top = 4.dp, bottom = CatalogGap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (pending && current == null && workspace.attempt?.commitStarted == false && !view.busy) item {
                TextButton(onClick = onAbandon) { Text(stringResource(R.string.tg_abandon)) }
            }
            if (workspace.connection?.actor != null && current != null) stickyHeader {
                DutyHeader(current, workspace.connection?.actor, turn, now, trusted, draft, onReview)
            }
            if (current != null) {
                item(key = "controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val configuration = LocalConfiguration.current
                        val filterButton: @Composable () -> Unit = {
                            OutlinedButton(onClick = { filtersOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(if (filterCount == 0) stringResource(R.string.tg_filters) else stringResource(R.string.tg_filters_count, filterCount))
                            }
                        }
                        if (configuration.screenWidthDp < 360 || configuration.fontScale >= 1.4f) {
                            CatalogSearch(query) { query = it }
                            filterButton()
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CatalogSearch(query, Modifier.weight(1f)) { query = it }
                                filterButton()
                            }
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val countId = if (event) R.plurals.tg_event_count else R.plurals.tg_service_count
                            val total = pluralStringResource(countId, count, count)
                            val text = if (updated == 0) total else total + " · " +
                                pluralStringResource(R.plurals.tg_update_count, updated, updated)
                            Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            VerifiedLine(workspace.refreshed, now, offline = view.error == Problem.CONNECTION)
                        }
                        if (categoryRemoved) InlineBanner(stringResource(R.string.tg_category_filter_removed), Tone.Info,
                            onDismiss = { categoryRemoved = false }, live = true)
                        if (activeFilters.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((label, remove) in activeFilters) {
                                val description = stringResource(R.string.tg_remove_filter, label)
                                InputChip(selected = false, onClick = remove, label = { Text(label) },
                                    trailingIcon = { AppGlyph(Glyph.CLOSE, Modifier.size(16.dp)) },
                                    // Replaced, so the chip is not mistaken for the switch of the same name.
                                    modifier = Modifier.clearAndSetSemantics {
                                        contentDescription = description
                                        role = Role.Button
                                        onClick { remove(); true }
                                    })
                            }
                        }
                        if (onNewListing != null || filterCount > 0) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (onNewListing != null) Button(onClick = onNewListing, enabled = canCreateDraft && !view.busy,
                                    modifier = Modifier.testTag(telegramNewListingTag)) {
                                    AppGlyph(Glyph.PLUS, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(kind.newLabel()))
                                }
                                if (filterCount > 0) TextButton(onClick = ::clearFilters) { Text(stringResource(R.string.tg_clear_filters)) }
                            }
                        }
                        if (onNewListing != null && workspace.move != null) DisabledReason(stringResource(R.string.tg_move_blocks_draft))
                    }
                }
                if (visible.isEmpty()) item {
                    EmptyState(kind.glyph(), stringResource(R.string.empty), body = stringResource(R.string.tg_empty_list_hint),
                        actionLabel = stringResource(R.string.tg_clear_filters).takeIf { filterCount > 0 },
                        onAction = ::clearFilters)
                }
                for ((index, group) in visible.groupBy { if (event) it.start?.atZone(catalogZone)?.toLocalDate() else null }.entries.withIndex()) {
                    val (date, entries) = group
                    if (date != null) item(key = "date:$date") {
                        Column(Modifier.padding(top = if (index == 0) 0.dp else 8.dp)) {
                            SectionHeader(telegramDay(date))
                            TelegramHijriCaption(date)
                        }
                    }
                    items(entries, key = { "listing:" + it.id }) { listing ->
                        val unpublished = draft?.changes?.containsKey(listing.id) == true
                        ListingCard(listing, listing.isOngoing(now), listing.hours?.isOpen(now) == true,
                            listing.id in workspace.bookmarks, unpublished, groupedDay = date != null, bookmarkEnabled = !view.busy,
                            categoryLabels = categories.orEmpty().filter { it.id in listing.categoryIds }.map(Category::name),
                            onBookmark = if (unpublished) null else ({ onBookmark(listing) })) { onDetails(listing.id) }
                    }
                }
            } else if (!pending) item {
                EmptyState(Glyph.ALERT, stringResource(R.string.tg_empty), actionLabel = stringResource(R.string.tg_refresh), onAction = onRefresh)
            }
        }
    }
    if (filtersOpen && current != null) FilterSheet(filter, current.categories, archiveVisible.takeIf { event }, onClose = { filtersOpen = false },
        onArchive = { onArchive(it); period = "all" }, onClear = ::clearFilters) {
        if (category != it.category) categoryRemoved = false
        period = it.period; category = it.category; hasMap = it.hasMap; savedOnly = it.savedOnly
        city = it.city
        openNow = it.openNow
        serviceType = it.serviceType
    }
}

/** Who is on duty now, and when this admin's own turn comes. */
@Composable
private fun DutyHeader(current: Snapshot, actor: String?, turn: Turn?, now: Instant, trusted: Boolean, draft: Draft?, onReview: () -> Unit) {
    val context = LocalContext.current
    val mine = actor == turn?.editor
    val assigned = turn?.let { current.editorName(it.editor) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(when {
                !trusted -> stringResource(R.string.tg_turn_unknown)
                turn == null || assigned == null -> stringResource(R.string.tg_no_turn)
                else -> stringResource(R.string.tg_active_turn, assigned, telegramMoment(context, turn.until))
            }, tone = if (mine) Tone.Success else Tone.Neutral)
            if (trusted && mine && turn != null && Duration.between(now, turn.until).toMinutes() < 10)
                Text(stringResource(R.string.tg_turn_ends_soon), style = MaterialTheme.typography.labelMedium)
            if (trusted && !mine) current.rota.next(now, actor)?.let { next ->
                Text(stringResource(R.string.tg_next_turn, current.editorName(next.editor).orEmpty(), telegramMoment(context, next.from)),
                    style = MaterialTheme.typography.labelMedium)
            }
            if (draft != null) TextButton(onClick = onReview) { Text(stringResource(R.string.tg_review_draft, draft.changes.size)) }
        }
    }
}

@Composable
private fun VerifiedLine(refreshed: Instant?, now: Instant, offline: Boolean) {
    val context = LocalContext.current
    val minutes = refreshed?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) }
    val time = when {
        refreshed == null || minutes == null -> null
        minutes == 0L -> stringResource(R.string.tg_just_now)
        minutes < 60 -> pluralStringResource(R.plurals.tg_minutes_ago, minutes.toInt(), minutes)
        else -> telegramMoment(context, refreshed)
    }
    val stale = minutes != null && minutes >= 24 * 60
    val caption = when {
        offline -> stringResource(R.string.tg_catalog_offline)
        stale -> stringResource(R.string.tg_catalog_stale, time.orEmpty())
        time == null -> stringResource(R.string.tg_verified)
        else -> stringResource(R.string.tg_verified_at, time)
    }
    Text(caption, style = MaterialTheme.typography.labelMedium,
        color = if (offline || stale) toneContent(Tone.Warning) else MaterialTheme.colorScheme.onSurfaceVariant)
}

/** [archive] is null for services, which have no dates and so no archive. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    filter: CatalogFilter, categories: List<Category>, archive: Boolean?, onClose: () -> Unit,
    onArchive: (Boolean) -> Unit, onClear: () -> Unit, onChange: (CatalogFilter) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.testTag(telegramCatalogFilterSheetTag).fillMaxWidth().verticalScroll(rememberScrollState()).padding(CatalogGutter),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            SectionHeader(stringResource(R.string.tg_filters))
            if (archive != null) {
                ToggleRow(stringResource(R.string.archive), archive, onChange = onArchive)
                if (!archive) ChoiceChips(listOf("all" to stringResource(R.string.all), "today" to stringResource(R.string.tg_today),
                    "week" to stringResource(R.string.tg_this_week)), filter.period) { onChange(filter.copy(period = it)) }
            }
            OutlinedTextField(
                value = filter.city,
                onValueChange = { onChange(filter.copy(city = it)) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tg_filter_city)) },
                supportingText = { Text(stringResource(R.string.tg_filter_city_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                singleLine = true
            )
            if (archive == null) {
                ToggleRow(stringResource(R.string.tg_open_now), filter.openNow) { onChange(filter.copy(openNow = it)) }
                TelegramChoice(stringResource(R.string.tg_service_type),
                    listOf("" to stringResource(R.string.all)) + ServiceType.entries.map { it.name to stringResource(it.labelId()) },
                    filter.serviceType?.name.orEmpty()) { selected ->
                    onChange(filter.copy(serviceType = ServiceType.entries.firstOrNull { it.name == selected }))
                }
            }
            ToggleRow(stringResource(R.string.tg_has_map), filter.hasMap) { onChange(filter.copy(hasMap = it)) }
            ToggleRow(stringResource(R.string.tg_saved), filter.savedOnly) { onChange(filter.copy(savedOnly = it)) }
            if (categories.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_category),
                listOf("" to stringResource(R.string.tg_all_categories)) + categories.map { it.id to it.name }, filter.category) {
                onChange(filter.copy(category = it))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.tg_clear_filters)) }
                Button(onClick = onClose) { Text(stringResource(R.string.close)) }
            }
        }
    }
}

@Composable
private fun telegramDay(date: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMM"),
            locale).withDecimalStyle(DecimalStyle.STANDARD)
    }
    return formatter.format(date)
}

@Composable
internal fun TelegramHijriCaption(date: LocalDate) {
    if (!LocalTelegramHijri.current) return
    val locale = LocalConfiguration.current.locales[0]
    val text = remember(date, locale) { catalogHijri(date, locale) }
    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.labelMedium)
}
