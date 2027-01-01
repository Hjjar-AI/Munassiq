package org.munassiq.app.telegram

import android.app.Application
import android.content.Context
import org.munassiq.app.ui.isFirstLaunch
import org.munassiq.app.ui.showMunassiqStartup
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.munassiq.app.withDisplayLanguage
import org.munassiq.app.imports.CatalogImportRow
import org.munassiq.app.ui.normalizeCatalogPhone
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal const val telegramInviteMime = "application/vnd.munassiq.invite"
internal val telegramOperationLock = Mutex()

class TelegramActivity : ComponentActivity() {
    private val model: TelegramModel by viewModels()

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withDisplayLanguage(westernDigits = true))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receive(intent)
        enableEdgeToEdge()
        val startup = showMunassiqStartup(splash, playIntro = savedInstanceState == null && isFirstLaunch())
        val telegramModel = model
        lifecycleScope.launch {
            telegramModel.awaitInitialLoad()
            startup?.awaitAnimation()
            setContent {
                TelegramScreen(telegramModel, onDemoWorkspaceChanged = {
                    if (!isFinishing && !isDestroyed) recreate()
                }) { language ->
                    getSharedPreferences("display", MODE_PRIVATE).edit().putString("language", language).apply()
                    telegramModel.preferencesChanged() // Redraws the widgets in the new language.
                    recreate()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refreshOnResume()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        intent.getStringExtra(telegramListingExtra)?.let {
            model.requestedSavedUpdates = null
            model.requestedListing = it
        }
        intent.getStringExtra(telegramSavedUpdatesExtra)?.let {
            model.requestedListing = null
            model.requestedSavedUpdates = it
        }
        if (intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "content") {
            model.invitePassword = ""
            model.inviteUri = intent.data
        }
    }
}

internal data class TelegramView(
    val workspace: Workspace = Workspace(),
    val demo: Boolean = false,
    val busy: Boolean = true,
    val refreshing: Boolean = false,
    val ready: Boolean = false,
    val error: Problem? = null,
    val simulated: DemoAction? = null
)

class TelegramModel(app: Application, savedState: SavedStateHandle) : AndroidViewModel(app) {
    private lateinit var mode: TelegramMode
    private val view = MutableStateFlow(TelegramView())
    private val initialLoad = CompletableDeferred<Unit>()
    internal val state = view.asStateFlow()
    internal suspend fun awaitInitialLoad() = initialLoad.await()
    internal fun now() = if (::mode.isInitialized) mode.session.now() else Instant.now()
    internal fun trustedTime() = if (::mode.isInitialized) mode.trustedTime() else null
    internal var enrollmentToken by mutableStateOf("")
    internal var invitePassword by mutableStateOf("")
    internal var exportPassword by mutableStateOf("")
    internal var exportConfirmation by mutableStateOf("")
    internal var verificationPassword by mutableStateOf("")
    internal var inviteUri by mutableStateOf<Uri?>(null)
    /** The listing that an opened notification is about, until the screen has shown it. */
    internal var requestedListing by mutableStateOf<String?>(null)
    internal var requestedSavedUpdates by mutableStateOf<String?>(null)
    internal var detectedGroups by mutableStateOf<List<Long>>(emptyList())
    internal var rotaDraft by mutableStateOf(restoreRotaDraft(savedState.get<Bundle>("rota_draft")?.getByteArray("draft")))
    internal fun clearExportPassword() { exportPassword = ""; exportConfirmation = "" }
    private var lastRefresh: Long? = null

    init {
        savedState.setSavedStateProvider("rota_draft") {
            Bundle().apply {
                rotaDraft?.let { putByteArray("draft", encodeRotaDraft(it)) }
            }
        }
        start()
    }

    private fun start(reset: Boolean = false) {
        viewModelScope.launch {
            try {
                mode = withContext(Dispatchers.IO) {
                    telegramOperationLock.withLock {
                        if (reset) {
                            resetTelegramLocalData(getApplication())
                            runCatching { CatalogWidgets.clear(getApplication()) }
                        }
                        createTelegramMode(getApplication())
                    }
                }
                val workspace = mode.session.state
                if (rotaDraft?.project != workspace.connection?.project) rotaDraft = null
                view.value = TelegramView(workspace, mode.demo, busy = false, ready = true)
                if (workspace.connection != null && !mode.demo) {
                    preferencesChanged()
                    refreshOnResume()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (failure: CatalogFailure) {
                view.value = view.value.copy(busy = false, ready = false,
                    error = if (failure.problem == Problem.OUTDATED) Problem.OUTDATED else Problem.STORAGE)
            } catch (_: Exception) {
                view.value = view.value.copy(busy = false, ready = false, error = Problem.STORAGE)
            } finally {
                if (!reset) initialLoad.complete(Unit)
            }
        }
    }

    // Works even when the saved workspace cannot be opened, which is when it is needed most.
    internal fun resetLocalData() {
        val before = view.value
        if (before.busy) return
        if (before.error == Problem.OUTDATED || before.workspace.move != null ||
            before.workspace.connection?.actor == ownerId && before.workspace.ownerRecovery?.verified != true) return
        enrollmentToken = ""
        inviteUri = null
        invitePassword = ""
        clearExportPassword()
        verificationPassword = ""
        rotaDraft = null
        lastRefresh = null
        view.value = before.copy(busy = true, ready = false, error = null, simulated = null)
        start(reset = true)
    }

    internal suspend fun mapPreview(pin: MapPin) = mode.mapPreview(pin)
    internal suspend fun mapPreviewAtZoom(pin: MapPin, zoom: Int) = mode.mapPreviewAtZoom(pin, zoom)

    internal fun refreshOnResume() {
        if (::mode.isInitialized && !mode.demo) {
            val before = view.value
            if (before.ready && !before.busy) view.value = before.copy(workspace = mode.session.state)
            refresh(automatic = true)
        }
    }

    internal fun refresh(automatic: Boolean = false) {
        val before = view.value
        if (!before.ready || before.busy || before.workspace.connection == null) return
        val time = SystemClock.elapsedRealtime()
        if (lastRefresh?.let { time - it < if (automatic) 60_000L else 2_000L } == true) return
        lastRefresh = time
        execute(refreshing = true) { session.refresh() }
    }

    internal fun dismissError() {
        view.value = view.value.copy(error = null)
    }

    internal suspend fun markEventsShown(snapshot: Snapshot) = withContext(Dispatchers.IO) {
        telegramOperationLock.withLock { mode.markEventsShown(snapshot) }
    }

    internal suspend fun saveImportedListings(project: String, rows: List<CatalogImportRow>) {
        require(rows.isNotEmpty() && rows.all { it.problems().isEmpty() })
        val updated = withContext(Dispatchers.IO) {
            telegramOperationLock.withLock {
                mode.session.addImportedListings(project, rows.map { row ->
                    Listing(kind = if (row.kind == "event") ListingKind.EVENT else ListingKind.SERVICE,
                        title = row.title, description = row.description, location = row["location"],
                        start = row.startsAt, end = row.endsAt, speaker = row["speaker"], topic = row["topic"],
                        contacts = normalizeCatalogPhone(row["phone"]).takeIf(String::isNotBlank)?.let { listOf("tel:$it") }.orEmpty(),
                        online = row["online_url"], registration = row["registration_url"],
                        mapPin = row["latitude"].toDoubleOrNull()?.let { MapPin(it, row["longitude"].toDouble()) },
                        serviceTypeNote = row["service_type"].takeIf { it == "center" }.orEmpty(),
                        serviceType = when (row["service_type"]) {
                            "clinic" -> ServiceType.CLINIC
                            "center" -> ServiceType.OTHER
                            "contact_office" -> ServiceType.CONTACT
                            "service_at_place" -> ServiceType.AT_PLACE
                            else -> null
                        })
                })
                mode.session.state
            }
        }
        view.value = view.value.copy(workspace = updated)
    }

    internal fun toggleBookmark(id: String, applyDefaultReminder: Boolean = true, after: () -> Unit = {}) = execute(after) {
        session.bookmark(id)
        val workspace = session.state
        val project = workspace.connection?.project
        if (applyDefaultReminder && project != null && id in workspace.bookmarks) {
            val context = getApplication<Application>()
            playFavoritePulse(context)
            workspace.published?.listings?.firstOrNull { it.id == id }?.let { listing ->
                TelegramPreferences(context).applyFavoriteReminder(project, listing, session.now())
            }
        }
    }

    internal fun dismissSavedEventUpdate(update: SavedEventUpdate) = execute {
        session.dismissSavedEventUpdate(update.listingId, update.revision)
    }

    internal fun preferencesChanged() {
        if (!::mode.isInitialized) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    telegramOperationLock.withLock { mode.updateNotifications() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                view.value = view.value.copy(error = Problem.STORAGE_WRITE)
            }
        }
    }

    internal fun execute(after: () -> Unit = {}, refreshing: Boolean = false, action: suspend TelegramMode.() -> Unit) {
        val before = view.value
        if (!before.ready || before.busy) return
        view.value = before.copy(busy = true, refreshing = refreshing, error = null, simulated = null)
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    telegramOperationLock.withLock {
                        mode.action()
                        if (before.workspace.connection?.project != mode.session.state.connection?.project) {
                            runCatching { CatalogWidgets.clear(getApplication()) }
                        }
                        mode.updateNotifications()
                    }
                }
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: CatalogFailure) {
                error.problem
            } catch (_: java.io.IOException) {
                Problem.CONNECTION
            } catch (_: java.time.DateTimeException) {
                Problem.INPUT
            } catch (_: Exception) {
                Problem.INVALID
            }
            view.value = before.copy(workspace = mode.session.state, busy = false, refreshing = false, error = result, simulated = null)
            if (result == null) after()
        }
    }

    internal fun openInvite(uri: Uri, password: String, switching: Boolean = false, after: () -> Unit = {}) = execute(after = {
        inviteUri = null
        invitePassword = ""
        if (switching) {
            rotaDraft = null
            requestedListing = null
            requestedSavedUpdates = null
            lastRefresh = null
        }
        after()
    }) {
        documentOperation {
            val bytes = readDocument(uri, if (demo) workspaceLimit else 32 * 1024)
            if (switching) switchInvite(bytes, password) else importInvite(bytes, password)
        }
    }

    internal fun saveInvite(uri: Uri, actor: String?, password: String) = execute {
        val ownerBackup = actor == ownerId
        val bytes = if (ownerBackup) exportOwnerBackup(password) else exportInvite(actor, password)
        writeDocument(uri, bytes)
        if (!ownerBackup) session.recordInviteExport()
    }

    internal fun verifyBackup(uri: Uri, password: String, after: () -> Unit = {}) = execute(after) {
        documentOperation { verifyOwnerBackup(readDocument(uri, if (demo) workspaceLimit else 32 * 1024), password) }
    }

    internal fun discover(token: String) {
        var groups = emptyList<Long>()
        execute(after = { detectedGroups = groups }) { groups = discoverGroup(token) }
    }

    internal fun saveCatalog(uri: Uri, csv: Boolean) = execute {
        val source = session.exportableCatalog()
        val content = if (csv) source.listingsCsv() else source.portableJson()
        writeDocument(uri, content.encodeToByteArray())
    }

    internal fun openCatalog(uri: Uri, token: String, group: String, after: () -> Unit) = execute(after) {
        documentOperation { importCatalog(token, group, readDocument(uri, workspaceLimit)) }
    }

    internal fun shareInvite(name: String, actor: String?, password: String, share: (Uri) -> Unit) {
        var uri: Uri? = null
        execute(after = { uri?.let(share) }) {
            val app = getApplication<Application>()
            val dir = File(app.cacheDir, "telegram-invites").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
            val folder = File(dir, java.util.UUID.randomUUID().toString()).apply { mkdir() }
            val file = File(folder, name)
            file.writeBytes(exportInvite(actor, password))
            uri = FileProvider.getUriForFile(app, "${app.packageName}.invites", file)
            session.recordInviteExport()
        }
    }

    private suspend fun documentOperation(block: suspend () -> Unit) {
        try {
            block()
        } catch (failure: CatalogFailure) {
            if (failure.problem == Problem.INVALID) throw CatalogFailure(Problem.FILE)
            throw failure
        } catch (_: org.json.JSONException) {
            throw CatalogFailure(Problem.FILE)
        } catch (_: IllegalArgumentException) {
            throw CatalogFailure(Problem.FILE)
        }
    }

    private fun readDocument(uri: Uri, max: Int): ByteArray = try {
        getApplication<Application>().contentResolver.openInputStream(uri)?.readBounded(max)
            ?: throw CatalogFailure(Problem.FILE)
    } catch (_: java.io.IOException) {
        throw CatalogFailure(Problem.FILE)
    } catch (_: SecurityException) {
        throw CatalogFailure(Problem.FILE)
    }

    private fun writeDocument(uri: Uri, bytes: ByteArray) {
        try {
            val output = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                ?: throw CatalogFailure(Problem.FILE)
            output.use { it.write(bytes) }
        } catch (_: java.io.IOException) {
            throw CatalogFailure(Problem.FILE)
        } catch (_: SecurityException) {
            throw CatalogFailure(Problem.FILE)
        }
    }

    internal fun simulate(action: DemoAction) = execute(after = { view.value = view.value.copy(simulated = action) }) {
        demoAction(action)
        if (action == DemoAction.RESET) runCatching { CatalogWidgets.clear(getApplication()) }
    }
}

@Suppress("DEPRECATION")
private fun playFavoritePulse(context: Context) {
    val vibrator = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    } ?: return
    if (!vibrator.hasVibrator()) return

    val duration = 35L
    if (Build.VERSION.SDK_INT >= 33) {
        vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
    } else {
        val touch = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE), touch)
        } else {
            vibrator.vibrate(duration, touch)
        }
    }
}

// Compress large schedules before putting them in Android's activity state.
internal fun encodeRotaDraft(draft: RotaDraft): ByteArray {
    val value = json("project" to draft.project, "base" to draft.base, "dirty" to draft.dirty,
        "editors" to JSONArray(draft.editors.map(Editor::encode)), "rota" to draft.rota.encode())
    return ByteArrayOutputStream().apply {
        GZIPOutputStream(this).use { it.write(value.toString().encodeToByteArray()) }
    }.toByteArray()
}

internal fun restoreRotaDraft(bytes: ByteArray?): RotaDraft? = bytes?.let {
    runCatching {
        val value = JSONObject(GZIPInputStream(it.inputStream()).readBounded(snapshotLimit).decodeToString())
        RotaDraft(value.getString("project"), value.getString("base"), value.getJSONArray("editors").values(::editor),
            rota(value.getJSONObject("rota")), value.getBoolean("dirty"))
    }.getOrNull()
}
