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
internal fun JSONArray.strings(): List<String> = List(length(), ::getString)
internal fun JSONObject.optional(key: String) = if (isNull(key)) null else getString(key)

internal fun Listing.encode() = json(
    "id" to id, "kind" to kind.name, "title" to title, "description" to description,
    "location" to location, "start" to start?.toString(), "end" to end?.toString(), "contact" to contact,
    "map_pin" to mapPin?.let { json("latitude" to it.latitude, "longitude" to it.longitude) }
).apply {
    if (categoryIds.isNotEmpty()) put("categories", JSONArray(categoryIds.sorted()))
    if (contacts.isNotEmpty()) put("contacts", JSONArray(contacts))
    for ((name, value) in listOf(
        "service_type" to serviceType?.name, "service_note" to serviceTypeNote, "price" to price,
        "currency" to currency, "speaker" to speaker, "topic" to topic, "online" to online,
        "registration" to registration, "pdf" to pdf
    )) if (!value.isNullOrEmpty()) put(name, value)
    hours?.let { working ->
        put("hours", json("zone" to working.zone, "weekly" to JSONObject(working.weekly.map { (day, windows) ->
            day.name to JSONArray(windows.map { json("start" to it.start, "end" to it.end) })
        }.toMap())))
    }
}
internal fun listing(value: JSONObject) = Listing(
    value.getString("id"), ListingKind.valueOf(value.getString("kind")), value.getString("title"),
    value.getString("description"), value.getString("location"), value.optional("start")?.let(Instant::parse),
    value.optional("end")?.let(Instant::parse), value.getString("contact"),
    if (value.isNull("map_pin")) null else value.getJSONObject("map_pin").let {
        MapPin(it.getDouble("latitude"), it.getDouble("longitude"))
    },
    categoryIds = value.optJSONArray("categories")?.strings()?.toSet().orEmpty(),
    contacts = value.optJSONArray("contacts")?.strings().orEmpty(),
    serviceType = value.optional("service_type")?.let(ServiceType::valueOf),
    serviceTypeNote = value.optString("service_note"),
    hours = value.optJSONObject("hours")?.let { hours ->
        val weekly = hours.getJSONObject("weekly")
        ServiceHours(hours.getString("zone"), weekly.keys().asSequence().associate { key ->
            DayOfWeek.valueOf(key) to weekly.getJSONArray(key).values { HoursWindow(it.getInt("start"), it.getInt("end")) }
        })
    },
    price = value.optString("price"), currency = value.optString("currency"),
    speaker = value.optString("speaker"), topic = value.optString("topic"), online = value.optString("online"),
    registration = value.optString("registration"), pdf = value.optString("pdf")
)

internal fun Editor.encode() = json("id" to id, "name" to name)
internal fun editor(value: JSONObject) = Editor(value.getString("id"), value.getString("name"))
private fun Category.encode() = json("id" to id, "name" to name)
private fun category(value: JSONObject) = Category(value.getString("id"), value.getString("name"))
private fun Slot.encode(unit: Int) = json("editor" to editor, "start" to start / unit, "end" to end / unit)
private fun slot(value: JSONObject, unit: Int): Slot {
    val start = value.getInt("start")
    val end = value.getInt("end")
    requireCatalog(start in 0 until minutesPerDay / unit && end in 1..minutesPerDay / unit, Problem.INVALID)
    return Slot(value.getString("editor"), start * unit, end * unit)
}

internal fun Rota.encode(unit: Int = 1): JSONObject {
    val weeklyEntries = weekly.map { (day, slots) -> day.name to JSONArray(slots.map { it.encode(unit) }) }
    val overrideEntries = overrides.map { (date, slots) -> date.toString() to JSONArray(slots.map { it.encode(unit) }) }
    return json("weekly" to JSONObject(weeklyEntries.toMap()), "overrides" to JSONObject(overrideEntries.toMap()))
}

internal fun rota(value: JSONObject, unit: Int = 1): Rota {
    val weekly = value.getJSONObject("weekly")
    val overrides = value.getJSONObject("overrides")
    return Rota(
        weekly.keys().asSequence().associate { key -> DayOfWeek.valueOf(key) to weekly.getJSONArray(key).values { slot(it, unit) } },
        overrides.keys().asSequence().associate { key -> LocalDate.parse(key) to overrides.getJSONArray(key).values { slot(it, unit) } }
    )
}

internal fun Snapshot.encode() = json(
    // Older writers reject snapshots that contain fields they cannot preserve.
    "schema" to schema,
    "project" to project, "id" to id, "parent" to parent, "sequence" to sequence,
    "published" to published.toString(), "listings" to JSONArray(listings.map(Listing::encode)),
    "editors" to JSONArray(editors.map(Editor::encode)), "rota" to rota.encode(if (schema == 4) 1 else 60)
).apply {
    ownerRecoveryHash?.let { put("owner_recovery", it) }
    if (categories.isNotEmpty()) put("categories", JSONArray(categories.map(Category::encode)))
}
internal fun snapshot(value: JSONObject): Snapshot {
    val schema = value.getInt("schema")
    requireCatalog(schema <= catalogSchema, Problem.OUTDATED)
    requireCatalog(schema > 0, Problem.INVALID)
    return Snapshot(
        value.getString("project"), value.getString("id"), value.optional("parent"), value.getLong("sequence"),
        Instant.parse(value.getString("published")), value.getJSONArray("listings").values(::listing),
        value.getJSONArray("editors").values(::editor), rota(value.getJSONObject("rota"), if (schema == 4) 1 else 60),
        value.optional("owner_recovery"), value.optJSONArray("categories")?.values(::category).orEmpty(), schema
    ).also {
        requireCatalog(schema >= 2 || it.listings.none { listing -> listing.mapPin != null }, Problem.INVALID)
        requireCatalog(schema >= 3 || it.ownerRecoveryHash == null, Problem.INVALID)
        requireCatalog(it.schema == schema && (schema != 3 || it.ownerRecoveryHash != null), Problem.INVALID)
        it.validate()
    }
}

internal fun Connection.encode() = json("schema" to 1, "project" to project, "group" to group,
    "token" to token, "key" to key, "actor" to actor).apply {
    replacementProof?.let { put("replacement_proof", it) }
}
internal fun connection(value: JSONObject): Connection {
    val schema = value.getInt("schema")
    requireCatalog(schema <= 1, Problem.OUTDATED)
    requireCatalog(schema == 1, Problem.INVALID)
    return Connection(value.getString("project"), value.getString("token"), value.getLong("group"),
        value.getString("key"), value.optional("actor"), value.optional("replacement_proof")?.takeIf { it.length <= 64 })
}
internal fun Document.encode() = json("id" to id, "file" to file)
internal fun document(value: JSONObject) = Document(value.getString("id"), value.getString("file"))
private fun Pointer.encode() = json("message" to message, "current" to current.encode(), "previous" to previous?.encode())
private fun pointer(value: JSONObject) = Pointer(value.getLong("message"), document(value.getJSONObject("current")),
    value.optJSONObject("previous")?.let(::document))

internal fun Snapshot.portableJson() = json(
    "format" to "munassiq-catalog", "version" to 1,
    "listings" to JSONArray(listings.map(Listing::encode)), "editors" to JSONArray(editors.map(Editor::encode)),
    "rota" to rota.encode(), "categories" to JSONArray(categories.map(Category::encode))
).toString(2)

internal fun portableCatalog(bytes: ByteArray): CatalogContents {
    val value = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
    requireCatalog(value.getString("format") == "munassiq-catalog", Problem.FILE)
    val version = value.getInt("version")
    requireCatalog(version <= 1, Problem.OUTDATED)
    requireCatalog(version == 1, Problem.FILE)
    val result = CatalogContents(
        value.getJSONArray("listings").values(::listing), value.getJSONArray("editors").values(::editor),
        rota(value.getJSONObject("rota")), value.getJSONArray("categories").values(::category)
    )
    Snapshot("import", published = Instant.EPOCH, listings = result.listings, editors = result.editors,
        rota = result.rota, categories = result.categories).validate()
    return result
}

internal fun Snapshot.listingsCsv(): String = buildString {
    val names = categories.associate { it.id to it.name }
    fun row(values: List<String>) = append(values.joinToString(",") { value ->
        val first = value.trimStart().firstOrNull()
        val safe = if (first in listOf('=', '+', '-', '@') || value.firstOrNull() in listOf('\t', '\r', '\n')) "'$value" else value
        "\"" + safe.replace("\"", "\"\"") + "\""
    }).append("\r\n")
    append('\uFEFF')
    row(listOf("id", "kind", "title", "description", "location", "start_utc", "end_utc", "contacts",
        "latitude", "longitude", "categories", "service_type", "service_note", "hours", "price", "currency",
        "speaker", "topic", "online", "registration", "pdf"))
    listings.forEach {
        row(listOf(it.id, it.kind.name, it.title, it.description, it.location, it.start?.toString().orEmpty(),
            it.end?.toString().orEmpty(), it.contactLinks.joinToString(" | "), it.mapPin?.latitudeText.orEmpty(),
            it.mapPin?.longitudeText.orEmpty(), it.categoryIds.mapNotNull(names::get).joinToString(" | "),
            it.serviceType?.name.orEmpty(), it.serviceTypeNote, it.encode().optJSONObject("hours")?.toString().orEmpty(),
            it.price, it.currency, it.speaker, it.topic, it.online, it.registration, it.pdf))
    }
}

private fun encodeDraftListings(listings: Map<String, Listing?>) =
    JSONArray(listings.map { (id, value) -> json("id" to id, "value" to value?.encode()) })

private fun decodeDraftListings(value: JSONArray?): Map<String, Listing?> =
    value?.values { it.getString("id") to it.optJSONObject("value")?.let(::listing) }?.toMap().orEmpty()

internal fun Workspace.encode(): JSONObject {
    val draftEntries = drafts.mapValues { (_, draft) -> json("base" to draft.base,
        "changes" to encodeDraftListings(draft.changes), "originals" to encodeDraftListings(draft.originals))
    }
    return json("schema" to 1, "connection" to connection?.encode(), "published" to published?.encode(),
        "refreshed" to refreshed?.toString(), "drafts" to JSONObject(draftEntries),
        "attempt" to attempt?.let { json("base" to it.base, "snapshot" to it.snapshot.encode(), "actor" to it.actor,
            "commit_started" to it.commitStarted,
            "repair" to it.repair?.let { repair -> json("expected" to repair.expected?.encode(), "previous" to repair.previous.encode()) }) },
        "published_file" to publishedFile,
        "owner_recovery" to ownerRecovery?.let { json("secret" to it.secret, "verified" to it.verified) },
        "verified_pointer" to verifiedPointer?.encode(), "imported_rota" to importedRota?.encode(),
        "move" to move?.let { json("connection" to it.destination.encode(), "candidate" to it.candidate.encode(),
            "proposed_rota" to it.proposedRota.encode()) },
        "bookmarks" to JSONArray(bookmarks.sorted()), "invite_exported" to inviteExported,
        "reminder_source_project" to reminderSourceProject,
        "listing_changes" to JSONObject(listingChanges.mapValues { it.value.toString() }),
        "saved_event_updates" to JSONArray(savedEventUpdates.values.map {
            json("id" to it.listingId, "revision" to it.revision, "title" to it.title, "observed" to it.observedAt.toString(),
                "old_start" to it.oldStart.toString(), "old_end" to it.oldEnd?.toString(),
                "new_start" to it.newStart?.toString(), "new_end" to it.newEnd?.toString())
        }))
}

internal fun workspace(value: JSONObject): Workspace {
    requireCatalog(value.getInt("schema") == 1, Problem.INVALID)
    val drafts = value.getJSONObject("drafts")
    return Workspace(
        value.optJSONObject("connection")?.let(::connection), value.optJSONObject("published")?.let(::snapshot),
        value.optional("refreshed")?.let(Instant::parse),
        drafts.keys().asSequence().associateWith { key ->
            val draft = drafts.getJSONObject(key)
            Draft(draft.getString("base"), decodeDraftListings(draft.getJSONArray("changes")),
                decodeDraftListings(draft.optJSONArray("originals")))
        },
        value.optJSONObject("attempt")?.let {
            Attempt(it.optional("base"), snapshot(it.getJSONObject("snapshot")), it.optional("actor"),
                it.optJSONObject("repair")?.let { repair ->
                    PinRepair(repair.optJSONObject("expected")?.let(::pointer), document(repair.getJSONObject("previous")))
                }, it.optBoolean("commit_started", true))
        },
        value.optional("published_file"),
        value.optJSONObject("owner_recovery")?.let { OwnerRecovery(it.getString("secret"), it.optBoolean("verified")) },
        value.optJSONObject("verified_pointer")?.let(::pointer),
        value.optJSONObject("move")?.let {
            CatalogMove(connection(it.getJSONObject("connection")), snapshot(it.getJSONObject("candidate")),
                rota(it.getJSONObject("proposed_rota")))
        },
        value.optJSONObject("imported_rota")?.let(::rota),
        value.optJSONArray("bookmarks")?.strings()?.toSet().orEmpty(),
        value.optBoolean("invite_exported"),
        value.optJSONArray("saved_event_updates")?.values {
            SavedEventUpdate(it.getString("id"), it.getString("revision"), it.getString("title"),
                Instant.parse(it.getString("observed")), Instant.parse(it.getString("old_start")),
                it.optional("old_end")?.let(Instant::parse), it.optional("new_start")?.let(Instant::parse),
                it.optional("new_end")?.let(Instant::parse))
        }?.associateBy(SavedEventUpdate::listingId).orEmpty(),
        value.optional("reminder_source_project"),
        value.optJSONObject("listing_changes")?.let { changes ->
            changes.keys().asSequence().associateWith { Instant.parse(changes.getString(it)) }
        }.orEmpty()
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
    suspend fun switchInvite(bytes: ByteArray, password: String) { throw CatalogFailure(Problem.ACCESS) }
    suspend fun exportInvite(actor: String?, password: String): ByteArray
    suspend fun exportOwnerBackup(password: String): ByteArray = throw CatalogFailure(Problem.ACCESS)
    suspend fun verifyOwnerBackup(bytes: ByteArray, password: String) { throw CatalogFailure(Problem.ACCESS) }
    suspend fun discoverGroup(token: String): List<Long> = emptyList()
    suspend fun importCatalog(token: String, group: String, bytes: ByteArray) { throw CatalogFailure(Problem.ACCESS) }
    fun trustedTime(): Instant? = session.now()
    fun updateNotifications() = Unit
    fun markEventsShown(snapshot: Snapshot) = Unit
    suspend fun mapPreview(pin: MapPin): ImageBitmap? = mapPreviewAtZoom(pin, mapZoom)
    suspend fun mapPreviewAtZoom(pin: MapPin, zoom: Int): ImageBitmap? = null
    fun demoAction(action: DemoAction) = Unit
    fun demoEnrollment() = Unit
    fun sampleInvite(admin: Boolean): ByteArray = byteArrayOf()
}

internal enum class DemoAction { ADVANCE, OFFLINE, RACE, INTERRUPT, RESET }
