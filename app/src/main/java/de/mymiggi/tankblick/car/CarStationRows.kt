package de.mymiggi.tankblick.car

import de.mymiggi.tankblick.domain.DistanceFormatter
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.GeoPoint
import de.mymiggi.tankblick.domain.PriceFormatter
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.domain.distanceKmTo

/** Which list a car screen shows. */
enum class CarListMode { NEARBY, FAVORITES }

/**
 * One row of the car list, with every decision already made.
 *
 * Kept free of Android and Car App Library types, so what the driver gets to
 * see is testable on the JVM. The screen only turns this into a template.
 */
data class CarStationRow(
    val stationId: String,
    val title: String,
    /** Used for the navigation target, where a favourite's own label means nothing. */
    val navigationName: String,
    val price: CarPrice,
    /** Null when a distance would be misleading, see [carStationRows]. */
    val distanceKm: Double?,
    /** Short enough for a map pin, which takes at most three characters. */
    val markerLabel: String,
    val latitude: Double,
    val longitude: Double,
)

sealed interface CarPrice {
    data object Closed : CarPrice
    data object Missing : CarPrice

    /** "1,799 €" - one line, since the car has no room for the raised last digit. */
    data class Value(val text: String) : CarPrice
}

/**
 * Turns the cached stations into what the car screen shows.
 *
 * The caller passes the stations already in the order the phone would use,
 * so the two never disagree. [limit] is what the car host allows on screen;
 * a driver only sees the top of the list, which is why the order matters.
 *
 * Favourites do not use their stored distance: it is from whatever search
 * last found them, which says nothing about where the car is now. With a
 * current [position] they get the distance from there in the title instead,
 * "ARAL (2,3 km)"; without one, just the name.
 */
fun carStationRows(
    stations: List<Station>,
    fuelType: FuelType,
    mode: CarListMode,
    limit: Int,
    position: GeoPoint? = null,
): List<CarStationRow> =
    stations.take(limit.coerceAtLeast(0)).mapIndexed { index, station ->
        CarStationRow(
            stationId = station.id,
            title = station.carTitle(mode, position),
            navigationName = station.displayName,
            price = station.carPrice(fuelType),
            distanceKm = station.distanceKm.takeIf { mode == CarListMode.NEARBY },
            markerLabel = (index + 1).toString(),
            latitude = station.latitude,
            longitude = station.longitude,
        )
    }

private fun Station.carTitle(mode: CarListMode, position: GeoPoint?): String {
    val name = favoriteLabel?.takeIf { it.isNotBlank() } ?: displayName
    if (mode != CarListMode.FAVORITES || position == null) return name
    val km = position.distanceKmTo(GeoPoint(latitude, longitude))
    return "$name (${DistanceFormatter.format(km)})"
}

private fun Station.carPrice(fuelType: FuelType): CarPrice {
    // A closed station's last price is not one anybody can pay right now.
    if (!isOpen) return CarPrice.Closed
    val price = prices[fuelType] ?: return CarPrice.Missing
    return CarPrice.Value("${PriceFormatter.format(price)} €")
}

/**
 * Whether these rows may go next to the host's map.
 *
 * The map template insists on a distance in every row it can navigate to and
 * crashes the app otherwise. Favourites have none on purpose, so they get a
 * plain list instead, and so does a nearby list with a row the API sent
 * without a distance.
 */
fun List<CarStationRow>.fitsOnMap(): Boolean = all { it.distanceKm != null }
