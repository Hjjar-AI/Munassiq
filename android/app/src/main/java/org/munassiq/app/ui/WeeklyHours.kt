package org.munassiq.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Minutes after midnight. A range that runs past midnight ends earlier than it starts. */
internal data class DayHours(val start: Int, val end: Int)

/** Both apps show and edit the week from Saturday to Friday. */
internal val catalogWeek: List<DayOfWeek> = (0L..6L).map { DayOfWeek.SATURDAY.plus(it) }

internal fun clockMinutes(value: Int): String = "%02d:%02d".format(Locale.ROOT, value / 60, value % 60)

/** The next range worth offering: a full working day first, then up to two hours that are still free. */
internal fun nextHours(ranges: List<DayHours>, endOfDay: Boolean): DayHours? {
    if (ranges.isEmpty()) return DayHours(9 * 60, 17 * 60)
    if (ranges.size >= 12) return null
    val taken = ranges.map { if (it.end <= it.start) it.copy(end = it.end + 1440) else it }
    val free = ((9 * 60 until 1440 step 30) + (0 until 9 * 60 step 30)).firstOrNull { minute ->
        taken.none { minute < it.end && minute + 30 > it.start }
    } ?: return null
    val limit = taken.map(DayHours::start).filter { it > free }.minOrNull() ?: if (endOfDay) 1440 else 1439
    return DayHours(free, minOf(free + 120, limit))
}

@Composable
private fun hoursText(ranges: List<DayHours>, separator: String): String {
    val context = LocalContext.current
    return if (ranges.isEmpty()) stringResource(R.string.closed_day) else ranges.sortedBy(DayHours::start).joinToString(separator) {
        context.getString(R.string.time_range, catalogMinuteClock(context, it.start), catalogMinuteClock(context, it.end))
    }
}

/** Opening hours with closed days included and today in bold. */
@Composable
internal fun WeeklyHoursTable(hours: Map<DayOfWeek, List<DayHours>>, today: DayOfWeek) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (day in catalogWeek) {
            val name = day.getDisplayName(TextStyle.FULL, locale)
            val style = if (day == today) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
            val highlight = if (day == today) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small) else Modifier
            Row(Modifier.fillMaxWidth().then(highlight).padding(horizontal = 6.dp, vertical = 3.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(CatalogGap)) {
                Text(if (day == today) "$name · ${stringResource(R.string.today)}" else name, Modifier.weight(1f), style = style)
                Text(hoursText(hours[day].orEmpty(), "\n"), Modifier.weight(1.3f), style = style)
            }
        }
    }
}

/** Add, change, remove or copy each day's ranges. [endOfDay] allows a range to end at 24:00. */
@Composable
internal fun WeeklyHoursEditor(
    hours: Map<DayOfWeek, List<DayHours>>, endOfDay: Boolean, title: String? = null,
    onChange: (Map<DayOfWeek, List<DayHours>>) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val separator = if (locale.language == "ar") "، " else ", "
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var copying by rememberSaveable { mutableStateOf<String?>(null) }
    GroupCard(title = title) {
        for ((position, day) in catalogWeek.withIndex()) key(day) {
            if (position > 0) RowDivider()
            val ranges = hours[day].orEmpty()
            val expanded = editing == day.name
            CatalogScheduleDay(day.getDisplayName(TextStyle.FULL, locale), hoursText(ranges, separator), expanded,
                onToggle = { editing = if (expanded) null else day.name }) {
                ranges.forEachIndexed { index, range ->
                    fun replace(value: DayHours) =
                        onChange(hours + (day to ranges.mapIndexed { place, old -> if (place == index) value else old }))
                    CatalogTimeRange(start = { modifier ->
                        CatalogTimeButton(stringResource(R.string.from), range.start, modifier) { replace(range.copy(start = it)) }
                    }, end = { modifier ->
                        CatalogTimeButton(stringResource(R.string.until), range.end, modifier, endOfDay = endOfDay) { replace(range.copy(end = it)) }
                    })
                    TextButton(onClick = { onChange(hours + (day to ranges.filterIndexed { place, _ -> place != index })) }) {
                        Text(stringResource(R.string.remove_time_range))
                    }
                }
                val next = nextHours(ranges, endOfDay)
                if (next != null) OutlinedButton(onClick = { onChange(hours + (day to ranges + next)) }) {
                    Text(stringResource(R.string.add_time_range))
                }
                if (ranges.isNotEmpty()) TextButton(onClick = { copying = day.name }) { Text(stringResource(R.string.copy_hours)) }
            }
        }
    }
    copying?.let { name ->
        val source = DayOfWeek.valueOf(name)
        var selected by remember(name) { mutableStateOf(emptySet<String>()) }
        AlertDialog(onDismissRequest = { copying = null },
            title = { Text(stringResource(R.string.copy_hours)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
                    Text(stringResource(R.string.copy_hours_replace))
                    MultiChoiceChips(catalogWeek.filter { it != source }.map { it.name to it.getDisplayName(TextStyle.FULL, locale) },
                        selected) { item, enabled -> selected = if (enabled) selected + item else selected - item }
                }
            },
            confirmButton = {
                TextButton(enabled = selected.isNotEmpty(), onClick = {
                    onChange(hours + selected.associate { DayOfWeek.valueOf(it) to hours[source].orEmpty() })
                    copying = null
                }) { Text(stringResource(R.string.confirm)) }
            }, dismissButton = { TextButton(onClick = { copying = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
