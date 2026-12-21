package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.RangeEstimate
import com.voltroute.evplanner.core.model.TripConditions
import kotlin.math.max
import kotlin.math.pow

/**
 * Physics-informed EV range derating engine calculating real-world highway Wh/mi
 * and Condition-Adjusted Miles Per Charge from baseline EPA range, speed, ambient
 * temperature, HVAC load, wind, elevation gain, precipitation, and cargo drag.
 */
class RangeDeratingEngine {

    fun estimateRange(
        vehicle: EvVehicle,
        conditions: TripConditions,
        routeDistanceMiles: Double = 200.0
    ): RangeEstimate {
        val speedMph = conditions.highwaySpeedMph.coerceIn(35, 90).toDouble()
        val baselineWhMi = vehicle.baselineWhPerMile

        // 1. Speed aerodynamic drag factor (EPA baseline already accounts for vehicle Cd at ~60 mph)
        // Split consumption into ~45% rolling/drivetrain + ~55% aerodynamic drag
        val refSpeed = 60.0
        val effectiveAirSpeed = max(25.0, speedMph + conditions.headwindMph)
        val aeroRatioNoWind = (speedMph / refSpeed).pow(2.0)
        val aeroDragScale = (vehicle.dragCoefficient / 0.28).coerceIn(0.85, 1.25)
        val speedDelta = (aeroRatioNoWind - 1.0) * aeroDragScale
        val speedFactor = (1.0 + 0.55 * speedDelta).coerceIn(0.75, 1.65)

        // 2. Headwind/Tailwind isolated aerodynamic delta
        val aeroRatioWithWind = (effectiveAirSpeed / refSpeed).pow(2.0)
        val windDelta = 0.55 * (aeroRatioWithWind - aeroRatioNoWind) * aeroDragScale
        val windFactor = (1.0 + windDelta / speedFactor).coerceIn(0.75, 1.45)

        // 3. Ambient temperature (cold battery internal resistance / denser air) + HVAC draw
        val tempPenalty = when {
            conditions.ambientTempF < 15.0 -> 0.22
            conditions.ambientTempF < 32.0 -> 0.14 + (32.0 - conditions.ambientTempF) * 0.0047
            conditions.ambientTempF < 50.0 -> 0.05 + (50.0 - conditions.ambientTempF) * 0.005
            conditions.ambientTempF < 65.0 -> (65.0 - conditions.ambientTempF) * 0.0033
            conditions.ambientTempF > 95.0 -> 0.06
            conditions.ambientTempF > 85.0 -> (conditions.ambientTempF - 85.0) * 0.006
            else -> 0.0
        }
        val heatPumpMultiplier = if (vehicle.hasHeatPump && conditions.hvacMode.extraKwDraw >= 3.0) 0.62 else 1.0
        val hvacWhPerMile = (conditions.hvacMode.extraKwDraw * heatPumpMultiplier * 1000.0) / speedMph
        val tempAndHvacFactor = (1.0 + tempPenalty + (hvacWhPerMile / baselineWhMi)).coerceIn(1.0, 1.65)

        // 4. Elevation gain factor (~1.65 kWh net per 1,000 ft climbed for ~1,850 kg EV after regen)
        val distanceSafe = routeDistanceMiles.coerceAtLeast(25.0)
        val netElevationKwh = (conditions.elevationGainFeet.coerceAtLeast(0.0) / 1000.0) * 1.65
        val elevationWhPerMile = (netElevationKwh * 1000.0) / distanceSafe
        val elevationFactor = (1.0 + elevationWhPerMile / baselineWhMi).coerceIn(1.0, 1.40)

        // 5. Roof/cargo drag penalty
        val cargoFactor = conditions.cargoLoad.dragPenaltyFactor

        // 6. Wet road / rain / snow rolling resistance penalty
        val precipitationFactor = when {
            conditions.precipitationMmHr >= 6.0 -> 1.09
            conditions.precipitationMmHr >= 1.5 -> 1.05
            conditions.precipitationMmHr > 0.1 -> 1.02
            else -> 1.0
        }

        val combinedFactor = (speedFactor * windFactor * tempAndHvacFactor * elevationFactor * cargoFactor * precipitationFactor)
            .coerceIn(0.68, 2.40)

        val adjustedWhMi = baselineWhMi * combinedFactor
        val adjustedMiles = (vehicle.batteryUsableKwh * 1000.0) / adjustedWhMi
        val adjustedMilesPerKwh = 1000.0 / adjustedWhMi

        return RangeEstimate(
            baselineEpaMiles = vehicle.epaRangeMiles,
            conditionAdjustedMiles = adjustedMiles,
            adjustedWhPerMile = adjustedWhMi,
            adjustedMilesPerKwh = adjustedMilesPerKwh,
            speedFactor = speedFactor,
            tempAndHvacFactor = tempAndHvacFactor,
            windFactor = windFactor,
            elevationFactor = elevationFactor,
            cargoFactor = cargoFactor,
            precipitationFactor = precipitationFactor
        )
    }
}
