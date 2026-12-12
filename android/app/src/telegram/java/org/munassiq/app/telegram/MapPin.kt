package org.munassiq.app.telegram

import java.math.BigDecimal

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
        fun fromInput(latitude: String, longitude: String): MapPin? {
            if (latitude.isBlank() && longitude.isBlank()) return null
            return MapPin(coordinate(latitude), coordinate(longitude))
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
