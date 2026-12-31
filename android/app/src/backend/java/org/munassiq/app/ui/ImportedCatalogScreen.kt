package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import org.munassiq.app.imports.CatalogImportName
import org.munassiq.app.imports.CatalogImportScreen

internal fun importedCatalogScreen() = Screen("", "imported_drafts", "imported_drafts")
private fun catalogFileScreen() = Screen("", "import_catalog", "import_catalog")

@Composable
internal fun ImportedCatalogScreen(model: AppViewModel, state: UiState, ask: (Confirmation) -> Unit) {
    val user = state.user
    if (!hasRole(user, "organizer") || user == null) return
    val owner = user.getLong("id")
    var drafts by remember(owner, state.loads) { mutableStateOf(model.importedDrafts.list(owner)) }
    if (state.screen.kind == "import_catalog") {
        CatalogImportScreen(
            existing = remember(drafts) { drafts.map { CatalogImportName(it.row.kind, it.row.title) } },
            checkShared = model::checkImportedNames,
            onSave = { model.saveImportedDrafts(owner, it) },
            onSaved = { model.back(); model.say(R.string.import_drafts_saved) }
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(CatalogGutter),
        verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
        item {
            GroupCard {
                ActionRow(Glyph.DOWNLOAD, stringResource(R.string.import_choose_file)) { model.open(catalogFileScreen()) }
            }
        }
        if (drafts.isEmpty()) item { Text(stringResource(R.string.import_no_drafts)) }
        itemsIndexed(drafts, key = { _, draft -> draft.id }) { _, draft ->
            val row = draft.row
            val title = stringResource(R.string.import_draft_remove)
            val question = stringResource(R.string.import_draft_remove_question)
            GroupCard(title = row.title) {
                ActionRow(Glyph.EDIT, stringResource(R.string.edit),
                    subtitle = stringResource(if (row.kind == "event") R.string.event_kind else R.string.service_kind)) {
                    model.openImportedDraft(owner, draft)
                }
                RowDivider()
                ActionRow(Glyph.TRASH, title, destructive = true) {
                    ask(Confirmation(title, question, destructive = true) {
                        model.importedDrafts.remove(owner, draft.id)
                        drafts = model.importedDrafts.list(owner)
                    })
                }
            }
        }
    }
}
