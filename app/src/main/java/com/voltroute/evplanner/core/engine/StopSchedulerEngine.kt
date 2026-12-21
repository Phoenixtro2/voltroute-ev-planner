package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.model.ChargerDesertAlert
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.DesertSeverity
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedChargingStop
import com.voltroute.evplanner.core.model.PlannedTrip
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Schedules DC fast-charging stops along a route, respects vehicle connector & NACS adapter
 * compatibility, integrates vehicle-specific charge curves, evaluates side-by-side costs &
 * pre-authorization holds, and flags Charger Desert Warnings when legs exceed 65 miles or
 * threaten to drop below 15% arrival SoC.
 */
class StopSchedulerEngine(
    private val chargeCurveEngine: ChargeCurveEngine = ChargeCurveEngine(),
    private val rangeDeratingEngine: RangeDeratingEngine = RangeDeratingEngine(),
    private val preChargeCostEngine: PreChargeCostEngine = PreChargeCostEngine()
) {

    companion object {
        const val DESERT_DISTANCE_THRESHOLD_MILES = 65.0
        const val DESERT_LOW_SOC_THRESHOLD_PERCENT = 15
        const val MAX_RECOMMENDED_CHARGE_SOC = 95
        const val DEFAULT_OPTIMAL_CHARGE_CAP = 80
    }

    fun planTrip(
        vehicle: EvVehicle,
        conditions: TripConditions,
        route: RouteSummary,
        candidateStations: List<ChargingStation>,
        networkRules: List<NetworkPricingRule>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): PlannedTrip {
        val rangeEst = rangeDeratingEngine.estimateRange(
            vehicle = vehicle,
            conditions = conditions,
            routeDistanceMiles = route.totalDistanceMiles
        )
        val fullRangeMiles = rangeEst.conditionAdjustedMiles.coerceAtLeast(35.0)
        val minBuffer = conditions.minArrivalBufferPercent.coerceIn(5, 35)
        val startSoc = conditions.startSocPercent.coerceIn(10, 100)

        val compatibleStations = candidateStations
            .filter { it.isCompatibleWith(vehicle, conditions.hasNacsAdapter) }
            .filter { it.distanceAlongRouteMiles > 8.0 && it.distanceAlongRouteMiles < route.totalDistanceMiles - 5.0 }
            .sortedBy { it.distanceAlongRouteMiles }

        val ruleMap = networkRules.associateBy { it.networkId }
        val fallbackRule = ruleMap["chargepoint"] ?: SeedCatalog.defaultNetworkRules.last()

        val stops = mutableListOf<PlannedChargingStop>()
        val desertAlerts = mutableListOf<ChargerDesertAlert>()

        var currentMile = 0.0
        var currentSoc = startSoc.toDouble()
        val totalMiles = route.totalDistanceMiles.coerceAtLeast(1.0)

        var safetyCounter = 0
        while (safetyCounter < 24) {
            safetyCounter++
            val remainingMiles = totalMiles - currentMile
            val socNeededToDestination = (remainingMiles / fullRangeMiles) * 100.0
            val projectedDestSoc = currentSoc - socNeededToDestination

            // Can we reach destination directly with required arrival buffer?
            if (projectedDestSoc >= minBuffer) {
                // Still check if this final stretch is a charger desert (>65 mi with low arrival margin)
                if (remainingMiles > DESERT_DISTANCE_THRESHOLD_MILES &&
                    projectedDestSoc < DESERT_LOW_SOC_THRESHOLD_PERCENT + 5 &&
                    stops.isNotEmpty()
                ) {
                    val recommendedTarget = min(
                        MAX_RECOMMENDED_CHARGE_SOC,
                        ceil(socNeededToDestination + max(minBuffer, 20)).toInt()
                    )
                    val alert = ChargerDesertAlert(
                        severity = if (projectedDestSoc < DESERT_LOW_SOC_THRESHOLD_PERCENT) {
                            DesertSeverity.CRITICAL
                        } else {
                            DesertSeverity.CAUTION
                        },
                        legDistanceMiles = remainingMiles,
                        projectedArrivalSocPercent = projectedDestSoc.roundToInt(),
                        recommendedDepartSocPercent = recommendedTarget,
                        headline = "Charger Desert Ahead (${remainingMiles.roundToInt()} mi to destination)",
                        recommendation = "Charge to at least $recommendedTarget% before leaving ${stops.last().station.name} to maintain a safe arrival reserve."
                    )
                    desertAlerts += alert
                    stops[stops.lastIndex] = stops.last().copy(desertAlertAfterStop = alert)
                }
                break
            }

            // Maximum distance we can travel from currentMile before hitting minBuffer (or emergency 5% floor)
            val usableSocToBuffer = (currentSoc - minBuffer).coerceAtLeast(0.0)
            val maxReachWithBuffer = currentMile + (usableSocToBuffer / 100.0) * fullRangeMiles
            val maxReachEmergency = currentMile + ((currentSoc - 5.0).coerceAtLeast(0.0) / 100.0) * fullRangeMiles

            val reachableWithBuffer = compatibleStations.filter {
                it.distanceAlongRouteMiles > currentMile + 10.0 &&
                    it.distanceAlongRouteMiles <= maxReachWithBuffer
            }

            val chosenStation = when {
                reachableWithBuffer.isNotEmpty() -> {
                    // Prefer stations in the outer 45% of comfortable range with higher kW & more stalls
                    val minPreferredMile = currentMile + (maxReachWithBuffer - currentMile) * 0.55
                    val idealPool = reachableWithBuffer.filter { it.distanceAlongRouteMiles >= minPreferredMile }
                        .ifEmpty { reachableWithBuffer }
                    idealPool.maxByOrNull { station ->
                        val progressScore = station.distanceAlongRouteMiles * 0.6
                        val powerScore = min(station.maxPowerKw, vehicle.peakDcfcKw) * 0.35
                        val stallScore = min(station.stallCount, 12) * 1.5
                        val detourPenalty = station.detourMiles * 12.0
                        progressScore + powerScore + stallScore - detourPenalty
                    }!!
                }
                else -> {
                    // Check if any station is reachable dipping below minBuffer (triggers desert alert)
                    val reachableEmergency = compatibleStations.filter {
                        it.distanceAlongRouteMiles > currentMile + 10.0 &&
                            it.distanceAlongRouteMiles <= maxReachEmergency
                    }
                    if (reachableEmergency.isNotEmpty()) {
                        reachableEmergency.maxByOrNull { it.distanceAlongRouteMiles }!!
                    } else {
                        // Nearest forward station even if unreachable -> flag critical charger desert and stop planning loop
                        val nextForward = compatibleStations.firstOrNull { it.distanceAlongRouteMiles > currentMile + 5.0 }
                        val legDist = (nextForward?.distanceAlongRouteMiles ?: totalMiles) - currentMile
                        val projArrival = (currentSoc - (legDist / fullRangeMiles) * 100.0).roundToInt()
                        val recTarget = min(
                            MAX_RECOMMENDED_CHARGE_SOC,
                            ceil((legDist / fullRangeMiles) * 100.0 + max(minBuffer, 18)).toInt()
                        )
                        val criticalAlert = ChargerDesertAlert(
                            severity = DesertSeverity.CRITICAL,
                            legDistanceMiles = legDist,
                            projectedArrivalSocPercent = projArrival,
                            recommendedDepartSocPercent = recTarget,
                            headline = "Critical Charger Desert (${legDist.roundToInt()} mi gap)",
                            recommendation = if (stops.isNotEmpty()) {
                                "Next compatible DCFC is ${legDist.roundToInt()} mi away (projected ${projArrival}% SoC). Charge to $recTarget% at ${stops.last().station.name} or reduce highway speed."
                            } else {
                                "Next compatible DCFC is ${legDist.roundToInt()} mi away (projected ${projArrival}% SoC). Start at $recTarget%+, enable NACS adapter if available, or slow down."
                            }
                        )
                        desertAlerts += criticalAlert
                        if (stops.isNotEmpty()) {
                            stops[stops.lastIndex] = stops.last().copy(desertAlertAfterStop = criticalAlert)
                        }
                        break
                    }
                }
            }

            val legDistance = chosenStation.distanceAlongRouteMiles - currentMile
            val arrivalSocExact = (currentSoc - (legDistance / fullRangeMiles) * 100.0).coerceIn(0.0, 100.0)
            val arrivalSoc = arrivalSocExact.roundToInt()

            // Determine next anchor distance after chosenStation (either next station or destination)
            val milesLeftAfterStop = totalMiles - chosenStation.distanceAlongRouteMiles
            val nextStationAfter = compatibleStations.firstOrNull {
                it.distanceAlongRouteMiles > chosenStation.distanceAlongRouteMiles + 10.0
            }
            val gapToNextCompatible = (nextStationAfter?.distanceAlongRouteMiles ?: totalMiles) - chosenStation.distanceAlongRouteMiles
            val socNeededForRemaining = (milesLeftAfterStop / fullRangeMiles) * 100.0
            val socNeededToNextStation = (gapToNextCompatible / fullRangeMiles) * 100.0

            val isDesertAhead = gapToNextCompatible > DESERT_DISTANCE_THRESHOLD_MILES ||
                (DEFAULT_OPTIMAL_CHARGE_CAP - socNeededToNextStation) < DESERT_LOW_SOC_THRESHOLD_PERCENT

            // Optimal departure target:
            // - If we can reach final destination in one charge <= 85%, charge just enough (+buffer + 3% margin)
            // - If next compatible station requires > 80% (charger desert), boost target up to 95%
            // - Otherwise target sweet spot (75-80%, or 70% for Bolt EUV if plenty of chargers ahead)
            val directToDestTarget = ceil(socNeededForRemaining + minBuffer + 3.0).toInt()
            val reachNextTarget = ceil(socNeededToNextStation + max(minBuffer, DESERT_LOW_SOC_THRESHOLD_PERCENT) + 5.0).toInt()
            val rawTargetSoc = when {
                directToDestTarget <= 85 -> directToDestTarget
                reachNextTarget > DEFAULT_OPTIMAL_CHARGE_CAP -> min(MAX_RECOMMENDED_CHARGE_SOC, reachNextTarget)
                vehicle.peakDcfcKw <= 65.0 && reachNextTarget <= 72 -> 75
                else -> DEFAULT_OPTIMAL_CHARGE_CAP
            }.coerceIn(max(arrivalSoc + 10, minBuffer + 10), MAX_RECOMMENDED_CHARGE_SOC)

            // Check if arriving at THIS station itself triggered a desert warning from previous point
            if (legDistance > DESERT_DISTANCE_THRESHOLD_MILES &&
                (arrivalSoc < DESERT_LOW_SOC_THRESHOLD_PERCENT || (stops.isNotEmpty() && legDistance > 110.0))
            ) {
                val recPrevTarget = min(
                    MAX_RECOMMENDED_CHARGE_SOC,
                    ceil((legDistance / fullRangeMiles) * 100.0 + max(minBuffer, 18)).toInt()
                )
                val alert = ChargerDesertAlert(
                    severity = if (arrivalSoc < DESERT_LOW_SOC_THRESHOLD_PERCENT) {
                        DesertSeverity.CRITICAL
                    } else {
                        DesertSeverity.CAUTION
                    },
                    legDistanceMiles = legDistance,
                    projectedArrivalSocPercent = arrivalSoc,
                    recommendedDepartSocPercent = recPrevTarget,
                    headline = "Charger Desert Leg (${legDistance.roundToInt()} mi, ${arrivalSoc}% arrival)",
                    recommendation = if (stops.isNotEmpty()) {
                        "Increase charge target at ${stops.last().station.name} to $recPrevTarget% before entering this ${legDistance.roundToInt()} mi stretch."
                    } else {
                        "Long ${legDistance.roundToInt()} mi opening leg leaves ${arrivalSoc}% SoC. Depart with at least $recPrevTarget% SoC."
                    }
                )
                desertAlerts += alert
                if (stops.isNotEmpty()) {
                    stops[stops.lastIndex] = stops.last().copy(desertAlertAfterStop = alert)
                }
            }

            // Also warn proactively if the leg LEAVING this station is a >65 mi charger desert
            var postStopAlert: ChargerDesertAlert? = null
            if (isDesertAhead && gapToNextCompatible > DESERT_DISTANCE_THRESHOLD_MILES) {
                val projNextArrival = (rawTargetSoc - socNeededToNextStation).roundToInt()
                if (projNextArrival < DESERT_LOW_SOC_THRESHOLD_PERCENT || gapToNextCompatible >= 85.0) {
                    val recHigherTarget = min(
                        MAX_RECOMMENDED_CHARGE_SOC,
                        max(rawTargetSoc, ceil(socNeededToNextStation + 20.0).toInt())
                    )
                    postStopAlert = ChargerDesertAlert(
                        severity = if (projNextArrival < DESERT_LOW_SOC_THRESHOLD_PERCENT) {
                            DesertSeverity.CRITICAL
                        } else {
                            DesertSeverity.CAUTION
                        },
                        legDistanceMiles = gapToNextCompatible,
                        projectedArrivalSocPercent = projNextArrival,
                        recommendedDepartSocPercent = recHigherTarget,
                        headline = "Charger Desert Ahead (${gapToNextCompatible.roundToInt()} mi to next DCFC)",
                        recommendation = "Charge to $recHigherTarget% before leaving ${chosenStation.name} (next compatible DCFC is ${gapToNextCompatible.roundToInt()} mi away)."
                    )
                    desertAlerts += postStopAlert
                }
            }

            val departSoc = if (postStopAlert != null) {
                max(rawTargetSoc, postStopAlert.recommendedDepartSocPercent)
            } else {
                rawTargetSoc
            }.coerceIn(arrivalSoc, MAX_RECOMMENDED_CHARGE_SOC)

            val session = chargeCurveEngine.estimateChargeSession(
                vehicle = vehicle,
                startSocPercent = arrivalSoc,
                targetSocPercent = departSoc,
                stationMaxKw = chosenStation.maxPowerKw
            )
            val rule = ruleMap[chosenStation.networkId] ?: fallbackRule
            val costComparison = preChargeCostEngine.calculateStopCost(
                energyKwh = session.energyAddedKwh,
                rule = rule
            )

            stops += PlannedChargingStop(
                stopIndex = stops.size + 1,
                station = chosenStation,
                legDistanceFromPrevMiles = legDistance,
                arrivalSocPercent = arrivalSoc,
                departSocPercent = departSoc,
                energyAddedKwh = session.energyAddedKwh,
                estimatedChargeMinutes = session.durationMinutes,
                averageChargeKw = session.averagePowerKw,
                peakSessionKw = session.peakPowerKw,
                costComparison = costComparison,
                desertAlertAfterStop = postStopAlert
            )

            currentMile = chosenStation.distanceAlongRouteMiles
            currentSoc = departSoc.toDouble()
        }

        val finalLegMiles = (totalMiles - currentMile).coerceAtLeast(0.0)
        val finalArrivalSoc = (currentSoc - (finalLegMiles / fullRangeMiles) * 100.0).roundToInt().coerceIn(0, 100)
        val totalChargingMins = stops.sumOf { it.estimatedChargeMinutes }
        val totalEnergyKwh = stops.sumOf { it.energyAddedKwh }
        val adjustedDriveMinutes = ((totalMiles / conditions.highwaySpeedMph.coerceIn(45, 85).toDouble()) * 60.0)
            .roundToInt()
            .coerceAtLeast(route.baseDriveDurationMinutes)

        return PlannedTrip(
            id = "active_trip",
            updatedAtEpochMs = nowEpochMs,
            isSyncedToCar = false,
            vehicle = vehicle,
            conditions = conditions,
            route = route,
            rangeEstimate = rangeEst,
            stops = stops,
            finalArrivalSocPercent = finalArrivalSoc,
            totalChargingMinutes = totalChargingMins,
            totalTripMinutes = adjustedDriveMinutes + totalChargingMins,
            totalEnergyAddedKwh = totalEnergyKwh,
            desertAlerts = desertAlerts.distinctBy { "${it.headline}_${it.recommendedDepartSocPercent}" },
            costSummary = preChargeCostEngine.summarizeTripCosts(stops)
        )
    }
}
