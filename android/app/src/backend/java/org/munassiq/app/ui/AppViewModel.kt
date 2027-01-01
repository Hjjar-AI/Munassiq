package org.munassiq.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.MunassiqApplication
import org.munassiq.app.R
import org.munassiq.app.data.Repository
import org.munassiq.app.data.ImportedCatalogDraft
import org.munassiq.app.data.ImportedCatalogDrafts
import org.munassiq.app.imports.CatalogImportRow
import org.munassiq.app.imports.normalizedImportPhone
import org.munassiq.app.displayLanguage
import org.munassiq.app.notifications.DeviceSync
import org.munassiq.app.withDisplayLanguage
import java.time.ZoneId

data class Screen(val path: String, val title: String, val kind: String = "list", val extra: JSONObject = JSONObject())

/**
 * One visited screen. [entry] tells two visits to the same screen apart, and [loads] grows with every successful load.
 * [loadError] is set only while there is nothing to show; an [error] appears above content that is still there, and is
 * [retryable] when it came from loading rather than from an action.
 */
data class UiState(
    val screen: Screen = destination("events"), val data: Any = JSONObject(), val loaded: Boolean = false,
    val busy: Boolean = false, val working: Boolean = false, val loadingMore: Boolean = false, val offline: Boolean = false,
    val loadError: String? = null, val error: String? = null, val retryable: Boolean = false, val message: String? = null,
    val user: JSONObject? = null, val depth: Int = 0, val entry: Int = 0, val pages: Int = 1, val loads: Int = 0
) {
    /** Personal lists have nothing to load until someone signs in. */
    val needsAccount: Boolean get() = user == null && screen.path.startsWith("me/")
    val waiting: Boolean get() = !loaded && loadError == null && !needsAccount
}

internal fun destination(key: String) = when (key) {
    "map" -> Screen("map/services/", "map", "map")
    "registrations" -> Screen("me/registrations/", key)
    "mine" -> Screen("me/items/", key)
    else -> Screen("$key/" + (if (key == "events") "?sort=date" else ""), key)
}

internal fun Screen.browseKind(): String? =
    title.takeIf { kind == "list" && it in listOf("events", "services") && path.startsWith("$it/") }

private val deviceZone: String get() = "time_zone=" + Uri.encode(ZoneId.systemDefault().id)
internal fun occurrenceScreen(id: Long) = Screen("occurrences/$id/?$deviceZone", "events", "occurrence")
internal fun itemScreen(kind: String, id: Long) = Screen("${kind}s/$id/?$deviceZone", "${kind}s", "detail")

private fun nextPage(value: Any): Int? = (value as? JSONObject)?.optInt("next_page", 0)?.takeIf { it > 0 }
private fun paged(path: String, page: Int) = path + (if ('?' in path) "&" else "?") + "page=$page"

class AppViewModel(application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    val repository: Repository = (application as MunassiqApplication).repository
    internal val importedDrafts = ImportedCatalogDrafts(application)
    private val mutable = MutableStateFlow(UiState(user = repository.user()))
    val state = mutable.asStateFlow()
    /** Earlier screens with their data, so Back shows them exactly as they were left. */
    private val history = mutableListOf<UiState>()
    private data class BrowseVisit(val state: UiState, val history: List<UiState>)
    private val browseVisits = mutableMapOf<String, BrowseVisit>()
    /** How far Back reaches. Beyond this, an entry's saveable slot is released through [evictedEntries]. */
    private val historyLimit = 15
    /** Saveable slots that can no longer be reached; [AppScreen] releases them when it sees them. */
    internal val evictedEntries = mutableStateListOf<Int>()
    /** Screens left behind moments ago, kept so a switch transition can draw them once more. */
    private val leaving = LinkedHashMap<Int, UiState>()
    private var pending: Job? = null
    private var ticket = 0
    private var entries = 0
    private val references = mutableMapOf<String, List<JSONObject>>()
    private var publicInfoAt = 0L

    /** The open form, if any. */
    var form by mutableStateOf<FormSession?>(null)
        private set
    /** Public settings: the newest app version, the support address and the organizer guide. */
    var service by mutableStateOf<JSONObject?>(null)
        private set
    var announcements by mutableStateOf(emptyList<JSONObject>())
        private set
    private val display = application.getSharedPreferences("display", Context.MODE_PRIVATE)
    /** Announcements closed on this device. */
    var closedAnnouncements by mutableStateOf(display.getStringSet("closed_announcements", null).orEmpty().mapNotNull(String::toLongOrNull).toSet())
        private set

    /** The application's own context follows the phone's language, not the one chosen in the app. */
    private val words: Context get() = getApplication<Application>().withDisplayLanguage(westernDigits = true)

    init {
        restoreNavigation()
        // Serialized when Android saves the process state, not on every keystroke.
        savedState.setSavedStateProvider("form_draft") {
            Bundle().apply {
                val session = form?.takeIf { !it.finished } ?: return@apply
                putString("title", session.spec.title)
                putString("values", JSONObject().apply { session.values.forEach { (key, value) -> put(key, value) } }.toString())
            }
        }
        refresh()
        loadPublicInfo()
    }

    /** Returns to the screens visited before Android ended the process, without their data; refreshes refill them. */
    private fun restoreNavigation() {
        val saved = savedState.get<String>("navigation") ?: return
        runCatching {
            val restored = JSONObject(saved)
            val restoredHistory = mutableListOf<UiState>()
            val rows = restored.optJSONArray("history")
            if (rows != null) for (index in 0 until rows.length()) {
                val screen = decodeScreen(rows.optJSONObject(index)) ?: continue
                restoredHistory += UiState(screen = screen, user = repository.user(), depth = index, entry = ++entries)
            }
            val screen = decodeScreen(restored.optJSONObject("current")) ?: return
            mutable.value = UiState(screen = screen, user = repository.user(), depth = restoredHistory.size, entry = ++entries)
            history.clear()
            history.addAll(restoredHistory)
        }
    }

    private fun decodeScreen(row: JSONObject?): Screen? {
        if (row == null) return null
        val extra = row.optString("extra")
        return Screen(row.optString("path"), row.optString("title"), row.optString("kind", "list").ifBlank { "list" },
            if (extra.isBlank()) JSONObject() else runCatching { JSONObject(extra) }.getOrDefault(JSONObject()))
    }

    private fun persistNavigation() {
        fun encode(screen: Screen) = JSONObject().put("path", screen.path).put("title", screen.title)
            .put("kind", screen.kind).put("extra", screen.extra.toString())
        val saved = JSONObject().put("current", encode(mutable.value.screen))
            .put("history", JSONArray().apply { history.forEach { put(encode(it.screen)) } })
        savedState["navigation"] = saved.toString()
    }

    fun open(screen: Screen) {
        history.add(mutable.value.copy(busy = false, loadingMore = false, error = null, message = null))
        while (history.size > historyLimit) evictedEntries.add(history.removeAt(0).entry)
        show(screen)
    }

    /** Swaps the current screen for another version of itself, such as a list with other filters. */
    fun replace(screen: Screen) = show(screen)

    /** Opens a top-level destination: earlier screens are dropped, so Back leaves the app from here. */
    fun openTop(screen: Screen) {
        rememberBrowseVisit()
        clearHistory()
        show(screen)
    }

    internal fun switchBrowse(kind: String) {
        val now = mutable.value
        if (now.screen.browseKind() == kind) return
        rememberBrowseVisit()
        clearHistory()
        val visit = browseVisits[kind]?.takeIf { it.state.user?.optLong("id") == now.user?.optLong("id") }
        if (visit == null) show(destination(kind))
        else {
            history.addAll(visit.history)
            mutable.value = visit.state.copy(user = now.user, working = now.working)
            persistNavigation()
            refresh(quiet = visit.state.loaded)
        }
    }

    private fun rememberBrowseVisit() {
        val now = mutable.value
        val kind = now.screen.browseKind() ?: return
        browseVisits[kind] = BrowseVisit(now.copy(busy = false, loadingMore = false, error = null, message = null), history.toList())
    }

    /** Drops the visited trail, keeping the saveable slots of screens a browse switch may still return to. */
    private fun clearHistory() {
        val kept = browseVisits.values.flatMap { visit -> visit.history.map(UiState::entry) }.toSet()
        history.forEach { if (it.entry !in kept) evictedEntries.add(it.entry) }
        history.clear()
    }

    private fun show(screen: Screen) {
        val now = mutable.value
        leaveCurrent()
        mutable.value = UiState(screen = screen, user = now.user, working = now.working, depth = history.size, entry = ++entries)
        persistNavigation()
        refresh()
    }

    /** Remembers the outgoing screen briefly, so the switch animation can draw it once more. */
    private fun leaveCurrent() {
        val now = mutable.value
        if (now.entry != 0) leaving[now.entry] = now
        while (leaving.size > 4) {
            val eldest = leaving.keys.first()
            evictedEntries.add(eldest)
            leaving.remove(eldest)
        }
    }

    /** The state to draw for [entry]: the current screen, one kept for Back, or one just left for the switch animation. */
    internal fun render(entry: Int): UiState? {
        val now = mutable.value
        if (now.entry == entry) return now
        return history.firstOrNull { it.entry == entry } ?: leaving[entry]
    }

    fun back() {
        val previous = history.removeLastOrNull() ?: return
        leaveCurrent()
        mutable.value = previous.copy(user = mutable.value.user, working = mutable.value.working, depth = history.size)
        persistNavigation()
        refresh(quiet = previous.loaded)
    }

    /** Back to the whole list: the one underneath, exactly as it was left, when that is where the filters started. */
    fun clearFilters(kind: String) {
        if (history.lastOrNull()?.screen?.path == destination(kind).path) back() else replace(destination(kind))
    }

    fun closeAnnouncement(id: Long) {
        closedAnnouncements = closedAnnouncements + id
        display.edit().putStringSet("closed_announcements", closedAnnouncements.map(Long::toString).toSet()).apply()
    }

    fun clearError() { mutable.value = mutable.value.copy(error = null) }
    fun messageShown() { mutable.value = mutable.value.copy(message = null) }
    fun say(text: Int) { mutable.value = mutable.value.copy(message = words.getString(text)) }

    /** Loads the current screen again. A [quiet] refresh leaves what is shown alone until the new data is there. */
    fun refresh(quiet: Boolean = false) {
        pending?.cancel()
        val mine = ++ticket
        val screen = mutable.value.screen
        if (screen.kind in listOf("login", "settings", "imported_drafts", "import_catalog") || mutable.value.needsAccount) {
            mutable.value = mutable.value.copy(busy = false)
            return
        }
        mutable.value = mutable.value.let { if (quiet) it else it.copy(busy = true, loadError = null, error = null) }
        pending = viewModelScope.launch {
            try {
                var loaded = repository.load(screen.path)
                // Keep the pages that "Load more" added, so refreshing does not shorten the list.
                for (page in 2..mutable.value.pages) {
                    if (nextPage(loaded.value) != page) break
                    val more = repository.load(paged(screen.path, page))
                    loaded = more.copy(value = joined(loaded.value, more.value), offline = loaded.offline || more.offline)
                }
                if (mine == ticket) mutable.value = mutable.value.let {
                    it.copy(data = loaded.value, loaded = true, offline = loaded.offline, loadError = null, user = repository.user(), loads = it.loads + 1)
                }
            } catch (error: Exception) {
                val text = localizedError(words, error)
                if (mine == ticket) mutable.value = mutable.value.let {
                    when {
                        !it.loaded -> it.copy(loadError = text, user = repository.user())
                        quiet -> it.copy(user = repository.user())
                        else -> it.copy(error = text, retryable = true, user = repository.user())
                    }
                }
            } finally {
                if (mine == ticket) mutable.value = mutable.value.copy(busy = false)
            }
        }
    }

    /** Adds the next page to the end of the list. */
    fun more() {
        val from = mutable.value
        val page = nextPage(from.data) ?: return
        if (from.loadingMore || from.busy) return
        mutable.value = from.copy(loadingMore = true)
        viewModelScope.launch {
            try {
                val next = repository.load(paged(from.screen.path, page))
                if (mutable.value.entry == from.entry) mutable.value = mutable.value.let {
                    it.copy(data = joined(it.data, next.value), pages = page, offline = it.offline || next.offline)
                }
            } catch (error: Exception) { failure(error) }
            finally { if (mutable.value.entry == from.entry) mutable.value = mutable.value.copy(loadingMore = false) }
        }
    }

    private fun joined(first: Any, second: Any): Any {
        val results = JSONArray()
        for (row in (rows(first) + rows(second)).distinctBy { it.optLong("id") }) results.put(row)
        return JSONObject().put("results", results).put("next_page", nextPage(second) ?: JSONObject.NULL)
    }

    /** The app is in front again. The email may have been verified, a role granted or a date changed meanwhile. */
    fun resume() {
        if (!mutable.value.busy) refresh(quiet = mutable.value.loaded)
        if (System.currentTimeMillis() - publicInfoAt > 10 * 60_000L) loadPublicInfo()
        if (repository.user() != null) viewModelScope.launch {
            runCatching { repository.refreshUser() }
            mutable.value = mutable.value.copy(user = repository.user())
        }
    }

    private fun loadPublicInfo() {
        publicInfoAt = System.currentTimeMillis()
        viewModelScope.launch { runCatching { service = lookup("app-settings/") as JSONObject } }
        viewModelScope.launch { runCatching { announcements = rows(lookup("announcements/")) } }
    }

    private fun failure(error: Exception) {
        val message = localizedError(words, error)
        mutable.value = mutable.value.copy(error = message, retryable = false, user = repository.user())
    }

    fun login(email: String, password: String) = viewModelScope.launch {
        mutable.value = mutable.value.copy(working = true, error = null)
        try {
            repository.signIn(email, password)
            signedIn(null)
        } catch (error: Exception) { failure(error) }
        finally { mutable.value = mutable.value.copy(working = false) }
    }

    /** The same start for a sign-in and a new account, then back to whatever asked for one. */
    private suspend fun signedIn(message: String?) {
        browseVisits.clear()
        val language = getApplication<Application>().displayLanguage()
        runCatching { repository.mutate("me/notification-preferences/", "PATCH", JSONObject().put("language", language).put("time_zone", ZoneId.systemDefault().id)) }
        DeviceSync.enqueue(getApplication())
        val target = if (mutable.value.screen.kind != "login") mutable.value else history.removeLastOrNull() ?: UiState(entry = ++entries)
        leaveCurrent()
        mutable.value = target.copy(user = repository.user(), depth = history.size, message = message, error = null)
        persistNavigation()
        refresh(quiet = target.loaded)
        loadPublicInfo()
    }

    /** A clean start without an account. */
    private fun signedOut(message: String, signIn: Boolean = false) {
        browseVisits.clear()
        history.forEach { evictedEntries.add(it.entry) }
        history.clear()
        leaveCurrent()
        mutable.value = UiState(entry = ++entries, message = message)
        if (signIn) {
            history.add(mutable.value.copy(message = null))
            mutable.value = UiState(Screen("", "login", "login"), depth = 1, entry = ++entries, message = message)
        }
        persistNavigation()
        refresh()
        loadPublicInfo()
    }

    fun logout(all: Boolean) {
        pending?.cancel()
        viewModelScope.launch {
            mutable.value = mutable.value.copy(working = true)
            val remote = repository.signOut(all)
            signedOut(words.getString(if (remote) R.string.signed_out else R.string.local_signout_only))
        }
    }

    /** Sends one change, says what came of it, and refreshes the screen underneath. */
    fun act(path: String, method: String = "POST", body: JSONObject = JSONObject(), done: String? = null, after: (() -> Unit)? = null) = viewModelScope.launch {
        mutable.value = mutable.value.copy(working = true, error = null, message = null)
        try {
            val result = repository.mutate(path, method, body)
            mutable.value = mutable.value.copy(message = outcome(result) ?: done ?: words.getString(R.string.saved))
            after?.invoke()
            refresh(quiet = mutable.value.loaded)
        } catch (error: Exception) { failure(error) }
        finally { mutable.value = mutable.value.copy(working = false) }
    }

    /** Registering can also mean the waitlist, so say which one it was. */
    private fun outcome(result: Any): String? {
        val records = if (result is JSONArray) rows(result) else listOfNotNull((result as? JSONObject)?.takeIf { it.has("state") })
        if (records.isEmpty()) return null
        val states = records.map { it.text("state") }
        val text = if (result is JSONArray) words.getString(R.string.series_outcome, states.count { it != "waitlisted" }, states.count { it == "waitlisted" })
            else words.getString(when (states.single()) {
                "registered" -> R.string.state_registered
                "waitlisted" -> R.string.waitlist_note
                "pending_reconfirm" -> R.string.state_pending_reconfirm
                else -> R.string.state_cancelled
            })
        val overlaps = records.any { it.optBoolean("overlap_warning") }
        return if (overlaps) text + " " + words.getString(R.string.overlap_note) else text
    }

    fun remind(occurrence: Long, minutes: Int?) {
        val path = "occurrences/$occurrence/reminder/"
        if (minutes == null) act(path, "DELETE", done = words.getString(R.string.reminder_removed))
        else act(path, "PUT", JSONObject().put("offset_minutes", minutes), words.getString(R.string.reminder_set, reminderText(words, minutes)))
    }

    fun resendVerification() {
        val email = mutable.value.user?.text("email") ?: return
        act("auth/verification/request/", "POST", JSONObject().put("email", email), words.getString(R.string.done_verify))
    }

    /** Opens links from the web and from notifications. Anything unexpected is ignored. */
    fun navigateLink(uri: Uri?) {
        if (uri == null || !uri.isHierarchical) return
        val parts = uri.pathSegments
        if (uri.scheme == "https" && uri.host == Uri.parse(BuildConfig.SERVER_ORIGIN).host) {
            val id = parts.getOrNull(1)?.toLongOrNull()
            if (parts.size == 2 && id != null && parts[0] in listOf("events", "services")) open(itemScreen(parts[0].removeSuffix("s"), id))
        } else if (uri.scheme == "munassiq") {
            val id = parts.firstOrNull()?.toLongOrNull()
            val listed = uri.getQueryParameter("ids").orEmpty().split(',').mapNotNull(String::toLongOrNull)
            when (uri.host) {
                "occurrences" -> if (id != null) open(occurrenceScreen(id))
                "services" -> if (id != null) open(itemScreen("service", id))
                "events" -> if (id != null) open(itemScreen("event", id))
                    else if (listed.isNotEmpty()) open(Screen("events/?sort=date&ids=${listed.joinToString(",")}", "followed_events"))
                "registrations", "mine" -> open(destination(uri.host.orEmpty()))
                "requests" -> open(Screen("me/organizer-requests/", "requests"))
            }
        }
    }

    suspend fun lookup(path: String): Any = repository.api.request(path)
    fun showError(error: Exception) { failure(error) }

    /** Countries, categories and currencies, fetched once and available offline. */
    suspend fun reference(name: String): List<JSONObject> =
        references[name] ?: rows(repository.load("$name/").value).also { references[name] = it }

    fun edit(spec: FormSpec) {
        form = FormSession(spec, getApplication<Application>().displayLanguage())
        // Android ended the process while a form was open: what was typed comes back.
        // A field the spec fills in itself (an import draft, an edit) keeps its prefilled value.
        savedState.get<Bundle>("form_draft")?.let { draft ->
            val values = draft.getString("values")
            if (draft.getString("title") == spec.title && !values.isNullOrBlank())
                runCatching { form?.restoreDraft(JSONObject(values)) }
        }
    }
    fun closeForm() { form = null }

    internal suspend fun checkImportedNames(rows: List<CatalogImportRow>): Set<Int> {
        val entries = rows.filter { it.kind in setOf("event", "service") && it.title.length in 1..160 }
        if (entries.isEmpty()) return emptySet()
        val body = JSONObject().put("entries", JSONArray(entries.map {
            JSONObject().put("row", it.number).put("kind", it.kind).put("title", it.title)
        }))
        val response = repository.api.request("catalog/import-name-check/", "POST", body) as JSONObject
        val matches = response.getJSONArray("matches")
        return (0 until matches.length()).map(matches::getInt).toSet()
    }

    internal suspend fun saveImportedDrafts(owner: Long, rows: List<CatalogImportRow>) = withContext(Dispatchers.IO) {
        require(repository.user()?.optLong("id") == owner && hasRole(repository.user(), "organizer"))
        require(rows.isNotEmpty() && rows.all { it.problems().isEmpty() })
        importedDrafts.add(owner, rows)
    }

    internal fun openImportedDraft(owner: Long, draft: ImportedCatalogDraft) {
        val row = draft.row
        val event = row.kind == "event"
        val initial = JSONObject().put(if (event) "title" else "name", row.title)
            .put("description", row.description).put("address", row["location"])
            .put("phone", normalizedImportPhone(row["phone"])).put("time_zone", "Asia/Damascus")
        if (row["latitude"].isNotBlank()) {
            initial.put("latitude", row["latitude"]).put("longitude", row["longitude"])
        }
        if (event) {
            initial.put("starts_at", row.startsAt?.toString()).put("speaker_name", row["speaker"])
                .put("topic", row["topic"]).put("online_url", row["online_url"]).put("registration_url", row["registration_url"])
            val start = row.startsAt
            val end = row.endsAt
            if (start != null && end != null) initial.put("duration_minutes", java.time.Duration.between(start, end).toMinutes().coerceAtLeast(1))
            if (row["online_url"].isNotBlank()) initial.put("mode", if (row["location"].isBlank()) "online" else "both")
        } else if (row["service_type"].isNotBlank()) initial.put("type", row["service_type"])
        edit(NativeForms.content(row.kind, initial = initial))
        form?.importedDraft = owner to draft.id
    }

    fun session(spec: FormSpec): FormSession =
        form?.takeIf { it.spec === spec } ?: FormSession(spec, getApplication<Application>().displayLanguage())

    /** Submits from here rather than from the screen, so turning the phone does not cancel it. */
    fun submit(session: FormSession) {
        if (session.working) return
        session.working = true
        session.error = null
        viewModelScope.launch {
            try {
                val spec = session.spec
                val body = session.body(words)
                if (spec.title == "new_service" && !session.similarConfirmed && similarName(body.getString("name"))) {
                    session.similarName = true
                    throw InputProblem(words.getString(R.string.confirm_duplicate))
                }
                val response = if (spec.title == "apply") repository.api.upload(spec.path, checkNotNull(session.credential), body, "credential")
                    else repository.mutate(spec.path, spec.method, body)
                session.importedDraft?.let { (owner, id) -> importedDrafts.remove(owner, id) }
                completed(session, body, response)
                session.finished = true
            } catch (error: Exception) { session.error = localizedError(words, error) }
            finally { session.working = false }
        }
    }

    private suspend fun similarName(name: String): Boolean =
        (repository.api.request("services/duplicate-check/", "POST", JSONObject().put("name", name)) as JSONObject).optBoolean("similar_name_exists")

    private suspend fun completed(session: FormSession, body: JSONObject, response: Any) {
        val app = getApplication<Application>()
        val language = body.text("language")
        if (language in listOf("ar", "en")) {
            session.restart = app.displayLanguage() != language
            display.edit().putString("language", language).apply()
        }
        val message = doneText(words, session.spec, body)
        when (session.spec.title) {
            "signup" -> {
                repository.vault.save(response as JSONObject)
                signedIn(message)
            }
            "password", "delete_account" -> {
                repository.clearLocal()
                signedOut(message, signIn = session.spec.title == "password")
            }
            else -> {
                mutable.value = mutable.value.copy(message = message, user = repository.user())
                refresh(quiet = mutable.value.loaded)
            }
        }
    }

    /** Uploads a chosen file, or keeps an application's private credential until it is sent. */
    fun attach(session: FormSession, uri: Uri) {
        val field = session.upload ?: return
        session.working = true
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { read(uri) }
                if (field.type == "credential") session.credential = bytes
                else {
                    val id = repository.api.upload(if (field.type == "pdf") "uploads/event-pdfs/" else "uploads/images/", bytes).getLong("id")
                    session.values[field.key] = if (field.type == "images") JSONArray(session.ids(field.key) + id).toString() else id.toString()
                }
            } catch (error: Exception) { session.error = localizedError(words, error) }
            finally { session.working = false }
        }
    }

    private fun read(uri: Uri): ByteArray {
        val stream = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw InputProblem(words.getString(R.string.attachment_unreadable))
        return stream.use {
            val buffer = java.io.ByteArrayOutputStream()
            val block = ByteArray(8192)
            while (true) {
                val count = it.read(block)
                if (count < 0) break
                buffer.write(block, 0, count)
                if (buffer.size() > 5 * 1024 * 1024) throw InputProblem(words.getString(R.string.file_limit_error))
            }
            buffer.toByteArray()
        }
    }
}
