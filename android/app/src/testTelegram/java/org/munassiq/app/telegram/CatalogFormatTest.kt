package org.munassiq.app.telegram

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

class CatalogFormatTest {
    private val base = Snapshot("project", published = Instant.EPOCH, rota = ownerRota())
    private val service = Listing("one", ListingKind.SERVICE, title = "Clinic")

    @Test
    fun allSnapshotSchemasRoundTripAndAnOlderSlotConvertsToMinutes() {
        val variants = listOf(
            base,
            base.copy(listings = listOf(service.copy(mapPin = MapPin(33.5, 36.3)))),
            base.copy(ownerRecoveryHash = "a".repeat(64)),
            base.copy(
                categories = listOf(Category("psych", "Psychiatry")),
                listings = listOf(service.copy(categoryIds = setOf("psych"), contacts = listOf("tel:+963123456"),
                    price = "10.5", currency = "USD", hours = ServiceHours("Asia/Damascus",
                        mapOf(DayOfWeek.MONDAY to listOf(HoursWindow(540, 1020)))))),
                rota = Rota(mapOf(DayOfWeek.MONDAY to listOf(Slot(ownerId, 0, 570))))
            )
        )
        variants.forEachIndexed { index, value ->
            val schema = index + 1
            assertEquals(schema, value.encode().getInt("schema"))
            assertEquals(value.copy(schemaFloor = schema), snapshot(JSONObject(value.encode().toString())))
        }
        val legacy = variants.first().encode()
            .getJSONObject("rota").getJSONObject("weekly").getJSONArray("MONDAY").getJSONObject(0)
        assertEquals(24, legacy.getInt("end"))
        assertEquals(minutesPerDay, snapshot(base.encode()).rota.weekly.getValue(DayOfWeek.MONDAY).single().end)
        val future = base.encode().put("schema", catalogSchema + 1)
        assertEquals(Problem.OUTDATED, assertThrows(CatalogFailure::class.java) { snapshot(future) }.problem)
    }

    @Test
    fun legacySaveMarkerRequiresVerificationAndNewWorkspacePreservesDraftAndAttempt() {
        val candidate = base.copy(listings = listOf(service), ownerRecoveryHash = "a".repeat(64), schemaFloor = 3)
        val pointer = Pointer(17, Document(candidate.id, "file"), null)
        val state = Workspace(published = candidate, drafts = mapOf(ownerId to Draft(candidate.id, mapOf(service.id to service), mapOf(service.id to null))),
            attempt = Attempt(null, candidate, ownerId), ownerRecovery = OwnerRecovery("fixture", true), verifiedPointer = pointer,
            bookmarks = setOf(service.id), inviteExported = true)
        assertEquals(state, workspace(JSONObject(state.encode().toString())))
        val legacy = state.encode().put("owner_recovery", json("secret" to "fixture", "saved" to true))
        assertFalse(requireNotNull(workspace(legacy).ownerRecovery).verified)
    }

    @Test
    fun savedEventUpdatesPersistLocallyAndAnOlderWorkspaceNeedsNoMigration() {
        val update = SavedEventUpdate("workshop", base.id, "Workshop", base.published, base.published.plusSeconds(3600),
            oldEnd = null, newStart = null, newEnd = null)
        val state = Workspace(published = base, bookmarks = setOf(update.listingId),
            savedEventUpdates = mapOf(update.listingId to update))

        assertEquals(state, workspace(JSONObject(state.encode().toString())))
        val legacy = state.encode().apply { remove("saved_event_updates") }
        assertTrue(workspace(legacy).savedEventUpdates.isEmpty())
        assertFalse(base.encode().has("saved_event_updates"))
    }

    @Test
    fun rotaRecoveryPreservesHalfHoursOverridesAndEmptyDays() {
        val editor = Editor("second-admin", "مدير المناوبة")
        val firstDay = LocalDate.of(2026, 12, 21)
        val dayShift = (0 until minutesPerDay step 30).map { start ->
            Slot(if (start < 570) ownerId else editor.id, start, start + 30)
        }
        val overrides = (0L until 365L).associate { firstDay.plusDays(it) to dayShift }
        val rota = Rota(mapOf(DayOfWeek.MONDAY to dayShift), overrides + (firstDay.plusDays(365) to emptyList()))
        val draft = RotaDraft(base.project, base.id, listOf(editor), rota, dirty = true)

        assertEquals(draft, restoreRotaDraft(encodeRotaDraft(draft)))
    }

    @Test
    fun missingAndUnreadableRotaStateCanFallBackToThePublishedSchedule() {
        val draft = RotaDraft(base.project, base.id, emptyList(), base.rota)
        val bytes = encodeRotaDraft(draft)

        assertNull(restoreRotaDraft(null))
        assertNull(restoreRotaDraft(byteArrayOf(1, 2, 3)))
        assertNull(restoreRotaDraft(bytes.copyOf(bytes.size / 2)))
    }

    @Test
    fun portableFilesOmitRecoveryInformationAndSpreadsheetCellsStayText() {
        val item = service.copy(title = "=1+2", description = "Two lines\nwith \"quotes\"")
        val shared = base.copy(listings = listOf(item), ownerRecoveryHash = "b".repeat(64))
        val export = shared.portableJson()
        assertFalse(export.contains("owner_recovery"))
        assertEquals(listOf(item), portableCatalog(export.encodeToByteArray()).listings)
        val csv = shared.listingsCsv()
        assertTrue(csv.contains("\"'=1+2\""))
        assertTrue(csv.contains("\"Two lines\nwith \"\"quotes\"\"\""))
    }

    @Test
    fun normalizesArabicAndArchivesAtTheChosenDamascusBoundary() {
        assertEquals(catalogSearchKey("عِيَادَةُ أَحْمَد ۱۲"), catalogSearchKey("عياده احمد 12"))
        assertEquals(catalogSearchKey("مُـوسَى"), catalogSearchKey("موسي"))
        val finish = Instant.parse("2026-01-05T20:45:00Z")
        val event = Listing(kind = ListingKind.EVENT, title = "Session", start = finish.minusSeconds(3600), end = finish)
        assertEquals(finish, archiveAt(event, -1))
        assertEquals(Instant.parse("2026-01-05T21:00:00Z"), archiveAt(event, 0))
        assertEquals(Instant.parse("2026-01-12T21:00:00Z"), archiveAt(event, 7))
    }

    @Test
    fun mapLinksAndDecimalPairsRoundTrip() {
        val pin = MapPin(33.51, 36.27)
        assertEquals(pin, MapPin.fromText(pin.link))
        assertEquals(pin, MapPin.fromText("33.51, 36.27"))
        assertEquals(pin, MapPin.fromText("geo:33.51,36.27"))
        assertEquals(pin.latitude, MapViewport.around(pin).pin(0.5, 0.5).latitude, 0.00003)
    }

    @Test
    fun listingAndDocumentLimitsRejectTheFirstExcessValue() {
        val listings = (1..2000).map { service.copy(id = it.toString()) }
        base.copy(listings = listings).validate()
        assertEquals(Problem.INVALID, assertThrows(CatalogFailure::class.java) {
            base.copy(listings = listings + service.copy(id = "overflow")).validate()
        }.problem)
        assertEquals(8, ByteArray(8).inputStream().readBounded(8).size)
        assertEquals(Problem.INVALID, assertThrows(CatalogFailure::class.java) {
            ByteArray(9).inputStream().readBounded(8)
        }.problem)
    }
}
