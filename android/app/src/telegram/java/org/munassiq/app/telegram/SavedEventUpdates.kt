package org.munassiq.app.telegram

import java.time.Instant

internal data class SavedEventUpdate(
    val listingId: String,
    val revision: String,
    val title: String,
    val observedAt: Instant,
    val oldStart: Instant,
    val oldEnd: Instant?,
    val newStart: Instant?,
    val newEnd: Instant?
) {
    val removed: Boolean get() = newStart == null
}

/** Compare published versions only. Drafts and a failed refresh cannot produce an update. */
internal fun Workspace.withSavedEventUpdates(next: Snapshot, now: Instant): Map<String, SavedEventUpdate> {
    val prior = published ?: return emptyMap()
    if (prior.project != next.project) return emptyMap()
    if (prior.id == next.id) return savedEventUpdates
    val before = prior.listings.filter { it.kind == ListingKind.EVENT && it.id in bookmarks }.associateBy(Listing::id)
    val after = next.listings.filter { it.kind == ListingKind.EVENT && it.id in bookmarks }.associateBy(Listing::id)
    val updates = savedEventUpdates.toMutableMap()
    for (id in before.keys + after.keys) {
        val previous = before[id]
        val current = after[id]
        val removed = updates[id]?.takeIf { it.removed }
        val oldStart = previous?.start ?: removed?.oldStart ?: continue
        val oldEnd = if (previous != null) previous.end else removed?.oldEnd
        val newStart = current?.start
        val newEnd = current?.end
        if (removed != null && current != null) updates.remove(id)
        if (newStart == oldStart && newEnd == oldEnd) continue
        updates[id] = SavedEventUpdate(id, next.id, requireNotNull(current?.title ?: previous?.title ?: removed?.title),
            now, oldStart, oldEnd, newStart, newEnd)
    }
    return if (updates.size <= 2000) updates else updates.values.sortedByDescending(SavedEventUpdate::observedAt)
        .take(2000).associateBy(SavedEventUpdate::listingId)
}
