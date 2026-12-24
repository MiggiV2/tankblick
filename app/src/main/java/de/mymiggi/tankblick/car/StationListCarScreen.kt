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
import de.mymiggi.tankblick.domain.DistanceFormatter
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.PriceFormatter
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.domain.sortedFor
import de.mymiggi.tankblick.navapp.GeoUri
import de.mymiggi.tankblick.ui.nearby.NearbyMessage
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Stations next to a map the car host draws, for either the nearby search or
 * the favourites.
 *
 * Shows what is in the cache and asks the network only when the driver taps
 * "Refresh", exactly like the phone screens. The phone and the car share one
 * rate limiter, so a refresh on one counts against the other.
 *
 * Tapping a row hands the station to the car's navigation app.
 */
class StationListCarScreen(
    carContext: CarContext,
    private val mode: Mode,
) : Screen(carContext) {

    enum class Mode { NEARBY, FAVORITES }

    private val container =
        (carContext.applicationContext as TankblickApplication).container

    private var stations: List<Station> = emptyList()
    private var fuelType: FuelType = FuelType.E10
    private var hasLoaded = false
    private var isRefreshing = false

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val cached = when (mode) {
                    Mode.NEARBY -> container.stationRepository.observeNearby()
                    Mode.FAVORITES -> container.stationRepository.observeFavorites()
                }
                combine(cached, container.settingsStore.settings) { list, settings ->
                    // Favourites keep the order they were added in, as on the phone.
                    val ordered = when (mode) {
                        Mode.NEARBY -> list.sortedFor(settings.fuelType, settings.sortMode)
                        Mode.FAVORITES -> list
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
        val builder = PlaceListMapTemplate.Builder()
            .setTitle(title())
            .setHeaderAction(if (mode == Mode.NEARBY) Action.APP_ICON else Action.BACK)
            .setCurrentLocationEnabled(hasLocationPermission())
            .setActionStrip(actionStrip())

        // The template refuses a list while loading, so it is one or the other.
        if (!hasLoaded || isRefreshing) return builder.setLoading(true).build()

        return builder.setItemList(itemList()).build()
    }

    private fun title(): String {
        val fuel = carContext.getString(fuelType.labelRes())
        return when (mode) {
            Mode.NEARBY -> carContext.getString(R.string.car_title_nearby, fuel)
            Mode.FAVORITES -> carContext.getString(R.string.car_title_favorites, fuel)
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
        if (mode == Mode.NEARBY) {
            strip.addAction(
                Action.Builder()
                    .setTitle(carContext.getString(R.string.car_action_favorites))
                    .setOnClickListener {
                        screenManager.push(StationListCarScreen(carContext, Mode.FAVORITES))
                    }
                    .build(),
            )
        }
        return strip.build()
    }

    private fun itemList(): ItemList {
        val list = ItemList.Builder()
            .setNoItemsMessage(
                carContext.getString(
                    when (mode) {
                        Mode.NEARBY -> R.string.car_empty_nearby
                        Mode.FAVORITES -> R.string.car_empty_favorites
                    },
                ),
            )

        // Hosts cap how many places a driver may be shown; asking beats guessing.
        stations.take(placeLimit()).forEachIndexed { index, station ->
            list.addItem(row(station, index))
        }
        return list.build()
    }

    private fun row(station: Station, index: Int): Row {
        val place = Place.Builder(CarLocation.create(station.latitude, station.longitude))
            // Numbered pins, so the map and the list can be matched at a glance.
            .setMarker(PlaceMarker.Builder().setLabel((index + 1).toString()).build())
            .build()

        return Row.Builder()
            .setTitle(station.favoriteLabel?.takeIf { it.isNotBlank() } ?: station.displayName)
            .addText(details(station))
            .setMetadata(Metadata.Builder().setPlace(place).build())
            .setOnClickListener { navigateTo(station) }
            .build()
    }

    /** "1,799 € · 2,3 km", or the reason there is no price. */
    private fun details(station: Station): CharSequence {
        val price = station.prices[fuelType]
        val priceText = when {
            !station.isOpen -> carContext.getString(R.string.car_closed)
            price == null -> carContext.getString(R.string.car_no_price)
            else -> "${PriceFormatter.format(price)} €"
        }

        // A favourite's distance is from whatever search last found it, which
        // says nothing about where the car is now.
        val distanceKm = station.distanceKm.takeIf { mode == Mode.NEARBY }
            ?: return priceText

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
                Mode.NEARBY -> container.stationRefresher.refreshNearby(container.locationSource)
                Mode.FAVORITES -> container.stationRefresher.refreshFavorites()
            }
            isRefreshing = false
            invalidate()
            message?.let(::show)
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

    private fun navigateTo(station: Station) {
        val uri = GeoUri.forStation(station.latitude, station.longitude, station.displayName)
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

    private fun placeLimit(): Int =
        carContext.getCarService(ConstraintManager::class.java)
            .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)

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
    }
}
