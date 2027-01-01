package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.munassiq.app.R
import java.time.Instant

internal fun hasRole(user: JSONObject?, vararg roles: String): Boolean {
    val held = user?.optJSONArray("roles") ?: return false
    return (0 until held.length()).any { held.optString(it) in roles }
}

/** The ids in a follow list, such as `category_ids`. */
internal suspend fun followed(model: AppViewModel, key: String): Set<Long> {
    val ids = (model.lookup("me/follows/") as JSONObject).optJSONArray(key) ?: return emptySet()
    return (0 until ids.length()).map { ids.optLong(it) }.toSet()
}

@Composable
internal fun ListScreen(model: AppViewModel, state: UiState, ask: (Confirmation) -> Unit, withAccount: (Boolean, () -> Unit) -> Unit) {
    val title = state.screen.title
    val entries = rows(state.data)
    val arabic = isArabic()
    val now = Instant.now()
    val user = state.user?.optLong("id")
    // An organizer's own events also use the title "events", but the search covers everyone's.
    val browsing = title in listOf("events", "services") && state.screen.path.startsWith("$title/")
    var references by remember { mutableStateOf(emptyMap<String, List<JSONObject>>()) }
    var followedCategories by remember(user) { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(title) {
        if (browsing || title == "mine") for (name in listOf("countries", "categories", "currencies"))
            runCatching { references = references + (name to model.reference(name)) }
    }
    LaunchedEffect(title, user, state.loads) {
        if (title == "categories" && user != null) runCatching { followedCategories = followed(model, "category_ids") }
    }
    val applied = BrowseFilters.of(state.screen.path, title)
    var draft by rememberSaveable(state.screen.path) { mutableStateOf(state.screen.path) }
    var showPast by rememberSaveable { mutableStateOf(false) }

    fun apply(filters: BrowseFilters) {
        val next = Screen(filters.path(title), title)
        // One Back always leads out of the filters, however often they were changed.
        if (applied == BrowseFilters.of("", title)) model.open(next) else model.replace(next)
    }

    CatalogPullToRefresh(isRefreshing = state.busy && state.loaded, onRefresh = { model.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = CatalogGutter), state = rememberLazyListState(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            if (state.needsAccount) {
                item { EmptyState(Glyph.USER, label("signin_to_view"), actionLabel = label("login"), onAction = { model.open(loginScreen) }) }
                return@LazyColumn
            }
            if (title == "events" && state.depth == 0) announcements(model, arabic)
            if (browsing) item(key = "filters") {
                val filters = BrowseFilters.of(draft, title)
                FilterBar(model, title, filters, applied, references, onChange = { draft = it.path(title) },
                    onApply = { if (filters.tidy != applied) apply(filters.tidy) }, onClear = { model.clearFilters(title) })
            }
            if (title == "mine" && hasRole(state.user, "organizer")) item(key = "guide") { OrganizerGuide(model, arabic) }
            loadState(state.waiting, state.loadError, { model.refresh() }, if (entries.isEmpty()) ({ EmptyList(model, state, withAccount) }) else null)
            if (title == "registrations") {
                val (current, past) = entries.partition { it.optBoolean("upcoming", true) }
                items(current, key = { it.optLong("id") }) { row -> RegistrationRow(model, row, now, ask) }
                if (past.isNotEmpty()) item(key = "past") {
                    TextButton(onClick = { showPast = !showPast }) {
                        AppGlyph(if (showPast) Glyph.CHEVRON_DOWN else Glyph.FORWARD, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.past_registrations, past.size))
                    }
                }
                if (showPast) items(past, key = { it.optLong("id") }) { row -> RegistrationRow(model, row, now, ask) }
            } else items(entries, key = { it.optLong("id") }) { row ->
                CatalogRow(model, state, row, now, references, row.optLong("id") in followedCategories, withAccount) { followed ->
                    followedCategories = if (followed) followedCategories + row.optLong("id") else followedCategories - row.optLong("id")
                }
            }
            if ((state.data as? JSONObject)?.optInt("next_page", 0) ?: 0 > 0) item(key = "more") {
                OutlinedButton(onClick = { model.more() }, modifier = Modifier.fillMaxWidth(), enabled = !state.loadingMore) {
                    Text(label("load_more"))
                }
            }
        }
    }
}

/** Notices from the team. Closing one hides it for good on this device. */
private fun LazyListScope.announcements(model: AppViewModel, arabic: Boolean) {
    val language = if (arabic) "ar" else "en"
    items(model.announcements.filter { it.optLong("id") !in model.closedAnnouncements }, key = { "announcement:" + it.optLong("id") }) { row ->
        AnnouncementCard(row.text("title_$language"), row.text("body_$language")) { model.closeAnnouncement(row.optLong("id")) }
    }
}

@Composable
private fun EmptyList(model: AppViewModel, state: UiState, withAccount: (Boolean, () -> Unit) -> Unit) {
    val title = state.screen.title
    val applying = title == "mine" && !hasRole(state.user, "organizer")
    EmptyState(if (title == "registrations") Glyph.REGISTRATIONS else Glyph.SEARCH, label("empty"),
        body = when (title) {
            "registrations" -> label("empty_registrations")
            "mine" -> label(if (applying) "empty_mine_apply" else "empty_mine")
            "requests" -> label("empty_requests")
            "events", "services" -> label("no_results_hint")
            else -> null
        },
        actionLabel = if (applying) label("apply") else if (title == "registrations") label("events") else null,
        onAction = { if (applying) withAccount(false) { model.edit(NativeForms.account("apply")) } else model.openTop(destination("events")) })
}

/** The administrators' guide when there is one, otherwise a short built-in one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrganizerGuide(model: AppViewModel, arabic: Boolean) {
    CatalogCard {
        ExpandableText(model.service?.text(if (arabic) "guide_ar" else "guide_en").orEmpty().ifBlank { label("organizer_guide") }, limit = 280)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { model.edit(NativeForms.content("event")) }) { Text(label("new_event")) }
            FilledTonalButton(onClick = { model.edit(NativeForms.content("service")) }) { Text(label("new_service")) }
        }
    }
}

@Composable
private fun RegistrationRow(model: AppViewModel, row: JSONObject, now: Instant, ask: (Confirmation) -> Unit) {
    val context = LocalContext.current
    val date = EventDate(row.optJSONObject("occurrence") ?: JSONObject())
    val note = registrationNote(context, row, date, now)
    val id = row.optLong("id")
    val heading = row.text("title").ifBlank { label("registration") }
    val finished = note.state != "cancelled" && !row.optBoolean("upcoming", true)
    val about = listOf(heading, date.words(context, dayOnOwnLine = false)).filter(String::isNotBlank).joinToString("\n")
    RegistrationCard(heading, note.state,
        onOpen = if (row.optBoolean("available", true)) ({ model.open(occurrenceScreen(row.optLong("occurrence_id"))) }) else null,
        onCancel = if (note.cancel) ({ ask(cancelQuestion(context, about) { model.act("registrations/$id/cancel/") }) }) else null,
        onReconfirm = if (note.reconfirm) ({ model.act("registrations/$id/reconfirm/") }) else null,
        time = date.words(context), place = placeText(context, row), zones = zoneNotes(date),
        note = if (finished) "" else cancellationNote(context, row).ifBlank { note.text }, finished = finished)
}

@Composable
private fun CatalogRow(
    model: AppViewModel, state: UiState, row: JSONObject, now: Instant, references: Map<String, List<JSONObject>>, followed: Boolean,
    withAccount: (Boolean, () -> Unit) -> Unit, onFollowed: (Boolean) -> Unit
) {
    val arabic = isArabic()
    val title = state.screen.title
    val payload = row.optJSONObject("payload")
    val id = row.optLong("id")
    when {
        payload != null -> {
            val kind = row.text("kind").ifBlank { "event" }
            val owned = title == "mine"
            val dates = eventDates(row)
            val editable = owned && row.text("status") !in listOf("hidden", "soft_deleted") && !row.optBoolean("locked") &&
                (dates.isEmpty() || dates.any { !it.archived })
            val currency = localName(references["currencies"].orEmpty().firstOrNull {
                it.optLong("id") == payload.optLong("currency_id")
            }, arabic)
            val ids = payload.optJSONArray("category_ids")?.let { values ->
                (0 until values.length()).map(values::optLong).toSet()
            }.orEmpty()
            val categoryLabels = references["categories"].orEmpty().filter { it.optLong("id") in ids }
                .map { localName(it, arabic) }.filter(String::isNotBlank)
            ListingCard(row, payload, payload.text("title").ifBlank { payload.text("name") }, onOpen = { model.open(itemScreen(kind, id)) },
                onEdit = if (editable) ({ model.edit(NativeForms.content(kind, id, payload, mainDate(dates, now)?.id)) }) else null,
                owned = owned, currency = currency, now = now, categoryLabels = categoryLabels)
        }
        title == "categories" -> CategoryCard(localName(row, arabic), followed,
            onEvents = { model.open(Screen("events/?sort=date&category=$id", "events")) },
            onToggleFollow = { withAccount(false) { model.act("me/follows/categories/$id/", if (followed) "DELETE" else "PUT") { onFollowed(!followed) } } })
        title == "requests" -> RequestCard(row)
        else -> CatalogCard { Text(row.text("name").ifBlank { localName(row, arabic) }, style = MaterialTheme.typography.titleMedium) }
    }
}
