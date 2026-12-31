package org.munassiq.app.telegram

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
    onBookmark: (Listing) -> Unit, onOpen: (String) -> Unit, showEmpty: Boolean = true
) {
    val entries = savedOrder(listings.filter {
        it.id in bookmarks && (reminders == null || it.id in reminders && it.start?.isAfter(now) == true)
    }, now)
    if (entries.isEmpty() && showEmpty) EmptyState(if (reminders != null) Glyph.BELL else Glyph.HEART,
        stringResource(if (reminders != null) R.string.tg_reminders_empty else R.string.tg_saved_empty))
    else if (reminders != null) BlockedNotifications(reminderNotificationChannels(TelegramPreferences(LocalContext.current)))
    for (entry in entries) ListingCard(entry, entry.isOngoing(now), entry.hours?.isOpen(now) == true, saved = true, unpublished = false,
        bookmarkEnabled = idle, onBookmark = if (entry.kind != ListingKind.EVENT) null else ({ onBookmark(entry) })) { onOpen(entry.id) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun TelegramSavedEventUpdates(
    updates: Collection<SavedEventUpdate>, idle: Boolean, onOpen: (String) -> Unit, onDismiss: (SavedEventUpdate) -> Unit
) {
    val context = LocalContext.current
    SectionHeader(stringResource(R.string.tg_saved_updates_title))
    for (update in updates.sortedByDescending(SavedEventUpdate::observedAt)) key(update.listingId) {
        CatalogCard {
            StatusPill(stringResource(if (update.removed) R.string.tg_saved_event_removed else R.string.tg_saved_event_moved),
                tone = if (update.removed) Tone.Warning else Tone.Info)
            Text(telegramListingTitle(update.title), style = MaterialTheme.typography.titleMedium)
            val oldTime = catalogEventTime(context, update.oldStart, update.oldEnd, catalogZone, dayOnOwnLine = false)
            InfoLine(Glyph.CLOCK, stringResource(R.string.tg_saved_event_old_time, oldTime), maxLines = Int.MAX_VALUE)
            update.newStart?.let { start ->
                val newTime = catalogEventTime(context, start, update.newEnd, catalogZone, dayOnOwnLine = false)
                InfoLine(Glyph.EVENTS, stringResource(R.string.tg_saved_event_new_time, newTime), maxLines = Int.MAX_VALUE)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!update.removed) TextButton(onClick = { onOpen(update.listingId) }) {
                    Text(stringResource(R.string.open_details))
                }
                TextButton(enabled = idle, onClick = { onDismiss(update) }) {
                    Text(stringResource(R.string.tg_dismiss_saved_update))
                }
            }
        }
    }
}
