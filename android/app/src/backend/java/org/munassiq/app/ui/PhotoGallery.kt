package org.munassiq.app.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Images remain in memory and use the API's authenticated file permissions. */
@Composable fun PhotoGallery(model: AppViewModel, ids: List<Long>, onRemove: ((Long) -> Unit)? = null) {
    if (ids.isEmpty()) return
    val context = LocalContext.current
    val owner = model.repository.user()?.optLong("id")
    var index by remember(ids, owner) { mutableIntStateOf(0) }
    var fullscreen by remember(ids, owner) { mutableStateOf(false) }
    var bitmap by remember(ids, index, owner) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(ids, index, owner) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val decoded = remember(ids, owner) { LruCache<Int, ImageBitmap>(4) }
    val selected = index
    LaunchedEffect(ids, selected, owner, attempt) {
        suspend fun load(at: Int): ImageBitmap {
            val bytes = model.repository.api.download("files/${ids[at]}/")
            return withContext(Dispatchers.Default) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val options = BitmapFactory.Options()
                while (bounds.outWidth / options.inSampleSize > 1600 || bounds.outHeight / options.inSampleSize > 1600) options.inSampleSize *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
                    ?: throw IllegalArgumentException("Invalid image")
            }
        }
        try {
            bitmap = decoded[selected] ?: load(selected).also { decoded.put(selected, it) }
            error = null
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            error = localizedError(context, failure)
            return@LaunchedEffect
        }

        for (neighbor in listOf(selected + 1, selected - 1)) {
            if (neighbor !in ids.indices || decoded[neighbor] != null) continue
            try {
                decoded.put(neighbor, load(neighbor))
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                // A failed prefetch can be retried by opening that photo.
            }
        }
    }
    val description = context.getString(org.munassiq.app.R.string.photo_position, index + 1, ids.size)
    val previous = label("previous"); val next = label("next"); val remove = label("remove"); val view = label("view_photo")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(220.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            bitmap?.let { Image(it, description, Modifier.fillMaxSize().clickable(onClickLabel = view) { fullscreen = true }, contentScale = ContentScale.Crop) }
            if (bitmap == null && error == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
            error?.let { message ->
                Column(Modifier.align(Alignment.Center).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { error = null; attempt++ }) { Text(label("retry")) }
                }
            }
            Surface(Modifier.align(Alignment.BottomStart).padding(10.dp), shape = CatalogPillShape, color = MaterialTheme.colorScheme.surface.copy(alpha = .85f)) {
                Text(description, Modifier.padding(horizontal = 12.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium)
            }
            if (ids.size > 1) {
                FilledTonalIconButton(enabled = index > 0, onClick = { index-- },
                    modifier = Modifier.align(Alignment.CenterStart).padding(8.dp).size(36.dp).semantics { contentDescription = previous }) {
                    AppGlyph(Glyph.BACKWARD, Modifier.size(18.dp), LocalContentColor.current)
                }
                FilledTonalIconButton(enabled = index < ids.lastIndex, onClick = { index++ },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(8.dp).size(36.dp).semantics { contentDescription = next }) {
                    AppGlyph(Glyph.FORWARD, Modifier.size(18.dp), LocalContentColor.current)
                }
            }
            if (onRemove != null) FilledTonalIconButton(onClick = { onRemove(ids[index]) },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(36.dp).semantics { contentDescription = remove }) {
                AppGlyph(Glyph.CLOSE, Modifier.size(18.dp), LocalContentColor.current)
            }
        }
    }
    if (fullscreen) Dialog(onDismissRequest = { fullscreen = false }) {
        val pictureHeight = (LocalConfiguration.current.screenHeightDp / 2).coerceIn(1, 460).dp
        Surface(shape = MaterialTheme.shapes.extraLarge) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            bitmap?.let { Image(it, description, Modifier.fillMaxWidth().height(pictureHeight), contentScale = ContentScale.Fit) }
            TextButton(onClick = { fullscreen = false }) { Text(label("back")) }
        } }
    }
}
