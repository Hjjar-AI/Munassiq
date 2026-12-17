package org.munassiq.app.telegram

import java.net.URI
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

// Damascus has observed UTC+03 year-round since 2022. Old Android tzdata can still apply the former offset.
internal val catalogZone: ZoneOffset = ZoneOffset.ofHours(3)
internal const val ownerId = "owner"

internal enum class ListingKind { EVENT, SERVICE }
internal enum class Problem {
    INPUT, TURN, CONFLICT, UNCERTAIN, CONNECTION, INVALID, ACCESS, EMPTY, RATE_LIMIT, STORAGE, STORAGE_WRITE
}
internal class CatalogFailure(val problem: Problem, cause: Throwable? = null) : Exception(cause)
internal fun requireCatalog(condition: Boolean, problem: Problem) {
    if (!condition) throw CatalogFailure(problem)
}

internal data class Listing(
    val id: String = UUID.randomUUID().toString(),
    val kind: ListingKind,
    val title: String = "",
    val description: String = "",
    val location: String = "",
    val start: Instant? = null,
    val end: Instant? = null,
    val contact: String = "",
    val mapPin: MapPin? = null
) {
    fun validate() {
        requireCatalog(id.isNotBlank() && id.length <= 64 && title.isNotBlank() && title.length <= 160 &&
            description.length <= 4000 && location.length <= 300 && contact.length <= 500, Problem.INPUT)
        requireCatalog(kind != ListingKind.EVENT || start != null, Problem.INPUT)
        requireCatalog(end == null || start != null && end.isAfter(start), Problem.INPUT)
        if (contact.isNotBlank()) {
            val url = runCatching { URI(contact) }.getOrNull()
            requireCatalog(
                (url?.scheme == "https" && url.host != null && url.userInfo == null) ||
                    contact.matches(Regex("tel:[+0-9][0-9 -]{2,30}")) ||
                    contact.matches(Regex("mailto:[^@?\\s]+@[^@?\\s]+")),
                Problem.INPUT
            )
        }
    }
}

internal data class Editor(val id: String, val name: String)
internal data class Slot(val editor: String, val start: Int, val end: Int)
internal data class Turn(val editor: String, val from: Instant, val until: Instant)

internal data class Rota(
    val weekly: Map<DayOfWeek, List<Slot>>,
    val overrides: Map<LocalDate, List<Slot>> = emptyMap()
) {
    private fun slots(date: LocalDate) = overrides[date] ?: weekly[date.dayOfWeek].orEmpty()

    private fun turns(date: LocalDate): List<Turn> = slots(date).sortedBy { it.start }.mapNotNull { slot ->
        val start = date.atStartOfDay().plusHours(slot.start.toLong()).atZone(catalogZone).toInstant()
        val end = date.atStartOfDay().plusHours(slot.end.toLong()).atZone(catalogZone).toInstant()
        if (start < end) Turn(slot.editor, start, end) else null
    }

    fun active(now: Instant): Turn? = turns(now.atZone(catalogZone).toLocalDate())
        .firstOrNull { now >= it.from && now < it.until }

    fun next(now: Instant): Turn? {
        val today = now.atZone(catalogZone).toLocalDate()
        // Once the last override expires, a recurring owner turn exists within seven days.
        val horizon = maxOf(8L, overrides.size * 7L + 8)
        return (0L..horizon).asSequence().flatMap { turns(today.plusDays(it)).asSequence() }
            .firstOrNull { it.from > now }
    }

    fun validate(editors: List<Editor>) {
        val allowed = editors.map { it.id }.toSet() + ownerId
        requireCatalog(overrides.size <= 366 && weekly.values.flatten().any { it.editor == ownerId }, Problem.INPUT)
        for (day in weekly.values + overrides.values) {
            requireCatalog(day.all { it.editor in allowed && it.start in 0..23 && it.end in 1..24 && it.start < it.end },
                Problem.INPUT)
            requireCatalog(day.sortedBy { it.start }.zipWithNext().all { (first, second) -> first.end <= second.start },
                Problem.INPUT)
        }
    }
}

internal data class Snapshot(
    val project: String,
    val id: String = UUID.randomUUID().toString(),
    val parent: String? = null,
    val sequence: Long = 1,
    val published: Instant,
    val listings: List<Listing> = emptyList(),
    val editors: List<Editor> = emptyList(),
    val rota: Rota,
    val ownerRecoveryHash: String? = null
) {
    fun validate() {
        requireCatalog(project.length in 1..64 && id.length in 1..64 && sequence > 0 &&
            (parent == null) == (sequence == 1L), Problem.INVALID)
        requireCatalog(ownerRecoveryHash == null || ownerRecoveryHash.matches(Regex("[0-9a-f]{64}")), Problem.INVALID)
        requireCatalog(listings.size <= 2000 && listings.distinctBy { it.id }.size == listings.size, Problem.INVALID)
        listings.forEach(Listing::validate)
        requireCatalog(editors.size <= 60 && editors.distinctBy { it.id }.size == editors.size &&
            editors.all { it.id.isNotBlank() && it.id.length <= 64 && it.id != ownerId && it.name.isNotBlank() && it.name.length <= 100 },
            Problem.INPUT)
        rota.validate(editors)
    }
}

internal data class Connection(
    val project: String,
    val token: String,
    val group: Long,
    val key: String,
    val actor: String? = null
)
internal data class Document(val id: String, val file: String)
internal data class Pointer(val message: Long, val current: Document, val previous: Document?)
internal data class Published(val pointer: Pointer, val snapshot: Snapshot)
internal data class Draft(val base: String, val changes: Map<String, Listing?>)
internal data class Attempt(val base: String?, val snapshot: Snapshot, val actor: String?)
internal data class OwnerRecovery(val secret: String, val saved: Boolean = false)
internal data class Workspace(
    val connection: Connection? = null,
    val published: Snapshot? = null,
    val refreshed: Instant? = null,
    val drafts: Map<String, Draft> = emptyMap(),
    val attempt: Attempt? = null,
    val publishedFile: String? = null,
    val ownerRecovery: OwnerRecovery? = null
)

internal interface CatalogTransport {
    suspend fun pointer(connection: Connection): Pointer?
    suspend fun download(connection: Connection, document: Document): Snapshot
    suspend fun upload(connection: Connection, snapshot: Snapshot): Document
    suspend fun commit(connection: Connection, base: Pointer?, document: Document)
}

internal interface WorkspaceStore {
    fun read(): Workspace
    fun write(value: Workspace)
    fun reset()
}

internal fun ownerRota() = Rota(DayOfWeek.values().associateWith { listOf(Slot(ownerId, 0, 24)) })
