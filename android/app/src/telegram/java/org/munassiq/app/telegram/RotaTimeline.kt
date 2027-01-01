package org.munassiq.app.telegram

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Instant
import java.time.format.TextStyle

// Each colour differs from the one before it in brightness as well as hue, so they stay apart for colour-blind readers too.
private val lightColors = listOf(0xFFC9891A, 0xFF2F43A8, 0xFFDB8FB2, 0xFF47203B, 0xFF7FA8E0, 0xFF55550F, 0xFF58B583, 0xFF1F5FA8).map { Color(it) }
private val darkColors = listOf(0xFF5B63CF, 0xFFE0BE4C, 0xFFA2456B, 0xFFB9CCF5, 0xFF667F24, 0xFFF0A070, 0xFF3D6FA8, 0xFFB79CF0).map { Color(it) }

/** One colour per person, the same on every day. The super admin keeps the app's own colour. */
@Composable
internal fun rotaColors(editors: List<Editor>): Map<String, Color> {
    val palette = if (LocalCatalogDark.current) darkColors else lightColors
    return editors.withIndex().associate { (index, editor) -> editor.id to palette[index % palette.size] } + (ownerId to MaterialTheme.colorScheme.primary)
}

private fun Instant.minuteOfDay(): Int = atZone(catalogZone).let { it.hour * 60 + it.minute }

/** One day from 00:00 to 24:00, left to right in both languages, with a legend and a mark at [now] when it is today. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RotaTimeline(slots: List<Slot>, editors: List<Editor>, now: Instant? = null) {
    val context = LocalContext.current
    val colors = rotaColors(editors)
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.tg_timeline)
    val valid = slots.filter { it.start >= 0 && it.end <= minutesPerDay && it.start < it.end }
    val names = editors.associate { it.id to it.name } + (ownerId to stringResource(R.string.tg_owner))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(32.dp).semantics { contentDescription = description }) {
            val bar = 24.dp.toPx()
            val top = size.height - bar
            val gap = 1.dp.toPx()
            drawRoundRect(scheme.surfaceContainerHighest, Offset(0f, top), Size(size.width, bar), CornerRadius(6.dp.toPx()))
            for (slot in valid) {
                val left = size.width * slot.start / minutesPerDay + gap
                val right = size.width * slot.end / minutesPerDay - gap
                drawRoundRect(colors[slot.editor] ?: scheme.outline, Offset(left, top), Size((right - left).coerceAtLeast(1f), bar), CornerRadius(4.dp.toPx()))
            }
            if (now != null) {
                val x = size.width * now.minuteOfDay() / minutesPerDay
                // A light rim keeps the mark visible on any of the colours.
                drawLine(scheme.surface, Offset(x, 0f), Offset(x, size.height), 5.dp.toPx())
                drawLine(scheme.onSurface, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                drawCircle(scheme.onSurface, 4.dp.toPx(), Offset(x, 4.dp.toPx()))
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (minute in 0..minutesPerDay step 360) {
                    val time = if (minute == minutesPerDay && !uses24HourClock(context)) 0 else minute
                    Text(catalogMinuteClock(context, time), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (id in valid.sortedBy(Slot::start).map(Slot::editor).distinct()) LegendEntry(colors[id] ?: scheme.outline, names[id].orEmpty())
            if (now != null) LegendEntry(scheme.onSurface, stringResource(R.string.tg_now_mark))
        }
    }
}

@Composable
private fun LegendEntry(color: Color, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Text(name, style = MaterialTheme.typography.labelMedium)
    }
}

/** The recurring week, day by day, as a picture and in words. */
@Composable
internal fun WeeklySchedule(snapshot: Snapshot, now: Instant) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        AppGlyph(if (expanded) Glyph.CHEVRON_DOWN else Glyph.FORWARD, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.tg_weekly))
    }
    if (!expanded) return
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val today = now.atZone(catalogZone).toLocalDate()
    val currentDay = today.dayOfWeek
    for (day in catalogWeek) {
        val isToday = day == currentDay
        val slots = (if (isToday) snapshot.rota.slots(today) else snapshot.rota.weekly[day].orEmpty()).sortedBy(Slot::start)
        SectionHeader(day.getDisplayName(TextStyle.FULL, locale))
        if (isToday && today in snapshot.rota.overrides) Text(stringResource(R.string.tg_rota_override))
        RotaTimeline(slots, snapshot.editors, now.takeIf { isToday })
        for (slot in slots) InfoLine(Glyph.CLOCK, context.getString(R.string.time_range, catalogMinuteClock(context, slot.start),
            catalogMinuteClock(context, slot.end)) + " · " + snapshot.editorName(slot.editor).orEmpty())
    }
    for ((date, slots) in snapshot.rota.overrides.toSortedMap()) {
        if (date <= today) continue
        SectionHeader(stringResource(R.string.tg_rota_dated_override, catalogCalendarDate(date, locale, weekday = true)))
        if (slots.isEmpty()) Text(stringResource(R.string.tg_no_turn))
        else RotaTimeline(slots, snapshot.editors)
    }
}
