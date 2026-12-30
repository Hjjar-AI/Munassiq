package org.munassiq.app.telegram

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.UUID

internal data class RotaDraft(
    val project: String, val base: String, val editors: List<Editor>, val rota: Rota, val dirty: Boolean = false
)

/** [reason] says why the rota cannot be published right now, or is null when it can. */
@Composable
internal fun RotaEditor(model: TelegramModel, snapshot: Snapshot, now: Instant, reason: String?, idle: Boolean,
                        ask: (TelegramPrompt) -> Unit, onSave: (String, List<Editor>, Rota) -> Unit) {
    val draft = model.rotaDraft ?: return
    val schedule = draft.rota
    val editors = draft.editors
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val today = now.atZone(catalogZone).toLocalDate()
    var weekday by rememberSaveable { mutableStateOf(DayOfWeek.SATURDAY.name) }
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    var chooseDate by rememberSaveable { mutableStateOf(false) }
    var dateDialog by rememberSaveable { mutableStateOf(false) }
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
        WeeklySchedule(snapshot, now)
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
        if (existing.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_dated),
            existing.map { it.toString() to catalogCalendarDate(it, locale, weekday = true) }, dateText) { dateText = it }
        PickerField(stringResource(R.string.tg_override_date), date?.let { catalogCalendarDate(it, locale, weekday = true) }.orEmpty(), Glyph.EVENTS) { dateDialog = true }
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
    } else ChoiceChips(catalogWeek.map { it.name to it.getDisplayName(TextStyle.SHORT, locale) }, weekday) { weekday = it }

    if (!chooseDate || date != null && date in schedule.overrides) {
        val showsToday = if (chooseDate) date == today else day == today.dayOfWeek && today !in schedule.overrides
        RotaTimeline(current, editors, now.takeIf { showsToday })
        current.forEachIndexed { index, slot ->
            CatalogCard {
                fun update(value: Slot) = setSlots(current.mapIndexed { position, old -> if (position == index) value else old })
                TelegramChoice(stringResource(R.string.tg_admin_name), names, slot.editor) { update(slot.copy(editor = it)) }
                CatalogTimeRange(start = { modifier ->
                    CatalogTimeButton(stringResource(R.string.from), slot.start, modifier, halfHour = true) { update(slot.copy(start = it)) }
                }, end = { modifier ->
                    CatalogTimeButton(stringResource(R.string.until), slot.end, modifier, halfHour = true, endOfDay = true) { update(slot.copy(end = it)) }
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
    AdminNames(editors, ask, onChange = { edit(newEditors = it) }) { removed ->
        edit(schedule.copy(weekly = schedule.weekly.mapValues { (_, slots) -> slots.filter { it.editor != removed.id } },
            overrides = schedule.overrides.mapValues { (_, slots) -> slots.filter { it.editor != removed.id } }),
            editors.filter { it.id != removed.id })
    }
    if (invalid) InlineBanner(stringResource(R.string.tg_rota_invalid), Tone.Error)
    ProgressButton(stringResource(R.string.tg_publish_rota), busy = !idle, enabled = reason == null && !stale && draft.dirty, onClick = {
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
    DisabledReason(reason ?: stringResource(R.string.tg_no_changes).takeIf { !draft.dirty })
}

/** The people who can hold a turn, with their colours. A name is edited in a dialog, right where it was tapped. */
@Composable
private fun AdminNames(editors: List<Editor>, ask: (TelegramPrompt) -> Unit, onChange: (List<Editor>) -> Unit, onRemove: (Editor) -> Unit) {
    val context = LocalContext.current
    var newName by rememberSaveable { mutableStateOf("") }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    val caption = stringResource(R.string.tg_admin_name)
    SectionHeader(stringResource(R.string.tg_admins))
    if (editors.isNotEmpty()) GroupCard {
        editors.forEachIndexed { index, editor ->
            if (index > 0) RowDivider()
            NameRow(editor.name, onRename = { renaming = editor.id }) {
                ask(TelegramPrompt(context.getString(R.string.tg_remove_admin_warning), context.getString(R.string.tg_remove), true) { onRemove(editor) })
            }
        }
    }
    CatalogField(caption, newName, { newName = it })
    OutlinedButton(enabled = newName.trim().length in 1..100 && editors.size < 60, onClick = {
        onChange(editors + Editor(UUID.randomUUID().toString(), newName.trim()))
        newName = ""
    }) { Text(stringResource(R.string.tg_add_admin)) }
    editors.firstOrNull { it.id == renaming }?.let { editor ->
        RenameDialog(stringResource(R.string.tg_rename_admin), caption, editor.name, { renaming = null }) { name ->
            onChange(editors.map { if (it.id == editor.id) it.copy(name = name) else it })
            renaming = null
        }
    }
}

/** A name with its two actions beside it. */
@Composable
internal fun NameRow(name: String, enabled: Boolean = true, onRename: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
        GlyphAction(Glyph.EDIT, R.string.edit, enabled, onRename)
        GlyphAction(Glyph.TRASH, R.string.tg_remove, enabled, onRemove)
    }
}
