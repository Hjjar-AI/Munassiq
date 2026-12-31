package org.munassiq.app.telegram

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.util.UUID

/** The rota, readable exports, and for the super admin also recovery and categories. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminSettings(scope: SettingsScope, current: Snapshot, onRota: () -> Unit, onMove: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val model = scope.model
    val workspace = scope.workspace
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.saveCatalog(uri, false)
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) model.saveCatalog(uri, true)
    }
    fun ask(message: Int, action: Int, destructive: Boolean = false, run: () -> Unit) =
        scope.ask(TelegramPrompt(context.getString(message), context.getString(action), destructive, run))
    GroupCard(title = stringResource(R.string.tg_rota)) {
        if (scope.owner) ActionRow(Glyph.CLOCK, stringResource(R.string.tg_rota), onClick = onRota)
        GroupCardBody { WeeklySchedule(current, model.now()) }
    }
    GroupCard(title = stringResource(R.string.tg_exports)) {
        ActionRow(Glyph.DOWNLOAD, stringResource(R.string.import_catalog), reason = busyReason(scope.view), onClick = onImport)
        GroupCardBody {
            Text(stringResource(R.string.tg_export_plaintext))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = scope.idle, onClick = { json.launch("munassiq-catalog.json") }) { Text(stringResource(R.string.tg_export_json)) }
                OutlinedButton(enabled = scope.idle, onClick = { csv.launch("munassiq-listings.csv") }) { Text(stringResource(R.string.tg_export_csv)) }
            }
        }
    }
    if (!scope.owner) return
    GroupCard(title = stringResource(R.string.tg_catalog_categories)) { CategorySettings(scope, current) }
    GroupCard(title = stringResource(R.string.tg_recovery)) {
        // Nothing can be repaired while a publication is unresolved.
        val waiting = if (workspace.attempt != null || workspace.move != null) stringResource(R.string.tg_uncertain) else busyReason(scope.view)
        ActionRow(Glyph.BACKWARD, stringResource(R.string.tg_restore), reason = when {
            current.parent == null -> stringResource(R.string.tg_nothing_to_restore)
            else -> scope.publishReason ?: busyReason(scope.view)
        }) { ask(R.string.tg_restore_question, R.string.tg_restore) { model.execute { session.restore() } } }
        if (!scope.view.demo) {
            RowDivider()
            ActionRow(Glyph.EVENTS, stringResource(R.string.tg_repair_pin), reason = waiting) {
                ask(R.string.tg_repair_pin_question, R.string.tg_repair_pin) { model.execute { session.repairPin(false) } }
            }
            RowDivider()
            ActionRow(Glyph.ALERT, stringResource(R.string.tg_replace_pin), destructive = true, reason = waiting) {
                ask(R.string.tg_replace_pin_question, R.string.tg_replace_pin, true) { model.execute { session.repairPin(true) } }
            }
            RowDivider()
            ActionRow(Glyph.COPY, stringResource(R.string.tg_move_catalog),
                reason = if (workspace.move != null) stringResource(R.string.tg_move_blocks_draft) else busyReason(scope.view), onClick = onMove)
        }
    }
}

/** Categories belong to the shared catalog, so every change here is published. */
@Composable
private fun CategorySettings(scope: SettingsScope, snapshot: Snapshot) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    val ready = scope.publishReason == null && scope.idle
    val caption = stringResource(R.string.tg_category_name)
    fun save(categories: List<Category>) = scope.model.execute { session.publishCategories(snapshot.id, categories) }
    fun publish(categories: List<Category>, after: () -> Unit = {}) {
        val warning = if (snapshot.schema < catalogSchema) "\n" + context.getString(R.string.tg_confirm_updated) else ""
        scope.ask(TelegramPrompt(context.getString(R.string.tg_publish_category) + warning, context.getString(R.string.tg_publish)) {
            save(categories)
            after()
        })
    }
    snapshot.categories.forEachIndexed { index, category ->
        if (index > 0) RowDivider()
        NameRow(category.name, ready, onRename = { renaming = category.id }) {
            scope.ask(TelegramPrompt(context.getString(R.string.tg_remove_category), context.getString(R.string.tg_remove), true) {
                save(snapshot.categories - category)
            })
        }
    }
    GroupCardBody {
        CatalogField(caption, name, { name = it })
        OutlinedButton(enabled = ready && name.trim().length in 1..100, onClick = {
            publish(snapshot.categories + Category(UUID.randomUUID().toString(), name.trim())) { name = "" }
        }) { Text(stringResource(R.string.tg_add_category)) }
        DisabledReason(scope.publishReason)
    }
    snapshot.categories.firstOrNull { it.id == renaming }?.let { category ->
        RenameDialog(stringResource(R.string.tg_rename_category), caption, category.name, { renaming = null }) { changed ->
            renaming = null
            publish(snapshot.categories.map { if (it.id == category.id) it.copy(name = changed) else it })
        }
    }
}
