package org.munassiq.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.munassiq.app.R

/** Friendly placeholder for lists without results. */
@Composable fun EmptyState(
    glyph: Glyph, title: String, modifier: Modifier = Modifier, body: String? = null,
    actionLabel: String? = null, onAction: (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            AppGlyph(glyph, Modifier.padding(20.dp).size(32.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) FilledTonalButton(onClick = onAction) { Text(actionLabel) }
    }
}

/** Says why a screen has nothing to show, with a way to try again. */
@Composable internal fun LoadFailure(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(Glyph.ALERT, stringResource(R.string.load_failed), modifier, body = message,
        actionLabel = stringResource(R.string.retry), onAction = onRetry)
}

/** Loading, an error with Retry, or the content: always exactly one of them. */
@Composable internal fun LoadState(loading: Boolean, error: String?, onRetry: () -> Unit, content: @Composable () -> Unit) {
    when {
        error != null -> LoadFailure(error, onRetry)
        loading -> Column(Modifier.padding(horizontal = CatalogGutter, vertical = CatalogGap),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) { repeat(3) { SkeletonCard() } }
        else -> content()
    }
}

/** The same states inside a list, where an empty message can also take the place of the rows. */
internal fun LazyListScope.loadState(loading: Boolean, error: String?, onRetry: () -> Unit, empty: (@Composable () -> Unit)?) {
    when {
        error != null -> item(key = "load-state") { LoadFailure(error, onRetry) }
        loading -> items(3) { SkeletonCard() }
        empty != null -> item(key = "load-state") { empty() }
    }
}

/** Progress drawn over the top edge of the content, so nothing below it moves. */
@Composable internal fun BusyBar(busy: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        content()
        if (busy) LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
    }
}

/** Why the control above or below it is disabled. */
@Composable internal fun DisabledReason(text: String?) {
    if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun shimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val offset by transition.animateFloat(0f, 1200f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "shimmer-offset")
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
    return Brush.linearGradient(listOf(base, highlight, base), start = Offset(offset - 400f, 0f), end = Offset(offset, 0f))
}

/** Loading placeholder shaped like a list card. */
@Composable fun SkeletonCard(modifier: Modifier = Modifier) {
    val brush = shimmerBrush()
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(96.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(brush))
            Box(Modifier.fillMaxWidth(.8f).height(20.dp).clip(RoundedCornerShape(8.dp)).background(brush))
            Box(Modifier.fillMaxWidth(.5f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(brush))
        }
    }
}
