package org.munassiq.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.munassiq.app.R

/** Section title that screen readers announce as a heading. */
@Composable fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
}

/** Keeps the main action, and anything that explains it, in reach while the content scrolls. */
@Composable internal fun BottomActionBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = CatalogGutter, vertical = CatalogGap),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Metadata with a leading glyph. */
@Composable fun InfoLine(glyph: Glyph, text: String, modifier: Modifier = Modifier, maxLines: Int = 3) {
    Row(modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppGlyph(glyph, Modifier.padding(top = 4.dp).size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Long text that starts short. */
@Composable internal fun ExpandableText(text: String, limit: Int = 420) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val long = text.length > limit
    SelectionContainer {
        Text(if (long && !expanded) text.take(limit).trimEnd() + "…" else text, style = MaterialTheme.typography.bodyLarge)
    }
    if (long) TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) R.string.read_less else R.string.read_more))
    }
}

/** Labelled value row for detail groups. */
@Composable fun InfoRow(glyph: Glyph, caption: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val tap = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Row(modifier.fillMaxWidth().then(tap).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer) {
            AppGlyph(glyph, Modifier.padding(8.dp).size(20.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Titled group of rows on a single rounded surface. */
@Composable fun GroupCard(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title, Modifier.padding(horizontal = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Column(content = content)
        }
    }
}

@Composable
fun GroupCardBody(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(CatalogGutter),
        verticalArrangement = Arrangement.spacedBy(CatalogGap), content = content)
}

@Composable fun RowDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
}

/** Tappable row for a GroupCard: glyph, title, optional subtitle and a trailing chevron. A [reason] disables the row and says why. */
@Composable fun ActionRow(
    glyph: Glyph, title: String, modifier: Modifier = Modifier, subtitle: String? = null, destructive: Boolean = false,
    reason: String? = null, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (reason != null) scheme.onSurfaceVariant else if (destructive) scheme.error else scheme.primary
    val ink = if (reason != null) scheme.onSurfaceVariant else if (destructive) scheme.error else scheme.onSurface
    val note = reason ?: subtitle
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = reason == null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AppGlyph(glyph, Modifier.size(22.dp), tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = ink)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (trailing != null) trailing()
        else if (reason == null) AppGlyph(Glyph.FORWARD, Modifier.size(18.dp), scheme.onSurfaceVariant)
    }
}

/** Whole-row switch: the label and the switch share one touch target and one accessibility node. */
@Composable fun ToggleRow(title: String, checked: Boolean, modifier: Modifier = Modifier, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable fun Avatar(name: String, modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val initial = name.trim().firstOrNull()?.toString()
    Surface(modifier.size(size), shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
        Box(contentAlignment = Alignment.Center) {
            if (initial == null) AppGlyph(Glyph.USER, Modifier.size(size / 2), MaterialTheme.colorScheme.onPrimary)
            else Text(initial.uppercase(), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable fun StatTile(value: String, caption: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
