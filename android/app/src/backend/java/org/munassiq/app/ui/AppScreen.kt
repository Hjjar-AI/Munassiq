package org.munassiq.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import org.munassiq.app.notifications.DeviceSync
import java.time.Instant

/** One question before an action. The [message] says what it is about. */
class Confirmation(
    val title: String, val message: String, val action: String = title, val destructive: Boolean = false,
    val dismiss: String? = null, val run: () -> Unit
)

internal fun cancelQuestion(context: Context, about: String, run: () -> Unit) = Confirmation(
    context.getString(R.string.cancel_registration),
    listOf(about, context.getString(R.string.registration_cancellation_message)).filter(String::isNotBlank).joinToString("\n\n"),
    destructive = true, dismiss = context.getString(R.string.keep_registration), run = run
)

/** The name and date of whatever the current page shows. */
internal fun subject(context: Context, data: Any): String {
    val row = data as? JSONObject ?: return ""
    val payload = row.optJSONObject("payload")
    val date = if (row.has("starts_at")) EventDate(row) else mainDate(eventDates(row), Instant.now())
    return listOf(payload?.text("title").orEmpty(), date?.words(context, dayOnOwnLine = false).orEmpty()).filter(String::isNotBlank).joinToString("\n")
}

private val tabs = listOf("events" to Glyph.EVENTS, "services" to Glyph.SERVICES, "map" to Glyph.MAP, "registrations" to Glyph.REGISTRATIONS)
private val chips = listOf("categories" to Glyph.TAG, "mine" to Glyph.EDIT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AppScreen(model: AppViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("display", Context.MODE_PRIVATE) }
    var onboarding by remember { mutableStateOf(!prefs.getBoolean("onboarding_seen", false)) }
    var question by remember { mutableStateOf<Confirmation?>(null) }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    var closedUpdate by remember { mutableIntStateOf(prefs.getInt("closed_update", 0)) }
    // Tied to this model: after Android ends the app, a new model numbers its screens from zero again, and they must not
    // take over the scroll positions of other pages.
    val visited = key(model) { rememberSaveableStateHolder() }
    // Slots the model has dropped stay out of the saved-state pool, so a long session cannot grow it without bound.
    LaunchedEffect(model.evictedEntries.size) {
        val released = model.evictedEntries.toList()
        model.evictedEntries.clear()
        for (entry in released) if (entry != state.entry) visited.removeState(entry)
    }
    val snackbar = remember { SnackbarHostState() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        DeviceSync.enqueue(context)
        afterPermission?.invoke()
        afterPermission = null
    }

    fun withNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            afterPermission = action
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            DeviceSync.enqueue(context)
            action()
        }
    }
    fun confirm(title: String, action: () -> Unit) {
        question = Confirmation(title, subject(context, state.data).ifBlank { context.getString(R.string.confirm_action) },
            destructive = title == context.getString(R.string.cancel_event), run = action)
    }
    /** Browsing needs no account. Taking part does, and registering also needs a [verified] email. */
    fun withAccount(verified: Boolean, action: () -> Unit) {
        val user = state.user
        when {
            user == null -> question = Confirmation(context.getString(R.string.signin_first), context.getString(R.string.guest_hint),
                context.getString(R.string.login)) { model.open(loginScreen) }
            verified && !user.optBoolean("email_verified", true) -> question = Confirmation(context.getString(R.string.verify_first),
                context.getString(R.string.verify_first_note, technicalText(user.text("email"))), context.getString(R.string.verify)) { model.resendVerification() }
            else -> action()
        }
    }

    // Held as state, so a theme choice applies at once instead of restarting the whole activity.
    var themePreference by remember { mutableStateOf(prefs.getString("theme", null)) }
    val theme = CatalogThemeMode.fromPreference(themePreference)
    val arabic = isArabic()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    MunassiqTheme(theme.isDark(isSystemInDarkTheme()), font = if (arabic) CatalogArabicFont() else FontFamily.SansSerif,
        compactEnglish = !arabic, arabic = arabic, black = theme == CatalogThemeMode.BLACK) {
        val form = model.form
        val screen = state.screen
        val showBack = form != null || state.depth > 0
        // Filtered lists sit one level down, but they are still the same destination, so the bar stays.
        val showBar = form == null && (screen.kind == "map" || screen.kind == "list" && (tabs + chips).any { it.first == screen.title })
        val goBack = { if (form != null) model.closeForm() else model.back() }
        // Back leaves the app from a top-level destination; it only needs intercepting when something is on top.
        BackHandler(enabled = showBack) { goBack() }
        LaunchedEffect(state.message) {
            val message = state.message ?: return@LaunchedEffect
            snackbar.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Long)
            model.messageShown()
        }
        Scaffold(containerColor = MaterialTheme.colorScheme.background, snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Column {
                    CatalogHeader(label(form?.spec?.title ?: when (screen.kind) {
                        "detail", "occurrence" -> "details"
                        "settings" -> "you_tab"
                        else -> screen.title
                    }),
                        if (showBack) goBack else null) {
                        // Leaving an open form through here would lose what was typed.
                        if (form == null && screen.kind !in listOf("settings", "login", "import_catalog"))
                            CatalogYouAction { model.open(Screen("", "settings", "settings")) }
                    }
                    if (showBar && screen.kind == "list" && state.depth == 0) LazyRow(Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = CatalogGutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chips) { (key, glyph) ->
                            FilterChip(selected = screen.title == key, onClick = { model.openTop(destination(key)) }, label = { Text(label(key)) },
                                leadingIcon = { AppGlyph(glyph, Modifier.size(16.dp)) })
                        }
                    }
                }
            },
            bottomBar = {
                if (showBar) NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    for ((key, glyph) in tabs) NavigationBarItem(selected = screen.title == key, onClick = {
                        if (key in listOf("events", "services")) model.switchBrowse(key) else model.openTop(destination(key))
                    },
                        icon = { AppGlyph(glyph, Modifier.size(24.dp)) }, colors = catalogTabColors(),
                        label = { Text(label(key), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        ) { padding ->
            Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
                NoticeStack(notices(model, state, form != null, closedUpdate) { version ->
                    closedUpdate = version
                    prefs.edit().putInt("closed_update", version).apply()
                }, Modifier.padding(horizontal = CatalogGutter, vertical = 4.dp))
                BusyBar(state.working || state.busy && state.loaded && screen.kind != "list", Modifier.weight(1f).fillMaxWidth()) {
                    if (form != null) CatalogContent(Modifier.fillMaxSize()) { FormsScreen(model, form.spec) { model.closeForm() } }
                    else AnimatedContent(state.entry, label = "screen", transitionSpec = {
                        // Push slides the new page in over the old one; a pop slides the old page away on top.
                        // The map stays still: composing it twice during a transition is too heavy.
                        val outgoing = model.render(initialState)
                        val incoming = model.render(targetState)
                        when {
                            outgoing?.screen?.kind == "map" || incoming?.screen?.kind == "map" -> EnterTransition.None togetherWith ExitTransition.None
                            (incoming?.depth ?: 0) > (outgoing?.depth ?: 0) -> slideInHorizontally(tween(190)) { it * direction } togetherWith ExitTransition.None
                            (incoming?.depth ?: 0) < (outgoing?.depth ?: 0) -> (EnterTransition.None togetherWith slideOutHorizontally(tween(190)) { it * direction })
                                .apply { targetContentZIndex = -1f }
                            else -> EnterTransition.None togetherWith ExitTransition.None
                        }
                    }) { entry ->
                        val rendered = model.render(entry) ?: state
                        visited.SaveableStateProvider(entry) {
                            if (rendered.screen.kind == "map") MapScreen(model)
                            else CatalogContent(Modifier.fillMaxSize().browseSwipe(rendered.screen.browseKind(), LocalLayoutDirection.current, model::switchBrowse)) {
                                when (rendered.screen.kind) {
                                    "login" -> LoginScreen(model, rendered.working)
                                    "settings" -> SettingsScreen(model, rendered, themePreference, { selected ->
                                        themePreference = selected
                                        prefs.edit().putString("theme", selected).apply()
                                    }) { question = it }
                                    "imported_drafts", "import_catalog" -> ImportedCatalogScreen(model, rendered) { question = it }
                                    "follows" -> FollowsScreen(model, rendered) { question = it }
                                    "list" -> ListScreen(model, rendered, { question = it }, ::withAccount)
                                    else -> LoadState(rendered.waiting, rendered.loadError, { model.refresh() }) {
                                        when (rendered.screen.kind) {
                                            "detail" -> DetailScreen(model, rendered, model::edit, ::withNotificationPermission, { question = it }, ::withAccount)
                                            "occurrence" -> OccurrenceScreen(model, rendered, model::edit, ::confirm, ::withNotificationPermission, { question = it }, ::withAccount)
                                            else -> PoliciesScreen(rendered.data as? JSONObject)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        question?.let { asked ->
            CatalogConfirmation(asked.title, asked.message, asked.action, onDismiss = { question = null }, destructive = asked.destructive,
                dismiss = asked.dismiss ?: stringResource(R.string.cancel)) {
                question = null
                asked.run()
            }
        }
        if (onboarding) {
            val finish = {
                onboarding = false
                prefs.edit().putBoolean("onboarding_seen", true).apply()
            }
            AlertDialog(onDismissRequest = finish, icon = { AppGlyph(Glyph.EVENTS, Modifier.size(32.dp)) }, title = { Text(label("app_name")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label("onboarding_intro"))
                        Text(label("privacy_intro"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                confirmButton = { Button(onClick = finish) { Text(label("get_started")) } })
        }
    }
}

private fun Modifier.browseSwipe(kind: String?, layoutDirection: LayoutDirection, onSwitch: (String) -> Unit): Modifier {
    if (kind == null) return this
    return pointerInput(kind, layoutDirection) {
        var distance = 0f
        val threshold = 64.dp.toPx()
        val direction = if (layoutDirection == LayoutDirection.Rtl) 1 else -1
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { _, amount -> distance += amount },
            onDragEnd = {
                if (kind == "events" && distance * direction >= threshold) onSwitch("services")
                if (kind == "services" && distance * direction <= -threshold) onSwitch("events")
            }
        )
    }
}

/** What applies to the whole screen, most important first. */
@Composable
private fun notices(model: AppViewModel, state: UiState, formOpen: Boolean, closedUpdate: Int, onCloseUpdate: (Int) -> Unit): List<Notice> {
    val context = LocalContext.current
    val user = state.user
    val settings = model.service
    val version = settings?.optInt("apk_version_code") ?: 0
    val download = settings?.text("apk_download_url").orEmpty()
    val landing = state.depth == 0 || state.screen.kind == "settings"
    return listOfNotNull(
        state.error?.let { Notice(it, Tone.Error, onDismiss = model::clearError, action = label("retry").takeIf { state.retryable }, onAction = { model.refresh() }) },
        Notice(label("offline"), Tone.Warning, label("retry"), onAction = { model.refresh() }).takeIf { state.offline && !formOpen },
        // Registering needs a verified email, and an unverified account is deleted after a week.
        if (user == null || user.optBoolean("email_verified", true) || !landing || formOpen) null
            else Notice(stringResource(R.string.verify_note, technicalText(user.text("email"))), Tone.Warning, label("verify"), Glyph.MAIL) { model.resendVerification() },
        if (version <= BuildConfig.VERSION_CODE || version <= closedUpdate || !download.startsWith("https://") || !landing || formOpen) null
            else Notice(label("update_available"), Tone.Info, label("download_update"), Glyph.DOWNLOAD, onDismiss = { onCloseUpdate(version) }) {
                DeviceActions.external(context, Uri.parse(download))
            },
        Notice(label("validation_build"), Tone.Warning).takeIf { BuildConfig.IS_VALIDATION }
    )
}
