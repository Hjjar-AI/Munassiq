package org.munassiq.app.telegram

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import org.munassiq.app.ui.*

internal enum class AccessSection(val title: Int, val glyph: Glyph) {
    APPEARANCE(R.string.tg_settings_appearance, Glyph.THEME),
    NOTIFICATIONS(R.string.tg_settings_notifications, Glyph.BELL),
    ADMIN(R.string.tg_admin_tools, Glyph.DASHBOARD),
    BACKUP(R.string.tg_invites_backup, Glyph.LOCK),
    SWITCH(R.string.tg_switch_catalog, Glyph.LINK),
    SUPPORT(R.string.tg_settings_support, Glyph.INFO)
}

/** What every settings section works with. [publishReason] says why publishing has to wait, or is null during this admin's turn. */
internal class SettingsScope(
    val model: TelegramModel, val view: TelegramView, val owner: Boolean, val editor: Boolean, val publishReason: String?,
    val preferences: TelegramPreferences, val version: Int, val onPreference: () -> Unit, val ask: (TelegramPrompt) -> Unit,
    val copy: (String) -> Unit, val open: (String) -> Unit, val launch: (Intent) -> Unit
) {
    val workspace: Workspace get() = view.workspace
    val current: Snapshot? get() = view.workspace.published
    val needsBackup: Boolean get() = owner && workspace.ownerRecovery?.verified != true
    val idle: Boolean get() = !view.busy
}

/** The list of sections, or the one that is open. */
@Composable
internal fun TelegramSettings(
    scope: SettingsScope, section: AccessSection?, onSection: (AccessSection) -> Unit, theme: String, onLanguage: (String) -> Unit,
    onTheme: (String) -> Unit, onRota: () -> Unit, onMove: () -> Unit, onReset: () -> Unit, onImport: () -> Unit, onSwitched: () -> Unit
) {
    val current = scope.current
    when (section) {
        null -> SettingsIndex(scope, onSection)
        AccessSection.APPEARANCE -> AppearanceSettings(scope, theme, onLanguage, onTheme)
        AccessSection.NOTIFICATIONS -> if (current != null) NotificationSettings(scope, current)
        AccessSection.ADMIN -> if (current != null && scope.editor) AdminSettings(scope, current, onRota, onMove, onImport)
        AccessSection.BACKUP -> if (current != null && scope.owner) BackupSettings(scope, current, onRota)
        AccessSection.SWITCH -> SwitchCatalogSettings(scope, onSwitched)
        AccessSection.SUPPORT -> SupportSettings(scope, onReset)
    }
}

@Composable
private fun SettingsIndex(scope: SettingsScope, onSection: (AccessSection) -> Unit) {
    val current = scope.current
    if (current != null) GroupCard(title = stringResource(R.string.tg_your_role)) {
        GroupCardBody {
            val role = current.editorName(scope.workspace.connection?.actor) ?: stringResource(R.string.tg_reader)
            Row(horizontalArrangement = Arrangement.spacedBy(CatalogGap)) {
                Avatar(role, size = 38.dp)
                StatusPill(role)
            }
        }
    }
    GroupCard {
        AccessSection.entries.filter {
            when (it) {
                AccessSection.NOTIFICATIONS -> current != null
                AccessSection.ADMIN -> scope.editor && current != null
                AccessSection.BACKUP -> scope.owner && current != null
                AccessSection.SWITCH -> !scope.view.demo && current != null
                else -> true
            }
        }.forEachIndexed { index, item ->
            if (index > 0) RowDivider()
            ActionRow(item.glyph, stringResource(item.title)) { onSection(item) }
        }
    }
}

@Composable
private fun AppearanceSettings(scope: SettingsScope, theme: String, onLanguage: (String) -> Unit, onTheme: (String) -> Unit) {
    val context = LocalContext.current
    val preferences = scope.preferences
    val language = LocalConfiguration.current.locales[0].language
    val appearance = remember(scope.version) { preferences.dynamicColor to preferences.hijri }
    val archive = remember(scope.version) { preferences.archiveDelay to preferences.archiveVisible }
    GroupCard(title = stringResource(R.string.tg_appearance)) {
        GroupCardBody {
            SectionHeader(stringResource(R.string.language))
            ChoiceChips(listOf("ar" to "العربية", "en" to "English"), language, onSelect = { if (language != it) onLanguage(it) })
            SectionHeader(stringResource(R.string.tg_theme))
            CatalogThemeChoices(theme, onSelect = onTheme)
        }
        RowDivider()
        if (Build.VERSION.SDK_INT >= 31) ToggleRow(stringResource(R.string.tg_dynamic_color), appearance.first) {
            preferences.dynamicColor = it
            CatalogWidgets.updateTheme(context)
            scope.onPreference()
        }
        CatalogClockSetting(scope.onPreference)
        ToggleRow(stringResource(R.string.tg_hijri), appearance.second) {
            preferences.hijri = it
            scope.onPreference()
        }
    }
    GroupCard(title = stringResource(R.string.tg_catalog_preferences)) {
        GroupCardBody {
            TelegramChoice(stringResource(R.string.tg_archive_timing), listOf("-1" to stringResource(R.string.tg_archive_immediate),
                "0" to stringResource(R.string.tg_archive_midnight)) + (1..7).map { it.toString() to pluralStringResource(R.plurals.tg_archive_days, it, it) },
                archive.first.toString()) {
                preferences.archiveDelay = it.toInt()
                scope.onPreference()
            }
        }
        ToggleRow(stringResource(R.string.tg_archive_visible), archive.second) {
            preferences.archiveVisible = it
            scope.onPreference()
        }
    }
}

@Composable
private fun SupportSettings(scope: SettingsScope, onReset: () -> Unit) {
    val context = LocalContext.current
    val view = scope.view
    val current = scope.current
    GroupCard(title = stringResource(R.string.tg_diagnostics)) {
        GroupCardBody {
            val version = stringResource(R.string.tg_version_info, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, catalogSchema)
            val diagnostics = buildList {
                add(version)
                current?.let { add(stringResource(R.string.tg_snapshot_info, it.sequence, it.id)) }
                scope.workspace.refreshed?.let { add(stringResource(R.string.tg_last_refresh, telegramMoment(context, it))) }
                add(stringResource(if (view.error == Problem.CONNECTION) R.string.tg_status_offline else if (current == null) R.string.tg_status_unconnected else R.string.tg_verified))
                if (scope.owner) add(stringResource(if (scope.needsBackup) R.string.tg_backup_pending else R.string.tg_backup_verified))
            }.joinToString("\n")
            Text(diagnostics)
            TextButton(onClick = { scope.copy(diagnostics) }) { Text(stringResource(R.string.tg_copy_diagnostics)) }
            if (!view.demo) TextButton(onClick = { scope.open(telegramReleases) }) { Text(stringResource(R.string.tg_github_update)) }
        }
    }
    GroupCard(title = stringResource(R.string.tg_reader_help)) { GroupCardBody { Text(stringResource(R.string.tg_reader_help_text)) } }
    GroupCard(title = stringResource(R.string.tg_privacy)) { GroupCardBody { Text(stringResource(R.string.tg_privacy_text)) } }
    if (!view.demo) GroupCard(title = stringResource(R.string.tg_device_data)) {
        // The row stays, so people can see that the option exists and what it is waiting for.
        ActionRow(Glyph.TRASH, stringResource(R.string.tg_reset_local), destructive = true, reason = when {
            scope.needsBackup -> stringResource(R.string.tg_reset_needs_backup)
            scope.workspace.move != null -> stringResource(R.string.tg_reset_needs_move)
            view.error == Problem.OUTDATED -> stringResource(R.string.tg_outdated)
            else -> busyReason(view)
        }) {
            scope.ask(TelegramPrompt(context.getString(R.string.tg_reset_question), context.getString(R.string.tg_reset_local), true, onReset))
        }
    }
}
