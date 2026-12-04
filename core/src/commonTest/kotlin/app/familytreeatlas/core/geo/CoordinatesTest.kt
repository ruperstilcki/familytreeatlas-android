package app.familytreeatlas.core.geo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoordinatesTest {
    private val grave = LatLng(44.8125, 20.4612)

    @Test
    fun decimalDegreesAsGoogleMapsShowsThem() {
        assertEquals(grave, parseCoordinates("44.8125, 20.4612"))
        assertEquals(grave, parseCoordinates("44.812500,20.461200"))
        assertEquals(grave, parseCoordinates("  44.8125 20.4612 "))
        assertEquals(grave, parseCoordinates("44.8125; 20.4612"))
        assertEquals(LatLng(-33.8568, 151.2153), parseCoordinates("-33.8568, 151.2153"))
        assertEquals(LatLng(40.7128, -74.006), parseCoordinates("40.7128, -74.0060"))
    }

    @Test
    fun hemisphereLettersBeforeOrAfter() {
        assertEquals(grave, parseCoordinates("44.8125° N, 20.4612° E"))
        assertEquals(grave, parseCoordinates("44.8125N 20.4612E"))
        assertEquals(grave, parseCoordinates("N44.8125 E20.4612"))
        assertEquals(grave, parseCoordinates("n 44.8125, e 20.4612"))
        // Longitude first, said by its letter.
        assertEquals(grave, parseCoordinates("20.4612E 44.8125N"))
        assertEquals(LatLng(-33.8568, -70.6483), parseCoordinates("33.8568S 70.6483W"))
    }

    @Test
    fun degreesMinutesSeconds() {
        assertEquals(LatLng(44.8125, 20.461194), parseCoordinates("44°48'45.0\"N 20°27'40.3\"E"))
        assertEquals(LatLng(44.8125, 20.461194), parseCoordinates("44° 48′ 45″ N, 20° 27′ 40.3″ E"))
        assertEquals(LatLng(44.8, 20.45), parseCoordinates("44°48'N 20°27'E"))
        assertNull(parseCoordinates("44°61'N 20°27'E"))
    }

    @Test
    fun googleMapsAndGeoLinks() {
        // The pin (!3d/!4d) wins over the middle of the view (@).
        assertEquals(
            LatLng(44.8099, 20.4819),
            parseCoordinates("https://www.google.com/maps/place/Novo+groblje/@44.8101,20.4793,17z/data=!3m1!4b1!4m6!3m5!1s0x47!8m2!3d44.8099!4d20.4819!16s"),
        )
        assertEquals(grave, parseCoordinates("https://www.google.com/maps/search/?api=1&query=44.8125%2C20.4612"))
        assertEquals(grave, parseCoordinates("https://maps.google.com/maps?q=44.8125,20.4612&z=17"))
        assertEquals(grave, parseCoordinates("https://www.google.com/maps/@44.8125,20.4612,18z"))
        assertEquals(grave, parseCoordinates("geo:44.8125,20.4612?z=17"))
        assertEquals(grave, parseCoordinates("geo:0,0?q=44.8125,20.4612(Grob)"))
        assertNull(parseCoordinates("geo:0,0?q=Novo groblje"))
        assertNull(parseCoordinates("https://maps.app.goo.gl/AbCdEf123"))
    }

    @Test
    fun notCoordinates() {
        assertNull(parseCoordinates(""))
        assertNull(parseCoordinates("Novo groblje"))
        assertNull(parseCoordinates("Novo groblje, parcela 12, grobnica 3"))
        assertNull(parseCoordinates("44.8125"))
        assertNull(parseCoordinates("44.8, 20.4, 7"))
        assertNull(parseCoordinates("91, 20"))
        assertNull(parseCoordinates("44, 181"))
        assertNull(parseCoordinates("44N 20N"))
    }

    @Test
    fun formattedTextIsReadBack() {
        assertEquals("44.8125, 20.4612", formatCoordinates(grave))
        assertEquals("-33.8568, 151.2153", formatCoordinates(LatLng(-33.8568, 151.2153)))
        assertEquals("0, -0.000001", formatCoordinates(LatLng(0.0, -0.000001)))
        assertEquals("45, 20.1", formatCoordinates(LatLng(45.0, 20.1)))
        for (p in listOf(grave, LatLng(-0.5, -179.999999), LatLng(89.123456, 0.000001))) {
            assertEquals(p, parseCoordinates(formatCoordinates(p)))
        }
    }
}
