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
        val schedule = Rota(mapOf(DayOfWeek.MONDAY to listOf(Slot(ownerId, 0, 24)),
            DayOfWeek.TUESDAY to listOf(Slot("editor", 0, 24))),
            mapOf(LocalDate.parse("2026-01-05") to listOf(Slot(ownerId, 23, 24))))
        schedule.validate(listOf(Editor("editor", "Editor")))
        val midnight = ZonedDateTime.of(2026, 1, 6, 0, 0, 0, 0, catalogZone).toInstant()
        assertNull(schedule.active(midnight.minusSeconds(3601)))
        assertEquals(ownerId, schedule.active(midnight.minusSeconds(1))?.editor)
        assertEquals("editor", schedule.active(midnight)?.editor)
    }

    @Test
    fun overlappingSlotsAreRejected() {
        val overlap = Rota(mapOf(DayOfWeek.MONDAY to listOf(Slot(ownerId, 0, 24), Slot("editor", 8, 9))))
        assertThrows(CatalogFailure::class.java) { overlap.validate(listOf(Editor("editor", "Editor"))) }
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

    private class Fixture {
        var time = ZonedDateTime.of(2026, 1, 5, 8, 0, 0, 0, catalogZone).toInstant()
        val turnEnd = time.plusSeconds(3600)
        val listing = Listing("item", ListingKind.SERVICE, title = "A service")
        private val connection = Connection("test", "", -1, "", ownerId)
        var remote = Snapshot("test", id = "initial", published = time,
            rota = Rota(mapOf(DayOfWeek.MONDAY to listOf(Slot(ownerId, 0, 9), Slot("editor", 9, 24)))),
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
            fun compete() {
                previous = remote
                remote = remote.copy(id = "other", parent = remote.id, sequence = 2)
            }
            override suspend fun pointer(connection: Connection) =
                Pointer(1, Document(remote.id, remote.id), previous?.let { Document(it.id, it.id) })
            override suspend fun download(connection: Connection, document: Document) =
                listOfNotNull(remote, previous).single { it.id == document.id }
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
