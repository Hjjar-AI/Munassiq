package org.munassiq.app.telegram

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R
import org.munassiq.app.ui.AppGlyph
import org.munassiq.app.ui.QuickAction
import org.munassiq.app.ui.mapTileTint

@Composable
internal fun ListingMap(
    pin: MapPin, demo: Boolean, load: suspend (MapPin) -> ImageBitmap?, open: (String) -> Unit,
    onDirections: () -> Unit, place: String
) {
    var image by remember(pin) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(pin) { mutableStateOf(false) }
    var attempt by remember(pin) { mutableIntStateOf(0) }
    val preview = stringResource(R.string.tg_map_named_preview, place)
    val sample = stringResource(R.string.tg_map_sample)
    val directions = stringResource(R.string.tg_directions)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (demo) {
            Box(Modifier.clickable(onClickLabel = directions, role = Role.Button, onClick = onDirections)) { SampleMap(preview) }
            Text(sample, style = MaterialTheme.typography.labelSmall)
        } else {
            LaunchedEffect(pin, attempt) {
                try {
                    image = load(pin)
                    failed = image == null
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    failed = true
                }
            }
            Surface(Modifier.fillMaxWidth().aspectRatio(2f), shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer) {
                Box(Modifier.fillMaxSize()) {
                    val ready = image
                    if (ready != null) {
                        Box(Modifier.fillMaxSize().clickable(onClickLabel = directions, role = Role.Button, onClick = onDirections)) {
                            Image(ready, contentDescription = preview, modifier = Modifier.fillMaxSize(), colorFilter = mapTileTint())
                            MapMarker(pin)
                        }
                    } else Column(Modifier.align(Alignment.Center).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(if (failed) R.string.tg_map_unavailable else R.string.tg_map_loading))
                        if (failed) TextButton(onClick = { failed = false; attempt++ }) {
                            Text(stringResource(R.string.tg_map_retry))
                        } else CircularProgressIndicator(Modifier.padding(8.dp).size(28.dp))
                    }
                    if (ready != null) Surface(Modifier.align(Alignment.BottomEnd), color = MaterialTheme.colorScheme.surface) {
                        TextButton(onClick = { open("https://www.openstreetmap.org/copyright") }) {
                            Text("© OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        QuickAction("map", directions, onClick = onDirections)
    }
}

@Composable
internal fun MapMarker(pin: MapPin, displayedViewport: MapViewport? = null) {
    val viewport = displayedViewport ?: remember(pin) { MapViewport.around(pin) }
    val (x, y) = viewport.position(pin)
    val color = MaterialTheme.colorScheme.primary
    val rim = MaterialTheme.colorScheme.surface
    Canvas(Modifier.fillMaxSize()) {
        if (x !in 0.0..1.0 || y !in 0.0..1.0) return@Canvas
        val at = Offset(x.toFloat() * size.width, y.toFloat() * size.height)
        drawCircle(rim, 9.dp.toPx(), at)
        drawCircle(color, 6.dp.toPx(), at)
        drawLine(color, at, at.copy(y = at.y + 13.dp.toPx()), 3.dp.toPx())
    }
}

@Composable
internal fun SampleMap(description: String) {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().aspectRatio(2f).clip(MaterialTheme.shapes.medium)
        .semantics { contentDescription = description }) {
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        drawRect(colors.surfaceContainerHigh)
        drawRect(colors.primaryContainer, topLeft = point(0.06f, 0.11f),
            size = Size(size.width * 0.2f, size.height * 0.31f))
        drawRect(colors.primaryContainer, topLeft = point(0.72f, 0.61f),
            size = Size(size.width * 0.23f, size.height * 0.3f))
        for (row in 1..4) {
            val y = row / 5f
            drawLine(colors.surface, point(0f, y), point(1f, y + 0.1f), size.height * 0.028f)
        }
        for (column in 1..6) {
            val x = column / 7f
            drawLine(colors.surface, point(x, 0f), point(x - 0.12f, 1f), size.height * 0.025f)
        }
        drawLine(colors.secondary, point(0f, 0.8f), point(1f, 0.2f), size.height * 0.035f)
        drawCircle(colors.surface, size.height * 0.053f)
        drawCircle(colors.error, size.height * 0.035f)
    }
}
