package org.munassiq.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import java.time.Instant
import java.time.ZoneId

/** An event with all its dates, or a service point. Date and place come first; the main action stays at the bottom. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun DetailScreen(
    model: AppViewModel, state: UiState, edit: (FormSpec) -> Unit, requestPermission: (() -> Unit) -> Unit,
    ask: (Confirmation) -> Unit, withAccount: (Boolean, () -> Unit) -> Unit
) {
    val item = state.data as? JSONObject
    val payload = item?.optJSONObject("payload")
    // A response in an unexpected shape would otherwise leave a silent blank screen.
    if (item == null || payload == null) {
        EmptyState(Glyph.ALERT, stringResource(R.string.load_failed), actionLabel = stringResource(R.string.retry), onAction = { model.refresh() })
        return
    }
    val names = item.optJSONObject("names")
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val arabic = isArabic()
    val now = Instant.now()
    val event = item.text("kind") != "service"
    val id = item.optLong("id")
    val owner = item.optLong("owner_id")
    val user = state.user?.optLong("id")
    var linked by remember(id) { mutableStateOf(emptyList<JSONObject>()) }
    var profile by remember(id) { mutableStateOf<JSONObject?>(null) }
    var followsOrganizer by remember(id, user) { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (event) runCatching { model.repository.api.request("events/$id/views/", "POST", JSONObject()) }
        else runCatching { linked = rows(model.repository.load("services/$id/events/").value) }
        if (owner != 0L) runCatching { profile = model.repository.load("organizers/$owner/").value as JSONObject }
    }
    LaunchedEffect(id, user, state.loads) {
        if (user != null && owner != 0L) runCatching { followsOrganizer = owner in followed(model, "organizer_ids") }
    }

    val title = payload.text("title").ifBlank { payload.text("name") }
    val dates = eventDates(item)
    val shownDate = mainDate(dates, now) ?: proposedDate(payload)
    val status = item.text("status")
    val special = eventState(dates, now)
    // One date can be booked right here. With several, each date has its own page, and the button covers all of them.
    val open = dates.filter { it.canRegister(now) }
    val single = dates.singleOrNull { it.isUpcoming(now) }
    val register = stringResource(R.string.register)
    val registerAll = pluralStringResource(R.plurals.register_all, open.size, open.size)
    val links = listOf("online_url", "registration_url").filter { payload.text(it).isNotBlank() }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = CatalogGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            item {
                CatalogDetailTitle(if (event) Glyph.EVENTS else Glyph.SERVICES, title) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        payload.text(if (event) "mode" else "type").takeIf(String::isNotBlank)?.let { StatusPill(label(it)) }
                        if (status.isNotBlank() && status != "approved") StatusPill(label(status), tone = statusTone(status))
                        else if (special != null) StatusPill(stringResource(special.first), tone = special.second)
                    }
                    EventHeader(shownDate?.words(context), placeText(context, payload), shownDate?.let { zoneNotes(it) }.orEmpty(), moreDates(dates, now))
                    shownDate?.let { EventHijriCaption(it) }
                }
            }
            if (user == owner && (item.text("rejection_reason").isNotBlank() || item.text("warning").isNotBlank())) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReviewNotes(item)
                    OutlinedButton(onClick = { model.openTop(destination("mine")) }) { Text(stringResource(R.string.open_mine)) }
                }
            }
            if (single != null) registrationStatus(model, context, single, title, now, ask)
            item {
                CatalogListingActions {
                    PlaceActions(payload)
                    CatalogSecondaryAction(Glyph.SHARE, label("share")) { DeviceActions.share(context, title, BuildConfig.SERVER_ORIGIN + "/${if (event) "events" else "services"}/$id/") }
                    if (single != null) {
                        CatalogSecondaryAction(Glyph.EVENTS, label("add_calendar")) { DeviceActions.calendar(context, single.row, payload, "/events/$id/") }
                        CatalogSecondaryAction(Glyph.BELL, label("reminder")) { model.open(occurrenceScreen(single.id)) }
                    }
                }
            }
            payload.text("description").takeIf(String::isNotBlank)?.let { text ->
                item {
                    CatalogCard {
                        Text(label("about_section"), style = MaterialTheme.typography.titleMedium)
                        ExpandableText(text)
                    }
                }
            }
            val facts = itemFacts(context, payload, names, arabic) + single?.let { dateFacts(context, it) }.orEmpty()
            if (facts.isNotEmpty()) item { FactGroup(facts) }
            val hours = weeklyHours(payload.optJSONArray("hours"))
            if (hours.isNotEmpty()) item {
                val zoneId = payload.text("time_zone").ifBlank { "UTC" }
                val zone = runCatching { zoneRules(zoneId) }.getOrDefault(ZoneId.systemDefault())
                GroupCard(title = label("hours")) {
                    GroupCardBody {
                        OpenPill(item.optBoolean("open_now"))
                        WeeklyHoursTable(hours, now.atZone(zone).dayOfWeek)
                        if (zone.rules.getOffset(now) != ZoneId.systemDefault().rules.getOffset(now)) InfoLine(Glyph.GLOBE, zoneLabel(zoneId))
                    }
                }
            }
            // An owner manages a date on its own page, also when there is only one.
            if (dates.size > 1 || dates.isNotEmpty() && (single == null || user == owner)) {
                item { SectionHeader(label("schedule_section")) }
                items(dates, key = { it.id }) { date -> DateCard(date, now) { model.open(occurrenceScreen(date.id)) } }
            }
            if (links.isNotEmpty() || !payload.isNull("pdf_id")) item {
                GroupCard(title = label("links_section")) {
                    links.forEachIndexed { index, key ->
                        if (index > 0) RowDivider()
                        ActionRow(Glyph.LINK, label(key)) { DeviceActions.external(context, Uri.parse(payload.text(key))) }
                    }
                    if (!payload.isNull("pdf_id")) {
                        if (links.isNotEmpty()) RowDivider()
                        ActionRow(Glyph.DOWNLOAD, label("download_pdf")) {
                            scope.launch {
                                try { DeviceActions.download(context, model.repository, "files/${payload.getLong("pdf_id")}/", "event-$id.pdf", "application/pdf") }
                                catch (error: Exception) { model.showError(error) }
                            }
                        }
                    }
                }
            }
            val photos = payload.optJSONArray("image_ids")?.let { ids -> (0 until ids.length()).map { ids.getLong(it) } }.orEmpty()
            if (photos.isNotEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(label("photos_section"))
                    PhotoGallery(model, photos)
                }
            }
            profile?.let { organizer ->
                item {
                    OrganizerCard(model, organizer, followsOrganizer) {
                        withAccount(false) {
                            model.act("me/follows/organizers/$owner/", if (followsOrganizer) "DELETE" else "PUT") { followsOrganizer = !followsOrganizer }
                        }
                    }
                }
            }
            if (linked.isNotEmpty()) item {
                GroupCard(title = label("related_events")) {
                    linked.forEachIndexed { index, row ->
                        if (index > 0) RowDivider()
                        val next = mainDate(eventDates(row), now)
                        ActionRow(Glyph.EVENTS, row.optJSONObject("payload")?.text("title").orEmpty(), subtitle = next?.words(context, dayOnOwnLine = false)) {
                            model.open(itemScreen("event", row.optLong("id")))
                        }
                    }
                }
            }
            item {
                GroupCard(title = label("more_section")) {
                    ActionRow(Glyph.ALERT, label("report")) { withAccount(false) { edit(NativeForms.report(id)) } }
                    if (event && user == owner) {
                        RowDivider()
                        ActionRow(Glyph.COPY, label("duplicate")) { edit(NativeForms.duplicate(id, payload, shownDate?.zoneId ?: payload.text("time_zone"))) }
                    }
                }
            }
        }
        if (open.isNotEmpty()) BottomActionBar {
            val several = open.size > 1
            if (several) DisabledReason(stringResource(R.string.register_all_note))
            Button(onClick = {
                withAccount(true) {
                    requestPermission {
                        ask(if (several) Confirmation(registerAll, title) { model.act("series/$id/registrations/") }
                            else Confirmation(register, title + "\n" + open.single().words(context, dayOnOwnLine = false)) {
                                model.act("occurrences/${open.single().id}/registration/")
                            })
                    }
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !state.working) { Text(if (several) registerAll else register) }
        }
    }
}

/** One date in an event's schedule, with this person's place in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun DateCard(date: EventDate, now: Instant, onOpen: () -> Unit) {
    val state = date.registration?.text("state").orEmpty()
    val special = eventState(listOf(date), now)
    CatalogCard(onClick = onOpen) {
        if (special != null || state.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.isNotBlank()) StatusPill(label(state), tone = statusTone(state), glyph = Glyph.REGISTRATIONS)
            if (special != null) StatusPill(stringResource(special.first), tone = special.second)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { EventHeader(date.words(LocalContext.current), "", zoneNotes(date)) }
            AppGlyph(Glyph.FORWARD, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun OrganizerCard(model: AppViewModel, organizer: JSONObject, followed: Boolean, onToggle: () -> Unit) {
    val name = organizer.text("name")
    CatalogCard {
        Text(label("organizer_section"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                if (organizer.optBoolean("verified")) StatusPill(label("verified"), tone = Tone.Success, glyph = Glyph.VERIFIED)
            }
        }
        organizer.text("bio").takeIf(String::isNotBlank)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!organizer.isNull("photo_id")) PhotoGallery(model, listOf(organizer.getLong("photo_id")))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { model.open(Screen("organizers/${organizer.optLong("id")}/events/", "events")) }) { Text(label("events")) }
            FollowButton(followed, onToggle)
        }
    }
}
