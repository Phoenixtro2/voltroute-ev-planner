package com.voltroute.evplanner.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.voltroute.evplanner.BuildConfig
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.db.VerifiedLocationDao
import com.voltroute.evplanner.core.data.db.VerifiedLocationEntity
import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.data.prefs.UserPreferences
import com.voltroute.evplanner.core.data.prefs.UserPreferencesRepository
import com.voltroute.evplanner.core.data.repo.ChargerRepository
import com.voltroute.evplanner.core.data.repo.CorridorPreset
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.data.repo.GeocodingRepository
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import com.voltroute.evplanner.core.data.sync.SyncAccountState
import com.voltroute.evplanner.core.data.sync.TripSyncRepository
import com.voltroute.evplanner.core.data.update.GitHubUpdateCheckerRepository
import com.voltroute.evplanner.core.data.update.ReleaseUpdateInfo
import com.voltroute.evplanner.core.data.update.UpdateCheckerRepository
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.engine.RangeDeratingEngine
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedTrip
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.core.model.VerifiedLocation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

enum class AppDestination(val label: String) {
    PLAN("Plan"),
    TRIPS("Trips"),
    STOPS("Stops"),
    GARAGE("Garage"),
    SYNC("Sync")
}

enum class AddressSearchTarget(val label: String) {
    ORIGIN("Origin"),
    DESTINATION("Destination")
}

data class AddressVerificationSession(
    val target: AddressSearchTarget,
    val rawQuery: String,
    val candidates: List<AddressCandidate>,
    val initialSelected: AddressCandidate?
)

data class EvTripUiState(
    val vehicles: List<EvVehicle> = SeedCatalog.defaultVehicles,
    val selectedVehicle: EvVehicle = SeedCatalog.defaultVehicles.first(),
    val networkRules: List<NetworkPricingRule> = SeedCatalog.defaultNetworkRules,
    val originQuery: String = "Chicago, IL",
    val destinationQuery: String = "Minneapolis, MN",
    val verifiedOrigin: VerifiedLocation? = null,
    val verifiedDestination: VerifiedLocation? = null,
    val originSuggestions: List<AddressCandidate> = emptyList(),
    val destinationSuggestions: List<AddressCandidate> = emptyList(),
    val isSearchingOrigin: Boolean = false,
    val isSearchingDestination: Boolean = false,
    val verificationSession: AddressVerificationSession? = null,
    val conditions: TripConditions = TripConditions(),
    val nlrApiKey: String = "",
    val googleRoutesApiKey: String = "",
    val googlePlacesApiKey: String = "",
    val githubRepoSlug: String = BuildConfig.DEFAULT_GITHUB_REPO,
    val githubToken: String = "",
    val lastKnownBiasLocation: LatLngPoint? = null,
    val preferPlanPricing: Boolean = true,
    val paneSplitFraction: Float = 0.44f,
    val plannedTrip: PlannedTrip? = null,
    val allCandidateStations: List<ChargingStation> = emptyList(),
    val selectedStopIndex: Int? = null,
    val isSyncedToCar: Boolean = false,
    val isPlanning: Boolean = false,
    val isOnline: Boolean = true,
    val savedTrips: List<SavedTripItem> = emptyList(),
    val syncAccountState: SyncAccountState = SyncAccountState(),
    val availableUpdate: ReleaseUpdateInfo? = null,
    val dismissedUpdateTag: String = "",
    val isCheckingUpdates: Boolean = false,
    val lastUpdateCheckEpochMs: Long = 0L,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val showUpdateBanner: Boolean
        get() = availableUpdate != null &&
            availableUpdate.isUpdateAvailable &&
            availableUpdate.releaseTag != dismissedUpdateTag
}

/**
 * Pure JVM-testable ViewModel coordinating strict Address Verification (Photon / Places New),
 * live routing/weather, range derating, DCFC stop scheduling, pre-charge holds, offline-first
 * Trip History & Firestore sync, Android Auto state sync, and GitHub update checking.
 */
class EvTripViewModel(
    private val vehicleRepository: VehicleRepository,
    private val networkRuleRepository: NetworkRuleRepository,
    private val tripRepository: TripRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val routingRepository: RoutingRepository,
    private val chargerRepository: ChargerRepository,
    private val geocodingRepository: GeocodingRepository,
    private val verifiedLocationDao: VerifiedLocationDao? = null,
    private val tripSyncRepository: TripSyncRepository? = null,
    private val updateCheckerRepository: UpdateCheckerRepository? = null,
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
    private var originSearchJob: Job? = null
    private var destinationSearchJob: Job? = null
    private var originSessionToken: String = UUID.randomUUID().toString()
    private var destinationSessionToken: String = UUID.randomUUID().toString()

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

            tripSyncRepository?.let { syncRepo ->
                launch {
                    syncRepo.visibleTrips.collect { history ->
                        _uiState.update { it.copy(savedTrips = history) }
                    }
                }
                launch {
                    syncRepo.accountState.collect { account ->
                        _uiState.update { it.copy(syncAccountState = account) }
                    }
                }
            }

            // Initialize default verified endpoints from curated catalog if starting fresh
            seedInitialVerifiedEndpointsIfKnown()
            recalculateTrip(fetchNetwork = true, recordInHistory = true)

            // Rate-limited (24h) update check on launch
            maybeAutoCheckForUpdates(initialPrefs)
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
                googlePlacesApiKey = prefs.googlePlacesApiKey,
                githubRepoSlug = prefs.githubRepoSlug,
                githubToken = prefs.githubToken,
                lastUpdateCheckEpochMs = prefs.lastUpdateCheckEpochMs,
                dismissedUpdateTag = prefs.dismissedUpdateTag,
                lastKnownBiasLocation = prefs.lastKnownBiasLocation,
                preferPlanPricing = prefs.preferPlanPricing,
                paneSplitFraction = prefs.paneSplitFraction
            )
        }
    }

    private fun seedInitialVerifiedEndpointsIfKnown() {
        val cur = _uiState.value
        val vOrigin = cur.verifiedOrigin ?: buildPresetVerifiedLocation(cur.originQuery)
        val vDest = cur.verifiedDestination ?: buildPresetVerifiedLocation(cur.destinationQuery)
        _uiState.update {
            it.copy(
                verifiedOrigin = vOrigin,
                verifiedDestination = vDest,
                lastKnownBiasLocation = it.lastKnownBiasLocation ?: vOrigin?.toLatLng()
            )
        }
    }

    private fun buildPresetVerifiedLocation(query: String): VerifiedLocation? {
        val hit = CorridorStationCatalog.resolveKnownCity(query) ?: return null
        val parts = hit.first.split(",").map { it.trim() }
        return VerifiedLocation(
            displayName = hit.first,
            formattedAddress = "${hit.first}, United States",
            city = parts.getOrNull(0).orEmpty(),
            state = parts.getOrNull(1).orEmpty(),
            country = "United States",
            lat = hit.second.lat,
            lng = hit.second.lng,
            precisionLevel = AddressPrecisionLevel.CITY_REGION_ONLY,
            providerPlaceId = "preset_${hit.first.lowercase().replace(Regex("[^a-z0-9]"), "_")}",
            verifiedAtEpochMs = System.currentTimeMillis()
        )
    }

    fun setOnlineStatus(online: Boolean) {
        _uiState.update { it.copy(isOnline = online) }
    }

    // --- 1. Strict Address Verification (Search -> Verify -> Confirm) ---

    fun updateOrigin(origin: String) {
        // Changing text immediately clears verification until re-confirmed!
        _uiState.update {
            it.copy(
                originQuery = origin,
                verifiedOrigin = null,
                originSuggestions = if (origin.trim().length < 2) emptyList() else it.originSuggestions
            )
        }
        originSearchJob?.cancel()
        if (origin.trim().length < 2) return
        originSearchJob = viewModelScope.launch {
            delay(400L) // Strict 400 ms Photon debounce
            fetchSuggestions(AddressSearchTarget.ORIGIN, origin)
        }
    }

    fun updateDestination(destination: String) {
        // Changing text immediately clears verification until re-confirmed!
        _uiState.update {
            it.copy(
                destinationQuery = destination,
                verifiedDestination = null,
                destinationSuggestions = if (destination.trim().length < 2) emptyList() else it.destinationSuggestions
            )
        }
        destinationSearchJob?.cancel()
        if (destination.trim().length < 2) return
        destinationSearchJob = viewModelScope.launch {
            delay(400L) // Strict 400 ms Photon debounce
            fetchSuggestions(AddressSearchTarget.DESTINATION, destination)
        }
    }

    private suspend fun fetchSuggestions(target: AddressSearchTarget, query: String): List<AddressCandidate> {
        val state = _uiState.value
        val bias = when (target) {
            AddressSearchTarget.ORIGIN -> state.lastKnownBiasLocation
            AddressSearchTarget.DESTINATION -> state.verifiedOrigin?.toLatLng() ?: state.lastKnownBiasLocation
        }
        val token = if (target == AddressSearchTarget.ORIGIN) originSessionToken else destinationSessionToken

        _uiState.update {
            if (target == AddressSearchTarget.ORIGIN) it.copy(isSearchingOrigin = true)
            else it.copy(isSearchingDestination = true)
        }

        val candidates = runCatching {
            geocodingRepository.searchCandidates(
                query = query,
                biasLocation = bias,
                limit = 6,
                googlePlacesApiKey = state.googlePlacesApiKey,
                sessionToken = token
            )
        }.getOrDefault(emptyList())

        _uiState.update {
            if (target == AddressSearchTarget.ORIGIN) {
                it.copy(isSearchingOrigin = false, originSuggestions = candidates)
            } else {
                it.copy(isSearchingDestination = false, destinationSuggestions = candidates)
            }
        }
        return candidates
    }

    /**
     * Triggered when user presses Enter or taps Search: NEVER silently selects result #1;
     * always opens the mandatory AddressVerificationSheet with the ranked candidate list.
     */
    fun openVerificationForSearch(target: AddressSearchTarget) {
        val rawQuery = if (target == AddressSearchTarget.ORIGIN) {
            _uiState.value.originQuery.trim()
        } else {
            _uiState.value.destinationQuery.trim()
        }
        if (rawQuery.length < 2) {
            _uiState.update { it.copy(errorMessage = "Enter at least 2 characters to search ${target.label}") }
            return
        }
        viewModelScope.launch {
            val candidates = fetchSuggestions(target, rawQuery)
            _uiState.update {
                it.copy(
                    verificationSession = AddressVerificationSession(
                        target = target,
                        rawQuery = rawQuery,
                        candidates = candidates,
                        initialSelected = null // Never silently auto-select!
                    )
                )
            }
        }
    }

    /**
     * Triggered when user taps an autocomplete suggestion: opens mandatory AddressVerificationSheet
     * showing structured breakdown, precision badge, distance/bearing, pin preview, and guardrails.
     */
    fun onSuggestionTapped(target: AddressSearchTarget, candidate: AddressCandidate) {
        val state = _uiState.value
        val rawQuery = if (target == AddressSearchTarget.ORIGIN) state.originQuery else state.destinationQuery
        val pool = if (target == AddressSearchTarget.ORIGIN) state.originSuggestions else state.destinationSuggestions
        val token = if (target == AddressSearchTarget.ORIGIN) originSessionToken else destinationSessionToken

        viewModelScope.launch {
            val resolved = geocodingRepository.resolveCandidateDetails(
                candidate = candidate,
                googlePlacesApiKey = state.googlePlacesApiKey,
                sessionToken = token
            )
            val updatedPool = pool.map { if (it.id == candidate.id) resolved else it }
                .ifEmpty { listOf(resolved) }

            _uiState.update {
                it.copy(
                    verificationSession = AddressVerificationSession(
                        target = target,
                        rawQuery = rawQuery,
                        candidates = updatedPool,
                        initialSelected = resolved
                    )
                )
            }
        }
    }

    fun confirmVerifiedLocation(location: VerifiedLocation) {
        val session = _uiState.value.verificationSession ?: return
        viewModelScope.launch {
            verifiedLocationDao?.upsert(VerifiedLocationEntity.fromModel(location))
            preferencesRepository.updateBiasLocation(location.toLatLng())
        }

        if (session.target == AddressSearchTarget.ORIGIN) {
            originSessionToken = UUID.randomUUID().toString()
            _uiState.update {
                it.copy(
                    originQuery = location.formattedAddress,
                    verifiedOrigin = location,
                    originSuggestions = emptyList(),
                    lastKnownBiasLocation = location.toLatLng(),
                    verificationSession = null,
                    statusMessage = "Verified Origin: ${location.shortCityState()}"
                )
            }
        } else {
            destinationSessionToken = UUID.randomUUID().toString()
            _uiState.update {
                it.copy(
                    destinationQuery = location.formattedAddress,
                    verifiedDestination = location,
                    destinationSuggestions = emptyList(),
                    verificationSession = null,
                    statusMessage = "Verified Destination: ${location.shortCityState()}"
                )
            }
        }

        val updated = _uiState.value
        if (updated.verifiedOrigin != null && updated.verifiedDestination != null) {
            recalculateTrip(fetchNetwork = true, recordInHistory = true)
        }
    }

    fun dismissVerificationSheet() {
        _uiState.update { it.copy(verificationSession = null) }
    }

    fun requestPlanRouteWithVerificationGuard() {
        val state = _uiState.value
        when {
            state.verifiedOrigin == null -> openVerificationForSearch(AddressSearchTarget.ORIGIN)
            state.verifiedDestination == null -> openVerificationForSearch(AddressSearchTarget.DESTINATION)
            else -> recalculateTrip(fetchNetwork = true, recordInHistory = true)
        }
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

    fun swapEndpoints() {
        val cur = _uiState.value
        _uiState.update {
            it.copy(
                originQuery = cur.destinationQuery,
                destinationQuery = cur.originQuery,
                verifiedOrigin = cur.verifiedDestination,
                verifiedDestination = cur.verifiedOrigin
            )
        }
        if (_uiState.value.verifiedOrigin != null && _uiState.value.verifiedDestination != null) {
            recalculateTrip(fetchNetwork = true, recordInHistory = true)
        }
    }

    fun applyCorridorPreset(preset: CorridorPreset) {
        val vOrigin = buildPresetVerifiedLocation(preset.origin)
        val vDest = buildPresetVerifiedLocation(preset.destination)
        _uiState.update {
            it.copy(
                originQuery = preset.origin,
                destinationQuery = preset.destination,
                verifiedOrigin = vOrigin,
                verifiedDestination = vDest,
                originSuggestions = emptyList(),
                destinationSuggestions = emptyList(),
                selectedStopIndex = null
            )
        }
        recalculateTrip(fetchNetwork = true, recordInHistory = true)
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

    fun saveApiKeys(nlrKey: String, googleRoutesKey: String, googlePlacesKey: String = "") {
        _uiState.update {
            it.copy(
                nlrApiKey = nlrKey.trim(),
                googleRoutesApiKey = googleRoutesKey.trim(),
                googlePlacesApiKey = googlePlacesKey.trim(),
                statusMessage = "Provider API keys updated"
            )
        }
        viewModelScope.launch {
            preferencesRepository.updateApiKeys(nlrKey, googleRoutesKey, googlePlacesKey)
            recalculateTrip(fetchNetwork = true, recordInHistory = false)
        }
    }

    fun saveGitHubUpdateConfig(repoSlug: String, token: String) {
        val cleanRepo = repoSlug.trim().ifBlank { BuildConfig.DEFAULT_GITHUB_REPO }
        _uiState.update {
            it.copy(
                githubRepoSlug = cleanRepo,
                githubToken = token.trim(),
                statusMessage = "Update source saved"
            )
        }
        viewModelScope.launch {
            preferencesRepository.updateGitHubUpdateConfig(cleanRepo, token)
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

    // --- 2. Trip History & Cross-Device Sync Actions ---

    fun sendSavedTripToCar(tripId: String) {
        viewModelScope.launch {
            val activated = tripSyncRepository?.activateTripInCar(tripId)
            if (activated != null) {
                cachedRoute = activated.route
                _uiState.update {
                    it.copy(
                        selectedVehicle = activated.vehicle,
                        originQuery = activated.route.verifiedOrigin?.formattedAddress ?: activated.route.originName,
                        destinationQuery = activated.route.verifiedDestination?.formattedAddress ?: activated.route.destinationName,
                        verifiedOrigin = activated.route.verifiedOrigin,
                        verifiedDestination = activated.route.verifiedDestination,
                        conditions = activated.conditions,
                        plannedTrip = activated,
                        isSyncedToCar = true,
                        selectedStopIndex = activated.stops.firstOrNull()?.stopIndex,
                        statusMessage = "Sent ${activated.route.destinationName} to Android Auto"
                    )
                }
            }
        }
    }

    fun rerunSavedTripWithLiveWeather(item: SavedTripItem) {
        val trip = item.trip
        _uiState.update {
            it.copy(
                selectedVehicle = trip.vehicle,
                originQuery = trip.route.verifiedOrigin?.formattedAddress ?: trip.route.originName,
                destinationQuery = trip.route.verifiedDestination?.formattedAddress ?: trip.route.destinationName,
                verifiedOrigin = trip.route.verifiedOrigin,
                verifiedDestination = trip.route.verifiedDestination,
                conditions = trip.conditions.copy(useLiveWeather = true),
                statusMessage = "Re-running with live weather…"
            )
        }
        recalculateTrip(fetchNetwork = true, recordInHistory = true)
    }

    fun togglePinTrip(tripId: String) {
        viewModelScope.launch {
            tripSyncRepository?.togglePin(tripId)
        }
    }

    fun deleteSavedTrip(tripId: String) {
        viewModelScope.launch {
            tripSyncRepository?.softDeleteTrip(tripId)
            _uiState.update { it.copy(statusMessage = "Trip deleted (syncs across devices)") }
        }
    }

    fun syncTripsNow() {
        viewModelScope.launch {
            val outcome = tripSyncRepository?.syncNow()
            if (outcome != null) {
                _uiState.update { it.copy(statusMessage = outcome.statusMessage) }
            }
        }
    }

    fun signInWithGoogleToken(idToken: String) {
        viewModelScope.launch {
            val res = tripSyncRepository?.signInWithGoogleIdToken(idToken)
            res?.onSuccess { acc ->
                _uiState.update { it.copy(statusMessage = "Signed in: ${acc.displayName ?: acc.email ?: "Connected"}") }
            }?.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Sign-in failed") }
            }
        }
    }

    fun signOutCloudSync() {
        viewModelScope.launch {
            tripSyncRepository?.signOut()
            _uiState.update { it.copy(statusMessage = "Signed out — switched to Local Only") }
        }
    }

    // --- 3. Version Tracking & GitHub Update Checker ---

    private suspend fun maybeAutoCheckForUpdates(prefs: UserPreferences) {
        val now = System.currentTimeMillis()
        if (now - prefs.lastUpdateCheckEpochMs < GitHubUpdateCheckerRepository.AUTO_CHECK_INTERVAL_MS) {
            return
        }
        performUpdateCheck(manual = false)
    }

    fun checkForUpdatesManual() {
        viewModelScope.launch {
            performUpdateCheck(manual = true)
        }
    }

    private suspend fun performUpdateCheck(manual: Boolean) {
        val checker = updateCheckerRepository ?: return
        val state = _uiState.value
        _uiState.update { it.copy(isCheckingUpdates = true) }
        val now = System.currentTimeMillis()
        val result = checker.checkForUpdate(
            repoSlug = state.githubRepoSlug,
            githubToken = state.githubToken,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            nowEpochMs = now
        )
        result.onSuccess { info ->
            preferencesRepository.recordUpdateCheck(now)
            _uiState.update {
                it.copy(
                    isCheckingUpdates = false,
                    availableUpdate = info,
                    lastUpdateCheckEpochMs = now,
                    statusMessage = when {
                        !manual -> it.statusMessage
                        info.isUpdateAvailable -> "Update available: v${info.latestVersionName}"
                        else -> "Up to date (v${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE})"
                    }
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isCheckingUpdates = false,
                    errorMessage = if (manual) "Update check failed: ${err.message}" else it.errorMessage
                )
            }
        }
    }

    fun dismissUpdateBanner() {
        val tag = _uiState.value.availableUpdate?.releaseTag ?: return
        _uiState.update { it.copy(dismissedUpdateTag = tag) }
        viewModelScope.launch {
            preferencesRepository.dismissUpdateTag(tag)
        }
    }

    fun setStatusFeedback(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun recalculateTrip(fetchNetwork: Boolean = true, recordInHistory: Boolean = false) {
        planJob?.cancel()
        planJob = viewModelScope.launch {
            val state = _uiState.value
            val origin = state.originQuery.trim().ifBlank { "Chicago, IL" }
            val destination = state.destinationQuery.trim().ifBlank { "Minneapolis, MN" }
            _uiState.update { it.copy(isPlanning = true, errorMessage = null) }

            try {
                preferencesRepository.updateRouteEndpoints(origin, destination)

                val route = if (fetchNetwork || cachedRoute == null) {
                    val vOrigin = state.verifiedOrigin
                    val vDest = state.verifiedDestination
                    if (vOrigin != null && vDest != null) {
                        routingRepository.computeRouteVerified(
                            origin = vOrigin,
                            destination = vDest,
                            fetchLiveWeather = state.conditions.useLiveWeather,
                            googleRoutesApiKey = state.googleRoutesApiKey
                        )
                    } else {
                        routingRepository.computeRoute(
                            originQuery = origin,
                            destinationQuery = destination,
                            fetchLiveWeather = state.conditions.useLiveWeather,
                            googleRoutesApiKey = state.googleRoutesApiKey
                        )
                    }.also { cachedRoute = it }
                } else {
                    cachedRoute!!
                }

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
                if (recordInHistory) {
                    tripSyncRepository?.recordTripSearch(planned)
                }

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

    suspend fun exportTripHistoryBackupJson(): String? {
        tripSyncRepository?.let { return it.exportTripHistoryJson() }
        val trip = _uiState.value.plannedTrip ?: return null
        return snapshotJson.encodeToString(trip)
    }

    fun exportTripSnapshotJson(): String? {
        val trip = _uiState.value.plannedTrip ?: return null
        return snapshotJson.encodeToString(trip)
    }

    fun importTripSnapshotJson(rawJson: String): Boolean {
        return runCatching {
            val syncRepo = tripSyncRepository
            if (syncRepo != null) {
                viewModelScope.launch {
                    val count = runCatching { syncRepo.importTripHistoryJson(rawJson) }.getOrDefault(0)
                    _uiState.update {
                        if (count > 0) it.copy(statusMessage = "Imported $count trip(s) into Trip History")
                        else it.copy(errorMessage = "Invalid trip JSON snapshot")
                    }
                }
                return true
            }
            val trip = snapshotJson.decodeFromString<PlannedTrip>(rawJson)
            cachedRoute = trip.route
            _uiState.update { state ->
                state.copy(
                    selectedVehicle = trip.vehicle,
                    originQuery = trip.route.originName,
                    destinationQuery = trip.route.destinationName,
                    verifiedOrigin = trip.route.verifiedOrigin,
                    verifiedDestination = trip.route.verifiedDestination,
                    conditions = trip.conditions,
                    plannedTrip = trip,
                    isSyncedToCar = trip.isSyncedToCar,
                    selectedStopIndex = trip.stops.firstOrNull()?.stopIndex,
                    statusMessage = "Imported trip: ${trip.route.originName} -> ${trip.route.destinationName}"
                )
            }
            viewModelScope.launch { tripRepository.saveActiveTrip(trip) }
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
        private val geocodingRepository: GeocodingRepository,
        private val verifiedLocationDao: VerifiedLocationDao?,
        private val tripSyncRepository: TripSyncRepository?,
        private val updateCheckerRepository: UpdateCheckerRepository?,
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
                geocodingRepository = geocodingRepository,
                verifiedLocationDao = verifiedLocationDao,
                tripSyncRepository = tripSyncRepository,
                updateCheckerRepository = updateCheckerRepository,
                stopSchedulerEngine = stopSchedulerEngine,
                chargeCurveEngine = chargeCurveEngine,
                rangeDeratingEngine = rangeDeratingEngine
            ) as T
        }
    }
}
