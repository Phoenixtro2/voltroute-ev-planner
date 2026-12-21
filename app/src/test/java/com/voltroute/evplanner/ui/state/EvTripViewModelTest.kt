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
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.RoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        override suspend fun updateApiKeys(nlrApiKey: String, googleRoutesApiKey: String) {
            flow.value = flow.value.copy(nlrApiKey = nlrApiKey, googleRoutesApiKey = googleRoutesApiKey)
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
    fun viewModel_loadsDefaultBoltEuvPlansTripSyncsToCarAndExportsJson() = runTest {
        val tripRepo = TripRepository(db.activeTripDao())
        val vm = EvTripViewModel(
            vehicleRepository = VehicleRepository(db.vehicleDao()),
            networkRuleRepository = NetworkRuleRepository(db.networkRuleDao()),
            tripRepository = tripRepo,
            preferencesRepository = FakePreferencesRepository(),
            routingRepository = FakeRoutingRepository(),
            chargerRepository = FakeChargerRepository()
        )

        advanceUntilIdle()

        val initial = vm.uiState.value
        assertEquals(SeedCatalog.DEFAULT_VEHICLE_ID, initial.selectedVehicle.id)
        assertNotNull(initial.plannedTrip)
        assertTrue(initial.plannedTrip!!.stops.isNotEmpty())
        assertFalse(initial.isSyncedToCar)

        // Toggle Sync to Car -> persists to Room for Android Auto
        vm.toggleSyncToCar()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isSyncedToCar)
        assertTrue(tripRepo.activeTrip.first()?.isSyncedToCar == true)

        // Toggle NACS adapter & switch vehicle to Ioniq 5
        vm.toggleNacsAdapter()
        vm.selectVehicle("hyundai_ioniq5_awd_2024")
        advanceUntilIdle()
        assertEquals("hyundai_ioniq5_awd_2024", vm.uiState.value.selectedVehicle.id)
        assertTrue(vm.uiState.value.conditions.hasNacsAdapter)

        // JSON snapshot export/import round-trip
        val json = vm.exportTripSnapshotJson()
        assertNotNull(json)
        assertTrue(vm.importTripSnapshotJson(json!!))
    }
}
