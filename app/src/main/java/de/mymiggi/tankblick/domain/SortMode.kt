package de.mymiggi.tankblick.domain

/** Ordering of the nearby list, mirrored by the API's `sort` parameter. */
enum class SortMode(
    val apiValue: String,
) {
    PRICE("price"),
    DISTANCE("dist"),
}

/**
 * Orders stations the way every list in the app shows them.
 *
 * Stations without a price for the chosen fuel go last when sorting by price:
 * they are useless at the top of a list the user is reading for prices.
 */
fun List<Station>.sortedFor(fuelType: FuelType, sortMode: SortMode): List<Station> =
    when (sortMode) {
        SortMode.PRICE -> sortedWith(compareBy(nullsLast()) { it.prices[fuelType] })
        SortMode.DISTANCE -> sortedWith(compareBy(nullsLast()) { it.distanceKm })
    }
