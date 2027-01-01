package org.munassiq.app.telegram

import java.math.BigDecimal
import java.net.URI
import kotlin.math.*

internal data class MapPin(val latitude: Double, val longitude: Double) {
    init {
        requireCatalog(latitude in -85.05112878..85.05112878 && longitude in -180.0..180.0, Problem.INPUT)
    }

    val latitudeText: String get() = decimalText(latitude)
    val longitudeText: String get() = decimalText(longitude)

    val link: String
        get() = "https://www.openstreetmap.org/?mlat=$latitudeText&mlon=$longitudeText#map=16/$latitudeText/$longitudeText"

    private fun decimalText(value: Double) = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    companion object {
        private val googleHost = Regex("""(?:www\.|maps\.)?google\.(?:com|[a-z]{2}|(?:com|co)\.[a-z]{2})""")

        fun fromInput(latitude: String, longitude: String): MapPin? {
            if (latitude.isBlank() && longitude.isBlank()) return null
            return MapPin(coordinate(latitude), coordinate(longitude))
        }

        fun fromText(value: String): MapPin? {
            if (value.isBlank()) return null
            val normalized = value.trim().asciiDigits()
            val uri = runCatching { URI(normalized) }.getOrNull()
            if (uri?.scheme == "geo") return pair(uri.schemeSpecificPart.substringBefore('?'))
            if (uri?.scheme == "https" && uri.host in setOf("www.openstreetmap.org", "openstreetmap.org")) {
                val query = uri.query.orEmpty().split('&').mapNotNull { item ->
                    item.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] }
                }.toMap()
                if (query["mlat"] != null && query["mlon"] != null) return fromInput(query.getValue("mlat"), query.getValue("mlon"))
                val map = uri.fragment.orEmpty().removePrefix("map=").split('/')
                if (map.size == 3) return fromInput(map[1], map[2])
            }
            val host = uri?.host.orEmpty().lowercase(java.util.Locale.ROOT)
            val path = uri?.path.orEmpty()
            if (uri?.scheme == "https" && uri.userInfo == null && googleHost.matches(host) &&
                (path == "/maps" || path.startsWith("/maps/") || host.startsWith("maps."))) {
                val decimal = "[+-]?[0-9]+(?:[.][0-9]+)?"
                val marker = Regex("!3d($decimal)!4d($decimal)").find(path)
                    ?: Regex("@($decimal),($decimal)(?:,|/|$)").find(path)
                if (marker != null) return fromInput(marker.groupValues[1], marker.groupValues[2])
                val coordinates = uri.query.orEmpty().split('&').firstOrNull {
                    it.substringBefore('=') in setOf("q", "query", "ll")
                }?.substringAfter('=')?.removePrefix("loc:")
                if (coordinates != null) return pair(coordinates)
            }
            return pair(normalized)
        }

        private fun pair(value: String): MapPin {
            val parts = value.split(',', '،', ';').map(String::trim)
            requireCatalog(parts.size == 2, Problem.INPUT)
            return MapPin(coordinate(parts[0]), coordinate(parts[1]))
        }

        private fun coordinate(value: String): Double {
            val normalized = value.trim().map { char ->
                val digit = Character.digit(char, 10)
                when {
                    digit >= 0 -> ('0'.code + digit).toChar()
                    char == '٫' || char == ',' -> '.'
                    char == '−' -> '-'
                    else -> char
                }
            }.joinToString("")
            requireCatalog(normalized.matches(Regex("[+-]?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)")), Problem.INPUT)
            return normalized.toDouble()
        }
    }
}

internal const val mapPreviewWidth = 384
internal const val mapPreviewHeight = 192
internal const val mapZoom = 16
internal const val minMapZoom = 6
internal const val maxMapZoom = 19

internal data class MapViewport(val left: Int, val top: Int, val x: Double, val y: Double, val zoom: Int) {
    private val tileWorld = (1 shl zoom) * 256
    fun pin(horizontal: Double, vertical: Double): MapPin {
        val px = (left + horizontal * mapPreviewWidth).mod(tileWorld.toDouble())
        val py = (top + vertical * mapPreviewHeight).coerceIn(0.0, tileWorld.toDouble())
        return MapPin(Math.toDegrees(atan(sinh(PI * (1 - 2 * py / tileWorld)))).coerceIn(-85.05112878, 85.05112878),
            px * 360 / tileWorld - 180)
    }

    fun position(pin: MapPin): Pair<Double, Double> {
        val point = around(pin, zoom)
        val wrappingX = (point.x - left + tileWorld / 2.0).mod(tileWorld.toDouble()) - tileWorld / 2.0
        return wrappingX / mapPreviewWidth to (point.y - top) / mapPreviewHeight
    }

    companion object {
        fun around(pin: MapPin, zoom: Int = mapZoom): MapViewport {
            require(zoom in minMapZoom..maxMapZoom)
            val tileWorld = (1 shl zoom) * 256
            val radians = Math.toRadians(pin.latitude)
            val x = (pin.longitude + 180) * tileWorld / 360
            val y = (1 - ln(tan(radians) + 1 / cos(radians)) / PI) * tileWorld / 2
            return MapViewport(floor(x - mapPreviewWidth / 2).toInt(),
                floor(y - mapPreviewHeight / 2).toInt().coerceIn(0, tileWorld - mapPreviewHeight), x, y, zoom)
        }
    }
}
