package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.munassiq.app.R

private data class Followed(val kind: String, val id: Long, val name: String)

@Composable
internal fun FollowsScreen(model: AppViewModel, state: UiState, ask: (Confirmation) -> Unit) {
    val arabic = isArabic()
    val data = state.data as? JSONObject
    var entries by remember { mutableStateOf<List<Followed>?>(null) }
    val organizer = label("organizer")
    val category = label("categories")
    LaunchedEffect(state.loads, arabic) {
        if (!state.loaded) return@LaunchedEffect
        fun ids(key: String) = data?.optJSONArray(key)?.let { array -> (0 until array.length()).map { array.optLong(it) } }.orEmpty()
        val categories = runCatching { model.reference("categories") }.getOrDefault(emptyList())
        entries = ids("organizer_ids").map { id ->
            Followed("organizers", id, runCatching { (model.lookup("organizers/$id/") as JSONObject).text("name") }.getOrDefault("").ifBlank { organizer })
        } + ids("category_ids").map { id ->
            Followed("categories", id, localName(categories.firstOrNull { it.optLong("id") == id }, arabic).ifBlank { category })
        }
    }
    val unfollow = label("unfollow")
    val shown = entries.orEmpty()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = CatalogGutter), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
        loadState(state.waiting || state.loadError == null && entries == null, state.loadError, { model.refresh() },
            if (shown.isEmpty()) ({ EmptyState(Glyph.STAR, stringResource(R.string.empty_follows), body = stringResource(R.string.empty_follows_hint)) }) else null)
        items(shown, key = { it.kind + it.id }) { entry ->
            CatalogCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (entry.kind == "organizers") Avatar(entry.name, size = 44.dp)
                    else Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        AppGlyph(Glyph.TAG, Modifier.padding(10.dp).size(24.dp), MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(entry.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = {
                        ask(Confirmation(unfollow, entry.name) { model.act("me/follows/${entry.kind}/${entry.id}/", "DELETE") })
                    }) { Text(unfollow) }
                }
            }
        }
    }
}
