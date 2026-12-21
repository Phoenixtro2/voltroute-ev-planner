package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.ConnectorType
import com.voltroute.evplanner.core.model.DesertSeverity
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopSchedulerEngineTest {

    private val chargeCurveEngine = ChargeCurveEngine()
    private val rangeEngine = RangeDeratingEngine()
    private val costEngine = PreChargeCostEngine()
    private val scheduler = StopSchedulerEngine(chargeCurveEngine, rangeEngine, costEngine)

    private fun sampleRoute(distanceMiles: Double) = RouteSummary(
        originName = "Chicago, IL",
        destinationName = "Minneapolis, MN",
        origin = LatLngPoint(41.8781, -87.6298),
        destination = LatLngPoint(44.9778, -93.2650),
        totalDistanceMiles = distanceMiles,
        baseDriveDurationMinutes = (distanceMiles / 65.0 * 60.0).toInt(),
        polyline = listOf(LatLngPoint(41.8781, -87.6298), LatLngPoint(44.9778, -93.2650)),
        elevationGainFeet = 800.0,
        providerName = "OSRM"
    )

    @Test
    fun shortTripWithinRange_requiresZeroStops() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val trip = scheduler.planTrip(
            vehicle = bolt,
            conditions = TripConditions(startSocPercent = 90, minArrivalBufferPercent = 15, highwaySpeedMph = 65),
            route = sampleRoute(110.0),
            candidateStations = emptyList(),
            networkRules = SeedCatalog.defaultNetworkRules
        )

        assertEquals(0, trip.stops.size)
        assertTrue("Final SoC should be well above 15%", trip.finalArrivalSocPercent >= 35)
    }

    @Test
    fun longTrip_schedulesStopsAndRespectsNacsAdapterToggle() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val stations = listOf(
            ChargingStation(
                id = "ea_1", name = "Electrify America Madison", networkId = "electrify_america",
                networkName = "Electrify America", address = "100 East Towne", cityState = "Madison, WI",
                lat = 43.12, lng = -89.30, connectors = listOf(ConnectorType.CCS1), maxPowerKw = 350.0,
                stallCount = 6, distanceAlongRouteMiles = 140.0
            ),
            ChargingStation(
                id = "tesla_1", name = "Tesla Supercharger Tomah", networkId = "tesla",
                networkName = "Tesla Supercharger", address = "200 Superior Ave", cityState = "Tomah, WI",
                lat = 43.98, lng = -90.50, connectors = listOf(ConnectorType.NACS), maxPowerKw = 250.0,
                stallCount = 12, distanceAlongRouteMiles = 240.0, teslaNonTeslaCompatible = true
            ),
            ChargingStation(
                id = "evgo_1", name = "EVgo Eau Claire", networkId = "evgo",
                networkName = "EVgo", address = "300 Mall Dr", cityState = "Eau Claire, WI",
                lat = 44.78, lng = -91.47, connectors = listOf(ConnectorType.CCS1), maxPowerKw = 100.0,
                stallCount = 4, distanceAlongRouteMiles = 290.0
            )
        )

        val withoutAdapter = scheduler.planTrip(
            vehicle = bolt,
            conditions = TripConditions(startSocPercent = 85, minArrivalBufferPercent = 15, highwaySpeedMph = 70, hasNacsAdapter = false),
            route = sampleRoute(390.0),
            candidateStations = stations,
            networkRules = SeedCatalog.defaultNetworkRules
        )
        assertFalse("Should NOT pick Tesla NACS station without adapter", withoutAdapter.stops.any { it.station.id == "tesla_1" })
        assertTrue("Should schedule at least 2 stops for 390 mi Bolt trip", withoutAdapter.stops.size >= 2)

        val withAdapter = scheduler.planTrip(
            vehicle = bolt,
            conditions = TripConditions(startSocPercent = 85, minArrivalBufferPercent = 15, highwaySpeedMph = 70, hasNacsAdapter = true),
            route = sampleRoute(390.0),
            candidateStations = stations,
            networkRules = SeedCatalog.defaultNetworkRules
        )
        assertTrue("Should allow compatible Tesla station when adapter enabled", withAdapter.stops.isNotEmpty())
        assertTrue("Should maintain >= 15% arrival buffer at final destination", withAdapter.finalArrivalSocPercent >= 15)
    }

    @Test
    fun gapOver65MilesOrLowArrivalSoc_triggersChargerDesertWarning() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        // Huge 160-mile gap between mile 100 and mile 260 triggers desert warning (>65 mi gap + tight SoC)
        val sparseStations = listOf(
            ChargingStation(
                id = "cp_1", name = "ChargePoint Rural West", networkId = "chargepoint",
                networkName = "ChargePoint", address = "10 Hwy 90", cityState = "Rural, SD",
                lat = 43.8, lng = -99.5, connectors = listOf(ConnectorType.CCS1), maxPowerKw = 62.5,
                stallCount = 2, distanceAlongRouteMiles = 100.0
            ),
            ChargingStation(
                id = "ea_2", name = "Electrify America Rapid City", networkId = "electrify_america",
                networkName = "Electrify America", address = "500 Main St", cityState = "Rapid City, SD",
                lat = 44.08, lng = -103.23, connectors = listOf(ConnectorType.CCS1), maxPowerKw = 350.0,
                stallCount = 4, distanceAlongRouteMiles = 260.0
            )
        )

        val trip = scheduler.planTrip(
            vehicle = bolt,
            conditions = TripConditions(startSocPercent = 80, minArrivalBufferPercent = 15, highwaySpeedMph = 75),
            route = sampleRoute(310.0),
            candidateStations = sparseStations,
            networkRules = SeedCatalog.defaultNetworkRules
        )

        assertTrue("Expected Charger Desert Warning for 160-mile gap", trip.desertAlerts.isNotEmpty())
        assertTrue(
            "Alert severity should be CAUTION or CRITICAL",
            trip.desertAlerts.any { it.severity == DesertSeverity.CAUTION || it.severity == DesertSeverity.CRITICAL }
        )
        assertTrue(
            "Alert should recommend higher departure SoC",
            trip.desertAlerts.any { it.recommendedDepartSocPercent >= 80 }
        )
    }
}
