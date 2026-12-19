package org.munassiq.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import org.munassiq.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

fun rows(value: Any?): List<JSONObject> {
    val array=if(value is JSONArray)value else (value as? JSONObject)?.optJSONArray("results") ?: JSONArray()
    return (0 until array.length()).mapNotNull{array.optJSONObject(it)}
}

@Composable
fun Selection(caption: String, value: String, choices: List<Pair<String, String>>, onSelect: (String) -> Unit) =
    CatalogDropdown(caption, value, choices, onSelect)

@OptIn(ExperimentalLayoutApi::class)
@Composable fun FormsScreen(model: AppViewModel,spec: FormSpec,done:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val values=remember(spec){mutableStateMapOf<String,String>().apply{
        spec.fields.forEach{field->put(field.key,if(spec.initial.has(field.key)&&!spec.initial.isNull(field.key))spec.initial.opt(field.key)?.toString().orEmpty() else when(field.key){
            "time_zone"->ZoneId.systemDefault().id; "duration_minutes"->"60";"seat_limit"->"20";"occurrence_count"->"1";"cancellation_cutoff_minutes"->"60";"language"->context.resources.configuration.locales[0].language
            else->if(field.type=="choice")field.choices.firstOrNull().orEmpty() else ""
        })}
    }}
    var policy by remember(spec){mutableStateOf<JSONObject?>(null)}
    var pendingUpload by remember{mutableStateOf<Field?>(null)}
    var credential by remember{mutableStateOf<ByteArray?>(null)}
    var error by remember{mutableStateOf<String?>(null)}
    var working by remember{mutableStateOf(false)}
    var duplicateConfirm by remember{mutableStateOf(false)}
    var showDuplicate by remember{mutableStateOf(false)}
    val choices=remember(spec){mutableStateMapOf<String,List<Pair<String,String>>>()}
    LaunchedEffect(spec){
        try {
            if(spec.title=="signup")policy=model.lookup("policies/current/") as JSONObject
            for(field in spec.fields.filter{it.type in listOf("countries","categories","currencies")}){
                val result=model.lookup(field.type+"/")
                choices[field.key]=rows(result).map{row-> row.getLong("id").toString() to (row.optJSONObject("payload")?.optString("name") ?: row.optString(if(context.resources.configuration.locales[0].language=="ar")"name_ar" else "name_en"))}
            }
        }catch(exception:Exception){error=localizedError(context,exception)}
    }
    val filePicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri:Uri?->
        val field=pendingUpload
        if(uri!=null&&field!=null)scope.launch{
            working=true
            try {
                val bytes=withContext(Dispatchers.IO){context.contentResolver.openInputStream(uri)?.use { stream->
                    val buffer=java.io.ByteArrayOutputStream();val block=ByteArray(8192)
                    while(true){val count=stream.read(block);if(count<0)break;buffer.write(block,0,count);if(buffer.size()>5*1024*1024)throw InputProblem(context.getString(org.munassiq.app.R.string.file_limit_error))}
                    buffer.toByteArray()
                }?:throw InputProblem(context.getString(org.munassiq.app.R.string.attachment_unreadable))}
                if(field.type=="credential")credential=bytes
                else {
                    val uploaded=model.repository.api.upload(if(field.type=="pdf")"uploads/event-pdfs/" else "uploads/images/",bytes)
                    if(field.type=="images"){
                        val ids=runCatching{JSONArray(values[field.key].orEmpty())}.getOrDefault(JSONArray())
                        ids.put(uploaded.getLong("id"));values[field.key]=ids.toString()
                    }else values[field.key]=uploaded.getLong("id").toString()
                }
            }catch(exception:Exception){error=localizedError(context,exception)}
            finally{working=false}
        }
    }
    val optionalText=label("optional")
    val missing=label("check_required")
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=CatalogGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(CatalogGap)){
            policy?.let{row->CatalogCard{Text(row.optString(if(context.resources.configuration.locales[0].language=="ar")"terms_ar" else "terms_en"),style=MaterialTheme.typography.bodyMedium);Text(row.optString(if(context.resources.configuration.locales[0].language=="ar")"privacy_ar" else "privacy_en"),style=MaterialTheme.typography.bodyMedium)}}
            for(field in spec.fields){
                val caption=label(field.key)+if(field.optional)" · $optionalText" else ""
                when(field.type){
                    "boolean"->Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                        ToggleRow(caption,values[field.key]=="true"){values[field.key]=it.toString()}
                    }
                    "choice"->if(field.choices.size<=3)Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                        Text(caption,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        ChoiceChips(field.choices.map{it to label(it)},values[field.key].orEmpty()){values[field.key]=it}
                    } else Selection(caption,values[field.key].orEmpty(),field.choices.map{it to label(it)}){values[field.key]=it}
                    "countries","currencies"->Selection(caption,values[field.key].orEmpty(),(if(field.optional)listOf("" to label("none")) else emptyList())+choices[field.key].orEmpty()){values[field.key]=it;if(field.type=="countries")values["city_id"]=""}
                    "categories"->{
                        val selected=runCatching{JSONArray(values[field.key].orEmpty())}.getOrDefault(JSONArray())
                        val ids=(0 until selected.length()).map{selected.getString(it)}.toSet()
                        Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text(caption,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            MultiChoiceChips(choices[field.key].orEmpty(),ids){id,checked->values[field.key]=JSONArray(if(checked)ids+id else ids-id).toString()}
                        }
                    }
                    "cities"->ReferencePicker(model,caption,values[field.key].orEmpty(),"cities/"+(values["country_id"]?.takeIf{it.isNotBlank()}?.let{"?country=$it"}?:""),field.optional){values[field.key]=it}
                    "services"->ReferencePicker(model,caption,values[field.key].orEmpty(),"services/",field.optional){values[field.key]=it}
                    "date"->DateTimeEntry(caption,values[field.key].orEmpty(),values["time_zone"]?:ZoneId.systemDefault().id){values[field.key]=it}
                    "image","images","pdf","credential"->{
                        val count=if(field.type=="images")runCatching{JSONArray(values[field.key].orEmpty()).length()}.getOrDefault(0) else if(field.type=="credential"&&credential!=null)1 else if(values[field.key].isNullOrBlank())0 else 1
                        Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                                Text(caption,style=MaterialTheme.typography.labelLarge)
                                Text(count.toString()+" · "+label("attachments"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                if(field.type in listOf("images","image")) {
                                    val photoIds=if(field.type=="images")runCatching{val array=JSONArray(values[field.key].orEmpty());(0 until array.length()).map{array.getLong(it)}}.getOrDefault(emptyList()) else listOfNotNull(values[field.key]?.toLongOrNull())
                                    PhotoGallery(model,photoIds){removed->values[field.key]=if(field.type=="images")JSONArray(photoIds.filter{it!=removed}).toString() else ""}
                                }
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    OutlinedButton(enabled=!working&&(field.type!="images"||count<(if(spec.path.startsWith("events/"))3 else 5)),onClick={pendingUpload=field;filePicker.launch(if(field.type=="pdf")"application/pdf" else if(field.type=="credential")"*/*" else "image/*")}){Text(label("choose_file"))}
                                    TextButton(onClick={values[field.key]=if(field.type=="images")"[]" else "";if(field.type=="credential")credential=null}){Text(label("remove"))}
                                }
                            }
                        }
                    }
                    "text"->if(field.key in listOf("quiet_start","quiet_end"))TimeEntry(caption,values[field.key].orEmpty()){values[field.key]=it}
                        else CatalogField(caption, values[field.key].orEmpty(), { values[field.key] = it }, keyboard = KeyboardOptions(keyboardType = when (field.key) {"email" -> KeyboardType.Email; "phone" -> KeyboardType.Phone; else -> KeyboardType.Text}))
                    "password" -> key(spec.path, field.key) {
                        var visible by remember { mutableStateOf(false) }
                        CatalogField(caption, values[field.key].orEmpty(), { values[field.key] = it },
                            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                            transformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailing = { PasswordVisibility(visible) { visible = !visible } })
                    }
                    "hours"->HoursEditor(values[field.key].orEmpty()){values[field.key]=it}
                    else->OutlinedTextField(values[field.key].orEmpty(),{values[field.key]=it},label={Text(caption)},modifier=Modifier.fillMaxWidth(),
                        keyboardOptions=KeyboardOptions(keyboardType=when{field.type=="password"->KeyboardType.Password;field.type=="number"->KeyboardType.Decimal;field.key=="email"->KeyboardType.Email;field.key=="phone"->KeyboardType.Phone;else->KeyboardType.Text}),
                        visualTransformation=if(field.type=="password")PasswordVisualTransformation() else VisualTransformation.None,
                        supportingText={if(field.type=="date")Text(label("date_hint"))},minLines=if(field.type=="long")3 else 1)
                }
            }
            if(spec.fields.any{it.key=="latitude"}){
                Text(label("pick_place"),style=MaterialTheme.typography.titleSmall)
                MapScreen(model,picker=true,initialLatitude=spec.initial.optDouble("latitude").takeIf{it.isFinite()},initialLongitude=spec.initial.optDouble("longitude").takeIf{it.isFinite()},onPick={lat,lon->values["latitude"]=lat.toString();values["longitude"]=lon.toString()})
            }
        }
        // Save area stays visible while the form scrolls, so validation messages are never off-screen.
        Surface(tonalElevation=3.dp,shadowElevation=8.dp){
            Column(Modifier.fillMaxWidth().padding(horizontal=CatalogGutter,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
                error?.let{message->
                    Box(Modifier.heightIn(max=180.dp).verticalScroll(rememberScrollState())){
                        InlineBanner(message,Tone.Error,live=true,onDismiss={error=null},dismissDescription=label("close"))
                    }
                }
                if(showDuplicate)Surface(shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                    ToggleRow(label("confirm_duplicate"),duplicateConfirm){duplicateConfirm=it}
                }
                ProgressButton(formSubmitLabel(spec),modifier=Modifier.fillMaxWidth(),busy=working,
                    destructive=spec.title == "delete_account",onClick={scope.launch{
            working=true;error=null
            try{
                val body=JSONObject()
                for(field in spec.fields){
                    val rawValue=values[field.key].orEmpty()
                    val value=if(field.type in listOf("number","date")||field.key in listOf("phone","quiet_start","quiet_end"))normalizedInput(rawValue) else rawValue
                    if(field.type=="credential")continue
                    if(value.isBlank()&&!field.optional&&field.type !in listOf("images","image","pdf","boolean"))throw InputProblem(missing)
                    if(value.isBlank()&&field.type in listOf("images","hours")){body.put(field.key,JSONArray());continue}
                    if(value.isBlank()&&field.optional){if(field.key !in listOf("phone","contact_person","bio","description","registration_contact","registration_url","address","online_url"))body.put(field.key,JSONObject.NULL) else body.put(field.key,"");continue}
                    try {
                    body.put(field.key,when(field.type){
                        "boolean"->value=="true"
                        "categories","images","hours"->runCatching{JSONArray(value)}.getOrDefault(JSONArray())
                        "countries","cities","services","currencies","image","pdf"->if(value.isBlank())JSONObject.NULL else value.toLong()
                        "number"->{val number=normalizedInput(value);if(field.key=="price"){val price=number.toBigDecimal();require(price.signum()>=0);price.toPlainString()}else if(field.key in listOf("latitude","longitude")){val parsed=number.toDouble();require(parsed.isFinite());parsed}else number.toInt()}
                        "date"->{val zone=ZoneId.of(values["time_zone"]?:"UTC");runCatching{OffsetDateTime.parse(value).toString()}.getOrElse{val date=LocalDateTime.parse(value.replace(' ','T'));if(zone.rules.getValidOffsets(date).size!=1)throw java.time.DateTimeException("Ambiguous or nonexistent local time");date.atZone(zone).toOffsetDateTime().toString()}}
                        else->if(field.key in listOf("quiet_start","quiet_end")&&value.isNotBlank())java.time.LocalTime.parse(value).toString() else value
                    })
                    } catch(failure:Exception) {
                        val resource=context.resources.getIdentifier(field.key,"string",context.packageName)
                        val caption=if(resource!=0)context.getString(resource) else context.getString(org.munassiq.app.R.string.details)
                        throw InputProblem(caption+": "+localizedError(context,failure))
                    }
                }
                if(spec.title=="signup"){if(!body.optBoolean("consent"))throw InputProblem(missing);body.put("policy_id",policy?.getLong("id")?:throw InputProblem(missing))}
                if(spec.title=="delete_account"){if(!body.optBoolean("confirm"))throw InputProblem(missing);body.remove("confirm")}
                if(spec.title=="report")body.put("item_id",spec.initial.getLong("item_id"))
                if(spec.path=="services/"&&!duplicateConfirm){
                    val check=model.lookupDuplicate(body.getString("name"))
                    if(check){showDuplicate=true;throw InputProblem(context.getString(org.munassiq.app.R.string.confirm_duplicate))}
                }
                val response=if(spec.title=="apply")model.repository.api.upload(spec.path,credential?:throw InputProblem(missing),body,"credential")
                    else model.repository.mutate(spec.path,spec.method,body)
                if(spec.title=="signup")model.repository.vault.save(response as JSONObject)
                if(spec.title=="signup")org.munassiq.app.notifications.DeviceSync.enqueue(context)
                if(spec.title in listOf("delete_account","password"))model.repository.clearLocal()
                if(body.optString("language") in listOf("ar","en")){
                    context.getSharedPreferences("display",android.content.Context.MODE_PRIVATE).edit().putString("language",body.getString("language")).apply()
                }
                done()
                if(body.optString("language") in listOf("ar","en"))(context as? android.app.Activity)?.recreate()
            }catch(exception:Exception){error=localizedError(context,exception)}
            finally{working=false}
        }})
            }
        }
    }
}

private suspend fun AppViewModel.lookupDuplicate(name:String)= (repository.api.request("services/duplicate-check/","POST",JSONObject().put("name",name)) as JSONObject).optBoolean("similar_name_exists")

@Composable
private fun HoursEditor(raw: String, onChange: (String) -> Unit) {
    val values = remember(raw) { runCatching { JSONArray(raw) }.getOrDefault(JSONArray()) }
    var activeDay by remember { mutableStateOf<Int?>(null) }
    val days = (0..6).toList()
    GroupCard(label("hours")) {
        for ((position, day) in days.withIndex()) key(day) {
            if (position > 0) RowDivider()
            val ranges = (0 until values.length()).filter { values.optJSONObject(it)?.optInt("day", -1) == day }
            val summary = ranges.joinToString { index ->
                val row = values.getJSONObject(index)
                technicalText(row.optString("start") + "–" + row.optString("end"))
            }
            CatalogScheduleDay(label("weekday_$day"), if (summary.isBlank()) label("none") else summary, expanded = activeDay == day,
                onToggle = { activeDay = day.takeUnless { activeDay == day } }) {
                for (index in ranges) key(index) {
                    val row = values.getJSONObject(index)
                    fun update(field: String, value: String) {
                        val changed = JSONArray(raw)
                        changed.getJSONObject(index).put(field, value)
                        onChange(changed.toString())
                    }
                    Selection(label("day"), day.toString(), days.map { it.toString() to label("weekday_$it") }) {
                        activeDay = it.toInt()
                        val changed = JSONArray(raw)
                        changed.getJSONObject(index).put("day", it.toInt())
                        onChange(changed.toString())
                    }
                    CatalogTimeRange(start = { modifier ->
                        Box(modifier) {
                            TimeEntry(label("from"), row.optString("start")) { update("start", normalizedInput(it)) }
                        }
                    }, end = { modifier ->
                        Box(modifier) {
                            TimeEntry(label("until"), row.optString("end")) { update("end", normalizedInput(it)) }
                        }
                    })
                    TextButton(onClick = {
                        val changed = JSONArray(raw)
                        changed.remove(index)
                        onChange(changed.toString())
                    }) { Text(label("remove"), color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        GroupCardBody {
            OutlinedButton(onClick = {
                activeDay = 0
                val changed = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
                changed.put(JSONObject().put("day", 0).put("start", "09:00").put("end", "17:00"))
                onChange(changed.toString())
            }) { Text(label("add_hours")) }
        }
    }
}
