package org.munassiq.app.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import org.munassiq.app.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.temporal.TemporalAccessor
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogDateDialog(initial: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        yearRange = minOf(1900, initial.year)..maxOf(2100, initial.year)
    )
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate())
                }
            }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatalogTimeDialog(initial: LocalTime, onClose: () -> Unit, halfHour: Boolean = false, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.choose_time)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TimePicker(state = state)
                if (halfHour) Text(stringResource(R.string.half_hour_steps))
            }
        },
        confirmButton = {
            TextButton(enabled = !halfHour || state.minute % 30 == 0, onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Keep the form's existing string representation at the boundary. */
@Composable
internal fun CatalogDateTimeField(
    caption: String, value: String, initial: LocalDateTime, display: String, beforeTyping: String,
    error: String? = null, onManual: (String) -> Unit, onPick: (LocalDateTime) -> Unit
) {
    var dateOpen by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var manual by rememberSaveable { mutableStateOf(false) }
    Column {
        if (manual) {
            CatalogField(caption, value, onManual, ltr = true, example = beforeTyping, error = error,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii))
        } else {
            OutlinedButton(onClick = { dateOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (display.isBlank()) caption else "$caption · $display", Modifier.weight(1f))
                AppGlyph("events")
            }
            if (error != null) Text(error, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        }
        TextButton(onClick = { manual = !manual }) {
            Text(stringResource(if (manual) R.string.choose_date_time else R.string.type_manually))
        }
    }
    if (dateOpen) CatalogDateDialog(initial.toLocalDate(), { dateOpen = false }) {
        dateOpen = false
        day = it.toString()
    }
    day?.let { selected ->
        CatalogTimeDialog(initial.toLocalTime(), { day = null }) {
            day = null
            onPick(LocalDateTime.of(LocalDate.parse(selected), it))
        }
    }
}

@Composable
internal fun CatalogTimeButton(
    caption: String, minutes: Int, modifier: Modifier = Modifier,
    halfHour: Boolean = false, endOfDay: Boolean = false, onPick: (Int) -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val time = LocalTime.ofSecondOfDay(minutes.coerceIn(0, 1439).toLong() * 60)
    val display = if (minutes == 1440) "24:00" else DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).format(time)
    Column(modifier) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$caption · ${technicalText(display)}")
        }
        if (endOfDay && minutes != 1440) TextButton(onClick = { onPick(1440) }) { Text("24:00") }
    }
    if (open) CatalogTimeDialog(time, { open = false }, halfHour = halfHour) {
        open = false
        onPick(it.hour * 60 + it.minute)
    }
}

@Composable
internal fun CatalogTimeRange(start: @Composable (Modifier) -> Unit, end: @Composable (Modifier) -> Unit) {
    val configuration = LocalConfiguration.current
    if (configuration.fontScale >= 1.4f && configuration.screenWidthDp < 440) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            start(Modifier.fillMaxWidth())
            end(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(CatalogGap)) {
            start(Modifier.weight(1f))
            end(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun CatalogScheduleDay(
    title: String, summary: String, expanded: Boolean, onToggle: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val state = stringResource(if (expanded) R.string.schedule_expanded else R.string.schedule_collapsed)
    ActionRow("clock", title, Modifier.semantics { stateDescription = state }, subtitle = summary, trailing = {
        AppGlyph("chevron_down", Modifier.size(18.dp).rotate(if (expanded) 180f else 0f))
    }, onClick = onToggle)
    if (expanded) GroupCardBody(content)
}

internal fun catalogDateTime(value: TemporalAccessor, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale).withDecimalStyle(DecimalStyle.STANDARD).format(value)

internal fun catalogHijri(date: LocalDate, locale: Locale): String = runCatching {
    DateTimeFormatter.ofPattern("d MMM yyyy G", locale).withDecimalStyle(DecimalStyle.STANDARD)
        .format(HijrahDate.from(date))
}.getOrDefault("")
