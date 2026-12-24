package de.mymiggi.tankblick.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A position on the map, without the Android types around it. */
data class GeoPoint(val latitude: Double, val longitude: Double)

/**
 * Great-circle distance in kilometres, computed on the device.
 *
 * For favourites, whose stored distance is from whatever search last found
 * them. Haversine on a spherical earth is off by well under one percent, far
 * less than the "2,3 km" it ends up as.
 */
fun GeoPoint.distanceKmTo(other: GeoPoint): Double {
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLon = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_KM * asin(sqrt(a))
}

private const val EARTH_RADIUS_KM = 6371.0
