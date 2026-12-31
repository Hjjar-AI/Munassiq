package org.munassiq.app.telegram

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime

class CatalogSessionTest {
    @Test
    fun overrideAndMidnightHandoff() {
        val schedule = Rota(mapOf(DayOfWeek.MONDAY to listOf(hourSlot(ownerId, 0, 24)),
            DayOfWeek.TUESDAY to listOf(hourSlot("editor", 0, 24))),
            mapOf(LocalDate.parse("2026-01-05") to listOf(hourSlot(ownerId, 23, 24))))
        schedule.validate(listOf(Editor("editor", "Editor")))
        val midnight = ZonedDateTime.of(2026, 1, 6, 0, 0, 0, 0, catalogZone).toInstant()
        assertNull(schedule.active(midnight.minusSeconds(3601)))
        assertEquals(ownerId, schedule.active(midnight.minusSeconds(1))?.editor)
        assertEquals("editor", schedule.active(midnight)?.editor)
    }

    @Test
    fun overlappingSlotsAreRejected() {
        val overlap = Rota(mapOf(DayOfWeek.MONDAY to listOf(hourSlot(ownerId, 0, 24), hourSlot("editor", 8, 9))))
        assertThrows(CatalogFailure::class.java) { overlap.validate(listOf(Editor("editor", "Editor"))) }
    }

    @Test
    fun dayOffOverrideSkipsTheRecurringTurnAndFindsTheNextWeek() {
        val monday = LocalDate.parse("2026-01-05")
        val schedule = Rota(mapOf(DayOfWeek.MONDAY to listOf(hourSlot(ownerId, 8, 12)),
            DayOfWeek.TUESDAY to listOf(hourSlot("editor", 8, 12))), mapOf(monday to emptyList()))
        schedule.validate(listOf(Editor("editor", "Editor")))
        val duringUsualTurn = monday.atTime(9, 0).atZone(catalogZone).toInstant()
        assertNull(schedule.active(duringUsualTurn))
        assertEquals("editor", schedule.next(duringUsualTurn)?.editor)
        val nextOwnerTurn = monday.plusWeeks(1).atTime(8, 0).atZone(catalogZone).toInstant()
        assertEquals(nextOwnerTurn, schedule.next(duringUsualTurn, ownerId)?.from)
    }

    @Test
    fun expiresBetweenUploadAndCommit() = runBlocking {
        val fixture = Fixture()
        fixture.session.edit("item", fixture.listing)
        fixture.transport.afterUpload = { fixture.time = fixture.turnEnd }
        fixture.reject(Problem.TURN) { fixture.session.publishDraft() }
        assertEquals(1L, fixture.remote.sequence)
        assertEquals(fixture.listing, fixture.session.state.drafts[ownerId]?.changes?.get("item"))
    }

    @Test
    fun staleDraftSurvivesAndRequiresReview() = runBlocking {
        val fixture = Fixture()
        fixture.session.edit("item", fixture.listing)
        fixture.transport.compete()
        fixture.reject(Problem.CONFLICT) { fixture.session.publishDraft() }
        assertEquals(fixture.listing, fixture.session.state.drafts[ownerId]?.changes?.get("item"))
        fixture.session.reviewDraft(reapply = true)
        fixture.session.publishDraft()
        assertEquals(listOf(fixture.listing), fixture.remote.listings)
    }

    @Test
    fun savingAnOpenEditAfterRefreshKeepsItsOriginalBase() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        session.edit(fixture.listing.id, fixture.listing)
        session.publishDraft()
        val opened = fixture.remote
        val local = fixture.listing.copy(title = "Local title")
        val shared = fixture.listing.copy(description = "Published description")

        fixture.transport.compete(listOf(shared))
        session.refresh()
        session.edit(local.id, local, expectedBase = opened.id)

        assertEquals(Draft(opened.id, mapOf(local.id to local)), session.state.drafts[ownerId])
        fixture.reject(Problem.CONFLICT) { session.publishDraft() }
        assertEquals(listOf(shared), fixture.remote.listings)
    }

    @Test
    fun savingAnOpenEditCannotSilentlyRecreateARemovedListing() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        session.edit(fixture.listing.id, fixture.listing)
        session.publishDraft()
        val opened = fixture.remote
        val local = fixture.listing.copy(title = "Edited after removal")

        fixture.transport.compete(emptyList())
        session.refresh()
        session.edit(local.id, local, expectedBase = opened.id)

        fixture.reject(Problem.CONFLICT) { session.publishDraft() }
        assertTrue(fixture.remote.listings.isEmpty())
        val restarted = CatalogSession(fixture.store, fixture.transport) { fixture.time }
        assertEquals(Draft(opened.id, mapOf(local.id to local)), restarted.state.drafts[ownerId])
    }

    @Test
    fun removingUnavailableDraftCategoriesKeepsTheEditAndItsOriginalBase() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val removed = Category("removed", "Removed")
        val kept = Category("kept", "Kept")
        session.publishCategories(fixture.remote.id, listOf(removed, kept))
        val base = fixture.remote.id
        val local = fixture.listing.copy(title = "Edited listing", categoryIds = setOf(removed.id, kept.id))
        session.publishCategories(base, listOf(kept))
        session.edit(local.id, local, expectedBase = base)

        fixture.reject(Problem.CONFLICT) { session.removeMissingDraftCategories(base) }
        val current = fixture.remote.id
        session.removeMissingDraftCategories(current)
        val cleaned = local.copy(categoryIds = setOf(kept.id))
        assertEquals(Draft(base, mapOf(local.id to cleaned)), session.state.drafts[ownerId])
        fixture.reject(Problem.CONFLICT) { session.publishDraft() }
        session.reviewDraft(reapply = true, expected = current, choices = mapOf(local.id to true))
        session.publishDraft()
        assertEquals(listOf(cleaned), fixture.remote.listings)
    }

    @Test
    fun importAddsSelectedListingsToTheDraftWithoutPublishingOrDroppingExistingEdits() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val project = fixture.remote.project
        val imported = fixture.listing.copy(id = "imported", title = "Imported service")
        session.edit(fixture.listing.id, fixture.listing)
        val before = session.state.drafts.getValue(ownerId)
        fixture.reject(Problem.CONFLICT) { session.addImportedListings("another-catalog", listOf(imported)) }
        assertEquals(before, session.state.drafts[ownerId])
        session.addImportedListings(project, listOf(imported))

        assertTrue(fixture.remote.listings.isEmpty())
        assertEquals(before.copy(changes = before.changes + (imported.id to imported), originals = before.originals + (imported.id to null)),
            session.state.drafts[ownerId])
        session.publishDraft()
        assertEquals(setOf(fixture.listing, imported), fixture.remote.listings.toSet())
    }

    @Test
    fun reapplyRequiresTheSharedVersionThatWasReviewed() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val base = fixture.remote.id
        session.edit(fixture.listing.id, fixture.listing)
        fixture.transport.compete()

        fixture.reject(Problem.CONFLICT) { session.reviewDraft(reapply = true, expected = base) }
        assertEquals(base, session.state.drafts[ownerId]?.base)
        assertEquals(fixture.remote.id, session.state.published?.id)
        session.reviewDraft(reapply = true, expected = fixture.remote.id)
        assertEquals(fixture.remote.id, session.state.drafts[ownerId]?.base)
    }

    @Test
    fun staleDraftAppliesOnlyTheListingVersionsChosenByTheEditor() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val first = fixture.listing
        val second = first.copy(id = "second")
        setOf(first, second).forEach { session.edit(it.id, it) }
        session.publishDraft()

        val localFirst = first.copy(title = "My first")
        val remoteSecond = second.copy(title = "Published second")
        session.edit(first.id, localFirst)
        session.edit(second.id, null)
        val newListing = first.copy(id = "new")
        session.edit(newListing.id, newListing)
        fixture.transport.compete(listOf(first.copy(title = "Published first"), remoteSecond))
        session.refresh()
        val expected = fixture.remote.id
        assertEquals(setOf(first.id, second.id), session.state.drafts.getValue(ownerId).conflicts(fixture.remote))
        fixture.reject(Problem.CONFLICT) {
            session.reviewDraft(reapply = true, expected = expected, choices = mapOf(first.id to true))
        }
        session.reviewDraft(reapply = true, expected = expected, choices = mapOf(first.id to true, second.id to false))
        session.publishDraft()
        assertEquals(setOf(localFirst, remoteSecond, newListing), fixture.remote.listings.toSet())
    }

    @Test
    fun replacingCatalogKeepsTheOriginalUntilTheInviteAndRoleAreVerified() = runBlocking {
        val fixture = Fixture()
        val original = fixture.store.value
        fixture.store.value = original.copy(connection = original.connection?.copy(actor = null), bookmarks = setOf("old"))
        val session = CatalogSession(fixture.store, fixture.transport) { fixture.time }
        val starting = session.state
        val invite = Connection("replacement", "", -2, "", "editor")
        fixture.reject(Problem.INVALID) { session.switchCatalog(invite) }
        assertEquals(starting, session.state)

        fixture.remote = Snapshot(invite.project, published = fixture.time, rota = ownerRota())
        fixture.reject(Problem.ACCESS) { session.switchCatalog(invite) }
        assertEquals(starting, session.state)
        assertEquals(starting, fixture.store.value)

        session.switchCatalog(invite.copy(actor = null))
        assertEquals(invite.project, session.state.connection?.project)
        assertEquals(fixture.remote, session.state.published)
        assertTrue(session.state.bookmarks.isEmpty())
    }

    @Test
    fun verifiesInterruptedCommitAfterRestartAndRestores() = runBlocking {
        val fixture = Fixture()
        fixture.session.edit("item", fixture.listing)
        fixture.transport.interrupt = true
        fixture.reject(Problem.UNCERTAIN) { fixture.session.publishDraft() }
        val resumed = CatalogSession(fixture.store, fixture.transport) { fixture.time }
        assertNotNull(resumed.state.attempt)
        resumed.refresh()
        assertNull(resumed.state.attempt)
        assertTrue(resumed.state.drafts.isEmpty())
        assertEquals(listOf(fixture.listing), resumed.state.published?.listings)
        resumed.restore()
        assertTrue(fixture.remote.listings.isEmpty())
        assertEquals(3L, fixture.remote.sequence)
    }

    @Test
    fun unchangedPointerReusesTheVerifiedSnapshot() = runBlocking {
        val fixture = Fixture()
        fixture.session.refresh()
        assertEquals(1, fixture.transport.downloads)
        assertEquals(2, fixture.transport.pointerReads)
        val resumed = CatalogSession(fixture.store, fixture.transport) { fixture.time }
        resumed.refresh()
        assertEquals(1, fixture.transport.downloads)
        assertEquals(3, fixture.transport.pointerReads)
        fixture.transport.compete()
        resumed.refresh()
        resumed.refresh()
        assertEquals(2, fixture.transport.downloads)
        assertEquals("other", resumed.state.published?.id)
    }

    @Test
    fun changedFileWithSameSnapshotIdMustBeDownloaded() = runBlocking {
        val fixture = Fixture()
        fixture.session.refresh()
        fixture.transport.replacementFile = "broken"
        fixture.reject(Problem.INVALID) { fixture.session.refresh() }
        assertEquals(2, fixture.transport.downloads)
        assertEquals("initial", fixture.session.state.publishedFile)
    }

    @Test
    fun onlyAValidOwnerBackupRestoresOwnerAccess() = runBlocking {
        val fixture = Fixture()
        val (owner, recovery) = fixture.session.ownerBackup { "generated-recovery-secret" }
        assertEquals(2L, fixture.remote.sequence)
        assertFalse(fixture.session.state.ownerRecovery!!.verified)
        fixture.reject(Problem.FILE) { fixture.session.verifyOwnerBackup(owner.copy(group = -999), recovery) }
        fixture.reject(Problem.FILE) { fixture.session.verifyOwnerBackup(owner, "wrong secret") }
        assertFalse(fixture.session.state.ownerRecovery!!.verified)
        fixture.session.verifyOwnerBackup(owner, recovery)
        assertTrue(fixture.session.state.ownerRecovery!!.verified)
        val reexported = fixture.session.ownerBackup { error("Do not replace an existing recovery secret") }
        assertEquals(recovery, reexported.second)
        assertEquals(2L, fixture.remote.sequence)

        val restored = CatalogSession(Memory(Workspace()), fixture.transport) { fixture.time }
        fixture.reject(Problem.ACCESS) { restored.join(owner) }
        fixture.reject(Problem.ACCESS) { restored.restoreOwner(owner, "wrong secret") }
        assertNull(restored.state.connection)
        restored.restoreOwner(owner, recovery)
        assertEquals(owner, restored.state.connection)
        assertTrue(restored.state.ownerRecovery!!.verified)
        restored.restore()
        assertEquals(fixture.session.state.published?.ownerRecoveryHash, fixture.remote.ownerRecoveryHash)
    }

    @Test
    fun localDraftOutsideTurnDoesNotContactTelegram() = runBlocking {
        val fixture = Fixture()
        fixture.time = fixture.turnEnd
        fixture.session.edit("item", fixture.listing)
        assertEquals(0, fixture.transport.downloads)
        assertEquals(fixture.listing, fixture.session.state.drafts[ownerId]?.changes?.get("item"))
        fixture.reject(Problem.TURN) { fixture.session.publishDraft() }
        fixture.session.reviewDraft(reapply = false)
        assertTrue(fixture.session.state.drafts.isEmpty())
    }

    @Test
    fun revertingAnEditKeepsTheOtherPendingChangesAndClearsTheLastRevert() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val second = fixture.listing.copy(id = "second", title = "A second service")
        session.edit(fixture.listing.id, fixture.listing)
        session.edit(second.id, second)
        session.publishDraft()

        session.edit(fixture.listing.id, fixture.listing.copy(title = "Temporary rename"))
        session.edit(second.id, null)
        session.edit(fixture.listing.id, fixture.listing)
        assertEquals(mapOf<String, Listing?>(second.id to null), session.state.drafts[ownerId]?.changes)
        session.edit(second.id, second)
        assertTrue(session.state.drafts.isEmpty())
        assertEquals(listOf(fixture.listing, second), fixture.remote.listings)
    }

    @Test
    fun discardingOneAdminDraftKeepsTheOtherDraftAndItsPublishedBase() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val ownerEdit = fixture.listing
        val otherEdit = ownerEdit.copy(title = "Another admin's version")
        session.edit(ownerEdit.id, ownerEdit)
        session.demoActor("editor")
        session.edit(otherEdit.id, otherEdit)
        assertEquals(otherEdit, session.state.drafts["editor"]?.changes?.get(otherEdit.id))
        session.reviewDraft(reapply = false)
        assertEquals(setOf(ownerId), session.state.drafts.keys)

        session.demoActor(ownerId)
        assertEquals(session.state.published?.id, session.state.drafts[ownerId]?.base)
        session.publishDraft()
        assertEquals(listOf(ownerEdit), fixture.remote.listings)
    }

    @Test
    fun restoringOlderListingsDoesNotRestoreRemovedCategories() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val kept = Category("kept", "Psychiatry")
        val removed = Category("removed", "Research")
        session.publishCategories(fixture.remote.id, listOf(kept, removed))
        val tagged = fixture.listing.copy(categoryIds = setOf(kept.id, removed.id))
        session.edit(tagged.id, tagged)
        session.publishDraft()

        session.publishCategories(fixture.remote.id, listOf(kept))
        assertEquals(setOf(kept.id), fixture.remote.listings.single().categoryIds)
        session.restore()
        assertEquals(listOf(kept), fixture.remote.categories)
        assertEquals(listOf(tagged.copy(categoryIds = setOf(kept.id))), fixture.remote.listings)
    }

    @Test
    fun verifiedUpdatesNotifyOnlyForSavedEventSchedulesAndRemovals() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val start = fixture.time.plusSeconds(7200)
        val saved = Listing("saved", ListingKind.EVENT, title = "Saved workshop", start = start, end = start.plusSeconds(3600))
        val other = saved.copy(id = "other", title = "Unsaved workshop")
        val service = fixture.listing
        for (listing in listOf(saved, other, service)) session.edit(listing.id, listing)
        session.publishDraft()
        session.bookmark(saved.id)
        session.bookmark(service.id)

        val moved = saved.copy(end = start.plusSeconds(5400))
        session.edit(saved.id, moved)
        assertTrue(session.state.savedEventUpdates.isEmpty())
        fixture.transport.compete(listOf(moved, other.copy(start = start.minusSeconds(1800))), id = "moved")
        session.refresh()
        val update = session.state.savedEventUpdates.values.single()
        assertEquals(saved.end, update.oldEnd)
        assertEquals(moved.end, update.newEnd)
        assertEquals(saved.id, update.listingId)

        fixture.transport.compete(emptyList(), id = "removed")
        session.refresh()
        session.dismissSavedEventUpdate(saved.id, update.revision)
        val removed = session.state.savedEventUpdates.values.single()
        assertTrue(removed.removed)
        assertEquals(moved.end, removed.oldEnd)

        val reopened = CatalogSession(fixture.store, fixture.transport) { fixture.time }
        reopened.refresh()
        assertEquals(removed, reopened.state.savedEventUpdates[saved.id])
        reopened.dismissSavedEventUpdate(saved.id, removed.revision)
        reopened.refresh()
        assertTrue(reopened.state.savedEventUpdates.isEmpty())
    }

    @Test
    fun restoringAnEventClearsItsRemovalAndTitleEditsDoNotCreateScheduleUpdates() = runBlocking {
        val fixture = Fixture()
        val session = fixture.session
        val event = Listing("saved", ListingKind.EVENT, title = "Workshop", start = fixture.time.plusSeconds(7200))
        session.edit(event.id, event)
        session.publishDraft()
        session.bookmark(event.id)
        fixture.transport.compete(emptyList(), id = "removed")
        session.refresh()
        assertTrue(session.state.savedEventUpdates.getValue(event.id).removed)
        fixture.transport.compete(listOf(event.copy(title = "Renamed workshop")), id = "restored")
        session.refresh()
        assertTrue(session.state.savedEventUpdates.isEmpty())
    }

    private class Fixture {
        var time = ZonedDateTime.of(2026, 1, 5, 8, 0, 0, 0, catalogZone).toInstant()
        val turnEnd = time.plusSeconds(3600)
        val listing = Listing("item", ListingKind.SERVICE, title = "A service")
        private val connection = Connection("test", "", -1, "", ownerId)
        var remote = Snapshot("test", id = "initial", published = time,
            rota = Rota(mapOf(DayOfWeek.MONDAY to listOf(hourSlot(ownerId, 0, 9), hourSlot("editor", 9, 24)))),
            editors = listOf(Editor("editor", "Editor")))
        val store = Memory(Workspace(connection, remote))
        val transport = Remote()
        val session = CatalogSession(store, transport) { time }

        suspend fun reject(problem: Problem, action: suspend () -> Unit) {
            try {
                action()
                fail("Expected $problem")
            } catch (error: CatalogFailure) {
                assertEquals(problem, error.problem)
            }
        }

        inner class Remote : CatalogTransport {
            private var previous: Snapshot? = null
            private lateinit var candidate: Snapshot
            var afterUpload: () -> Unit = {}
            var interrupt = false
            var downloads = 0
            var pointerReads = 0
            var replacementFile: String? = null
            fun compete(listings: List<Listing> = remote.listings, id: String = "other") {
                previous = remote
                remote = remote.copy(id = id, parent = remote.id, sequence = remote.sequence + 1, listings = listings)
            }
            override suspend fun pointer(connection: Connection): Pointer {
                pointerReads++
                return Pointer(1, Document(remote.id, replacementFile ?: remote.id), previous?.let { Document(it.id, it.id) })
            }
            override suspend fun download(connection: Connection, document: Document): Snapshot {
                downloads++
                requireCatalog(document.file == document.id, Problem.INVALID)
                return listOfNotNull(remote, previous).single { it.id == document.id }
            }
            override suspend fun upload(connection: Connection, snapshot: Snapshot): Document {
                candidate = snapshot
                afterUpload()
                return Document(snapshot.id, snapshot.id)
            }
            override suspend fun commit(connection: Connection, base: Pointer?, document: Document) {
                previous = remote
                remote = candidate
                if (interrupt) {
                    interrupt = false
                    throw CatalogFailure(Problem.UNCERTAIN)
                }
            }
        }
    }

    private class Memory(var value: Workspace) : WorkspaceStore {
        override fun read() = value
        override fun write(value: Workspace) { this.value = value }
        override fun reset() { value = Workspace() }
    }
}
