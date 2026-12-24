package de.mymiggi.tankblick.car

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.text.Spannable
import android.text.SpannableString
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.TankblickApplication
import de.mymiggi.tankblick.data.repo.StationRefresher
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.GeoPoint
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.domain.sortedFor
import de.mymiggi.tankblick.location.LocationResult
import de.mymiggi.tankblick.navapp.GeoUri
import de.mymiggi.tankblick.ui.nearby.NearbyMessage
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stations for either the nearby search or the favourites.
 *
 * Nearby stations go next to a map the car host draws. Favourites get a plain
 * list, see [fitsOnMap].
 *
 * Shows what is in the cache and asks the network only when the driver taps
 * "Refresh", exactly like the phone screens. The phone and the car share one
 * rate limiter, so a refresh on one counts against the other.
 *
 * Tapping a row hands the station to the car's navigation app.
 */
class StationListCarScreen(
    carContext: CarContext,
    private val mode: CarListMode,
) : Screen(carContext) {

    private val container =
        (carContext.applicationContext as TankblickApplication).container

    private var stations: List<Station> = emptyList()
    private var fuelType: FuelType = FuelType.E10
    private var hasLoaded = false
    private var isRefreshing = false

    /** Where the car is, for the favourites' distances. Null until known. */
    private var position: GeoPoint? = null

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Each time the screen comes back, the car has likely moved.
                if (mode == CarListMode.FAVORITES) launch { locate() }

                val cached = when (mode) {
                    CarListMode.NEARBY -> container.stationRepository.observeNearby()
                    CarListMode.FAVORITES -> container.stationRepository.observeFavorites()
                }
                combine(cached, container.settingsStore.settings) { list, settings ->
                    // Favourites keep the order they were added in, as on the phone.
                    val ordered = when (mode) {
                        CarListMode.NEARBY -> list.sortedFor(settings.fuelType, settings.sortMode)
                        CarListMode.FAVORITES -> list
                    }
                    ordered to settings.fuelType
                }.collect { (list, fuel) ->
                    stations = list
                    fuelType = fuel
                    hasLoaded = true
                    invalidate()
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val headerAction = if (mode == CarListMode.NEARBY) Action.APP_ICON else Action.BACK
        // Both templates refuse a list while loading, so it is one or the other.
        val loading = !hasLoaded || isRefreshing

        val mapRows = carStationRows(stations, fuelType, mode, limit(PLACE_LIST))
        if (mode == CarListMode.NEARBY && mapRows.fitsOnMap()) {
            val builder = PlaceListMapTemplate.Builder()
                .setTitle(title())
                .setHeaderAction(headerAction)
                .setCurrentLocationEnabled(hasLocationPermission())
                .setActionStrip(actionStrip())
            if (loading) return builder.setLoading(true).build()
            return builder.setItemList(itemList(mapRows, withPlaces = true)).build()
        }

        val builder = ListTemplate.Builder()
            .setTitle(title())
            .setHeaderAction(headerAction)
            .setActionStrip(actionStrip())
        if (loading) return builder.setLoading(true).build()
        val listRows = carStationRows(stations, fuelType, mode, limit(LIST), position)
        return builder.setSingleList(itemList(listRows, withPlaces = false)).build()
    }

    private fun title(): String {
        val fuel = carContext.getString(fuelType.labelRes())
        return when (mode) {
            CarListMode.NEARBY -> carContext.getString(R.string.car_title_nearby, fuel)
            CarListMode.FAVORITES -> carContext.getString(R.string.car_title_favorites, fuel)
        }
    }

    private fun actionStrip(): ActionStrip {
        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_action_refresh))
                    .setOnClickListener { refresh() }
                    .build(),
            )
        if (mode == CarListMode.NEARBY) {
            strip.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_action_more))
                    .setOnClickListener { screenManager.push(OptionsCarScreen(carContext)) }
                    .build(),
            )
        }
        return strip.build()
    }

    private fun itemList(rows: List<CarStationRow>, withPlaces: Boolean): ItemList {
        val list = ItemList.Builder()
            .setNoItemsMessage(
                carContext.getString(
                    when (mode) {
                        CarListMode.NEARBY -> R.string.car_empty_nearby
                        CarListMode.FAVORITES -> R.string.car_empty_favorites
                    },
                ),
            )
        rows.forEach { list.addItem(row(it, withPlace = withPlaces)) }
        return list.build()
    }

    private fun row(row: CarStationRow, withPlace: Boolean): Row {
        val builder = Row.Builder()
            .setTitle(row.title)
            .addText(details(row))
            .setOnClickListener { navigateTo(row) }

        if (withPlace) {
            val place = Place.Builder(CarLocation.create(row.latitude, row.longitude))
                // Numbered pins, so the map and the list can be matched at a glance.
                .setMarker(PlaceMarker.Builder().setLabel(row.markerLabel).build())
                .build()
            builder.setMetadata(Metadata.Builder().setPlace(place).build())
        }
        return builder.build()
    }

    /** "1,799 € · 2,3 km", or the reason there is no price. */
    private fun details(row: CarStationRow): CharSequence {
        val priceText = when (val price = row.price) {
            CarPrice.Closed -> carContext.getString(R.string.car_closed)
            CarPrice.Missing -> carContext.getString(R.string.car_no_price)
            is CarPrice.Value -> price.text
        }
        val distanceKm = row.distanceKm ?: return priceText

        // The host renders the distance in the driver's units and locale; the
        // placeholder character is replaced by the span.
        val text = SpannableString("$DISTANCE_PLACEHOLDER · $priceText")
        text.setSpan(
            DistanceSpan.create(
                Distance.create(distanceKm, Distance.UNIT_KILOMETERS),
            ),
            0,
            DISTANCE_PLACEHOLDER.length,
            Spannable.SPAN_INCLUSIVE_INCLUSIVE,
        )
        return text
    }

    private fun refresh() {
        if (isRefreshing) return
        isRefreshing = true
        invalidate()

        lifecycleScope.launch {
            val message = when (mode) {
                CarListMode.NEARBY -> container.stationRefresher.refreshNearby(container.locationSource)
                CarListMode.FAVORITES -> {
                    launch { locate() }
                    container.stationRefresher.refreshFavorites()
                }
            }
            isRefreshing = false
            invalidate()
            message?.let(::show)
        }
    }

    /**
     * One position fix for the favourites' distances. Stays on the device: no
     * request goes out for it. Without permission or a fix the titles simply
     * show no distance; the driver is not asked, since the list works without.
     */
    private suspend fun locate() {
        val result = withTimeoutOrNull(StationRefresher.LOCATION_TIMEOUT_MILLIS) {
            container.locationSource.currentLocation()
        }
        if (result is LocationResult.Available) {
            position = GeoPoint(result.latitude, result.longitude)
            invalidate()
        }
    }

    private fun show(message: NearbyMessage) {
        if (message == NearbyMessage.NeedsLocationPermission) {
            requestLocationPermission()
            return
        }
        CarToast.makeText(carContext, message.carText(), CarToast.LENGTH_LONG).show()
    }

    /**
     * Asks on the phone, which is where Android shows permission dialogs. If the
     * driver agrees, the search they asked for runs right away.
     */
    private fun requestLocationPermission() {
        carContext.requestPermissions(
            listOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ),
        ) { granted, _ ->
            if (granted.isNotEmpty()) {
                refresh()
            } else {
                CarToast.makeText(
                    carContext,
                    R.string.car_message_needs_location_permission,
                    CarToast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun navigateTo(row: CarStationRow) {
        val uri = GeoUri.forStation(row.latitude, row.longitude, row.navigationName)
        try {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, uri.toUri()))
        } catch (_: HostException) {
            CarToast.makeText(carContext, R.string.car_navigation_failed, CarToast.LENGTH_LONG)
                .show()
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Hosts cap how many rows a driver may be shown; asking beats guessing. */
    private fun limit(type: Int): Int =
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(type)

    /** Shorter than the phone's banner texts: these are read at a glance, while driving. */
    private fun NearbyMessage.carText(): String = when (this) {
        NearbyMessage.MissingApiKey -> carContext.getString(R.string.car_message_missing_api_key)
        NearbyMessage.NeedsLocationPermission ->
            carContext.getString(R.string.car_message_needs_location_permission)
        NearbyMessage.LocationDisabled -> carContext.getString(R.string.car_message_location_disabled)
        NearbyMessage.LocationUnavailable ->
            carContext.getString(R.string.car_message_location_unavailable)
        NearbyMessage.NoResults -> carContext.getString(R.string.car_message_no_results)
        NearbyMessage.Offline -> carContext.getString(R.string.car_message_offline)
        NearbyMessage.InvalidKey -> carContext.getString(R.string.car_message_invalid_key)
        is NearbyMessage.RateLimited -> carContext.resources.getQuantityString(
            R.plurals.car_message_rate_limited,
            retryInSeconds.toInt(),
            retryInSeconds,
        )
        is NearbyMessage.ServerError -> carContext.getString(R.string.car_message_server_error)
        is NearbyMessage.Failed -> carContext.getString(R.string.car_message_failed)
    }

    private fun FuelType.labelRes(): Int = when (this) {
        FuelType.E5 -> R.string.fuel_e5
        FuelType.E10 -> R.string.fuel_e10
        FuelType.DIESEL -> R.string.fuel_diesel
    }

    private companion object {
        const val DISTANCE_PLACEHOLDER = "\u00a0"
        const val PLACE_LIST = ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST
        const val LIST = ConstraintManager.CONTENT_LIMIT_TYPE_LIST
    }
}
