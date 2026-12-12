package org.munassiq.app.telegram

import org.junit.Assert.*
import org.junit.Test

class MapPinTest {
    @Test
    fun acceptsArabicDigitsAndBuildsAnOpenStreetMapMarkerLink() {
        val pin = MapPin.fromInput("٣٣٫٥١٣٨", "٣٦٫٢٧٦٥")
        assertEquals(MapPin(33.5138, 36.2765), pin)
        assertEquals("https://www.openstreetmap.org/?mlat=33.5138&mlon=36.2765#map=16/33.5138/36.2765", pin?.link)
    }

    @Test
    fun emptyPinRemainsOptionalAndPartialOrOutOfRangePinIsRejected() {
        assertNull(MapPin.fromInput(" ", ""))
        assertThrows(CatalogFailure::class.java) { MapPin.fromInput("33", "") }
        assertThrows(CatalogFailure::class.java) { MapPin.fromInput("86", "36") }
        assertThrows(CatalogFailure::class.java) { MapPin.fromInput("33", "181") }
        assertThrows(CatalogFailure::class.java) { MapPin(Double.NaN, 36.0) }
    }

    @Test
    fun smallCoordinatesRoundTripThroughTheEditor() {
        val pin = MapPin(0.00001, -0.000003)
        assertEquals(pin, MapPin.fromInput(pin.latitudeText, pin.longitudeText))
    }
}
