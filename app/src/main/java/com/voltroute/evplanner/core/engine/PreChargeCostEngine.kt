package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.model.CostBreakdown
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedChargingStop
import com.voltroute.evplanner.core.model.StopCostComparison
import com.voltroute.evplanner.core.model.TripCostSummary
import kotlin.math.max
import kotlin.math.round

/**
 * Calculates side-by-side charging session costs, pre-authorization holds, incremental holds,
 * and minimum funds required to start a DCFC session (With Plan vs. Without Plan).
 */
class PreChargeCostEngine {

    fun calculateStopCost(
        energyKwh: Double,
        rule: NetworkPricingRule,
        useCreditCardStartForGuest: Boolean = false
    ): StopCostComparison {
        val kwh = energyKwh.coerceAtLeast(0.0)

        // Without Plan (Guest / Pay-As-You-Go)
        val guestEnergyCost = roundCents(kwh * rule.guestRatePerKwh)
        val guestFees = roundCents(
            if (useCreditCardStartForGuest && rule.guestCreditCardStartFee > 0.0) {
                rule.guestCreditCardStartFee
            } else {
                rule.guestSessionFee
            }
        )
        val guestTotalCost = roundCents(guestEnergyCost + guestFees)
        val guestInitHold = roundCents(rule.guestPreAuthHold)
        val guestMinStart = max(guestInitHold, guestTotalCost.coerceAtMost(guestInitHold).takeIf { guestInitHold > 0.0 } ?: guestTotalCost)
        val guestTotalHold = max(guestInitHold, guestTotalCost)

        val withoutPlan = CostBreakdown(
            tierLabel = rule.guestTierName,
            estimatedEnergyCost = guestEnergyCost,
            sessionFees = guestFees,
            totalSessionCost = guestTotalCost,
            initialPreAuthHold = guestInitHold,
            incrementalHoldsAdded = 0.0,
            totalHoldDuringSession = roundCents(guestTotalHold),
            minimumFundsToStart = roundCents(if (guestInitHold > 0.0) guestInitHold else guestTotalCost),
            monthlyPlanFee = 0.0
        )

        // With Plan (Membership / App Pass)
        val planEnergyCost = roundCents(kwh * rule.planRatePerKwh)
        val planFees = roundCents(rule.planSessionFee)
        val planTotalCost = roundCents(planEnergyCost + planFees)
        val planInitHold = roundCents(rule.planStartHold)
        val triggeredIncrements = if (rule.incrementalHoldStep > 0.0) {
            rule.incrementalThresholds.count { threshold -> planTotalCost > threshold }
        } else {
            0
        }
        val incrementalAdded = roundCents(triggeredIncrements * rule.incrementalHoldStep)
        val planTotalHold = roundCents(max(planInitHold + incrementalAdded, planTotalCost))
        val planMinStart = roundCents(if (planInitHold > 0.0) planInitHold else planTotalCost)

        val withPlan = CostBreakdown(
            tierLabel = rule.planTierName,
            estimatedEnergyCost = planEnergyCost,
            sessionFees = planFees,
            totalSessionCost = planTotalCost,
            initialPreAuthHold = planInitHold,
            incrementalHoldsAdded = incrementalAdded,
            totalHoldDuringSession = planTotalHold,
            minimumFundsToStart = planMinStart,
            monthlyPlanFee = rule.planMonthlyFee
        )

        val savings = roundCents(max(0.0, withoutPlan.totalSessionCost - withPlan.totalSessionCost))
        val idleSummary = if (rule.idleFeePerMin > 0.0) {
            "$${"%.2f".format(rule.idleFeePerMin)}/min after ${rule.idleGraceMinutes} min grace"
        } else {
            "No idle fee listed"
        }

        return StopCostComparison(
            withPlan = withPlan,
            withoutPlan = withoutPlan,
            savingsWithPlan = savings,
            idleFeeSummary = idleSummary
        )
    }

    fun summarizeTripCosts(stops: List<PlannedChargingStop>): TripCostSummary {
        if (stops.isEmpty()) {
            return TripCostSummary(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        }
        val totalWithPlan = roundCents(stops.sumOf { it.costComparison.withPlan.totalSessionCost })
        val totalWithoutPlan = roundCents(stops.sumOf { it.costComparison.withoutPlan.totalSessionCost })
        val peakWithPlanHold = roundCents(stops.maxOf { it.costComparison.withPlan.totalHoldDuringSession })
        val peakWithoutPlanHold = roundCents(stops.maxOf { it.costComparison.withoutPlan.totalHoldDuringSession })
        val cumulativeWithPlanHolds = roundCents(stops.sumOf { it.costComparison.withPlan.totalHoldDuringSession })
        val cumulativeWithoutPlanHolds = roundCents(stops.sumOf { it.costComparison.withoutPlan.totalHoldDuringSession })
        val savings = roundCents(max(0.0, totalWithoutPlan - totalWithPlan))

        return TripCostSummary(
            totalWithPlanCost = totalWithPlan,
            totalWithoutPlanCost = totalWithoutPlan,
            totalWithPlanPeakSingleHold = peakWithPlanHold,
            totalWithoutPlanPeakSingleHold = peakWithoutPlanHold,
            totalWithPlanCumulativeHolds = cumulativeWithPlanHolds,
            totalWithoutPlanCumulativeHolds = cumulativeWithoutPlanHolds,
            totalSavingsWithPlans = savings
        )
    }

    private fun roundCents(value: Double): Double = round(value * 100.0) / 100.0
}
