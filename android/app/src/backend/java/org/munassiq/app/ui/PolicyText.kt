package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.munassiq.app.R

/** The terms and the privacy policy as (title, text) in the app's language. */
@Composable
private fun policies(row: JSONObject?): List<Pair<String, String>> {
    val language = if (isArabic()) "ar" else "en"
    return listOf(label("terms_title") to row?.text("terms_$language").orEmpty(), label("privacy_title") to row?.text("privacy_$language").orEmpty())
        .filter { it.second.isNotBlank() }
}

@Composable
internal fun PoliciesScreen(row: JSONObject?) {
    val sections = policies(row)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = CatalogGutter), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
        for ((title, text) in sections) item {
            CatalogCard {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (sections.isEmpty()) item { EmptyState(Glyph.POLICIES, label("empty")) }
    }
}

/** At sign-up both texts start closed, so the form itself is what people see first. */
@Composable
internal fun PolicyLinks(row: JSONObject) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    GroupCard {
        policies(row).forEachIndexed { index, (title, text) ->
            if (index > 0) RowDivider()
            val expanded = open == title
            val description = stringResource(if (expanded) R.string.schedule_expanded else R.string.schedule_collapsed)
            ActionRow(Glyph.POLICIES, title, Modifier.semantics { stateDescription = description }, trailing = {
                AppGlyph(Glyph.CHEVRON_DOWN, Modifier.size(18.dp).rotate(if (expanded) 180f else 0f))
            }) { open = if (expanded) null else title }
            if (expanded) GroupCardBody { Text(text, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
