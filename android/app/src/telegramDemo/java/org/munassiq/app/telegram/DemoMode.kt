package org.munassiq.app.telegram

import android.content.Context
import org.json.JSONObject
import org.munassiq.app.R
import org.munassiq.app.withDisplayLanguage
import java.time.DayOfWeek
import java.time.Instant
import java.util.UUID

internal fun createTelegramMode(context: Context): TelegramMode = DemoMode(context)

// The demo reseeds itself when its remote file is missing.
internal suspend fun resetTelegramLocalData(context: Context) {
    WorkspaceFile(context.filesDir.resolve("demo-workspace")).reset()
    WorkspaceFile(context.filesDir.resolve("demo-remote")).reset()
    context.getSharedPreferences("demo-controls", Context.MODE_PRIVATE).edit().clear().commit()
}

private val sampleTime = Instant.parse("2026-01-05T05:00:00Z")
private const val editorId = "demo-editor"
private val sampleConnection = Connection("munassiq-demo", "", -1, "", ownerId)

private class DemoMode(private val context: Context) : TelegramMode {
    override val demo = true
    private val preferences = context.getSharedPreferences("demo-controls", Context.MODE_PRIVATE)
    private val workspace = WorkspaceFile(context.filesDir.resolve("demo-workspace"))
    private val remote = WorkspaceFile(context.filesDir.resolve("demo-remote"))
    private val transport = DemoTransport(remote)
    override var session: CatalogSession
        private set

    init {
        if (remote.read().published == null) seed()
        session = CatalogSession(workspace, transport, now = ::clock)
    }

    private fun clock() = Instant.ofEpochSecond(preferences.getLong("clock", sampleTime.epochSecond))
    private fun seed() {
        val strings = context.withDisplayLanguage(westernDigits = true).resources
        val sample = Snapshot(project = sampleConnection.project, published = sampleTime,
            editors = listOf(Editor(editorId, strings.getString(R.string.demo_admin))),
            rota = Rota(DayOfWeek.values().associateWith { listOf(hourSlot(ownerId, 0, 9), hourSlot(editorId, 9, 24)) }),
            listings = listOf(
                Listing("event-1", ListingKind.EVENT, strings.getString(R.string.demo_workshop_title),
                    strings.getString(R.string.demo_workshop_description), strings.getString(R.string.demo_workshop_place),
                    sampleTime.plusSeconds(5 * 3600), sampleTime.plusSeconds(7 * 3600), "https://example.com",
                    mapPin = MapPin(33.5138, 36.2765)),
                Listing("event-2", ListingKind.EVENT, strings.getString(R.string.demo_meetup_title),
                    strings.getString(R.string.demo_meetup_description), strings.getString(R.string.demo_meetup_place),
                    sampleTime.plusSeconds(29 * 3600)),
                Listing("service-1", ListingKind.SERVICE, strings.getString(R.string.demo_library_title),
                    strings.getString(R.string.demo_library_description), strings.getString(R.string.demo_library_place),
                    mapPin = MapPin(33.515, 36.279)),
                Listing("service-2", ListingKind.SERVICE, strings.getString(R.string.demo_meeting_room_title),
                    strings.getString(R.string.demo_meeting_room_description), strings.getString(R.string.demo_meeting_room_place)),
                Listing("event-archive", ListingKind.EVENT, strings.getString(R.string.demo_previous_workshop),
                    start = sampleTime.minusSeconds(72 * 3600), end = sampleTime.minusSeconds(70 * 3600)),
                Listing("event-long", ListingKind.EVENT, strings.getString(R.string.demo_long_workshop),
                    start = sampleTime.plusSeconds(8 * 86400), speaker = "Sam", topic = strings.getString(R.string.demo_learning),
                    online = "https://example.com/events", categoryIds = setOf("learning"))
            ), categories = listOf(Category("learning", strings.getString(R.string.demo_learning))))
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
            session.bootstrap(sampleConnection)
        } catch (error: Exception) {
            if (remote.read().published == null && session.state.connection == null) remote.write(saved)
            throw error
        }
    }

    override suspend fun importInvite(bytes: ByteArray, password: String) {
        val data = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        requireCatalog(data.getString("format") == "munassiq-demo-invite-1", Problem.INVALID)
        session.join(sampleConnection.copy(actor = data.optional("actor")))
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
            }
            DemoAction.OFFLINE -> transport.offline = !transport.offline
            DemoAction.RACE -> transport.race = true
            DemoAction.INTERRUPT -> transport.interrupt = true
            DemoAction.RESET -> {
                seed()
                session = CatalogSession(workspace, transport, now = ::clock)
            }
        }
    }

    override fun demoEnrollment() {
        workspace.reset()
        session = CatalogSession(workspace, transport, now = ::clock)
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
