package org.munassiq.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import androidx.compose.ui.res.stringResource
import java.time.format.TextStyle
import java.time.OffsetDateTime
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable fun DetailScreen(model:AppViewModel,state:UiState,edit:(FormSpec)->Unit,confirm:(String,()->Unit)->Unit,requestPermission:(()->Unit)->Unit){
    val item=state.data as? JSONObject ?: return
    val payload=item.optJSONObject("payload")?:return
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    val kind=item.optString("kind","event");val id=item.optLong("id")
    var linked by remember(id){mutableStateOf(emptyList<JSONObject>())}
    var profile by remember(id){mutableStateOf<JSONObject?>(null)}
    var followsOrganizer by remember(id,state.user){mutableStateOf(false)}
    LaunchedEffect(id){
        if(kind=="event")runCatching{model.repository.api.request("events/$id/views/","POST",JSONObject())}
        else runCatching{linked=rows(model.repository.load("services/$id/events/").value)}
        if(!item.isNull("owner_id"))runCatching{profile=model.repository.load("organizers/${item.getLong("owner_id")}/").value as JSONObject}
    }
    LaunchedEffect(id,state.user){
        if(state.user!=null&&!item.isNull("owner_id"))runCatching{
            val owner=item.getLong("owner_id")
            val ids=(model.lookup("me/follows/") as JSONObject).optJSONArray("organizer_ids")?:JSONArray()
            followsOrganizer=(0 until ids.length()).any{ids.optLong(it)==owner}
        }
    }
    val title=payload.optString("title",payload.optString("name"))
    val seriesCaption=label("series_register")
    val phone=payload.optString("phone").takeIf{it.isNotBlank()}
    val address=payload.optString("address").takeIf{it.isNotBlank()}
    val hasCoordinates=!payload.isNull("latitude")&&!payload.isNull("longitude")
    val infoRows=listOf("speaker_name" to "user","topic" to "info","contact_person" to "user","registration_contact" to "mail","address" to "map")
        .mapNotNull{(key,glyph)->payload.optString(key).takeIf{it.isNotBlank()}?.let{Triple(key,glyph,it)}}
    val price=if(!payload.isNull("price"))payload.optString("price") else null
    val links=listOf("online_url","registration_url").mapNotNull{key->payload.optString(key).takeIf{it.isNotBlank()}?.let{key to it}}
    val pdfId=if(!payload.isNull("pdf_id"))payload.getLong("pdf_id") else null
    val imageIds=payload.optJSONArray("image_ids")?:JSONArray()
    val photos=(0 until imageIds.length()).map{imageIds.getLong(it)}
    val occurrences=rows(item.optJSONArray("occurrences"))
    val report=FormSpec("reports/","POST","report",listOf(Field("reason","choice",listOf("spam","wrong_info","other")),Field("text","long",optional=true)),JSONObject().put("item_id",id))
    val duplicate=FormSpec("events/$id/duplicate/","POST","duplicate",listOf(Field("starts_at","date"),Field("time_zone"),Field("title",optional=true)))
    val isOwner=kind=="event"&&state.user?.optLong("id")==item.optLong("owner_id")
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=CatalogGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(CatalogGap)){
        item{
            CatalogDetailTitle(if(kind=="event")"events" else "services",title){
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                    payload.optString("mode").takeIf{it.isNotBlank()}?.let{StatusPill(label(it),Tone.Neutral)}
                    payload.optString("type").takeIf{it.isNotBlank()}?.let{StatusPill(label(it),Tone.Neutral)}
                    item.optString("status").takeIf{it.isNotBlank()&&it!="approved"}?.let{StatusPill(label(it),statusTone(it))}
                }
            }
        }
        item{
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(hasCoordinates)QuickAction("map",label("directions")){
                    DeviceActions.external(context,Uri.parse("geo:${payload.optDouble("latitude")},${payload.optDouble("longitude")}?q=${payload.optDouble("latitude")},${payload.optDouble("longitude")}"))
                }
                if(phone!=null)QuickAction("phone",label("call")){DeviceActions.external(context,Uri.parse("tel:$phone"))}
                if(address!=null)QuickAction("copy",label("copy_address")){DeviceActions.copy(context,address)}
                QuickAction("share",label("share")){DeviceActions.share(context,title,BuildConfig.SERVER_ORIGIN+"/${kind}s/$id/")}
            }
        }
        if(kind=="event"&&!item.isNull("id"))item{
            Button(onClick={requestPermission{confirm(seriesCaption){model.act("series/$id/registrations/")}}},Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(seriesCaption)}
        }
        payload.optString("description").takeIf{it.isNotBlank()}?.let{text->
            item{CatalogCard{Text(label("about_section"),style=MaterialTheme.typography.titleMedium);Text(text,style=MaterialTheme.typography.bodyLarge)}}
        }
        if(infoRows.isNotEmpty()||price!=null)item{
            GroupCard(label("details_section")){
                infoRows.forEachIndexed{index,(key,glyph,value)->
                    if(index>0)RowDivider()
                    InfoRow(glyph,label(key),value)
                }
                if(price!=null){if(infoRows.isNotEmpty())RowDivider();InfoRow("info",label("price"),price)}
            }
        }
        profile?.let{organizer->item{
            val name=organizer.optString("name");val organizerId=organizer.optLong("id")
            CatalogCard{
                Text(label("organizer_section"),style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Avatar(name)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                        Text(name,style=MaterialTheme.typography.titleMedium)
                        if(organizer.optBoolean("verified"))StatusPill(label("verified"),Tone.Success,glyph="verified")
                    }
                }
                organizer.optString("bio").takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                if(!organizer.isNull("photo_id"))PhotoGallery(model,listOf(organizer.getLong("photo_id")))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    FilledTonalButton(onClick={model.open(Screen("organizers/$organizerId/events/","events"))}){Text(label("events"))}
                    if(followsOrganizer)OutlinedButton(onClick={model.act("me/follows/organizers/$organizerId/","DELETE"){followsOrganizer=false}}){Text(label("unfollow"))}
                    else Button(onClick={model.act("me/follows/organizers/$organizerId/","PUT"){followsOrganizer=true}}){Text(label("follow"))}
                }
            }
        }}
        if(links.isNotEmpty()||pdfId!=null)item{
            GroupCard(label("links_section")){
                links.forEachIndexed{index,(key,url)->
                    if(index>0)RowDivider()
                    ActionRow("link",label(key)){DeviceActions.external(context,Uri.parse(url))}
                }
                if(pdfId!=null){
                    if(links.isNotEmpty())RowDivider()
                    ActionRow("download",label("download_pdf")){
                        scope.launch{try{DeviceActions.download(context,model.repository,"files/$pdfId/","event-$id.pdf","application/pdf")}catch(error:Exception){model.showError(error)}}
                    }
                }
            }
        }
        if(photos.isNotEmpty())item{
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){SectionHeader(label("photos_section"));PhotoGallery(model,photos)}
        }
        if(occurrences.isNotEmpty())item{SectionHeader(label("schedule_section"))}
        items(occurrences){row->
            val openOccurrence={model.open(Screen("occurrences/${row.getLong("id")}/?time_zone=${Uri.encode(ZoneId.systemDefault().id)}","events","occurrence",JSONObject().put("owner_id",item.optLong("owner_id"))))}
            CatalogCard(onClick=openOccurrence){
                if(row.optBoolean("archived")||row.optBoolean("cancelled"))FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    if(row.optBoolean("archived"))StatusPill(label("archive"),Tone.Neutral)
                    if(row.optBoolean("cancelled"))StatusPill(label("cancelled"),Tone.Error)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoLine("clock", technicalText(formatTime(context, row.optString("event_local_start")) +
                            " — " + formatTime(context, row.optString("event_local_end"))))
                        InfoLine("globe", eventZoneLabel(row.optString("time_zone")))
                        val local = displayDeviceTime(row)
                        if (local != null) InfoLine("clock", label("your_local_time") + " · " + technicalText(formatTime(context, local)))
                    }
                    AppGlyph("forward", Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if(linked.isNotEmpty()){
            item{SectionHeader(label("related_events"))}
            item{GroupCard{
                linked.forEachIndexed{index,row->
                    if(index>0)RowDivider()
                    ActionRow("events",row.optJSONObject("payload")?.optString("title").orEmpty()){model.open(Screen("events/${row.optLong("id")}/","events","detail"))}
                }
            }}
        }
        item{
            GroupCard(label("more_section")){
                ActionRow("alert",label("report")){edit(report)}
                if(isOwner){RowDivider();ActionRow("copy",label("duplicate")){edit(duplicate)}}
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun OccurrenceScreen(model:AppViewModel,state:UiState,edit:(FormSpec)->Unit,confirm:(String,()->Unit)->Unit,requestPermission:(()->Unit)->Unit){
    val row=state.data as? JSONObject ?: return
    if(!row.has("starts_at"))return
    val context=LocalContext.current;val scope=rememberCoroutineScope();val id=row.optLong("id")
    var roster by remember(id){mutableStateOf<List<JSONObject>?>(null)}
    var stats by remember(id){mutableStateOf<JSONObject?>(null)}
    LaunchedEffect(id,state.user){if(state.user!=null){runCatching{roster=rows(model.lookup("organizer/occurrences/$id/registrants/"))};runCatching{stats=model.lookup("organizer/occurrences/$id/stats/") as JSONObject}}}
    val readonly=row.optBoolean("archived")||row.optBoolean("cancelled")||OffsetDateTime.parse(row.getString("starts_at")).toInstant().isBefore(java.time.Instant.now())
    val registerCaption=label("register");val removeReminder=label("remove_reminder");val cancelCaption=label("cancel_event")
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=CatalogGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(CatalogGap)){
        item{
            CatalogDetailTitle("events",row.optJSONObject("payload")?.optString("title").orEmpty()){
                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    if(row.optBoolean("cancelled"))StatusPill(label("cancelled"),Tone.Error)
                    else if(row.optBoolean("archived"))StatusPill(label("archive"),Tone.Neutral)
                    else if(readonly)StatusPill(label("read_only"),Tone.Warning)
                }
            }
        }
        item{
            GroupCard{
                InfoRow("clock", stringResource(R.string.event_time_zone_label) + " · " + eventZoneLabel(row.optString("time_zone")),
                    formatTime(context, row.optString("event_local_start")))
                displayDeviceTime(row)?.let {
                    RowDivider()
                    InfoRow("globe", label("your_local_time"), formatTime(context, it))
                }
            }
            EventHijriCaption(row.optString("event_local_start"))
        }
        item{FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){QuickAction("events",label("add_calendar")){DeviceActions.calendar(context,row)}}}
        if(!readonly)item{
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                Button(onClick={requestPermission{confirm(registerCaption){model.act("occurrences/$id/registration/")}}},Modifier.fillMaxWidth().heightIn(min=52.dp)){Text(registerCaption)}
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    OutlinedButton(onClick={requestPermission{edit(FormSpec("occurrences/$id/reminder/","PUT","reminder",listOf(Field("offset_minutes","number"))))}},Modifier.weight(1f)){Text(label("reminder"))}
                    TextButton(onClick={confirm(removeReminder){model.act("occurrences/$id/reminder/","DELETE")}}){Text(removeReminder)}
                }
            }
        }
        if(roster!=null){
            item{SectionHeader(label("manage_section"))}
            stats?.let{value->item{
                Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                    listOf("views","registered","waitlisted","pending_reconfirm").chunked(2).forEach{pair->
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            pair.forEach{key->StatTile(value.optInt(key).toString(),label(key),Modifier.weight(1f))}
                        }
                    }
                }
            }}
            if(!readonly)item{
                GroupCard{
                    ActionRow("clock",label("reschedule")){
                        edit(FormSpec("occurrences/$id/reschedule/","POST","reschedule",listOf(Field("starts_at","date"),Field("duration_minutes","number"),Field("time_zone")),JSONObject().put("time_zone",row.getString("time_zone"))))
                    }
                    RowDivider()
                    ActionRow("alert",cancelCaption,destructive=true){confirm(cancelCaption){model.act("occurrences/$id/cancel/")}}
                }
            }
            item{
                GroupCard(label("export_section")){
                    listOf("csv","pdf","waitlist_csv","waitlist_pdf").forEachIndexed{index,format->
                        val ext=format.substringAfterLast('_');val path="organizer/occurrences/$id/registrants/export/?format=$ext"+if(format.startsWith("waitlist"))"&state=waitlisted"else ""
                        if(index>0)RowDivider()
                        ActionRow("download",label("export_$format")){
                            scope.launch{try{DeviceActions.download(context,model.repository,path,"registrants-$id.$ext",if(ext=="pdf")"application/pdf"else"text/csv")}catch(error:Exception){model.showError(error)}}
                        }
                    }
                }
            }
            items(roster.orEmpty()){entry->
                CatalogCard{
                    val name=entry.optString("name");val registrationState=entry.optString("state")
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                        Avatar(name,size=44.dp)
                        Column(Modifier.weight(1f)){
                            Text(name,style=MaterialTheme.typography.titleSmall)
                            Text(entry.optString("email"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(label(registrationState),statusTone(registrationState))
                    }
                    TextButton(onClick={edit(FormSpec("organizer/registrations/${entry.optLong("id")}/remove/","POST","remove_registration",listOf(Field("reason","long"))))},
                        colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.error)){Text(label("remove_registration"))}
                }
            }
        }
    }
}


@Composable
private fun eventZoneLabel(id: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return if (id == "Asia/Damascus") stringResource(R.string.map_location_zone)
    else runCatching { ZoneId.of(id).getDisplayName(TextStyle.FULL, locale) }.getOrDefault(technicalText(id))
}

private fun displayDeviceTime(row: JSONObject): String? = runCatching {
    val event = OffsetDateTime.parse(row.getString("event_local_start"))
    val local = event.atZoneSameInstant(ZoneId.systemDefault()).toOffsetDateTime()
    local.toString().takeIf { local.offset != event.offset }
}.getOrNull()
