package org.munassiq.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Rounded list/detail card. Pass [onClick] to make the whole card tappable. */
@Composable
fun CatalogCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val body: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
    if (onClick == null) Card(modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border, content = body)
    else Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border, content = body)
}

/** Tonal title card at the top of detail screens; [extra] can hold pills or other metadata. */
@Composable
fun CatalogDetailTitle(kind: String, title: String, extra: @Composable () -> Unit = {}) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppGlyph(kind, Modifier.size(28.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            extra()
        }
    }
}

@Composable
fun CatalogSearch(query: String, onChange: (String) -> Unit) {
    val clear = label("clear_search")
    val trailing: (@Composable () -> Unit)? = if (query.isNotEmpty()) ({
        IconButton(onClick = { onChange("") }) {
            AppGlyph("close", Modifier.size(18.dp).semantics { contentDescription = clear }, MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) else null
    OutlinedTextField(query, onChange, label = { Text(label("search")) }, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp), singleLine = true,
        leadingIcon = { AppGlyph("search", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface))
}

@Composable
fun CatalogField(
    caption: String, value: String, onChange: (String) -> Unit, singleLine: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    transformation: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(value, onChange, label = { Text(caption) }, modifier = Modifier.fillMaxWidth(),
        singleLine = singleLine, keyboardOptions = keyboard, visualTransformation = transformation)
}
