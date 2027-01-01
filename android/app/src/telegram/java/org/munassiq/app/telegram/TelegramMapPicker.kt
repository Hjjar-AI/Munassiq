package org.munassiq.app.telegram

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R
import org.munassiq.app.ui.*
import kotlin.math.pow

internal fun MapPin.coordinateText() = "$latitudeText, $longitudeText"

/** Moves the map and the pin separately: panning never changes the chosen place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapPicker(initial: MapPin?, demo: Boolean, load: suspend (MapPin, Int) -> ImageBitmap?, select: (MapPin) -> Unit) {
    var lat by rememberSaveable { mutableDoubleStateOf(initial?.latitude ?: 33.5138) }
    var lon by rememberSaveable { mutableDoubleStateOf(initial?.longitude ?: 36.2765) }
    var centerLat by rememberSaveable { mutableDoubleStateOf(lat) }
    var centerLon by rememberSaveable { mutableDoubleStateOf(lon) }
    val pin = MapPin(lat, lon)
    val center = MapPin(centerLat, centerLon)
    fun move(value: MapPin) { lat = value.latitude; lon = value.longitude }
    fun pan(value: MapPin) { centerLat = value.latitude; centerLon = value.longitude }
    var zoom by rememberSaveable { mutableIntStateOf(mapZoom) }
    var frame by remember { mutableStateOf<Pair<MapViewport, ImageBitmap>?>(null) }
    var failure by remember { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    val mapDescription = stringResource(R.string.tg_pick_map)
    val controls = MapViewport.around(center, zoom)
    LaunchedEffect(controls, request) {
        failure = false
        if (!demo) try {
            delay(180)
            val image = load(center, zoom)
            if (image == null) failure = true else frame = controls to image
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = true
        }
    }
    val currentFrame = frame
    Surface(Modifier.fillMaxWidth().aspectRatio(2f), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium) {
        Box(Modifier.fillMaxSize().clipToBounds().pointerInput(controls, demo, currentFrame != null) {
            if (demo || currentFrame != null) detectTapGestures { point ->
                move(controls.pin(point.x.toDouble() / size.width, point.y.toDouble() / size.height))
            }
        }.pointerInput(Unit) {
            var zoomScale = 1f
            detectTransformGestures { _, drag, scale, _ ->
                val current = MapViewport.around(MapPin(centerLat, centerLon), zoom)
                if (size.width > 0 && size.height > 0) {
                    pan(current.pin(0.5 - drag.x.toDouble() / size.width, 0.5 - drag.y.toDouble() / size.height))
                }
                zoomScale *= scale
                when {
                    zoomScale >= 1.6f -> { zoom = (zoom + 1).coerceAtMost(maxMapZoom); zoomScale = 1f }
                    zoomScale <= 0.625f -> { zoom = (zoom - 1).coerceAtLeast(minMapZoom); zoomScale = 1f }
                }
            }
        }) {
            if (demo) {
                SampleMap(mapDescription)
                MapMarker(pin, controls)
            } else if (currentFrame != null) {
                val previous = currentFrame.first
                val (left, top) = previous.position(controls.pin(0.0, 0.0))
                val scale = 2f.pow(controls.zoom - previous.zoom)
                Image(currentFrame.second, mapDescription, Modifier.fillMaxSize().graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = (-left * scale * size.width).toFloat()
                    translationY = (-top * scale * size.height).toFloat()
                }, colorFilter = mapTileTint())
                MapMarker(pin, controls)
                Surface(Modifier.align(Alignment.BottomEnd), color = MaterialTheme.colorScheme.surface) {
                    Text(stringResource(R.string.map_credits_osm), Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                }
                if (!failure && currentFrame.first != controls)
                    CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp))
            } else if (!failure) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
    if (demo) Text(stringResource(R.string.tg_map_sample), style = MaterialTheme.typography.labelSmall)
    if (failure) InlineBanner(stringResource(R.string.tg_map_unavailable), Tone.Warning,
        actionLabel = stringResource(R.string.tg_map_retry), onAction = { failure = false; request++ })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { zoom-- }, enabled = zoom > minMapZoom) { Text(stringResource(R.string.zoom_out)) }
        TextButton(onClick = { zoom++ }, enabled = zoom < maxMapZoom) { Text(stringResource(R.string.zoom_in)) }
        for ((key, offset) in listOf(R.string.tg_map_north to (0.5 to -0.5), R.string.tg_map_south to (0.5 to 1.5),
            R.string.tg_map_west to (-0.5 to 0.5), R.string.tg_map_east to (1.5 to 0.5))) {
            TextButton(onClick = { pan(controls.pin(offset.first, offset.second)) }) { Text(stringResource(key)) }
        }
    }
    Text(technicalText(pin.coordinateText()))
    Button(onClick = { select(pin) }) { Text(stringResource(R.string.tg_use_pin)) }
}
