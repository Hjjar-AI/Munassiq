package org.munassiq.app.telegram

import android.content.Context
import org.json.JSONObject
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.munassiq.app.R
import org.munassiq.app.withDisplayLanguage
import java.time.DayOfWeek
import java.time.DateTimeException
import java.time.Instant
import java.util.UUID

internal fun createTelegramMode(context: Context): TelegramMode = DemoMode(context)

// The demo reseeds itself when its remote file is missing.
internal suspend fun resetTelegramLocalData(context: Context) {
    WorkspaceFile(context.filesDir.resolve("demo-workspace")).reset()
    WorkspaceFile(context.filesDir.resolve("demo-remote")).reset()
    context.getSharedPreferences("demo-controls", Context.MODE_PRIVATE).edit().clear().commit()
    clearDemoNotifications(context)
}

private val sampleTime = Instant.parse("2026-01-05T05:00:00Z")
private const val editorId = "demo-editor"
private const val demoBackupFormat = "munassiq-demo-catalog-backup-1"
private val sampleConnection = Connection("munassiq-demo", "", -1, "")

internal fun readWidgetWorkspace(context: Context): Pair<Workspace, Instant> {
    val controls = context.getSharedPreferences("demo-controls", Context.MODE_PRIVATE)
    val now = Instant.ofEpochSecond(controls.getLong("clock", sampleTime.epochSecond))
    return WorkspaceFile(context.filesDir.resolve("demo-workspace")).read() to now
}

internal suspend fun requestWidgetRefresh(context: Context, expectedProject: String?) {
    val refreshed = withTimeoutOrNull(7_000) {
        telegramOperationLock.withLock {
            val mode = createTelegramMode(context)
            val project = mode.session.state.connection?.project
            if (project != null && (expectedProject == null || project == expectedProject)) {
                mode.session.refresh()
                mode.updateNotifications()
            }
        }
        true
    } ?: false
    CatalogWidgets.render(context, refreshFailed = !refreshed)
}

private class DemoMode(private val context: Context) : TelegramMode {
    override val demo = true
    private val preferences = context.getSharedPreferences("demo-controls", Context.MODE_PRIVATE)
    private val workspace = WorkspaceFile(context.filesDir.resolve("demo-workspace"))
    private val remote = WorkspaceFile(context.filesDir.resolve("demo-remote"))
    private val transport = DemoTransport(remote)
    private val notifications = DemoNotifications(context)
    override var session: CatalogSession
        private set

    init {
        if (remote.read().published == null) seed()
        session = CatalogSession(workspace, transport, now = ::clock)
    }

    private fun clock() = Instant.ofEpochSecond(preferences.getLong("clock", sampleTime.epochSecond))
    override fun updateNotifications() {
        notifications.sync(session.state, clock())
        runCatching { CatalogWidgets.render(context) }
    }

    private fun seed() {
        val strings = context.withDisplayLanguage(westernDigits = true).resources
        val sample = Snapshot(project = sampleConnection.project, published = sampleTime,
            editors = listOf(Editor(editorId, strings.getString(R.string.demo_admin))),
            rota = Rota(DayOfWeek.values().associateWith { listOf(hourSlot(ownerId, 0, 9), hourSlot(editorId, 9, 24)) }),
            listings = demoListings(strings, sampleTime), categories = demoCategories(strings))
        remote.write(Workspace(published = sample))
        workspace.write(Workspace(sampleConnection, sample, sampleTime))
        check(preferences.edit().remove("clock").commit())
        transport.offline = false
        transport.interrupt = false
        transport.race = false
    }

    override suspend fun create(token: String, group: String) {
        // A demo-only empty remote lets the same bootstrap path run end to end.
        requireCatalog(session.state.connection == null, Problem.ACCESS)
        val saved = remote.read()
        remote.reset()
        try {
            session.bootstrap(sampleConnection.copy(actor = ownerId))
        } catch (error: Exception) {
            if (remote.read().published == null && session.state.connection == null) remote.write(saved)
            throw error
        }
    }

    override suspend fun importInvite(bytes: ByteArray, password: String) {
        val data = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        if (data.getString("format") == demoBackupFormat) {
            requireCatalog(session.state.connection == null, Problem.CONFLICT)
            val (catalog, savedTime) = readDemoBackup(data)
            val restored = catalog.copy(id = UUID.randomUUID().toString(), parent = null, sequence = 1)
            val previousRemote = remote.read()
            val previousTime = clock()
            try {
                requireCatalog(preferences.edit().putLong("clock", savedTime.epochSecond).commit(), Problem.STORAGE_WRITE)
                remote.write(Workspace(published = restored))
                try {
                    workspace.write(Workspace(sampleConnection.copy(actor = ownerId), restored, savedTime))
                } catch (failure: CatalogFailure) {
                    remote.write(previousRemote)
                    throw failure
                }
            } catch (failure: CatalogFailure) {
                preferences.edit().putLong("clock", previousTime.epochSecond).apply()
                throw failure
            }
            transport.offline = false
            transport.interrupt = false
            transport.race = false
            session = CatalogSession(workspace, transport, now = ::clock)
            return
        }
        requireCatalog(data.getString("format") == "munassiq-demo-invite-1", Problem.INVALID)
        session.join(sampleConnection.copy(actor = data.optional("actor")))
    }

    override suspend fun exportOwnerBackup(password: String): ByteArray {
        val current = session.state
        requireCatalog(current.connection?.actor == ownerId, Problem.ACCESS)
        val catalog = current.published ?: throw CatalogFailure(Problem.EMPTY)
        val file = json("format" to demoBackupFormat, "clock" to clock().toString(), "catalog" to catalog.encode())
            .toString().encodeToByteArray()
        requireCatalog(file.size <= workspaceLimit, Problem.FILE)
        return file
    }

    override suspend fun verifyOwnerBackup(bytes: ByteArray, password: String) {
        readDemoBackup(JSONObject(bytes.decodeToString(throwOnInvalidSequence = true)))
    }

    private fun readDemoBackup(value: JSONObject): Pair<Snapshot, Instant> {
        requireCatalog(value.getString("format") == demoBackupFormat, Problem.FILE)
        val catalog = snapshot(value.getJSONObject("catalog"))
        requireCatalog(catalog.project == sampleConnection.project && catalog.ownerRecoveryHash == null, Problem.FILE)
        val savedTime = try {
            Instant.parse(value.getString("clock")).also { it.atZone(catalogZone) }
        } catch (_: DateTimeException) {
            throw CatalogFailure(Problem.FILE)
        }
        return catalog to savedTime
    }

    override suspend fun exportInvite(actor: String?, password: String): ByteArray {
        session.invite(actor)
        return json("format" to "munassiq-demo-invite-1", "actor" to actor).toString().encodeToByteArray()
    }

    override fun sampleInvite(admin: Boolean) =
        json("format" to "munassiq-demo-invite-1", "actor" to if (admin) editorId else null)
            .toString().encodeToByteArray()

    override fun demoAction(action: DemoAction) {
        when (action) {
            DemoAction.ADVANCE -> {
                val current = clock()
                val rota = session.state.published?.rota
                val time = rota?.active(current)?.until ?: rota?.next(current)?.from ?: current.plusSeconds(3600)
                check(preferences.edit().putLong("clock", time.epochSecond).commit())
                notifications.advance(session.state, current, time, online = !transport.offline)
            }
            DemoAction.OFFLINE -> transport.offline = !transport.offline
            DemoAction.RACE -> transport.race = true
            DemoAction.INTERRUPT -> transport.interrupt = true
            DemoAction.RESET -> {
                seed()
                session = CatalogSession(workspace, transport, now = ::clock)
                clearDemoNotifications(context)
            }
        }
    }

    override fun demoEnrollment() {
        workspace.reset()
        session = CatalogSession(workspace, transport, now = ::clock)
        clearDemoNotifications(context)
    }
}

private class DemoTransport(private val remote: WorkspaceStore) : CatalogTransport {
    var offline = false
    var race = false
    var interrupt = false
    private val uploads = mutableMapOf<String, Snapshot>()

    override suspend fun pointer(connection: Connection): Pointer? {
        requireCatalog(!offline, Problem.CONNECTION)
        val workspace = remote.read()
        val current = workspace.published ?: return null
        return Pointer(1, Document(current.id, current.id), workspace.attempt?.snapshot?.let { Document(it.id, it.id) })
    }

    override suspend fun download(connection: Connection, document: Document): Snapshot {
        requireCatalog(!offline, Problem.CONNECTION)
        val saved = remote.read()
        return listOfNotNull(saved.published, saved.attempt?.snapshot).firstOrNull { it.id == document.id }
            ?: throw CatalogFailure(Problem.EMPTY)
    }

    override suspend fun upload(connection: Connection, snapshot: Snapshot): Document {
        requireCatalog(!offline, Problem.CONNECTION)
        uploads.clear()
        uploads[snapshot.id] = snapshot
        if (race) {
            race = false
            remote.read().published?.let { current ->
                val updated = current.copy(id = UUID.randomUUID().toString(), parent = current.id,
                    sequence = current.sequence + 1, published = snapshot.published)
                remote.write(Workspace(published = updated, attempt = Attempt(null, current, null)))
            }
        }
        return Document(snapshot.id, snapshot.id)
    }

    override suspend fun commit(connection: Connection, base: Pointer?, document: Document) {
        requireCatalog(pointer(connection) == base, Problem.CONFLICT)
        val candidate = uploads.remove(document.id) ?: throw CatalogFailure(Problem.EMPTY)
        val previous = remote.read().published
        remote.write(Workspace(published = candidate, attempt = previous?.let { Attempt(null, it, null) }))
        if (interrupt) {
            interrupt = false
            throw CatalogFailure(Problem.UNCERTAIN)
        }
    }
}
