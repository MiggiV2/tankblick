package de.mymiggi.tankblick.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mymiggi.tankblick.data.places.PlaceDirectory
import de.mymiggi.tankblick.data.prefs.ApiKeyStore
import de.mymiggi.tankblick.data.prefs.Settings
import de.mymiggi.tankblick.data.prefs.SettingsStore
import de.mymiggi.tankblick.data.remote.ApiResult
import de.mymiggi.tankblick.data.repo.StationRepository
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.Place
import de.mymiggi.tankblick.domain.SortMode
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.location.LocationResult
import de.mymiggi.tankblick.location.LocationSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Something the user needs to know about, shown as a banner above the list. */
sealed interface NearbyMessage {

    data object MissingApiKey : NearbyMessage
    data object NeedsLocationPermission : NearbyMessage
    data object LocationDisabled : NearbyMessage
    data object LocationUnavailable : NearbyMessage
    data object NoResults : NearbyMessage
    data object Offline : NearbyMessage
    data object InvalidKey : NearbyMessage
    data class RateLimited(val retryInSeconds: Long) : NearbyMessage
    data class ServerError(val statusCode: Int) : NearbyMessage
    data class Failed(val detail: String?) : NearbyMessage
}

data class NearbyUiState(
    val stations: List<Station> = emptyList(),
    val fuelType: FuelType = FuelType.E10,
    val radiusKm: Int = Settings.DEFAULT_RADIUS_KM,
    val sortMode: SortMode = SortMode.PRICE,
    val isRefreshing: Boolean = false,
    val message: NearbyMessage? = null,
    /** Epoch millis of the oldest price on screen, or null when there is nothing to show. */
    val lastUpdatedAt: Long? = null,
    /** The place searched around instead of the user's position, or null for "where I am". */
    val searchPlace: Place? = null,
    val placeQuery: String = "",
    val placeSuggestions: List<Place> = emptyList(),
)

class NearbyViewModel(
    private val stationRepository: StationRepository,
    private val apiKeyStore: ApiKeyStore,
    private val settingsStore: SettingsStore,
    /** The device's position; only asked when no search place is set. */
    private val locationSource: LocationSource,
    private val placeDirectory: PlaceDirectory = PlaceDirectory.None,
) : ViewModel() {

    private val transientState = MutableStateFlow(TransientState())
    private val placeSearch = MutableStateFlow(PlaceSearch())
    private var placeSearchJob: Job? = null

    val uiState: StateFlow<NearbyUiState> = combine(
        stationRepository.observeNearby(),
        settingsStore.settings,
        transientState,
        placeSearch,
    ) { stations, settings, transient, search ->
        NearbyUiState(
            stations = stations.sortedFor(settings.fuelType, settings.sortMode),
            fuelType = settings.fuelType,
            radiusKm = settings.radiusKm,
            sortMode = settings.sortMode,
            isRefreshing = transient.isRefreshing,
            message = transient.message,
            lastUpdatedAt = stations.minOfOrNull { it.fetchedAt },
            searchPlace = settings.searchPlace,
            placeQuery = search.query,
            placeSuggestions = search.suggestions,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = NearbyUiState(),
    )

    /**
     * Fetches a position and a fresh result set, around the search place if
     * one is set and around the user otherwise.
     *
     * The only place in the nearby screen that touches the network. Changing
     * the fuel type or the sort order deliberately does not: one response
     * carries all three prices, and spending a request on a re-sort would burn
     * a minute of the user's rate-limit budget for nothing.
     */
    fun refresh() {
        startRefresh(Target.Current)
    }

    private fun startRefresh(target: Target) {
        if (transientState.value.isRefreshing) return

        viewModelScope.launch {
            transientState.value = TransientState(isRefreshing = true)

            val apiKey = apiKeyStore.apiKey.first()
            if (apiKey == null) {
                transientState.value = TransientState(message = NearbyMessage.MissingApiKey)
                return@launch
            }

            val settings = settingsStore.settings.first()
            val place = when (target) {
                Target.Current -> settings.searchPlace
                is Target.NewPlace -> target.place
                Target.OwnLocation -> null
            }

            // With a place to search around, the device is not asked at all:
            // no permission prompt, no fix, nothing that says where the user is.
            val location = if (place != null) {
                LocationResult.Available(place.latitude, place.longitude)
            } else {
                // A provider that never calls back would otherwise leave the
                // screen refreshing forever, and refresh() ignores further taps
                // while one is running - the button would stay dead until restart.
                withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
                    locationSource.currentLocation()
                } ?: LocationResult.Unavailable
            }

            if (location !is LocationResult.Available) {
                // Asked for the own position and could not get it: still the
                // user's choice, so the next refresh - say, after granting the
                // permission - must not fall back to the old place.
                if (target == Target.OwnLocation) switchTo(null)
                transientState.value = TransientState(message = location.toMessage())
                return@launch
            }

            val result = stationRepository.refreshNearby(
                apiKey = apiKey,
                latitude = location.latitude,
                longitude = location.longitude,
                radiusKm = settings.radiusKm,
            )

            if (result is ApiResult.InvalidKey) apiKeyStore.reportRejected(apiKey)

            // Only a search that went through changes where the list is from.
            // Otherwise - rate limit, offline - the list on screen is still
            // the old one, so the heading stays, and so does what the user
            // typed, ready for another try.
            if (target != Target.Current && result is ApiResult.Success) switchTo(place)

            transientState.value = TransientState(message = result.toMessage())
        }
    }

    private suspend fun switchTo(place: Place?) {
        settingsStore.setSearchPlace(place)
        placeSearchJob?.cancel()
        placeSearch.value = PlaceSearch()
    }

    fun setFuelType(fuelType: FuelType) {
        viewModelScope.launch { settingsStore.setFuelType(fuelType) }
    }

    fun setSortMode(sortMode: SortMode) {
        viewModelScope.launch { settingsStore.setSortMode(sortMode) }
    }

    /** Takes effect on the next refresh; the cached result was fetched at the old radius. */
    fun setRadiusKm(radiusKm: Int) {
        viewModelScope.launch { settingsStore.setRadiusKm(radiusKm) }
    }

    /** Offline lookup in the bundled table; costs no request. */
    fun setPlaceQuery(query: String) {
        placeSearch.value = placeSearch.value.copy(query = query)
        placeSearchJob?.cancel()
        if (query.isBlank()) {
            placeSearch.value = PlaceSearch(query = query)
            return
        }
        placeSearchJob = viewModelScope.launch {
            val suggestions = placeDirectory.search(query)
            placeSearch.value = placeSearch.value.copy(suggestions = suggestions)
        }
    }

    /**
     * Searches around [place], starting right away - picking one is asking for
     * it. The place takes over once that search has gone through.
     */
    fun selectPlace(place: Place) {
        startRefresh(Target.NewPlace(place))
    }

    /** Back to the user's own position, again with a fresh search. */
    fun useOwnLocation() {
        startRefresh(Target.OwnLocation)
    }

    fun toggleFavorite(stationId: String) {
        viewModelScope.launch { stationRepository.toggleFavorite(stationId) }
    }

    fun dismissMessage() {
        transientState.value = transientState.value.copy(message = null)
    }

    private fun List<Station>.sortedFor(fuelType: FuelType, sortMode: SortMode): List<Station> =
        when (sortMode) {
            // Stations without a price for the chosen fuel go last: they are
            // useless at the top of a list the user is reading for prices.
            SortMode.PRICE -> sortedWith(
                compareBy(nullsLast()) { it.prices[fuelType] },
            )

            SortMode.DISTANCE -> sortedWith(compareBy(nullsLast()) { it.distanceKm })
        }

    private fun LocationResult.toMessage(): NearbyMessage = when (this) {
        is LocationResult.Available -> error("a position is not a message")
        LocationResult.PermissionMissing -> NearbyMessage.NeedsLocationPermission
        LocationResult.LocationDisabled -> NearbyMessage.LocationDisabled
        LocationResult.Unavailable -> NearbyMessage.LocationUnavailable
    }

    private fun ApiResult<Int>.toMessage(): NearbyMessage? = when (this) {
        is ApiResult.Success -> if (value == 0) NearbyMessage.NoResults else null
        is ApiResult.RateLimited -> NearbyMessage.RateLimited(retryInSeconds)
        ApiResult.InvalidKey -> NearbyMessage.InvalidKey
        ApiResult.Offline -> NearbyMessage.Offline
        is ApiResult.ServerError -> NearbyMessage.ServerError(statusCode)
        is ApiResult.ApiError -> NearbyMessage.Failed(message)
        ApiResult.MalformedResponse -> NearbyMessage.Failed(null)
    }

    /** State that belongs to this screen rather than to the cache or the settings. */
    private data class TransientState(
        val isRefreshing: Boolean = false,
        val message: NearbyMessage? = null,
    )

    /** Where a refresh should look. */
    private sealed interface Target {
        /** Wherever the list is from now: the search place, or the user. */
        data object Current : Target
        data class NewPlace(val place: Place) : Target
        data object OwnLocation : Target
    }

    private data class PlaceSearch(
        val query: String = "",
        val suggestions: List<Place> = emptyList(),
    )

    companion object {
        /**
         * Long enough for a cold GPS fix on a bad day, short enough that a
         * silent provider does not look like a frozen app.
         */
        const val LOCATION_TIMEOUT_MILLIS = 20_000L

        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
