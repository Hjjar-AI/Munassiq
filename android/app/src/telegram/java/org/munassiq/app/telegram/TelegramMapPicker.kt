package org.munassiq.app.telegram

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R
import org.munassiq.app.ui.*

internal fun MapPin.coordinateText() = "$latitudeText, $longitudeText"

/** Moves the map and the pin separately: panning never changes the chosen place. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapPicker(initial: MapPin?, demo: Boolean, load: suspend (MapPin) -> ImageBitmap?, select: (MapPin) -> Unit) {
    var lat by rememberSaveable { mutableDoubleStateOf(initial?.latitude ?: 33.5138) }
    var lon by rememberSaveable { mutableDoubleStateOf(initial?.longitude ?: 36.2765) }
    var centerLat by rememberSaveable { mutableDoubleStateOf(lat) }
    var centerLon by rememberSaveable { mutableDoubleStateOf(lon) }
    val pin = MapPin(lat, lon)
    val center = MapPin(centerLat, centerLon)
    fun move(value: MapPin) { lat = value.latitude; lon = value.longitude }
    fun pan(value: MapPin) { centerLat = value.latitude; centerLon = value.longitude }
    var frame by remember { mutableStateOf<Pair<MapPin, ImageBitmap>?>(null) }
    var failure by remember { mutableStateOf(false) }
    var request by remember { mutableIntStateOf(0) }
    val mapDescription = stringResource(R.string.tg_pick_map)
    LaunchedEffect(center, request) {
        failure = false
        if (!demo) try {
            val image = load(center)
            if (image == null) failure = true else frame = center to image
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failure = true
        }
    }
    val currentFrame = frame
    val viewport = MapViewport.around(currentFrame?.first ?: center)
    Surface(Modifier.fillMaxWidth().aspectRatio(2f), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium) {
        Box(Modifier.fillMaxSize().pointerInput(viewport, demo, currentFrame != null) {
            if (demo || currentFrame != null) detectTapGestures { point ->
                move(viewport.pin(point.x.toDouble() / size.width, point.y.toDouble() / size.height))
            }
        }) {
            if (demo) {
                SampleMap(mapDescription)
                MapMarker(pin, viewport)
            } else if (currentFrame != null) {
                Image(currentFrame.second, mapDescription, Modifier.fillMaxSize(), colorFilter = mapTileTint())
                MapMarker(pin, viewport)
                Surface(Modifier.align(Alignment.BottomEnd), color = MaterialTheme.colorScheme.surface) {
                    Text(stringResource(R.string.map_credits_osm), Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall)
                }
                if (!failure && currentFrame.first != center)
                    CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp))
            } else if (!failure) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
    if (demo) Text(stringResource(R.string.tg_map_sample), style = MaterialTheme.typography.labelSmall)
    if (failure) InlineBanner(stringResource(R.string.tg_map_unavailable), Tone.Warning,
        actionLabel = stringResource(R.string.tg_map_retry), onAction = { failure = false; request++ })
    val controls = MapViewport.around(center)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((key, offset) in listOf(R.string.tg_map_north to (0.5 to -0.5), R.string.tg_map_south to (0.5 to 1.5),
            R.string.tg_map_west to (-0.5 to 0.5), R.string.tg_map_east to (1.5 to 0.5))) {
            TextButton(onClick = { pan(controls.pin(offset.first, offset.second)) }) { Text(stringResource(key)) }
        }
    }
    Text(technicalText(pin.coordinateText()))
    Button(onClick = { select(pin) }) { Text(stringResource(R.string.tg_use_pin)) }
}
