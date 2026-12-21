package com.voltroute.evplanner.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.data.prefs.UserPreferences
import com.voltroute.evplanner.core.data.prefs.UserPreferencesRepository
import com.voltroute.evplanner.core.data.repo.ChargerRepository
import com.voltroute.evplanner.core.data.repo.CorridorPreset
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.engine.RangeDeratingEngine
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedTrip
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class AppDestination(val label: String) {
    PLAN("Plan"),
    STOPS("Stops"),
    GARAGE("Garage"),
    RATES("Rates"),
    SYNC("Sync")
}

data class EvTripUiState(
    val vehicles: List<EvVehicle> = SeedCatalog.defaultVehicles,
    val selectedVehicle: EvVehicle = SeedCatalog.defaultVehicles.first(),
    val networkRules: List<NetworkPricingRule> = SeedCatalog.defaultNetworkRules,
    val originQuery: String = "Chicago, IL",
    val destinationQuery: String = "Minneapolis, MN",
    val conditions: TripConditions = TripConditions(),
    val nlrApiKey: String = "",
    val googleRoutesApiKey: String = "",
    val preferPlanPricing: Boolean = true,
    val paneSplitFraction: Float = 0.44f,
    val plannedTrip: PlannedTrip? = null,
    val allCandidateStations: List<ChargingStation> = emptyList(),
    val selectedStopIndex: Int? = null,
    val isSyncedToCar: Boolean = false,
    val isPlanning: Boolean = false,
    val isOnline: Boolean = true,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

/**
 * Pure JVM-testable ViewModel coordinating vehicle selection, live routing/weather,
 * range derating, DCFC stop scheduling, pre-charge hold pricing, and Room/Android Auto sync.
 */
class EvTripViewModel(
    private val vehicleRepository: VehicleRepository,
    private val networkRuleRepository: NetworkRuleRepository,
    private val tripRepository: TripRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val routingRepository: RoutingRepository,
    private val chargerRepository: ChargerRepository,
    private val stopSchedulerEngine: StopSchedulerEngine = StopSchedulerEngine(),
    val chargeCurveEngine: ChargeCurveEngine = ChargeCurveEngine(),
    val rangeDeratingEngine: RangeDeratingEngine = RangeDeratingEngine()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EvTripUiState())
    val uiState: StateFlow<EvTripUiState> = _uiState.asStateFlow()

    private val snapshotJson = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private var cachedRoute: RouteSummary? = null
    private var cachedStations: List<ChargingStation> = emptyList()
    private var planJob: Job? = null

    init {
        viewModelScope.launch {
            vehicleRepository.ensureSeeded()
            networkRuleRepository.ensureSeeded()

            val initialPrefs = preferencesRepository.preferences.first()
            applyPreferencesSnapshot(initialPrefs)

            launch {
                vehicleRepository.vehicles.collect { vehicles ->
                    _uiState.update { state ->
                        val active = vehicles.firstOrNull { it.id == state.selectedVehicle.id }
                            ?: vehicles.firstOrNull { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
                            ?: vehicles.firstOrNull()
                            ?: SeedCatalog.defaultVehicles.first()
                        state.copy(vehicles = vehicles, selectedVehicle = active)
                    }
                    recomputeFromCacheIfReady()
                }
            }

            launch {
                networkRuleRepository.rules.collect { rules ->
                    _uiState.update { it.copy(networkRules = rules) }
                    recomputeFromCacheIfReady()
                }
            }

            launch {
                tripRepository.activeTrip.collect { savedTrip ->
                    if (savedTrip != null) {
                        _uiState.update { state ->
                            state.copy(
                                isSyncedToCar = savedTrip.isSyncedToCar,
                                plannedTrip = state.plannedTrip ?: savedTrip
                            )
                        }
                    }
                }
            }

            recalculateTrip(fetchNetwork = true)
        }
    }

    private fun applyPreferencesSnapshot(prefs: UserPreferences) {
        _uiState.update { state ->
            val vehicle = state.vehicles.firstOrNull { it.id == prefs.selectedVehicleId }
                ?: state.selectedVehicle
            state.copy(
                selectedVehicle = vehicle,
                originQuery = prefs.originQuery,
                destinationQuery = prefs.destinationQuery,
                conditions = prefs.conditions,
                nlrApiKey = prefs.nlrApiKey,
                googleRoutesApiKey = prefs.googleRoutesApiKey,
                preferPlanPricing = prefs.preferPlanPricing,
                paneSplitFraction = prefs.paneSplitFraction
            )
        }
    }

    fun setOnlineStatus(online: Boolean) {
        _uiState.update { it.copy(isOnline = online) }
    }

    fun selectVehicle(vehicleId: String) {
        val found = _uiState.value.vehicles.firstOrNull { it.id == vehicleId } ?: return
        _uiState.update { it.copy(selectedVehicle = found, selectedStopIndex = null) }
        viewModelScope.launch {
            preferencesRepository.updateSelectedVehicle(vehicleId)
        }
        recomputeFromCacheIfReady()
    }

    fun saveCustomVehicle(vehicle: EvVehicle) {
        viewModelScope.launch {
            vehicleRepository.saveVehicle(vehicle)
            preferencesRepository.updateSelectedVehicle(vehicle.id)
            _uiState.update {
                it.copy(
                    selectedVehicle = vehicle,
                    statusMessage = "Saved ${vehicle.displayName}"
                )
            }
            recomputeFromCacheIfReady()
        }
    }

    fun deleteCustomVehicle(vehicleId: String) {
        viewModelScope.launch {
            vehicleRepository.deleteCustomVehicle(vehicleId)
            _uiState.update { it.copy(statusMessage = "Removed custom EV") }
        }
    }

    fun updateOrigin(origin: String) {
        _uiState.update { it.copy(originQuery = origin) }
    }

    fun updateDestination(destination: String) {
        _uiState.update { it.copy(destinationQuery = destination) }
    }

    fun swapEndpoints() {
        val cur = _uiState.value
        _uiState.update {
            it.copy(originQuery = cur.destinationQuery, destinationQuery = cur.originQuery)
        }
        recalculateTrip(fetchNetwork = true)
    }

    fun applyCorridorPreset(preset: CorridorPreset) {
        _uiState.update {
            it.copy(
                originQuery = preset.origin,
                destinationQuery = preset.destination,
                selectedStopIndex = null
            )
        }
        recalculateTrip(fetchNetwork = true)
    }

    fun updateConditions(transform: (TripConditions) -> TripConditions) {
        val updated = transform(_uiState.value.conditions)
        _uiState.update { it.copy(conditions = updated) }
        viewModelScope.launch {
            preferencesRepository.updateConditions(updated)
        }
        recomputeFromCacheIfReady()
    }

    fun toggleNacsAdapter() {
        updateConditions { it.copy(hasNacsAdapter = !it.hasNacsAdapter) }
    }

    fun setPreferPlanPricing(preferPlan: Boolean) {
        _uiState.update { it.copy(preferPlanPricing = preferPlan) }
        viewModelScope.launch {
            preferencesRepository.updatePreferPlanPricing(preferPlan)
        }
    }

    fun updatePaneSplitFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0.30f, 0.65f)
        _uiState.update { it.copy(paneSplitFraction = clamped) }
        viewModelScope.launch {
            preferencesRepository.updatePaneSplitFraction(clamped)
        }
    }

    fun selectStop(stopIndex: Int?) {
        _uiState.update { it.copy(selectedStopIndex = stopIndex) }
    }

    fun saveNetworkRule(rule: NetworkPricingRule) {
        viewModelScope.launch {
            networkRuleRepository.saveRule(rule)
            _uiState.update { it.copy(statusMessage = "Updated ${rule.networkName} rules") }
        }
    }

    fun resetNetworkRules() {
        viewModelScope.launch {
            networkRuleRepository.resetDefaults()
            _uiState.update { it.copy(statusMessage = "Restored default network rules") }
        }
    }

    fun saveApiKeys(nlrKey: String, googleKey: String) {
        _uiState.update {
            it.copy(
                nlrApiKey = nlrKey.trim(),
                googleRoutesApiKey = googleKey.trim(),
                statusMessage = "API keys updated"
            )
        }
        viewModelScope.launch {
            preferencesRepository.updateApiKeys(nlrKey, googleKey)
            recalculateTrip(fetchNetwork = true)
        }
    }

    fun toggleSyncToCar() {
        val current = _uiState.value
        val nextSynced = !current.isSyncedToCar
        val trip = current.plannedTrip
        _uiState.update {
            it.copy(
                isSyncedToCar = nextSynced,
                plannedTrip = trip?.copy(isSyncedToCar = nextSynced),
                statusMessage = if (nextSynced) {
                    "Synced active trip to Android Auto"
                } else {
                    "Paused Android Auto trip sync"
                }
            )
        }
        viewModelScope.launch {
            if (trip != null) {
                tripRepository.saveActiveTrip(
                    trip.copy(isSyncedToCar = nextSynced, updatedAtEpochMs = System.currentTimeMillis())
                )
            } else {
                tripRepository.setSyncToCar(nextSynced)
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun recalculateTrip(fetchNetwork: Boolean = true) {
        planJob?.cancel()
        planJob = viewModelScope.launch {
            val state = _uiState.value
            val origin = state.originQuery.trim().ifBlank { "Chicago, IL" }
            val destination = state.destinationQuery.trim().ifBlank { "Minneapolis, MN" }
            _uiState.update { it.copy(isPlanning = true, errorMessage = null) }

            try {
                preferencesRepository.updateRouteEndpoints(origin, destination)

                val route = if (fetchNetwork || cachedRoute == null) {
                    routingRepository.computeRoute(
                        originQuery = origin,
                        destinationQuery = destination,
                        fetchLiveWeather = state.conditions.useLiveWeather,
                        googleRoutesApiKey = state.googleRoutesApiKey
                    ).also { cachedRoute = it }
                } else {
                    cachedRoute!!
                }

                // Merge live weather from waypoints if enabled
                val effectiveConditions = mergeLiveWeather(state.conditions, route)

                val stations = if (fetchNetwork || cachedStations.isEmpty()) {
                    chargerRepository.findChargersAlongRoute(
                        route = route,
                        nlrApiKey = state.nlrApiKey
                    ).also { cachedStations = it }
                } else {
                    cachedStations
                }

                val planned = stopSchedulerEngine.planTrip(
                    vehicle = state.selectedVehicle,
                    conditions = effectiveConditions,
                    route = route,
                    candidateStations = stations,
                    networkRules = state.networkRules
                ).copy(isSyncedToCar = state.isSyncedToCar)

                tripRepository.saveActiveTrip(planned)

                _uiState.update { cur ->
                    cur.copy(
                        conditions = effectiveConditions,
                        plannedTrip = planned,
                        allCandidateStations = stations,
                        selectedStopIndex = cur.selectedStopIndex?.takeIf { idx ->
                            planned.stops.any { it.stopIndex == idx }
                        } ?: planned.stops.firstOrNull()?.stopIndex,
                        isPlanning = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPlanning = false,
                        errorMessage = "Route calculation issue: ${e.message ?: "Check inputs"}"
                    )
                }
            }
        }
    }

    private fun recomputeFromCacheIfReady() {
        val route = cachedRoute ?: return
        val state = _uiState.value
        val effectiveConditions = state.conditions.copy(elevationGainFeet = route.elevationGainFeet)
        val planned = stopSchedulerEngine.planTrip(
            vehicle = state.selectedVehicle,
            conditions = effectiveConditions,
            route = route,
            candidateStations = cachedStations,
            networkRules = state.networkRules
        ).copy(isSyncedToCar = state.isSyncedToCar)

        _uiState.update { cur ->
            cur.copy(
                plannedTrip = planned,
                selectedStopIndex = cur.selectedStopIndex?.takeIf { idx ->
                    planned.stops.any { it.stopIndex == idx }
                } ?: planned.stops.firstOrNull()?.stopIndex
            )
        }

        viewModelScope.launch {
            tripRepository.saveActiveTrip(planned)
        }
    }

    private fun mergeLiveWeather(
        conditions: TripConditions,
        route: RouteSummary
    ): TripConditions {
        val waypoints = route.waypointWeather
        if (!conditions.useLiveWeather || waypoints.isEmpty()) {
            return conditions.copy(elevationGainFeet = route.elevationGainFeet)
        }
        val avgTemp = waypoints.map { it.tempF }.average()
        val maxPrecip = waypoints.maxOf { it.precipitationMmHr }
        val bearing = GeoMath.bearingDegrees(route.origin, route.destination)
        val avgHeadwind = waypoints.map { wp ->
            GeoMath.headwindComponentMph(wp.windSpeedMph, wp.windDirectionDeg, bearing)
        }.average()

        return conditions.copy(
            ambientTempF = avgTemp,
            headwindMph = avgHeadwind,
            precipitationMmHr = maxPrecip,
            elevationGainFeet = route.elevationGainFeet
        )
    }

    fun exportTripSnapshotJson(): String? {
        val trip = _uiState.value.plannedTrip ?: return null
        return snapshotJson.encodeToString(trip)
    }

    fun importTripSnapshotJson(rawJson: String): Boolean {
        return runCatching {
            val trip = snapshotJson.decodeFromString<PlannedTrip>(rawJson)
            cachedRoute = trip.route
            _uiState.update { state ->
                state.copy(
                    selectedVehicle = trip.vehicle,
                    originQuery = trip.route.originName,
                    destinationQuery = trip.route.destinationName,
                    conditions = trip.conditions,
                    plannedTrip = trip,
                    isSyncedToCar = trip.isSyncedToCar,
                    selectedStopIndex = trip.stops.firstOrNull()?.stopIndex,
                    statusMessage = "Imported trip: ${trip.route.originName} -> ${trip.route.destinationName}"
                )
            }
            viewModelScope.launch {
                tripRepository.saveActiveTrip(trip)
            }
            true
        }.getOrElse {
            _uiState.update { it.copy(errorMessage = "Invalid trip JSON snapshot") }
            false
        }
    }

    class Factory(
        private val vehicleRepository: VehicleRepository,
        private val networkRuleRepository: NetworkRuleRepository,
        private val tripRepository: TripRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val routingRepository: RoutingRepository,
        private val chargerRepository: ChargerRepository,
        private val stopSchedulerEngine: StopSchedulerEngine,
        private val chargeCurveEngine: ChargeCurveEngine,
        private val rangeDeratingEngine: RangeDeratingEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EvTripViewModel(
                vehicleRepository = vehicleRepository,
                networkRuleRepository = networkRuleRepository,
                tripRepository = tripRepository,
                preferencesRepository = preferencesRepository,
                routingRepository = routingRepository,
                chargerRepository = chargerRepository,
                stopSchedulerEngine = stopSchedulerEngine,
                chargeCurveEngine = chargeCurveEngine,
                rangeDeratingEngine = rangeDeratingEngine
            ) as T
        }
    }
}
