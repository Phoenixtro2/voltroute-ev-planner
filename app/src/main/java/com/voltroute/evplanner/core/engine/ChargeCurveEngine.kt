package com.voltroute.evplanner.core.engine

import com.voltroute.evplanner.core.model.ChargeCurvePoint
import com.voltroute.evplanner.core.model.EvVehicle
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ChargeSessionEstimate(
    val startSocPercent: Int,
    val targetSocPercent: Int,
    val energyAddedKwh: Double,
    val durationMinutes: Int,
    val averagePowerKw: Double,
    val peakPowerKw: Double
)

/**
 * Integrates charging duration across a vehicle's piecewise-linear DCFC charge curve
 * in 1% SoC increments, accounting for charger power ceilings and battery pack taper.
 */
class ChargeCurveEngine {

    fun powerAtSoc(
        vehicle: EvVehicle,
        socPercent: Double,
        stationMaxKw: Double = Double.MAX_VALUE
    ): Double {
        val clampedSoc = socPercent.coerceIn(0.0, 100.0)
        val sorted = vehicle.chargeCurve.sortedBy { it.socPercent }
        if (sorted.isEmpty()) {
            return min(vehicle.peakDcfcKw, stationMaxKw).coerceAtLeast(3.0)
        }
        val rawVehicleKw = when {
            clampedSoc <= sorted.first().socPercent -> sorted.first().powerKw
            clampedSoc >= sorted.last().socPercent -> sorted.last().powerKw
            else -> {
                var interpolated = sorted.last().powerKw
                for (i in 0 until sorted.lastIndex) {
                    val a = sorted[i]
                    val b = sorted[i + 1]
                    if (clampedSoc >= a.socPercent && clampedSoc <= b.socPercent) {
                        val span = (b.socPercent - a.socPercent).coerceAtLeast(1)
                        val t = (clampedSoc - a.socPercent) / span.toDouble()
                        interpolated = a.powerKw + (b.powerKw - a.powerKw) * t
                        break
                    }
                }
                interpolated
            }
        }
        return min(min(rawVehicleKw, vehicle.peakDcfcKw), stationMaxKw).coerceAtLeast(3.0)
    }

    fun estimateChargeSession(
        vehicle: EvVehicle,
        startSocPercent: Int,
        targetSocPercent: Int,
        stationMaxKw: Double
    ): ChargeSessionEstimate {
        val start = startSocPercent.coerceIn(0, 100)
        val target = targetSocPercent.coerceIn(0, 100)
        if (target <= start) {
            return ChargeSessionEstimate(
                startSocPercent = start,
                targetSocPercent = target,
                energyAddedKwh = 0.0,
                durationMinutes = 0,
                averagePowerKw = 0.0,
                peakPowerKw = 0.0
            )
        }

        val kwhPerPercent = vehicle.batteryUsableKwh / 100.0
        var totalHours = 0.0
        var peakKw = 0.0
        val energyAdded = (target - start) * kwhPerPercent

        for (soc in start until target) {
            val midSoc = soc + 0.5
            val kw = powerAtSoc(vehicle, midSoc, stationMaxKw)
            peakKw = max(peakKw, kw)
            totalHours += kwhPerPercent / kw
        }

        val durationMinutes = max(1, (totalHours * 60.0).roundToInt())
        val avgKw = if (totalHours > 0.0) energyAdded / totalHours else 0.0

        return ChargeSessionEstimate(
            startSocPercent = start,
            targetSocPercent = target,
            energyAddedKwh = energyAdded,
            durationMinutes = durationMinutes,
            averagePowerKw = avgKw,
            peakPowerKw = peakKw
        )
    }

    fun sampledCurve(
        vehicle: EvVehicle,
        stationMaxKw: Double = vehicle.peakDcfcKw
    ): List<ChargeCurvePoint> {
        return (0..100 step 5).map { soc ->
            ChargeCurvePoint(soc, powerAtSoc(vehicle, soc.toDouble(), stationMaxKw))
        }
    }

    fun socNeededForMiles(
        miles: Double,
        conditionAdjustedRangeMiles: Double
    ): Int {
        if (miles <= 0.0 || conditionAdjustedRangeMiles <= 0.0) return 0
        return ceil((miles / conditionAdjustedRangeMiles) * 100.0).toInt()
    }
}
