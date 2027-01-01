package org.munassiq.app.telegram

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

internal class CatalogSession(
    private val store: WorkspaceStore,
    private val transport: CatalogTransport,
    private val trustedNow: (() -> Instant)? = null,
    val now: () -> Instant
) {
    private val lock = Mutex()
    @Volatile var state = store.read()
        private set

    private fun save(value: Workspace) {
        store.write(value)
        state = value
    }

    private fun connection() = state.connection ?: throw CatalogFailure(Problem.ACCESS)
    private fun writeTime() = trustedNow?.invoke() ?: now()
    private fun draftKey() = connection().actor ?: throw CatalogFailure(Problem.ACCESS)

    private suspend fun read(connection: Connection, fast: Boolean = false): Published? {
        val pointer = transport.pointer(connection) ?: return null
        val local = state.published?.takeIf {
            it.id == pointer.current.id && state.publishedFile == pointer.current.file &&
                state.connection?.copy(actor = null) == connection.copy(actor = null)
        }
        val snapshot = local ?: transport.download(connection, pointer.current)
        snapshot.validate()
        requireCatalog(snapshot.id == pointer.current.id && snapshot.project == connection.project &&
            snapshot.parent == pointer.previous?.id, Problem.INVALID)
        if (!fast || local == null || state.verifiedPointer != pointer)
            requireCatalog(transport.pointer(connection) == pointer, Problem.CONFLICT)
        return Published(pointer, snapshot)
    }

    private fun accept(published: Published) {
        val remote = published.snapshot
        val prior = state.published
        requireCatalog(prior == null || remote.id == prior.id ||
            remote.sequence == prior.sequence && remote.sequence > 1 && remote.parent == prior.parent ||
            remote.sequence > prior.sequence && (remote.sequence > prior.sequence + 1 || remote.parent == prior.id),
            Problem.CONFLICT)
        val priorRecovery = prior?.ownerRecoveryHash
        requireCatalog(priorRecovery == null || priorRecovery == remote.ownerRecoveryHash, Problem.CONFLICT)
        requireCatalog(prior == null || remote.schema >= prior.schema, Problem.CONFLICT)
        val attempt = state.attempt
        // Only a verified read-back of this very candidate acknowledges its draft.
        val applied = attempt?.snapshot?.id == remote.id
        val drafts = if (applied && attempt?.actor != null) state.drafts - attempt.actor else state.drafts
        val imported = state.importedRota?.takeUnless { applied && attempt?.actor == null &&
            prior?.rota != remote.rota && attempt?.repair == null }
        val observed = now()
        val listingChanges = if (prior == null || prior.id == remote.id) state.listingChanges else {
            val previous = prior.listings.associateBy(Listing::id)
            remote.listings.mapNotNull { listing ->
                val date = if (previous[listing.id] != listing) remote.published else state.listingChanges[listing.id]
                date?.let { listing.id to it }
            }.toMap()
        }
        val cached = state.copy(published = remote, publishedFile = published.pointer.current.file,
            verifiedPointer = published.pointer, drafts = drafts, attempt = if (applied) null else attempt, importedRota = imported,
            savedEventUpdates = state.withSavedEventUpdates(remote, observed), listingChanges = listingChanges)
        if (cached == state) state = cached.copy(refreshed = observed) else save(cached.copy(refreshed = observed))
    }

    private suspend fun refreshFromRemote(fast: Boolean = false): Published {
        val remote = read(connection(), fast) ?: throw CatalogFailure(Problem.EMPTY)
        accept(remote)
        return remote
    }

    suspend fun refresh(): Unit = lock.withLock {
        val remote = refreshFromRemote(fast = state.attempt == null)
        val attempt = state.attempt
        if (attempt != null) {
            // A completed read with a different pointer is only evidence that this attempt is not current.
            // Releasing it explicitly preserves local drafts for review.
            requireCatalog(remote.snapshot.id == attempt.snapshot.id, Problem.UNCERTAIN)
        }
    }

    suspend fun releaseAttempt(): Unit = lock.withLock {
        state.move?.let { completeMove(it); return@withLock }
        val attempt = state.attempt ?: return@withLock
        val remote = read(connection())
        if (attempt.repair != null && remote?.snapshot?.id != attempt.snapshot.id) {
            requireCatalog(remote?.pointer == attempt.repair.expected, Problem.CONFLICT)
            val prior = state.published ?: throw CatalogFailure(Problem.EMPTY)
            val active = requireOwnerRepairTurn(prior)
            commitRepair(attempt, active)
            return@withLock
        }
        if (remote != null) accept(remote)
        if (state.attempt != null) {
            requireCatalog(remote != null || attempt.base == null, Problem.EMPTY)
            if (remote == null) {
                val document = transport.upload(connection(), attempt.snapshot)
                requireCatalog(transport.pointer(connection()) == null, Problem.CONFLICT)
                save(state.copy(attempt = attempt.copy(commitStarted = true)))
                transport.commit(connection(), null, document)
                val confirmed = read(connection()) ?: throw CatalogFailure(Problem.UNCERTAIN)
                requireCatalog(confirmed.snapshot.id == attempt.snapshot.id, Problem.UNCERTAIN)
                accept(confirmed)
            } else {
                save(state.copy(attempt = null))
            }
        }
    }

    suspend fun join(next: Connection): Unit = lock.withLock {
        requireCatalog(state.connection == null, Problem.ACCESS)
        connect(next, readInvite(next))
    }

    suspend fun switchCatalog(next: Connection): Unit = lock.withLock {
        val current = connection()
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        requireCatalog(state.drafts.isEmpty() && state.importedRota == null &&
            (current.actor != ownerId || state.ownerRecovery?.verified == true), Problem.ACCESS)
        requireCatalog(next.project != current.project, Problem.INPUT)
        // The old workspace stays intact until the destination and role pass verification and the store commits.
        save(replacementWorkspace(next, readInvite(next)))
    }

    private fun replacementWorkspace(next: Connection, remote: Published): Workspace {
        val source = state.connection
        val bookmarks = if (source != null && transport.verifiesReplacement(source, next)) {
            val previousKinds = state.published?.listings.orEmpty().associate { it.id to it.kind }
            remote.snapshot.listings.filter { it.id in state.bookmarks && previousKinds[it.id] == it.kind }.map(Listing::id).toSet()
        } else emptySet()
        return Workspace(connection = next, published = remote.snapshot, refreshed = now(),
            publishedFile = remote.pointer.current.file, verifiedPointer = remote.pointer, bookmarks = bookmarks,
            reminderSourceProject = source?.project?.takeIf { bookmarks.isNotEmpty() })
    }

    private suspend fun readInvite(next: Connection): Published {
        val remote = read(next) ?: throw CatalogFailure(Problem.EMPTY)
        requireCatalog(next.actor == null || next.actor != ownerId && remote.snapshot.editors.any { it.id == next.actor }, Problem.ACCESS)
        return remote
    }

    suspend fun restoreOwner(next: Connection, secret: String): Unit = lock.withLock {
        requireCatalog(state.connection == null && next.actor == ownerId, Problem.ACCESS)
        val remote = read(next) ?: throw CatalogFailure(Problem.EMPTY)
        requireCatalog(remote.snapshot.ownerRecoveryHash == recoveryHash(secret), Problem.ACCESS)
        connect(next, remote, OwnerRecovery(secret, verified = true))
    }

    private fun connect(next: Connection, remote: Published, ownerRecovery: OwnerRecovery? = null) {
        save(Workspace(connection = next, published = remote.snapshot, refreshed = now(),
            publishedFile = remote.pointer.current.file, ownerRecovery = ownerRecovery, verifiedPointer = remote.pointer))
    }

    suspend fun bootstrap(next: Connection): Unit = lock.withLock {
        requireCatalog(state.connection == null && next.actor == ownerId, Problem.ACCESS)
        requireCatalog(transport.pointer(next) == null, Problem.CONFLICT)
        val candidate = Snapshot(project = next.project, published = writeTime(), rota = ownerRota())
        save(Workspace(next, attempt = Attempt(null, candidate, ownerId, commitStarted = false)))
        val document = transport.upload(next, candidate)
        requireCatalog(transport.pointer(next) == null, Problem.CONFLICT)
        save(state.copy(attempt = state.attempt?.copy(commitStarted = true)))
        transport.commit(next, null, document)
        val confirmed = read(next) ?: throw CatalogFailure(Problem.UNCERTAIN)
        requireCatalog(confirmed.snapshot.id == candidate.id, Problem.UNCERTAIN)
        accept(confirmed)
    }

    suspend fun abandonSetup(): Unit = lock.withLock {
        val attempt = state.attempt
        requireCatalog(state.published == null && attempt?.base == null && attempt?.commitStarted == false, Problem.UNCERTAIN)
        requireCatalog(transport.pointer(connection()) == null, Problem.CONFLICT)
        save(Workspace())
    }

    suspend fun beginMove(destination: Connection, contents: CatalogContents): Unit = lock.withLock {
        requireCatalog(destination.actor == ownerId && state.move == null && state.attempt == null &&
            (state.connection == null || state.connection?.actor == ownerId), Problem.ACCESS)
        requireCatalog(transport.pointer(destination) == null, Problem.CONFLICT)
        val candidate = Snapshot(project = destination.project, published = writeTime(), listings = contents.listings,
            editors = contents.editors, rota = ownerRota(), categories = contents.categories)
        candidate.validate()
        contents.rota.validate(contents.editors)
        requireCatalog(candidate.encode().toString().encodeToByteArray().size <= snapshotLimit, Problem.FILE)
        val source = state.connection
        val published = state.published
        val linked = if (source != null && published != null &&
            contents == CatalogContents(published.listings, published.editors, published.rota, published.categories)) {
            transport.linkReplacement(source, destination)
        } else destination
        val move = CatalogMove(linked, candidate, contents.rota)
        save(state.copy(move = move))
        completeMove(move)
    }

    private suspend fun completeMove(move: CatalogMove) {
        val destination = move.destination
        val existing = read(destination)
        if (existing == null) {
            val document = transport.upload(destination, move.candidate)
            requireCatalog(transport.pointer(destination) == null, Problem.CONFLICT)
            transport.commit(destination, null, document)
        }
        val actual = existing ?: read(destination) ?: throw CatalogFailure(Problem.UNCERTAIN)
        requireCatalog(actual.snapshot.id == move.candidate.id, Problem.CONFLICT)
        save(replacementWorkspace(destination, actual).copy(importedRota = move.proposedRota))
    }

    fun exportableCatalog(): Snapshot {
        val workspace = state
        val actor = workspace.connection?.actor
        val snapshot = workspace.published ?: throw CatalogFailure(Problem.EMPTY)
        requireCatalog(actor == ownerId || snapshot.editors.any { it.id == actor }, Problem.ACCESS)
        return snapshot
    }

    suspend fun bookmark(id: String): Unit = lock.withLock {
        requireCatalog(state.published?.listings?.any { it.id == id } == true, Problem.EMPTY)
        val bookmarks = if (id in state.bookmarks) state.bookmarks - id else state.bookmarks + id
        val updates = if (id in bookmarks) state.savedEventUpdates else state.savedEventUpdates - id
        save(state.copy(bookmarks = bookmarks, savedEventUpdates = updates))
    }

    suspend fun dismissSavedEventUpdate(id: String, revision: String): Unit = lock.withLock {
        if (state.savedEventUpdates[id]?.revision == revision) {
            save(state.copy(savedEventUpdates = state.savedEventUpdates - id))
        }
    }

    private fun requireTurn(snapshot: Snapshot, ownerOnly: Boolean = false): Turn {
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        val actor = draftKey()
        requireCatalog(actor == ownerId || snapshot.editors.any { it.id == actor }, Problem.ACCESS)
        val turn = snapshot.rota.active(writeTime()) ?: throw CatalogFailure(Problem.TURN)
        requireCatalog(turn.editor == actor && (!ownerOnly || actor == ownerId), Problem.TURN)
        return turn
    }

    suspend fun edit(id: String, listing: Listing?, expectedBase: String? = null): Unit = lock.withLock {
        val remote = state.published ?: throw CatalogFailure(Problem.EMPTY)
        listing?.validate()
        val actor = draftKey()
        requireCatalog(actor == ownerId || remote.editors.any { it.id == actor }, Problem.ACCESS)
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        // A refresh while the form is open must leave the saved edit pending review.
        val base = expectedBase ?: remote.id
        val draft = state.drafts[actor] ?: Draft(base, emptyMap())
        requireCatalog(draft.base == base, Problem.CONFLICT)
        val published = remote.listings.firstOrNull { it.id == id }
        val changes = if (published == listing) draft.changes - id else draft.changes + (id to listing)
        val originals = if (id in changes && id !in draft.originals && base == remote.id) draft.originals + (id to published)
            else draft.originals.filterKeys { it in changes }
        saveDraft(actor, draft.copy(changes = changes, originals = originals))
    }

    private fun saveDraft(actor: String, draft: Draft) {
        val drafts = if (draft.changes.isEmpty()) state.drafts - actor else state.drafts + (actor to draft)
        save(state.copy(drafts = drafts))
    }

    /** True retains the draft version of a conflicting listing. False retains the published version. */
    suspend fun reviewDraft(reapply: Boolean, expected: String? = null, choices: Map<String, Boolean> = emptyMap()): Unit = lock.withLock {
        val remote = if (reapply) refreshFromRemote().snapshot else state.published ?: throw CatalogFailure(Problem.EMPTY)
        val actor = draftKey()
        requireCatalog(!reapply || actor == ownerId || remote.editors.any { it.id == actor }, Problem.ACCESS)
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        requireCatalog(!reapply || expected == null || remote.id == expected, Problem.CONFLICT)
        val draft = state.drafts[actor] ?: return@withLock
        if (!reapply) {
            save(state.copy(drafts = state.drafts - actor))
            return@withLock
        }
        requireCatalog((choices.isEmpty() || expected == remote.id) && choices.keys == draft.conflicts(remote), Problem.CONFLICT)
        val published = remote.listings.associateBy(Listing::id)
        val changes = draft.changes.filter { (id, value) -> choices[id] != false && published[id] != value }
        saveDraft(actor, Draft(remote.id, changes, changes.keys.associateWith { published[it] }))
    }

    suspend fun addImportedListings(project: String, listings: List<Listing>): Unit = lock.withLock {
        val snapshot = state.published ?: throw CatalogFailure(Problem.EMPTY)
        val actor = draftKey()
        requireCatalog(snapshot.project == project, Problem.CONFLICT)
        requireCatalog(actor == ownerId || snapshot.editors.any { it.id == actor }, Problem.ACCESS)
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        listings.forEach(Listing::validate)
        val draft = state.drafts[actor] ?: Draft(snapshot.id, emptyMap())
        val changes = draft.changes + listings.associateBy(Listing::id)
        val projected = snapshot.listings.count { !changes.containsKey(it.id) } + changes.values.count { it != null }
        requireCatalog(projected <= 2000, Problem.INPUT)
        val originals = if (draft.base == snapshot.id) {
            val published = snapshot.listings.associateBy(Listing::id)
            draft.originals + listings.associate { it.id to published[it.id] }
        } else draft.originals
        saveDraft(actor, draft.copy(changes = changes, originals = originals))
    }

    suspend fun removeMissingDraftCategories(expected: String): Unit = lock.withLock {
        val snapshot = state.published ?: throw CatalogFailure(Problem.EMPTY)
        val actor = draftKey()
        requireCatalog(actor == ownerId || snapshot.editors.any { it.id == actor }, Problem.ACCESS)
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        requireCatalog(snapshot.id == expected, Problem.CONFLICT)
        val draft = state.drafts[actor] ?: return@withLock
        val available = snapshot.categories.map(Category::id).toSet()
        val changes = draft.changes.mapValues { (_, listing) ->
            listing?.copy(categoryIds = listing.categoryIds.intersect(available))
        }
        save(state.copy(drafts = state.drafts + (actor to draft.copy(changes = changes))))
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
        requireCatalog(state.importedRota == null || state.ownerRecovery?.verified == true, Problem.ACCESS)
        requireCatalog(rota.active(writeTime()) == active, Problem.TURN)
        publish(remote, remote.snapshot.copy(editors = editors, rota = rota), ownerOnly = true)
        if (state.importedRota != null) save(state.copy(importedRota = null))
    }

    suspend fun publishCategories(expected: String, categories: List<Category>): Unit = lock.withLock {
        val remote = refreshFromRemote()
        requireCatalog(remote.snapshot.id == expected, Problem.CONFLICT)
        val ids = categories.map(Category::id).toSet()
        val listings = remote.snapshot.listings.map { it.copy(categoryIds = it.categoryIds.intersect(ids)) }
        publish(remote, remote.snapshot.copy(categories = categories, listings = listings), ownerOnly = true)
    }

    suspend fun restore(): Unit = lock.withLock {
        val remote = refreshFromRemote()
        requireTurn(remote.snapshot, ownerOnly = true)
        val document = remote.pointer.previous ?: throw CatalogFailure(Problem.EMPTY)
        val previous = transport.download(connection(), document)
        previous.validate()
        requireCatalog(previous.project == connection().project && previous.id == document.id &&
            previous.id == remote.snapshot.parent, Problem.INVALID)
        val categories = remote.snapshot.categories.map(Category::id).toSet()
        publish(remote, remote.snapshot.copy(listings = previous.listings.map {
            it.copy(categoryIds = it.categoryIds.intersect(categories))
        }), ownerOnly = true)
    }

    suspend fun invite(actor: String?): Connection = lock.withLock {
        val remote = refreshFromRemote().snapshot
        requireTurn(remote, ownerOnly = true)
        requireCatalog(actor == null || remote.editors.any { it.id == actor }, Problem.ACCESS)
        connection().copy(actor = actor)
    }

    suspend fun recordInviteExport(): Unit = lock.withLock {
        if (!state.inviteExported) save(state.copy(inviteExported = true))
    }

    suspend fun ownerBackup(newSecret: () -> String): Pair<Connection, String> = lock.withLock {
        val remote = refreshFromRemote()
        requireTurn(remote.snapshot, ownerOnly = true)
        val recovery = state.ownerRecovery ?: OwnerRecovery(newSecret()).also {
            requireCatalog(remote.snapshot.ownerRecoveryHash == null, Problem.ACCESS)
            save(state.copy(ownerRecovery = it))
        }
        val hash = recoveryHash(recovery.secret)
        if (remote.snapshot.ownerRecoveryHash == null) {
            publish(remote, remote.snapshot.copy(ownerRecoveryHash = hash), ownerOnly = true)
        } else {
            requireCatalog(remote.snapshot.ownerRecoveryHash == hash, Problem.ACCESS)
        }
        connection() to recovery.secret
    }

    suspend fun verifyOwnerBackup(selected: Connection, secret: String): Unit = lock.withLock {
        val recovery = state.ownerRecovery ?: throw CatalogFailure(Problem.ACCESS)
        requireCatalog(selected.actor == ownerId && selected == state.connection && recovery.secret == secret &&
            state.published?.ownerRecoveryHash == recoveryHash(secret), Problem.FILE)
        if (!recovery.verified) save(state.copy(ownerRecovery = recovery.copy(verified = true)))
    }

    suspend fun repairPin(allowStale: Boolean): Unit = lock.withLock {
        requireCatalog(state.attempt == null && state.move == null, Problem.UNCERTAIN)
        val prior = state.published ?: throw CatalogFailure(Problem.EMPTY)
        val link = connection()
        val observed = read(link)
        val active = requireOwnerRepairTurn(prior)
        if (observed == null && state.verifiedPointer != null) {
            val pointer = state.verifiedPointer!!
            requireCatalog(writeTime().plusSeconds(3) < active.until, Problem.TURN)
            val repinned = try {
                transport.repin(link, pointer)
                true
            } catch (failure: CatalogFailure) {
                if (failure.problem != Problem.EMPTY) throw failure
                false
            }
            if (repinned) {
                val actual = read(link) ?: throw CatalogFailure(Problem.UNCERTAIN)
                requireCatalog(actual.pointer == pointer, Problem.CONFLICT)
                accept(actual)
                return@withLock
            }
        }
        requireCatalog(observed == null || allowStale && observed.snapshot.sequence < prior.sequence &&
            (observed.snapshot.ownerRecoveryHash == null || observed.snapshot.ownerRecoveryHash == prior.ownerRecoveryHash),
            Problem.CONFLICT)
        val previous = transport.upload(link, prior)
        val candidate = prior.copy(id = UUID.randomUUID().toString(), parent = prior.id,
            sequence = prior.sequence + 1, published = writeTime(), schemaFloor = prior.schema)
        val attempt = Attempt(prior.id, candidate, null, PinRepair(observed?.pointer, previous))
        save(state.copy(attempt = attempt))
        commitRepair(attempt, active)
    }

    private fun requireOwnerRepairTurn(snapshot: Snapshot): Turn {
        requireCatalog(connection().actor == ownerId, Problem.ACCESS)
        val active = snapshot.rota.active(writeTime())
        requireCatalog(active?.editor == ownerId, Problem.TURN)
        return requireNotNull(active)
    }

    private suspend fun commitRepair(attempt: Attempt, active: Turn) {
        val repair = requireNotNull(attempt.repair)
        val link = connection()
        val document = transport.upload(link, attempt.snapshot)
        requireCatalog(transport.pointer(link) == repair.expected, Problem.CONFLICT)
        requireCatalog(requireOwnerRepairTurn(requireNotNull(state.published)) == active &&
            writeTime().plusSeconds(3) < active.until, Problem.TURN)
        transport.repair(link, repair.expected, repair.previous, document)
        val actual = read(link) ?: throw CatalogFailure(Problem.UNCERTAIN)
        requireCatalog(actual.snapshot.id == attempt.snapshot.id, Problem.UNCERTAIN)
        accept(actual)
    }

    private fun recoveryHash(secret: String) = MessageDigest.getInstance("SHA-256")
        .digest(secret.encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private suspend fun publish(
        remote: Published,
        content: Snapshot,
        ownerOnly: Boolean = false,
        acknowledgeDraft: Boolean = false
    ) {
        val active = requireTurn(remote.snapshot, ownerOnly)
        val candidate = content.copy(id = UUID.randomUUID().toString(), parent = remote.snapshot.id,
            sequence = remote.snapshot.sequence + 1, published = writeTime(), schemaFloor = maxOf(remote.snapshot.schema, content.schema))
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
        accept(actual)
    }

    suspend fun demoActor(actor: String?): Unit = lock.withLock {
        save(state.copy(connection = connection().copy(actor = actor)))
    }
}
