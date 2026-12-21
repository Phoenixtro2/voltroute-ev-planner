package com.voltroute.evplanner.core.data.repo

import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.RouteWaypointWeather
import com.voltroute.evplanner.core.model.VerifiedLocation
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Abstraction over EV route calculation and weather/elevation enrichment.
 * Defaults to OSRM + Nominatim + Open-Meteo (zero paid API keys required),
 * with a clean drop-in implementation slot for Google Routes API.
 */
interface RoutingRepository {
    suspend fun computeRoute(
        originQuery: String,
        destinationQuery: String,
        fetchLiveWeather: Boolean = true,
        googleRoutesApiKey: String = ""
    ): RouteSummary

    /**
     * Routes directly between verified exact lat/lng coordinates without ever re-geocoding
     * raw address strings that could drift to an unintended city.
     */
    suspend fun computeRouteVerified(
        origin: VerifiedLocation,
        destination: VerifiedLocation,
        fetchLiveWeather: Boolean = true,
        googleRoutesApiKey: String = ""
    ): RouteSummary = computeRoute(
        originQuery = origin.formattedAddress,
        destinationQuery = destination.formattedAddress,
        fetchLiveWeather = fetchLiveWeather,
        googleRoutesApiKey = googleRoutesApiKey
    ).copy(
        originName = origin.shortCityState(),
        destinationName = destination.shortCityState(),
        origin = origin.toLatLng(),
        destination = destination.toLatLng(),
        verifiedOrigin = origin,
        verifiedDestination = destination
    )
}

@Serializable
private data class NominatimResult(
    val lat: String,
    val lon: String,
    @SerialName("display_name") val displayName: String = ""
)

@Serializable
private data class OsrmResponse(
    val routes: List<OsrmRoute> = emptyList()
)

@Serializable
private data class OsrmRoute(
    val distance: Double = 0.0,
    val duration: Double = 0.0,
    val geometry: OsrmGeometry = OsrmGeometry()
)

@Serializable
private data class OsrmGeometry(
    val coordinates: List<List<Double>> = emptyList()
)

@Serializable
private data class OpenMeteoResponse(
    val elevation: Double = 0.0,
    val current: OpenMeteoCurrent? = null
)

@Serializable
private data class OpenMeteoCurrent(
    @SerialName("temperature_2m") val temperatureF: Double = 68.0,
    @SerialName("wind_speed_10m") val windSpeedMph: Double = 0.0,
    @SerialName("wind_direction_10m") val windDirectionDeg: Double = 0.0,
    val precipitation: Double = 0.0,
    @SerialName("weather_code") val weatherCode: Int = 0
)

class OsrmRoutingRepository(
    private val httpClient: HttpClient
) : RoutingRepository {

    override suspend fun computeRoute(
        originQuery: String,
        destinationQuery: String,
        fetchLiveWeather: Boolean,
        googleRoutesApiKey: String
    ): RouteSummary {
        val (originLabel, originPt) = geocode(originQuery)
        val (destLabel, destPt) = geocode(destinationQuery)
        return computeBetweenPoints(
            originLabel = originLabel,
            originPt = originPt,
            destLabel = destLabel,
            destPt = destPt,
            fetchLiveWeather = fetchLiveWeather,
            googleRoutesApiKey = googleRoutesApiKey,
            verifiedOrigin = null,
            verifiedDestination = null
        )
    }

    override suspend fun computeRouteVerified(
        origin: VerifiedLocation,
        destination: VerifiedLocation,
        fetchLiveWeather: Boolean,
        googleRoutesApiKey: String
    ): RouteSummary {
        return computeBetweenPoints(
            originLabel = origin.shortCityState(),
            originPt = origin.toLatLng(),
            destLabel = destination.shortCityState(),
            destPt = destination.toLatLng(),
            fetchLiveWeather = fetchLiveWeather,
            googleRoutesApiKey = googleRoutesApiKey,
            verifiedOrigin = origin,
            verifiedDestination = destination
        )
    }

    private suspend fun computeBetweenPoints(
        originLabel: String,
        originPt: LatLngPoint,
        destLabel: String,
        destPt: LatLngPoint,
        fetchLiveWeather: Boolean,
        googleRoutesApiKey: String,
        verifiedOrigin: VerifiedLocation?,
        verifiedDestination: VerifiedLocation?
    ): RouteSummary {
        // Optional drop-in slot for Google Routes API v2 if the user configures an API key
        if (googleRoutesApiKey.isNotBlank()) {
            val googleRoute = runCatching {
                fetchGoogleRoute(originLabel, originPt, destLabel, destPt, googleRoutesApiKey)
            }.getOrNull()
            if (googleRoute != null) {
                return enrichWithWeather(
                    googleRoute.copy(verifiedOrigin = verifiedOrigin, verifiedDestination = verifiedDestination),
                    fetchLiveWeather
                )
            }
        }

        // Default keyless OSRM public router using exact lat,lng coordinates
        val osrmRoute = runCatching {
            val url = "https://router.project-osrm.org/route/v1/driving/" +
                "${originPt.lng},${originPt.lat};${destPt.lng},${destPt.lat}"
            val response: OsrmResponse = httpClient.get(url) {
                parameter("overview", "simplified")
                parameter("geometries", "geojson")
            }.body()
            val first = response.routes.firstOrNull()
            if (first != null && first.distance > 0.0) {
                val points = first.geometry.coordinates.mapNotNull { coords ->
                    if (coords.size >= 2) LatLngPoint(coords[1], coords[0]) else null
                }.ifEmpty { GeoMath.buildPolyline(originPt, destPt) }
                RouteSummary(
                    originName = originLabel,
                    destinationName = destLabel,
                    origin = originPt,
                    destination = destPt,
                    totalDistanceMiles = first.distance / 1609.344,
                    baseDriveDurationMinutes = (first.duration / 60.0).roundToInt().coerceAtLeast(10),
                    polyline = points,
                    elevationGainFeet = estimateBaselineElevationGain(originPt, destPt),
                    providerName = "OSRM Live",
                    verifiedOrigin = verifiedOrigin,
                    verifiedDestination = verifiedDestination
                )
            } else {
                null
            }
        }.getOrNull()

        val baseRoute = osrmRoute ?: buildOfflineFallbackRoute(originLabel, originPt, destLabel, destPt)
            .copy(verifiedOrigin = verifiedOrigin, verifiedDestination = verifiedDestination)
        return enrichWithWeather(baseRoute, fetchLiveWeather)
    }

    private suspend fun geocode(query: String): Pair<String, LatLngPoint> {
        CorridorStationCatalog.resolveKnownCity(query)?.let { return it }

        val live = runCatching {
            val results: List<NominatimResult> = httpClient.get("https://nominatim.openstreetmap.org/search") {
                parameter("q", query)
                parameter("format", "json")
                parameter("limit", "1")
                header("User-Agent", "VoltRouteEV/1.0 (Android)")
            }.body()
            val hit = results.firstOrNull()
            if (hit != null) {
                val shortName = hit.displayName.split(",").take(2).joinToString(",").ifBlank { query }
                shortName to LatLngPoint(hit.lat.toDouble(), hit.lon.toDouble())
            } else {
                null
            }
        }.getOrNull()

        return live ?: (query.ifBlank { "Chicago, IL" } to LatLngPoint(41.8781, -87.6298))
    }

    private suspend fun enrichWithWeather(
        route: RouteSummary,
        fetchLiveWeather: Boolean
    ): RouteSummary {
        if (!fetchLiveWeather || route.polyline.isEmpty()) return route

        val sampleFractions = listOf(0.0, 0.5, 1.0)
        val waypoints = sampleFractions.mapNotNull { frac ->
            val idx = (frac * route.polyline.lastIndex).roundToInt().coerceIn(0, route.polyline.lastIndex)
            val pt = route.polyline[idx]
            val mile = route.totalDistanceMiles * frac
            runCatching {
                val weather: OpenMeteoResponse = httpClient.get("https://api.open-meteo.com/v1/forecast") {
                    parameter("latitude", pt.lat)
                    parameter("longitude", pt.lng)
                    parameter("current", "temperature_2m,wind_speed_10m,wind_direction_10m,precipitation,weather_code")
                    parameter("temperature_unit", "fahrenheit")
                    parameter("wind_speed_unit", "mph")
                }.body()
                val cur = weather.current
                RouteWaypointWeather(
                    lat = pt.lat,
                    lng = pt.lng,
                    mileMarker = mile,
                    tempF = cur?.temperatureF ?: 68.0,
                    windSpeedMph = cur?.windSpeedMph ?: 5.0,
                    windDirectionDeg = cur?.windDirectionDeg ?: 0.0,
                    precipitationMmHr = cur?.precipitation ?: 0.0,
                    elevationFeet = weather.elevation * 3.28084,
                    weatherSummary = describeWmoCode(cur?.weatherCode ?: 0)
                )
            }.getOrNull()
        }

        if (waypoints.isEmpty()) return route

        // Sum positive elevation climbs across waypoints
        val elevGain = waypoints.zipWithNext { a, b ->
            (b.elevationFeet - a.elevationFeet).coerceAtLeast(0.0)
        }.sum().coerceAtLeast(route.elevationGainFeet * 0.5)

        return route.copy(
            elevationGainFeet = elevGain,
            waypointWeather = waypoints
        )
    }

    private suspend fun fetchGoogleRoute(
        originLabel: String,
        originPt: LatLngPoint,
        destLabel: String,
        destPt: LatLngPoint,
        apiKey: String
    ): RouteSummary? {
        @Serializable
        data class GoogleLatLng(val latitude: Double, val longitude: Double)
        @Serializable
        data class GoogleLocation(val latLng: GoogleLatLng)
        @Serializable
        data class GoogleWaypoint(val location: GoogleLocation)
        @Serializable
        data class GoogleRouteReq(
            val origin: GoogleWaypoint,
            val destination: GoogleWaypoint,
            val travelMode: String = "DRIVE"
        )
        @Serializable
        data class GoogleRouteItem(val distanceMeters: Double = 0.0, val duration: String = "0s")
        @Serializable
        data class GoogleRouteResp(val routes: List<GoogleRouteItem> = emptyList())

        val resp: GoogleRouteResp = httpClient.post("https://routes.googleapis.com/directions/v2:computeRoutes") {
            contentType(ContentType.Application.Json)
            header("X-Goog-Api-Key", apiKey)
            header("X-Goog-FieldMask", "routes.distanceMeters,routes.duration")
            setBody(
                GoogleRouteReq(
                    origin = GoogleWaypoint(GoogleLocation(GoogleLatLng(originPt.lat, originPt.lng))),
                    destination = GoogleWaypoint(GoogleLocation(GoogleLatLng(destPt.lat, destPt.lng)))
                )
            )
        }.body()

        val first = resp.routes.firstOrNull() ?: return null
        if (first.distanceMeters <= 0.0) return null
        val durationSec = first.duration.removeSuffix("s").toDoubleOrNull() ?: 0.0
        return RouteSummary(
            originName = originLabel,
            destinationName = destLabel,
            origin = originPt,
            destination = destPt,
            totalDistanceMiles = first.distanceMeters / 1609.344,
            baseDriveDurationMinutes = (durationSec / 60.0).roundToInt().coerceAtLeast(10),
            polyline = GeoMath.buildPolyline(originPt, destPt),
            elevationGainFeet = estimateBaselineElevationGain(originPt, destPt),
            providerName = "Google Routes API"
        )
    }

    private fun buildOfflineFallbackRoute(
        originLabel: String,
        originPt: LatLngPoint,
        destLabel: String,
        destPt: LatLngPoint
    ): RouteSummary {
        val straightMiles = GeoMath.haversineMiles(originPt, destPt)
        // Typical interstate highway circuity factor ~1.17x straight-line distance
        val roadMiles = (straightMiles * 1.17).coerceAtLeast(25.0)
        val durationMins = ((roadMiles / 66.0) * 60.0).roundToInt().coerceAtLeast(20)
        return RouteSummary(
            originName = originLabel,
            destinationName = destLabel,
            origin = originPt,
            destination = destPt,
            totalDistanceMiles = roadMiles,
            baseDriveDurationMinutes = durationMins,
            polyline = GeoMath.buildPolyline(originPt, destPt),
            elevationGainFeet = estimateBaselineElevationGain(originPt, destPt),
            providerName = "Offline Highway Model"
        )
    }

    private fun estimateBaselineElevationGain(origin: LatLngPoint, dest: LatLngPoint): Double {
        // Western / Mountain longitudes (-103..-118) tend to have larger highway climbs
        val avgLng = (origin.lng + dest.lng) / 2.0
        val dist = GeoMath.haversineMiles(origin, dest)
        val feetPer100Mi = when {
            avgLng in -118.0..-104.0 -> 1450.0
            abs(origin.lat - dest.lat) > 3.0 -> 650.0
            else -> 420.0
        }
        return (dist / 100.0) * feetPer100Mi
    }

    private fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2, 3 -> "Partly Cloudy"
        45, 48 -> "Fog"
        51, 53, 55, 61, 63, 65 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        95, 96, 99 -> "Storms"
        else -> "Fair"
    }
}
