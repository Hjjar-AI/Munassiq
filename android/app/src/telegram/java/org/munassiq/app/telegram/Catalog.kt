package org.munassiq.app.telegram

import java.net.URI
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.UUID

// Damascus has observed UTC+03 year-round since 2022. Old Android tzdata can still apply the former offset.
internal val catalogZone: ZoneOffset = ZoneOffset.ofHours(3)
internal const val ownerId = "owner"
internal const val catalogSchema = 4
internal const val minutesPerDay = 24 * 60

internal enum class ListingKind { EVENT, SERVICE }
internal enum class Problem {
    INPUT, TURN, CONFLICT, UNCERTAIN, CONNECTION, INVALID, ACCESS, EMPTY, RATE_LIMIT, STORAGE, STORAGE_WRITE,
    OUTDATED, FILE, PASSWORD, TLS, TOKEN, GROUP, MIGRATED, SUPERGROUP, PUBLIC_GROUP, PIN_PERMISSION, FOREIGN_PIN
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
    val mapPin: MapPin? = null,
    val categoryIds: Set<String> = emptySet(),
    val contacts: List<String> = emptyList(),
    val serviceType: ServiceType? = null,
    val serviceTypeNote: String = "",
    val hours: ServiceHours? = null,
    val price: String = "",
    val currency: String = "",
    val speaker: String = "",
    val topic: String = "",
    val online: String = "",
    val registration: String = "",
    val pdf: String = ""
) {
    val contactLinks get() = (listOf(contact) + contacts).filter(String::isNotBlank).distinct()

    val hasExtendedFields get() = categoryIds.isNotEmpty() || contacts.isNotEmpty() || serviceType != null ||
        serviceTypeNote.isNotEmpty() || hours != null || price.isNotEmpty() || currency.isNotEmpty() ||
        speaker.isNotEmpty() || topic.isNotEmpty() || online.isNotEmpty() || registration.isNotEmpty() || pdf.isNotEmpty()

    fun validate() {
        requireCatalog(id.isNotBlank() && id.length <= 64 && title.isNotBlank() && title.length <= 160 &&
            description.length <= 4000 && location.length <= 300 && contact.length <= 500, Problem.INPUT)
        requireCatalog(kind != ListingKind.EVENT || start != null, Problem.INPUT)
        requireCatalog(end == null || start != null && end.isAfter(start), Problem.INPUT)
        requireCatalog(categoryIds.size <= 20 && categoryIds.all { it.length in 1..64 } &&
            contacts.size <= 8 && contactLinks.all(::validContact), Problem.INPUT)
        requireCatalog(serviceTypeNote.length <= 100 && speaker.length <= 160 && topic.length <= 160 &&
            listOf(online, registration, pdf).all { it.isEmpty() || validHttps(it) }, Problem.INPUT)
        requireCatalog(if (price.isEmpty()) currency.isEmpty() else
            price.matches(Regex("[0-9]{1,9}(\\.[0-9]{1,2})?")) && currency.matches(Regex("[A-Z]{3}")) &&
                runCatching { java.util.Currency.getInstance(currency) }.isSuccess, Problem.INPUT)
        hours?.validate()
    }
}

internal fun validHttps(value: String): Boolean {
    if (value.length > 500) return false
    val uri = runCatching { URI(value) }.getOrNull()
    return uri?.scheme == "https" && uri.host != null && uri.userInfo == null
}

internal fun validContact(value: String) = validHttps(value) ||
    value.matches(Regex("tel:[+0-9][0-9 -]{2,30}")) || value.matches(Regex("mailto:[^@?\\s]+@[^@?\\s]+"))

internal enum class ServiceType { CLINIC, CONTACT, AT_PLACE, OTHER }
internal data class Category(val id: String, val name: String)
internal data class HoursWindow(val start: Int, val end: Int)
internal data class ServiceHours(val zone: String, val weekly: Map<DayOfWeek, List<HoursWindow>>) {
    fun timeZone(): ZoneId = if (zone == "Asia/Damascus") catalogZone else ZoneId.of(zone)

    fun validate() {
        requireCatalog(zone in ZoneId.getAvailableZoneIds(), Problem.INPUT)
        requireCatalog(weekly.isNotEmpty() && weekly.values.any { it.isNotEmpty() } && weekly.values.all { windows ->
            windows.size <= 12 && windows.all { it.start in 0 until minutesPerDay && it.end in 1..minutesPerDay && it.start < it.end } &&
                windows.sortedBy { it.start }.zipWithNext().all { (first, second) -> first.end <= second.start }
        }, Problem.INPUT)
    }

    fun isOpen(now: Instant): Boolean {
        val local = now.atZone(timeZone())
        val minute = local.hour * 60 + local.minute
        return weekly[local.dayOfWeek].orEmpty().any { minute >= it.start && minute < it.end }
    }

    fun nextOpening(now: Instant): ZonedDateTime? {
        val zone = timeZone()
        val today = now.atZone(zone).toLocalDate()
        return (0L..7L).asSequence().flatMap { offset ->
            val day = today.plusDays(offset).atStartOfDay()
            weekly[day.dayOfWeek].orEmpty().asSequence().flatMap { window ->
                val scheduled = day.plusMinutes(window.start.toLong())
                val transition = zone.rules.getTransition(scheduled)
                val start = if (transition?.isGap == true) transition.dateTimeAfter else scheduled
                if (start >= day.plusMinutes(window.end.toLong())) emptySequence()
                else zone.rules.getValidOffsets(start).asSequence().map { ZonedDateTime.ofLocal(start, zone, it) }
            }
        }.filter { it.toInstant().isAfter(now) }.minOrNull()
    }
}

internal data class Editor(val id: String, val name: String)
internal data class Slot(val editor: String, val start: Int, val end: Int)
internal fun hourSlot(editor: String, start: Int, end: Int) = Slot(editor, start * 60, end * 60)
internal data class Turn(val editor: String, val from: Instant, val until: Instant)

internal data class Rota(
    val weekly: Map<DayOfWeek, List<Slot>>,
    val overrides: Map<LocalDate, List<Slot>> = emptyMap()
) {
    fun slots(date: LocalDate) = overrides[date] ?: weekly[date.dayOfWeek].orEmpty()

    private fun turns(date: LocalDate): List<Turn> = slots(date).sortedBy { it.start }.mapNotNull { slot ->
        val start = date.atStartOfDay().plusMinutes(slot.start.toLong()).atZone(catalogZone).toInstant()
        val end = date.atStartOfDay().plusMinutes(slot.end.toLong()).atZone(catalogZone).toInstant()
        if (start < end) Turn(slot.editor, start, end) else null
    }

    fun active(now: Instant): Turn? = turns(now.atZone(catalogZone).toLocalDate())
        .firstOrNull { now >= it.from && now < it.until }

    fun next(now: Instant, actor: String? = null): Turn? {
        val today = now.atZone(catalogZone).toLocalDate()
        // Once the last override expires, a recurring owner turn exists within seven days.
        val horizon = maxOf(8L, overrides.size * 7L + 8)
        return (0L..horizon).asSequence().flatMap { turns(today.plusDays(it)).asSequence() }
            .firstOrNull { it.from > now && (actor == null || it.editor == actor) }
    }

    fun validate(editors: List<Editor>) {
        val allowed = editors.map { it.id }.toSet() + ownerId
        requireCatalog(overrides.size <= 366 && weekly.values.flatten().any { it.editor == ownerId }, Problem.INPUT)
        for (day in weekly.values + overrides.values) {
            requireCatalog(day.all { it.editor in allowed && it.start in 0 until minutesPerDay &&
                it.end in 1..minutesPerDay && it.start < it.end && it.start % 30 == 0 && it.end % 30 == 0 },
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
    val ownerRecoveryHash: String? = null,
    val categories: List<Category> = emptyList(),
    val schemaFloor: Int = 1
) {
    val schema get() = maxOf(schemaFloor, when {
        categories.isNotEmpty() || listings.any(Listing::hasExtendedFields) ||
            (rota.weekly.values + rota.overrides.values).flatten().any { it.start % 60 != 0 || it.end % 60 != 0 } -> 4
        ownerRecoveryHash != null -> 3
        listings.any { it.mapPin != null } -> 2
        else -> 1
    })

    fun validate() {
        requireCatalog(project.length in 1..64 && id.length in 1..64 && sequence > 0 &&
            (parent == null) == (sequence == 1L), Problem.INVALID)
        requireCatalog(ownerRecoveryHash == null || ownerRecoveryHash.matches(Regex("[0-9a-f]{64}")), Problem.INVALID)
        requireCatalog(listings.size <= 2000 && listings.distinctBy { it.id }.size == listings.size, Problem.INVALID)
        listings.forEach(Listing::validate)
        requireCatalog(schemaFloor in 1..catalogSchema && categories.size <= 100 &&
            categories.distinctBy(Category::id).size == categories.size &&
            categories.all { it.id.length in 1..64 && it.name.isNotBlank() && it.name.length <= 100 }, Problem.INPUT)
        val categoryIds = categories.map(Category::id).toSet()
        requireCatalog(listings.all { categoryIds.containsAll(it.categoryIds) }, Problem.INPUT)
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
    val actor: String? = null,
    val replacementProof: String? = null
)
internal data class Document(val id: String, val file: String)
internal data class Pointer(val message: Long, val current: Document, val previous: Document?)
internal data class Published(val pointer: Pointer, val snapshot: Snapshot)
internal data class Draft(val base: String, val changes: Map<String, Listing?>, val originals: Map<String, Listing?> = emptyMap()) {
    /** A missing key is an unknown original. A present null means the listing was new. */
    fun conflicts(snapshot: Snapshot): Set<String> {
        if (base == snapshot.id) return emptySet()
        val published = snapshot.listings.associateBy(Listing::id)
        return changes.filter { (id, proposed) ->
            published[id] != proposed && (id !in originals || published[id] != originals[id])
        }.keys
    }
}
internal data class Attempt(
    val base: String?, val snapshot: Snapshot, val actor: String?, val repair: PinRepair? = null,
    val commitStarted: Boolean = true
)
internal data class PinRepair(val expected: Pointer?, val previous: Document)
internal data class OwnerRecovery(val secret: String, val verified: Boolean = false)
internal data class CatalogContents(
    val listings: List<Listing>, val editors: List<Editor>, val rota: Rota, val categories: List<Category>
)
internal data class CatalogMove(val destination: Connection, val candidate: Snapshot, val proposedRota: Rota)
internal data class Workspace(
    val connection: Connection? = null,
    val published: Snapshot? = null,
    val refreshed: Instant? = null,
    val drafts: Map<String, Draft> = emptyMap(),
    val attempt: Attempt? = null,
    val publishedFile: String? = null,
    val ownerRecovery: OwnerRecovery? = null,
    val verifiedPointer: Pointer? = null,
    val move: CatalogMove? = null,
    val importedRota: Rota? = null,
    val bookmarks: Set<String> = emptySet(),
    val inviteExported: Boolean = false,
    val savedEventUpdates: Map<String, SavedEventUpdate> = emptyMap(),
    val reminderSourceProject: String? = null,
    val listingChanges: Map<String, Instant> = emptyMap()
)

internal interface CatalogTransport {
    fun linkReplacement(source: Connection, destination: Connection): Connection = destination
    fun verifiesReplacement(source: Connection, destination: Connection): Boolean = false
    suspend fun pointer(connection: Connection): Pointer?
    suspend fun download(connection: Connection, document: Document): Snapshot
    suspend fun upload(connection: Connection, snapshot: Snapshot): Document
    suspend fun commit(connection: Connection, base: Pointer?, document: Document)
    suspend fun repair(connection: Connection, expected: Pointer?, previous: Document, document: Document) {
        throw CatalogFailure(Problem.ACCESS)
    }
    suspend fun repin(connection: Connection, pointer: Pointer) {
        throw CatalogFailure(Problem.ACCESS)
    }
}

internal interface WorkspaceStore {
    fun read(): Workspace
    fun write(value: Workspace)
    fun reset()
}

internal fun ownerRota() = Rota(DayOfWeek.values().associateWith { listOf(hourSlot(ownerId, 0, 24)) })
