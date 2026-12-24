package de.mymiggi.tankblick.car

import android.Manifest
import android.content.pm.PackageManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import de.mymiggi.tankblick.R

/**
 * One station, before handing it to the navigation app.
 *
 * In the list, the host fits all pins on screen and may hide some behind its
 * list panel. Here the map has a single pin, so the driver can see where the
 * station is before driving there. Costs no request: the row comes from the
 * list, which came from the cache.
 *
 * A station without a distance - a favourite - cannot go on the map template,
 * which insists on one, so it gets a pane without a map instead.
 */
class StationDetailCarScreen(
    carContext: CarContext,
    private val row: CarStationRow,
) : Screen(carContext) {

    override fun onGetTemplate(): Template =
        if (row.distanceKm != null) mapTemplate() else paneTemplate()

    private fun mapTemplate(): Template {
        val place = Place.Builder(CarLocation.create(row.latitude, row.longitude))
            // Same number as in the list, so the driver knows it is the same pin.
            .setMarker(PlaceMarker.Builder().setLabel(row.markerLabel).build())
            .build()
        val stationRow = Row.Builder()
            // The distance goes in the text, as in the list: the map template
            // rejects a row without one there.
            .setTitle(row.address.ifBlank { row.title })
            .addText(carContext.carDetails(row))
            .setMetadata(Metadata.Builder().setPlace(place).build())
            .setOnClickListener { carContext.navigateTo(row) }
            .build()

        return PlaceListMapTemplate.Builder()
            .setTitle(row.title)
            .setHeaderAction(Action.BACK)
            .setCurrentLocationEnabled(hasLocationPermission())
            .setItemList(ItemList.Builder().addItem(stationRow).build())
            .setActionStrip(ActionStrip.Builder().addAction(navigateAction()).build())
            .build()
    }

    private fun paneTemplate(): Template {
        val pane = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(carContext.carPriceText(row))
                    .apply { if (row.address.isNotBlank()) addText(row.address) }
                    .build(),
            )
            .addAction(navigateAction())
            .build()

        return PaneTemplate.Builder(pane)
            .setTitle(row.title)
            .setHeaderAction(Action.BACK)
            .build()
    }

    private fun navigateAction(): Action =
        Action.Builder()
            .setTitle(carContext.getString(R.string.car_action_navigate))
            .setOnClickListener { carContext.navigateTo(row) }
            .build()

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
