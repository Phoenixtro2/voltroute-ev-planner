package com.voltroute.evplanner.di

import android.content.Context
import com.voltroute.evplanner.core.data.db.VoltRouteDatabase
import com.voltroute.evplanner.core.data.network.EvNetworkClient
import com.voltroute.evplanner.core.data.prefs.DataStoreUserPreferencesRepository
import com.voltroute.evplanner.core.data.prefs.UserPreferencesRepository
import com.voltroute.evplanner.core.data.repo.ChargerRepository
import com.voltroute.evplanner.core.data.repo.GeocodingRepository
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.NlrChargerRepository
import com.voltroute.evplanner.core.data.repo.OsrmRoutingRepository
import com.voltroute.evplanner.core.data.repo.PhotonGeocodingRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.data.sync.OfflineFirstTripSyncRepository
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import com.voltroute.evplanner.core.data.sync.TripSyncRepository
import com.voltroute.evplanner.core.data.update.GitHubUpdateCheckerRepository
import com.voltroute.evplanner.core.data.update.UpdateCheckerRepository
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
    val verifiedLocationDao = database.verifiedLocationDao()

    val geocodingRepository: GeocodingRepository = PhotonGeocodingRepository(httpClient)
    val routingRepository: RoutingRepository = OsrmRoutingRepository(httpClient)
    val chargerRepository: ChargerRepository = NlrChargerRepository(httpClient)
    val updateCheckerRepository: UpdateCheckerRepository = GitHubUpdateCheckerRepository(httpClient)

    val tripSyncRepository: TripSyncRepository = OfflineFirstTripSyncRepository(
        context = appContext,
        savedTripDao = database.savedTripDao(),
        activeTripDao = database.activeTripDao(),
        appScope = applicationScope
    )

    /**
     * Live StateFlow mirrors observed simultaneously by Android Auto screens and Phone/Googlebook UI.
     */
    val activeTripState: StateFlow<PlannedTrip?> = tripRepository.activeTrip
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val savedTripsState: StateFlow<List<SavedTripItem>> = tripSyncRepository.visibleTrips
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    init {
        applicationScope.launch {
            vehicleRepository.ensureSeeded()
            networkRuleRepository.ensureSeeded()
        }
    }
}
