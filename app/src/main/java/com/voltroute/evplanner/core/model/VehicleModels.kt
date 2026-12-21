package com.voltroute.evplanner.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ConnectorType(val displayName: String) {
    CCS1("CCS1"),
    NACS("NACS"),
    CHADEMO("CHAdeMO")
}

@Serializable
data class ChargeCurvePoint(
    val socPercent: Int,
    val powerKw: Double
)

@Serializable
data class EvVehicle(
    val id: String,
    val year: Int,
    val make: String,
    val model: String,
    val batteryGrossKwh: Double,
    val batteryUsableKwh: Double,
    val packVoltageV: Int,
    val nativeConnector: ConnectorType,
    val epaRangeMiles: Double,
    val peakDcfcKw: Double,
    val dragCoefficient: Double = 0.29,
    val hasHeatPump: Boolean = false,
    val isCustom: Boolean = false,
    val notes: String = "",
    val chargeCurve: List<ChargeCurvePoint>
) {
    val displayName: String get() = "$year $make $model"
    val baselineWhPerMile: Double get() = (batteryUsableKwh * 1000.0) / epaRangeMiles.coerceAtLeast(1.0)
    val baselineMilesPerKwh: Double get() = epaRangeMiles / batteryUsableKwh.coerceAtLeast(1.0)
}

@Serializable
enum class HvacMode(val displayName: String, val extraKwDraw: Double) {
    OFF("Off", 0.0),
    AC("A/C", 1.3),
    HEAT("Heat", 3.2),
    HEAVY_HEAT("Winter Heat", 5.2)
}

@Serializable
enum class CargoLoad(val displayName: String, val dragPenaltyFactor: Double) {
    NONE("None", 1.0),
    ROOF_BOX("Roof Box", 1.16),
    BIKE_RACK("Bike Rack", 1.12),
    TRAILER("Light Trailer", 1.38)
}

@Serializable
data class TripConditions(
    val startSocPercent: Int = 90,
    val minArrivalBufferPercent: Int = 15,
    val highwaySpeedMph: Int = 70,
    val hvacMode: HvacMode = HvacMode.OFF,
    val ambientTempF: Double = 68.0,
    val headwindMph: Double = 0.0,
    val elevationGainFeet: Double = 0.0,
    val precipitationMmHr: Double = 0.0,
    val cargoLoad: CargoLoad = CargoLoad.NONE,
    val useLiveWeather: Boolean = true,
    val hasNacsAdapter: Boolean = false
)

@Serializable
data class RangeEstimate(
    val baselineEpaMiles: Double,
    val conditionAdjustedMiles: Double,
    val adjustedWhPerMile: Double,
    val adjustedMilesPerKwh: Double,
    val speedFactor: Double,
    val tempAndHvacFactor: Double,
    val windFactor: Double,
    val elevationFactor: Double,
    val cargoFactor: Double,
    val precipitationFactor: Double
)
