package org.munassiq.app.telegram

import android.Manifest
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.munassiq.app.R
import org.munassiq.app.imports.CatalogImportName
import org.munassiq.app.imports.CatalogImportScreen
import org.munassiq.app.ui.*
import java.time.Duration
import java.time.Instant

internal const val telegramReleases = "https://github.com/Hjjar-AI/Munassiq/releases"
internal const val telegramNewListingTag = "telegram-new-listing"

internal data class TelegramPrompt(val text: String, val action: String, val destructive: Boolean = false, val run: () -> Unit)

private val listPages = listOf(TelegramPage.CATALOG, TelegramPage.SAVED, TelegramPage.REMINDERS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramScreen(
    model: TelegramModel, onDemoWorkspaceChanged: () -> Unit, onLanguageChange: (String) -> Unit
) {
    val view = model.state.collectAsStateWithLifecycle().value
    val workspace = view.workspace
    val current = workspace.published
    val actor = workspace.connection?.actor
    val owner = actor == ownerId
    val editor = owner || current?.editors?.any { it.id == actor } == true
    val needsBackup = owner && !view.demo && current != null && workspace.ownerRecovery?.verified != true
    val draft = workspace.drafts[actor]?.takeIf { editor }
    val draftBase = draft?.base ?: current?.id
    val context = LocalContext.current
    val touchView = LocalView.current
    val display = remember(context) { context.getSharedPreferences("display", 0) }
    val preferences = remember(context) { TelegramPreferences(context) }
    var themePreference by rememberSaveable { mutableStateOf(display.getString("theme", "system") ?: "system") }
    val theme = CatalogThemeMode.fromPreference(themePreference)
    var preferenceVersion by remember { mutableIntStateOf(0) }
    val appearance = remember(preferenceVersion) { preferences.dynamicColor to preferences.hijri }
    val navigator = rememberTelegramNavigator()
    val page = navigator.page
    val tabs = ListingKind.entries
    val pager = rememberPagerState(initialPage = navigator.kind.ordinal) { tabs.size }
    LaunchedEffect(page, pager.settledPage) {
        if (page == TelegramPage.CATALOG && navigator.kind.ordinal != pager.settledPage) {
            navigator.show(tabs[pager.settledPage])
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val workspaceKey = workspace.connection?.project.orEmpty()
    val catalogState = key(workspaceKey) { rememberSaveableStateHolder() }
    var lastListings by remember(workspaceKey) { mutableStateOf<Map<String, Listing>?>(null) }
    var catalogUpdates by remember(workspaceKey) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(workspaceKey, current) {
        if (current != null) {
            val listings = current.listings.associateBy(Listing::id)
            lastListings?.let { previous ->
                catalogUpdates = catalogUpdates.intersect(listings.keys) + listings.keys.filter { listings[it] != previous[it] }
            }
            lastListings = listings
        }
    }

    SecureTelegramScreen(view.ready && !view.demo && (
        page == TelegramPage.CREATE || page == TelegramPage.SETTINGS && (owner || navigator.section == AccessSection.SWITCH) ||
            page == TelegramPage.CATALOG && workspace.connection == null))
    var prompt by remember { mutableStateOf<TelegramPrompt?>(null) }
    var privacy by rememberSaveable { mutableStateOf(!preferences.privacySeen) }
    var tick by remember { mutableStateOf(model.now()) }
    var trusted by remember { mutableStateOf(model.trustedTime()) }
    val listing = navigator.selection?.let { id ->
        if (draft?.changes?.containsKey(id) == true) draft.changes[id]
        else current?.listings?.firstOrNull { it.id == id }
    }
    LaunchedEffect(lifecycle, page, navigator.kind, current) {
        if (!view.demo && page == TelegramPage.CATALOG && navigator.kind == ListingKind.EVENT && current != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.markEventsShown(current) }
        }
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
    val allowDraft = editor && workspace.attempt == null && workspace.move == null
    val publishReason = turnReason(workspace, turn, tick, trusted != null)
    val publishingPage = page == TelegramPage.REVIEW || page == TelegramPage.ROTA ||
        page == TelegramPage.SETTINGS && navigator.section in listOf(AccessSection.ADMIN, AccessSection.BACKUP)
    val refreshTurn = !view.demo && trusted == null && publishingPage && editor && current != null
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    fun feedback(message: Int) { scope.launch { snackbar.showSnackbar(context.getString(message)) } }
    /** Shows what happened, with one thing to do about it. */
    fun offer(message: Int, action: Int, run: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(context.getString(message), context.getString(action), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) run()
        }
    }
    fun finishDraftEdit(showSaved: Boolean) {
        val saved = model.state.value.workspace
        val pending = saved.drafts[actor]
        if (pending != null && pending.base != saved.published?.id) {
            navigator.jump(TelegramPage.REVIEW)
        } else {
            navigator.home()
            if (showSaved) offer(R.string.tg_draft_saved, R.string.tg_draft_section) { navigator.jump(TelegramPage.REVIEW) }
        }
    }
    fun launch(intent: Intent, fallback: Intent? = null) {
        if (runCatching { context.startActivity(intent) }.isFailure &&
            (fallback == null || runCatching { context.startActivity(fallback) }.isFailure)) feedback(R.string.no_handler)
    }
    fun open(url: String) {
        val uri = Uri.parse(url)
        launch(Intent(if (uri.scheme == "tel") Intent.ACTION_DIAL else Intent.ACTION_VIEW, uri))
    }
    fun copy(value: String, message: Int = R.string.tg_copied) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), value))
        feedback(message)
    }
    fun share(message: String) = launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, message), context.getString(R.string.share)))
    fun back() {
        if (page == TelegramPage.ROTA) model.rotaDraft = null
        if (page == TelegramPage.EDIT) navigator.editorDirty = false
        if (page == TelegramPage.CREATE) model.enrollmentToken = ""
        if (page == TelegramPage.SETTINGS) {
            model.clearExportPassword()
            model.verificationPassword = ""
            if (navigator.section == AccessSection.SWITCH) {
                model.inviteUri = null
                model.invitePassword = ""
            }
            if (navigator.section != null) {
                navigator.section = null
                return
            }
        }
        navigator.pop()
    }
    fun ask(message: Int, action: Int, destructive: Boolean = false, run: () -> Unit) {
        prompt = TelegramPrompt(context.getString(message), context.getString(action), destructive, run)
    }
    fun requestBack() {
        if (page == TelegramPage.EDIT && navigator.editorDirty || page == TelegramPage.ROTA && model.rotaDraft?.dirty == true)
            ask(R.string.tg_leave_changes, R.string.tg_discard, true, ::back)
        else back()
    }
    fun startRota(snapshot: Snapshot) {
        model.rotaDraft = RotaDraft(snapshot.project, snapshot.id, snapshot.editors,
            workspace.importedRota ?: snapshot.rota, dirty = workspace.importedRota != null)
    }
    fun changePreference() {
        preferenceVersion++
        model.preferencesChanged()
    }
    val reminderPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changePreference() }
    /** Removing an event from Saved also silences its reminder, so say that and offer a way back. */
    fun toggleBookmark(target: Listing) {
        val saved = target.id in workspace.bookmarks
        val reminded = saved && target.start?.isAfter(tick) == true && target.id in preferences.reminders(workspaceKey)
        model.toggleBookmark(target.id) {
            if (saved) {
                offer(if (reminded) R.string.tg_unsaved_reminder else R.string.tg_unsaved, R.string.tg_undo) {
                    model.toggleBookmark(target.id, applyDefaultReminder = false)
                }
            } else {
                touchView.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
                    else HapticFeedbackConstants.VIRTUAL_KEY)
                if (Build.VERSION.SDK_INT >= 33 && !preferences.favoriteReminderPermissionRequested &&
                    preferences.reminders(workspaceKey)[target.id]?.let { target.start?.isAfter(model.now().plusSeconds(it * 60L)) } == true &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    preferences.favoriteReminderPermissionRequested = true
                    reminderPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
    BackHandler(navigator.canGoBack) { requestBack() }
    LaunchedEffect(page, listing?.id) { if (page == TelegramPage.DETAILS && listing == null) navigator.home() }
    LaunchedEffect(model.requestedListing, current) {
        val id = model.requestedListing ?: return@LaunchedEffect
        if (current == null) return@LaunchedEffect
        model.requestedListing = null
        // Leave unsaved work alone; the notification can be found again in Saved.
        if (page != TelegramPage.EDIT && page != TelegramPage.ROTA && current.listings.any { it.id == id }) {
            navigator.home()
            navigator.openListing(id)
        }
    }
    LaunchedEffect(model.requestedSavedUpdates, workspaceKey) {
        val project = model.requestedSavedUpdates ?: return@LaunchedEffect
        if (workspaceKey.isEmpty()) return@LaunchedEffect
        model.requestedSavedUpdates = null
        if (project == workspaceKey && page != TelegramPage.EDIT && page != TelegramPage.ROTA) {
            navigator.jump(TelegramPage.YOU, TelegramPage.SAVED)
        }
    }
    LaunchedEffect(model.inviteUri, workspace.connection?.project) {
        if (model.inviteUri != null && workspace.connection != null && navigator.section != AccessSection.SWITCH) {
            if (view.demo) {
                model.inviteUri = null
                snackbar.showSnackbar(context.getString(R.string.tg_already_connected))
            } else {
                val result = snackbar.showSnackbar(context.getString(R.string.tg_replacement_invite_selected),
                    context.getString(R.string.tg_switch_catalog))
                if (result == SnackbarResult.ActionPerformed && navigator.page !in listOf(TelegramPage.EDIT, TelegramPage.ROTA)) {
                    navigator.section = AccessSection.SWITCH
                    navigator.jump(TelegramPage.SETTINGS)
                } else {
                    model.inviteUri = null
                    model.invitePassword = ""
                }
            }
        }
    }
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    val arabicFont = CatalogArabicFont()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    CompositionLocalProvider(LocalTelegramHijri provides appearance.second) {
        MunassiqTheme(theme.isDark(isSystemInDarkTheme()), dynamic = appearance.first,
            font = if (arabic) arabicFont else FontFamily.SansSerif, compactEnglish = !arabic, arabic = arabic,
            black = theme == CatalogThemeMode.BLACK) {
            Scaffold(
                topBar = {
                    CatalogHeader(stringResource(navigator.title(listing)),
                        onBack = if (!navigator.inRoot && navigator.canGoBack || navigator.section != null && page == TelegramPage.SETTINGS) ::requestBack else null,
                        actions = {
                            if (view.demo && page == TelegramPage.CATALOG)
                                TextButton(onClick = { navigator.push(TelegramPage.DEMO) }) { Text(stringResource(R.string.tg_demo_badge)) }
                            if (page == TelegramPage.CATALOG) {
                                if (current == null) GlyphAction(Glyph.SETTINGS, R.string.settings) { navigator.openSettings() }
                                else CatalogYouAction { navigator.push(TelegramPage.YOU) }
                            }
                        })
                },
                bottomBar = {
                    if (navigator.inRoot && current != null) NavigationBar {
                        for (tab in tabs) NavigationBarItem(selected = pager.currentPage == tab.ordinal,
                            onClick = { scope.launch { pager.animateScrollToPage(tab.ordinal) } }, icon = { AppGlyph(tab.glyph(), Modifier.size(24.dp)) },
                            label = { Text(stringResource(tab.label())) }, colors = catalogTabColors())
                    }
                },
                snackbarHost = { SnackbarHost(snackbar) }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                    NoticeStack(telegramNotices(view, page, needsBackup, refreshTurn, onRefresh = { model.refresh() },
                        onVerify = { model.execute(after = { if (page != TelegramPage.CATALOG) navigator.home() }) { session.releaseAttempt() } },
                        onBackup = { navigator.openSettings(AccessSection.BACKUP) }, onDismissError = model::dismissError, open = ::open,
                        onSavedUpdates = { navigator.push(TelegramPage.SAVED) }),
                        Modifier.widthIn(max = CatalogWidth).padding(horizontal = CatalogGutter, vertical = 6.dp))
                    BusyBar(view.busy && view.ready && (!view.refreshing || page != TelegramPage.CATALOG), Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(page, label = "telegram-page", transitionSpec = {
                            when {
                                targetState == TelegramPage.DETAILS && initialState in listPages ->
                                    slideInHorizontally(tween(190)) { it * direction } togetherWith ExitTransition.None
                                initialState == TelegramPage.DETAILS && targetState in listPages ->
                                    (EnterTransition.None togetherWith slideOutHorizontally(tween(190)) { it * direction })
                                        .apply { targetContentZIndex = -1f }
                                else -> EnterTransition.None togetherWith ExitTransition.None
                            }
                        }) { destination ->
                            when (destination) {
                                TelegramPage.CATALOG -> when {
                                    !view.ready && view.busy -> TelegramPane { repeat(3) { SkeletonCard() } }
                                    !view.ready -> TelegramPane { EmptyState(Glyph.ALERT, stringResource(R.string.tg_storage)) }
                                    workspace.connection == null && workspace.attempt == null && workspace.move == null -> TelegramPane {
                                        TelegramEnrollment(model, view, onCreate = { navigator.push(TelegramPage.CREATE) },
                                            onDemoJoined = onDemoWorkspaceChanged)
                                    }
                                    else -> HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = current != null,
                                        key = { tabs[it].name }) { index ->
                                        val tab = tabs[index]
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                            catalogState.SaveableStateProvider(tab.name) {
                                                TelegramCatalogList(view, tab, turn, tick, trusted != null, draft, preferences.archiveDelay,
                                                    preferences.archiveVisible, preferenceVersion, onArchive = { preferences.archiveVisible = it; preferenceVersion++ },
                                                    onRefresh = { model.refresh() }, onDetails = navigator::openListing, onBookmark = ::toggleBookmark,
                                                    onReview = { navigator.push(TelegramPage.REVIEW) }, onAbandon = {
                                                        ask(R.string.tg_abandon_question, R.string.tg_abandon, true) { model.execute { session.abandonSetup() } }
                                                    }, onNewListing = if (editor && draftBase != null) ({
                                                        navigator.show(tab)
                                                        navigator.edit(null, draftBase)
                                                    }) else null, canCreateDraft = allowDraft, updates = catalogUpdates)
                                            }
                                        }
                                    }
                                }
                                TelegramPage.YOU -> TelegramPane {
                                    TelegramYou(workspace.connection != null, { navigator.push(TelegramPage.SAVED) },
                                        { navigator.push(TelegramPage.REMINDERS) }, { navigator.openSettings() })
                                }
                                TelegramPage.SAVED, TelegramPage.REMINDERS -> TelegramPane {
                                    val reminders = remember(preferenceVersion, workspaceKey) { preferences.reminders(workspaceKey).keys }
                                    val updates = workspace.savedEventUpdates.values.takeIf { destination == TelegramPage.SAVED }.orEmpty()
                                    if (updates.isNotEmpty()) TelegramSavedEventUpdates(updates, !view.busy,
                                        onOpen = navigator::openListing, onDismiss = model::dismissSavedEventUpdate)
                                    TelegramSaved(current?.listings.orEmpty(), reminders.takeIf { destination == TelegramPage.REMINDERS },
                                        workspace.bookmarks, tick, !view.busy, ::toggleBookmark, navigator::openListing, showEmpty = updates.isEmpty())
                                }
                                TelegramPage.SETTINGS -> TelegramPane {
                                    TelegramSettings(SettingsScope(model, view, owner, editor, publishReason, preferences, preferenceVersion,
                                        ::changePreference, { prompt = it }, { copy(it) }, ::open, { launch(it) }), navigator.section,
                                        onSection = { navigator.section = it }, theme = themePreference, onLanguage = onLanguageChange,
                                        onTheme = { selected ->
                                            themePreference = selected
                                            display.edit().putString("theme", selected).apply()
                                            CatalogWidgets.updateTheme(context)
                                            if (Build.VERSION.SDK_INT >= 31) context.getSystemService(UiModeManager::class.java)
                                                .setApplicationNightMode(when (selected) {
                                                    "light" -> UiModeManager.MODE_NIGHT_NO
                                                    "dark", "black" -> UiModeManager.MODE_NIGHT_YES
                                                    else -> UiModeManager.MODE_NIGHT_AUTO
                                                })
                                        }, onRota = {
                                            if (current != null) {
                                                startRota(current)
                                                navigator.push(TelegramPage.ROTA)
                                            }
                                        }, onMove = { navigator.push(TelegramPage.CREATE) }, onReset = { model.resetLocalData(); navigator.home() },
                                        onImport = { navigator.push(TelegramPage.IMPORT) }, onSwitched = {
                                            navigator.section = null
                                            navigator.home()
                                            feedback(R.string.tg_catalog_switched)
                                        })
                                }
                                TelegramPage.CREATE -> TelegramPane {
                                    TelegramCreate(model, view, importing = workspace.connection != null, onSuccess = navigator::home)
                                }
                                TelegramPage.IMPORT -> if (editor && current != null) {
                                    val names = remember(current, draft) {
                                        (current.listings + draft?.changes?.values.orEmpty().filterNotNull())
                                            .map { CatalogImportName(it.kind.name.lowercase(java.util.Locale.ROOT), it.title) }
                                    }
                                    CatalogImportScreen(names, onSave = { model.saveImportedListings(current.project, it) },
                                        onSaved = { navigator.jump(TelegramPage.REVIEW) })
                                }
                                TelegramPage.DETAILS -> if (listing != null && current != null && draftBase != null) TelegramPane(gap = 10.dp, bottom = if (listing.kind != ListingKind.EVENT && listing.registration.isBlank()) null else ({
                                    if (listing.registration.isBlank()) DisabledReason(stringResource(R.string.tg_registration_unavailable))
                                    else Button(onClick = { open(listing.registration) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                        AppGlyph(Glyph.LINK, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.tg_registration_action))
                                    }
                                })) {
                                    ListingDetail(listing, current.categories, view, tick,
                                        unpublished = draft?.changes?.containsKey(listing.id) == true,
                                        canEdit = allowDraft, preferences = preferences, preferenceVersion = preferenceVersion,
                                        onPreference = ::changePreference, onBookmark = { toggleBookmark(listing) },
                                        onEdit = { navigator.edit(listing.id, draftBase) },
                                        onDuplicate = { navigator.edit(listing.id, draftBase, copy = true) },
                                        onRemove = { ask(R.string.tg_remove_question, R.string.tg_remove, true) {
                                            model.execute(after = { finishDraftEdit(showSaved = false) }) {
                                                session.edit(listing.id, null, expectedBase = draftBase)
                                            }
                                        } }, load = model::mapPreview, open = ::open, launch = ::launch, copy = ::copy, share = ::share)
                                }
                                TelegramPage.EDIT -> if (current != null) {
                                    val base = navigator.editBase
                                    if (base == null) TelegramPane {
                                        InlineBanner(stringResource(R.string.tg_edit_restore_unavailable), Tone.Warning)
                                    } else TelegramListingEditor(listing, navigator.kind, navigator.duplicate, navigator.selection,
                                        places = current.listings.map { it.location },
                                        categories = current.categories, busy = view.busy, canSave = allowDraft, map = model::mapPreview,
                                        demo = view.demo, onDirty = { if (page == TelegramPage.EDIT) navigator.editorDirty = it }, onSave = { value ->
                                            model.execute(after = { finishDraftEdit(showSaved = true) }) {
                                                session.edit(value.id, value, expectedBase = base)
                                            }
                                        })
                                }
                                TelegramPage.REVIEW -> if (draft != null && current != null) TelegramPane {
                                    TelegramDraftReview(draft, current, publishReason == null, !view.busy, onPublish = { message ->
                                        prompt = TelegramPrompt(message, context.getString(R.string.tg_publish)) {
                                            model.execute(after = { navigator.home(); feedback(R.string.tg_published_success) }) { session.publishDraft() }
                                        }
                                    }, onDiscard = {
                                        ask(R.string.tg_discard_question, R.string.tg_discard, true) {
                                            model.execute(after = navigator::home) { session.reviewDraft(false) }
                                        }
                                    }, onReapply = { choices ->
                                        model.execute(after = {
                                            if (navigator.page == TelegramPage.REVIEW && model.state.value.workspace.drafts[actor] == null)
                                                navigator.home()
                                        }) { session.reviewDraft(true, expected = current.id, choices = choices) }
                                    }, reason = publishReason, onRemoveMissingCategories = {
                                        model.execute { session.removeMissingDraftCategories(current.id) }
                                    })
                                }
                                TelegramPage.ROTA -> if (current != null) TelegramPane {
                                    val backupFirst = workspace.importedRota != null && workspace.ownerRecovery?.verified != true
                                    if (!owner || model.rotaDraft?.project != current.project) {
                                        InlineBanner(stringResource(R.string.tg_rota_restore_unavailable), Tone.Warning,
                                            actionLabel = stringResource(R.string.tg_rota).takeIf { owner },
                                            onAction = { startRota(current) })
                                    } else RotaEditor(model, current, tick,
                                        reason = publishReason ?: if (backupFirst) stringResource(R.string.tg_backup_before_rota) else null, idle = !view.busy,
                                        ask = { prompt = it }, onSave = { expected, admins, schedule ->
                                            model.execute(after = { back(); feedback(R.string.tg_published_success) }) {
                                                session.publishRota(expected, admins, schedule)
                                            }
                                        })
                                }
                                TelegramPage.DEMO -> TelegramPane {
                                    TelegramDemoPanel(model, view, onEnrollment = {
                                        model.execute(after = {
                                            navigator.home()
                                            onDemoWorkspaceChanged()
                                        }) { demoEnrollment() }
                                    }, feedback = ::feedback)
                                }
                            }
                        }
                    }
                }
            }
            if (privacy && !view.demo && view.ready) {
                val close = { preferences.privacySeen = true; privacy = false }
                AlertDialog(onDismissRequest = close,
                    title = { Text(stringResource(R.string.tg_privacy)) }, text = { Text(stringResource(R.string.tg_privacy_text)) },
                    confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } })
            }
            prompt?.let { dialog ->
                CatalogConfirmation(dialog.action, dialog.text, dialog.action, onDismiss = { prompt = null },
                    destructive = dialog.destructive) { prompt = null; dialog.run() }
            }
        }
    }
}

/** Why this person cannot publish right now, with their next turn when there is one. Null while it is their turn. */
@Composable
internal fun turnReason(workspace: Workspace, turn: Turn?, now: Instant, trusted: Boolean): String? {
    val actor = workspace.connection?.actor
    val next = actor?.let { workspace.published?.rota?.next(now, it) }
    return when {
        workspace.move != null -> stringResource(R.string.tg_move_blocks_draft)
        workspace.attempt != null -> stringResource(R.string.tg_uncertain)
        !trusted -> stringResource(R.string.tg_turn_unknown)
        actor != null && actor == turn?.editor -> null
        next != null -> stringResource(R.string.tg_turn_next, telegramMoment(LocalContext.current, next.from))
        else -> stringResource(R.string.tg_turn_required)
    }
}

/** One scrolling page. [bottom] holds the main action, which stays in reach. */
@Composable
internal fun TelegramPane(
    bottom: (@Composable ColumnScope.() -> Unit)? = null, gap: Dp = CatalogGap, content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).widthIn(max = CatalogWidth).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(CatalogGutter), verticalArrangement = Arrangement.spacedBy(gap), content = content)
        if (bottom != null) BottomActionBar(content = bottom)
    }
}

@Composable
internal fun GlyphAction(glyph: Glyph, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val description = stringResource(label)
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        AppGlyph(glyph, Modifier.size(24.dp))
    }
}

internal val LocalTelegramHijri = compositionLocalOf { false }
internal fun ListingKind.glyph() = if (this == ListingKind.EVENT) Glyph.EVENTS else Glyph.SERVICES
internal fun ListingKind.label() = if (this == ListingKind.EVENT) R.string.events else R.string.services
internal fun ListingKind.newLabel() = if (this == ListingKind.EVENT) R.string.new_event else R.string.new_service

@Composable
internal fun Snapshot.editorName(actor: String?): String? = when (actor) {
    ownerId -> stringResource(R.string.tg_owner)
    null -> null
    else -> editors.firstOrNull { it.id == actor }?.name
}
