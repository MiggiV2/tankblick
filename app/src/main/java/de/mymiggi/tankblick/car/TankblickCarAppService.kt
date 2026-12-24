package de.mymiggi.tankblick.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/**
 * Entry point for Android Auto.
 *
 * The car screens are a second front end on the same [de.mymiggi.tankblick.di.AppContainer]
 * as the phone: same cache, same settings, same rate limit. Nothing here talks
 * to the network on its own; every request still follows a tap.
 */
class TankblickCarAppService : CarAppService() {

    /**
     * Debug builds accept any host, so the Desktop Head Unit works out of the
     * box. Release builds only talk to the hosts on the library's allowlist,
     * which covers Android Auto and Android Automotive.
     */
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = TankblickSession()
}

private class TankblickSession : Session() {

    override fun onCreateScreen(intent: Intent): Screen =
        StationListCarScreen(carContext, StationListCarScreen.Mode.NEARBY)
}
