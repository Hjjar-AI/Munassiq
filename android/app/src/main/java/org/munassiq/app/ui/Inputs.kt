package org.munassiq.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.menuAnchor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import org.munassiq.app.R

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
