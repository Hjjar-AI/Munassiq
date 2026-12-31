package org.munassiq.app.telegram

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.munassiq.app.R
import org.munassiq.app.ui.*

internal val inviteTypes = arrayOf(telegramInviteMime, "application/json", "application/octet-stream")

@Composable
internal fun SecureTelegramScreen(secure: Boolean) {
    val window = LocalContext.current.activity()?.window
    DisposableEffect(window, secure) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val set = secure && window != null && window.attributes.flags and flag == 0
        if (set) window?.addFlags(flag)
        onDispose { if (set) window?.clearFlags(flag) }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
internal fun SecretField(caption: String, value: String, change: (String) -> Unit, password: Boolean = true) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(value.isEmpty()) { if (value.isEmpty()) visible = false }
    CatalogField(caption, value, change, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
        transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), ltr = true,
        supporting = if (password && value.length < 12) stringResource(R.string.tg_password_progress, value.length) else null,
        trailing = { PasswordVisibility(visible) { visible = !visible } })
}

/** The first screen: open an invite, or start a new catalog. */
@Composable
internal fun TelegramEnrollment(
    model: TelegramModel, view: TelegramView, onCreate: () -> Unit, onDemoJoined: () -> Unit
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        model.invitePassword = ""
        model.inviteUri = it
    }
    GroupCard {
        GroupCardBody {
            Image(painterResource(R.drawable.munassiq_splash_complete), contentDescription = null, modifier = Modifier.size(72.dp))
            Text(stringResource(R.string.tg_welcome_title), style = MaterialTheme.typography.headlineSmall)
            if (!view.demo) Text(stringResource(R.string.tg_join_hint), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (view.demo) {
        for (admin in listOf(false, true)) OutlinedButton(enabled = !view.busy, onClick = {
            model.execute(after = onDemoJoined) { importInvite(sampleInvite(admin), "") }
        }) { Text(stringResource(if (admin) R.string.tg_demo_join_admin else R.string.tg_demo_join_reader)) }
        OutlinedButton(enabled = !view.busy, onClick = { model.execute(after = onDemoJoined) { create("", "") } }) {
            Text(stringResource(R.string.tg_create))
        }
        Button(enabled = !view.busy, onClick = { picker.launch(inviteTypes) }) {
            Text(stringResource(R.string.tg_demo_open_file))
        }
        model.inviteUri?.let { uri ->
            Button(enabled = !view.busy, onClick = { model.openInvite(uri, "", after = onDemoJoined) }) {
                Text(stringResource(R.string.tg_demo_open_selected))
            }
            TextButton(onClick = { model.inviteUri = null }) { Text(stringResource(R.string.cancel)) }
        }
        return
    }
    Button(enabled = !view.busy, onClick = { picker.launch(inviteTypes) }) {
        Text(stringResource(R.string.tg_join_or_recover))
    }
    val uri = model.inviteUri
    if (uri != null) {
        SecretField(stringResource(R.string.tg_invite_password), model.invitePassword, { model.invitePassword = it })
        Button(enabled = !view.busy && model.invitePassword.length in 12..256, onClick = {
            val password = model.invitePassword
            model.invitePassword = ""
            model.openInvite(uri, password)
        }) { Text(stringResource(R.string.tg_join)) }
        TextButton(onClick = { model.inviteUri = null; model.invitePassword = "" }) { Text(stringResource(R.string.cancel)) }
    }
    RowDivider()
    OutlinedButton(enabled = !view.busy, onClick = onCreate) { Text(stringResource(R.string.tg_create)) }
}

/** A successful verification replaces the active workspace. Failed checks leave it connected. */
@Composable
internal fun SwitchCatalogSettings(scope: SettingsScope, onSwitched: () -> Unit) {
    val model = scope.model
    val workspace = scope.workspace
    val reason = when {
        workspace.attempt != null || workspace.move != null -> R.string.tg_uncertain
        scope.needsBackup -> R.string.tg_switch_backup_first
        workspace.drafts.isNotEmpty() || workspace.importedRota != null -> R.string.tg_switch_finish_drafts
        else -> null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            model.inviteUri = uri
            model.invitePassword = ""
        }
    }
    Text(stringResource(R.string.tg_switch_catalog_note))
    if (reason != null) DisabledReason(stringResource(reason))
    Button(enabled = scope.idle && reason == null, onClick = { picker.launch(inviteTypes) }) {
        Text(stringResource(R.string.tg_select_replacement_invite))
    }
    model.inviteUri?.let { uri ->
        SecretField(stringResource(R.string.tg_invite_password), model.invitePassword, { model.invitePassword = it })
        Button(enabled = scope.idle && reason == null && model.invitePassword.length in 12..256, onClick = {
            val password = model.invitePassword
            model.invitePassword = ""
            model.openInvite(uri, password, switching = true, after = onSwitched)
        }) { Text(stringResource(R.string.tg_verify_and_switch)) }
        TextButton(enabled = scope.idle, onClick = { model.inviteUri = null; model.invitePassword = "" }) {
            Text(stringResource(R.string.cancel))
        }
    }
}
