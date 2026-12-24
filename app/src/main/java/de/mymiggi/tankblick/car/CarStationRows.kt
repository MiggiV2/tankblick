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
    /** "Hauptstraße 1, 10407 Berlin", for the detail screen. */
    val address: String,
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
 * so the two never disagree. Closed stations are left out of the nearby list,
 * and so are stations beyond [radiusKm].
 * [limit] is what the car host allows on screen,
 * capped at [MAX_CAR_ROWS]; a driver only sees the top of the list, which is
 * why the order matters.
 *
 * Favourites do not use their stored distance: it is from whatever search
 * last found them, which says nothing about where the car is now. With a
 * current [position] they get the distance from there in the title instead,
 * "ARAL (2,3 km)"; without one, just the name.
 */
/**
 * Never more rows than this, whatever the host allows.
 *
 * Some hosts - the Desktop Head Unit among them - report a far higher limit
 * than they show. A 25 km search around a city caches hundreds of stations,
 * and a template with all of them, each with a map pin, outgrew the 1 MB a
 * Binder call may carry: the host never got it and reported the app as not
 * responding. Nobody scrolls that far while driving.
 */
const val MAX_CAR_ROWS = 20

fun carStationRows(
    stations: List<Station>,
    fuelType: FuelType,
    mode: CarListMode,
    limit: Int,
    position: GeoPoint? = null,
    radiusKm: Int? = null,
): List<CarStationRow> =
    stations
        // A closed station nearby is no use to a driver looking for fuel, and
        // filtering before the cap keeps the list at up to 20 that are open.
        // Favourites stay: the driver is after that one station, and "closed"
        // is the answer.
        .filter { mode == CarListMode.FAVORITES || it.isOpen }
        // A smaller radius than the cached search narrows the list right away,
        // without a request. A station without a distance cannot be judged,
        // so it stays.
        .filter { station ->
            val distance = station.distanceKm
            mode == CarListMode.FAVORITES || radiusKm == null || distance == null ||
                distance <= radiusKm
        }
        .take(limit.coerceIn(0, MAX_CAR_ROWS))
        .mapIndexed { index, station ->
            CarStationRow(
                stationId = station.id,
                title = station.carTitle(mode, position),
                navigationName = station.displayName,
                price = station.carPrice(fuelType),
                distanceKm = station.distanceKm.takeIf { mode == CarListMode.NEARBY },
                markerLabel = (index + 1).toString(),
                address = station.address,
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

/** The radii the car offers. Few, because every row is a glance away from the road. */
val CAR_RADIUS_STEPS_KM = listOf(1, 3, 5, 10, 25)

/**
 * Which step to mark as chosen. The phone allows any radius from 1 to 25 km,
 * so the stored one need not be a step; the nearest is marked then.
 */
fun carRadiusStepIndex(radiusKm: Int): Int =
    CAR_RADIUS_STEPS_KM.indices.minBy { kotlin.math.abs(CAR_RADIUS_STEPS_KM[it] - radiusKm) }
