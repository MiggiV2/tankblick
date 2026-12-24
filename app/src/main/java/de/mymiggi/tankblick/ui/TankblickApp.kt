package de.mymiggi.tankblick.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.TankblickApplication
import de.mymiggi.tankblick.navapp.NavAppLauncher
import de.mymiggi.tankblick.navapp.navigationFeedbackRes
import de.mymiggi.tankblick.ui.detail.DetailScreen
import de.mymiggi.tankblick.ui.detail.DetailViewModel
import de.mymiggi.tankblick.ui.favorites.FavoritesScreen
import de.mymiggi.tankblick.ui.favorites.FavoritesViewModel
import de.mymiggi.tankblick.ui.nearby.NearbyScreen
import de.mymiggi.tankblick.ui.nearby.NearbyViewModel
import de.mymiggi.tankblick.ui.onboarding.OnboardingScreen
import de.mymiggi.tankblick.ui.settings.SettingsScreen
import de.mymiggi.tankblick.ui.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
object NearbyRoute

@Serializable
object FavoritesRoute

@Serializable
object SettingsRoute

@Serializable
data class DetailRoute(val stationId: String)

/**
 * Root of the Compose tree. Decides between onboarding and the app proper.
 */
@Composable
fun TankblickApp(
    modifier: Modifier = Modifier,
    viewModel: RootViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Surface, not a bare Box: it is what sets LocalContentColor from the
    // scheme. Without it text falls back to black while the platform theme
    // paints the window dark, which made onboarding nearly unreadable in dark
    // mode. The Ready branch was fine only because Scaffold brings its own.
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        when (uiState) {
            // Nothing on purpose: the key store answers within a frame or two,
            // and a spinner would only flicker.
            RootUiState.Loading -> Box(Modifier.fillMaxSize())
            RootUiState.NeedsApiKey -> OnboardingScreen()
            RootUiState.Ready -> MainScaffold()
        }
    }
}

@Composable
private fun MainScaffold(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isDetail = currentDestination?.hasRoute<DetailRoute>() == true

    // Held here rather than inside the tabs because the top bar shows how old
    // each list is and reloads it, and the bar outlives the tab switch.
    val nearbyViewModel: NearbyViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val favoritesViewModel: FavoritesViewModel = viewModel(factory = AppViewModelProvider.Factory)
    val nearbyUiState by nearbyViewModel.uiState.collectAsStateWithLifecycle()
    val favoritesUiState by favoritesViewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TankblickTopBar(
                refresh = when {
                    currentDestination?.hasRoute<NearbyRoute>() == true -> RefreshAction(
                        lastUpdatedAt = nearbyUiState.lastUpdatedAt,
                        isRefreshing = nearbyUiState.isRefreshing,
                        onRefresh = nearbyViewModel::refresh,
                    )

                    currentDestination?.hasRoute<FavoritesRoute>() == true -> RefreshAction(
                        lastUpdatedAt = favoritesUiState.lastUpdatedAt,
                        isRefreshing = favoritesUiState.isRefreshing,
                        onRefresh = favoritesViewModel::refresh,
                    )

                    // Settings has no prices, and the detail screen carries the
                    // age of its one station in its own footer.
                    else -> null
                },
                onNavigateUp = if (isDetail) ({ navController.navigateUp() }) else null,
            )
        },
        bottomBar = {
            // Hidden on the detail screen: it is a place you came from
            // somewhere, not a tab.
            if (!isDetail) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentDestination?.hasRoute<NearbyRoute>() == true,
                        onClick = { navController.switchTab(NearbyRoute) },
                        icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_nearby)) },
                    )
                    NavigationBarItem(
                        selected = currentDestination?.hasRoute<FavoritesRoute>() == true,
                        onClick = { navController.switchTab(FavoritesRoute) },
                        icon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_favorites)) },
                    )
                    NavigationBarItem(
                        selected = currentDestination?.hasRoute<SettingsRoute>() == true,
                        onClick = { navController.switchTab(SettingsRoute) },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_settings)) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = NearbyRoute,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable<NearbyRoute> {
                NearbyScreen(
                    uiState = nearbyUiState,
                    onRefresh = nearbyViewModel::refresh,
                    onFuelTypeChange = nearbyViewModel::setFuelType,
                    onSortModeChange = nearbyViewModel::setSortMode,
                    onToggleFavorite = nearbyViewModel::toggleFavorite,
                    onStationClick = { navController.navigate(DetailRoute(it)) },
                    onDismissMessage = nearbyViewModel::dismissMessage,
                    onPlaceQueryChange = nearbyViewModel::setPlaceQuery,
                    onPlaceSelect = nearbyViewModel::selectPlace,
                    onUseOwnLocation = nearbyViewModel::useOwnLocation,
                )
            }
            composable<FavoritesRoute> {
                FavoritesScreen(
                    uiState = favoritesUiState,
                    onRefresh = favoritesViewModel::refresh,
                    onToggleFavorite = favoritesViewModel::toggleFavorite,
                    onStationClick = { navController.navigate(DetailRoute(it)) },
                    onDismissMessage = favoritesViewModel::dismissMessage,
                )
            }
            composable<SettingsRoute> {
                SettingsTab()
            }
            composable<DetailRoute> { entry ->
                StationDetailPane(stationId = entry.toRoute<DetailRoute>().stationId)
            }
        }
    }
}

/** Tab behaviour: never stack tabs, and keep each tab's scroll position. */
private fun NavHostController.switchTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun SettingsTab(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Apps get installed and removed while the app sits in the background.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshNavApps()
        onPauseOrDispose {}
    }

    SettingsScreen(
        uiState = uiState,
        onDarkModeChange = viewModel::setDarkMode,
        onColorSchemeChange = viewModel::setColorScheme,
        onRadiusChange = viewModel::setRadiusKm,
        onNavAppChange = viewModel::setNavApp,
        onReplaceApiKey = viewModel::replaceApiKey,
        onForgetApiKey = viewModel::forgetApiKey,
    )
}

@Composable
private fun StationDetailPane(stationId: String) {
    val context = LocalContext.current
    val application = context.applicationContext as TankblickApplication
    val viewModel: DetailViewModel = viewModel(
        key = stationId,
        factory = AppViewModelProvider.detailFactory(stationId),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by application.container.settingsStore.settings
        .collectAsStateWithLifecycle(initialValue = null)

    DetailScreen(
        uiState = uiState,
        onToggleFavorite = viewModel::toggleFavorite,
        onLabelChange = viewModel::setLabel,
        onNavigate = {
            uiState.station?.let { station ->
                val started = NavAppLauncher(context).launch(
                    latitude = station.latitude,
                    longitude = station.longitude,
                    name = station.displayName,
                    preferredPackage = settings?.navAppPackage,
                )
                navigationFeedbackRes(started)?.let { message ->
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
        },
        onRetry = viewModel::loadDetails,
        onDismissMessage = viewModel::dismissMessage,
    )
}
