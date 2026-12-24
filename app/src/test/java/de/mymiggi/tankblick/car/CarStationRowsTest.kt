package de.mymiggi.tankblick.car

import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.Prices
import de.mymiggi.tankblick.domain.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarStationRowsTest {

    private fun station(
        id: String,
        brand: String = "ARAL",
        e10: Double? = 1.799,
        diesel: Double? = 1.749,
        isOpen: Boolean = true,
        distanceKm: Double? = 2.3,
        favoriteLabel: String? = null,
    ) = Station(
        id = id,
        name = "Station $id",
        brand = brand,
        street = "Hauptstr.",
        houseNumber = "1",
        postCode = "10407",
        place = "Berlin",
        latitude = 52.5,
        longitude = 13.4,
        isOpen = isOpen,
        distanceKm = distanceKm,
        prices = Prices(e5 = 1.859, e10 = e10, diesel = diesel),
        isFavorite = favoriteLabel != null,
        favoriteLabel = favoriteLabel,
    )

    private fun rows(
        vararg stations: Station,
        fuelType: FuelType = FuelType.E10,
        mode: CarListMode = CarListMode.NEARBY,
        limit: Int = 6,
    ) = carStationRows(stations.toList(), fuelType, mode, limit)

    @Test
    fun `shows the price of the selected fuel the way german pumps write it`() {
        val row = rows(station("a"), fuelType = FuelType.DIESEL).single()

        assertEquals(CarPrice.Value("1,749 €"), row.price)
    }

    /** A closed station's last price is not one anybody can pay right now. */
    @Test
    fun `says closed instead of quoting a price`() {
        val row = rows(station("a", isOpen = false)).single()

        assertEquals(CarPrice.Closed, row.price)
    }

    @Test
    fun `says so when the station reports no price for the fuel`() {
        val row = rows(station("a", e10 = null)).single()

        assertEquals(CarPrice.Missing, row.price)
    }

    /** The host decides how many places a driver may see; nothing beyond that is sent. */
    @Test
    fun `stops at the limit the car host allows`() {
        val rows = rows(station("a"), station("b"), station("c"), limit = 2)

        assertEquals(listOf("a", "b"), rows.map { it.stationId })
    }

    @Test
    fun `copes with a host that allows no places`() {
        assertTrue(rows(station("a"), limit = 0).isEmpty())
    }

    /** The order comes from the caller, so the car and the phone never disagree. */
    @Test
    fun `keeps the order it was given`() {
        val rows = rows(station("dear", e10 = 1.899), station("cheap", e10 = 1.599))

        assertEquals(listOf("dear", "cheap"), rows.map { it.stationId })
    }

    @Test
    fun `numbers the map pins in list order`() {
        val rows = rows(station("a"), station("b"), station("c"))

        assertEquals(listOf("1", "2", "3"), rows.map { it.markerLabel })
    }

    @Test
    fun `shows the distance from the search in the nearby list`() {
        val row = rows(station("a", distanceKm = 2.3)).single()

        assertEquals(2.3, row.distanceKm!!, 1e-9)
    }

    /** A favourite's distance is from an old search, not from where the car is now. */
    @Test
    fun `leaves out the distance for favourites`() {
        val row = rows(station("a", distanceKm = 2.3), mode = CarListMode.FAVORITES).single()

        assertNull(row.distanceKm)
    }

    @Test
    fun `titles a favourite with the label the user gave it`() {
        val row = rows(station("a", favoriteLabel = "Zuhause"), mode = CarListMode.FAVORITES).single()

        assertEquals("Zuhause", row.title)
    }

    /** "Zuhause" means nothing to a navigation app; the brand finds the right place. */
    @Test
    fun `navigates by the station's own name rather than the label`() {
        val row = rows(station("a", brand = "ARAL", favoriteLabel = "Zuhause")).single()

        assertEquals("ARAL", row.navigationName)
    }

    @Test
    fun `ignores a blank label`() {
        val row = rows(station("a", brand = "ARAL", favoriteLabel = "  ")).single()

        assertEquals("ARAL", row.title)
    }

    /** The map template crashes the app on a row without a distance. */
    @Test
    fun `nearby rows with a distance may go on the map`() {
        assertTrue(rows(station("a"), station("b")).fitsOnMap())
    }

    @Test
    fun `favourites never go on the map`() {
        assertFalse(rows(station("a"), mode = CarListMode.FAVORITES).fitsOnMap())
    }

    @Test
    fun `one nearby row without a distance keeps the list off the map`() {
        assertFalse(rows(station("a"), station("b", distanceKm = null)).fitsOnMap())
    }
}
