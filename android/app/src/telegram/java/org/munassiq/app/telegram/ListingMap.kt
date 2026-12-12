package org.munassiq.app.telegram

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.munassiq.app.R

@Composable
internal fun ListingMap(
    pin: MapPin,
    demo: Boolean,
    load: suspend (MapPin) -> ImageBitmap?,
    open: (String) -> Unit
) {
    val context = LocalContext.current
    var image by remember(pin) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(pin) { mutableStateOf(false) }
    var attempt by remember(pin) { mutableIntStateOf(0) }
    val preview = stringResource(R.string.tg_map_preview)
    val sample = stringResource(R.string.tg_map_sample)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (demo) {
            SampleMap(sample)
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
            val ready = image
            when {
                ready != null -> {
                    Image(ready, contentDescription = preview, modifier = Modifier.fillMaxWidth()
                        .aspectRatio(2f).clip(MaterialTheme.shapes.medium))
                    TextButton(onClick = { open("https://www.openstreetmap.org/copyright") }) {
                        Text("© OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall)
                    }
                }
                failed -> {
                    Text(stringResource(R.string.tg_map_unavailable))
                    TextButton(onClick = { failed = false; attempt++ }) {
                        Text(stringResource(R.string.tg_map_retry))
                    }
                }
                else -> {
                    Text(stringResource(R.string.tg_map_loading))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        OutlinedButton(onClick = {
            if (demo) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(preview, pin.link))
            } else {
                open(pin.link)
            }
        }) { Text(stringResource(if (demo) R.string.tg_map_copy_sample else R.string.tg_map_open)) }
    }
}

@Composable
private fun SampleMap(description: String) {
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
