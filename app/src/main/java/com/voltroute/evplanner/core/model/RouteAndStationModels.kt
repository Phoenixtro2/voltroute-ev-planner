package com.voltroute.evplanner.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LatLngPoint(
    val lat: Double,
    val lng: Double
)

@Serializable
data class RouteWaypointWeather(
    val lat: Double,
    val lng: Double,
    val mileMarker: Double,
    val tempF: Double,
    val windSpeedMph: Double,
    val windDirectionDeg: Double,
    val precipitationMmHr: Double,
    val elevationFeet: Double,
    val weatherSummary: String
)

@Serializable
data class RouteSummary(
    val originName: String,
    val destinationName: String,
    val origin: LatLngPoint,
    val destination: LatLngPoint,
    val totalDistanceMiles: Double,
    val baseDriveDurationMinutes: Int,
    val polyline: List<LatLngPoint>,
    val elevationGainFeet: Double,
    val providerName: String,
    val waypointWeather: List<RouteWaypointWeather> = emptyList(),
    val verifiedOrigin: VerifiedLocation? = null,
    val verifiedDestination: VerifiedLocation? = null
)

@Serializable
data class ChargingStation(
    val id: String,
    val name: String,
    val networkId: String,
    val networkName: String,
    val address: String,
    val cityState: String,
    val lat: Double,
    val lng: Double,
    val connectors: List<ConnectorType>,
    val maxPowerKw: Double,
    val stallCount: Int,
    val distanceAlongRouteMiles: Double,
    val detourMiles: Double = 0.0,
    val teslaNonTeslaCompatible: Boolean = false,
    val source: String = "NLR"
) {
    fun isCompatibleWith(vehicle: EvVehicle, hasNacsAdapter: Boolean): Boolean {
        val nativeMatch = connectors.contains(vehicle.nativeConnector)
        if (nativeMatch) return true
        if (!hasNacsAdapter) return false
        return when (vehicle.nativeConnector) {
            ConnectorType.CCS1 -> connectors.contains(ConnectorType.NACS) &&
                (networkId != "tesla" || teslaNonTeslaCompatible)
            ConnectorType.NACS -> connectors.contains(ConnectorType.CCS1)
            ConnectorType.CHADEMO -> false
        }
    }
}
