package org.munassiq.app.telegram

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import org.munassiq.app.ui.*

/** Every unpublished change beside the published version. [reason] says why publishing is not possible yet. */
@Composable
internal fun TelegramDraftReview(draft: Draft, snapshot: Snapshot, canPublish: Boolean, idle: Boolean,
                                 onPublish: (String) -> Unit, onDiscard: () -> Unit, onReapply: (Map<String, Boolean>) -> Unit = {},
                                 reason: String? = null, onRemoveMissingCategories: () -> Unit = {}) {
    val stale = draft.base != snapshot.id
    val published = snapshot.listings.associateBy(Listing::id)
    val conflicts = remember(draft, snapshot) { draft.conflicts(snapshot) }
    var choices by remember(draft, snapshot.id) { mutableStateOf(emptyMap<String, Boolean>()) }
    val removed = draft.changes.count { it.value == null }
    val added = draft.changes.count { it.value != null && it.key !in published }
    val changed = draft.changes.size - removed - added
    val summary = stringResource(R.string.tg_change_counts, added, changed, removed)
    val categoryIds = snapshot.categories.map(Category::id).toSet()
    val missingCategories = draft.changes.values.any { it != null && !categoryIds.containsAll(it.categoryIds) }
    SectionHeader(summary)
    if (stale) InlineBanner(stringResource(R.string.tg_conflict), Tone.Warning)
    for ((id, local) in draft.changes) {
        val remote = published[id]
        key(id) {
            var showUnchanged by rememberSaveable { mutableStateOf(false) }
            val before = draftFields(remote, snapshot.categories)
            val after = draftFields(local, snapshot.categories)
            val fields = (before.keys + after.keys).distinct()
            val changes = fields.filter { before[it] != after[it] }
            val same = fields.filter { it !in changes }
            CatalogCard {
                Text(local?.title ?: remote?.title ?: id, style = MaterialTheme.typography.titleMedium)
                val tone = when { local == null -> Tone.Error; remote == null -> Tone.Success; else -> Tone.Info }
                StatusPill(stringResource(if (local == null) R.string.tg_removed else if (remote == null) R.string.tg_added else R.string.tg_edited), tone = tone)
                for (field in changes) {
                    SectionHeader(stringResource(field))
                    Text(stringResource(R.string.tg_current_version), style = MaterialTheme.typography.labelMedium)
                    Text(before[field] ?: stringResource(R.string.tg_current_value_missing))
                    Text(stringResource(R.string.tg_yours), style = MaterialTheme.typography.labelMedium)
                    Text(after[field] ?: stringResource(R.string.tg_current_value_missing),
                        color = MaterialTheme.colorScheme.primary)
                }
                if (id in conflicts) {
                    SectionHeader(stringResource(R.string.tg_draft_listing_conflict))
                    val selected = choices[id]?.toString().orEmpty()
                    ChoiceChips(listOf(
                        "false" to stringResource(R.string.tg_keep_published_listing),
                        "true" to stringResource(R.string.tg_keep_draft_listing)
                    ), selected) { choices = choices + (id to it.toBoolean()) }
                }
                if (same.isNotEmpty()) TextButton(onClick = { showUnchanged = !showUnchanged }) {
                    Text(stringResource(if (showUnchanged) R.string.tg_read_less else R.string.tg_unchanged_fields))
                }
                if (showUnchanged) for (field in same) {
                    SectionHeader(stringResource(field))
                    before[field]?.let { Text(it) }
                }
            }
        }
    }
    if (missingCategories) {
        InlineBanner(stringResource(R.string.tg_draft_categories_missing), Tone.Warning)
        OutlinedButton(enabled = idle, onClick = onRemoveMissingCategories) { Text(stringResource(R.string.tg_remove_missing_categories)) }
    } else if (stale) {
        OutlinedButton(enabled = idle && choices.keys == conflicts, onClick = { onReapply(choices) }) {
            Text(stringResource(R.string.tg_reapply))
        }
    }
    else {
        val formatChange = snapshot.schema < catalogSchema && draft.changes.values.any { it?.hasExtendedFields == true }
        val mapChange = snapshot.schema == 1 && draft.changes.values.any { it?.mapPin != null }
        val message = stringResource(R.string.tg_publish_question) + "\n" + summary +
            if (formatChange || mapChange) "\n\n" + stringResource(R.string.tg_confirm_updated) else ""
        ProgressButton(stringResource(R.string.tg_publish), { onPublish(message) }, enabled = canPublish, busy = !idle)
        if (!canPublish) DisabledReason(reason)
    }
    TextButton(enabled = idle, onClick = onDiscard) { Text(stringResource(R.string.tg_discard)) }
}

/** The fields people can read, by the name of each one. */
@Composable
private fun draftFields(listing: Listing?, categories: List<Category>): Map<Int, String> {
    if (listing == null) return emptyMap()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val hours = listing.hours?.let { hours ->
        listOf(hours.zone) + catalogWeek.mapNotNull { day ->
            hours.weekly[day]?.takeIf { it.isNotEmpty() }?.let { ranges ->
                day.getDisplayName(java.time.format.TextStyle.FULL, locale) + " · " +
                    ranges.joinToString { context.getString(R.string.time_range, catalogMinuteClock(context, it.start), catalogMinuteClock(context, it.end)) }
            }
        }
    }.orEmpty().joinToString("\n")
    return linkedMapOf(
        R.string.title to listing.title,
        R.string.description to listing.description,
        R.string.tg_place to listing.location,
        R.string.tg_starts to listing.start?.let { telegramMoment(context, it) }.orEmpty(),
        R.string.tg_ends to listing.end?.let { telegramMoment(context, it) }.orEmpty(),
        R.string.tg_pick_map to (listing.mapPin?.link?.let(::technicalText) ?: ""),
        R.string.tg_contacts to listing.contactLinks.joinToString("\n", transform = ::technicalText),
        R.string.tg_category to listing.categoryIds.map { id -> categories.firstOrNull { it.id == id }?.name ?: id }.sorted().joinToString(),
        R.string.tg_service_type to (listing.serviceType?.let { stringResource(it.labelId()) } ?: ""),
        R.string.tg_service_note to listing.serviceTypeNote,
        R.string.tg_service_hours to hours,
        R.string.tg_price to listOf(listing.price, listing.currency).filter(String::isNotBlank).joinToString(" "),
        R.string.tg_speaker to listing.speaker, R.string.tg_topic to listing.topic,
        R.string.tg_online_link to listing.online, R.string.tg_registration_link to listing.registration,
        R.string.tg_pdf_link to listing.pdf
    ).filterValues(String::isNotBlank)
}
