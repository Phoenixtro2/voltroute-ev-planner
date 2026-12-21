package com.voltroute.evplanner.car

import android.app.Application
import androidx.car.app.CarContext
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Row
import androidx.car.app.testing.TestCarContext
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import com.voltroute.evplanner.core.data.sync.TripSyncStatus
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.PlannedTrip
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class CarAppScreensTest {

    private lateinit var testCarContext: TestCarContext
    private lateinit var syncedTrip: PlannedTrip

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        testCarContext = TestCarContext.createCarContext(context)
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val route = RouteSummary(
            originName = "Sioux Falls, SD",
            destinationName = "Rapid City, SD",
            origin = LatLngPoint(43.5446, -96.7311),
            destination = LatLngPoint(44.0805, -103.2310),
            totalDistanceMiles = 348.0,
            baseDriveDurationMinutes = 310,
            polyline = listOf(LatLngPoint(43.5446, -96.7311), LatLngPoint(44.0805, -103.2310)),
            elevationGainFeet = 2200.0,
            providerName = "Test"
        )
        val stations = CorridorStationCatalog.findStationsAlongRoute(route)
        syncedTrip = StopSchedulerEngine().planTrip(
            vehicle = bolt,
            conditions = TripConditions(startSocPercent = 85, highwaySpeedMph = 72),
            route = route,
            candidateStations = stations,
            networkRules = SeedCatalog.defaultNetworkRules
        ).copy(isSyncedToCar = true)
    }

    @Test
    fun tripStopsScreen_rendersPlaceListMapTemplateWithScheduledStopsAndSavedTripsAction() {
        val flow = MutableStateFlow<PlannedTrip?>(syncedTrip)
        val screen = TripStopsScreen(testCarContext, flow)

        val template = screen.onGetTemplate()
        assertTrue("Expected PlaceListMapTemplate", template is PlaceListMapTemplate)
        val mapTemplate = template as PlaceListMapTemplate
        val rows = mapTemplate.itemList?.items?.filterIsInstance<Row>().orEmpty()
        assertTrue("Expected at least 1 scheduled stop row in Android Auto", rows.isNotEmpty())
        assertTrue(
            "Title should reference Bolt EUV",
            mapTemplate.title?.toString()?.contains("Bolt EUV") == true
        )
        assertTrue(
            "ActionStrip should include Saved Trips entry",
            mapTemplate.actionStrip?.actions?.any { it.title.toString().contains("Saved Trips") } == true
        )
    }

    @Test
    fun savedTripsCarScreen_rendersTopFivePinnedAndRecentTripsInListTemplate() {
        val savedFlow = MutableStateFlow(
            listOf(
                SavedTripItem(
                    id = "trip_pinned_1",
                    trip = syncedTrip,
                    isPinned = true,
                    syncStatus = TripSyncStatus.SYNCED,
                    updatedAtEpochMs = 2000L
                )
            )
        )
        var activatedId: String? = null
        val screen = SavedTripsCarScreen(testCarContext, savedFlow) { activatedId = it }

        val template = screen.onGetTemplate()
        assertTrue("Expected ListTemplate", template is ListTemplate)
        val rows = (template as ListTemplate).singleList?.items?.filterIsInstance<Row>().orEmpty()
        assertEquals(1, rows.size)
        assertTrue(rows.first().title.toString().contains("[Pinned]"))
        assertTrue(rows.first().title.toString().contains("Rapid City, SD"))
    }

    @Test
    fun stopDetailScreen_rendersPaneTemplateAndHandsOffToGoogleMaps() {
        val stop = syncedTrip.stops.first()
        val screen = StopDetailScreen(testCarContext, stop, syncedTrip, preferPlanPricing = true)

        val template = screen.onGetTemplate()
        assertTrue("Expected PaneTemplate", template is PaneTemplate)
        val pane = (template as PaneTemplate).pane
        val rows = pane.rows
        assertTrue("Expected at least 2 telemetry/cost rows", rows.size >= 2)
        assertTrue(
            "Should contain Pre-Charge Hold vs. Est. Cost row",
            rows.any { it.title.toString().contains("Pre-Charge Hold") }
        )

        val navAction = pane.actions.first { it.title.toString().contains("Navigate in Google Maps") }
        assertTrue(navAction.onClickDelegate != null)

        screen.launchGoogleMapsNavigation()
        val startedIntents = testCarContext.startCarAppIntents
        assertEquals(1, startedIntents.size)
        assertEquals(CarContext.ACTION_NAVIGATE, startedIntents.first().action)
        assertTrue(
            "Expected geo: URI with station lat/lng",
            startedIntents.first().dataString?.startsWith("geo:${stop.station.lat},${stop.station.lng}") == true
        )
    }

    @Test
    fun carHardwareEnergyProvider_degradesGracefullyWhenUnsupported() {
        val provider = CarHardwareEnergyProvider(testCarContext)
        provider.startListening()
        assertFalse(provider.telemetry.value.isLiveFromVehicle)
        assertTrue(provider.telemetry.value.statusLabel.contains("Manual SoC"))
        provider.stopListening()
    }
}
