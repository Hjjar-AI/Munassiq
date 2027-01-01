package org.munassiq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.munassiq.app.R

/** Small rounded status/metadata label. */
@Composable fun StatusPill(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, glyph: Glyph? = null) {
    val content = toneContent(tone)
    Surface(modifier, shape = CatalogPillShape, color = toneContainer(tone), contentColor = content) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (glyph != null) AppGlyph(glyph, Modifier.size(14.dp), content)
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Inline message with optional action and dismiss button. A long message keeps its button underneath, so the text gets the full width. */
@Composable fun InlineBanner(
    text: String, tone: Tone, modifier: Modifier = Modifier, glyph: Glyph? = null,
    actionLabel: String? = null, onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null, dismissDescription: String = "", live: Boolean = false
) {
    val dismissLabel = if (dismissDescription.isBlank()) stringResource(R.string.close) else dismissDescription
    val content = toneContent(tone)
    val announce = if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    val action: (@Composable (Modifier) -> Unit)? = if (actionLabel == null || onAction == null) null else ({ position ->
        TextButton(onClick = onAction, modifier = position) { Text(actionLabel, color = content) }
    })
    val stacked = action != null && text.length + actionLabel.orEmpty().length > 48
    Surface(modifier.fillMaxWidth().then(announce), shape = CatalogBannerShape, color = toneContainer(tone), contentColor = content) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppGlyph(glyph ?: when (tone) {
                    Tone.Error, Tone.Warning -> Glyph.ALERT
                    Tone.Success -> Glyph.CHECK
                    else -> Glyph.INFO
                }, Modifier.size(20.dp), content)
                Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                if (!stacked) action?.invoke(Modifier)
                if (onDismiss != null) IconButton(onClick = onDismiss) {
                    AppGlyph(Glyph.CLOSE, Modifier.size(18.dp).semantics { contentDescription = dismissLabel }, content)
                }
            }
            if (stacked) action?.invoke(Modifier.padding(start = 18.dp))
        }
    }
}

/** One thing the reader should know about the whole screen. */
internal class Notice(
    val text: String, val tone: Tone, val action: String? = null, val glyph: Glyph? = null,
    val onDismiss: (() -> Unit)? = null, val onAction: (() -> Unit)? = null
)

/** Shows only the first, most important notice. The others appear once it is dealt with. */
@Composable internal fun NoticeStack(notices: List<Notice>, modifier: Modifier = Modifier) {
    val notice = notices.firstOrNull() ?: return
    InlineBanner(notice.text, notice.tone, modifier, notice.glyph, notice.action, notice.onAction, notice.onDismiss, live = true)
}
