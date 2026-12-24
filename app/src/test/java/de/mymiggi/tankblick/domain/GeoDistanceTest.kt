package de.mymiggi.tankblick.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoDistanceTest {

    @Test
    fun `a point is no distance from itself`() {
        val berlin = GeoPoint(52.52, 13.405)

        assertEquals(0.0, berlin.distanceKmTo(berlin), 1e-9)
    }

    /** Berlin to Munich is about 504 km as the crow flies. */
    @Test
    fun `matches a known distance`() {
        val berlin = GeoPoint(52.5200, 13.4050)
        val munich = GeoPoint(48.1351, 11.5820)

        assertEquals(504.0, berlin.distanceKmTo(munich), 2.0)
    }

    @Test
    fun `is the same in both directions`() {
        val a = GeoPoint(52.5, 13.4)
        val b = GeoPoint(52.6, 13.2)

        assertEquals(a.distanceKmTo(b), b.distanceKmTo(a), 1e-9)
    }

    /** One hundredth of a degree of latitude is about 1.11 km everywhere. */
    @Test
    fun `is right at the short range a favourite is usually at`() {
        val a = GeoPoint(52.50, 13.40)
        val b = GeoPoint(52.51, 13.40)

        assertEquals(1.112, a.distanceKmTo(b), 0.005)
    }
}
