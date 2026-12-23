package org.munassiq.app.telegram

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.Instant

@Composable
internal fun TelegramChoice(caption: String, choices: List<Pair<String, String>>, selected: String, select: (String) -> Unit) {
    if (choices.size <= 4 && choices.all { it.second.length <= 18 }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(caption, style = MaterialTheme.typography.labelLarge)
            ChoiceChips(choices, selected, onSelect = select)
        }
    } else CatalogDropdown(caption, selected, choices, select)
}

/** Leaves out times that have already passed for an event that begins at [start]. */
@Composable
internal fun TelegramReminderChoice(caption: String, minutes: Int?, start: Instant? = null, now: Instant = Instant.now(), select: (Int?) -> Unit) =
    ReminderPicker(caption, stringResource(R.string.tg_disabled), telegramReminderOffsets, minutes, start, now, describe = { offset ->
        when (offset) {
            60 -> stringResource(R.string.tg_one_hour_before)
            1440 -> stringResource(R.string.tg_one_day_before)
            else -> pluralStringResource(R.plurals.tg_reminder_minutes, offset, offset)
        }
    }, onSelect = select)

/** For rows that would otherwise ignore a tap while something else is running. */
@Composable
internal fun busyReason(view: TelegramView): String? = if (view.busy) stringResource(R.string.tg_work_in_progress) else null

/** Renames where the tap was, with the field ready to type in and a way to cancel. */
@Composable
internal fun RenameDialog(title: String, caption: String, name: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    val focus = remember { FocusRequester() }
    val changed = text.trim()
    AlertDialog(onDismissRequest = onClose, title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text(caption) }, singleLine = true)
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(enabled = changed.length in 1..100 && changed != name, onClick = { onSave(changed) }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } })
}
