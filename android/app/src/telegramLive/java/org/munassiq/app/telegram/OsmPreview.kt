package org.munassiq.app.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AtomicFile
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

private const val tileSize = 256
private const val zoom = 16
private const val tilesPerSide = 1 shl zoom
private const val previewWidth = 384
private const val previewHeight = 192
private const val maxTileBytes = 512 * 1024
private const val cacheLimit = 32L * 1024 * 1024
private const val defaultLifetime = 7L * 24 * 60 * 60 * 1000

private data class Tile(val x: Int, val y: Int) {
    val name get() = "$zoom-$x-$y.tile"
    val url get() = "https://tile.openstreetmap.org/$zoom/$x/$y.png"
}

private data class CachedTile(
    val bytes: ByteArray,
    val etag: String,
    val lastModified: String,
    val policy: String,
    val lifetime: Long,
    val freshUntil: Long
)

internal class OsmPreview(private val cache: File) {
    companion object {
        private val cacheLock = Mutex()

        suspend fun clearCache(directory: File) = cacheLock.withLock {
            requireCatalog(directory.deleteRecursively(), Problem.STORAGE)
        }
    }

    private var retryAt = 0L

    suspend fun render(pin: MapPin): ImageBitmap = withContext(Dispatchers.IO) {
        cacheLock.withLock {
            if (!cache.isDirectory && !cache.mkdirs()) throw IOException("Map tile cache unavailable")
            val worldSize = tilesPerSide * tileSize
            val radians = pin.latitude * PI / 180
            val x = (pin.longitude + 180) * worldSize / 360
            val y = (1 - ln(tan(radians) + 1 / cos(radians)) / PI) * worldSize / 2
            val left = floor(x - previewWidth / 2).toInt()
            val top = floor(y - previewHeight / 2).toInt().coerceIn(0, worldSize - previewHeight)
            val bitmap = Bitmap.createBitmap(previewWidth, previewHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            try {
                for (column in Math.floorDiv(left, tileSize)..Math.floorDiv(left + previewWidth - 1, tileSize)) {
                    for (row in top / tileSize..(top + previewHeight - 1) / tileSize) {
                        ensureActive()
                        val tile = load(Tile(Math.floorMod(column, tilesPerSide), row))
                        try {
                            canvas.drawBitmap(tile, (column * tileSize - left).toFloat(),
                                (row * tileSize - top).toFloat(), null)
                        } finally {
                            tile.recycle()
                        }
                    }
                }
                val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                val markerX = (x - left).toFloat()
                val markerY = (y - top).toFloat().coerceIn(12f, previewHeight - 12f)
                canvas.drawCircle(markerX, markerY, 10f, marker)
                marker.color = Color.rgb(162, 61, 40)
                canvas.drawCircle(markerX, markerY, 7f, marker)
                bitmap.asImageBitmap()
            } catch (error: Exception) {
                bitmap.recycle()
                throw error
            } finally {
                trimCache()
            }
        }
    }

    private fun load(tile: Tile): Bitmap {
        val file = AtomicFile(cache.resolve(tile.name))
        val now = System.currentTimeMillis()
        var previous = read(file)
        if (previous != null && previous.freshUntil > now) {
            try {
                return decode(previous.bytes).also { file.baseFile.setLastModified(now) }
            } catch (_: IOException) {
                file.delete()
                previous = null
            }
        }
        if (SystemClock.elapsedRealtime() < retryAt) throw IOException("Map server asked to wait")
        val response = URL(tile.url).openConnection() as HttpsURLConnection
        try {
            response.instanceFollowRedirects = false
            response.connectTimeout = 8_000
            response.readTimeout = 8_000
            response.setRequestProperty("User-Agent", "Munassiq Android")
            if (!previous?.etag.isNullOrEmpty()) response.setRequestProperty("If-None-Match", previous?.etag)
            if (!previous?.lastModified.isNullOrEmpty()) response.setRequestProperty("If-Modified-Since", previous?.lastModified)
            val status = response.responseCode
            if (status == 429 || status == 503) {
                val retry = response.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1, 86_400)?.times(1000)
                    ?: response.getHeaderFieldDate("Retry-After", now + 60_000).minus(now).coerceIn(1000, 86_400_000)
                retryAt = SystemClock.elapsedRealtime() + retry
            }
            val unchanged = status == 304 && previous != null
            val bytes = when {
                unchanged -> requireNotNull(previous).bytes
                status == 200 -> response.inputStream.readBounded(maxTileBytes)
                else -> throw IOException("Map tile unavailable")
            }
            val bitmap = try {
                decode(bytes)
            } catch (error: IOException) {
                if (unchanged) file.delete()
                throw error
            }
            val receivedAt = System.currentTimeMillis()
            val date = response.getHeaderFieldDate("Date", receivedAt)
            val policy = response.getHeaderField("Cache-Control") ?: if (unchanged) previous?.policy.orEmpty() else ""
            val directives = policy.split(',').map { it.trim().lowercase(java.util.Locale.ROOT) }
            val serverAge = response.getHeaderField("Age")?.toLongOrNull()?.coerceIn(0, Int.MAX_VALUE.toLong()) ?: 0
            val age = maxOf(serverAge * 1000, receivedAt - date)
            val maxAge = directives.firstOrNull { it.substringBefore('=').trim() == "max-age" }
                ?.substringAfter('=')?.trim()?.trim('"')?.toLongOrNull()?.coerceIn(0, Int.MAX_VALUE.toLong())?.times(1000)
            val expires = response.getHeaderField("Expires")?.let { response.getHeaderFieldDate("Expires", date) }
            val lifetime = when {
                maxAge != null -> maxAge
                expires != null -> (expires - date).coerceAtLeast(0L)
                unchanged -> requireNotNull(previous).lifetime
                else -> defaultLifetime
            }
            val directiveNames = directives.map { it.substringBefore('=').trim() }
            val freshUntil = if ("no-cache" in directiveNames) receivedAt else receivedAt + (lifetime - age).coerceAtLeast(0L)
            try {
                if ("no-store" in directiveNames) file.delete()
                else write(file, CachedTile(bytes,
                    response.getHeaderField("ETag") ?: if (unchanged) previous?.etag.orEmpty() else "",
                    response.getHeaderField("Last-Modified") ?: if (unchanged) previous?.lastModified.orEmpty() else "",
                    policy, lifetime, freshUntil))
            } catch (error: Exception) {
                bitmap.recycle()
                throw error
            }
            return bitmap
        } finally {
            response.disconnect()
        }
    }

    private fun decode(bytes: ByteArray): Bitmap {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth != tileSize || options.outHeight != tileSize) throw IOException("Invalid map tile")
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Invalid map tile")
    }

    private fun read(file: AtomicFile): CachedTile? = try {
        DataInputStream(file.openRead()).use { input ->
            val freshUntil = input.readLong()
            val lifetime = input.readLong()
            val etag = input.readUTF()
            val modified = input.readUTF()
            val policy = input.readUTF()
            val size = input.readInt()
            if (size !in 1..maxTileBytes) throw IOException("Invalid tile cache entry")
            CachedTile(ByteArray(size).also(input::readFully), etag, modified, policy, lifetime, freshUntil)
        }
    } catch (_: IOException) {
        null
    }

    private fun write(file: AtomicFile, tile: CachedTile) {
        val stream = file.startWrite()
        try {
            DataOutputStream(stream).apply {
                writeLong(tile.freshUntil)
                writeLong(tile.lifetime)
                writeUTF(tile.etag.take(1024))
                writeUTF(tile.lastModified.take(1024))
                writeUTF(tile.policy.take(1024))
                writeInt(tile.bytes.size)
                write(tile.bytes)
                flush()
            }
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun trimCache() {
        val tiles = cache.listFiles { file -> file.isFile && file.name.matches(Regex("16-[0-9]+-[0-9]+\\.tile")) }
            ?.sortedBy { it.lastModified() } ?: return
        var size = tiles.sumOf { it.length() }
        for (file in tiles) {
            if (size <= cacheLimit) return
            val length = file.length()
            if (file.delete()) size -= length
        }
    }
}
