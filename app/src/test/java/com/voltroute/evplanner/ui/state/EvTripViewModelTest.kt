package com.voltroute.evplanner.ui.state

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.db.VoltRouteDatabase
import com.voltroute.evplanner.core.data.prefs.UserPreferences
import com.voltroute.evplanner.core.data.prefs.UserPreferencesRepository
import com.voltroute.evplanner.core.data.repo.ChargerRepository
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.data.repo.GeocodingRepository
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.data.sync.OfflineFirstTripSyncRepository
import com.voltroute.evplanner.core.data.update.ReleaseUpdateInfo
import com.voltroute.evplanner.core.data.update.UpdateCheckerRepository
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class EvTripViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var db: VoltRouteDatabase

    private class FakePreferencesRepository : UserPreferencesRepository {
        private val flow = MutableStateFlow(UserPreferences())
        override val preferences: Flow<UserPreferences> = flow
        override suspend fun updateSelectedVehicle(vehicleId: String) {
            flow.value = flow.value.copy(selectedVehicleId = vehicleId)
        }
        override suspend fun updateRouteEndpoints(origin: String, destination: String) {
            flow.value = flow.value.copy(originQuery = origin, destinationQuery = destination)
        }
        override suspend fun updateConditions(conditions: TripConditions) {
            flow.value = flow.value.copy(conditions = conditions)
        }
        override suspend fun updateApiKeys(nlrApiKey: String, googleRoutesApiKey: String, googlePlacesApiKey: String) {
            flow.value = flow.value.copy(nlrApiKey = nlrApiKey, googleRoutesApiKey = googleRoutesApiKey, googlePlacesApiKey = googlePlacesApiKey)
        }
        override suspend fun updateGitHubUpdateConfig(repoSlug: String, tokenPlaintext: String) {
            flow.value = flow.value.copy(githubRepoSlug = repoSlug, githubToken = tokenPlaintext)
        }
        override suspend fun recordUpdateCheck(epochMs: Long) {
            flow.value = flow.value.copy(lastUpdateCheckEpochMs = epochMs)
        }
        override suspend fun dismissUpdateTag(tag: String) {
            flow.value = flow.value.copy(dismissedUpdateTag = tag)
        }
        override suspend fun updateBiasLocation(point: LatLngPoint) {
            flow.value = flow.value.copy(lastKnownBiasLocation = point)
        }
        override suspend fun updatePreferPlanPricing(preferPlan: Boolean) {
            flow.value = flow.value.copy(preferPlanPricing = preferPlan)
        }
        override suspend fun updatePaneSplitFraction(fraction: Float) {
            flow.value = flow.value.copy(paneSplitFraction = fraction)
        }
    }

    private class FakeRoutingRepository : RoutingRepository {
        override suspend fun computeRoute(
            originQuery: String,
            destinationQuery: String,
            fetchLiveWeather: Boolean,
            googleRoutesApiKey: String
        ): RouteSummary = RouteSummary(
            originName = originQuery,
            destinationName = destinationQuery,
            origin = LatLngPoint(41.8781, -87.6298),
            destination = LatLngPoint(44.9778, -93.2650),
            totalDistanceMiles = 410.0,
            baseDriveDurationMinutes = 370,
            polyline = listOf(LatLngPoint(41.8781, -87.6298), LatLngPoint(43.1257, -89.3067), LatLngPoint(44.9778, -93.2650)),
            elevationGainFeet = 800.0,
            providerName = "FakeRoute"
        )
    }

    private class FakeChargerRepository : ChargerRepository {
        override suspend fun findChargersAlongRoute(route: RouteSummary, nlrApiKey: String) =
            CorridorStationCatalog.findStationsAlongRoute(route)
    }

    private class FakeGeocodingRepository : GeocodingRepository {
        override suspend fun searchCandidates(
            query: String,
            biasLocation: LatLngPoint?,
            limit: Int,
            googlePlacesApiKey: String,
            sessionToken: String
        ): List<AddressCandidate> = listOf(
            AddressCandidate(
                id = "c1",
                placeName = "Millennium Park",
                houseNumber = "201",
                streetName = "E Randolph St",
                city = "Chicago",
                state = "IL",
                postalCode = "60602",
                country = "United States",
                lat = 41.8827,
                lng = -87.6244,
                precisionLevel = AddressPrecisionLevel.EXACT_ROOFTOP
            )
        )

        override suspend fun resolveCandidateDetails(
            candidate: AddressCandidate,
            googlePlacesApiKey: String,
            sessionToken: String
        ): AddressCandidate = candidate
    }

    private class FakeUpdateCheckerRepository : UpdateCheckerRepository {
        override suspend fun checkForUpdate(
            repoSlug: String,
            githubToken: String,
            currentVersionName: String,
            currentVersionCode: Int,
            nowEpochMs: Long
        ): Result<ReleaseUpdateInfo> = Result.success(
            ReleaseUpdateInfo(
                latestVersionName = "2.0.0",
                latestVersionCode = 99,
                releaseTag = "v2.0.0",
                releaseNotes = "Test update",
                htmlUrl = "https://github.com/Phoenixtro2/voltroute-ev-planner/releases/tag/v2.0.0",
                apkDownloadUrl = "https://example.test/app.apk",
                apkFileName = "VoltRouteEV-v2.0.0-universal.apk",
                isUpdateAvailable = true,
                checkedAtEpochMs = nowEpochMs
            )
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, VoltRouteDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun viewModel_verifiesAddressesRecordsHistoryChecksUpdatesAndSyncsToCar() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val tripRepo = TripRepository(db.activeTripDao())
        val syncRepo = OfflineFirstTripSyncRepository(
            context = context,
            savedTripDao = db.savedTripDao(),
            activeTripDao = db.activeTripDao(),
            appScope = TestScope()
        )
        val vm = EvTripViewModel(
            vehicleRepository = VehicleRepository(db.vehicleDao()),
            networkRuleRepository = NetworkRuleRepository(db.networkRuleDao()),
            tripRepository = tripRepo,
            preferencesRepository = FakePreferencesRepository(),
            routingRepository = FakeRoutingRepository(),
            chargerRepository = FakeChargerRepository(),
            geocodingRepository = FakeGeocodingRepository(),
            verifiedLocationDao = db.verifiedLocationDao(),
            tripSyncRepository = syncRepo,
            updateCheckerRepository = FakeUpdateCheckerRepository()
        )

        advanceUntilIdle()

        val initial = vm.uiState.value
        assertEquals(SeedCatalog.DEFAULT_VEHICLE_ID, initial.selectedVehicle.id)
        assertNotNull(initial.plannedTrip)
        assertTrue(initial.plannedTrip!!.stops.isNotEmpty())
        assertTrue(initial.savedTrips.isNotEmpty())
        assertTrue("Update banner should be available", initial.showUpdateBanner)

        // Dismissing update banner hides it
        vm.dismissUpdateBanner()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.showUpdateBanner)

        // Editing origin clears verified status and never silently auto-selects on search
        vm.updateOrigin("201 E Randolph St")
        assertNull(vm.uiState.value.verifiedOrigin)
        vm.openVerificationForSearch(AddressSearchTarget.ORIGIN)
        advanceUntilIdle()
        val session = vm.uiState.value.verificationSession
        assertNotNull(session)
        assertNull("Search must never silently auto-select result #1", session!!.initialSelected)
        assertEquals(1, session.candidates.size)

        // Confirming location sets verifiedOrigin & persists
        vm.confirmVerifiedLocation(session.candidates.first().toVerifiedLocation())
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.verifiedOrigin)
        assertNull(vm.uiState.value.verificationSession)

        // Toggle Sync to Car -> persists to Room for Android Auto
        vm.toggleSyncToCar()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isSyncedToCar)
        assertTrue(tripRepo.activeTrip.first()?.isSyncedToCar == true)
    }
}
