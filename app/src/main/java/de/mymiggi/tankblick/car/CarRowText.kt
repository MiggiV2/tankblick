package de.mymiggi.tankblick.car

import android.content.Intent
import android.text.Spannable
import android.text.SpannableString
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.core.net.toUri
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.navapp.GeoUri

/** The price, or the reason there is none: "1,799 €", "closed", "no price". */
internal fun CarContext.carPriceText(row: CarStationRow): String = when (val price = row.price) {
    CarPrice.Closed -> getString(R.string.car_closed)
    CarPrice.Missing -> getString(R.string.car_no_price)
    is CarPrice.Value -> price.text
}

/** "2,3 km · 1,799 €", or just the price when there is no distance to show. */
internal fun CarContext.carDetails(row: CarStationRow): CharSequence {
    val priceText = carPriceText(row)
    val distanceKm = row.distanceKm ?: return priceText

    // The host renders the distance in the driver's units and locale; the
    // placeholder character is replaced by the span.
    val text = SpannableString("$DISTANCE_PLACEHOLDER · $priceText")
    text.setSpan(
        DistanceSpan.create(Distance.create(distanceKm, Distance.UNIT_KILOMETERS)),
        0,
        DISTANCE_PLACEHOLDER.length,
        Spannable.SPAN_INCLUSIVE_INCLUSIVE,
    )
    return text
}

/** Hands the station to the car's navigation app. */
internal fun CarContext.navigateTo(row: CarStationRow) {
    val uri = GeoUri.forStation(row.latitude, row.longitude, row.navigationName)
    try {
        startCarApp(Intent(CarContext.ACTION_NAVIGATE, uri.toUri()))
    } catch (_: HostException) {
        CarToast.makeText(this, R.string.car_navigation_failed, CarToast.LENGTH_LONG).show()
    }
}

private const val DISTANCE_PLACEHOLDER = "\u00a0"
