package org.munassiq.app.telegram

import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

internal const val snapshotLimit = 12 * 1024 * 1024
internal const val workspaceLimit = 48 * 1024 * 1024
internal fun json(vararg entries: Pair<String, Any?>): JSONObject =
    JSONObject().apply { entries.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) } }
internal fun <T> JSONArray.values(read: (JSONObject) -> T): List<T> = List(length()) { read(getJSONObject(it)) }
internal fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)

internal fun Listing.encode() = json(
    "id" to id, "kind" to kind.name, "title" to title, "description" to description,
    "location" to location, "start" to start?.toString(), "end" to end?.toString(), "contact" to contact,
    "map_pin" to mapPin?.let { json("latitude" to it.latitude, "longitude" to it.longitude) }
)
internal fun listing(value: JSONObject) = Listing(
    value.getString("id"), ListingKind.valueOf(value.getString("kind")), value.getString("title"),
    value.getString("description"), value.getString("location"), value.optional("start")?.let(Instant::parse),
    value.optional("end")?.let(Instant::parse), value.getString("contact"),
    if (value.isNull("map_pin")) null else value.getJSONObject("map_pin").let {
        MapPin(it.getDouble("latitude"), it.getDouble("longitude"))
    }
)

internal fun Editor.encode() = json("id" to id, "name" to name)
internal fun editor(value: JSONObject) = Editor(value.getString("id"), value.getString("name"))
private fun Slot.encode() = json("editor" to editor, "start" to start, "end" to end)
private fun slot(value: JSONObject) = Slot(value.getString("editor"), value.getInt("start"), value.getInt("end"))

internal fun Rota.encode(): JSONObject {
    val weeklyEntries = weekly.map { (day, slots) -> day.name to JSONArray(slots.map(Slot::encode)) }
    val overrideEntries = overrides.map { (date, slots) -> date.toString() to JSONArray(slots.map(Slot::encode)) }
    return json("weekly" to JSONObject(weeklyEntries.toMap()), "overrides" to JSONObject(overrideEntries.toMap()))
}

internal fun rota(value: JSONObject): Rota {
    val weekly = value.getJSONObject("weekly")
    val overrides = value.getJSONObject("overrides")
    return Rota(
        weekly.keys().asSequence().associate { DayOfWeek.valueOf(it) to weekly.getJSONArray(it).values(::slot) },
        overrides.keys().asSequence().associate { LocalDate.parse(it) to overrides.getJSONArray(it).values(::slot) }
    )
}

internal fun Snapshot.encode() = json(
    // Older writers reject snapshots that contain fields they cannot preserve.
    "schema" to when {
        ownerRecoveryHash != null -> 3
        listings.any { it.mapPin != null } -> 2
        else -> 1
    },
    "project" to project, "id" to id, "parent" to parent, "sequence" to sequence,
    "published" to published.toString(), "listings" to JSONArray(listings.map(Listing::encode)),
    "editors" to JSONArray(editors.map(Editor::encode)), "rota" to rota.encode()
).apply {
    ownerRecoveryHash?.let { put("owner_recovery", it) }
}
internal fun snapshot(value: JSONObject): Snapshot {
    val schema = value.getInt("schema")
    requireCatalog(schema in 1..3, Problem.INVALID)
    return Snapshot(
        value.getString("project"), value.getString("id"), value.optional("parent"), value.getLong("sequence"),
        Instant.parse(value.getString("published")), value.getJSONArray("listings").values(::listing),
        value.getJSONArray("editors").values(::editor), rota(value.getJSONObject("rota")),
        value.optional("owner_recovery")
    ).also {
        requireCatalog(schema >= 2 || it.listings.none { listing -> listing.mapPin != null }, Problem.INVALID)
        requireCatalog((schema == 3) == (it.ownerRecoveryHash != null), Problem.INVALID)
        it.validate()
    }
}

internal fun Connection.encode() = json("schema" to 1, "project" to project, "group" to group,
    "token" to token, "key" to key, "actor" to actor)
internal fun connection(value: JSONObject): Connection {
    requireCatalog(value.getInt("schema") == 1, Problem.INVALID)
    return Connection(value.getString("project"), value.getString("token"), value.getLong("group"),
        value.getString("key"), value.optional("actor"))
}
internal fun Document.encode() = json("id" to id, "file" to file)
internal fun document(value: JSONObject) = Document(value.getString("id"), value.getString("file"))

internal fun Workspace.encode(): JSONObject {
    val draftEntries = drafts.mapValues { (_, draft) -> json("base" to draft.base,
        "changes" to JSONArray(draft.changes.map { (id, value) -> json("id" to id, "value" to value?.encode()) }))
    }
    return json("schema" to 1, "connection" to connection?.encode(), "published" to published?.encode(),
        "refreshed" to refreshed?.toString(), "drafts" to JSONObject(draftEntries),
        "attempt" to attempt?.let { json("base" to it.base, "snapshot" to it.snapshot.encode(), "actor" to it.actor) },
        "published_file" to publishedFile,
        "owner_recovery" to ownerRecovery?.let { json("secret" to it.secret, "saved" to it.saved) })
}

internal fun workspace(value: JSONObject): Workspace {
    requireCatalog(value.getInt("schema") == 1, Problem.INVALID)
    val drafts = value.getJSONObject("drafts")
    return Workspace(
        value.optJSONObject("connection")?.let(::connection), value.optJSONObject("published")?.let(::snapshot),
        value.optional("refreshed")?.let(Instant::parse),
        drafts.keys().asSequence().associateWith { key ->
            val draft = drafts.getJSONObject(key)
            Draft(draft.getString("base"), draft.getJSONArray("changes").values {
                it.getString("id") to it.optJSONObject("value")?.let(::listing)
            }.toMap())
        },
        value.optJSONObject("attempt")?.let {
            Attempt(it.optional("base"), snapshot(it.getJSONObject("snapshot")), it.optional("actor"))
        },
        value.optional("published_file"),
        value.optJSONObject("owner_recovery")?.let { OwnerRecovery(it.getString("secret"), it.getBoolean("saved")) }
    )
}

internal fun java.io.InputStream.readBounded(maximum: Int): ByteArray = use { input ->
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        requireCatalog(count <= maximum - output.size(), Problem.INVALID)
        output.write(buffer, 0, count)
    }
    output.toByteArray()
}

internal interface TelegramMode {
    val demo: Boolean
    val session: CatalogSession
    suspend fun create(token: String, group: String)
    suspend fun importInvite(bytes: ByteArray, password: String)
    suspend fun exportInvite(actor: String?, password: String): ByteArray
    suspend fun exportOwnerBackup(password: String): ByteArray = throw CatalogFailure(Problem.ACCESS)
    suspend fun mapPreview(pin: MapPin): ImageBitmap? = null
    fun demoAction(action: DemoAction) = Unit
    fun demoEnrollment() = Unit
    fun sampleInvite(admin: Boolean): ByteArray = byteArrayOf()
}

internal enum class DemoAction { ADVANCE, OFFLINE, RACE, INTERRUPT, RESET }
