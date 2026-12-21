package org.munassiq.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** Maps item and registration statuses to a visual tone. */
internal fun statusTone(status: String): Tone = when (status) {
    "approved", "registered" -> Tone.Success
    "pending", "pending_changes", "pending_reconfirm", "waitlisted" -> Tone.Warning
    "rejected", "cancelled", "hidden", "soft_deleted" -> Tone.Error
    else -> Tone.Neutral
}

@Composable internal fun isArabic(): Boolean = LocalConfiguration.current.locales[0].language == "ar"

/** Returns the localized string for [key], or null when no such resource exists (label() would fall back to "Details"). */
@Composable internal fun labelOrNull(key: String): String? {
    val context = LocalContext.current
    val id = context.resources.getIdentifier(key, "string", context.packageName)
    return if (id != 0) context.getString(id) else null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ListingCard(
    row: JSONObject, payload: JSONObject, heading: String, kindKey: String, glyph: String,
    onOpen: () -> Unit, onEdit: (() -> Unit)?
) {
    val context = LocalContext.current
    val status = row.optString("status")
    CatalogCard(onClick = onOpen) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(label(kindKey), Tone.Neutral, glyph = glyph)
            if (status.isNotBlank()) StatusPill(label(status), statusTone(status))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            AppGlyph("forward", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        payload.optString("speaker_name").takeIf { it.isNotBlank() }?.let { InfoLine("user", it) }
        row.optJSONObject("date_range")?.let { range ->
            InfoLine("clock", technicalText(formatTime(context, range.optString("start")) + " — " + formatTime(context, range.optString("end"))))
        }
        payload.optString("address").takeIf { it.isNotBlank() }?.let { InfoLine("map", it) }
        row.optString("rejection_reason").takeIf { it.isNotBlank() }?.let { InlineBanner(it, Tone.Error) }
        if (onEdit != null) OutlinedButton(onClick = onEdit) { Text(label("edit")) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RegistrationCard(
    heading: String, state: String, onOpen: () -> Unit, onCancel: () -> Unit, onReconfirm: () -> Unit
) {
    CatalogCard(onClick = onOpen) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(label("registration"), Tone.Neutral, glyph = "registrations")
            StatusPill(label(state), statusTone(state))
        }
        Text(heading, style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(onClick = onOpen) { Text(label("open_details")) }
            if (state == "pending_reconfirm") Button(onClick = onReconfirm) { Text(label("reconfirm")) }
            if (state != "cancelled") TextButton(onClick = onCancel,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(label("cancel_registration"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CategoryCard(heading: String, followed: Boolean, onEvents: () -> Unit, onToggleFollow: () -> Unit) {
    CatalogCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                AppGlyph("filter", Modifier.padding(10.dp).size(22.dp), MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(heading, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onEvents) { Text(label("events")) }
            if (followed) OutlinedButton(onClick = onToggleFollow) {
                AppGlyph("check", Modifier.size(16.dp), LocalContentColor.current)
                Spacer(Modifier.width(6.dp))
                Text(label("unfollow"))
            } else Button(onClick = onToggleFollow) { Text(label("follow")) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RequestCard(heading: String, status: String, reason: String) {
    CatalogCard {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(label("requests"), Tone.Neutral, glyph = "registrations")
            if (status.isNotBlank()) StatusPill(label(status), statusTone(status))
        }
        Text(heading, style = MaterialTheme.typography.titleMedium)
        if (reason.isNotBlank()) Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable internal fun AnnouncementCard(title: String, body: String) {
    val content = MaterialTheme.colorScheme.onTertiaryContainer
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = content) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppGlyph("bell", Modifier.padding(top = 2.dp).size(22.dp), content)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleSmall)
                if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
