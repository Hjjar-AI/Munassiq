package org.munassiq.app.telegram

import org.junit.Assert.*
import org.junit.Test

class MapPinTest {
    @Test
    fun fullGoogleMapsLinksPreferThePlacedMarkerAndNeverExpandShortLinks() {
        val pin = MapPin(33.5, 36.3)
        assertEquals(pin, MapPin.fromText("https://www.google.com/maps/search/?api=1&query=33.5%2C36.3"))
        assertEquals(pin, MapPin.fromText("https://www.google.com/maps/place/Example/@33.4,36.1,14z/data=!3d33.5!4d36.3"))
        assertThrows(CatalogFailure::class.java) { MapPin.fromText("https://maps.app.goo.gl/example") }
    }

    @Test
    fun viewportUsesTheSameProjectionAtEachZoom() {
        val original = MapPin(33.5, 36.3)
        for (zoom in listOf(minMapZoom, mapZoom, maxMapZoom)) {
            val viewport = MapViewport.around(original, zoom)
            val (x, y) = viewport.position(original)
            val roundTrip = viewport.pin(x, y)
            assertEquals(original.latitude, roundTrip.latitude, 0.000001)
            assertEquals(original.longitude, roundTrip.longitude, 0.000001)
        }
    }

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
