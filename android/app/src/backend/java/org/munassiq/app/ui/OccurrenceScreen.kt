package org.munassiq.app.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import java.time.Instant

/** This person's place in one date, with the buttons that can still work. Nothing is shown to people who hold no place. */
internal fun LazyListScope.registrationStatus(
    model: AppViewModel, context: Context, date: EventDate, title: String, now: Instant, ask: (Confirmation) -> Unit
) {
    val record = date.registration ?: return
    val note = registrationNote(context, record, date, now)
    if (note.state == "cancelled") return
    val path = "registrations/${record.optLong("id")}"
    item(key = "registration") {
        RegistrationStatus(note, onReconfirm = { model.act("$path/reconfirm/") }, onCancel = {
            ask(cancelQuestion(context, title + "\n" + date.words(context, dayOnOwnLine = false)) { model.act("$path/cancel/") })
        })
    }
}

/** One date of an event. Reminders and most notifications open this page, so it answers when, where and "do I have a seat?". */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun OccurrenceScreen(
    model: AppViewModel, state: UiState, edit: (FormSpec) -> Unit, confirm: (String, () -> Unit) -> Unit, requestPermission: (() -> Unit) -> Unit,
    ask: (Confirmation) -> Unit = { confirm(it.title, it.run) }, withAccount: (Boolean, () -> Unit) -> Unit = { _, action -> action() }
) {
    val row = state.data as? JSONObject
    // A response in an unexpected shape would otherwise leave a silent blank screen.
    if (row == null || !row.has("starts_at")) {
        EmptyState(Glyph.ALERT, stringResource(R.string.load_failed), actionLabel = stringResource(R.string.retry), onAction = { model.refresh() })
        return
    }
    val payload = row.optJSONObject("payload") ?: JSONObject()
    val context = LocalContext.current
    val arabic = isArabic()
    val now = Instant.now()
    val date = EventDate(row)
    val id = date.id
    val title = payload.text("title")
    val eventId = row.optLong("event_id")
    val user = state.user?.optLong("id")
    var roster by remember(id, user) { mutableStateOf<List<JSONObject>?>(null) }
    var stats by remember(id, user) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(id, user, state.loads) {
        // Only the event's owner and moderators may read this, and the server decides which of them is asking.
        if (hasRole(state.user, "organizer", "moderator", "admin")) {
            runCatching { roster = rows(model.lookup("organizer/occurrences/$id/registrants/")) }
            runCatching { stats = model.lookup("organizer/occurrences/$id/stats/") as JSONObject }
        }
    }
    val special = eventState(listOf(date), now)
    val register = label("register")
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = CatalogGutter, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            item {
                CatalogDetailTitle(Glyph.EVENTS, title) {
                    if (special != null) StatusPill(stringResource(special.first), tone = special.second)
                    else if (!date.isAhead(now)) StatusPill(stringResource(R.string.happening_now), tone = Tone.Success)
                    EventHeader(date.words(context), placeText(context, payload), zoneNotes(date))
                    EventHijriCaption(date)
                }
            }
            registrationStatus(model, context, date, title, now, ask)
            item {
                CatalogListingActions {
                    PlaceActions(payload)
                    if (eventId != 0L) CatalogSecondaryAction(Glyph.SHARE, label("share")) { DeviceActions.share(context, title, BuildConfig.SERVER_ORIGIN + "/events/$eventId/") }
                    CatalogSecondaryAction(Glyph.EVENTS, label("add_calendar")) { DeviceActions.calendar(context, row, page = if (eventId != 0L) "/events/$eventId/" else null) }
                }
            }
            if (date.isAhead(now)) item(key = "reminder") {
                val saved = row.optJSONObject("reminder")?.optInt("offset_minutes")
                GroupCard {
                    GroupCardBody {
                        ReminderPicker(stringResource(R.string.reminder_caption), stringResource(R.string.no_reminder), reminderPresets, saved, date.start, now,
                            describe = { reminderText(context, it) }) { minutes ->
                            withAccount(false) { if (minutes == null) model.remind(id, null) else requestPermission { model.remind(id, minutes) } }
                        }
                        if (saved != null) BlockedNotifications()
                    }
                }
            }
            val facts = itemFacts(context, payload, row.optJSONObject("names"), arabic) + dateFacts(context, date)
            if (facts.isNotEmpty()) item { FactGroup(facts) }
            val online = payload.text("online_url")
            if (online.isNotBlank() || eventId != 0L) item {
                GroupCard {
                    if (online.isNotBlank()) ActionRow(Glyph.LINK, label("online_url")) { DeviceActions.external(context, Uri.parse(online)) }
                    if (online.isNotBlank() && eventId != 0L) RowDivider()
                    if (eventId != 0L) ActionRow(Glyph.EVENTS, stringResource(R.string.event_page)) { model.open(itemScreen("event", eventId)) }
                }
            }
            roster?.let { people -> management(model, context, date, people, stats, now, edit, confirm) }
        }
        if (date.canRegister(now)) BottomActionBar {
            Button(onClick = {
                withAccount(true) { requestPermission { confirm(register) { model.act("occurrences/$id/registration/") } } }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !state.working) { Text(register) }
        }
    }
}

/** Numbers, changes, exports and people, for whoever runs the event. */
private fun LazyListScope.management(
    model: AppViewModel, context: Context, date: EventDate, people: List<JSONObject>, stats: JSONObject?, now: Instant,
    edit: (FormSpec) -> Unit, confirm: (String, () -> Unit) -> Unit
) {
    item { SectionHeader(label("manage_section")) }
    if (stats != null) item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (pair in listOf("views", "registered", "waitlisted", "pending_reconfirm").chunked(2))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (key in pair) StatTile(stats.optInt(key).toString(), label(key), Modifier.weight(1f))
                }
        }
    }
    if (date.isAhead(now) && !date.archived) item {
        val cancel = label("cancel_event")
        GroupCard {
            ActionRow(Glyph.CLOCK, label("reschedule")) { edit(NativeForms.reschedule(date)) }
            RowDivider()
            ActionRow(Glyph.ALERT, cancel, destructive = true) { confirm(cancel) { model.act("occurrences/${date.id}/cancel/") } }
        }
    }
    item {
        val scope = rememberCoroutineScope()
        GroupCard(title = label("export_section")) {
            listOf("csv", "pdf", "waitlist_csv", "waitlist_pdf").forEachIndexed { index, format ->
                val type = format.substringAfterLast('_')
                val waiting = format.startsWith("waitlist")
                val path = "organizer/occurrences/${date.id}/registrants/export/?format=$type" + if (waiting) "&state=waitlisted" else ""
                if (index > 0) RowDivider()
                ActionRow(Glyph.DOWNLOAD, label("export_$format")) {
                    scope.launch {
                        try {
                            DeviceActions.download(context, model.repository, path, (if (waiting) "waitlist-" else "registrants-") + "${date.id}.$type",
                                if (type == "pdf") "application/pdf" else "text/csv")
                        } catch (error: Exception) { model.showError(error) }
                    }
                }
            }
        }
    }
    items(people, key = { "person:" + it.optLong("id") }) { person ->
        CatalogCard {
            val name = person.text("name")
            val status = person.text("state")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(name, size = 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Text(person.text("email"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(label(status), tone = statusTone(status))
            }
            if (status != "cancelled") TextButton(onClick = { edit(NativeForms.removeRegistration(person.optLong("id"))) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(label("remove_registration")) }
        }
    }
}
