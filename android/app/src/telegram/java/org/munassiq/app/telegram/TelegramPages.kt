package org.munassiq.app.telegram

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Instant

@Composable
internal fun TelegramYou(connected: Boolean, onSaved: () -> Unit, onReminders: () -> Unit, onSettings: () -> Unit) {
    GroupCard(title = stringResource(R.string.you_tab)) {
        // The same heart that saves a listing.
        ActionRow(Glyph.HEART, stringResource(R.string.tg_saved), onClick = onSaved)
        if (connected) {
            RowDivider()
            ActionRow(Glyph.BELL, stringResource(R.string.tg_reminders_section), onClick = onReminders)
        }
        RowDivider()
        ActionRow(Glyph.SETTINGS, stringResource(R.string.settings), onClick = onSettings)
    }
}

/** Saved listings, or only the events with a reminder still to come, in date order. */
@Composable
internal fun TelegramSaved(
    listings: List<Listing>, reminders: Set<String>?, bookmarks: Set<String>, now: Instant, idle: Boolean,
    onBookmark: (Listing) -> Unit, onOpen: (String) -> Unit
) {
    val entries = savedOrder(listings.filter {
        it.id in bookmarks && (reminders == null || it.id in reminders && it.start?.isAfter(now) == true)
    }, now)
    if (entries.isEmpty()) EmptyState(if (reminders != null) Glyph.BELL else Glyph.HEART,
        stringResource(if (reminders != null) R.string.tg_reminders_empty else R.string.tg_saved_empty))
    else if (reminders != null) BlockedNotifications(listOf(reminderChannel))
    for (entry in entries) ListingCard(entry, entry.isOngoing(now), entry.hours?.isOpen(now) == true, saved = true, unpublished = false,
        bookmarkEnabled = idle, onBookmark = if (entry.kind != ListingKind.EVENT) null else ({ onBookmark(entry) })) { onOpen(entry.id) }
}
