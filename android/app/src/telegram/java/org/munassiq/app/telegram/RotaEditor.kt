package org.munassiq.app.telegram

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.UUID

internal data class RotaDraft(val base: String, val editors: List<Editor>, val rota: Rota, val dirty: Boolean = false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RotaEditor(model: TelegramModel, snapshot: Snapshot, now: Instant, canWrite: Boolean,
                        ask: (TelegramPrompt) -> Unit, onSave: (String, List<Editor>, Rota) -> Unit) {
    val draft = model.rotaDraft ?: return
    val schedule = draft.rota
    val editors = draft.editors
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val today = now.atZone(catalogZone).toLocalDate()
    val first = DayOfWeek.SATURDAY
    var weekday by rememberSaveable { mutableStateOf(first.name) }
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    var chooseDate by rememberSaveable { mutableStateOf(false) }
    var dateDialog by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val date = runCatching { LocalDate.parse(dateText) }.getOrNull()
    val day = DayOfWeek.valueOf(weekday)
    val current = if (chooseDate) date?.let { schedule.overrides[it] }.orEmpty() else schedule.weekly[day].orEmpty()
    val names = listOf(ownerId to stringResource(R.string.tg_owner)) + editors.map { it.id to it.name }
    fun edit(rota: Rota = schedule, newEditors: List<Editor> = editors) {
        invalid = false
        model.rotaDraft = draft.copy(rota = rota, editors = newEditors, dirty = true)
    }
    fun setSlots(slots: List<Slot>) {
        if (chooseDate) {
            if (date != null) edit(schedule.copy(overrides = schedule.overrides + (date to slots)))
        } else edit(schedule.copy(weekly = schedule.weekly + (day to slots)))
    }
    val stale = snapshot.id != draft.base
    if (stale) {
        InlineBanner(stringResource(R.string.tg_rota_changed), Tone.Warning)
        Text(stringResource(R.string.tg_admins) + " · " + snapshot.editors.joinToString { it.name })
        WeeklySchedule(snapshot)
        OutlinedButton(onClick = {
            ask(TelegramPrompt(context.getString(R.string.tg_rota_rebase_question), context.getString(R.string.tg_reapply)) {
                model.rotaDraft = draft.copy(base = snapshot.id)
            })
        }) { Text(stringResource(R.string.tg_reapply)) }
    }
    SectionHeader(stringResource(R.string.tg_rota))
    Text(stringResource(R.string.tg_rota_hint))
    ChoiceChips(listOf("weekly" to stringResource(R.string.tg_weekly), "dated" to stringResource(R.string.tg_dated)),
        if (chooseDate) "dated" else "weekly") { chooseDate = it == "dated" }
    if (chooseDate) {
        val existing = schedule.overrides.keys.sorted()
        if (existing.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_dated), existing.map { it.toString() to it.toString() }, dateText) { dateText = it }
        OutlinedButton(onClick = { dateDialog = true }) {
            Text(stringResource(R.string.tg_override_date) + " · " + dateText)
        }
        if (dateDialog) CatalogDateDialog(date ?: today, { dateDialog = false }) {
            dateText = it.toString(); dateDialog = false
        }
        if (date != null) {
            if (date !in schedule.overrides) {
                OutlinedButton(onClick = { setSlots(schedule.weekly[date.dayOfWeek].orEmpty()) }) { Text(stringResource(R.string.tg_copy_day)) }
                TextButton(onClick = { setSlots(emptyList()) }) { Text(stringResource(R.string.tg_block_day)) }
            } else TextButton(onClick = { edit(schedule.copy(overrides = schedule.overrides - date)) }) {
                Text(stringResource(R.string.tg_remove_override))
            }
        }
    } else ChoiceChips((0L..6L).map(first::plus).map { it.name to it.getDisplayName(TextStyle.SHORT, locale) }, weekday) { weekday = it }

    if (!chooseDate || date != null && date in schedule.overrides) {
        val tone = MaterialTheme.colorScheme
        val timeline = stringResource(R.string.tg_timeline)
        Canvas(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = timeline }) {
            drawRect(tone.surfaceContainerHigh)
            for (slot in current.filter { it.start >= 0 && it.end <= minutesPerDay && it.start < it.end }) {
                val begin = size.width * slot.start / minutesPerDay
                val span = size.width * (slot.end - slot.start) / minutesPerDay
                drawRect(if (slot.editor == ownerId) tone.primary else tone.tertiary, Offset(begin, 0f), Size(span, size.height))
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("00:00"); Text("12:00"); Text("24:00")
            }
        }
        current.forEachIndexed { index, slot ->
            CatalogCard {
                fun update(value: Slot) = setSlots(current.toMutableList().apply { set(index, value) })
                TelegramChoice(stringResource(R.string.tg_admin_name), names, slot.editor) { update(slot.copy(editor = it)) }
                CatalogTimeRange(start = { modifier ->
                    CatalogTimeButton(stringResource(R.string.tg_start_hour), slot.start, modifier, halfHour = true) {
                        update(slot.copy(start = it))
                    }
                }, end = { modifier ->
                    CatalogTimeButton(stringResource(R.string.tg_end_hour), slot.end, modifier, halfHour = true, endOfDay = true) {
                        update(slot.copy(end = it))
                    }
                })
                TextButton(onClick = { setSlots(current.filterIndexed { position, _ -> position != index }) }) {
                    Text(stringResource(R.string.tg_remove))
                }
            }
        }
        OutlinedButton(enabled = current.size < 48, onClick = {
            val free = (0 until minutesPerDay step 30).firstOrNull { minute -> current.none { minute < it.end && minute + 30 > it.start } }
            if (free != null) setSlots(current + Slot(ownerId, free, free + 30)) else invalid = true
        }) { Text(stringResource(R.string.tg_add_slot)) }
        if (current.isEmpty()) OutlinedButton(onClick = { setSlots(listOf(hourSlot(ownerId, 0, 24))) }) {
            Text(stringResource(R.string.tg_full_day))
        }
    }
    SectionHeader(stringResource(R.string.tg_admins))
    for (editor in editors) CatalogCard {
        Text(editor.name)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { renameId = editor.id; newName = editor.name }) { Text(stringResource(R.string.edit)) }
            TextButton(onClick = {
                ask(TelegramPrompt(context.getString(R.string.tg_remove_admin_warning), context.getString(R.string.tg_remove), true) {
                    edit(schedule.copy(weekly = schedule.weekly.mapValues { (_, slots) -> slots.filter { it.editor != editor.id } },
                        overrides = schedule.overrides.mapValues { (_, slots) -> slots.filter { it.editor != editor.id } }),
                        editors.filter { it.id != editor.id })
                })
            }) { Text(stringResource(R.string.tg_remove), color = MaterialTheme.colorScheme.error) }
        }
    }
    CatalogField(stringResource(R.string.tg_admin_name), newName, { newName = it })
    OutlinedButton(enabled = newName.trim().length in 1..100 && (renameId != null || editors.size < 60), onClick = {
        val id = renameId
        edit(newEditors = if (id == null) editors + Editor(UUID.randomUUID().toString(), newName.trim()) else
            editors.map { if (it.id == id) it.copy(name = newName.trim()) else it })
        newName = ""; renameId = null
    }) { Text(stringResource(if (renameId == null) R.string.tg_add_admin else R.string.tg_rename_admin)) }
    if (invalid) InlineBanner(stringResource(R.string.tg_rota_invalid), Tone.Error)
    if (!canWrite) Text(stringResource(R.string.tg_turn_required), style = MaterialTheme.typography.bodySmall)
    ProgressButton(stringResource(R.string.tg_publish_rota), enabled = canWrite && !stale && draft.dirty, onClick = {
        val expired = schedule.overrides.keys.count { it < today }
        var proposed = schedule.copy(overrides = schedule.overrides.filterKeys { it >= today })
        val preserve = proposed.active(now) != snapshot.rota.active(now)
        if (preserve) proposed = proposed.copy(overrides = proposed.overrides +
            (today to (snapshot.rota.overrides[today] ?: snapshot.rota.weekly[today.dayOfWeek].orEmpty())))
        invalid = runCatching { proposed.validate(editors) }.isFailure
        if (!invalid) {
            val removed = snapshot.editors.any { old -> editors.none { it.id == old.id } }
            val message = buildList {
                add(context.getString(R.string.tg_publish_rota_question))
                if (removed) add(context.getString(R.string.tg_remove_admin_warning))
                if (expired > 0) add(context.resources.getQuantityString(R.plurals.tg_expired_overrides, expired, expired))
                if (preserve) add(context.getString(R.string.tg_preserve_today))
                if (snapshot.schema < catalogSchema && snapshot.copy(rota = proposed).schema == catalogSchema)
                    add(context.getString(R.string.tg_confirm_updated))
            }.joinToString("\n\n")
            ask(TelegramPrompt(message, context.getString(R.string.tg_publish)) { onSave(draft.base, editors, proposed) })
        }
    })
}
