package org.munassiq.app.telegram

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val catalog = "catalog"
private const val details = "details"
private const val edit = "edit"
private const val review = "review"
private const val rota = "rota"
private const val setup = "setup"
private const val access = "access"
private const val demo = "demo"

// A password-type keyboard keeps secrets out of suggestions and personalized learning.
private val secretKeyboard = KeyboardOptions(keyboardType = KeyboardType.Password)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TelegramScreen(model: TelegramModel, onLanguageChange: (String) -> Unit) {
    val view by model.state.collectAsStateWithLifecycle()
    val workspace = view.workspace
    val current = workspace.published
    val actor = workspace.connection?.actor
    var tick by remember { mutableStateOf(model.now()) }
    // Recompose at turn handoffs instead of every second. Every write re-checks the turn against Telegram time.
    LaunchedEffect(view) {
        tick = model.now()
        if (!view.demo) {
            val schedule = view.workspace.published?.rota
            while (true) {
                val now = model.now()
                val handoff = schedule?.let { it.active(now)?.until ?: it.next(now)?.from }
                val wait = handoff?.let { Duration.between(now, it).toMillis() + 100 } ?: 30_000L
                delay(wait.coerceIn(1_000L, 30_000L))
                tick = model.now()
            }
        }
    }
    val turn = current?.rota?.active(tick)
    val canWrite = actor != null && turn?.editor == actor && workspace.attempt == null && !view.busy
    val draft = workspace.drafts[actor]
    var page by rememberSaveable { mutableStateOf(catalog) }
    var kind by rememberSaveable { mutableStateOf(ListingKind.EVENT.name) }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    val listing = selection?.let { id ->
        if (draft?.changes?.containsKey(id) == true) draft.changes[id] else current?.listings?.firstOrNull { it.id == id }
    }
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("display", 0) }
    var dark by rememberSaveable { mutableStateOf(preferences.getString("theme", "system") ?: "system") }
    val external: (String) -> Unit = { link ->
        if (!view.demo) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
    }

    BackHandler(page != catalog) { page = if (page == edit && selection != null) details else catalog }

    MunassiqTheme(dark == "dark" || dark == "system" && isSystemInDarkTheme()) {
        Scaffold(
            topBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 7.dp)) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        FlowRow {
                            if (page != catalog) TextButton(onClick = { page = catalog }) { Text(label("back")) }
                            if (workspace.connection != null) TextButton(enabled = !view.busy,
                                onClick = { model.execute { session.refresh() } }) { Text(stringResource(R.string.tg_refresh)) }
                            if (view.demo && page != demo)
                                TextButton(onClick = { page = demo }) { Text(stringResource(R.string.tg_demo_controls)) }
                            if (page != access)
                                TextButton(onClick = { page = access }) { Text(stringResource(R.string.settings)) }
                        }
                    }
                }
            },
            bottomBar = {
                if (page == catalog && current != null) NavigationBar {
                    for (tab in ListingKind.entries) {
                        val key = tab.catalogKey()
                        NavigationBarItem(selected = kind == tab.name, onClick = { kind = tab.name },
                            icon = { AppGlyph(key) }, label = { Text(label(key)) })
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (view.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                view.error?.let { error ->
                    Text(stringResource(error.labelId()), Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error)
                }
                when {
                    page == access -> Pane {
                        AccessPanel(model, view, canWrite && actor == ownerId,
                            onRota = { page = rota }, dark = dark, onDark = { selected ->
                                dark = selected
                                preferences.edit().putString("theme", selected).apply()
                            }, onLanguageChange = onLanguageChange,
                            onReset = { model.resetLocalData(); page = catalog })
                    }
                    !view.ready -> Unit
                    page == demo -> Pane {
                        DemoPanel(model, view, onEnrollment = {
                            model.execute(after = { page = setup }) { demoEnrollment() }
                        })
                    }
                    workspace.connection == null -> Pane { Enrollment(model, view) }
                    page == rota && current != null -> Pane {
                        RotaEditor(current, canWrite && actor == ownerId) { expected, editors, schedule ->
                            model.execute(after = { page = access }) { session.publishRota(expected, editors, schedule) }
                        }
                    }
                    page == review && draft != null && current != null -> Pane {
                        ReviewDraft(draft, current, canWrite, onPublish = {
                            confirmation = R.string.tg_publish_question to {
                                model.execute(after = { page = catalog }) { session.publishDraft() }
                            }
                        }, onResolve = { reapply ->
                            model.execute(after = { if (!reapply) page = catalog }) { session.reviewDraft(reapply) }
                        })
                    }
                    page == edit && current != null -> Pane {
                        ListingEditor(listing, ListingKind.valueOf(kind), canWrite, onSave = { value ->
                            model.execute(after = { page = catalog }) { session.edit(value.id, value) }
                        })
                    }
                    page == details && listing != null -> Pane {
                        CatalogDetailTitle(listing.kind.catalogKey(), listing.title)
                        ListingInformation(listing)
                        listing.mapPin?.let { pin -> ListingMap(pin, view.demo, model::mapPreview, external) }
                        if (listing.contact.isNotBlank()) {
                            Text(listing.contact)
                            if (!view.demo) OutlinedButton(onClick = { external(listing.contact) }) {
                                Text(stringResource(R.string.tg_contact))
                            }
                        }
                        if (canWrite) {
                            Button(onClick = { kind = listing.kind.name; page = edit }) { Text(label("edit")) }
                            OutlinedButton(onClick = {
                                confirmation = R.string.tg_remove_question to {
                                    model.execute(after = { page = catalog }) { session.edit(listing.id, null) }
                                }
                            }) { Text(stringResource(R.string.tg_remove)) }
                        }
                    }
                    else -> CatalogList(
                        view, ListingKind.valueOf(kind), turn, tick, canWrite, draft,
                        onNew = { selection = null; page = edit }, onDetails = { selection = it; page = details },
                        onReview = { page = review },
                        onVerify = { model.execute { session.releaseAttempt() } }
                    )
                }
            }
        }
        confirmation?.let { (message, action) ->
            AlertDialog(onDismissRequest = { confirmation = null }, text = { Text(stringResource(message)) },
                confirmButton = {
                    TextButton(onClick = { confirmation = null; action() }) { Text(stringResource(R.string.tg_confirm)) }
                }, dismissButton = { TextButton(onClick = { confirmation = null }) { Text(label("back")) } })
        }
    }
}

@Composable
private fun Pane(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun CatalogList(
    view: TelegramView, kind: ListingKind, turn: Turn?, now: Instant, canWrite: Boolean, draft: Draft?,
    onNew: () -> Unit, onDetails: (String) -> Unit, onReview: () -> Unit, onVerify: () -> Unit
) {
    var query by rememberSaveable(kind) { mutableStateOf("") }
    val workspace = view.workspace
    val current = workspace.published
    val visible = remember(current, draft, kind, query) {
        val shown = current?.listings.orEmpty().associateBy { it.id }.toMutableMap()
        draft?.changes?.forEach { (id, value) -> if (value == null) shown.remove(id) else shown[id] = value }
        shown.values.filter { value ->
            value.kind == kind && listOf(value.title, value.description, value.location).any { it.contains(query.trim(), true) }
        }.sortedWith(compareBy<Listing> { it.start }.thenBy { it.title.lowercase(Locale.ROOT) })
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            workspace.refreshed?.let { Text(stringResource(R.string.tg_last_refresh, dateText(it))) }
            current?.published?.let { Text(stringResource(R.string.tg_published_at, dateText(it))) }
            if (view.error == Problem.CONNECTION && current != null) Text(label("offline"))
            if (view.workspace.connection?.actor != null) {
                val name = current?.editorName(turn?.editor)
                Text(if (name == null || turn == null) stringResource(R.string.tg_no_turn)
                    else stringResource(R.string.tg_active_turn, name, dateText(turn.until)))
                current?.rota?.next(now)?.let { next ->
                    Text(stringResource(R.string.tg_next_turn, current.editorName(next.editor).orEmpty(), dateText(next.from)))
                }
            }
            if (workspace.attempt != null) {
                Text(stringResource(R.string.tg_uncertain))
                TextButton(enabled = !view.busy, onClick = onVerify) { Text(stringResource(R.string.tg_verify)) }
            }
            draft?.let {
                TextButton(onClick = onReview) { Text(stringResource(R.string.tg_review_draft, it.changes.size)) }
            }
        }
        if (current != null) {
            item {
                BrowseIntro(kind.catalogKey(),
                    stringResource(if (kind == ListingKind.EVENT) R.string.tg_events_title else R.string.tg_services_title),
                    stringResource(if (kind == ListingKind.EVENT) R.string.tg_events_intro else R.string.tg_services_intro))
                CatalogSearch(query) { query = it }
                if (canWrite) Button(onClick = onNew) {
                    Text(label(if (kind == ListingKind.EVENT) "new_event" else "new_service"))
                }
            }
            items(visible, key = { it.id }) { listing ->
                CatalogCard {
                    Text(listing.title, style = MaterialTheme.typography.titleMedium)
                    if (listing.location.isNotBlank()) Text(listing.location)
                    listing.start?.let { Text(dateText(it)) }
                    if (draft?.changes?.containsKey(listing.id) == true) Text(stringResource(R.string.tg_unpublished))
                    TextButton(onClick = { onDetails(listing.id) }) { Text(label("open_details")) }
                }
            }
            if (visible.isEmpty()) item { Text(label("empty")) }
        }
    }
}

@Composable
private fun ListingInformation(listing: Listing) {
    if (listing.description.isNotBlank()) Text(listing.description)
    if (listing.location.isNotBlank()) Text(listing.location)
    listing.start?.let { Text(dateText(it)) }
    listing.end?.let { Text(dateText(it)) }
}

@Composable
private fun ListingEditor(listing: Listing?, kind: ListingKind, canWrite: Boolean, onSave: (Listing) -> Unit) {
    val newId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    val original = remember(listing, kind, newId) { listing ?: Listing(id = newId, kind = kind) }
    var title by rememberSaveable(original.id) { mutableStateOf(original.title) }
    var description by rememberSaveable(original.id) { mutableStateOf(original.description) }
    var place by rememberSaveable(original.id) { mutableStateOf(original.location) }
    var latitude by rememberSaveable(original.id) { mutableStateOf(original.mapPin?.latitudeText.orEmpty()) }
    var longitude by rememberSaveable(original.id) { mutableStateOf(original.mapPin?.longitudeText.orEmpty()) }
    var invalidPin by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable(original.id) { mutableStateOf(original.start.localInput()) }
    var end by rememberSaveable(original.id) { mutableStateOf(original.end.localInput()) }
    var contact by rememberSaveable(original.id) { mutableStateOf(original.contact) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    CatalogField(label("title"), title, { title = it })
    CatalogField(label("description"), description, { description = it }, singleLine = false)
    CatalogField(stringResource(R.string.tg_place), place, { place = it })
    CatalogField(stringResource(R.string.tg_map_latitude), latitude, { latitude = it },
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii))
    CatalogField(stringResource(R.string.tg_map_longitude), longitude, { longitude = it },
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii))
    if (invalidPin) Text(stringResource(R.string.tg_map_coordinates_invalid), color = MaterialTheme.colorScheme.error)
    CatalogField(stringResource(R.string.tg_date_start), start, { start = it })
    CatalogField(stringResource(R.string.tg_date_end), end, { end = it })
    CatalogField(stringResource(R.string.tg_contact_hint), contact, { contact = it }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri))
    if (invalid) Text(stringResource(R.string.tg_form_invalid), color = MaterialTheme.colorScheme.error)
    Button(enabled = canWrite, onClick = {
        val pin = runCatching { MapPin.fromInput(latitude, longitude) }
        invalidPin = pin.isFailure
        invalid = false
        if (!invalidPin) {
            val candidate = runCatching {
                original.copy(title = title.trim(), description = description.trim(), location = place.trim(),
                    start = inputInstant(start), end = inputInstant(end), contact = contact.trim(),
                    mapPin = pin.getOrThrow()).also(Listing::validate)
            }.getOrNull()
            invalid = candidate == null
            if (candidate != null) onSave(candidate)
        }
    }) { Text(stringResource(R.string.tg_save_draft)) }
}

@Composable
private fun ReviewDraft(draft: Draft, snapshot: Snapshot, canWrite: Boolean, onPublish: () -> Unit, onResolve: (Boolean) -> Unit) {
    Text(stringResource(R.string.tg_review_draft, draft.changes.size), style = MaterialTheme.typography.titleLarge)
    val stale = draft.base != snapshot.id
    if (stale) Text(stringResource(R.string.tg_conflict))
    for ((id, local) in draft.changes) {
        val remote = snapshot.listings.firstOrNull { it.id == id }
        CatalogCard {
            if (stale && remote != null) {
                Text(stringResource(R.string.tg_current_version), style = MaterialTheme.typography.labelLarge)
                Text(remote.title)
                ListingInformation(remote)
                remote.mapPin?.let { Text(stringResource(R.string.tg_map_pin_at, it.latitudeText, it.longitudeText)) }
                if (remote.contact.isNotBlank()) Text(remote.contact)
            }
            Text(local?.title ?: remote?.title ?: id)
            if (local == null) Text(stringResource(R.string.tg_remove))
            else {
                ListingInformation(local)
                local.mapPin?.let { Text(stringResource(R.string.tg_map_pin_at, it.latitudeText, it.longitudeText)) }
                if (local.contact.isNotBlank()) Text(local.contact)
            }
        }
    }
    if (stale) OutlinedButton(enabled = canWrite, onClick = { onResolve(true) }) { Text(stringResource(R.string.tg_reapply)) }
    else Button(enabled = canWrite, onClick = onPublish) { Text(stringResource(R.string.tg_publish)) }
    TextButton(enabled = canWrite, onClick = { onResolve(false) }) { Text(stringResource(R.string.tg_discard)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Enrollment(model: TelegramModel, view: TelegramView) {
    var token by remember { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val join = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            model.openInvite(uri, password)
            password = ""
        }
    }
    Text(stringResource(R.string.tg_setup), style = MaterialTheme.typography.titleLarge)
    if (view.demo) {
        Button(enabled = !view.busy, onClick = { model.execute { create("", "") } }) { Text(stringResource(R.string.tg_create)) }
        for (admin in listOf(false, true)) {
            OutlinedButton(enabled = !view.busy, onClick = { model.execute { importInvite(sampleInvite(admin), "") } }) {
                Text(stringResource(if (admin) R.string.tg_demo_join_admin else R.string.tg_demo_join_reader))
            }
        }
    } else {
        Text(stringResource(R.string.tg_setup_hint))
        CatalogField(stringResource(R.string.tg_token), token, { token = it }, keyboard = secretKeyboard,
            transformation = PasswordVisualTransformation())
        CatalogField(stringResource(R.string.tg_group), group, { group = it })
        Button(enabled = !view.busy && token.isNotBlank() && group.isNotBlank(), onClick = {
            val submitted = token
            token = ""
            model.execute { create(submitted, group) }
        }) { Text(stringResource(R.string.tg_create)) }
        CatalogField(stringResource(R.string.tg_invite_password), password, { password = it }, keyboard = secretKeyboard,
            transformation = PasswordVisualTransformation())
        OutlinedButton(enabled = !view.busy && password.length in 12..256, onClick = { join.launch(arrayOf("application/json", "application/octet-stream")) }) {
            Text(stringResource(R.string.tg_join_or_recover))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccessPanel(model: TelegramModel, view: TelegramView, isOwner: Boolean, onRota: () -> Unit,
                        dark: String, onDark: (String) -> Unit, onLanguageChange: (String) -> Unit, onReset: () -> Unit) {
    val current = view.workspace.published
    val actor = view.workspace.connection?.actor
    val language = LocalContext.current.resources.configuration.locales[0].language
    var password by remember { mutableStateOf("") }
    var inviteFor by rememberSaveable { mutableStateOf<String?>(null) }
    var restore by rememberSaveable { mutableStateOf(false) }
    var reset by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.saveInvite(uri, inviteFor, password)
        password = ""
    }
    Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
    FlowRow {
        for ((key, name) in listOf("ar" to "العربية", "en" to "English")) {
            FilterChip(selected = language == key, onClick = { if (language != key) onLanguageChange(key) },
                label = { Text(name) }, modifier = Modifier.padding(end = 4.dp))
        }
    }
    FlowRow {
        for ((key, resource) in listOf("system" to R.string.tg_system, "light" to R.string.tg_light, "dark" to R.string.tg_dark)) {
            FilterChip(dark == key, { onDark(key) }, label = { Text(stringResource(resource)) }, modifier = Modifier.padding(end = 4.dp))
        }
    }
    if (view.workspace.connection != null) {
        Text(current?.editorName(actor) ?: stringResource(R.string.tg_reader))
    }
    if (actor == ownerId && current != null) {
        Button(enabled = isOwner, onClick = onRota) { Text(stringResource(R.string.tg_rota)) }
        OutlinedButton(enabled = isOwner && current.parent != null, onClick = { restore = true }) {
            Text(stringResource(R.string.tg_restore))
        }
        if (isOwner) {
            if (!view.demo) {
                // Every invite embeds the bot token, so even a reader invite can write to Telegram directly.
                Text(stringResource(R.string.tg_invite_warning), color = MaterialTheme.colorScheme.error)
                CatalogField(stringResource(R.string.tg_invite_password), password, { password = it },
                    keyboard = secretKeyboard, transformation = PasswordVisualTransformation())
                Text(stringResource(R.string.tg_owner_backup_hint))
                OutlinedButton(enabled = password.length in 12..256, onClick = {
                    inviteFor = ownerId
                    export.launch("munassiq-owner-backup.json")
                }) { Text(stringResource(R.string.tg_owner_backup)) }
            }
            for ((id, name) in listOf(null to stringResource(R.string.tg_reader)) + current.editors.map { it.id to it.name }) {
                TextButton(enabled = view.demo || password.length >= 12, onClick = {
                    inviteFor = id
                    export.launch(if (view.demo) "munassiq-demo-invite.json" else "munassiq-invite.json")
                }) { Text(stringResource(R.string.tg_invite_for, name)) }
            }
        }
    }
    if (!view.demo) {
        val needsBackup = actor == ownerId && view.workspace.ownerRecovery?.saved != true
        if (needsBackup) Text(stringResource(R.string.tg_reset_needs_backup))
        OutlinedButton(enabled = !view.busy && !needsBackup, onClick = { reset = true }) {
            Text(stringResource(R.string.tg_reset_local))
        }
    }
    if (reset) AlertDialog(onDismissRequest = { reset = false }, text = { Text(stringResource(R.string.tg_reset_question)) },
        confirmButton = { TextButton(onClick = { reset = false; onReset() }) { Text(stringResource(R.string.tg_confirm)) } },
        dismissButton = { TextButton(onClick = { reset = false }) { Text(label("back")) } })
    if (restore) AlertDialog(onDismissRequest = { restore = false }, text = { Text(stringResource(R.string.tg_restore_question)) },
        confirmButton = { TextButton(onClick = { restore = false; model.execute { session.restore() } }) { Text(stringResource(R.string.tg_confirm)) } },
        dismissButton = { TextButton(onClick = { restore = false }) { Text(label("back")) } })
}

@Composable
private fun DemoPanel(model: TelegramModel, view: TelegramView, onEnrollment: () -> Unit) {
    Text(stringResource(R.string.tg_demo_controls), style = MaterialTheme.typography.titleLarge)
    val workspace = view.workspace
    val current = workspace.published
    Text(dateText(model.now()))
    if (workspace.connection != null) {
        for ((id, name) in listOf(null to stringResource(R.string.tg_reader), ownerId to stringResource(R.string.tg_owner)) +
            current?.editors.orEmpty().map { it.id to it.name }) {
            FilterChip(workspace.connection.actor == id, { model.execute { session.demoActor(id) } }, enabled = !view.busy,
                label = { Text(name) })
        }
    }
    for ((action, title) in listOf(
        DemoAction.ADVANCE to R.string.tg_demo_advance, DemoAction.OFFLINE to R.string.tg_demo_offline,
        DemoAction.RACE to R.string.tg_demo_race, DemoAction.INTERRUPT to R.string.tg_demo_interrupt,
        DemoAction.RESET to R.string.tg_demo_reset
    )) {
        OutlinedButton(enabled = !view.busy, onClick = { model.simulate(action) }) { Text(stringResource(title)) }
        if (view.simulated == action) Text(stringResource(R.string.tg_demo_applied))
    }
    OutlinedButton(enabled = !view.busy, onClick = onEnrollment) { Text(stringResource(R.string.tg_demo_enroll)) }
}

@Composable
internal fun Snapshot.editorName(actor: String?): String? = when (actor) {
    null -> null
    ownerId -> stringResource(R.string.tg_owner)
    else -> editors.firstOrNull { it.id == actor }?.name
}

@Composable
private fun dateText(value: Instant): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    val formatter = remember(locale) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale) }
    return formatter.format(value.atZone(catalogZone))
}

private fun Instant?.localInput() = this?.atZone(catalogZone)?.toLocalDateTime()?.let {
    DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).format(it)
}.orEmpty()

private fun inputInstant(value: String): Instant? {
    if (value.isBlank()) return null
    val normalized = value.trim().map { character ->
        val digit = Character.digit(character, 10)
        if (digit >= 0) ('0'.code + digit).toChar() else character
    }.joinToString("").replace(' ', 'T')
    val parsed = LocalDateTime.parse(normalized)
    val offsets = catalogZone.rules.getValidOffsets(parsed)
    requireCatalog(offsets.size == 1, Problem.INPUT)
    return parsed.toInstant(offsets.single())
}

private fun ListingKind.catalogKey() = if (this == ListingKind.EVENT) "events" else "services"
private fun Problem.labelId() = when (this) {
    Problem.INPUT -> R.string.tg_form_invalid
    Problem.TURN -> R.string.tg_turn_required
    Problem.CONFLICT -> R.string.tg_conflict
    Problem.UNCERTAIN -> R.string.tg_uncertain
    Problem.CONNECTION -> R.string.tg_connection
    Problem.INVALID -> R.string.tg_invalid
    Problem.ACCESS -> R.string.tg_access
    Problem.EMPTY -> R.string.tg_empty
    Problem.RATE_LIMIT -> R.string.tg_rate_limited
    Problem.STORAGE -> R.string.tg_storage
    Problem.STORAGE_WRITE -> R.string.tg_storage_write
}
