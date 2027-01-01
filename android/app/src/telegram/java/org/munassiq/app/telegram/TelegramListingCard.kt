package org.munassiq.app.telegram

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Instant

internal fun Listing.isOngoing(now: Instant): Boolean =
    kind == ListingKind.EVENT && start?.let { it <= now } == true && end?.let { it > now } == true

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ListingCard(listing: Listing, ongoing: Boolean, openNow: Boolean, saved: Boolean,
                         unpublished: Boolean, groupedDay: Boolean = false, bookmarkEnabled: Boolean = true,
                         onBookmark: (() -> Unit)? = null, categoryLabels: List<String> = emptyList(), open: () -> Unit) {
    val context = LocalContext.current
    CatalogListingCard(onClick = open) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(telegramListingTitle(listing.title), Modifier.weight(1f).align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium)
            if (onBookmark != null) ListingFavorite(saved, bookmarkEnabled, onBookmark)
        }
        EventHeader(listing.start?.let { catalogEventTime(context, it, listing.end, catalogZone, showDay = !groupedDay) },
            listing.placeLabel(), placeGlyph = listing.placeGlyph())
        ListingCategoryLabels(categoryLabels)
        val savedPill = saved && onBookmark == null
        if (listing.kind == ListingKind.SERVICE) ServiceAvailability(listing.hours, openNow)
        if (ongoing || savedPill || unpublished)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (ongoing) StatusPill(stringResource(R.string.tg_ongoing), tone = Tone.Success)
                if (savedPill) StatusPill(stringResource(R.string.tg_saved))
                if (unpublished) StatusPill(stringResource(R.string.tg_unpublished), tone = Tone.Warning)
            }
    }
}

@Composable
internal fun ListingFavorite(saved: Boolean, enabled: Boolean, onBookmark: () -> Unit, inHeader: Boolean = false) {
    val action = stringResource(if (saved) R.string.tg_remove_bookmark else R.string.tg_bookmark)
    val scheme = MaterialTheme.colorScheme
    val color = if (inHeader) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val checkedColor = if (inHeader) color else scheme.primary
    IconToggleButton(checked = saved, onCheckedChange = { onBookmark() }, enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { contentDescription = action },
        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = color, checkedContentColor = checkedColor)) {
        AppGlyph(if (saved) Glyph.HEART_FILLED else Glyph.HEART, Modifier.size(24.dp))
    }
}

private val onlineVenueLabels = setOf("online", "online only", "عبر الإنترنت", "عن بعد", "عن بُعد")

internal fun Listing.isOnlineOnly(): Boolean {
    val venueLabel = location.substringBefore('·').trim().lowercase()
    return mapPin == null && (venueLabel in onlineVenueLabels || venueLabel.isEmpty() && online.isNotBlank())
}

internal fun Listing.placeGlyph(): Glyph = if (isOnlineOnly()) Glyph.GLOBE else Glyph.MAP

@Composable
internal fun Listing.placeLabel(): String = if (isOnlineOnly()) stringResource(R.string.tg_online_place) else location

@Composable
internal fun ServiceAvailability(hours: ServiceHours?, open: Boolean, now: Instant? = null) {
    val context = LocalContext.current
    val next = if (!open && now != null) hours?.nextOpening(now) else null
    val closed = stringResource(R.string.tg_closed_now)
    val caption = when {
        hours == null -> stringResource(R.string.tg_hours_unavailable)
        open -> stringResource(R.string.tg_open_now)
        next == null || now == null -> closed
        else -> {
            val localDate = now.atZone(next.zone).toLocalDate()
            val clock = catalogMinuteClock(context, next.hour * 60 + next.minute)
            val opening = if (next.toLocalDate() == localDate) {
                stringResource(R.string.tg_opens_today, clock)
            } else {
                val date = catalogCalendarDate(next.toLocalDate(), LocalConfiguration.current.locales[0], weekday = true)
                stringResource(R.string.tg_opens_on, date, clock)
            }
            "$closed · $opening"
        }
    }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val color = if (open) toneContent(Tone.Success) else MaterialTheme.colorScheme.onSurfaceVariant
        AppGlyph(Glyph.CLOCK, Modifier.padding(top = 4.dp).size(18.dp), color)
        Text(caption, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}
