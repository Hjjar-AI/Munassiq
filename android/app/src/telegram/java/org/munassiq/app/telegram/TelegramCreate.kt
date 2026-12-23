package org.munassiq.app.telegram

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import org.munassiq.app.R
import org.munassiq.app.ui.*

/** Starts a catalog in a new Telegram group, optionally from an exported one. */
@Composable
internal fun TelegramCreate(model: TelegramModel, view: TelegramView, importing: Boolean, onSuccess: () -> Unit) {
    if (view.demo) {
        Button(enabled = !view.busy, onClick = { model.execute(onSuccess) { create("", "") } }) { Text(stringResource(R.string.tg_create)) }
        return
    }
    var group by rememberSaveable { mutableStateOf("") }
    var imported by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) imported = it }
    LaunchedEffect(model.detectedGroups) {
        model.detectedGroups.singleOrNull()?.let { discovered -> if (group.isBlank()) group = discovered.toString() }
    }
    SectionHeader(stringResource(R.string.tg_group_setup))
    GroupCard {
        GroupCardBody {
            listOf(R.string.tg_setup_group_instruction, R.string.tg_setup_bot_instruction,
                R.string.tg_setup_permissions_instruction).forEach {
                InfoLine(Glyph.CHECK, stringResource(it))
            }
            var help by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { help = !help }) { Text(stringResource(R.string.tg_setup_help)) }
            if (help) {
                Text(stringResource(R.string.tg_setup_hint))
                Text(stringResource(R.string.tg_detect_hint))
            }
        }
    }
    OutlinedButton(enabled = !view.busy, onClick = { picker.launch(arrayOf("application/json", "application/octet-stream")) }) {
        Text(stringResource(if (imported == null) R.string.tg_import_catalog else R.string.tg_change_import))
    }
    if (imported != null) InlineBanner(stringResource(R.string.tg_import_notice), Tone.Info, onDismiss = { imported = null },
        dismissDescription = stringResource(R.string.close))
    SecretField(stringResource(R.string.tg_token), model.enrollmentToken, {
        model.enrollmentToken = it
        model.detectedGroups = emptyList()
    }, password = false)
    CatalogField(stringResource(R.string.tg_group), group, { group = it }, ltr = true,
        example = stringResource(R.string.tg_group_example), keyboard = KeyboardOptions(keyboardType = KeyboardType.Ascii))
    OutlinedButton(enabled = !view.busy && model.enrollmentToken.isNotBlank(), onClick = { model.discover(model.enrollmentToken) }) {
        Text(stringResource(R.string.tg_detect_group))
    }
    Text(stringResource(R.string.tg_detect_hint), style = MaterialTheme.typography.bodySmall)
    if (model.detectedGroups.isNotEmpty()) TelegramChoice(stringResource(R.string.tg_detected_groups),
        model.detectedGroups.map { it.toString() to it.toString() }, group) { group = it }
    val ready = model.enrollmentToken.isNotBlank() && group.asciiDigits().toLongOrNull()?.let { it < 0 } == true &&
        (!importing || imported != null) && view.workspace.move == null
    ProgressButton(stringResource(if (imported != null) R.string.tg_import_catalog else R.string.tg_create), onClick = {
        val token = model.enrollmentToken
        val id = group.asciiDigits()
        model.enrollmentToken = ""
        model.detectedGroups = emptyList()
        val uri = imported
        if (uri == null) model.execute(onSuccess) { create(token, id) }
        else model.openCatalog(uri, token, id, onSuccess)
    }, enabled = ready, busy = view.busy)
}
