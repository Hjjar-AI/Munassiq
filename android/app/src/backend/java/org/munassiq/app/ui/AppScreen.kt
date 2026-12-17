package org.munassiq.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONArray
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.notifications.DeviceSync
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun destination(key: String) = when (key) {
    "map" -> Screen("map/services/", "map", "map")
    "registrations" -> Screen("me/registrations/", key)
    "mine" -> Screen("me/items/", key)
    else -> Screen("$key/" + (if (key == "events") "?sort=date" else ""), key)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AppScreen(model:AppViewModel){
    val state by model.state.collectAsStateWithLifecycle()
    val context=LocalContext.current
    val prefs=remember{context.getSharedPreferences("display",Context.MODE_PRIVATE)}
    var onboarding by remember{mutableStateOf(!prefs.getBoolean("onboarding_seen",false))}
    var editor by remember{mutableStateOf<FormSpec?>(null)}
    var confirmation by remember{mutableStateOf<Pair<String,()->Unit>?>(null)}
    var permissionAction by remember{mutableStateOf<(() -> Unit)?>(null)}
    var banners by remember(state.user){mutableStateOf(emptyList<JSONObject>())}
    val snackbar=remember{SnackbarHostState()}
    LaunchedEffect(state.screen.path,state.user){if(state.screen.title=="events")runCatching{banners=rows(model.lookup("announcements/"))}}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        DeviceSync.enqueue(context);permissionAction?.invoke();permissionAction=null
    }
    fun withNotificationPermission(action:()->Unit){
        if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){permissionAction=action;permission.launch(Manifest.permission.POST_NOTIFICATIONS)}
        else{DeviceSync.enqueue(context);action()}
    }
    fun confirm(title:String,action:()->Unit){confirmation=title to action}
    val dark=when(prefs.getString("theme","system")){"dark"->true;"light"->false;else->isSystemInDarkTheme()}
    MunassiqTheme(dark){
        // Back leaves the app from a top-level destination; it only needs intercepting when something is on top.
        BackHandler(enabled=editor!=null||state.depth>0){if(editor!=null)editor=null else model.back()}
        val form=editor
        val showBack=form!=null||state.depth>0
        val showBottomBar=form==null&&state.depth==0&&state.screen.kind in listOf("list","map")
        val showChips=showBottomBar&&state.screen.kind=="list"
        val headerTitle=label(form?.title?:when(state.screen.kind){"detail","occurrence"->"details";else->state.screen.title})
        val messageText=state.message?.let{label(it)}
        LaunchedEffect(messageText){
            if(messageText!=null)snackbar.showSnackbar(messageText,withDismissAction=true,duration=SnackbarDuration.Long)
        }
        Scaffold(containerColor=MaterialTheme.colorScheme.background,
            snackbarHost={SnackbarHost(snackbar)},
            topBar={Column{
                AppHeader(headerTitle,showBack,
                    onBack={if(editor!=null)editor=null else model.back()},
                    onSettings={editor=null;if(state.screen.kind!="settings")model.open(Screen("","settings","settings"))})
                if(showChips)LazyRow(Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=20.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    items(listOf("categories","mine")){key->
                        FilterChip(selected=state.screen.title==key,onClick={model.openTop(destination(key))},label={Text(label(key))},
                            leadingIcon={AppGlyph(if(key=="categories")"filter" else "registrations",Modifier.size(16.dp),MaterialTheme.colorScheme.onSurfaceVariant)})
                    }
                }
            }},
            bottomBar={if(showBottomBar)NavigationBar(containerColor=MaterialTheme.colorScheme.surface,tonalElevation=2.dp){
                for(key in listOf("events","services","map","registrations")){
                    val selected=state.screen.title==key
                    NavigationBarItem(
                        selected=selected,
                        onClick={model.openTop(destination(key))},
                        icon={AppGlyph(key,color=if(selected)MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)},
                        label={Text(label(key),style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)}
                    )
                }
            }}
        ){padding->Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()){
            if(BuildConfig.IS_VALIDATION)InlineBanner(label("validation_build"),Tone.Warning,Modifier.padding(horizontal=20.dp,vertical=4.dp))
            state.error?.let{message->
                InlineBanner(if(message in listOf("session_expired","request_failed","connection_failed"))label(message) else message,Tone.Error,
                    Modifier.padding(horizontal=20.dp,vertical=4.dp),live=true,onDismiss={model.clearError()},dismissDescription=label("close"))
            }
            if(state.offline)InlineBanner(label("offline"),Tone.Warning,Modifier.padding(horizontal=20.dp,vertical=4.dp),glyph="alert",
                actionLabel=label("retry"),onAction={model.refresh()})
            if(state.busy&&state.screen.kind!="list")LinearProgressIndicator(Modifier.fillMaxWidth())
            if(form!=null){FormsScreen(model,form){editor=null;model.refresh()}}
            else when(state.screen.kind){
                "login"->LoginScreen(model,state.busy){editor=NativeForms.account(it)}
                "settings"->SettingsScreen(model,{editor=it})
                "map"->MapScreen(model)
                "detail"->DetailScreen(model,state,{editor=it},{title,act->confirm(title,act)},{withNotificationPermission(it)})
                "occurrence"->OccurrenceScreen(model,state,{editor=it},{title,act->confirm(title,act)},{withNotificationPermission(it)})
                "policies"->PoliciesScreen(state.data as? JSONObject)
                "follows"->FollowsScreen(model,state,{title,act->confirm(title,act)})
                else->ListScreen(model,state,banners,{editor=it},{title,act->confirm(title,act)})
            }
        }}
        confirmation?.let{(title,action)->AlertDialog(onDismissRequest={confirmation=null},title={Text(title)},text={Text(label("confirm_action"))},confirmButton={TextButton(onClick={confirmation=null;action()}){Text(label("confirm"))}},dismissButton={TextButton(onClick={confirmation=null}){Text(label("back"))}})}
        if(onboarding){
            val finish={onboarding=false;prefs.edit().putBoolean("onboarding_seen",true).apply()}
            AlertDialog(onDismissRequest=finish,
                icon={AppGlyph("events",Modifier.size(32.dp))},
                title={Text(label("app_name"))},
                text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Text(label("onboarding_intro"))
                    Text(label("privacy_intro"),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }},
                confirmButton={Button(onClick=finish){Text(label("get_started"))}})
        }
    }
}

@Composable private fun AppHeader(title:String,showBack:Boolean,onBack:()->Unit,onSettings:()->Unit){
    val back=label("back");val settings=label("settings")
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start=if(showBack)8.dp else 20.dp,end=8.dp,top=8.dp,bottom=4.dp),verticalAlignment=Alignment.CenterVertically){
        if(showBack)IconButton(onClick=onBack){
            AppGlyph("back",Modifier.size(24.dp).semantics{contentDescription=back},MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f)){
            if(!showBack)Text(label("app_name"),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelLarge)
            Text(title,style=if(showBack)MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        IconButton(onClick=onSettings){
            AppGlyph("settings",Modifier.size(24.dp).semantics{contentDescription=settings},MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ListScreen(model:AppViewModel,state:UiState,banners:List<JSONObject>,edit:(FormSpec)->Unit,confirm:(String,()->Unit)->Unit){
    val title=state.screen.title
    val entries=rows(state.data)
    val arabic=isArabic()
    val isOrganizer=state.user?.optJSONArray("roles")?.toString()?.contains("organizer")==true
    var followedCategories by remember(state.user){mutableStateOf(emptySet<Long>())}
    LaunchedEffect(title,state.user){
        if(title=="categories"&&state.user!=null)runCatching{
            val ids=(model.lookup("me/follows/") as JSONObject).optJSONArray("category_ids")?:JSONArray()
            followedCategories=(0 until ids.length()).map{ids.getLong(it)}.toSet()
        }
    }
    PullToRefreshBox(isRefreshing=state.busy,onRefresh={model.refresh()},modifier=Modifier.fillMaxSize()){
        LazyColumn(Modifier.fillMaxSize().padding(horizontal=20.dp),contentPadding=PaddingValues(top=8.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            if(title in listOf("events","services"))item{BrowseIntro(title)}
            if(title=="events")items(banners){banner->
                AnnouncementCard(banner.optString(if(arabic)"title_ar" else "title_en"),banner.optString(if(arabic)"body_ar" else "body_en"))
            }
            if(title in listOf("events","services"))item{FilterBar(model,title)}
            if(title=="mine"&&isOrganizer)item{
                CatalogCard{
                    Text(label("organizer_guide"),style=MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Button(onClick={edit(NativeForms.content("event"))}){Text(label("new_event"))}
                        FilledTonalButton(onClick={edit(NativeForms.content("service"))}){Text(label("new_service"))}
                    }
                }
            }
            if(state.busy&&entries.isEmpty())items(3){SkeletonCard()}
            items(entries,key={it.optLong("id")}){row->
                CatalogRow(model,state,row,edit,confirm,followedCategories){id,followed->
                    followedCategories=if(followed)followedCategories+id else followedCategories-id
                }
            }
            val value=state.data as? JSONObject
            if(value?.optInt("next_page",0)?.let{it>0}==true)item{OutlinedButton(modifier=Modifier.fillMaxWidth(),onClick={
                val path=state.screen.path.substringBefore('?');val query=Uri.parse(state.screen.path).buildUpon().clearQuery()
                val original=Uri.parse(state.screen.path)
                original.queryParameterNames.filter{it!="page"}.forEach{query.appendQueryParameter(it,original.getQueryParameter(it))}
                query.appendQueryParameter("page",value.getInt("next_page").toString());model.open(state.screen.copy(path=path+"?"+query.build().encodedQuery))
            }){Text(label("next"))}}
            if(entries.isEmpty()&&!state.busy)item{
                if(state.user==null&&title in listOf("registrations","mine"))
                    EmptyState("user",label("signin_to_view"),actionLabel=label("login"),onAction={model.open(Screen("","login","login"))})
                else EmptyState(if(title=="registrations")"registrations" else "search",label("empty"),
                    body=label(when(title){"registrations"->"empty_registrations";"mine"->"empty_mine";else->"no_results_hint"}))
            }
            item{Text("GeoNames · CC BY 4.0",Modifier.fillMaxWidth(),style=MaterialTheme.typography.labelSmall,
                color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)}
        }
    }
}

private fun rowHeading(row:JSONObject,payload:JSONObject?,arabic:Boolean,fallback:String):String=
    payload?.optString("title",payload.optString("name"))?:row.optString("name",row.optString(if(arabic)"name_ar" else "name_en",fallback))

@Composable private fun CatalogRow(
    model:AppViewModel,state:UiState,row:JSONObject,edit:(FormSpec)->Unit,confirm:(String,()->Unit)->Unit,
    followedCategories:Set<Long>,onFollowChanged:(Long,Boolean)->Unit
){
    val arabic=isArabic()
    val payload=row.optJSONObject("payload")
    val screenTitle=state.screen.title
    val zone=Uri.encode(ZoneId.systemDefault().id)
    val id=row.optLong("id")
    when{
        row.has("occurrence_id")->{
            var registrationTitle by remember(id){mutableStateOf("")}
            LaunchedEffect(row.optLong("occurrence_id")){
                runCatching{registrationTitle=(model.repository.load("occurrences/${row.optLong("occurrence_id")}/").value as JSONObject).optJSONObject("payload")?.optString("title").orEmpty()}
            }
            val cancelCaption=label("cancel_registration");val reconfirmCaption=label("reconfirm")
            RegistrationCard(registrationTitle.ifBlank{rowHeading(row,payload,arabic,label("registration"))},row.optString("state"),
                onOpen={model.open(Screen("occurrences/${row.getLong("occurrence_id")}/?time_zone=$zone","events","occurrence"))},
                onCancel={confirm(cancelCaption){model.act("registrations/${row.getLong("id")}/cancel/")}},
                onReconfirm={confirm(reconfirmCaption){model.act("registrations/${row.getLong("id")}/reconfirm/")}})
        }
        payload!=null->{
            val kind=row.optString("kind","event")
            val kindKey=if(kind=="service")"services" else if(kind=="event")"events" else screenTitle
            ListingCard(row,payload,rowHeading(row,payload,arabic,label("details")),kindKey,if(kind=="service")"services" else "events",
                onOpen={model.open(Screen("${kind}s/${row.getLong("id")}/?time_zone=$zone",if(kind=="event")"events" else "services","detail"))},
                onEdit=if(screenTitle=="mine")({edit(NativeForms.content(kind,row.getLong("id"),payload))}) else null)
        }
        screenTitle=="categories"->{
            val followed=id in followedCategories
            CategoryCard(rowHeading(row,payload,arabic,label("categories")),followed,
                onEvents={model.open(Screen("events/?category=$id","events"))},
                onToggleFollow={model.act("me/follows/categories/$id/",if(followed)"DELETE" else "PUT"){onFollowChanged(id,!followed)}})
        }
        screenTitle=="requests"->RequestCard(rowHeading(row,payload,arabic,label("requests")),row.optString("status"),row.optString("decision_reason"))
        else->CatalogCard{Text(rowHeading(row,payload,arabic,label("details")),style=MaterialTheme.typography.titleMedium)}
    }
}

@Composable private fun PoliciesScreen(value:JSONObject?){
    val arabic=isArabic()
    val terms=value?.optString(if(arabic)"terms_ar" else "terms_en").orEmpty()
    val privacy=value?.optString(if(arabic)"privacy_ar" else "privacy_en").orEmpty()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=20.dp),contentPadding=PaddingValues(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        if(terms.isBlank()&&privacy.isBlank())items(2){SkeletonCard()}
        else{
            item{CatalogCard{Text(label("terms_title"),style=MaterialTheme.typography.titleMedium);Text(terms,style=MaterialTheme.typography.bodyMedium)}}
            item{CatalogCard{Text(label("privacy_title"),style=MaterialTheme.typography.titleMedium);Text(privacy,style=MaterialTheme.typography.bodyMedium)}}
        }
    }
}

@Composable private fun LoginScreen(model:AppViewModel,busy:Boolean,form:(String)->Unit){
    var email by remember{mutableStateOf("")};var password by remember{mutableStateOf("")};var visible by remember{mutableStateOf(false)}
    val ready=email.isNotBlank()&&password.isNotEmpty()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Surface(shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.primaryContainer){
            Row(Modifier.fillMaxWidth().padding(22.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically){
                Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surface.copy(alpha=.65f)){AppGlyph("user",Modifier.padding(14.dp).size(30.dp))}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(label("login"),style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(label("guest_hint"),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        OutlinedTextField(email,{email=it},Modifier.fillMaxWidth(),label={Text(label("email"))},singleLine=true,
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email,imeAction=ImeAction.Next))
        OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text(label("password"))},singleLine=true,
            visualTransformation=if(visible)VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon={TextButton(onClick={visible=!visible}){Text(label(if(visible)"hide_password" else "show_password"))}},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,imeAction=ImeAction.Done),
            keyboardActions=KeyboardActions(onDone={if(ready&&!busy)model.login(email,password)}))
        ProgressButton(label("login"),{model.login(email,password)},Modifier.fillMaxWidth(),enabled=ready,busy=busy)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            TextButton(onClick={form("signup")}){Text(label("signup"))};TextButton(onClick={form("forgot")}){Text(label("forgot"))}
        }
    }
}

@Composable private fun FilterBar(model:AppViewModel,kind:String){
    var expanded by remember(kind){mutableStateOf(false)}
    var query by remember(kind){mutableStateOf("")};var archive by remember(kind){mutableStateOf(false)};var open by remember(kind){mutableStateOf(false)}
    var country by remember(kind){mutableStateOf("")};var city by remember(kind){mutableStateOf("")};var category by remember(kind){mutableStateOf("")};var sort by remember(kind){mutableStateOf(if(kind=="events")"date" else "name")};var currency by remember(kind){mutableStateOf("")}
    val options=remember{mutableStateMapOf<String,List<Pair<String,String>>>()}
    val arabic=isArabic()
    LaunchedEffect(kind){for(key in listOf("countries","categories","currencies"))runCatching{options[key]=rows(model.lookup("$key/")).map{it.getLong("id").toString() to it.optString(if(arabic)"name_ar" else "name_en")}}}
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        CatalogSearch(query) { query = it }
        TextButton(onClick={expanded=!expanded}){
            AppGlyph("filter",Modifier.size(18.dp),LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(label(if(expanded)"hide_filters" else "advanced_filters"))
        }
        AnimatedVisibility(expanded){
            Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Selection(label("country_id"),country,listOf("" to label("all"))+options["countries"].orEmpty()){country=it;city=""}
                    ReferencePicker(model,label("city_id"),city,"cities/"+(if(country.isBlank())"" else "?country=$country"),true){city=it}
                    Selection(label("category_ids"),category,listOf("" to label("all"))+options["categories"].orEmpty()){category=it}
                    Selection(label("sort"),sort,(if(kind=="events")listOf("date","name")else listOf("name","price")).map{it to label(it)}){sort=it}
                    if(kind=="services"){
                        ToggleRow(label("open_now"),open){open=it}
                        Selection(label("currency_id"),currency,listOf("" to label("none"))+options["currencies"].orEmpty()){currency=it}
                    }else ToggleRow(label("archive"),archive){archive=it}
                }
            }
        }
        Button(modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),onClick={
            val params=Uri.Builder().appendQueryParameter("q",query).appendQueryParameter("sort",sort)
            if(country.isNotBlank())params.appendQueryParameter("country",country)
            if(city.isNotBlank())params.appendQueryParameter("city",city)
            if(category.isNotBlank())params.appendQueryParameter("category",category)
            if(currency.isNotBlank())params.appendQueryParameter("currency",currency)
            if(archive)params.appendQueryParameter("archive","true")
            if(open)params.appendQueryParameter("open_now","true")
            model.open(Screen("$kind/?"+params.build().encodedQuery,kind))
        }){Text(label("apply_filters"))}
    }
}

fun formatTime(context:Context,value:String):String = runCatching{
    val date=OffsetDateTime.parse(value)
    val hijri=context.getSharedPreferences("display",Context.MODE_PRIVATE).getBoolean("hijri",false)
    val formatter=DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm",context.resources.configuration.locales[0]).withDecimalStyle(java.time.format.DecimalStyle.of(android.content.res.Resources.getSystem().configuration.locales[0]))
    if(hijri)formatter.withChronology(java.time.chrono.HijrahChronology.INSTANCE).format(date) else formatter.format(date)
}.getOrDefault(value)

@Composable private fun FollowsScreen(model:AppViewModel,state:UiState,confirm:(String,()->Unit)->Unit){
    val context=LocalContext.current
    val data=state.data as? JSONObject
    var followed by remember(data){mutableStateOf(emptyList<Triple<String,Long,String>>())}
    LaunchedEffect(data){
        val result=mutableListOf<Triple<String,Long,String>>()
        val categories=runCatching{rows(model.lookup("categories/"))}.getOrDefault(emptyList())
        for(kind in listOf("organizer","category")){
            val ids=data?.optJSONArray("${kind}_ids")?:JSONArray()
            for(index in 0 until ids.length()){
                val id=ids.optLong(index)
                val name=if(kind=="organizer")runCatching{(model.lookup("organizers/$id/") as JSONObject).optString("name")}.getOrDefault(context.getString(org.munassiq.app.R.string.organizer))
                    else categories.firstOrNull{it.optLong("id")==id}?.optString(if(context.resources.configuration.locales[0].language=="ar")"name_ar"else"name_en")?:context.getString(org.munassiq.app.R.string.categories)
                result+=Triple(kind,id,name)
            }
        }
        followed=result
    }
    val caption=label("unfollow")
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=20.dp),contentPadding=PaddingValues(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        if(followed.isEmpty())item{EmptyState("star",label("empty"))}
        items(followed){(kind,id,name)->
            CatalogCard{
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    if(kind=="organizer")Avatar(name,size=44.dp)
                    else Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.primaryContainer){
                        AppGlyph("filter",Modifier.padding(10.dp).size(24.dp),MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Text(name,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    val collection=if(kind=="category")"categories" else "organizers"
                    OutlinedButton(onClick={confirm(caption){model.act("me/follows/$collection/$id/","DELETE")}}){Text(caption)}
                }
            }
        }
    }
}
