package org.munassiq.app.telegram

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.munassiq.app.R
import org.munassiq.app.ui.*

/** The super admin's own backup, and an invite file for everyone else. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BackupSettings(scope: SettingsScope, current: Snapshot, onRota: () -> Unit) {
    val context = LocalContext.current
    val model = scope.model
    val view = scope.view
    val workspace = scope.workspace
    val needsBackup = scope.needsBackup
    val inviteFields = remember { BringIntoViewRequester() }
    val scrollScope = rememberCoroutineScope()
    var recipient by rememberSaveable { mutableStateOf<String?>(null) }
    var verificationUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var demoBackupVerified by rememberSaveable { mutableStateOf(false) }
    val saveInviteFile: (Uri?) -> Unit = { uri ->
        val password = model.exportPassword
        model.clearExportPassword()
        if (uri != null && (view.demo || password.length in 12..256)) model.saveInvite(uri, recipient, password)
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(telegramInviteMime), saveInviteFile)
    val demoFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), saveInviteFile)
    val verify = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (view.demo) {
            if (uri != null) {
                demoBackupVerified = false
                model.verifyBackup(uri, "", after = { demoBackupVerified = true })
            }
        } else {
            verificationUri = uri
            model.verificationPassword = ""
        }
    }
    fun export(actorId: String?, name: String, share: Boolean) {
        val filename = when {
            view.demo && actorId == ownerId -> "munassiq-demo-backup.json"
            view.demo -> "munassiq-invite-demo.json"
            actorId == ownerId -> "munassiq-owner-backup.mnsq"
            else -> "munassiq-invite-" + name.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }
                .trim().take(48).replace(' ', '-').ifBlank { "reader" } + ".mnsq"
        }
        val callback = {
            recipient = actorId
            if (share) {
                val password = model.exportPassword
                model.clearExportPassword()
                model.shareInvite(filename, actorId, password) { uri ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = telegramInviteMime
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri(filename, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    scope.launch(Intent.createChooser(shareIntent, context.getString(R.string.share)))
                }
            } else if (view.demo) demoFile.launch(filename) else file.launch(filename)
        }
        when {
            view.demo -> callback()
            actorId == ownerId && current.ownerRecoveryHash == null ->
                scope.ask(TelegramPrompt(context.getString(R.string.tg_confirm_updated), context.getString(R.string.tg_owner_backup), run = callback))
            actorId != ownerId -> {
                val warning = listOfNotNull(context.getString(R.string.tg_invite_warning),
                    context.getString(R.string.tg_invite_without_backup).takeIf { needsBackup }).joinToString("\n\n")
                scope.ask(TelegramPrompt(warning, context.getString(if (share) R.string.share else R.string.save), run = callback))
            }
            else -> callback()
        }
    }
    val validPassword = view.demo || model.exportPassword.length in 12..256 && model.exportPassword == model.exportConfirmation
    // Exports are signed off by whoever is on duty, so say when that is before asking for anything else.
    val exportReason = scope.publishReason ?: if (validPassword) null else stringResource(R.string.tg_password_first)
    val ready = exportReason == null && scope.idle
    if (!view.demo) GroupCard(title = stringResource(R.string.tg_setup_checklist)) {
        ActionRow(if (needsBackup) Glyph.LOCK else Glyph.CHECK,
            stringResource(if (needsBackup) R.string.tg_backup_pending else R.string.tg_backup_verified),
            reason = busyReason(view), onClick = { verify.launch(inviteTypes) })
        RowDivider()
        ActionRow(if (current.editors.isEmpty()) Glyph.CLOCK else Glyph.CHECK,
            stringResource(if (current.editors.isEmpty()) R.string.tg_checklist_rota else R.string.tg_rota_has_admins),
            onClick = onRota)
        RowDivider()
        ActionRow(if (workspace.inviteExported) Glyph.CHECK else Glyph.SHARE,
            stringResource(if (workspace.inviteExported) R.string.tg_invite_exported else R.string.tg_checklist_invites)) {
            scrollScope.launch { inviteFields.bringIntoView() }
        }
    }
    GroupCard(title = stringResource(R.string.tg_invites_backup)) {
        GroupCardBody {
            if (view.demo) {
                Text(stringResource(R.string.tg_demo_backup_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = scope.idle, onClick = { export(ownerId, "owner", false) }) {
                    Text(stringResource(R.string.tg_demo_save_backup))
                }
                OutlinedButton(enabled = scope.idle, onClick = { verify.launch(inviteTypes) }) {
                    Text(stringResource(R.string.tg_verify_backup))
                }
                if (demoBackupVerified) StatusPill(stringResource(R.string.tg_demo_backup_verified), tone = Tone.Success)
            } else {
                Box(Modifier.bringIntoViewRequester(inviteFields)) {
                    SecretField(stringResource(R.string.tg_invite_password), model.exportPassword, { model.exportPassword = it })
                }
                SecretField(stringResource(R.string.tg_confirm_password), model.exportConfirmation, { model.exportConfirmation = it })
                if (model.exportConfirmation.isNotEmpty() && model.exportPassword != model.exportConfirmation)
                    Text(stringResource(R.string.tg_password_mismatch), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.tg_owner_backup_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = ready, onClick = { export(ownerId, "owner", false) }) {
                    Text(stringResource(R.string.tg_owner_backup))
                }
                OutlinedButton(enabled = scope.idle, onClick = { verify.launch(inviteTypes) }) { Text(stringResource(R.string.tg_verify_backup)) }
                verificationUri?.let { uri ->
                    SecretField(stringResource(R.string.tg_backup_password), model.verificationPassword, { model.verificationPassword = it })
                    Button(enabled = scope.idle && model.verificationPassword.length in 12..256, onClick = {
                        val password = model.verificationPassword
                        model.verificationPassword = ""
                        verificationUri = null
                        model.verifyBackup(uri, password)
                    }) { Text(stringResource(R.string.tg_verify_backup)) }
                    TextButton(onClick = { verificationUri = null; model.verificationPassword = "" }) { Text(stringResource(R.string.cancel)) }
                }
            }
            RowDivider()
            DisabledReason(exportReason)
            for ((id, name) in listOf(null to stringResource(R.string.tg_reader)) + current.editors.map { it.id to it.name }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = ready, onClick = { export(id, name, false) }, modifier = Modifier.weight(1f, fill = false)) {
                        Text(stringResource(R.string.tg_invite_for, name))
                    }
                    if (!view.demo) GlyphAction(Glyph.SHARE, R.string.share, ready) { export(id, name, true) }
                }
            }
        }
    }
}
