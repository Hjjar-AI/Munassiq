package org.munassiq.app.telegram

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
                         onBookmark: (() -> Unit)? = null, open: () -> Unit) {
    val context = LocalContext.current
    CatalogCard(onClick = open, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), contentSpacing = 6.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(telegramListingTitle(listing.title), Modifier.weight(1f).align(Alignment.CenterVertically), style = MaterialTheme.typography.titleMedium,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (onBookmark != null) ListingFavorite(saved, bookmarkEnabled, onBookmark)
        }
        EventHeader(listing.start?.let { catalogEventTime(context, it, listing.end, catalogZone, showDay = !groupedDay) }, listing.location)
        val savedPill = saved && onBookmark == null
        if (ongoing || openNow || savedPill || unpublished)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (ongoing) StatusPill(stringResource(R.string.tg_ongoing), tone = Tone.Success)
                if (openNow) StatusPill(stringResource(R.string.tg_open_now), tone = Tone.Success)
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
        modifier = Modifier.semantics { contentDescription = action },
        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = color, checkedContentColor = checkedColor)) {
        AppGlyph(if (saved) Glyph.HEART_FILLED else Glyph.HEART, Modifier.size(24.dp))
    }
}
