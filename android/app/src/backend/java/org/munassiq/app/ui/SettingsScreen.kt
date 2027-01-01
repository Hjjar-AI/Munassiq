package org.munassiq.app.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.DEFAULT_DISPLAY_LANGUAGE
import org.munassiq.app.R
import org.munassiq.app.displayLanguage
import java.time.ZoneId

private class SettingsEntry(val glyph: Glyph, val title: String, val subtitle: String? = null, val onClick: () -> Unit)

@Composable private fun EntryGroup(title: String, entries: List<SettingsEntry>) {
    if (entries.isEmpty()) return
    GroupCard(title = title) {
        entries.forEachIndexed { index, entry ->
            if (index > 0) RowDivider()
            ActionRow(entry.glyph, entry.title, subtitle = entry.subtitle, onClick = entry.onClick)
        }
    }
}

@Composable internal fun SettingsScreen(
    model: AppViewModel, state: UiState, theme: String?, onTheme: (String) -> Unit, ask: (Confirmation) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = state.user
    val prefs = remember { context.getSharedPreferences("display", Context.MODE_PRIVATE) }
    var hijri by remember { mutableStateOf(prefs.getBoolean("hijri", false)) }
    val saveData = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val data = model.repository.api.download("me/data-export/")
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(data) } }
                model.say(R.string.saved)
            } catch (error: Exception) { model.showError(error) }
        }
    }
    fun openForm(kind: String) {
        scope.launch {
            try {
                val initial = when (kind) {
                    "profile" -> user
                    "preferences" -> model.repository.load("me/notification-preferences/").value as JSONObject
                    "organizer_profile" -> model.repository.load("organizers/${user?.optLong("id")}/").value as JSONObject
                    else -> null
                }
                model.edit(NativeForms.account(kind).copy(initial = initial ?: JSONObject()))
            } catch (error: Exception) { model.showError(error) }
        }
    }
    val account = if (user == null) emptyList<SettingsEntry>() else listOf(
        SettingsEntry(Glyph.USER, label("profile")) { openForm("profile") },
        SettingsEntry(Glyph.LOCK, label("password")) { openForm("password") },
        SettingsEntry(Glyph.MAIL, label("email"), technicalText(user.text("email"))) { openForm("email") },
        SettingsEntry(Glyph.BELL, label("preferences")) { openForm("preferences") },
        SettingsEntry(Glyph.STAR, label("follows")) { model.open(Screen("me/follows/", "follows", "follows")) }
    )
    val organizer = if (user == null) emptyList<SettingsEntry>() else listOf(
        if (hasRole(user, "organizer")) SettingsEntry(Glyph.USER, label("organizer_profile")) { openForm("organizer_profile") }
        else SettingsEntry(Glyph.PLUS, label("apply")) { openForm("apply") },
        SettingsEntry(Glyph.REQUESTS, label("requests")) { model.open(Screen("me/organizer-requests/", "requests")) }
    ) + if (hasRole(user, "organizer")) {
        listOf(SettingsEntry(Glyph.EDIT, label("imported_drafts")) { model.open(importedCatalogScreen()) })
    } else emptyList()
    val support = model.service?.text("support_email").orEmpty()
    val privacy = listOfNotNull(
        if (support.isBlank()) null else SettingsEntry(Glyph.MAIL, label("contact_support"), technicalText(support)) { DeviceActions.external(context, Uri.parse("mailto:$support")) },
        if (user == null) null else SettingsEntry(Glyph.EDIT, label("feedback")) { openForm("feedback") },
        SettingsEntry(Glyph.POLICIES, label("policies")) { model.open(Screen("policies/current/", "policies", "policies")) },
        if (user == null) null else SettingsEntry(Glyph.DOWNLOAD, label("data_export")) { saveData.launch("munassiq-account.json") },
        SettingsEntry(Glyph.DASHBOARD, label("dashboard")) { DeviceActions.external(context, Uri.parse(BuildConfig.SERVER_ORIGIN + "/dashboard/")) }
    )
    val everywhere = stringResource(R.string.sign_out_all_devices)
    val everywhereNote = stringResource(R.string.sign_out_all_note)
    val session = if (user == null) emptyList<SettingsEntry>() else listOf(
        SettingsEntry(Glyph.LOGOUT, label("logout")) { model.logout(false) },
        SettingsEntry(Glyph.LOGOUT, everywhere) { ask(Confirmation(everywhere, everywhereNote) { model.logout(true) }) }
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = CatalogGutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CatalogGap)) {
        item { AccountHeader(user) { model.open(loginScreen) } }
        if (account.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryGroup(label("account_section"), account)
                BlockedNotifications()
            }
        }
        if (organizer.isNotEmpty()) item { EntryGroup(label("organizer_section"), organizer) }
        item {
            GroupCard(title = label("display_section")) {
                GroupCardBody {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppGlyph(Glyph.GLOBE, Modifier.size(20.dp))
                        Text(label("language"), style = MaterialTheme.typography.labelLarge)
                    }
                    ChoiceChips(listOf("ar" to "العربية", "en" to "English", "system" to label("system")), prefs.getString("language", DEFAULT_DISPLAY_LANGUAGE).orEmpty()) { value ->
                        scope.launch {
                            try {
                                if (user != null) model.repository.mutate("me/notification-preferences/", "PATCH",
                                    JSONObject().put("language", displayLanguage(value)).put("time_zone", ZoneId.systemDefault().id))
                                prefs.edit().putString("language", value).apply()
                                (context as? Activity)?.recreate()
                            } catch (error: Exception) { model.showError(error) }
                        }
                    }
                }
                RowDivider()
                GroupCardBody {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppGlyph(Glyph.THEME, Modifier.size(20.dp))
                        Text(label("theme"), style = MaterialTheme.typography.labelLarge)
                    }
                    // The choice reaches the theme through the view model's state, so it applies at once.
                    CatalogThemeChoices(theme) { value ->
                        prefs.edit().putString("theme", value).apply()
                        onTheme(value)
                    }
                }
                RowDivider()
                CatalogClockSetting()
                RowDivider()
                ToggleRow(label("hijri"), hijri) {
                    hijri = it
                    prefs.edit().putBoolean("hijri", it).apply()
                }
            }
        }
        item { EntryGroup(label("privacy_section"), privacy) }
        if (session.isNotEmpty()) item { EntryGroup(label("logout"), session) }
        if (user != null) item {
            GroupCard(title = stringResource(R.string.account_deletion_section)) {
                ActionRow(Glyph.TRASH, label("delete_account"), destructive = true) { openForm("delete_account") }
            }
        }
        item {
            GroupCard(title = stringResource(R.string.about_section)) {
                GroupCardBody {
                    Text(stringResource(R.string.app_version, BuildConfig.VERSION_NAME))
                    if ((model.service?.optInt("apk_version_code") ?: 0) > BuildConfig.VERSION_CODE)
                        Text(label("install_help"), style = MaterialTheme.typography.bodySmall)
                }
                ActionRow(Glyph.LINK, stringResource(R.string.map_credits_geonames)) { DeviceActions.external(context, Uri.parse("https://www.geonames.org/")) }
                RowDivider()
                ActionRow(Glyph.MAP, stringResource(R.string.map_credits_osm)) { DeviceActions.external(context, Uri.parse("https://www.openstreetmap.org/copyright")) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun AccountHeader(user: JSONObject?, onLogin: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(user?.text("name").orEmpty())
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (user == null) {
                    Text(label("guest_title"), style = MaterialTheme.typography.titleLarge, color = ink)
                    Text(label("guest_hint"), style = MaterialTheme.typography.bodyMedium, color = ink)
                    Button(onClick = onLogin) { Text(label("login")) }
                } else {
                    Text(user.text("name"), style = MaterialTheme.typography.titleLarge, color = ink)
                    Text(user.text("email"), style = MaterialTheme.typography.bodyMedium, color = ink)
                    val held = user.optJSONArray("roles")
                    val roles = (0 until (held?.length() ?: 0)).mapNotNull { labelOrNull(held?.optString(it).orEmpty()) }
                    if (roles.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        roles.forEach { StatusPill(it, tone = Tone.Info) }
                    }
                }
            }
        }
    }
}
