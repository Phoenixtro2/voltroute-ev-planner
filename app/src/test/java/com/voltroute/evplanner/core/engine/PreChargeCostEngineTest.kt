package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.data.SeedCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreChargeCostEngineTest {

    private val engine = PreChargeCostEngine()

    @Test
    fun electrifyAmerica_calculatesGuest50HoldVsPassPlusIncrementalHoldsAndDiscount() {
        val eaRule = SeedCatalog.defaultNetworkRules.first { it.networkId == "electrify_america" }
        // 50 kWh session:
        // Guest: 50 * $0.56 = $28.00, Pre-auth hold = $50.00
        // Pass+: 50 * $0.42 = $21.00 (> $18 threshold -> $20 start + $10 incremental = $30 total hold; min to start = $20)
        val comparison = engine.calculateStopCost(energyKwh = 50.0, rule = eaRule)

        assertEquals(28.0, comparison.withoutPlan.totalSessionCost, 0.05)
        assertEquals(50.0, comparison.withoutPlan.initialPreAuthHold, 0.01)
        assertEquals(50.0, comparison.withoutPlan.minimumFundsToStart, 0.01)

        assertEquals(21.0, comparison.withPlan.totalSessionCost, 0.05)
        assertEquals(20.0, comparison.withPlan.initialPreAuthHold, 0.01)
        assertEquals(10.0, comparison.withPlan.incrementalHoldsAdded, 0.01)
        assertEquals(30.0, comparison.withPlan.totalHoldDuringSession, 0.01)
        assertEquals(20.0, comparison.withPlan.minimumFundsToStart, 0.01)
        assertEquals(7.0, comparison.savingsWithPlan, 0.05)
        assertTrue(comparison.idleFeeSummary.contains("0.40"))
    }

    @Test
    fun evgo_includesPaygSessionFeeAndPlusMaxDiscount() {
        val evgoRule = SeedCatalog.defaultNetworkRules.first { it.networkId == "evgo" }
        val comparison = engine.calculateStopCost(energyKwh = 40.0, rule = evgoRule)

        // Guest PAYG: 40 * 0.59 + 0.99 = 24.59
        assertEquals(24.59, comparison.withoutPlan.totalSessionCost, 0.05)
        // PlusMax: 40 * 0.41 = 16.40
        assertEquals(16.40, comparison.withPlan.totalSessionCost, 0.05)
        assertTrue(comparison.savingsWithPlan > 8.0)
    }

    @Test
    fun tesla_calculates20AppHoldVs40GuestHold() {
        val teslaRule = SeedCatalog.defaultNetworkRules.first { it.networkId == "tesla" }
        val comparison = engine.calculateStopCost(energyKwh = 45.0, rule = teslaRule)

        assertEquals(40.0, comparison.withoutPlan.minimumFundsToStart, 0.01)
        assertEquals(20.0, comparison.withPlan.minimumFundsToStart, 0.01)
        assertTrue(comparison.withPlan.totalSessionCost < comparison.withoutPlan.totalSessionCost)
    }
}
