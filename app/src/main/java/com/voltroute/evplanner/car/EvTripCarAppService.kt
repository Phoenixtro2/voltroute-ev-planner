package com.voltroute.evplanner.car

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import com.voltroute.evplanner.VoltRouteApplication
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Android Auto CarAppService declared with category androidx.car.app.category.POI
 * so Google Maps navigation handoff works cleanly alongside EV trip stop templates.
 */
class EvTripCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(): Session {
        val app = application as? VoltRouteApplication
        val tripFlow: StateFlow<PlannedTrip?> = app?.container?.activeTripState
            ?: MutableStateFlow(null)
        return EvTripCarSession(tripFlow)
    }
}

class EvTripCarSession(
    private val activeTripFlow: StateFlow<PlannedTrip?>
) : Session() {

    override fun onCreateScreen(intent: Intent): Screen {
        val energyProvider = CarHardwareEnergyProvider(carContext)
        return TripStopsScreen(
            carContext = carContext,
            activeTripFlow = activeTripFlow,
            energyProvider = energyProvider
        )
    }
}
