package org.munassiq.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Semantic color families shared by pills and banners. */
enum class Tone { Neutral, Info, Success, Warning, Error }

@Composable fun toneContainer(tone: Tone): Color = when (tone) {
    Tone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh
    Tone.Info -> MaterialTheme.colorScheme.secondaryContainer
    Tone.Success -> if (LocalCatalogDark.current) Color(0xFF174E35) else Color(0xFFD8F4E0)
    Tone.Warning -> if (LocalCatalogDark.current) Color(0xFF503300) else Color(0xFFFFE9C0)
    Tone.Error -> MaterialTheme.colorScheme.errorContainer
}

@Composable fun toneContent(tone: Tone): Color = when (tone) {
    Tone.Neutral -> MaterialTheme.colorScheme.onSurface
    Tone.Info -> MaterialTheme.colorScheme.onSecondaryContainer
    Tone.Success -> if (LocalCatalogDark.current) Color(0xFFB7F1CC) else Color(0xFF0C462C)
    Tone.Warning -> if (LocalCatalogDark.current) Color(0xFFFFDDB0) else Color(0xFF4A2D00)
    Tone.Error -> MaterialTheme.colorScheme.onErrorContainer
}

/** Section title that screen readers announce as a heading. */
@Composable fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
}

/** Small rounded status/metadata label. */
@Composable fun StatusPill(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, glyph: Glyph? = null) {
    val content = toneContent(tone)
    Surface(modifier, shape = RoundedCornerShape(50), color = toneContainer(tone), contentColor = content) {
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
    Surface(modifier.fillMaxWidth().then(announce), shape = RoundedCornerShape(18.dp), color = toneContainer(tone), contentColor = content) {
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

/** Keeps the main action, and anything that explains it, in reach while the content scrolls. */
@Composable internal fun BottomActionBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = CatalogGutter, vertical = CatalogGap),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** Why the control above or below it is disabled. */
@Composable internal fun DisabledReason(text: String?) {
    if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            AppGlyph(glyph, Modifier.padding(8.dp).size(20.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Compact tonal action used in a wrapping row of quick actions. */
@Composable fun QuickAction(glyph: Glyph, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        AppGlyph(glyph, Modifier.size(18.dp), LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CatalogListingActions(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

@Composable
internal fun CatalogSecondaryAction(glyph: Glyph, label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        AppGlyph(glyph, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Full-width primary button that shows progress and ignores taps while busy. */
@Composable fun ProgressButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, destructive: Boolean = false) {
    val colors = if (destructive) androidx.compose.material3.ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
    ) else androidx.compose.material3.ButtonDefaults.buttonColors()
    Button(onClick = onClick, modifier = modifier.heightIn(min = 52.dp), enabled = enabled && !busy, colors = colors) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Titled group of rows on a single rounded surface. */
@Composable fun GroupCard(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title, Modifier.padding(horizontal = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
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

@Composable
internal fun CatalogConfirmation(
    title: String, message: String, action: String, onDismiss: () -> Unit,
    destructive: Boolean = false, dismiss: String = stringResource(R.string.cancel),
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = if (destructive) ({ AppGlyph(Glyph.ALERT, Modifier.size(24.dp), color = MaterialTheme.colorScheme.error) }) else null,
        title = { Text(title) }, text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(action, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogDropdown(
    caption: String, value: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.first == value }?.second ?: value
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = current, onValueChange = {}, readOnly = true, maxLines = 2,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
            label = { Text(caption) }, placeholder = { Text(stringResource(R.string.choose)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { (key, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { expanded = false; onSelect(key) })
            }
        }
    }
}

/** Looks like the text fields around it and opens a picker. */
@Composable
internal fun PickerField(
    caption: String, value: String, glyph: Glyph, modifier: Modifier = Modifier, error: String? = null,
    enabled: Boolean = true, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(onClick = onClick, modifier = Modifier.semantics { role = Role.Button }, enabled = enabled,
            shape = MaterialTheme.shapes.extraSmall, color = Color.Transparent,
            border = BorderStroke(1.dp, if (error != null) scheme.error else scheme.outline)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    val quiet = if (error != null) scheme.error else scheme.onSurfaceVariant
                    if (value.isBlank()) Text(caption, style = MaterialTheme.typography.bodyLarge, color = quiet)
                    else {
                        Text(caption, style = MaterialTheme.typography.bodySmall, color = quiet)
                        Text(value, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                    }
                }
                AppGlyph(glyph, Modifier.size(22.dp), scheme.onSurfaceVariant)
            }
        }
        if (error != null) Text(error, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = scheme.error)
    }
}

@Composable
internal fun PasswordVisibility(visible: Boolean, onToggle: () -> Unit) {
    val action = stringResource(if (visible) R.string.hide_password else R.string.show_password)
    IconButton(onClick = onToggle, modifier = Modifier.semantics { contentDescription = action }) {
        AppGlyph(if (visible) Glyph.EYE_OFF else Glyph.EYE, Modifier.size(24.dp))
    }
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

/** Single choice from a short list; replaces dropdowns when there are only a few options. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun ChoiceChips(options: List<Pair<String, String>>, selected: String, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, title) ->
            val isSelected = key == selected
            val icon: (@Composable () -> Unit)? = if (isSelected) ({
                AppGlyph(Glyph.CHECK, Modifier.size(16.dp), MaterialTheme.colorScheme.onSecondaryContainer)
            }) else null
            // Material announces every filter chip as a checkbox; only one of these can be on.
            FilterChip(selected = isSelected, onClick = { onSelect(key) }, label = { Text(title) }, leadingIcon = icon,
                modifier = Modifier.semantics { role = Role.RadioButton })
        }
    }
}

/** Multiple choice from a list of options. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun MultiChoiceChips(options: List<Pair<String, String>>, selected: Set<String>, modifier: Modifier = Modifier, onToggle: (String, Boolean) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, title) ->
            val isSelected = key in selected
            val icon: (@Composable () -> Unit)? = if (isSelected) ({
                AppGlyph(Glyph.CHECK, Modifier.size(16.dp), MaterialTheme.colorScheme.onSecondaryContainer)
            }) else null
            FilterChip(selected = isSelected, onClick = { onToggle(key, !isSelected) }, label = { Text(title) }, leadingIcon = icon)
        }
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
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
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
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(96.dp).height(22.dp).clip(RoundedCornerShape(11.dp)).background(brush))
            Box(Modifier.fillMaxWidth(.8f).height(20.dp).clip(RoundedCornerShape(8.dp)).background(brush))
            Box(Modifier.fillMaxWidth(.5f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(brush))
        }
    }
}
