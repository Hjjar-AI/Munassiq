package org.munassiq.app.telegram

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.UUID

internal class CatalogSession(
    private val store: WorkspaceStore,
    private val transport: CatalogTransport,
    private val trustedNow: (() -> Instant)? = null,
    val now: () -> Instant
) {
    private val lock = Mutex()
    var state = store.read()
        private set

    private fun save(value: Workspace) {
        store.write(value)
        state = value
    }

    private fun connection() = state.connection ?: throw CatalogFailure(Problem.ACCESS)
    private fun writeTime() = trustedNow?.invoke() ?: now()
    private fun draftKey() = connection().actor ?: throw CatalogFailure(Problem.ACCESS)

    private suspend fun read(connection: Connection): Published? {
        val pointer = transport.pointer(connection) ?: return null
        val snapshot = transport.download(connection, pointer.current)
        snapshot.validate()
        requireCatalog(snapshot.id == pointer.current.id && snapshot.project == connection.project &&
            snapshot.parent == pointer.previous?.id, Problem.INVALID)
        requireCatalog(transport.pointer(connection) == pointer, Problem.CONFLICT)
        return Published(pointer, snapshot)
    }

    private fun accept(remote: Snapshot) {
        val prior = state.published
        requireCatalog(prior == null || remote.id == prior.id ||
            remote.sequence == prior.sequence && remote.sequence > 1 && remote.parent == prior.parent ||
            remote.sequence > prior.sequence && (remote.sequence > prior.sequence + 1 || remote.parent == prior.id),
            Problem.CONFLICT)
        val attempt = state.attempt
        // Only a verified read-back of this very candidate acknowledges its draft.
        val applied = attempt?.snapshot?.id == remote.id
        val drafts = if (applied && attempt?.actor != null) state.drafts - attempt.actor else state.drafts
        save(state.copy(published = remote, refreshed = now(), drafts = drafts, attempt = if (applied) null else attempt))
    }

    private suspend fun refreshFromRemote(): Published {
        val remote = read(connection()) ?: throw CatalogFailure(Problem.EMPTY)
        accept(remote.snapshot)
        return remote
    }

    suspend fun refresh(): Unit = lock.withLock {
        val remote = refreshFromRemote()
        val attempt = state.attempt
        if (attempt != null) {
            // A completed read with a different pointer is only evidence that this attempt is not current.
            // Releasing it explicitly preserves local drafts for review.
            requireCatalog(remote.snapshot.id == attempt.snapshot.id, Problem.UNCERTAIN)
        }
    }

    suspend fun releaseAttempt(): Unit = lock.withLock {
        val attempt = state.attempt ?: return@withLock
        val remote = read(connection())
        if (remote != null) accept(remote.snapshot)
        if (state.attempt != null) {
            requireCatalog(remote != null || attempt.base == null, Problem.EMPTY)
            if (remote == null) {
                val document = transport.upload(connection(), attempt.snapshot)
                requireCatalog(transport.pointer(connection()) == null, Problem.CONFLICT)
                transport.commit(connection(), null, document)
                val confirmed = read(connection()) ?: throw CatalogFailure(Problem.UNCERTAIN)
                requireCatalog(confirmed.snapshot.id == attempt.snapshot.id, Problem.UNCERTAIN)
                accept(confirmed.snapshot)
            } else {
                save(state.copy(attempt = null))
            }
        }
    }

    suspend fun join(next: Connection): Unit = lock.withLock {
        requireCatalog(state.connection == null, Problem.ACCESS)
        val remote = read(next) ?: throw CatalogFailure(Problem.EMPTY)
        requireCatalog(next.actor == null || next.actor != ownerId && remote.snapshot.editors.any { it.id == next.actor }, Problem.ACCESS)
        save(Workspace(connection = next, published = remote.snapshot, refreshed = now()))
    }

    suspend fun bootstrap(next: Connection): Unit = lock.withLock {
        requireCatalog(state.connection == null && next.actor == ownerId, Problem.ACCESS)
        requireCatalog(transport.pointer(next) == null, Problem.CONFLICT)
        val candidate = Snapshot(project = next.project, published = writeTime(), rota = ownerRota())
        save(Workspace(next, attempt = Attempt(null, candidate, ownerId)))
        val document = transport.upload(next, candidate)
        requireCatalog(transport.pointer(next) == null, Problem.CONFLICT)
        transport.commit(next, null, document)
        val confirmed = read(next) ?: throw CatalogFailure(Problem.UNCERTAIN)
        requireCatalog(confirmed.snapshot.id == candidate.id, Problem.UNCERTAIN)
        accept(confirmed.snapshot)
    }

    private fun requireTurn(snapshot: Snapshot, ownerOnly: Boolean = false): Turn {
        requireCatalog(state.attempt == null, Problem.UNCERTAIN)
        val actor = draftKey()
        val turn = snapshot.rota.active(writeTime()) ?: throw CatalogFailure(Problem.TURN)
        requireCatalog(turn.editor == actor && (!ownerOnly || actor == ownerId), Problem.TURN)
        return turn
    }

    suspend fun edit(id: String, listing: Listing?): Unit = lock.withLock {
        val remote = refreshFromRemote().snapshot
        requireTurn(remote)
        listing?.validate()
        val actor = draftKey()
        val draft = state.drafts[actor] ?: Draft(remote.id, emptyMap())
        requireCatalog(draft.base == remote.id, Problem.CONFLICT)
        val changes = if (remote.listings.firstOrNull { it.id == id } == listing) draft.changes - id
            else draft.changes + (id to listing)
        save(state.copy(drafts = if (changes.isEmpty()) state.drafts - actor else state.drafts + (actor to Draft(remote.id, changes))))
    }

    suspend fun reviewDraft(reapply: Boolean): Unit = lock.withLock {
        val remote = refreshFromRemote().snapshot
        requireTurn(remote)
        val actor = draftKey()
        val draft = state.drafts[actor] ?: return@withLock
        val drafts = if (reapply) state.drafts + (actor to draft.copy(base = remote.id)) else state.drafts - actor
        save(state.copy(drafts = drafts))
    }

    suspend fun publishDraft(): Unit = lock.withLock {
        val remote = refreshFromRemote()
        val draft = state.drafts[draftKey()] ?: throw CatalogFailure(Problem.EMPTY)
        requireCatalog(draft.base == remote.snapshot.id, Problem.CONFLICT)
        val listings = remote.snapshot.listings.associateBy { it.id }.toMutableMap()
        draft.changes.forEach { (id, value) -> if (value == null) listings.remove(id) else listings[id] = value }
        publish(remote, remote.snapshot.copy(listings = listings.values.toList()), acknowledgeDraft = true)
    }

    suspend fun publishRota(expected: String, editors: List<Editor>, rota: Rota): Unit = lock.withLock {
        val remote = refreshFromRemote()
        requireCatalog(remote.snapshot.id == expected, Problem.CONFLICT)
        val active = requireTurn(remote.snapshot, ownerOnly = true)
        requireCatalog(rota.active(writeTime()) == active, Problem.TURN)
        publish(remote, remote.snapshot.copy(editors = editors, rota = rota), ownerOnly = true)
    }

    suspend fun restore(): Unit = lock.withLock {
        val remote = refreshFromRemote()
        requireTurn(remote.snapshot, ownerOnly = true)
        val document = remote.pointer.previous ?: throw CatalogFailure(Problem.EMPTY)
        val previous = transport.download(connection(), document)
        previous.validate()
        requireCatalog(previous.project == connection().project && previous.id == document.id &&
            previous.id == remote.snapshot.parent, Problem.INVALID)
        publish(remote, remote.snapshot.copy(listings = previous.listings), ownerOnly = true)
    }

    suspend fun invite(actor: String?): Connection = lock.withLock {
        val remote = refreshFromRemote().snapshot
        requireTurn(remote, ownerOnly = true)
        requireCatalog(actor == null || remote.editors.any { it.id == actor }, Problem.ACCESS)
        connection().copy(actor = actor)
    }

    private suspend fun publish(
        remote: Published,
        content: Snapshot,
        ownerOnly: Boolean = false,
        acknowledgeDraft: Boolean = false
    ) {
        val active = requireTurn(remote.snapshot, ownerOnly)
        val candidate = content.copy(id = UUID.randomUUID().toString(), parent = remote.snapshot.id,
            sequence = remote.snapshot.sequence + 1, published = writeTime())
        candidate.validate()
        val document = transport.upload(connection(), candidate)
        requireCatalog(transport.pointer(connection()) == remote.pointer, Problem.CONFLICT)
        requireCatalog(requireTurn(remote.snapshot, ownerOnly) == active, Problem.TURN)
        save(state.copy(attempt = Attempt(remote.snapshot.id, candidate, if (acknowledgeDraft) draftKey() else null)))
        try {
            val decisionTime = writeTime()
            requireCatalog(remote.snapshot.rota.active(decisionTime) == active &&
                decisionTime.plusSeconds(3) < active.until, Problem.TURN)
        } catch (error: CatalogFailure) {
            save(state.copy(attempt = null))
            throw error
        }
        transport.commit(connection(), remote.pointer, document)
        val actual = read(connection()) ?: throw CatalogFailure(Problem.UNCERTAIN)
        requireCatalog(actual.snapshot.id == candidate.id, Problem.UNCERTAIN)
        accept(actual.snapshot)
    }

    suspend fun demoActor(actor: String?): Unit = lock.withLock {
        save(state.copy(connection = connection().copy(actor = actor)))
    }
}
