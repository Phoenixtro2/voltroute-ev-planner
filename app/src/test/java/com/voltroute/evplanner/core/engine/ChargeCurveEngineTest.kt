package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.data.SeedCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChargeCurveEngineTest {

    private val engine = ChargeCurveEngine()

    @Test
    fun boltEuv_10to80_matchesRealisticCurve() {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val result = engine.estimateChargeSession(
            vehicle = bolt,
            startSocPercent = 10,
            targetSocPercent = 80,
            stationMaxKw = 150.0
        )

        // 65 kWh usable * 70% = 45.5 kWh
        assertEquals(45.5, result.energyAddedKwh, 0.2)
        // Realistic Bolt EUV 10-80% takes ~67 min (~40.5 kW average)
        assertTrue("Expected ~67 min (63..71), got ${result.durationMinutes}", result.durationMinutes in 63..71)
        assertTrue("Expected ~40.5 kW avg (38..43), got ${result.averagePowerKw}", result.averagePowerKw in 38.0..43.0)
        assertEquals(55.0, result.peakPowerKw, 0.5)
        // Steep taper above 55-60%
        val powerAt50 = engine.powerAtSoc(bolt, 50.0, 150.0)
        val powerAt65 = engine.powerAtSoc(bolt, 65.0, 150.0)
        val powerAt80 = engine.powerAtSoc(bolt, 80.0, 150.0)
        assertTrue("Expected 50% power >= 52 kW, got $powerAt50", powerAt50 >= 52.0)
        assertTrue("Expected steep taper at 65% (<36 kW), got $powerAt65", powerAt65 < 36.0)
        assertTrue("Expected 80% power <= 22 kW, got $powerAt80", powerAt80 <= 22.0)
    }

    @Test
    fun ioniq5_10to80_fastOn350KwAndCappedOn100Kw() {
        val ioniq5 = SeedCatalog.defaultVehicles.first { it.id == "hyundai_ioniq5_awd_2024" }
        val fast = engine.estimateChargeSession(ioniq5, 10, 80, stationMaxKw = 350.0)
        val slower = engine.estimateChargeSession(ioniq5, 10, 80, stationMaxKw = 100.0)

        assertTrue("Expected Ioniq 5 10-80% in 15..22 min, got ${fast.durationMinutes}", fast.durationMinutes in 15..22)
        assertTrue("100 kW station should take longer than 350 kW", slower.durationMinutes > fast.durationMinutes + 10)
        assertTrue("Peak power capped at station max", slower.peakPowerKw <= 100.0)
    }

    @Test
    fun startAtOrAboveTarget_returnsZeroSession() {
        val bolt = SeedCatalog.defaultVehicles.first()
        val result = engine.estimateChargeSession(bolt, 80, 80, 150.0)
        assertEquals(0, result.durationMinutes)
        assertEquals(0.0, result.energyAddedKwh, 0.001)
    }
}
