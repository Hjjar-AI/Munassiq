package org.munassiq.app.telegram

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.CatalogCard
import org.munassiq.app.ui.CatalogField
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.UUID

@Composable
internal fun RotaEditor(
    snapshot: Snapshot,
    canWrite: Boolean,
    onSave: (String, List<Editor>, Rota) -> Unit
) {
    val original = remember { snapshot }
    var editors by remember { mutableStateOf(original.editors) }
    var schedule by remember { mutableStateOf(original.rota) }
    var weekday by remember { mutableStateOf(DayOfWeek.MONDAY) }
    var dateText by remember { mutableStateOf("") }
    var chooseDate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    val date = runCatching { LocalDate.parse(dateText.trim().asciiDigits()) }.getOrNull()
    val locale = LocalContext.current.resources.configuration.locales[0]
    val current = if (chooseDate) date?.let { schedule.overrides[it] }.orEmpty() else schedule.weekly[weekday].orEmpty()
    val names = listOf(ownerId to stringResource(R.string.tg_owner)) + editors.map { it.id to it.name }
    fun setSlots(slots: List<Slot>) {
        if (chooseDate) {
            if (date != null) schedule = schedule.copy(overrides = schedule.overrides + (date to slots))
        } else {
            schedule = schedule.copy(weekly = schedule.weekly + (weekday to slots))
        }
    }

    Text(stringResource(R.string.tg_rota), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.tg_rota_hint))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { chooseDate = false }) { Text(stringResource(R.string.tg_weekly)) }
        TextButton(onClick = { chooseDate = true }) { Text(stringResource(R.string.tg_dated)) }
    }
    if (chooseDate) {
        val existing = schedule.overrides.keys.sorted()
        if (existing.isNotEmpty()) OptionMenu(stringResource(R.string.tg_dated), existing.map { it.toString() to it.toString() }) {
            dateText = it
        }
        CatalogField(stringResource(R.string.tg_override_date), dateText, { dateText = it })
        if (date != null) {
            if (date !in schedule.overrides) {
                OutlinedButton(onClick = { setSlots(schedule.weekly[date.dayOfWeek].orEmpty()) }) {
                    Text(stringResource(R.string.tg_copy_day))
                }
                TextButton(onClick = { setSlots(emptyList()) }) { Text(stringResource(R.string.tg_block_day)) }
            } else {
                TextButton(onClick = { schedule = schedule.copy(overrides = schedule.overrides - date) }) {
                    Text(stringResource(R.string.tg_remove_override))
                }
            }
        }
    } else {
        OptionMenu(weekday.getDisplayName(TextStyle.FULL, locale),
            DayOfWeek.values().map { it.name to it.getDisplayName(TextStyle.FULL, locale) }) { weekday = DayOfWeek.valueOf(it) }
    }
    if (!chooseDate || date != null && date in schedule.overrides) {
        current.forEachIndexed { index, slot ->
            CatalogCard {
                fun update(value: Slot) = setSlots(current.toMutableList().apply { set(index, value) })
                OptionMenu(names.firstOrNull { it.first == slot.editor }?.second.orEmpty(), names) { update(slot.copy(editor = it)) }
                HourField(stringResource(R.string.tg_start_hour), slot.start) { update(slot.copy(start = it)) }
                HourField(stringResource(R.string.tg_end_hour), slot.end) { update(slot.copy(end = it)) }
                TextButton(onClick = { setSlots(current.filterIndexed { position, _ -> position != index }) }) {
                    Text(stringResource(R.string.tg_remove))
                }
            }
        }
        OutlinedButton(enabled = current.size < 24, onClick = {
            val free = (0..23).firstOrNull { hour -> current.none { hour >= it.start && hour < it.end } }
            if (free != null) setSlots(current + Slot(ownerId, free, free + 1)) else invalid = true
        }) { Text(stringResource(R.string.tg_add_slot)) }
        if (current.isEmpty()) OutlinedButton(onClick = { setSlots(listOf(Slot(ownerId, 0, 24))) }) {
            Text(stringResource(R.string.tg_full_day))
        }
    }
    Text(stringResource(R.string.tg_admins), style = MaterialTheme.typography.titleMedium)
    for (editor in editors) {
        CatalogCard {
            Text(editor.name)
            TextButton(onClick = {
                editors = editors.filter { it.id != editor.id }
                schedule = schedule.copy(
                    weekly = schedule.weekly.mapValues { (_, slots) -> slots.filter { it.editor != editor.id } },
                    overrides = schedule.overrides.mapValues { (_, slots) -> slots.filter { it.editor != editor.id } }
                )
            }) { Text(stringResource(R.string.tg_remove)) }
        }
    }
    CatalogField(stringResource(R.string.tg_admin_name), newName, { newName = it })
    OutlinedButton(enabled = newName.isNotBlank() && newName.trim().length <= 100 && editors.size < 60, onClick = {
        editors = editors + Editor(UUID.randomUUID().toString(), newName.trim())
        newName = ""
    }) { Text(stringResource(R.string.tg_add_admin)) }
    if (invalid) Text(stringResource(R.string.tg_rota_invalid), color = MaterialTheme.colorScheme.error)
    Button(enabled = canWrite, onClick = {
        invalid = runCatching { schedule.validate(editors) }.isFailure
        if (!invalid) onSave(original.id, editors, schedule)
    }) { Text(stringResource(R.string.tg_publish_rota)) }
}

@Composable
private fun OptionMenu(caption: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        OutlinedButton(onClick = { open = true }) { Text(caption) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for ((value, label) in choices) {
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onSelect(value) })
            }
        }
    }
}

@Composable
private fun HourField(caption: String, value: Int, onChange: (Int) -> Unit) {
    var display by remember { mutableStateOf(value.takeIf { it >= 0 }?.toString().orEmpty()) }
    LaunchedEffect(value) {
        if ((display.asciiDigits().toIntOrNull() ?: -1) != value) display = value.takeIf { it >= 0 }?.toString().orEmpty()
    }
    CatalogField(caption, display, { input ->
        val normalized = input.asciiDigits()
        if (normalized.length <= 2 && normalized.all { it in '0'..'9' }) {
            display = input
            onChange(normalized.toIntOrNull() ?: -1)
        }
    }, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
}

private fun String.asciiDigits() = map { char ->
    val digit = Character.digit(char, 10)
    if (digit >= 0) ('0'.code + digit).toChar() else char
}.joinToString("")
