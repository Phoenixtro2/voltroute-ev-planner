package com.voltroute.evplanner.core.model

import kotlinx.serialization.Serializable

@Serializable
data class NetworkPricingRule(
    val networkId: String,
    val networkName: String,
    // Without Plan (Guest / Pay-As-You-Go)
    val guestTierName: String,
    val guestRatePerKwh: Double,
    val guestSessionFee: Double,
    val guestCreditCardStartFee: Double,
    val guestPreAuthHold: Double,
    // With Plan (Membership / App Pass)
    val planTierName: String,
    val planMonthlyFee: Double,
    val planRatePerKwh: Double,
    val planDiscountPercent: Double,
    val planSessionFee: Double,
    val planStartHold: Double,
    // Incremental hold rules (e.g., Electrify America +$10 past $18/$28)
    val incrementalHoldStep: Double = 0.0,
    val incrementalThresholds: List<Double> = emptyList(),
    // Idle fees
    val idleFeePerMin: Double = 0.0,
    val idleGraceMinutes: Int = 10,
    val userHasActivePlan: Boolean = false,
    val notes: String = ""
)

@Serializable
data class CostBreakdown(
    val tierLabel: String,
    val estimatedEnergyCost: Double,
    val sessionFees: Double,
    val totalSessionCost: Double,
    val initialPreAuthHold: Double,
    val incrementalHoldsAdded: Double,
    val totalHoldDuringSession: Double,
    val minimumFundsToStart: Double,
    val monthlyPlanFee: Double
)

@Serializable
data class StopCostComparison(
    val withPlan: CostBreakdown,
    val withoutPlan: CostBreakdown,
    val savingsWithPlan: Double,
    val idleFeeSummary: String
)

@Serializable
enum class DesertSeverity {
    NONE,
    CAUTION,
    CRITICAL
}

@Serializable
data class ChargerDesertAlert(
    val severity: DesertSeverity,
    val legDistanceMiles: Double,
    val projectedArrivalSocPercent: Int,
    val recommendedDepartSocPercent: Int,
    val headline: String,
    val recommendation: String
)

@Serializable
data class PlannedChargingStop(
    val stopIndex: Int,
    val station: ChargingStation,
    val legDistanceFromPrevMiles: Double,
    val arrivalSocPercent: Int,
    val departSocPercent: Int,
    val energyAddedKwh: Double,
    val estimatedChargeMinutes: Int,
    val averageChargeKw: Double,
    val peakSessionKw: Double,
    val costComparison: StopCostComparison,
    val desertAlertAfterStop: ChargerDesertAlert? = null
)

@Serializable
data class TripCostSummary(
    val totalWithPlanCost: Double,
    val totalWithoutPlanCost: Double,
    val totalWithPlanPeakSingleHold: Double,
    val totalWithoutPlanPeakSingleHold: Double,
    val totalWithPlanCumulativeHolds: Double,
    val totalWithoutPlanCumulativeHolds: Double,
    val totalSavingsWithPlans: Double
)

@Serializable
data class PlannedTrip(
    val id: String = "active_trip",
    val updatedAtEpochMs: Long = 0L,
    val isSyncedToCar: Boolean = false,
    val vehicle: EvVehicle,
    val conditions: TripConditions,
    val route: RouteSummary,
    val rangeEstimate: RangeEstimate,
    val stops: List<PlannedChargingStop>,
    val finalArrivalSocPercent: Int,
    val totalChargingMinutes: Int,
    val totalTripMinutes: Int,
    val totalEnergyAddedKwh: Double,
    val desertAlerts: List<ChargerDesertAlert>,
    val costSummary: TripCostSummary
)
