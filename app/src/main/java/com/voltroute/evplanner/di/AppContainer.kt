package com.voltroute.evplanner.di

import android.content.Context
import com.voltroute.evplanner.core.data.db.VoltRouteDatabase
import com.voltroute.evplanner.core.data.network.EvNetworkClient
import com.voltroute.evplanner.core.data.prefs.DataStoreUserPreferencesRepository
import com.voltroute.evplanner.core.data.prefs.UserPreferencesRepository
import com.voltroute.evplanner.core.data.repo.ChargerRepository
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.NlrChargerRepository
import com.voltroute.evplanner.core.data.repo.OsrmRoutingRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.engine.PreChargeCostEngine
import com.voltroute.evplanner.core.engine.RangeDeratingEngine
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Shared application dependency container consumed by both the Compose Phone/Googlebook UI
 * and the Android Auto CarAppService so both surfaces share one live Room + StateFlow data layer.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: VoltRouteDatabase = VoltRouteDatabase.build(appContext)
    val httpClient = EvNetworkClient.create()

    val chargeCurveEngine = ChargeCurveEngine()
    val rangeDeratingEngine = RangeDeratingEngine()
    val preChargeCostEngine = PreChargeCostEngine()
    val stopSchedulerEngine = StopSchedulerEngine(
        chargeCurveEngine = chargeCurveEngine,
        rangeDeratingEngine = rangeDeratingEngine,
        preChargeCostEngine = preChargeCostEngine
    )

    val preferencesRepository: UserPreferencesRepository = DataStoreUserPreferencesRepository(appContext)
    val vehicleRepository = VehicleRepository(database.vehicleDao())
    val networkRuleRepository = NetworkRuleRepository(database.networkRuleDao())
    val tripRepository = TripRepository(database.activeTripDao())

    val routingRepository: RoutingRepository = OsrmRoutingRepository(httpClient)
    val chargerRepository: ChargerRepository = NlrChargerRepository(httpClient)

    /**
     * Live StateFlow mirror of the persisted active trip, observed by Android Auto screens
     * and Phone/Desktop views alike.
     */
    val activeTripState: StateFlow<PlannedTrip?> = tripRepository.activeTrip
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    init {
        applicationScope.launch {
            vehicleRepository.ensureSeeded()
            networkRuleRepository.ensureSeeded()
        }
    }
}
