package org.munassiq.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import org.munassiq.app.R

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
