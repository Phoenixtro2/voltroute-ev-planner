package com.voltroute.evplanner.core.data.repo

import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.ConnectorType
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Abstraction for fetching DC fast-charging stations along a route.
 * Wired to the NLR Alternative Fuel Stations API v1 (/nearby-route) with
 * automatic fallback to our curated US corridor catalog when offline or when no key is set.
 */
interface ChargerRepository {
    suspend fun findChargersAlongRoute(
        route: RouteSummary,
        nlrApiKey: String
    ): List<ChargingStation>
}

@Serializable
private data class NlrNearbyResponse(
    @SerialName("fuel_stations") val fuelStations: List<NlrFuelStation> = emptyList()
)

@Serializable
private data class NlrFuelStation(
    val id: Long = 0L,
    @SerialName("station_name") val stationName: String = "",
    @SerialName("ev_network") val evNetwork: String? = null,
    @SerialName("street_address") val streetAddress: String? = null,
    val city: String? = null,
    val state: String? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("ev_connector_types") val evConnectorTypes: List<String>? = null,
    @SerialName("ev_dc_fast_num") val evDcFastNum: Int? = null
)

class NlrChargerRepository(
    private val httpClient: HttpClient
) : ChargerRepository {

    override suspend fun findChargersAlongRoute(
        route: RouteSummary,
        nlrApiKey: String
    ): List<ChargingStation> {
        if (nlrApiKey.isNotBlank() && route.polyline.size >= 2) {
            val liveStations = runCatching {
                fetchFromNlrNearbyRoute(route, nlrApiKey)
            }.getOrNull()
            if (!liveStations.isNullOrEmpty()) {
                return liveStations
            }
        }
        return CorridorStationCatalog.findStationsAlongRoute(route)
    }

    private suspend fun fetchFromNlrNearbyRoute(
        route: RouteSummary,
        apiKey: String
    ): List<ChargingStation> {
        // Downsample polyline to <= 20 points for WKT LINESTRING query length safety
        val sampled = downsamplePolyline(route.polyline, maxPoints = 20)
        val linestring = sampled.joinToString(prefix = "LINESTRING(", postfix = ")", separator = ", ") { pt ->
            "${"%.4f".format(pt.lng)} ${"%.4f".format(pt.lat)}"
        }

        val response: NlrNearbyResponse = httpClient.get(
            "https://developer.nlr.gov/api/alt-fuel-stations/v1/nearby-route.json"
        ) {
            parameter("api_key", apiKey)
            parameter("route", linestring)
            parameter("distance", "5")
            parameter("fuel_type", "ELEC")
            parameter("ev_charging_level", "dc_fast")
            parameter("status", "E")
            parameter("limit", "60")
        }.body()

        return response.fuelStations.mapNotNull { raw ->
            val connectors = mapConnectors(raw.evConnectorTypes.orEmpty())
            if (connectors.isEmpty()) return@mapNotNull null
            val (networkId, networkLabel, estPowerKw) = normalizeNetwork(raw.evNetwork)
            val (mileAlong, detour) = GeoMath.projectOntoRoute(
                LatLngPoint(raw.latitude, raw.longitude),
                route.polyline,
                route.totalDistanceMiles
            )
            ChargingStation(
                id = "nlr_${raw.id}",
                name = raw.stationName.ifBlank { "$networkLabel DC Fast" },
                networkId = networkId,
                networkName = networkLabel,
                address = raw.streetAddress.orEmpty(),
                cityState = listOfNotNull(raw.city, raw.state).joinToString(", "),
                lat = raw.latitude,
                lng = raw.longitude,
                connectors = connectors,
                maxPowerKw = estPowerKw,
                stallCount = (raw.evDcFastNum ?: 2).coerceAtLeast(1),
                distanceAlongRouteMiles = mileAlong,
                detourMiles = detour,
                teslaNonTeslaCompatible = networkId == "tesla" && (raw.evDcFastNum ?: 0) >= 8,
                source = "NLR Live"
            )
        }.sortedBy { it.distanceAlongRouteMiles }
    }

    private fun mapConnectors(codes: List<String>): List<ConnectorType> {
        val result = mutableListOf<ConnectorType>()
        codes.forEach { code ->
            when (code.uppercase()) {
                "J1772COMBO", "CCS" -> result += ConnectorType.CCS1
                "TESLA", "NACS" -> result += ConnectorType.NACS
                "CHADEMO" -> result += ConnectorType.CHADEMO
            }
        }
        return result.distinct()
    }

    private fun normalizeNetwork(rawNetwork: String?): Triple<String, String, Double> {
        val n = rawNetwork.orEmpty().lowercase()
        return when {
            "electrify" in n -> Triple("electrify_america", "Electrify America", 350.0)
            "evgo" in n -> Triple("evgo", "EVgo", 200.0)
            "tesla" in n -> Triple("tesla", "Tesla Supercharger", 250.0)
            "chargepoint" in n -> Triple("chargepoint", "ChargePoint", 125.0)
            else -> Triple("chargepoint", rawNetwork?.takeIf { it.isNotBlank() } ?: "DC Fast Network", 150.0)
        }
    }

    private fun downsamplePolyline(points: List<LatLngPoint>, maxPoints: Int): List<LatLngPoint> {
        if (points.size <= maxPoints) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        return (0 until maxPoints).map { i ->
            points[(i * step).toInt().coerceIn(0, points.lastIndex)]
        }
    }
}
