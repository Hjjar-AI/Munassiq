package org.munassiq.app.telegram

import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Duration
import java.time.Instant

internal const val telegramReleases = "https://github.com/Hjjar-AI/Munassiq/releases"
private enum class TelegramPage { CATALOG, DETAILS, EDIT, REVIEW, ROTA, SETTINGS, CREATE, DEMO }
internal data class TelegramPrompt(val text: String, val action: String, val destructive: Boolean = false, val run: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramScreen(model: TelegramModel, onLanguageChange: (String) -> Unit) {
    val view by model.state.collectAsStateWithLifecycle()
    val workspace = view.workspace
    val current = workspace.published
    val actor = workspace.connection?.actor
    val owner = actor == ownerId
    val editor = owner || current?.editors?.any { it.id == actor } == true
    val needsBackup = owner && !view.demo && current != null && workspace.ownerRecovery?.verified != true
    val draft = workspace.drafts[actor]?.takeIf { editor }
    val context = LocalContext.current
    val display = remember(context) { context.getSharedPreferences("display", 0) }
    val preferences = remember(context) { TelegramPreferences(context) }
    var dark by rememberSaveable { mutableStateOf(display.getString("theme", "system") ?: "system") }
    var preferenceVersion by remember { mutableIntStateOf(0) }
    val appearance = remember(preferenceVersion) { preferences.dynamicColor to preferences.hijri }
    var stack by rememberSaveable { mutableStateOf(arrayListOf(TelegramPage.CATALOG.name)) }
    val page = TelegramPage.valueOf(stack.last())
    SecureTelegramScreen(view.ready && !view.demo && (
        page == TelegramPage.CREATE || page == TelegramPage.SETTINGS && owner ||
            page == TelegramPage.CATALOG && workspace.connection == null))
    var kind by rememberSaveable { mutableStateOf(ListingKind.EVENT.name) }
    val selectedKind = ListingKind.valueOf(kind)
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    var duplicate by rememberSaveable { mutableStateOf(false) }
    var editorDirty by rememberSaveable { mutableStateOf(false) }
    var prompt by remember { mutableStateOf<TelegramPrompt?>(null) }
    var privacy by rememberSaveable { mutableStateOf(!preferences.privacySeen) }
    var tick by remember { mutableStateOf(model.now()) }
    var trusted by remember { mutableStateOf(model.trustedTime()) }
    val listing = selection?.let { id ->
        if (draft?.changes?.containsKey(id) == true) draft.changes[id]
        else current?.listings?.firstOrNull { it.id == id }
    }
    LaunchedEffect(view) {
        do {
            tick = model.now()
            trusted = model.trustedTime()
            if (view.demo) break
            val handoff = current?.rota?.let { it.active(tick)?.until ?: it.next(tick)?.from }
            val wait = handoff?.let { Duration.between(tick, it).toMillis() + 100 } ?: 10_000L
            delay(wait.coerceIn(1000L, 10_000L))
        } while (true)
    }
    val turn = trusted?.let { current?.rota?.active(it) }
    val allowPublication = editor && actor == turn?.editor && workspace.attempt == null && workspace.move == null
    val allowDraft = editor && workspace.attempt == null && workspace.move == null
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun feedback(message: Int) { scope.launch { snackbar.showSnackbar(context.getString(message)) } }
    fun launch(intent: Intent, fallback: Intent? = null) {
        if (runCatching { context.startActivity(intent) }.isFailure &&
            (fallback == null || runCatching { context.startActivity(fallback) }.isFailure)) feedback(R.string.no_handler)
    }
    fun open(url: String) {
        val uri = Uri.parse(url)
        launch(Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri))
    }
    fun copy(value: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), value))
        feedback(R.string.tg_copied)
    }
    fun push(target: TelegramPage) {
        if (page != target) stack = ArrayList(stack + target.name)
    }
    fun home() { stack = arrayListOf(TelegramPage.CATALOG.name); editorDirty = false }
    fun back() {
        if (page == TelegramPage.ROTA) model.rotaDraft = null
        if (page == TelegramPage.EDIT) editorDirty = false
        if (page == TelegramPage.CREATE) model.enrollmentToken = ""
        if (page == TelegramPage.SETTINGS) { model.clearExportPassword(); model.verificationPassword = "" }
        if (stack.size > 1) stack = ArrayList(stack.dropLast(1))
    }
    fun ask(message: Int, action: Int, destructive: Boolean = false, run: () -> Unit) {
        prompt = TelegramPrompt(context.getString(message), context.getString(action), destructive, run)
    }
    fun requestBack() {
        if (page == TelegramPage.EDIT && editorDirty || page == TelegramPage.ROTA && model.rotaDraft?.dirty == true)
            ask(R.string.tg_leave_changes, R.string.tg_discard, true, ::back)
        else back()
    }
    fun changePreference() {
        preferenceVersion++
        model.preferencesChanged()
    }
    fun share(message: String) = launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, message), context.getString(R.string.share)))
    fun startNew() { selection = null; duplicate = false; editorDirty = false; push(TelegramPage.EDIT) }
    fun startEdit(value: Listing, copyListing: Boolean) {
        selection = value.id; kind = value.kind.name; duplicate = copyListing; editorDirty = false
        push(TelegramPage.EDIT)
    }
    BackHandler(stack.size > 1) { requestBack() }
    LaunchedEffect(page, listing?.id) { if (page == TelegramPage.DETAILS && listing == null) home() }
    LaunchedEffect(model.inviteUri, workspace.connection?.project) {
        if (model.inviteUri != null && workspace.connection != null) {
            val result = snackbar.showSnackbar(context.getString(R.string.tg_already_connected), context.getString(R.string.settings))
            model.inviteUri = null
            if (result == SnackbarResult.ActionPerformed) stack = arrayListOf(TelegramPage.CATALOG.name, TelegramPage.SETTINGS.name)
        }
    }
    val arabic = context.resources.configuration.locales[0].language == "ar"
    val arabicFont = remember { FontFamily(Font(R.font.noto_sans_arabic_regular), Font(R.font.noto_sans_arabic_bold, FontWeight.Bold)) }
    CompositionLocalProvider(LocalTelegramHijri provides appearance.second) {
        MunassiqTheme(dark == "dark" || dark == "system" && isSystemInDarkTheme(), dynamic = appearance.first,
            font = if (arabic) arabicFont else FontFamily.SansSerif, compactEnglish = !arabic) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(when (page) {
                            TelegramPage.CATALOG -> R.string.app_name
                            TelegramPage.DETAILS -> if (selectedKind == ListingKind.EVENT) R.string.tg_event_details else R.string.tg_service_details
                            TelegramPage.EDIT -> if (listing != null && !duplicate) R.string.edit else selectedKind.newLabel()
                            TelegramPage.REVIEW -> R.string.tg_draft_section
                            TelegramPage.ROTA -> R.string.tg_rota
                            TelegramPage.SETTINGS -> R.string.settings
                            TelegramPage.CREATE -> R.string.tg_create
                            TelegramPage.DEMO -> R.string.tg_demo_controls
                        }), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { if (stack.size > 1) GlyphAction("back", R.string.back, onClick = ::requestBack) },
                        actions = {
                            if (view.demo && page == TelegramPage.CATALOG) {
                                TextButton(onClick = { push(TelegramPage.DEMO) }) { Text(stringResource(R.string.tg_demo_badge)) }
                            }
                            if (page != TelegramPage.CREATE && page != TelegramPage.DEMO && workspace.connection != null)
                                GlyphAction("refresh", R.string.tg_refresh, !view.busy) { model.refresh() }
                            if (page == TelegramPage.CATALOG)
                                GlyphAction("settings", R.string.settings) { push(TelegramPage.SETTINGS) }
                        })
                },
                bottomBar = {
                    if (page == TelegramPage.CATALOG && current != null) NavigationBar {
                        for (tab in ListingKind.entries) NavigationBarItem(selected = selectedKind == tab,
                            onClick = { kind = tab.name }, icon = { AppGlyph(tab.glyph()) },
                            label = { Text(stringResource(tab.label())) })
                    }
                },
                floatingActionButton = {
                    if (page == TelegramPage.CATALOG && current != null && editor) {
                        ExtendedFloatingActionButton(onClick = { if (allowDraft && !view.busy) startNew() },
                            modifier = Modifier.semantics { if (!allowDraft || view.busy) disabled() },
                            icon = { AppGlyph("plus") }, text = { Text(stringResource(selectedKind.newLabel())) })
                    }
                },
                snackbarHost = { SnackbarHost(snackbar) }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (view.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (page == TelegramPage.CATALOG && needsBackup) InlineBanner(
                        stringResource(R.string.tg_backup_reminder), Tone.Warning,
                        Modifier.widthIn(max = 640.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                        actionLabel = stringResource(R.string.tg_verify_backup),
                        onAction = { push(TelegramPage.SETTINGS) }, live = true)
                    val offline = view.error == Problem.CONNECTION && current != null
                    val pending = workspace.attempt != null || workspace.move != null
                    val showPending = pending && page != TelegramPage.CATALOG
                    if (showPending) InlineBanner(stringResource(R.string.tg_uncertain), Tone.Warning,
                        Modifier.widthIn(max = 640.dp).padding(horizontal = 12.dp),
                        actionLabel = stringResource(R.string.tg_verify).takeUnless { view.busy },
                        onAction = { model.execute(after = ::home) { session.releaseAttempt() } }, live = true)
                    val error = view.error
                    if (error != null && error != Problem.UNCERTAIN && !(offline && page == TelegramPage.CATALOG)) {
                        val action = when (error) {
                            Problem.OUTDATED -> stringResource(R.string.tg_github_update)
                            Problem.CONNECTION, Problem.TLS, Problem.RATE_LIMIT -> stringResource(R.string.retry)
                            else -> null
                        }
                        InlineBanner(stringResource(error.labelId()), if (error == Problem.RATE_LIMIT || error == Problem.OUTDATED) Tone.Warning else Tone.Error,
                            Modifier.widthIn(max = 640.dp).padding(12.dp), actionLabel = action?.takeUnless { view.busy },
                            onAction = { if (error == Problem.OUTDATED) open(telegramReleases) else model.refresh() },
                            onDismiss = if (view.ready) model::dismissError else null,
                            dismissDescription = stringResource(R.string.close), live = true)
                    }
                    Crossfade(page, label = "telegram-page") { destination ->
                        when (destination) {
                            TelegramPage.CATALOG -> when {
                                !view.ready && view.busy -> TelegramPane { repeat(3) { SkeletonCard() } }
                                !view.ready -> TelegramPane { EmptyState("alert", stringResource(R.string.tg_storage)) }
                                workspace.connection == null && !pending -> TelegramPane {
                                    TelegramEnrollment(model, view, onCreate = { push(TelegramPage.CREATE) })
                                }
                                else -> TelegramCatalogList(view, selectedKind, turn, tick, trusted != null, draft,
                                    preferences.archiveDelay, preferences.archiveVisible, onArchive = { preferences.archiveVisible = it; preferenceVersion++ },
                                    preferenceVersion = preferenceVersion, onRefresh = { model.refresh() },
                                    onDetails = { selection = it; push(TelegramPage.DETAILS) },
                                    onReview = { push(TelegramPage.REVIEW) },
                                    onVerify = { model.execute { session.releaseAttempt() } }, onAbandon = {
                                        ask(R.string.tg_abandon_question, R.string.tg_abandon, true) { model.execute { session.abandonSetup() } }
                                    })
                            }
                            TelegramPage.SETTINGS -> TelegramPane {
                                TelegramAccess(model, view, owner, allowPublication, dark, preferences, preferenceVersion,
                                    onPreference = ::changePreference, onLanguage = onLanguageChange,
                                    onTheme = { selected ->
                                        dark = selected; display.edit().putString("theme", selected).apply()
                                        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(UiModeManager::class.java)
                                            .setApplicationNightMode(when (selected) {
                                                "light" -> UiModeManager.MODE_NIGHT_NO
                                                "dark" -> UiModeManager.MODE_NIGHT_YES
                                                else -> UiModeManager.MODE_NIGHT_AUTO
                                            })
                                    }, onRota = {
                                        if (current != null) model.rotaDraft = RotaDraft(current.id, current.editors,
                                            workspace.importedRota ?: current.rota, dirty = workspace.importedRota != null)
                                        push(TelegramPage.ROTA)
                                    }, onMove = { push(TelegramPage.CREATE) }, onReset = { model.resetLocalData(); home() },
                                    ask = { prompt = it }, copy = ::copy, open = ::open, launch = { launch(it) })
                            }
                            TelegramPage.CREATE -> TelegramPane {
                                TelegramCreate(model, view, importing = workspace.connection != null, onSuccess = ::home)
                            }
                            TelegramPage.DETAILS -> if (listing != null) TelegramPane {
                                ListingDetail(listing, current?.categories.orEmpty(), view, tick,
                                    unpublished = draft?.changes?.containsKey(listing.id) == true,
                                    canEdit = allowDraft, preferences = preferences, preferenceVersion = preferenceVersion,
                                    onPreference = ::changePreference, onBookmark = { model.execute { session.bookmark(listing.id) } },
                                    onEdit = { startEdit(listing, false) }, onDuplicate = { startEdit(listing, true) },
                                    onRemove = { ask(R.string.tg_remove_question, R.string.tg_remove, true) {
                                        model.execute(after = ::home) { session.edit(listing.id, null) }
                                    } }, load = model::mapPreview, open = ::open, launch = ::launch, copy = ::copy, share = ::share)
                            }
                            TelegramPage.EDIT -> if (current != null) TelegramListingEditor(listing, selectedKind, duplicate,
                                categories = current.categories, busy = view.busy, canSave = allowDraft, map = model::mapPreview,
                                demo = view.demo, onDirty = { if (page == TelegramPage.EDIT) editorDirty = it }, onSave = { value ->
                                    model.execute(after = {
                                        home()
                                        scope.launch {
                                            if (snackbar.showSnackbar(context.getString(R.string.tg_draft_saved),
                                                    context.getString(R.string.tg_draft_section)) == SnackbarResult.ActionPerformed) {
                                                stack = arrayListOf(TelegramPage.CATALOG.name, TelegramPage.REVIEW.name)
                                            }
                                        }
                                    }) { session.edit(value.id, value) }
                                })
                            TelegramPage.REVIEW -> if (draft != null && current != null) TelegramPane {
                                TelegramDraftReview(draft, current, allowPublication, !view.busy, onPublish = { message ->
                                    prompt = TelegramPrompt(message, context.getString(R.string.tg_publish)) {
                                        model.execute(after = { home(); feedback(R.string.tg_published_success) }) { session.publishDraft() }
                                    }
                                }, onResolve = { reapply ->
                                    if (reapply) model.execute { session.reviewDraft(true) }
                                    else ask(R.string.tg_discard_question, R.string.tg_discard, true) {
                                        model.execute(after = ::home) { session.reviewDraft(false) }
                                    }
                                })
                            }
                            TelegramPage.ROTA -> if (current != null) TelegramPane {
                                RotaEditor(model, current, tick, owner && allowPublication && !view.busy &&
                                    (workspace.importedRota == null || workspace.ownerRecovery?.verified == true),
                                    ask = { prompt = it }, onSave = { expected, admins, schedule ->
                                        model.execute(after = { back(); feedback(R.string.tg_published_success) }) {
                                            session.publishRota(expected, admins, schedule)
                                        }
                                    })
                            }
                            TelegramPage.DEMO -> TelegramPane {
                                TelegramDemoPanel(model, view, { push(TelegramPage.CREATE) }, ::feedback)
                            }
                        }
                    }
                }
            }
            if (privacy && !view.demo && view.ready) {
                AlertDialog(onDismissRequest = { preferences.privacySeen = true; privacy = false },
                    title = { Text(stringResource(R.string.tg_privacy)) }, text = { Text(stringResource(R.string.tg_privacy_text)) },
                    confirmButton = { TextButton(onClick = { preferences.privacySeen = true; privacy = false }) { Text(stringResource(R.string.close)) } })
            }
            prompt?.let { dialog ->
                AlertDialog(onDismissRequest = { prompt = null }, text = { Text(dialog.text) }, confirmButton = {
                    TextButton(onClick = { prompt = null; dialog.run() }) {
                        Text(dialog.action, color = if (dialog.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                    }
                }, dismissButton = { TextButton(onClick = { prompt = null }) { Text(stringResource(R.string.tg_cancel)) } })
            }
        }
    }
}

@Composable
internal fun TelegramPane(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxHeight().fillMaxWidth().imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun GlyphAction(glyph: String, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val description = stringResource(label)
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        AppGlyph(glyph, color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal val LocalTelegramHijri = compositionLocalOf { false }
internal fun ListingKind.glyph() = if (this == ListingKind.EVENT) "events" else "services"
internal fun ListingKind.label() = if (this == ListingKind.EVENT) R.string.events else R.string.services
internal fun ListingKind.newLabel() = if (this == ListingKind.EVENT) R.string.new_event else R.string.new_service

@Composable
internal fun Snapshot.editorName(actor: String?): String? = when (actor) {
    ownerId -> stringResource(R.string.tg_owner)
    null -> null
    else -> editors.firstOrNull { it.id == actor }?.name
}

internal fun Problem.labelId() = when (this) {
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
    Problem.OUTDATED -> R.string.tg_outdated
    Problem.FILE -> R.string.tg_file_error
    Problem.PASSWORD -> R.string.tg_password_error
    Problem.TLS -> R.string.tg_tls_error
    Problem.TOKEN -> R.string.tg_token_error
    Problem.GROUP -> R.string.tg_group_error
    Problem.MIGRATED -> R.string.tg_migrated
    Problem.SUPERGROUP -> R.string.tg_supergroup
    Problem.PUBLIC_GROUP -> R.string.tg_public_group
    Problem.PIN_PERMISSION -> R.string.tg_pin_right
    Problem.FOREIGN_PIN -> R.string.tg_foreign_pin
}
