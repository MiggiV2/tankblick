package de.mymiggi.tankblick.data.repo

import de.mymiggi.tankblick.data.prefs.ApiKeyStore
import de.mymiggi.tankblick.data.prefs.SettingsStore
import de.mymiggi.tankblick.data.remote.ApiResult
import de.mymiggi.tankblick.location.LocationResult
import de.mymiggi.tankblick.location.LocationSource
import de.mymiggi.tankblick.ui.nearby.NearbyMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The steps behind a refresh, shared by every screen that offers one.
 *
 * The phone screens and the Android Auto screens refresh the same cache with
 * the same rules: no key means no request, a rejected key is reported so the
 * app can send the user to onboarding, and the location lookup has a timeout.
 * Keeping that here means the two front ends cannot drift apart.
 *
 * Holds no state of its own. Whether a refresh is already running is up to the
 * caller, because that belongs to a screen, not to the data.
 */
class StationRefresher(
    private val stationRepository: StationRepository,
    private val apiKeyStore: ApiKeyStore,
    private val settingsStore: SettingsStore,
) {

    /**
     * Fetches a position from [locationSource] and a fresh nearby result.
     *
     * The location source is passed per call rather than held, because the
     * favourites refresh has no use for one.
     *
     * @return what the user needs to be told, or null when there is nothing to say.
     */
    suspend fun refreshNearby(locationSource: LocationSource): NearbyMessage? {
        val apiKey = apiKeyStore.apiKey.first() ?: return NearbyMessage.MissingApiKey

        // A provider that never calls back would otherwise leave the caller
        // refreshing forever.
        val location = withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
            locationSource.currentLocation()
        } ?: LocationResult.Unavailable

        if (location !is LocationResult.Available) return location.toMessage()

        val settings = settingsStore.settings.first()
        val result = stationRepository.refreshNearby(
            apiKey = apiKey,
            latitude = location.latitude,
            longitude = location.longitude,
            radiusKm = settings.radiusKm,
        )

        if (result is ApiResult.InvalidKey) apiKeyStore.reportRejected(apiKey)

        return result.toMessage(emptyIsNoResults = true)
    }

    /** Updates prices for every favourite. @return as for [refreshNearby]. */
    suspend fun refreshFavorites(): NearbyMessage? {
        val apiKey = apiKeyStore.apiKey.first() ?: return NearbyMessage.MissingApiKey

        val result = stationRepository.refreshFavorites(apiKey)
        if (result is ApiResult.InvalidKey) apiKeyStore.reportRejected(apiKey)

        // Zero updated with an empty favourites list is not a problem worth a message.
        return result.toMessage(emptyIsNoResults = false)
    }

    private fun LocationResult.toMessage(): NearbyMessage = when (this) {
        is LocationResult.Available -> error("a position is not a message")
        LocationResult.PermissionMissing -> NearbyMessage.NeedsLocationPermission
        LocationResult.LocationDisabled -> NearbyMessage.LocationDisabled
        LocationResult.Unavailable -> NearbyMessage.LocationUnavailable
    }

    private fun ApiResult<Int>.toMessage(emptyIsNoResults: Boolean): NearbyMessage? = when (this) {
        is ApiResult.Success -> if (emptyIsNoResults && value == 0) NearbyMessage.NoResults else null
        is ApiResult.RateLimited -> NearbyMessage.RateLimited(retryInSeconds)
        ApiResult.InvalidKey -> NearbyMessage.InvalidKey
        ApiResult.Offline -> NearbyMessage.Offline
        is ApiResult.ServerError -> NearbyMessage.ServerError(statusCode)
        is ApiResult.ApiError -> NearbyMessage.Failed(message)
        ApiResult.MalformedResponse -> NearbyMessage.Failed(null)
    }

    companion object {
        /**
         * Long enough for a cold GPS fix on a bad day, short enough that a
         * silent provider does not look like a frozen app.
         */
        const val LOCATION_TIMEOUT_MILLIS = 20_000L
    }
}
