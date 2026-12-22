package org.munassiq.app.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.munassiq.app.R

/** What a list is filtered by. The list's own address holds it, so the controls always match what is on screen. */
internal data class BrowseFilters(
    val query: String = "", val country: String = "", val city: String = "", val category: String = "",
    val sort: String = "name", val currency: String = "", val archive: Boolean = false, val openNow: Boolean = false
) {
    /** How many of the hidden controls are in use. */
    val count: Int get() = listOf(country, city, category, currency).count(String::isNotBlank) + listOf(archive, openNow).count { it }
    /** What to search for. The draft itself keeps the space after a word, or a second word could not be typed. */
    val tidy: BrowseFilters get() = copy(query = query.trim())

    fun path(kind: String): String {
        val address = Uri.Builder()
        for ((key, value) in listOf("q" to query, "sort" to sort, "country" to country, "city" to city, "category" to category,
            "currency" to currency, "archive" to (if (archive) "true" else ""), "open_now" to (if (openNow) "true" else "")))
            if (value.isNotBlank()) address.appendQueryParameter(key, value)
        return "$kind/?" + address.build().encodedQuery
    }

    companion object {
        fun of(path: String, kind: String): BrowseFilters {
            val address = Uri.parse(path)
            fun value(key: String) = address.getQueryParameter(key).orEmpty()
            return BrowseFilters(value("q"), value("country"), value("city"), value("category"),
                value("sort").ifBlank { if (kind == "events") "date" else "name" }, value("currency"),
                value("archive") == "true", value("open_now") == "true")
        }
    }
}

/** Search and one filter button in a single row, so the first result stays near the top. */
@Composable
internal fun FilterBar(
    model: AppViewModel, kind: String, filters: BrowseFilters, applied: BrowseFilters, references: Map<String, List<JSONObject>>,
    onChange: (BrowseFilters) -> Unit, onApply: () -> Unit, onClear: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val arabic = isArabic()
    val all = label("all")
    fun choices(name: String) = references[name].orEmpty().map { it.optLong("id").toString() to localName(it, arabic) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CatalogSearch(filters.query, Modifier.weight(1f), onSearch = onApply) { onChange(filters.copy(query = it)) }
            val toggle = label(if (expanded) "hide_filters" else "advanced_filters")
            BadgedBox(badge = { if (applied.count > 0) Badge { Text(applied.count.toString()) } }) {
                FilledTonalIconButton(onClick = { expanded = !expanded }, modifier = Modifier.semantics { contentDescription = toggle }) {
                    AppGlyph(Glyph.FILTER, Modifier.size(20.dp))
                }
            }
        }
        AnimatedVisibility(expanded) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
                    CatalogDropdown(label("country_id"), filters.country, listOf("" to all) + choices("countries")) { onChange(filters.copy(country = it, city = "")) }
                    ReferencePicker(model, label("city_id"), filters.city, "cities/" + (if (filters.country.isBlank()) "" else "?country=${filters.country}"), true) { onChange(filters.copy(city = it)) }
                    CatalogDropdown(label("category_ids"), filters.category, listOf("" to all) + choices("categories")) { onChange(filters.copy(category = it)) }
                    CatalogDropdown(label("sort"), filters.sort, (if (kind == "events") listOf("date", "name") else listOf("name", "price")).map { it to label(it) }) { sort ->
                        // The server can compare prices only within one currency.
                        val currency = if (sort == "price" && filters.currency.isBlank()) choices("currencies").firstOrNull()?.first.orEmpty() else filters.currency
                        onChange(filters.copy(sort = sort, currency = currency))
                    }
                    if (kind == "services") {
                        val byPrice = filters.sort == "price"
                        CatalogDropdown(label("currency_id"), filters.currency, (if (byPrice) emptyList() else listOf("" to all)) + choices("currencies")) { onChange(filters.copy(currency = it)) }
                        if (byPrice) DisabledReason(stringResource(R.string.price_sort_note))
                        ToggleRow(label("open_now"), filters.openNow) { onChange(filters.copy(openNow = it)) }
                    } else ToggleRow(label("archive"), filters.archive) { onChange(filters.copy(archive = it)) }
                }
            }
        }
        if (filters.tidy != applied) Button(onClick = onApply, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = filters.sort != "price" || filters.currency.isNotBlank()) { Text(label("apply_filters")) }
        else if (applied != BrowseFilters.of("", kind)) TextButton(onClick = onClear) { Text(stringResource(R.string.clear_filters)) }
    }
}
