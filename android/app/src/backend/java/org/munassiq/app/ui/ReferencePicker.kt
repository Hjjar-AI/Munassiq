package org.munassiq.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.munassiq.app.R

private fun referenceName(row: JSONObject, arabic: Boolean): String =
    row.optJSONObject("payload")?.text("name") ?: localName(row, arabic)

/** A city or venue by name. Tapping it opens a search over all of them. */
@Composable fun ReferencePicker(
    model: AppViewModel, caption: String, value: String, path: String,
    optional: Boolean = false, none: String = label("none"), onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val arabic = isArabic()
    val names = remember { mutableStateMapOf<String, String>() }
    var open by rememberSaveable { mutableStateOf(false) }
    var error by remember(value) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // There are over ten thousand places, so a saved one is rarely on the first page. Ask for it by its number.
    LaunchedEffect(value, attempt) {
        if (value.isBlank() || value in names) return@LaunchedEffect
        error = null
        try {
            val saved = model.lookup(if (path.startsWith("cities/")) "cities/?id=$value" else "services/?ids=$value")
            rows(saved).firstOrNull()?.let { names[value] = referenceName(it, arabic) }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = localizedError(context, failure)
        }
    }
    PickerField(caption, if (value.isNotBlank()) names[value] ?: value else if (optional) none else "", Glyph.SEARCH, error = error) { open = true }
    if (error != null) TextButton(onClick = { attempt++ }) { Text(label("retry")) }
    if (open) ReferenceSheet(model, caption, value, path, none.takeIf { optional }, { open = false }) { id, name ->
        if (id.isNotBlank()) names[id] = name
        onSelect(id)
        open = false
    }
}

/** Uses the actual API page contract, including the city X-Next-Page header adapted by ApiClient. */
@Composable private fun ReferenceSheet(
    model: AppViewModel, caption: String, value: String, path: String, none: String?, onClose: () -> Unit, onSelect: (String, String) -> Unit
) {
    val context = LocalContext.current
    val arabic = isArabic()
    var query by rememberSaveable { mutableStateOf("") }
    var entries by remember(query) { mutableStateOf(emptyList<JSONObject>()) }
    var page by remember(query) { mutableIntStateOf(1) }
    var next by remember(query) { mutableStateOf<Int?>(null) }
    var busy by remember(query) { mutableStateOf(true) }
    var error by remember(query) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(path, query, page, attempt) {
        busy = true; error = null
        try {
            if (query.isNotEmpty()) delay(300)
            val separator = if ('?' in path) "&" else "?"
            val result = model.lookup(path + separator + "q=${Uri.encode(query)}&page=$page")
            entries = (if (page == 1) rows(result) else entries + rows(result)).distinctBy { it.optLong("id") }
            next = (result as? JSONObject)?.optInt("next_page", 0)?.takeIf { it > page }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = localizedError(context, failure)
        } finally { busy = false }
    }
    SearchSheet(caption, query, { query = it }, onClose) {
        if (none != null && query.isBlank()) item(key = "none") {
            ActionRow(if (value.isBlank()) Glyph.CHECK else Glyph.CLOSE, none, trailing = {}) { onSelect("", none) }
        }
        items(entries, key = { it.optLong("id") }) { row ->
            val id = row.optLong("id").toString()
            val name = referenceName(row, arabic)
            // Many towns share a name, so say which district and region each one is in.
            val detail = row.optJSONObject("payload")?.text("address")
                ?: listOf("district", "region").map { row.text(it + if (arabic) "_ar" else "_en") }.filter(String::isNotBlank).distinct().joinToString(" · ")
            ActionRow(if (id == value) Glyph.CHECK else Glyph.MAP, name, subtitle = detail.takeIf(String::isNotBlank), trailing = {}) { onSelect(id, name) }
        }
        if (busy) item(key = "busy") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { message -> item(key = "error") { LoadFailure(message, { attempt++ }) } }
        next?.let { following ->
            if (!busy) item(key = "more") { TextButton(onClick = { page = following }) { Text(label("load_more")) } }
        }
        if (!busy && error == null && entries.isEmpty()) item(key = "empty") { Text(label("empty")) }
        if (path.startsWith("cities/")) item(key = "credit") {
            Text(stringResource(R.string.map_credits_geonames), style = MaterialTheme.typography.labelSmall)
        }
    }
}
