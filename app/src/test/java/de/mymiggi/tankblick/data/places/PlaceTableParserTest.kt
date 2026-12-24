package de.mymiggi.tankblick.data.places

import de.mymiggi.tankblick.domain.Place
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceTableParserTest {

    @Test
    fun `reads rows and skips the header`() {
        val places = parsePlaceTable(
            sequenceOf(
                "# Source: GeoNames",
                "10407\tBerlin\t52.5345\t13.4413",
                "",
                "80331\tMünchen\t48.1372\t11.5755",
            ),
        )

        assertEquals(
            listOf(
                Place("10407", "Berlin", 52.5345, 13.4413),
                Place("80331", "München", 48.1372, 11.5755),
            ),
            places,
        )
    }

    @Test
    fun `skips malformed lines instead of failing`() {
        val places = parsePlaceTable(
            sequenceOf(
                "10407\tBerlin\t52.5345",
                "10407\tBerlin\tnorth\t13.4",
                "01067\tDresden\t51.0577\t13.7168",
            ),
        )

        assertEquals(listOf("01067"), places.map { it.postCode })
    }
}
