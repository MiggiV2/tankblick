package de.mymiggi.tankblick.ui.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mymiggi.tankblick.data.prefs.ApiKeyStore
import de.mymiggi.tankblick.data.prefs.Settings
import de.mymiggi.tankblick.data.prefs.SettingsStore
import de.mymiggi.tankblick.data.repo.StationRefresher
import de.mymiggi.tankblick.data.repo.StationRepository
import de.mymiggi.tankblick.domain.FuelType
import de.mymiggi.tankblick.domain.SortMode
import de.mymiggi.tankblick.domain.Station
import de.mymiggi.tankblick.domain.sortedFor
import de.mymiggi.tankblick.location.LocationSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
)

class NearbyViewModel(
    private val stationRepository: StationRepository,
    apiKeyStore: ApiKeyStore,
    private val settingsStore: SettingsStore,
    private val locationSource: LocationSource,
) : ViewModel() {

    private val refresher = StationRefresher(
        stationRepository = stationRepository,
        apiKeyStore = apiKeyStore,
        settingsStore = settingsStore,
    )

    private val transientState = MutableStateFlow(TransientState())

    val uiState: StateFlow<NearbyUiState> = combine(
        stationRepository.observeNearby(),
        settingsStore.settings,
        transientState,
    ) { stations, settings, transient ->
        NearbyUiState(
            stations = stations.sortedFor(settings.fuelType, settings.sortMode),
            fuelType = settings.fuelType,
            radiusKm = settings.radiusKm,
            sortMode = settings.sortMode,
            isRefreshing = transient.isRefreshing,
            message = transient.message,
            lastUpdatedAt = stations.minOfOrNull { it.fetchedAt },
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = NearbyUiState(),
    )

    /**
     * Fetches a position and a fresh result set.
     *
     * The only place in the nearby screen that touches the network. Changing
     * the fuel type or the sort order deliberately does not: one response
     * carries all three prices, and spending a request on a re-sort would burn
     * a minute of the user's rate-limit budget for nothing.
     */
    fun refresh() {
        // refresh() ignores further taps while one is running, so the refresher's
        // location timeout is what keeps the button from staying dead.
        if (transientState.value.isRefreshing) return

        viewModelScope.launch {
            transientState.value = TransientState(isRefreshing = true)
            transientState.value = TransientState(message = refresher.refreshNearby(locationSource))
        }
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

    fun toggleFavorite(stationId: String) {
        viewModelScope.launch { stationRepository.toggleFavorite(stationId) }
    }

    fun dismissMessage() {
        transientState.value = transientState.value.copy(message = null)
    }

    /** State that belongs to this screen rather than to the cache or the settings. */
    private data class TransientState(
        val isRefreshing: Boolean = false,
        val message: NearbyMessage? = null,
    )

    companion object {
        const val LOCATION_TIMEOUT_MILLIS = StationRefresher.LOCATION_TIMEOUT_MILLIS

        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
