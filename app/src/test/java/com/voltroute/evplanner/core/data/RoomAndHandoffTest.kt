package com.voltroute.evplanner.core.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.voltroute.evplanner.core.data.db.VoltRouteDatabase
import com.voltroute.evplanner.core.data.network.EvNetworkClient
import com.voltroute.evplanner.core.data.repo.NlrChargerRepository
import com.voltroute.evplanner.core.data.repo.NetworkRuleRepository
import com.voltroute.evplanner.core.data.repo.OsrmRoutingRepository
import com.voltroute.evplanner.core.data.repo.TripRepository
import com.voltroute.evplanner.core.data.repo.VehicleRepository
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.ChargeCurvePoint
import com.voltroute.evplanner.core.model.ConnectorType
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.ui.handoff.MapsHandoffHelper
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class RoomAndHandoffTest {

    private lateinit var db: VoltRouteDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, VoltRouteDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun roomRepositories_seedVehiclesRulesAndPersistActiveTripSync() = runTest {
        val vehicleRepo = VehicleRepository(db.vehicleDao())
        val ruleRepo = NetworkRuleRepository(db.networkRuleDao())
        val tripRepo = TripRepository(db.activeTripDao())

        vehicleRepo.ensureSeeded()
        ruleRepo.ensureSeeded()

        val vehicles = vehicleRepo.vehicles.first()
        assertEquals(5, vehicles.size)
        assertTrue(vehicles.any { it.id == SeedCatalog.DEFAULT_VEHICLE_ID && it.model == "Bolt EUV" })

        val custom = EvVehicle(
            id = "custom_rivian_r2",
            year = 2026,
            make = "Rivian",
            model = "R2",
            batteryGrossKwh = 88.0,
            batteryUsableKwh = 84.0,
            packVoltageV = 400,
            nativeConnector = ConnectorType.NACS,
            epaRangeMiles = 300.0,
            peakDcfcKw = 210.0,
            isCustom = true,
            chargeCurve = listOf(ChargeCurvePoint(10, 210.0), ChargeCurvePoint(80, 75.0))
        )
        vehicleRepo.saveVehicle(custom)
        assertEquals(6, vehicleRepo.vehicles.first().size)

        val ea = ruleRepo.rules.first().first { it.networkId == "electrify_america" }
        ruleRepo.saveRule(ea.copy(guestPreAuthHold = 60.0))
        assertEquals(60.0, ruleRepo.rules.first().first { it.networkId == "electrify_america" }.guestPreAuthHold, 0.01)

        val route = RouteSummary(
            originName = "Chicago, IL",
            destinationName = "Minneapolis, MN",
            origin = LatLngPoint(41.8781, -87.6298),
            destination = LatLngPoint(44.9778, -93.2650),
            totalDistanceMiles = 410.0,
            baseDriveDurationMinutes = 370,
            polyline = listOf(LatLngPoint(41.8781, -87.6298), LatLngPoint(44.9778, -93.2650)),
            elevationGainFeet = 900.0,
            providerName = "OSRM"
        )
        val trip = StopSchedulerEngine().planTrip(
            vehicle = vehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID },
            conditions = TripConditions(),
            route = route,
            candidateStations = emptyList(),
            networkRules = ruleRepo.rules.first()
        ).copy(isSyncedToCar = true)

        tripRepo.saveActiveTrip(trip)
        val loaded = tripRepo.activeTrip.first()
        assertNotNull(loaded)
        assertTrue(loaded!!.isSyncedToCar)
        assertEquals("Chicago, IL", loaded.route.originName)
    }

    @Test
    fun ktorClients_parseOsrmOpenMeteoAndNlrNearbyRouteResponses() = runTest {
        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            val json = when {
                "project-osrm.org" in url -> """
                    {"routes":[{"distance":658000.0,"duration":22200.0,"geometry":{"coordinates":[[-87.6298,41.8781],[-89.3067,43.1257],[-93.2650,44.9778]]}}]}
                """.trimIndent()
                "open-meteo.com" in url -> """
                    {"elevation":250.0,"current":{"temperature_2m":42.5,"wind_speed_10m":12.0,"wind_direction_10m":310.0,"precipitation":0.0,"weather_code":1}}
                """.trimIndent()
                "developer.nlr.gov" in url -> """
                    {"fuel_stations":[{"id":9001,"station_name":"Electrify America Madison Live","ev_network":"Electrify America","street_address":"89 East Towne Way","city":"Madison","state":"WI","latitude":43.1257,"longitude":-89.3067,"ev_connector_types":["J1772COMBO"],"ev_dc_fast_num":6}]}
                """.trimIndent()
                else -> "{}"
            }
            respond(
                content = json,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }

        val client = EvNetworkClient.create(mockEngine)
        val routingRepo = OsrmRoutingRepository(client)
        val chargerRepo = NlrChargerRepository(client)

        val route = routingRepo.computeRoute("Chicago, IL", "Minneapolis, MN", fetchLiveWeather = true)
        assertEquals("OSRM Live", route.providerName)
        assertTrue(route.totalDistanceMiles > 400.0)
        assertTrue(route.waypointWeather.isNotEmpty())
        assertEquals(42.5, route.waypointWeather.first().tempF, 0.1)

        val stations = chargerRepo.findChargersAlongRoute(route, nlrApiKey = "TEST_KEY")
        assertEquals(1, stations.size)
        assertEquals("Electrify America Madison Live", stations.first().name)
        assertEquals("NLR Live", stations.first().source)
        assertTrue(stations.first().connectors.contains(ConnectorType.CCS1))

        val stopUri = MapsHandoffHelper.buildStopNavigationUri(stations.first())
        assertEquals("google.navigation:q=43.1257,-89.3067", stopUri.toString())

        val planned = StopSchedulerEngine().planTrip(
            vehicle = SeedCatalog.defaultVehicles.first(),
            conditions = TripConditions(),
            route = route,
            candidateStations = stations,
            networkRules = SeedCatalog.defaultNetworkRules
        )
        val multiUri = MapsHandoffHelper.buildMultiStopRouteUri(planned).toString()
        assertTrue(multiUri.startsWith("https://www.google.com/maps/dir/?api=1"))
        assertTrue(multiUri.contains("destination=44.9778,-93.265"))
    }
}
