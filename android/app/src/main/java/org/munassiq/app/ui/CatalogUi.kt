package org.munassiq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun CatalogCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
fun CatalogDetailTitle(kind: String, title: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppGlyph(kind, Modifier.size(28.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
fun CatalogSearch(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(query, onChange, label = { Text(label("search")) }, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp), singleLine = true)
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
