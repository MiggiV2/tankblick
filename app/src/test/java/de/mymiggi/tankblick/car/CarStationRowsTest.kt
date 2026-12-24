package de.mymiggi.tankblick.car

import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.GeoPoint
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
        position: GeoPoint? = null,
        radiusKm: Int? = null,
    ) = carStationRows(stations.toList(), fuelType, mode, limit, position, radiusKm)

    @Test
    fun `shows the price of the selected fuel the way german pumps write it`() {
        val row = rows(station("a"), fuelType = FuelType.DIESEL).single()

        assertEquals(CarPrice.Value("1,749 €"), row.price)
    }

    /** A closed station's last price is not one anybody can pay right now. */
    @Test
    fun `says closed instead of quoting a price`() {
        val row = rows(station("a", isOpen = false), mode = CarListMode.FAVORITES).single()

        assertEquals(CarPrice.Closed, row.price)
    }

    @Test
    fun `says so when the station reports no price for the fuel`() {
        val row = rows(station("a", e10 = null)).single()

        assertEquals(CarPrice.Missing, row.price)
    }

    /** The host decides how many places a driver may see; nothing beyond that is sent. */
    @Test
    fun `carries the address for the detail screen`() {
        val row = rows(station("a")).single()

        assertEquals("Hauptstr. 1, 10407 Berlin", row.address)
    }

    @Test
    fun `leaves closed stations out of the nearby list`() {
        val rows = rows(station("a", isOpen = false), station("b"), station("c", isOpen = false))

        assertEquals(listOf("b"), rows.map { it.stationId })
        assertEquals("1", rows.single().markerLabel)
    }

    /** Filtering after the cap would show fewer stations than fit on screen. */
    @Test
    fun `fills the limit with open stations`() {
        val rows = rows(
            station("a", isOpen = false),
            station("b"),
            station("c", isOpen = false),
            station("d"),
            station("e"),
            limit = 2,
        )

        assertEquals(listOf("b", "d"), rows.map { it.stationId })
        assertEquals(listOf("1", "2"), rows.map { it.markerLabel })
    }

    @Test
    fun `keeps closed favourites`() {
        val rows = rows(station("a", isOpen = false), station("b"), mode = CarListMode.FAVORITES)

        assertEquals(listOf("a", "b"), rows.map { it.stationId })
    }

    @Test
    fun `a smaller radius narrows the nearby list without a request`() {
        val rows = rows(
            station("a", distanceKm = 0.8),
            station("b", distanceKm = 3.0),
            station("c", distanceKm = 4.2),
            radiusKm = 3,
        )

        assertEquals(listOf("a", "b"), rows.map { it.stationId })
    }

    @Test
    fun `the radius filter runs before the cap`() {
        val rows = rows(
            station("far", distanceKm = 9.0),
            station("a", distanceKm = 1.0),
            station("b", distanceKm = 2.0),
            limit = 2,
            radiusKm = 5,
        )

        assertEquals(listOf("a", "b"), rows.map { it.stationId })
    }

    @Test
    fun `the radius leaves favourites alone`() {
        val rows = rows(station("a", distanceKm = 12.0), mode = CarListMode.FAVORITES, radiusKm = 1)

        assertEquals(listOf("a"), rows.map { it.stationId })
    }

    @Test
    fun `marks the radius step closest to the stored radius`() {
        assertEquals(listOf(1, 3, 5, 10, 25), CAR_RADIUS_STEPS_KM)
        assertEquals(2, carRadiusStepIndex(5))
        assertEquals(3, carRadiusStepIndex(8))
        assertEquals(4, carRadiusStepIndex(25))
        assertEquals(0, carRadiusStepIndex(1))
    }

    /** A host that claims to take anything must not get a template too big to send. */
    @Test
    fun `never sends more rows than the cap, whatever the host allows`() {
        val many = (1..500).map { station("s$it") }.toTypedArray()

        val rows = rows(*many, limit = Int.MAX_VALUE)

        assertEquals(MAX_CAR_ROWS, rows.size)
        assertEquals("1", rows.first().markerLabel)
    }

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

    /** The station is at 52.5, 13.4; 0.01 degrees north is about 1.1 km away. */
    @Test
    fun `adds the distance from the current position to a favourite's name`() {
        val row = rows(
            station("a", brand = "ARAL"),
            mode = CarListMode.FAVORITES,
            position = GeoPoint(52.51, 13.4),
        ).single()

        assertEquals("ARAL (1,1 km)", row.title)
    }

    @Test
    fun `puts the distance after the label the user gave the favourite`() {
        val row = rows(
            station("a", favoriteLabel = "Zuhause"),
            mode = CarListMode.FAVORITES,
            position = GeoPoint(52.5, 13.4),
        ).single()

        assertEquals("Zuhause (0 m)", row.title)
    }

    @Test
    fun `shows just the name of a favourite when the position is unknown`() {
        val row = rows(station("a", brand = "ARAL"), mode = CarListMode.FAVORITES).single()

        assertEquals("ARAL", row.title)
    }

    /** The nearby list shows the distance from the search in the text already. */
    @Test
    fun `leaves the nearby titles alone`() {
        val row = rows(station("a", brand = "ARAL"), position = GeoPoint(52.51, 13.4)).single()

        assertEquals("ARAL", row.title)
    }

    /** Still no map for favourites: the distance is in the title, not a distance span. */
    @Test
    fun `a favourite with a known distance still stays off the map`() {
        val rows = rows(station("a"), mode = CarListMode.FAVORITES, position = GeoPoint(52.5, 13.4))

        assertFalse(rows.fitsOnMap())
    }
}
