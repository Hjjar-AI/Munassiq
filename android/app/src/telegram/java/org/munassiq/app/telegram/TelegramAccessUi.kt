package org.munassiq.app.telegram

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.launch
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import org.munassiq.app.ui.*
import java.time.DayOfWeek
import java.util.UUID

private val inviteTypes = arrayOf(telegramInviteMime, "application/json", "application/octet-stream")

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
private fun SecretField(caption: String, value: String, change: (String) -> Unit, password: Boolean = true) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(value.isEmpty()) { if (value.isEmpty()) visible = false }
    CatalogField(caption, value, change, keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
        transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), ltr = true,
        supporting = if (password && value.length < 12) stringResource(R.string.tg_password_progress, value.length) else null,
        trailing = { PasswordVisibility(visible) { visible = !visible } })
}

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
            Image(painterResource(R.drawable.ic_app), contentDescription = null, modifier = Modifier.size(44.dp))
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
            TextButton(onClick = { model.inviteUri = null }) { Text(stringResource(R.string.tg_cancel)) }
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
        TextButton(onClick = { model.inviteUri = null; model.invitePassword = "" }) { Text(stringResource(R.string.tg_cancel)) }
    }
    RowDivider()
    OutlinedButton(enabled = !view.busy, onClick = onCreate) { Text(stringResource(R.string.tg_create)) }
}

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
                InfoLine("check", stringResource(it))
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

internal enum class AccessSection(val title: Int, val glyph: String) {
    APPEARANCE(R.string.tg_settings_appearance, "theme"),
    NOTIFICATIONS(R.string.tg_settings_notifications, "bell"),
    ADMIN(R.string.tg_admin_tools, "clock"),
    BACKUP(R.string.tg_invites_backup, "lock"),
    SUPPORT(R.string.tg_settings_support, "info")
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TelegramAccess(
    model: TelegramModel, view: TelegramView, owner: Boolean, onDuty: Boolean, themePreference: String,
    preferences: TelegramPreferences, preferenceVersion: Int, section: AccessSection?,
    onSection: (AccessSection) -> Unit, onPreference: () -> Unit, onLanguage: (String) -> Unit,
    onTheme: (String) -> Unit, onRota: () -> Unit, onMove: () -> Unit, onReset: () -> Unit,
    ask: (TelegramPrompt) -> Unit, copy: (String) -> Unit, open: (String) -> Unit, launch: (Intent) -> Unit
) {
    val context = LocalContext.current
    val language = LocalConfiguration.current.locales[0].language
    val workspace = view.workspace
    val current = workspace.published
    val actor = workspace.connection?.actor
    val editor = owner || current?.editors?.any { it.id == actor } == true
    val needsBackup = owner && workspace.ownerRecovery?.verified != true
    if (section == null) {
        if (current != null) {
            GroupCard(stringResource(R.string.tg_your_role)) {
                GroupCardBody {
                    val role = current.editorName(actor) ?: stringResource(R.string.tg_reader)
                    Row(horizontalArrangement = Arrangement.spacedBy(CatalogGap)) {
                        Avatar(role, size = 38.dp)
                        StatusPill(role)
                    }
                }
            }
        }
        GroupCard {
            val available = AccessSection.entries.filter {
                when (it) {
                    AccessSection.NOTIFICATIONS -> current != null
                    AccessSection.ADMIN -> editor && current != null
                    AccessSection.BACKUP -> owner && current != null
                    else -> true
                }
            }
            available.forEachIndexed { index, item ->
                if (index > 0) RowDivider()
                ActionRow(item.glyph, stringResource(item.title)) { onSection(item) }
            }
        }
        return
    }
    val exportTitle = stringResource(R.string.share)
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
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.saveCatalog(uri, false)
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) model.saveCatalog(uri, true)
    }
    fun prompt(message: Int, action: Int, destructive: Boolean = false, callback: () -> Unit) =
        ask(TelegramPrompt(context.getString(message), context.getString(action), destructive, callback))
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
                    launch(Intent.createChooser(shareIntent, exportTitle))
                }
            } else if (view.demo) demoFile.launch(filename) else file.launch(filename)
        }
        when {
            view.demo -> callback()
            actorId == ownerId && current?.ownerRecoveryHash == null -> prompt(R.string.tg_confirm_updated, R.string.tg_owner_backup, callback = callback)
            actorId != ownerId -> {
                val warning = listOfNotNull(
                    context.getString(R.string.tg_invite_warning),
                    context.getString(R.string.tg_invite_without_backup).takeIf { needsBackup }
                ).joinToString("\n\n")
                ask(TelegramPrompt(warning, context.getString(if (share) R.string.share else R.string.save),
                    run = callback))
            }
            else -> callback()
        }
    }
    if (section == AccessSection.APPEARANCE) {
        GroupCard(stringResource(R.string.tg_appearance)) {
            GroupCardBody {
                SectionHeader(stringResource(R.string.language))
                ChoiceChips(listOf("ar" to "العربية", "en" to "English"), language, onSelect = { if (language != it) onLanguage(it) })
                SectionHeader(stringResource(R.string.tg_theme))
                CatalogThemeChoices(themePreference, onSelect = onTheme)
            }
            RowDivider()
            val appearance = remember(preferenceVersion) { preferences.dynamicColor to preferences.hijri }
            if (Build.VERSION.SDK_INT >= 31) ToggleRow(stringResource(R.string.tg_dynamic_color), appearance.first) {
                preferences.dynamicColor = it; onPreference()
            }
            ToggleRow(stringResource(R.string.tg_hijri), appearance.second) { preferences.hijri = it; onPreference() }
        }
        GroupCard(stringResource(R.string.tg_catalog_preferences)) {
            val archive = remember(preferenceVersion) { preferences.archiveDelay to preferences.archiveVisible }
            GroupCardBody { TelegramChoice(stringResource(R.string.tg_archive_timing), listOf("-1" to stringResource(R.string.tg_archive_immediate),
                "0" to stringResource(R.string.tg_archive_midnight)) + (1..7).map { it.toString() to pluralStringResource(R.plurals.tg_archive_days, it, it) },
                archive.first.toString()) { preferences.archiveDelay = it.toInt(); onPreference() } }
            ToggleRow(stringResource(R.string.tg_archive_visible), archive.second) { preferences.archiveVisible = it; onPreference() }
        }
    }
    if (current != null && section == AccessSection.NOTIFICATIONS) {
        AlertPreferences(current, preferences, preferenceVersion, view.demo, launch, onPreference)
    }
    if (editor && current != null && section == AccessSection.ADMIN) {
        GroupCard(stringResource(R.string.tg_admin_tools)) {
            if (owner) ActionRow("clock", stringResource(R.string.tg_rota), onClick = onRota)
            GroupCardBody {
                WeeklySchedule(current)
                Text(stringResource(R.string.tg_export_plaintext))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !view.busy, onClick = { json.launch("munassiq-catalog.json") }) { Text(stringResource(R.string.tg_export_json)) }
                    OutlinedButton(enabled = !view.busy, onClick = { csv.launch("munassiq-listings.csv") }) { Text(stringResource(R.string.tg_export_csv)) }
                }
                if (owner) {
                    OutlinedButton(enabled = onDuty && current.parent != null && !view.busy, onClick = {
                        prompt(R.string.tg_restore_question, R.string.tg_restore) { model.execute { session.restore() } }
                    }) { Text(stringResource(R.string.tg_restore)) }
                    if (!view.demo) {
                        OutlinedButton(enabled = !view.busy && workspace.move == null, onClick = onMove) { Text(stringResource(R.string.tg_move_catalog)) }
                        OutlinedButton(enabled = !view.busy && workspace.attempt == null && workspace.move == null, onClick = {
                            prompt(R.string.tg_repair_pin_question, R.string.tg_repair_pin) { model.execute { session.repairPin(false) } }
                        }) { Text(stringResource(R.string.tg_repair_pin)) }
                        OutlinedButton(enabled = !view.busy && workspace.attempt == null && workspace.move == null, onClick = {
                            prompt(R.string.tg_replace_pin_question, R.string.tg_replace_pin, true) { model.execute { session.repairPin(true) } }
                        }) { Text(stringResource(R.string.tg_replace_pin)) }
                    }
                    CategorySettings(current, onDuty && !view.busy, ask) { categories ->
                        model.execute { session.publishCategories(current.id, categories) }
                    }
                }
            }
        }
    }
    if (owner && current != null && section == AccessSection.BACKUP) GroupCard(stringResource(R.string.tg_invites_backup)) {
            if (!view.demo) {
                GroupCardBody { SectionHeader(stringResource(R.string.tg_setup_checklist)) }
                ActionRow(if (needsBackup) "lock" else "check",
                    stringResource(if (needsBackup) R.string.tg_backup_pending else R.string.tg_backup_verified),
                    onClick = { if (!view.busy) verify.launch(inviteTypes) })
                RowDivider()
                ActionRow(if (current.editors.isEmpty()) "clock" else "check",
                    stringResource(if (current.editors.isEmpty()) R.string.tg_checklist_rota else R.string.tg_rota_has_admins),
                    onClick = onRota)
                RowDivider()
                ActionRow(if (workspace.inviteExported) "check" else "share",
                    stringResource(if (workspace.inviteExported) R.string.tg_invite_exported else R.string.tg_checklist_invites)) {
                    scrollScope.launch { inviteFields.bringIntoView() }
                }
            }
            GroupCardBody {
            if (!view.demo) {
                Box(Modifier.bringIntoViewRequester(inviteFields)) {
                    SecretField(stringResource(R.string.tg_invite_password), model.exportPassword, { model.exportPassword = it })
                }
                SecretField(stringResource(R.string.tg_confirm_password), model.exportConfirmation, { model.exportConfirmation = it })
                if (model.exportConfirmation.isNotEmpty() && model.exportPassword != model.exportConfirmation)
                    Text(stringResource(R.string.tg_password_mismatch), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.tg_owner_backup_hint), style = MaterialTheme.typography.bodySmall)
            }
            val validPassword = view.demo || model.exportPassword.length in 12..256 && model.exportPassword == model.exportConfirmation
            if (view.demo) {
                Text(stringResource(R.string.tg_demo_backup_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = !view.busy, onClick = { export(ownerId, "owner", false) }) {
                    Text(stringResource(R.string.tg_demo_save_backup))
                }
                OutlinedButton(enabled = !view.busy, onClick = { verify.launch(inviteTypes) }) {
                    Text(stringResource(R.string.tg_verify_backup))
                }
                if (demoBackupVerified) StatusPill(stringResource(R.string.tg_demo_backup_verified), Tone.Success)
            } else {
                OutlinedButton(enabled = onDuty && validPassword && !view.busy, onClick = { export(ownerId, "owner", false) }) {
                    Text(stringResource(R.string.tg_owner_backup))
                }
                OutlinedButton(enabled = !view.busy, onClick = { verify.launch(inviteTypes) }) { Text(stringResource(R.string.tg_verify_backup)) }
                verificationUri?.let { uri ->
                    SecretField(stringResource(R.string.tg_backup_password), model.verificationPassword, { model.verificationPassword = it })
                    Button(enabled = !view.busy && model.verificationPassword.length in 12..256, onClick = {
                        val password = model.verificationPassword
                        model.verificationPassword = ""
                        verificationUri = null
                        model.verifyBackup(uri, password)
                    }) { Text(stringResource(R.string.tg_verify_backup)) }
                    TextButton(onClick = { verificationUri = null; model.verificationPassword = "" }) { Text(stringResource(R.string.tg_cancel)) }
                }
            }
            for ((id, name) in listOf(null to stringResource(R.string.tg_reader)) + current.editors.map { it.id to it.name }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = onDuty && validPassword && !view.busy, onClick = { export(id, name, false) }) {
                        Text(stringResource(R.string.tg_invite_for, name))
                    }
                    if (!view.demo) GlyphAction("share", R.string.share, onDuty && validPassword && !view.busy) {
                        export(id, name, true)
                    }
                }
            }
        }
    }
    if (section == AccessSection.SUPPORT) {
        GroupCard(stringResource(R.string.tg_diagnostics)) {
            GroupCardBody {
                val version = stringResource(R.string.tg_version_info, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, catalogSchema)
                val diagnostics = buildList {
                    add(version)
                    current?.let { add(stringResource(R.string.tg_snapshot_info, it.sequence, it.id)) }
                    workspace.refreshed?.let { add(stringResource(R.string.tg_last_refresh, telegramDate(it))) }
                    add(stringResource(if (view.error == Problem.CONNECTION) R.string.tg_status_offline else if (current == null) R.string.tg_status_unconnected else R.string.tg_verified))
                    if (owner) add(stringResource(if (needsBackup) R.string.tg_backup_pending else R.string.tg_backup_verified))
                }.joinToString("\n")
                Text(diagnostics)
                TextButton(onClick = { copy(diagnostics) }) { Text(stringResource(R.string.tg_copy_diagnostics)) }
                if (!view.demo) TextButton(onClick = { open(telegramReleases) }) { Text(stringResource(R.string.tg_github_update)) }
            }
        }
        GroupCard(stringResource(R.string.tg_reader_help)) { GroupCardBody { Text(stringResource(R.string.tg_reader_help_text)) } }
        GroupCard(stringResource(R.string.tg_privacy)) { GroupCardBody { Text(stringResource(R.string.tg_privacy_text)) } }
        if (!view.demo) GroupCard(stringResource(R.string.tg_device_data)) {
            if (needsBackup) GroupCardBody { InlineBanner(stringResource(R.string.tg_reset_needs_backup), Tone.Warning) }
            if (!view.busy && !needsBackup && workspace.move == null && view.error != Problem.OUTDATED)
                ActionRow("trash", stringResource(R.string.tg_reset_local), destructive = true, onClick = {
                    prompt(R.string.tg_reset_question, R.string.tg_reset_local, true, onReset)
                })
        }
    }
}

@Composable
private fun AlertPreferences(
    snapshot: Snapshot, prefs: TelegramPreferences, version: Int, demo: Boolean,
    launch: (Intent) -> Unit, changed: () -> Unit
) {
    val context = LocalContext.current
    val stored = remember(snapshot.project, version) { prefs.alertHours(snapshot.project) to prefs.alertCategories(snapshot.project) }
    val favoriteReminder = remember(snapshot.project, version) { prefs.favoriteReminder(snapshot.project) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changed() }
    var testResult by rememberSaveable { mutableStateOf<Int?>(null) }
    fun sendTest() {
        testResult = if (postTelegramTestNotification(context)) R.string.tg_test_notification_sent
            else R.string.tg_test_notification_blocked
    }
    val testPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) sendTest() else testResult = R.string.tg_test_notification_blocked
    }
    GroupCard(stringResource(R.string.tg_reminders_section)) {
        GroupCardBody {
            Text(stringResource(R.string.tg_favorite_reminder_hint), style = MaterialTheme.typography.bodySmall)
            TelegramReminderChoice(stringResource(R.string.tg_favorite_reminder), favoriteReminder) { minutes ->
                prefs.setFavoriteReminder(snapshot.project, minutes)
                changed()
                if (minutes != null && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    GroupCard(stringResource(R.string.tg_new_events)) {
        GroupCardBody {
            Text(stringResource(if (demo) R.string.tg_demo_notifications_hint else R.string.tg_background_alert_hint))
            TelegramChoice(stringResource(R.string.tg_alert_frequency), listOf("0" to stringResource(R.string.tg_disabled)) +
                listOf(1, 6, 24).map {
                    it.toString() to when (it) {
                        1 -> stringResource(R.string.tg_every_hour)
                        24 -> stringResource(R.string.tg_every_day)
                        else -> pluralStringResource(R.plurals.tg_alert_hours, it, it)
                    }
                }, stored.first.toString()) { key ->
                val value = key.toInt()
                prefs.setAlerts(snapshot.project, value, stored.second)
                changed()
                if (value != 0 && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (stored.first > 0) {
                Text(stringResource(R.string.tg_alert_categories))
                MultiChoiceChips(snapshot.categories.map { it.id to it.name }, stored.second) { id, enabled ->
                    prefs.setAlerts(snapshot.project, stored.first, if (enabled) stored.second + id else stored.second - id)
                    changed()
                }
            }
        }
    }
    GroupCard {
        GroupCardBody {
            OutlinedButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED) {
                    testPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else sendTest()
            }) { Text(stringResource(R.string.tg_send_test_notification)) }
            testResult?.let {
                InlineBanner(stringResource(it), if (it == R.string.tg_test_notification_sent) Tone.Success else Tone.Warning,
                    live = true)
            }
        }
        ActionRow("bell", stringResource(R.string.tg_device_notification_settings)) {
            val settings = if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            launch(settings)
        }
    }
}

@Composable
private fun CategorySettings(snapshot: Snapshot, canWrite: Boolean, ask: (TelegramPrompt) -> Unit, save: (List<Category>) -> Unit) {
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var edited by rememberSaveable { mutableStateOf<String?>(null) }
    SectionHeader(stringResource(R.string.tg_catalog_categories))
    for (category in snapshot.categories) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(category.name, Modifier.weight(1f))
        GlyphAction("edit", R.string.edit, canWrite) { name = category.name; edited = category.id }
        GlyphAction("trash", R.string.tg_remove, canWrite) {
            ask(TelegramPrompt(context.getString(R.string.tg_remove_category), context.getString(R.string.tg_remove), true) {
                save(snapshot.categories - category)
            })
        }
    }
    CatalogField(stringResource(R.string.tg_category_name), name, { name = it })
    OutlinedButton(enabled = canWrite && name.trim().length in 1..100, onClick = {
        val proposal = edited?.let { id -> snapshot.categories.map { if (it.id == id) it.copy(name = name.trim()) else it } }
            ?: (snapshot.categories + Category(UUID.randomUUID().toString(), name.trim()))
        val warning = if (snapshot.schema < catalogSchema) "\n" + context.getString(R.string.tg_confirm_updated) else ""
        ask(TelegramPrompt(context.getString(R.string.tg_publish_category) + warning, context.getString(R.string.tg_publish)) {
            save(proposal); name = ""; edited = null
        })
    }) { Text(stringResource(R.string.tg_publish_category)) }
}

@Composable
internal fun TelegramReminderChoice(caption: String, minutes: Int?, select: (Int?) -> Unit) {
    val choices = listOf("0" to stringResource(R.string.tg_disabled)) + telegramReminderOffsets.map { offset ->
        offset.toString() to when (offset) {
            60 -> stringResource(R.string.tg_one_hour_before)
            1440 -> stringResource(R.string.tg_one_day_before)
            else -> pluralStringResource(R.plurals.tg_reminder_minutes, offset, offset)
        }
    }
    TelegramChoice(caption, choices, (minutes ?: 0).toString()) { select(it.toInt().takeIf { offset -> offset != 0 }) }
}

@Composable
internal fun TelegramChoice(caption: String, choices: List<Pair<String, String>>, selected: String, select: (String) -> Unit) {
    if (choices.size <= 4 && choices.all { it.second.length <= 18 }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(caption, style = MaterialTheme.typography.labelLarge)
            ChoiceChips(choices, selected, onSelect = select)
        }
    } else CatalogDropdown(caption, selected, choices, select)
}

@Composable
internal fun WeeklySchedule(snapshot: Snapshot) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.tg_weekly)) }
    if (!expanded) return
    val locale = LocalConfiguration.current.locales[0]
    val start = DayOfWeek.SATURDAY
    for (day in (0L..6L).map(start::plus)) {
        SectionHeader(day.getDisplayName(java.time.format.TextStyle.FULL, locale))
        for (slot in snapshot.rota.weekly[day].orEmpty().sortedBy(Slot::start)) {
            InfoLine("clock", "${clockMinutes(slot.start)}–${clockMinutes(slot.end)} · ${snapshot.editorName(slot.editor).orEmpty()}")
        }
    }
}

@Composable
internal fun TelegramDemoPanel(model: TelegramModel, view: TelegramView, onEnrollment: () -> Unit, feedback: (Int) -> Unit) {
    val connection = view.workspace.connection
    val current = view.workspace.published
    GroupCard(stringResource(R.string.tg_your_role)) {
        if (connection != null && current != null) GroupCardBody {
            TelegramChoice(stringResource(R.string.tg_your_role),
                listOf("" to stringResource(R.string.tg_reader), ownerId to stringResource(R.string.tg_owner)) +
                    current.editors.map { it.id to it.name }, connection.actor.orEmpty()) { key ->
                model.execute { session.demoActor(key.takeIf(String::isNotBlank)) }
            }
        }
    }
    GroupCard(stringResource(R.string.tg_demo_time_connection)) {
        GroupCardBody {
            Text(stringResource(R.string.tg_demo_clock_value, telegramDate(model.now())))
            for ((action, title) in listOf(DemoAction.ADVANCE to R.string.tg_demo_advance, DemoAction.OFFLINE to R.string.tg_demo_offline))
                OutlinedButton(enabled = !view.busy, onClick = { model.simulate(action) }) { Text(stringResource(title)) }
        }
    }
    GroupCard(stringResource(R.string.tg_demo_failures)) {
        GroupCardBody {
            for ((action, title) in listOf(DemoAction.RACE to R.string.tg_demo_race, DemoAction.INTERRUPT to R.string.tg_demo_interrupt,
                DemoAction.RESET to R.string.tg_demo_reset)) {
                OutlinedButton(enabled = !view.busy, onClick = { model.simulate(action) }) { Text(stringResource(title)) }
                if (action == DemoAction.INTERRUPT) Text(stringResource(R.string.tg_demo_interrupt_help))
            }
            OutlinedButton(enabled = !view.busy, onClick = onEnrollment) {
                Text(stringResource(R.string.tg_demo_enroll))
            }
        }
    }
    LaunchedEffect(view.simulated) { if (view.simulated != null) feedback(R.string.tg_demo_applied) }
}
