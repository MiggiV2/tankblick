package de.mymiggi.tankblick.domain

/**
 * A postcode area to search around instead of the user's own position.
 *
 * Comes from the bundled GeoNames table, so picking one never touches the
 * network; only the coordinates end up in the request to Tankerkönig.
 */
data class Place(
    val postCode: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
) {
    /** How the place is shown: "10407 Berlin". */
    val label: String get() = "$postCode $name"
}
