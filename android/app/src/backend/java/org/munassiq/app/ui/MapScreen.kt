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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.munassiq.app.BuildConfig
import org.munassiq.app.R
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*

private const val tileSize = 256.0
private const val tileParallelism = 6
private val tileDispatcher = Dispatchers.IO.limitedParallelism(tileParallelism)

/** Web Mercator, in units of one dp: a tile is 256 dp wide on every screen, so labels keep the size they were drawn for. */
private class Projection(zoom: Int) {
    private val world = tileSize * 2.0.pow(zoom)
    fun point(latitude: Double, longitude: Double): Pair<Double, Double> {
        val sine = sin(latitude.coerceIn(-85.0, 85.0) * PI / 180)
        return (longitude + 180) / 360 * world to (.5 - ln((1 + sine) / (1 - sine)) / (4 * PI)) * world
    }
    fun place(x: Double, y: Double): Pair<Double, Double> =
        atan(sinh(PI * (1 - 2 * y / world))) * 180 / PI to ((x / world * 360) % 360 + 360) % 360 - 180
}

private fun loadTile(zoom: Int, x: Int, y: Int): ImageBitmap? {
    val address = BuildConfig.MAP_TILES.replace("{z}", zoom.toString()).replace("{x}", x.toString()).replace("{y}", y.toString())
    val connection = URL(address).openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.setRequestProperty("User-Agent", "Munassiq Android")
        connection.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    } finally { connection.disconnect() }
}

/** Compose OSM canvas: manual navigation only, no GPS or location permissions. Drag to pan; buttons and coordinates remain as alternatives. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun MapScreen(
    model: AppViewModel, picker: Boolean = false, initialLatitude: Double? = null, initialLongitude: Double? = null,
    onPick: ((Double, Double) -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var latitude by rememberSaveable(initialLatitude) { mutableDoubleStateOf(initialLatitude ?: 33.5138) }
    var longitude by rememberSaveable(initialLongitude) { mutableDoubleStateOf(initialLongitude ?: 36.2765) }
    var zoom by rememberSaveable { mutableIntStateOf(11) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable { mutableIntStateOf(20) }
    var reload by remember { mutableIntStateOf(0) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var markers by remember { mutableStateOf<List<JSONObject>?>(null) }
    var selection by remember { mutableStateOf<Pair<Double, Double>?>(if (picker && initialLatitude != null && initialLongitude != null) initialLatitude to initialLongitude else null) }
    var cluster by remember { mutableStateOf(emptyList<JSONObject>()) }
    var placesError by remember { mutableStateOf<String?>(null) }
    var tilesFailed by remember { mutableStateOf(false) }
    var coordinateError by remember { mutableStateOf<String?>(null) }
    val tiles = remember { mutableStateMapOf<String, ImageBitmap>() }
    val markerColor = MaterialTheme.colorScheme.primary
    val selectedColor = MaterialTheme.colorScheme.tertiary
    val haloColor = MaterialTheme.colorScheme.surface
    val canvasBackground = MaterialTheme.colorScheme.surfaceContainerHigh
    val tileTint = mapTileTint()
    fun position(row: JSONObject, projection: Projection): Pair<Double, Double> {
        val payload = row.optJSONObject("payload") ?: JSONObject()
        return projection.point(payload.optDouble("latitude"), payload.optDouble("longitude"))
    }
    fun open(row: JSONObject) = model.open(itemScreen("service", row.optLong("id")))
    // Positions and clusters depend on the marker set and the zoom, not on where the map is centred, so they survive pans.
    val clusters = remember(markers, zoom) {
        val projection = Projection(zoom)
        markers.orEmpty().map { position(it, projection) }
            .groupBy { floor(it.first / 32).toInt() to floor(it.second / 32).toInt() }.values
    }
    // Read at gesture time, so refreshed markers never restart tap detection.
    val markersNow by rememberUpdatedState(markers)

    LaunchedEffect(reload) {
        if (picker) return@LaunchedEffect
        placesError = null
        try {
            var page: Int? = 1
            val found = mutableListOf<JSONObject>()
            while (page != null) {
                val value = model.repository.load("map/services/?page=$page").value as JSONObject
                found += rows(value)
                page = value.optInt("next_page", 0).takeIf { it > 0 }
            }
            markers = found
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            placesError = localizedError(context, error)
        }
    }

    LaunchedEffect(latitude, longitude, zoom, reload, area) {
        if (BuildConfig.MAP_TILES.isBlank() || area == IntSize.Zero) return@LaunchedEffect
        delay(120) // debounce while the map is being dragged
        val center = Projection(zoom).point(latitude, longitude)
        val count = 1 shl zoom
        fun reach(pixels: Int) = ceil(pixels / density / 2 / tileSize).toInt()
        val across = floor(center.first / tileSize).toInt()
        val down = floor(center.second / tileSize).toInt()
        val missing = mutableListOf<Triple<String, Int, Int>>() // key, wrapped tile column, tile row
        for (x in across - reach(area.width)..across + reach(area.width)) for (y in down - reach(area.height)..down + reach(area.height)) {
            val key = "$zoom:$x:$y"
            if (y !in 0 until count || tiles.containsKey(key)) continue
            missing += Triple(key, Math.floorMod(x, count), y)
        }
        // A few tiles at a time, so the map fills in quickly without opening many connections at once.
        missing.chunked(tileParallelism).forEach { batch ->
            val drawn = batch.map { (key, column, row) ->
                async(tileDispatcher) {
                    val tile = try {
                        loadTile(zoom, column, row)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                    key to tile
                }
            }.awaitAll()
            drawn.forEach { (key, tile) ->
                if (tile != null) tiles[key] = tile else tilesFailed = true
            }
        }
        if (tiles.size > 150) tiles.keys.filter { !it.startsWith("$zoom:") }.forEach { tiles.remove(it) }
    }

    val frame = if (picker) Modifier.fillMaxWidth() else Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = CatalogGutter, vertical = 8.dp)
    Column(frame, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val mapDescription = label("map_description")
        val zoomIn = label("zoom_in")
        val zoomOut = label("zoom_out")
        if (tilesFailed) InlineBanner(label("map_unavailable"), Tone.Warning, actionLabel = label("retry"), onAction = { tilesFailed = false; reload++ })
        Box(Modifier.fillMaxWidth().height(if (picker) 280.dp else 380.dp).clip(MaterialTheme.shapes.large)) {
            Canvas(Modifier.fillMaxSize().onSizeChanged { area = it }.semantics { contentDescription = mapDescription }
                .pointerInput(density) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val projection = Projection(zoom)
                        val center = projection.point(latitude, longitude)
                        val moved = projection.place(center.first - drag.x / density, center.second - drag.y / density)
                        latitude = moved.first.coerceIn(-85.0, 85.0)
                        longitude = moved.second
                    }
                }
                .pointerInput(density) {
                    detectTapGestures { tap ->
                        val projection = Projection(zoom)
                        val center = projection.point(latitude, longitude)
                        val x = center.first + (tap.x - size.width / 2f) / density
                        val y = center.second + (tap.y - size.height / 2f) / density
                        val chosen = projection.place(x, y)
                        if (picker) {
                            selection = chosen
                            onPick?.invoke(chosen.first, chosen.second)
                        } else {
                            val near = markersNow.orEmpty().filter { row -> position(row, projection).let { hypot(it.first - x, it.second - y) < 24 } }
                            cluster = emptyList()
                            when {
                                near.size == 1 -> open(near.single())
                                near.size > 1 && zoom < 18 -> {
                                    latitude = chosen.first.coerceIn(-85.0, 85.0)
                                    longitude = chosen.second
                                    zoom = (zoom + 2).coerceAtMost(18)
                                }
                                else -> cluster = near
                            }
                        }
                    }
                }) {
                drawRect(canvasBackground)
                val projection = Projection(zoom)
                val center = projection.point(latitude, longitude)
                fun across(x: Double) = ((x - center.first) * density + size.width / 2).toFloat()
                fun down(y: Double) = ((y - center.second) * density + size.height / 2).toFloat()
                for ((key, image) in tiles) {
                    val (level, x, y) = key.split(':').map(String::toInt)
                    if (level != zoom) continue
                    // Rounding both edges the same way leaves no seams between tiles.
                    val left = floor(across(x * tileSize)).toInt()
                    val top = floor(down(y * tileSize)).toInt()
                    val right = floor(across((x + 1) * tileSize)).toInt()
                    val bottom = floor(down((y + 1) * tileSize)).toInt()
                    drawImage(image, dstOffset = IntOffset(left, top), dstSize = IntSize(right - left, bottom - top), colorFilter = tileTint)
                }
                fun pin(point: Pair<Double, Double>, radius: Float, color: androidx.compose.ui.graphics.Color) {
                    val at = Offset(across(point.first), down(point.second))
                    drawCircle(haloColor, radius + 3.dp.toPx(), at)
                    drawCircle(color, radius, at)
                }
                clusters.forEach { group ->
                    pin(group.first(), (if (group.size > 1) 12.dp else 8.dp).toPx(), markerColor)
                }
                selection?.let { pin(projection.point(it.first, it.second), 10.dp.toPx(), selectedColor) }
            }
            Column(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                FilledTonalIconButton(onClick = { zoom = (zoom + 1).coerceAtMost(18) }, modifier = Modifier.semantics { contentDescription = zoomIn }) { AppGlyph(Glyph.PLUS, Modifier.size(20.dp)) }
                FilledTonalIconButton(onClick = { zoom = (zoom - 1).coerceAtLeast(2) }, modifier = Modifier.semantics { contentDescription = zoomOut }) { AppGlyph(Glyph.MINUS, Modifier.size(20.dp)) }
            }
            Surface(Modifier.align(Alignment.BottomStart).padding(8.dp), shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .85f)) {
                Text(stringResource(R.string.map_credits_osm), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        selection?.let { InfoRow(Glyph.MAP, label("selected_place"), technicalText(String.format(Locale.US, "%.5f, %.5f", it.first, it.second))) }
        if (cluster.isNotEmpty()) PlaceList(cluster, ::open)
        TextButton(onClick = { tools = !tools }) {
            AppGlyph(if (tools) Glyph.CHEVRON_DOWN else Glyph.FORWARD, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label("map_tools"))
        }
        if (tools) Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var latitudeText by remember(latitude) { mutableStateOf(latitude.toString()) }
                var longitudeText by remember(longitude) { mutableStateOf(longitude.toString()) }
                val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                CatalogField(label("latitude"), latitudeText, { latitudeText = it }, keyboard = decimal, ltr = true)
                CatalogField(label("longitude"), longitudeText, { longitudeText = it }, keyboard = decimal, ltr = true)
                coordinateError?.let { InlineBanner(it, Tone.Error) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val north = normalizedInput(latitudeText).toDoubleOrNull()
                        val east = normalizedInput(longitudeText).toDoubleOrNull()
                        if (north == null || east == null || north !in -85.0..85.0 || east !in -180.0..180.0) coordinateError = context.getString(R.string.invalid_number)
                        else {
                            latitude = north
                            longitude = east
                            coordinateError = null
                        }
                    }) { Text(label("move_map")) }
                    if (picker) OutlinedButton(onClick = {
                        selection = latitude to longitude
                        onPick?.invoke(latitude, longitude)
                    }) { Text(label("pick_center")) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val step = 360 / 2.0.pow(zoom + 1)
                    PanButton(label("pan_west"), 90f) { longitude = (longitude - step).coerceAtLeast(-180.0) }
                    PanButton(label("pan_east"), -90f) { longitude = (longitude + step).coerceAtMost(180.0) }
                    PanButton(label("pan_north"), 180f) { latitude = (latitude + step / 2).coerceAtMost(85.0) }
                    PanButton(label("pan_south"), 0f) { latitude = (latitude - step / 2).coerceAtLeast(-85.0) }
                }
            }
        }
        if (!picker) {
            SectionHeader(label("map_places"))
            LoadState(markers == null, placesError.takeIf { markers == null }, { reload++ }) {
                val places = markers.orEmpty()
                if (places.isEmpty()) Text(label("empty"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlaceList(places.take(shown), ::open)
                    if (shown < places.size) OutlinedButton(onClick = { shown += 20 }, modifier = Modifier.fillMaxWidth()) { Text(label("load_more")) }
                }
            }
        }
    }
}

@Composable private fun PlaceList(places: List<JSONObject>, onOpen: (JSONObject) -> Unit) {
    GroupCard {
        places.forEachIndexed { index, row ->
            if (index > 0) RowDivider()
            val payload = row.optJSONObject("payload") ?: JSONObject()
            ActionRow(Glyph.MAP, payload.text("name"), subtitle = payload.text("address").takeIf(String::isNotBlank)) { onOpen(row) }
        }
    }
}

@Composable private fun PanButton(description: String, angle: Float, onClick: () -> Unit) {
    OutlinedIconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        AppGlyph(Glyph.CHEVRON_DOWN, Modifier.size(20.dp).rotate(angle))
    }
}
