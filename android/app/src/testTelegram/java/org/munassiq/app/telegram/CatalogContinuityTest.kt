package org.munassiq.app.telegram

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class CatalogContinuityTest {
    private val now = Instant.parse("2026-01-05T05:00:00Z")
    private val source = Connection("source", "fixture", -1, "fixture", ownerId)
    private val destination = source.copy(project = "destination", group = -2)

    @Test
    fun incompleteDestinationKeepsSourceUntilReadBackVerifiesAfterRestart() = runBlocking {
        val store = MemoryStore()
        val transport = MemoryTransport()
        val session = CatalogSession(store, transport) { now }
        session.bootstrap(source)
        val old = session.state.published!!
        val item = Listing("visit", ListingKind.SERVICE, title = "A local clinic")
        val futureRota = old.rota.copy(overrides = mapOf(now.atZone(catalogZone).toLocalDate().plusDays(1) to emptyList()))
        transport.interrupt = true
        expect(Problem.UNCERTAIN) {
            session.beginMove(destination, CatalogContents(listOf(item), emptyList(), futureRota, emptyList()))
        }
        assertEquals(source, session.state.connection)
        assertEquals(old, session.state.published)
        assertNotNull(session.state.move)
        val resumed = CatalogSession(store, transport) { now }
        resumed.releaseAttempt()
        assertEquals(destination, resumed.state.connection)
        assertNull(resumed.state.move)
        assertEquals(listOf(item), resumed.state.published?.listings)
        assertEquals(futureRota, resumed.state.importedRota)
        assertEquals(ownerId, resumed.state.published?.rota?.active(now)?.editor)
        assertNull(resumed.state.ownerRecovery)
    }

    @Test
    fun aVerifiedReplacementCarriesMatchingBookmarksAndTheirReminderSource() = runBlocking {
        val store = MemoryStore()
        val transport = MemoryTransport()
        val sourceSession = CatalogSession(store, transport) { now }
        sourceSession.bootstrap(source)
        val saved = Listing("visit", ListingKind.EVENT, title = "Clinic visit", start = now.plusSeconds(3600))
        val removed = saved.copy(id = "removed")
        sourceSession.edit(saved.id, saved)
        sourceSession.edit(removed.id, removed)
        sourceSession.publishDraft()
        sourceSession.bookmark(saved.id)
        sourceSession.bookmark(removed.id)
        val original = requireNotNull(sourceSession.state.published)

        val linked = destination.copy(replacementProof = source.project)
        val revised = saved.copy(start = now.plusSeconds(7200))
        val replacement = original.copy(project = linked.project, id = "replacement", parent = null, sequence = 1,
            listings = listOf(revised))
        transport.commit(linked, null, transport.upload(linked, replacement))
        val readerStore = MemoryStore().also { it.write(sourceSession.state.copy(connection = source.copy(actor = null))) }
        val reader = CatalogSession(readerStore, transport) { now }
        reader.switchCatalog(linked.copy(actor = null))
        assertEquals(setOf(saved.id), reader.state.bookmarks)
        assertEquals(source.project, reader.state.reminderSourceProject)
        assertEquals(revised, reader.state.published?.listings?.single())
    }

    @Test
    fun repairsDeletedIndexAndKeepsPreviousVerifiedSnapshotReachable() = runBlocking {
        val store = MemoryStore()
        val transport = MemoryTransport()
        val session = CatalogSession(store, transport) { now }
        session.bootstrap(source)
        val initial = session.state.published!!
        transport.removePin(source)
        session.repairPin(false)
        val actual = requireNotNull(session.state.published)
        assertEquals(initial.id, actual.parent)
        assertEquals(initial.sequence + 1, actual.sequence)
        val previous = session.state.verifiedPointer?.previous
        assertEquals(initial.id, previous?.id)
        assertEquals(initial, transport.download(source, requireNotNull(previous)))
        assertNull(session.state.attempt)
    }

    private suspend fun expect(problem: Problem, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected $problem")
        } catch (error: CatalogFailure) {
            assertEquals(problem, error.problem)
        }
    }

    private class MemoryStore : WorkspaceStore {
        private var value = Workspace()
        override fun read() = value
        override fun write(value: Workspace) { this.value = value }
        override fun reset() { value = Workspace() }
    }

    private class MemoryTransport : CatalogTransport {
        private val files = mutableMapOf<String, Snapshot>()
        private val pins = mutableMapOf<String, Pointer>()
        var interrupt = false
        override fun verifiesReplacement(source: Connection, destination: Connection): Boolean =
            destination.replacementProof == source.project

        override suspend fun pointer(connection: Connection) = pins[connection.project]
        override suspend fun download(connection: Connection, document: Document) = files.getValue(document.file)
        override suspend fun upload(connection: Connection, snapshot: Snapshot): Document {
            val ref = "${snapshot.id}:${files.size}"
            files[ref] = snapshot
            return Document(snapshot.id, ref)
        }
        override suspend fun commit(connection: Connection, base: Pointer?, document: Document) {
            writeIndex(connection, base, base?.current, document)
        }
        override suspend fun repair(connection: Connection, expected: Pointer?, previous: Document, document: Document) =
            writeIndex(connection, expected, previous, document)
        private fun writeIndex(connection: Connection, expected: Pointer?, previous: Document?, document: Document) {
            check(pins[connection.project] == expected)
            pins[connection.project] = Pointer(1, document, previous)
            if (interrupt) {
                interrupt = false
                throw CatalogFailure(Problem.UNCERTAIN)
            }
        }
        override suspend fun repin(connection: Connection, pointer: Pointer) { throw CatalogFailure(Problem.EMPTY) }
        fun removePin(connection: Connection) { pins.remove(connection.project) }
    }
}
