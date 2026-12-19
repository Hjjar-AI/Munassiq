package org.munassiq.app.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import androidx.compose.ui.res.stringResource
import org.munassiq.app.DEFAULT_DISPLAY_LANGUAGE
import org.munassiq.app.displayLanguage

private class SettingsEntry(val glyph: String, val title: String, val destructive: Boolean = false, val onClick: () -> Unit)

@Composable private fun EntryGroup(title: String, entries: List<SettingsEntry>) {
    if (entries.isEmpty()) return
    GroupCard(title) {
        entries.forEachIndexed { index, entry ->
            if (index > 0) RowDivider()
            ActionRow(entry.glyph, entry.title, destructive = entry.destructive, onClick = entry.onClick)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun SettingsScreen(model:AppViewModel,edit:(FormSpec)->Unit){
    val context=LocalContext.current;val scope=rememberCoroutineScope();val user=model.repository.user()
    val prefs=remember{context.getSharedPreferences("display",Context.MODE_PRIVATE)}
    var settings by remember{mutableStateOf<JSONObject?>(null)}
    var hijri by remember{mutableStateOf(prefs.getBoolean("hijri",false))}
    val saveData=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->if(uri!=null)scope.launch{
        try{val data=model.repository.api.download("me/data-export/");withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri)?.use{it.write(data)}}}catch(error:Exception){model.showError(error)}
    }}
    LaunchedEffect(Unit){runCatching{settings=model.lookup("app-settings/") as JSONObject}}
    val roles=user?.optJSONArray("roles")?.toString().orEmpty()
    val isOrganizer=roles.contains("organizer")
    fun openOperation(operation:String,account:JSONObject){scope.launch{
        try{
            val spec=NativeForms.account(operation)
            val initial=when(operation){
                "profile"->account
                "preferences"->model.repository.load("me/notification-preferences/").value as JSONObject
                "organizer_profile"->model.repository.load("organizers/${account.optLong("id")}/").value as JSONObject
                else->JSONObject()
            }
            edit(spec.copy(initial=initial))
        }catch(error:Exception){model.showError(error)}
    }}
    val accountEntries=if(user==null)emptyList<SettingsEntry>() else listOf(
        SettingsEntry("user",label("profile")){openOperation("profile",user)},
        SettingsEntry("mail",label("verify")){openOperation("verify",user)},
        SettingsEntry("lock",label("password")){openOperation("password",user)},
        SettingsEntry("mail",label("email")){openOperation("email",user)},
        SettingsEntry("bell",label("preferences")){openOperation("preferences",user)},
        SettingsEntry("star",label("follows")){model.open(Screen("me/follows/","follows","follows"))}
    )
    val organizerEntries=if(user==null)emptyList<SettingsEntry>() else listOfNotNull(
        if(isOrganizer)SettingsEntry("user",label("organizer_profile")){openOperation("organizer_profile",user)}
        else SettingsEntry("plus",label("apply")){openOperation("apply",user)},
        SettingsEntry("requests",label("requests")){model.open(Screen("me/organizer-requests/","requests"))}
    )
    val privacyEntries=buildList{
        if(user!=null)add(SettingsEntry("download",label("data_export")){saveData.launch("munassiq-account.json")})
        add(SettingsEntry("policies",label("policies")){model.open(Screen("policies/current/","policies","policies"))})
        if(user!=null)add(SettingsEntry("edit",label("feedback")){openOperation("feedback",user)})
        add(SettingsEntry("dashboard",label("dashboard")){DeviceActions.external(context,Uri.parse(BuildConfig.SERVER_ORIGIN+"/dashboard/"))})
    }
    val sessionEntries=if(user==null)emptyList<SettingsEntry>() else listOf(
        SettingsEntry("logout",label("logout")){model.logout(false)},
        SettingsEntry("logout",stringResource(R.string.sign_out_all_devices)){model.logout(true)}
    )
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=CatalogGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(CatalogGap)){
        item{
            Surface(shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.primaryContainer){
                Row(Modifier.fillMaxWidth().padding(20.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
                    Avatar(user?.optString("name").orEmpty())
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        if(user==null){
                            Text(label("guest_title"),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(label("guest_hint"),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                            Button(onClick={model.open(Screen("","login","login"))}){Text(label("login"))}
                        }else{
                            Text(user.optString("name"),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(user.optString("email"),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                            val array=user.optJSONArray("roles")
                            val roleLabels=(0 until (array?.length()?:0)).mapNotNull{labelOrNull(array?.optString(it).orEmpty())}
                            if(roleLabels.isNotEmpty())FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                roleLabels.forEach{StatusPill(it,Tone.Info)}
                            }
                        }
                    }
                }
            }
        }
        if(accountEntries.isNotEmpty())item{EntryGroup(label("account_section"),accountEntries)}
        if(organizerEntries.isNotEmpty())item{EntryGroup(label("organizer_section"),organizerEntries)}
        item{
            GroupCard(label("display_section")){
                GroupCardBody {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        AppGlyph("globe",Modifier.size(20.dp));Text(label("language"),style=MaterialTheme.typography.labelLarge)
                    }
                    ChoiceChips(listOf("ar" to "العربية","en" to "English","system" to label("system")),prefs.getString("language",DEFAULT_DISPLAY_LANGUAGE).orEmpty()){value->scope.launch{
                        try{
                            val locale=displayLanguage(value)
                            if(user!=null)model.repository.mutate("me/notification-preferences/","PATCH",JSONObject().put("language",locale).put("time_zone",java.time.ZoneId.systemDefault().id))
                            prefs.edit().putString("language",value).apply();(context as? Activity)?.recreate()
                        }catch(error:Exception){model.showError(error)}
                    }}
                }
                RowDivider()
                GroupCardBody {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        AppGlyph("theme",Modifier.size(20.dp));Text(label("theme"),style=MaterialTheme.typography.labelLarge)
                    }
                    ChoiceChips(listOf("system","light","dark").map{it to label(it)},prefs.getString("theme","system").orEmpty()){value->
                        prefs.edit().putString("theme",value).apply();(context as? Activity)?.recreate()
                    }
                }
                RowDivider()
                ToggleRow(label("hijri"),hijri){hijri=it;prefs.edit().putBoolean("hijri",it).apply()}
            }
        }
        settings?.let{value->
            if(value.optInt("apk_version_code")>BuildConfig.VERSION_CODE&&value.optString("apk_download_url").startsWith("https://"))item{
                Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.tertiaryContainer,contentColor=MaterialTheme.colorScheme.onTertiaryContainer){
                    Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text(label("update_available"),style=MaterialTheme.typography.titleMedium)
                        Text(label("install_help"),style=MaterialTheme.typography.bodyMedium)
                        Button(onClick={DeviceActions.external(context,Uri.parse(value.getString("apk_download_url")))}){Text(label("download_update"))}
                    }
                }
            }
        }
        item{EntryGroup(label("privacy_section"),privacyEntries)}
        if(sessionEntries.isNotEmpty())item{EntryGroup(label("logout"),sessionEntries)}
        if (user != null) item {
            GroupCard(stringResource(R.string.account_deletion_section)) {
                ActionRow("trash", label("delete_account"), destructive = true) { openOperation("delete_account", user) }
            }
        }
        item {
            GroupCard(stringResource(R.string.about_section)) {
                GroupCardBody { Text(stringResource(R.string.app_version, BuildConfig.VERSION_NAME)) }
                ActionRow("link", stringResource(R.string.map_credits_geonames)) {
                    DeviceActions.external(context, Uri.parse("https://www.geonames.org/"))
                }
                RowDivider()
                ActionRow("map", stringResource(R.string.map_credits_osm)) {
                    DeviceActions.external(context, Uri.parse("https://www.openstreetmap.org/copyright"))
                }
            }
        }
    }
}
