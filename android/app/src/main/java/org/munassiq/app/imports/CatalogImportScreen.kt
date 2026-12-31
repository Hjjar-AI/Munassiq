package org.munassiq.app.imports

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.munassiq.app.R
import org.munassiq.app.ui.*

private val importLabels = listOf(
    R.string.import_kind, R.string.title, R.string.description, R.string.address, R.string.starts_at,
    R.string.import_end, R.string.speaker_name, R.string.topic, R.string.phone, R.string.online_url,
    R.string.registration_url, R.string.latitude, R.string.longitude, R.string.import_service_type, R.string.import_source_url
)
private val importFieldLabels = catalogImportFields.zip(importLabels).toMap()

@Composable
internal fun CatalogImportScreen(
    existing: List<CatalogImportName>,
    checkShared: (suspend (List<CatalogImportRow>) -> Set<Int>)? = null,
    onSave: suspend (List<CatalogImportRow>) -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(emptyList<CatalogImportRow>()) }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    var editing by remember { mutableStateOf<CatalogImportRow?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var duplicates by remember { mutableStateOf(emptySet<Int>()) }
    var remoteUnavailable by remember { mutableStateOf(false) }
    var checkedRows by remember { mutableStateOf(emptyList<CatalogImportRow>()) }
    var confirmDuplicates by remember { mutableStateOf(false) }
    val checking = rows != checkedRows
    val currentCheck = rememberUpdatedState(checkShared)
    LaunchedEffect(rows, existing) {
        val candidateRows = rows
        val names = candidateRows.map { it.number to CatalogImportName(it.kind, it.title) }
        val local = withContext(Dispatchers.Default) {
            names.filter { (number, name) ->
                existing.any { similarCatalogImportNames(name, it) } ||
                    names.any { (other, value) -> other != number && similarCatalogImportNames(name, value) }
            }.map { it.first }.toSet()
        }
        remoteUnavailable = false
        duplicates = local
        if (names.isNotEmpty()) {
            try {
                duplicates = local + currentCheck.value?.invoke(candidateRows).orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                remoteUnavailable = true
            }
        }
        checkedRows = candidateRows
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            error = null
            busy = true
            try {
                val imported = withContext(Dispatchers.IO) { readCatalogImport(context, uri) }
                rows = imported
                selected = imported.filter { it.problems().isEmpty() }.map { it.number }.toSet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = R.string.import_file_error
            } finally { busy = false }
        }
    }
    fun saveSelected() {
        scope.launch {
            busy = true
            error = null
            try {
                onSave(rows.filter { it.number in selected && it.problems().isEmpty() })
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = R.string.import_save_error
            } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(CatalogGutter),
            verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            item {
                Text(stringResource(R.string.import_help))
                OutlinedButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(stringResource(R.string.import_choose_file))
                }
            }
            error?.takeUnless { it == R.string.import_save_error }?.let { problem ->
                item { InlineBanner(stringResource(problem), Tone.Error, live = true) }
            }
            if (checking) item { Text(stringResource(R.string.import_checking_names)) }
            if (remoteUnavailable) item { InlineBanner(stringResource(R.string.import_names_unavailable), Tone.Warning) }
            items(rows, key = { it.number }) { row ->
                val invalid = row.problems()
                CatalogCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(row.number in selected, onCheckedChange = { enabled ->
                            selected = if (enabled) selected + row.number else selected - row.number
                        }, enabled = invalid.isEmpty() && !busy)
                        Column(Modifier.weight(1f)) {
                            Text(row.title.ifBlank { stringResource(R.string.import_row, row.number) }, style = MaterialTheme.typography.titleMedium)
                            val label = when (row.kind) {
                                "event" -> stringResource(R.string.event_kind)
                                "service" -> stringResource(R.string.service_kind)
                                else -> ""
                            }
                            val summary = listOf(label, row["location"], row["starts_at"]).filter(String::isNotBlank).joinToString(" · ")
                            if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(enabled = !busy, onClick = { editing = row }) { Text(stringResource(R.string.edit)) }
                    }
                    if (row.number in duplicates) InlineBanner(stringResource(R.string.import_similar_name), Tone.Warning)
                    if (invalid.isNotEmpty()) {
                        val fields = invalid.map { stringResource(importFieldLabels.getValue(it)) }.joinToString(", ")
                        Text(stringResource(R.string.import_fix_fields, fields), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (rows.isNotEmpty()) BottomActionBar {
            if (error == R.string.import_save_error) InlineBanner(stringResource(R.string.import_save_error), Tone.Error, live = true)
            ProgressButton(stringResource(R.string.import_save_selected), modifier = Modifier.fillMaxWidth(),
                enabled = selected.isNotEmpty() && !checking, busy = busy, onClick = {
                    if (selected.any(duplicates::contains)) confirmDuplicates = true else saveSelected()
                })
        }
    }
    if (confirmDuplicates) {
        CatalogConfirmation(
            stringResource(R.string.import_similar_names_title),
            stringResource(R.string.import_confirm_similar),
            stringResource(R.string.import_save_selected),
            onDismiss = { confirmDuplicates = false }
        ) {
            confirmDuplicates = false
            saveSelected()
        }
    }
    editing?.let { row ->
        CatalogImportEditDialog(row, onDismiss = { editing = null }, onApply = { edited ->
            rows = rows.map { if (it.number == edited.number) edited else it }
            if (edited.problems().isNotEmpty()) selected = selected - edited.number
            editing = null
        })
    }
}

@Composable
private fun CatalogImportEditDialog(
    row: CatalogImportRow, onDismiss: () -> Unit, onApply: (CatalogImportRow) -> Unit
) {
    var fields by remember(row) { mutableStateOf(row.fields) }
    val problems = row.copy(fields = fields).problems()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_row, row.number)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChips(listOf("event" to stringResource(R.string.event_kind), "service" to stringResource(R.string.service_kind)),
                    row.copy(fields = fields).kind) { fields = fields + ("kind" to it) }
                for (field in catalogImportFields.drop(1)) {
                    CatalogField(stringResource(importFieldLabels.getValue(field)), fields[field].orEmpty(),
                        { fields = fields + (field to it.take(4000)) }, singleLine = field != "description",
                        error = stringResource(R.string.import_invalid_value).takeIf { field in problems })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(row.copy(fields = fields.mapValues { it.value.trim() })) }) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
