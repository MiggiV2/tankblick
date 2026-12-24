package de.mymiggi.tankblick.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import de.mymiggi.tankblick.R
import de.mymiggi.tankblick.TankblickApplication
import de.mymiggi.tankblick.domain.SortMode
import kotlinx.coroutines.launch

/**
 * What does not fit next to the map: the map template allows two actions,
 * and "Refresh" takes one of them.
 *
 * The sort order and the radius are the same settings the phone uses, so
 * changing them here re-sorts or narrows the cached list on both. That costs
 * no request.
 */
class OptionsCarScreen(carContext: CarContext) : Screen(carContext) {

    private val container =
        (carContext.applicationContext as TankblickApplication).container

    private var sortMode: SortMode? = null
    private var radiusKm: Int = 0

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settingsStore.settings.collect { settings ->
                    sortMode = settings.sortMode
                    radiusKm = settings.radiusKm
                    invalidate()
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_title_options))
            .setHeaderAction(Action.BACK)
        val current = sortMode ?: return builder.setLoading(true).build()

        val list = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_action_favorites))
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(StationListCarScreen(carContext, CarListMode.FAVORITES))
                    }
                    .build(),
            )
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_option_sort))
                    .addText(carContext.getString(current.labelRes()))
                    .setOnClickListener { toggle(current) }
                    .build(),
            )
            .addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.car_option_radius))
                    .addText(carContext.getString(R.string.car_radius_value, radiusKm))
                    .setBrowsable(true)
                    .setOnClickListener { screenManager.push(RadiusCarScreen(carContext)) }
                    .build(),
            )
            .build()

        return builder.setSingleList(list).build()
    }

    private fun toggle(current: SortMode) {
        val next = when (current) {
            SortMode.PRICE -> SortMode.DISTANCE
            SortMode.DISTANCE -> SortMode.PRICE
        }
        // The settings flow calls invalidate() once the new value is stored.
        lifecycleScope.launch { container.settingsStore.setSortMode(next) }
    }

    private fun SortMode.labelRes(): Int = when (this) {
        SortMode.PRICE -> R.string.car_sort_price
        SortMode.DISTANCE -> R.string.car_sort_distance
    }
}
