package org.munassiq.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.munassiq.app.BuildConfig
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*

/** Compose OSM canvas: manual navigation only, no GPS or location permissions. Drag to pan; buttons and coordinates remain as alternatives. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun MapScreen(model:AppViewModel,picker:Boolean=false,initialLatitude:Double?=null,initialLongitude:Double?=null,onPick:((Double,Double)->Unit)?=null){
    val context=LocalContext.current
    var reload by remember{mutableIntStateOf(0)}
    var shown by remember{mutableIntStateOf(20)}
    var coordinateError by remember{mutableStateOf<String?>(null)}
    var latitude by remember(initialLatitude){mutableDoubleStateOf(initialLatitude?:33.5138)}
    var longitude by remember(initialLongitude){mutableDoubleStateOf(initialLongitude?:36.2765)}
    var zoom by remember{mutableIntStateOf(11)}
    var tools by remember{mutableStateOf(false)}
    var markers by remember{mutableStateOf(emptyList<org.json.JSONObject>())}
    var selection by remember{mutableStateOf<Pair<Double,Double>?>(if(picker&&initialLatitude!=null&&initialLongitude!=null)initialLatitude to initialLongitude else null)}
    var cluster by remember{mutableStateOf(emptyList<org.json.JSONObject>())}
    var failed by remember{mutableStateOf(false)}
    val tiles=remember{mutableStateMapOf<String,ImageBitmap>()}
    val markerColor=MaterialTheme.colorScheme.primary
    val selectedColor=MaterialTheme.colorScheme.tertiary
    val haloColor=MaterialTheme.colorScheme.surface
    val canvasBackground=MaterialTheme.colorScheme.surfaceContainerHigh
    val tileTint = mapTileTint()
    fun project(lat:Double,lon:Double):Pair<Double,Double>{val size=256.0*2.0.pow(zoom);val sine=sin(lat.coerceIn(-85.0,85.0)*PI/180);return (lon+180)/360*size to (.5-ln((1+sine)/(1-sine))/(4*PI))*size}
    fun unproject(x:Double,y:Double):Pair<Double,Double>{val size=256.0*2.0.pow(zoom);return atan(sinh(PI*(1-2*y/size)))*180/PI to ((x/size*360)%360+360)%360-180}
    LaunchedEffect(reload){if(!picker)try{
        var page:Int?=1;val result=mutableListOf<org.json.JSONObject>()
        while(page!=null){val value=model.repository.load("map/services/?page=$page").value as org.json.JSONObject;result+=rows(value);page=if(value.isNull("next_page"))null else value.optInt("next_page").takeIf{it>0}}
        markers=result
    }catch(error:Exception){if(error is kotlinx.coroutines.CancellationException)throw error;failed=true}}
    LaunchedEffect(latitude,longitude,zoom,reload){
        if(BuildConfig.MAP_TILES.isBlank())return@LaunchedEffect
        delay(120) // debounce while the map is being dragged
        val center=project(latitude,longitude);val tileX=floor(center.first/256).toInt();val tileY=floor(center.second/256).toInt()
        val limit=2.0.pow(zoom).toInt()
        for(x in tileX-2..tileX+2)for(y in tileY-2..tileY+2){
            if(y<0||y>=limit)continue
            val key="$zoom:$x:$y"
            if(tiles.containsKey(key))continue
            try{
                val image=withContext(Dispatchers.IO){val url=BuildConfig.MAP_TILES.replace("{z}",zoom.toString()).replace("{x}",Math.floorMod(x,limit).toString()).replace("{y}",y.toString());val connection=URL(url).openConnection() as HttpsURLConnection
                    try{connection.connectTimeout=8000;connection.readTimeout=8000;connection.setRequestProperty("User-Agent","Munassiq Android");connection.inputStream.use{BitmapFactory.decodeStream(it)}?.asImageBitmap()}finally{connection.disconnect()}}
                if(image!=null)tiles[key]=image
            }catch(error:Exception){if(error is kotlinx.coroutines.CancellationException)throw error;failed=true}
        }
        if(tiles.size>150)tiles.keys.filter{!it.startsWith("$zoom:")}.forEach{tiles.remove(it)}
    }
    val scrolling=if(picker)Modifier else Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    Column(Modifier.fillMaxWidth().then(scrolling).then(if(picker)Modifier else Modifier.padding(horizontal=20.dp,vertical=8.dp)),verticalArrangement=Arrangement.spacedBy(12.dp)){
        val mapDescription=label("map_description")
        val zoomIn=label("zoom_in");val zoomOut=label("zoom_out")
        if(failed)InlineBanner(label("map_unavailable"),Tone.Warning,actionLabel=label("retry"),onAction={failed=false;reload++})
        Box(Modifier.fillMaxWidth().height(if(picker)280.dp else 380.dp).clip(RoundedCornerShape(24.dp))){
            Canvas(Modifier.fillMaxSize().semantics{contentDescription=mapDescription}
                .pointerInput(Unit){detectDragGestures{change,drag->
                    change.consume()
                    val center=project(latitude,longitude);val moved=unproject(center.first-drag.x,center.second-drag.y)
                    latitude=moved.first.coerceIn(-85.0,85.0);longitude=moved.second
                }}
                .pointerInput(latitude,longitude,zoom,markers){detectTapGestures{point->
                    val center=project(latitude,longitude);val chosen=unproject(center.first-size.width/2+point.x,center.second-size.height/2+point.y)
                    if(picker){selection=chosen;onPick?.invoke(chosen.first,chosen.second)}else{
                        val near=markers.filter{row->val p=row.getJSONObject("payload");val position=project(p.optDouble("latitude"),p.optDouble("longitude"));hypot(position.first-center.first+size.width/2-point.x,position.second-center.second+size.height/2-point.y)<35}
                        if(near.size==1)model.open(Screen("services/${near[0].getLong("id")}/","services","detail"))
                        else if(near.isNotEmpty()){if(zoom<18){latitude=chosen.first;longitude=chosen.second;zoom=(zoom+2).coerceAtMost(18)}else cluster=near}
                    }
                }}){
                drawRect(canvasBackground);val center=project(latitude,longitude)
                tiles.forEach{(key,image)->
                    val parts=key.split(':')
                    if(parts[0].toInt()!=zoom)return@forEach
                    drawImage(image,dstOffset=IntOffset((parts[1].toInt()*256-center.first+size.width/2).toInt(),(parts[2].toInt()*256-center.second+size.height/2).toInt()),dstSize=IntSize(256,256),colorFilter=tileTint)
                }
                markers.groupBy{row->val p=row.getJSONObject("payload");val pos=project(p.optDouble("latitude"),p.optDouble("longitude"));floor(pos.first/35).toInt() to floor(pos.second/35).toInt()}.values.forEach{group->
                    val p=group.first().getJSONObject("payload");val pos=project(p.optDouble("latitude"),p.optDouble("longitude"))
                    val at=Offset((pos.first-center.first+size.width/2).toFloat(),(pos.second-center.second+size.height/2).toFloat())
                    val radius=if(group.size>1)18f else 10f
                    drawCircle(haloColor,radius+4f,at);drawCircle(markerColor,radius,at)
                }
                selection?.let{val p=project(it.first,it.second);val at=Offset((p.first-center.first+size.width/2).toFloat(),(p.second-center.second+size.height/2).toFloat())
                    drawCircle(haloColor,16f,at);drawCircle(selectedColor,12f,at)}
            }
            Column(Modifier.align(Alignment.TopEnd).padding(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                FilledTonalIconButton(onClick={zoom=(zoom+1).coerceAtMost(18)},Modifier.size(40.dp).semantics{contentDescription=zoomIn}){AppGlyph("plus",Modifier.size(20.dp),LocalContentColor.current)}
                FilledTonalIconButton(onClick={zoom=(zoom-1).coerceAtLeast(2)},Modifier.size(40.dp).semantics{contentDescription=zoomOut}){AppGlyph("minus",Modifier.size(20.dp),LocalContentColor.current)}
            }
            Surface(Modifier.align(Alignment.BottomStart).padding(8.dp),shape=RoundedCornerShape(8.dp),color=MaterialTheme.colorScheme.surface.copy(alpha=.85f)){
                Text("© OpenStreetMap contributors",Modifier.padding(horizontal=8.dp,vertical=2.dp),style=MaterialTheme.typography.labelSmall)
            }
        }
        selection?.let{InfoRow("map",label("selected_place"),String.format(java.util.Locale.US,"%.5f, %.5f",it.first,it.second))}
        TextButton(onClick={tools=!tools}){
            AppGlyph(if(tools)"chevron_down" else "forward",Modifier.size(18.dp),LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(label("map_tools"))
        }
        if(tools){
            var latitudeText by remember(latitude){mutableStateOf(latitude.toString())}
            var longitudeText by remember(longitude){mutableStateOf(longitude.toString())}
            val west=label("pan_west");val east=label("pan_east");val north=label("pan_north");val south=label("pan_south")
            Surface(shape=RoundedCornerShape(24.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    OutlinedTextField(latitudeText,{latitudeText=it},Modifier.fillMaxWidth(),label={Text(label("latitude"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                    OutlinedTextField(longitudeText,{longitudeText=it},Modifier.fillMaxWidth(),label={Text(label("longitude"))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                    coordinateError?.let{InlineBanner(it,Tone.Error)}
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        OutlinedButton(onClick={
                            val lat=normalizedInput(latitudeText).toDoubleOrNull()
                            val lon=normalizedInput(longitudeText).toDoubleOrNull()
                            if(lat==null||lon==null||!lat.isFinite()||!lon.isFinite()||lat !in -85.0..85.0||lon !in -180.0..180.0)coordinateError=context.getString(org.munassiq.app.R.string.invalid_number)
                            else{latitude=lat;longitude=lon;coordinateError=null}
                        }){Text(label("move_map"))}
                        if(picker)OutlinedButton(onClick={selection=latitude to longitude;onPick?.invoke(latitude,longitude)}){Text(label("pick_center"))}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        OutlinedIconButton(onClick={longitude=(longitude-360/2.0.pow(zoom+1)).coerceAtLeast(-180.0)},Modifier.semantics{contentDescription=west}){AppGlyph("chevron_down",Modifier.size(20.dp).rotate(90f),LocalContentColor.current)}
                        OutlinedIconButton(onClick={longitude=(longitude+360/2.0.pow(zoom+1)).coerceAtMost(180.0)},Modifier.semantics{contentDescription=east}){AppGlyph("chevron_down",Modifier.size(20.dp).rotate(-90f),LocalContentColor.current)}
                        OutlinedIconButton(onClick={latitude=(latitude+180/2.0.pow(zoom+1)).coerceAtMost(85.0)},Modifier.semantics{contentDescription=north}){AppGlyph("chevron_down",Modifier.size(20.dp).rotate(180f),LocalContentColor.current)}
                        OutlinedIconButton(onClick={latitude=(latitude-180/2.0.pow(zoom+1)).coerceAtLeast(-85.0)},Modifier.semantics{contentDescription=south}){AppGlyph("chevron_down",Modifier.size(20.dp),LocalContentColor.current)}
                    }
                }
            }
        }
        if(!picker){
            SectionHeader(label("map_places"))
            GroupCard{
                markers.take(shown).forEachIndexed{index,row->
                    if(index>0)RowDivider()
                    ActionRow("map",row.getJSONObject("payload").optString("name")){model.open(Screen("services/${row.getLong("id")}/","services","detail"))}
                }
                if(markers.isEmpty())Text(label("empty"),Modifier.padding(16.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(shown<markers.size)OutlinedButton(onClick={shown+=20},Modifier.fillMaxWidth()){Text(label("load_more"))}
        }
        if(cluster.isNotEmpty())GroupCard{
            cluster.forEachIndexed{index,row->
                if(index>0)RowDivider()
                ActionRow("map",row.getJSONObject("payload").optString("name")){model.open(Screen("services/${row.getLong("id")}/","services","detail"))}
            }
        }
    }
}
