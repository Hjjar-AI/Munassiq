package org.munassiq.app.telegram

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import org.munassiq.app.ui.Notice
import org.munassiq.app.ui.Tone

internal fun Problem.labelId() = when (this) {
    Problem.INPUT -> R.string.tg_form_invalid
    Problem.TURN -> R.string.tg_turn_required
    Problem.CONFLICT -> R.string.tg_conflict
    Problem.UNCERTAIN -> R.string.tg_uncertain
    Problem.CONNECTION -> R.string.tg_connection
    Problem.INVALID -> R.string.tg_invalid
    Problem.ACCESS -> R.string.tg_access
    Problem.EMPTY -> R.string.tg_empty
    Problem.RATE_LIMIT -> R.string.tg_rate_limited
    Problem.STORAGE -> R.string.tg_storage
    Problem.STORAGE_WRITE -> R.string.tg_storage_write
    Problem.OUTDATED -> R.string.tg_outdated
    Problem.FILE -> R.string.tg_file_error
    Problem.PASSWORD -> R.string.tg_password_error
    Problem.TLS -> R.string.tg_tls_error
    Problem.TOKEN -> R.string.tg_token_error
    Problem.GROUP -> R.string.tg_group_error
    Problem.MIGRATED -> R.string.tg_migrated
    Problem.SUPERGROUP -> R.string.tg_supergroup
    Problem.PUBLIC_GROUP -> R.string.tg_public_group
    Problem.PIN_PERMISSION -> R.string.tg_pin_right
    Problem.FOREIGN_PIN -> R.string.tg_foreign_pin
}

/** What applies to the whole screen, most important first. Only the first one is shown. */
@Composable
internal fun telegramNotices(
    view: TelegramView, page: TelegramPage, needsBackup: Boolean, refreshTurn: Boolean, onRefresh: () -> Unit, onVerify: () -> Unit,
    onBackup: () -> Unit, onDismissError: () -> Unit, open: (String) -> Unit, onSavedUpdates: () -> Unit = {}
): List<Notice> {
    val context = LocalContext.current
    val workspace = view.workspace
    val error = view.error
    // Without a connection the catalog still shows its saved copy, so that is worth saying more calmly than an error.
    val offline = error == Problem.CONNECTION && workspace.published != null && page == TelegramPage.CATALOG
    return listOfNotNull(
        if (error == null || error == Problem.UNCERTAIN || offline) null else Notice(stringResource(error.labelId()),
            if (error == Problem.RATE_LIMIT || error == Problem.OUTDATED) Tone.Warning else Tone.Error,
            action = when (error) {
                Problem.OUTDATED -> stringResource(R.string.tg_github_update)
                Problem.CONNECTION, Problem.TLS, Problem.RATE_LIMIT -> stringResource(R.string.retry)
                else -> null
            }.takeUnless { view.busy },
            onDismiss = if (view.ready) onDismissError else null) { if (error == Problem.OUTDATED) open(telegramReleases) else onRefresh() },
        if (workspace.attempt == null && workspace.move == null) null
            else Notice(stringResource(R.string.tg_uncertain), Tone.Warning, stringResource(R.string.tg_verify).takeUnless { view.busy }, onAction = onVerify),
        if (!offline) null else Notice(stringResource(R.string.tg_saved_copy, (workspace.refreshed ?: workspace.published?.published)?.let { telegramMoment(context, it) }.orEmpty()),
            Tone.Info, stringResource(R.string.retry), onAction = onRefresh),
        if (!refreshTurn) null else Notice(stringResource(R.string.tg_turn_unknown), Tone.Warning,
            stringResource(R.string.tg_refresh).takeUnless { view.busy }, onAction = onRefresh),
        if (!needsBackup || page != TelegramPage.CATALOG) null
            else Notice(stringResource(R.string.tg_backup_reminder), Tone.Warning, stringResource(R.string.tg_verify_backup), onAction = onBackup),
        if (workspace.savedEventUpdates.isEmpty() || page !in listOf(TelegramPage.CATALOG, TelegramPage.YOU)) null
            else Notice(stringResource(R.string.tg_saved_updates_title), Tone.Info, stringResource(R.string.tg_saved),
                onAction = onSavedUpdates)
    )
}
