package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.model.CargoLoad
import com.voltroute.evplanner.core.model.HvacMode
import com.voltroute.evplanner.core.model.TripConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeDeratingEngineTest {

    private val engine = RangeDeratingEngine()

    @Test
    fun idealConditions_closeToBaselineEpa() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val conditions = TripConditions(
            highwaySpeedMph = 60,
            ambientTempF = 70.0,
            hvacMode = HvacMode.OFF,
            headwindMph = 0.0,
            elevationGainFeet = 0.0,
            cargoLoad = CargoLoad.NONE
        )

        val estimate = engine.estimateRange(bolt, conditions, routeDistanceMiles = 200.0)
        assertEquals(247.0, estimate.baselineEpaMiles, 0.1)
        assertTrue(
            "Expected near-EPA range at 60 mph & 70F (230..255), got ${estimate.conditionAdjustedMiles}",
            estimate.conditionAdjustedMiles in 230.0..255.0
        )
    }

    @Test
    fun highSpeedColdWeatherHeadwindCargo_reducesRangeSignificantly() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val mild = engine.estimateRange(
            bolt,
            TripConditions(highwaySpeedMph = 65, ambientTempF = 68.0, hvacMode = HvacMode.OFF),
            routeDistanceMiles = 250.0
        )
        val harsh = engine.estimateRange(
            bolt,
            TripConditions(
                highwaySpeedMph = 78,
                ambientTempF = 20.0,
                hvacMode = HvacMode.HEAVY_HEAT,
                headwindMph = 18.0,
                elevationGainFeet = 3500.0,
                cargoLoad = CargoLoad.ROOF_BOX
            ),
            routeDistanceMiles = 250.0
        )

        assertTrue(
            "Harsh winter highway range (${harsh.conditionAdjustedMiles}) should be < 65% of mild (${mild.conditionAdjustedMiles})",
            harsh.conditionAdjustedMiles < mild.conditionAdjustedMiles * 0.65
        )
        assertTrue("Adjusted Wh/mi must exceed baseline", harsh.adjustedWhPerMile > bolt.baselineWhPerMile)
    }

    @Test
    fun heatPumpVehicle_handlesColdBetterThanResistiveVehicle() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val modelY = SeedCatalog.defaultVehicles.first { it.id == "tesla_model_y_lr_2024" }
        val cold = TripConditions(highwaySpeedMph = 65, ambientTempF = 22.0, hvacMode = HvacMode.HEAT)

        val boltEst = engine.estimateRange(bolt, cold, 200.0)
        val modelYEst = engine.estimateRange(modelY, cold, 200.0)

        assertTrue(
            "Heat-pump vehicle should have a lower cold/HVAC penalty (${modelYEst.tempAndHvacFactor}) than resistive (${boltEst.tempAndHvacFactor})",
            modelYEst.tempAndHvacFactor < boltEst.tempAndHvacFactor
        )
    }
}
