package org.munassiq.app.telegram

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import org.munassiq.app.R

internal enum class TelegramPage { CATALOG, YOU, SAVED, REMINDERS, DETAILS, EDIT, REVIEW, ROTA, SETTINGS, CREATE, DEMO, IMPORT }

/** Where the reader is, and which listing they picked. All of it survives rotation and process death. */
internal class TelegramNavigator(stack: List<TelegramPage> = listOf(TelegramPage.CATALOG)) {
    var stack by mutableStateOf(stack)
        private set
    var kind by mutableStateOf(ListingKind.EVENT)
        private set
    var selection by mutableStateOf<String?>(null)
        private set
    /** The editor starts from a copy of the selected listing. */
    var duplicate by mutableStateOf(false)
        private set
    var editBase by mutableStateOf<String?>(null)
        private set
    var section by mutableStateOf<AccessSection?>(null)
    var editorDirty by mutableStateOf(false)

    val page: TelegramPage get() = stack.last()
    val inRoot: Boolean get() = page == TelegramPage.CATALOG
    val canGoBack: Boolean get() = stack.size > 1

    fun push(target: TelegramPage) {
        if (page != target) stack = stack + target
    }
    fun pop() {
        if (stack.size > 1) stack = stack.dropLast(1)
    }
    /** Replaces the whole trail, so Back leads to the catalog. */
    fun jump(vararg pages: TelegramPage) { stack = listOf(TelegramPage.CATALOG) + pages }
    fun home() {
        jump()
        editorDirty = false
    }
    fun show(tab: ListingKind) {
        kind = tab
        home()
    }
    fun openListing(id: String) {
        selection = id
        push(TelegramPage.DETAILS)
    }
    fun openSettings(target: AccessSection? = null) {
        section = target
        push(TelegramPage.SETTINGS)
    }
    /** Opens the editor on a new listing, on [id], or on a copy of it. */
    fun edit(id: String?, base: String, copy: Boolean = false) {
        selection = id
        editBase = base
        duplicate = copy
        editorDirty = false
        push(TelegramPage.EDIT)
    }

    companion object {
        val Saver: Saver<TelegramNavigator, Any> = listSaver<TelegramNavigator, Any?>(
            save = { listOf(ArrayList(it.stack.map(TelegramPage::name)), it.kind.name, it.selection, it.duplicate, it.section?.name, it.editorDirty, it.editBase) },
            restore = { saved ->
                TelegramNavigator((saved[0] as List<*>).map { TelegramPage.valueOf(it as String) }).apply {
                    kind = ListingKind.valueOf(saved[1] as String)
                    selection = saved[2] as String?
                    duplicate = saved[3] as Boolean
                    section = (saved[4] as String?)?.let(AccessSection::valueOf)
                    editorDirty = saved[5] as Boolean
                    editBase = saved.getOrNull(6) as String?
                }
            }
        )
    }
}

@Composable
internal fun rememberTelegramNavigator(): TelegramNavigator = rememberSaveable(saver = TelegramNavigator.Saver) { TelegramNavigator() }

/** The page's title. An open listing or settings section names the page after itself. */
internal fun TelegramNavigator.title(listing: Listing?): Int = when (page) {
    TelegramPage.CATALOG -> R.string.app_name
    TelegramPage.YOU -> R.string.you_tab
    TelegramPage.SAVED -> R.string.tg_saved
    TelegramPage.REMINDERS -> R.string.tg_reminders_section
    TelegramPage.DETAILS -> if (listing?.kind == ListingKind.EVENT) R.string.tg_event_details else R.string.tg_service_details
    TelegramPage.EDIT -> if (listing != null && !duplicate) R.string.edit else (listing?.kind ?: kind).newLabel()
    TelegramPage.REVIEW -> R.string.tg_draft_section
    TelegramPage.ROTA -> R.string.tg_rota
    TelegramPage.SETTINGS -> section?.title ?: R.string.settings
    TelegramPage.CREATE -> R.string.tg_create
    TelegramPage.DEMO -> R.string.tg_demo_controls
    TelegramPage.IMPORT -> R.string.import_catalog
}
