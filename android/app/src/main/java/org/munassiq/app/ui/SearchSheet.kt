package org.munassiq.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.munassiq.app.R
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** A list too long for a menu: search at the top, results below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchSheet(
    title: String, query: String, onQuery: (String) -> Unit, onClose: () -> Unit, results: LazyListScope.() -> Unit
) {
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().imePadding().padding(CatalogGutter), verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
            SectionHeader(title)
            CatalogSearch(query) { onQuery(it) }
            LazyColumn(Modifier.heightIn(max = 380.dp), content = results)
        }
    }
}

/** Arabic calls Damascus time by name; other zones use the device's own name for them. */
@Composable
internal fun zoneLabel(id: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (id) {
        "Asia/Damascus" -> stringResource(R.string.map_location_zone)
        "UTC", "Etc/UTC" -> technicalText("UTC")
        else -> runCatching { ZoneId.of(id).getDisplayName(java.time.format.TextStyle.FULL, locale) }.getOrDefault(technicalText(id))
    }
}

internal class ZoneChoice(val id: String, val place: String, val offset: String) {
    private val words = zoneSearchKey("$place ${id.replace('_', ' ')} $offset")
    fun matches(query: String) = zoneSearchKey(query).split(' ').all { it in words }
}

private fun zoneSearchKey(value: String) = value.lowercase(Locale.ROOT).replace(Regex("[أإآ]"), "ا").replace('ة', 'ه').trim()

/** One entry per place, named in the app's language, from west to east. */
private fun zoneChoices(locale: Locale): List<ZoneChoice> {
    val names = android.icu.text.TimeZoneNames.getInstance(locale)
    val now = Instant.now()
    // The no-argument overload exists since API 14; the filtered one (and its
    // SystemTimeZoneType argument) needs API 28, which would crash on API 24-27.
    return android.icu.util.TimeZone.getAvailableIDs()
        .mapNotNull { id -> runCatching { id to zoneRules(id).rules.getOffset(now) }.getOrNull() }
        .sortedWith(compareBy<Pair<String, ZoneOffset>> { it.second.totalSeconds }.thenBy { it.first })
        .map { (id, offset) ->
            val place = names.getExemplarLocationName(id) ?: id.substringAfterLast('/').replace('_', ' ')
            ZoneChoice(id, place, "GMT" + offset.id.takeIf { it != "Z" }.orEmpty())
        }
}

/** Time zones by place name, so nobody has to type Asia/Damascus. The usual choices come first. */
@Composable
internal fun ZonePicker(caption: String, value: String, error: String? = null, onSelect: (String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(caption, if (value.isBlank()) "" else "${zoneLabel(value)} · ${technicalText(value)}", Glyph.GLOBE, error = error) { open = true }
    if (!open) return
    var query by rememberSaveable { mutableStateOf("") }
    var zones by remember(locale) { mutableStateOf(emptyList<ZoneChoice>()) }
    LaunchedEffect(locale) { zones = withContext(Dispatchers.Default) { zoneChoices(locale) } }
    val usual = listOf("Asia/Damascus", ZoneId.systemDefault().id, value)
    val shown = if (query.isBlank()) zones.sortedBy { zone -> usual.indexOf(zone.id).let { if (it < 0) usual.size else it } }
        else zones.filter { it.matches(query) }
    SearchSheet(caption, query, { query = it }, { open = false }) {
        items(shown, key = { it.id }) { zone ->
            ActionRow(if (zone.id == value) Glyph.CHECK else Glyph.CLOCK, zone.place, subtitle = technicalText("${zone.id} · ${zone.offset}"),
                trailing = {}) {
                onSelect(zone.id)
                open = false
            }
        }
        if (shown.isEmpty() && zones.isNotEmpty()) item { Text(stringResource(R.string.empty)) }
    }
}
