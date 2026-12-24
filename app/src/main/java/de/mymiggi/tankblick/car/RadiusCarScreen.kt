package de.mymiggi.tankblick.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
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
import kotlinx.coroutines.launch

/**
 * Picks the search radius from a few steps, see [CAR_RADIUS_STEPS_KM].
 *
 * It is the phone's radius setting, one for both. A smaller radius narrows the
 * cached list at once; a larger one can only show more after the next
 * "Refresh", which the driver is told. Choosing costs no request.
 */
class RadiusCarScreen(carContext: CarContext) : Screen(carContext) {

    private val container =
        (carContext.applicationContext as TankblickApplication).container

    private var radiusKm: Int? = null

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settingsStore.settings.collect { settings ->
                    radiusKm = settings.radiusKm
                    invalidate()
                }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.car_title_radius))
            .setHeaderAction(Action.BACK)
        val current = radiusKm ?: return builder.setLoading(true).build()

        val list = ItemList.Builder()
        CAR_RADIUS_STEPS_KM.forEach { step ->
            list.addItem(
                Row.Builder().setTitle(carContext.getString(R.string.car_radius_value, step)).build(),
            )
        }
        // A selectable list: the host draws the choices as radio buttons.
        list.setSelectedIndex(carRadiusStepIndex(current))
        list.setOnSelectedListener { index -> choose(CAR_RADIUS_STEPS_KM[index], previous = current) }

        return builder.setSingleList(list.build()).build()
    }

    private fun choose(step: Int, previous: Int) {
        lifecycleScope.launch {
            container.settingsStore.setRadiusKm(step)
            if (step > previous) {
                CarToast.makeText(
                    carContext,
                    R.string.car_message_radius_larger,
                    CarToast.LENGTH_LONG,
                ).show()
            }
            screenManager.pop()
        }
    }
}
