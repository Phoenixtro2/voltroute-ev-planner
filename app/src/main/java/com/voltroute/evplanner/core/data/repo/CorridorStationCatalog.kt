package com.voltroute.evplanner.core.data.repo

import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.ConnectorType
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import kotlin.math.roundToInt

data class CorridorPreset(
    val title: String,
    val subtitle: String,
    val origin: String,
    val destination: String
)

/**
 * Curated database of real US interstate fast-charging corridors and city coordinates.
 * Used when no NLR API key is configured or when the device is offline, and merged
 * cleanly with live NLR results when online.
 */
object CorridorStationCatalog {

    val featuredPresets: List<CorridorPreset> = listOf(
        CorridorPreset(
            title = "Chicago -> Minneapolis",
            subtitle = "I-90 / I-94 Midwest Corridor (~410 mi)",
            origin = "Chicago, IL",
            destination = "Minneapolis, MN"
        ),
        CorridorPreset(
            title = "Sioux Falls -> Rapid City",
            subtitle = "I-90 South Dakota Charger Desert (~348 mi)",
            origin = "Sioux Falls, SD",
            destination = "Rapid City, SD"
        ),
        CorridorPreset(
            title = "Los Angeles -> Las Vegas",
            subtitle = "I-15 Mojave Climb (~270 mi)",
            origin = "Los Angeles, CA",
            destination = "Las Vegas, NV"
        ),
        CorridorPreset(
            title = "Denver -> Salt Lake City",
            subtitle = "I-80 Wyoming Mountain & Wind (~521 mi)",
            origin = "Denver, CO",
            destination = "Salt Lake City, UT"
        ),
        CorridorPreset(
            title = "Seattle -> Portland",
            subtitle = "I-5 Pacific Northwest (~175 mi)",
            origin = "Seattle, WA",
            destination = "Portland, OR"
        )
    )

    val knownCities: Map<String, Pair<String, LatLngPoint>> = mapOf(
        "chicago" to ("Chicago, IL" to LatLngPoint(41.8781, -87.6298)),
        "minneapolis" to ("Minneapolis, MN" to LatLngPoint(44.9778, -93.2650)),
        "madison" to ("Madison, WI" to LatLngPoint(43.0731, -89.4012)),
        "milwaukee" to ("Milwaukee, WI" to LatLngPoint(43.0389, -87.9065)),
        "sioux falls" to ("Sioux Falls, SD" to LatLngPoint(43.5446, -96.7311)),
        "rapid city" to ("Rapid City, SD" to LatLngPoint(44.0805, -103.2310)),
        "los angeles" to ("Los Angeles, CA" to LatLngPoint(34.0522, -118.2437)),
        "las vegas" to ("Las Vegas, NV" to LatLngPoint(36.1699, -115.1398)),
        "san francisco" to ("San Francisco, CA" to LatLngPoint(37.7749, -122.4194)),
        "denver" to ("Denver, CO" to LatLngPoint(39.7392, -104.9903)),
        "salt lake city" to ("Salt Lake City, UT" to LatLngPoint(40.7608, -111.8910)),
        "seattle" to ("Seattle, WA" to LatLngPoint(47.6062, -122.3321)),
        "portland" to ("Portland, OR" to LatLngPoint(45.5152, -122.6784)),
        "new york" to ("New York, NY" to LatLngPoint(40.7128, -74.0060)),
        "boston" to ("Boston, MA" to LatLngPoint(42.3601, -71.0589)),
        "washington" to ("Washington, DC" to LatLngPoint(38.9072, -77.0369)),
        "austin" to ("Austin, TX" to LatLngPoint(30.2672, -97.7431)),
        "dallas" to ("Dallas, TX" to LatLngPoint(32.7767, -96.7970)),
        "houston" to ("Houston, TX" to LatLngPoint(29.7604, -95.3698)),
        "atlanta" to ("Atlanta, GA" to LatLngPoint(33.7490, -84.3880)),
        "miami" to ("Miami, FL" to LatLngPoint(25.7617, -80.1918)),
        "phoenix" to ("Phoenix, AZ" to LatLngPoint(33.4484, -112.0740)),
        "detroit" to ("Detroit, MI" to LatLngPoint(42.3314, -83.0458)),
        "omaha" to ("Omaha, NE" to LatLngPoint(41.2565, -95.9345)),
        "des moines" to ("Des Moines, IA" to LatLngPoint(41.5868, -93.6250)),
        "kansas city" to ("Kansas City, MO" to LatLngPoint(39.0997, -94.5786)),
        "st. louis" to ("St. Louis, MO" to LatLngPoint(38.6270, -90.1994)),
        "st louis" to ("St. Louis, MO" to LatLngPoint(38.6270, -90.1994)),
        "indianapolis" to ("Indianapolis, IN" to LatLngPoint(39.7684, -86.1581)),
        "cleveland" to ("Cleveland, OH" to LatLngPoint(41.4993, -81.6944))
    )

    private val realCorridorStations: List<ChargingStation> = listOf(
        // I-90 / I-94 Chicago -> Minneapolis
        ChargingStation("ea_rockford", "Electrify America - CherryVale Mall", "electrify_america", "Electrify America", "7200 Harrison Ave", "Rockford, IL", 42.2442, -88.9693, listOf(ConnectorType.CCS1, ConnectorType.CHADEMO), 350.0, 6, 0.0, source = "Corridor"),
        ChargingStation("evgo_beloit", "EVgo - Beloit Travel Plaza", "evgo", "EVgo", "2780 Milwaukee Rd", "Beloit, WI", 42.5364, -88.9935, listOf(ConnectorType.CCS1), 100.0, 4, 0.0, source = "Corridor"),
        ChargingStation("ea_madison", "Electrify America - East Towne Mall", "electrify_america", "Electrify America", "89 East Towne Way", "Madison, WI", 43.1257, -89.3067, listOf(ConnectorType.CCS1), 350.0, 6, 0.0, source = "Corridor"),
        ChargingStation("tesla_madison", "Tesla Supercharger - Madison East", "tesla", "Tesla Supercharger", "4198 Nakoosa Trail", "Madison, WI", 43.1208, -89.3131, listOf(ConnectorType.NACS), 250.0, 12, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("cp_mauston", "ChargePoint - Mauston Kwik Trip", "chargepoint", "ChargePoint", "1050 Gateway Ave", "Mauston, WI", 43.8065, -90.0684, listOf(ConnectorType.CCS1), 125.0, 4, 0.0, source = "Corridor"),
        ChargingStation("ea_tomah", "Electrify America - Tomah Walmart", "electrify_america", "Electrify America", "222 W McCoy Blvd", "Tomah, WI", 43.9973, -90.5061, listOf(ConnectorType.CCS1), 350.0, 4, 0.0, source = "Corridor"),
        ChargingStation("tesla_tomah", "Tesla Supercharger - Tomah", "tesla", "Tesla Supercharger", "205 E Wittig Rd", "Tomah, WI", 43.9922, -90.4958, listOf(ConnectorType.NACS), 250.0, 8, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("evgo_eau_claire", "EVgo - Oakwood Mall", "evgo", "EVgo", "4800 Golf Rd", "Eau Claire, WI", 44.7731, -91.4342, listOf(ConnectorType.CCS1), 200.0, 4, 0.0, source = "Corridor"),
        ChargingStation("ea_hudson", "Electrify America - Hudson Plaza", "electrify_america", "Electrify America", "2222 Crest View Dr", "Hudson, WI", 44.9590, -92.7191, listOf(ConnectorType.CCS1), 350.0, 6, 0.0, source = "Corridor"),

        // I-90 South Dakota Charger Desert (Sioux Falls -> Rapid City: realistic sparse DCFC gaps > 65 mi!)
        ChargingStation("cp_mitchell", "ChargePoint - Mitchell Travel Center", "chargepoint", "ChargePoint", "1900 Highland Way", "Mitchell, SD", 43.6889, -98.0270, listOf(ConnectorType.CCS1), 62.5, 2, 0.0, source = "Corridor"),
        ChargingStation("tesla_chamberlain", "Tesla Supercharger - Chamberlain", "tesla", "Tesla Supercharger", "1981 E King Ave", "Chamberlain, SD", 43.7975, -99.3106, listOf(ConnectorType.NACS), 250.0, 8, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("ea_murdo", "Electrify America - Murdo Oasis", "electrify_america", "Electrify America", "301 E 5th St", "Murdo, SD", 43.8886, -100.7082, listOf(ConnectorType.CCS1), 150.0, 4, 0.0, source = "Corridor"),
        ChargingStation("tesla_wall", "Tesla Supercharger - Wall Drug", "tesla", "Tesla Supercharger", "510 Main St", "Wall, SD", 43.9925, -102.2415, listOf(ConnectorType.NACS), 250.0, 8, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("ea_rapid_city", "Electrify America - Rapid City", "electrify_america", "Electrify America", "1200 N Lacrosse St", "Rapid City, SD", 44.0938, -103.2041, listOf(ConnectorType.CCS1), 350.0, 4, 0.0, source = "Corridor"),

        // I-15 Los Angeles -> Las Vegas
        ChargingStation("evgo_ontario", "EVgo - Ontario Mills", "evgo", "EVgo", "1 Mills Cir", "Ontario, CA", 34.0736, -117.5521, listOf(ConnectorType.CCS1), 350.0, 8, 0.0, source = "Corridor"),
        ChargingStation("ea_hesperia", "Electrify America - Hesperia Supercenter", "electrify_america", "Electrify America", "13401 Main St", "Hesperia, CA", 34.4264, -117.3679, listOf(ConnectorType.CCS1), 350.0, 8, 0.0, source = "Corridor"),
        ChargingStation("ea_barstow", "Electrify America - Barstow Outlets", "electrify_america", "Electrify America", "2796 Tanger Way", "Barstow, CA", 34.8476, -117.0842, listOf(ConnectorType.CCS1), 350.0, 10, 0.0, source = "Corridor"),
        ChargingStation("tesla_barstow", "Tesla Supercharger - Barstow V4", "tesla", "Tesla Supercharger", "2812 Lenwood Rd", "Barstow, CA", 34.8495, -117.0811, listOf(ConnectorType.NACS, ConnectorType.CCS1), 250.0, 24, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("ea_baker", "Electrify America - Baker", "electrify_america", "Electrify America", "71808 Baker Blvd", "Baker, CA", 35.2647, -116.0747, listOf(ConnectorType.CCS1), 350.0, 12, 0.0, source = "Corridor"),
        ChargingStation("evgo_primm", "EVgo - Primm Valley", "evgo", "EVgo", "31900 S Las Vegas Blvd", "Primm, NV", 35.6147, -115.3886, listOf(ConnectorType.CCS1), 200.0, 6, 0.0, source = "Corridor"),

        // I-80 Denver -> Salt Lake City (Wyoming Mountain / Wind Corridor)
        ChargingStation("ea_cheyenne", "Electrify America - Cheyenne", "electrify_america", "Electrify America", "1400 Dell Range Blvd", "Cheyenne, WY", 41.1611, -104.8056, listOf(ConnectorType.CCS1), 350.0, 4, 0.0, source = "Corridor"),
        ChargingStation("tesla_laramie", "Tesla Supercharger - Laramie", "tesla", "Tesla Supercharger", "3212 E Grand Ave", "Laramie, WY", 41.3106, -105.5522, listOf(ConnectorType.NACS), 250.0, 8, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("ea_rawlins", "Electrify America - Rawlins", "electrify_america", "Electrify America", "2390 E Cedar St", "Rawlins, WY", 41.7911, -107.2072, listOf(ConnectorType.CCS1), 350.0, 4, 0.0, source = "Corridor"),
        ChargingStation("ea_rock_springs", "Electrify America - Rock Springs", "electrify_america", "Electrify America", "201 Gateway Blvd", "Rock Springs, WY", 41.5847, -109.2544, listOf(ConnectorType.CCS1), 350.0, 4, 0.0, source = "Corridor"),
        ChargingStation("cp_evanston", "ChargePoint - Evanston Travel Plaza", "chargepoint", "ChargePoint", "1930 Harrison Dr", "Evanston, WY", 41.2683, -110.9632, listOf(ConnectorType.CCS1), 125.0, 4, 0.0, source = "Corridor"),

        // I-5 Seattle -> Portland
        ChargingStation("evgo_tacoma", "EVgo - Tacoma Mall", "evgo", "EVgo", "4502 S Steele St", "Tacoma, WA", 47.2165, -122.4671, listOf(ConnectorType.CCS1), 350.0, 6, 0.0, source = "Corridor"),
        ChargingStation("ea_centralia", "Electrify America - Centralia Outlets", "electrify_america", "Electrify America", "1342 Lum Rd", "Centralia, WA", 46.7279, -122.9781, listOf(ConnectorType.CCS1), 350.0, 8, 0.0, source = "Corridor"),
        ChargingStation("tesla_centralia", "Tesla Supercharger - Centralia", "tesla", "Tesla Supercharger", "1301 Lum Rd", "Centralia, WA", 46.7288, -122.9748, listOf(ConnectorType.NACS), 250.0, 16, 0.0, teslaNonTeslaCompatible = true, source = "Corridor"),
        ChargingStation("evgo_vancouver", "EVgo - Vancouver Plaza", "evgo", "EVgo", "7809 NE Vancouver Plaza Dr", "Vancouver, WA", 45.6602, -122.5924, listOf(ConnectorType.CCS1), 200.0, 6, 0.0, source = "Corridor")
    )

    fun resolveKnownCity(query: String): Pair<String, LatLngPoint>? {
        val normalized = query.trim().lowercase()
        if (normalized.isEmpty()) return null
        knownCities.entries.firstOrNull { (key, _) ->
            normalized == key || normalized.startsWith("$key,") || normalized.contains(key)
        }?.let { return it.value }
        return null
    }

    /**
     * Returns curated real corridor stations near the route; if the user selects an arbitrary
     * US corridor outside our curated catalog while offline / without an NLR API key, generates
     * realistic highway interval stations along the route polyline so trip scheduling works anywhere.
     */
    fun findStationsAlongRoute(route: RouteSummary, maxCorridorMiles: Double = 28.0): List<ChargingStation> {
        val matched = realCorridorStations.mapNotNull { station ->
            val (mileAlong, detour) = GeoMath.projectOntoRoute(
                LatLngPoint(station.lat, station.lng),
                route.polyline,
                route.totalDistanceMiles
            )
            if (detour <= maxCorridorMiles && mileAlong > 8.0 && mileAlong < route.totalDistanceMiles - 8.0) {
                station.copy(
                    distanceAlongRouteMiles = mileAlong,
                    detourMiles = detour
                )
            } else {
                null
            }
        }.sortedBy { it.distanceAlongRouteMiles }

        if (matched.size >= 2 || route.totalDistanceMiles < 95.0) {
            return matched
        }

        // Synthesize realistic multi-network corridor stops along arbitrary routes when offline
        val generated = mutableListOf<ChargingStation>()
        val stepMiles = 58.0
        var mile = 52.0
        var idx = 0
        while (mile < route.totalDistanceMiles - 25.0) {
            val fraction = (mile / route.totalDistanceMiles).coerceIn(0.05, 0.95)
            val pt = samplePolyline(route.polyline, fraction)
            val networkSlot = idx % 4
            val station = when (networkSlot) {
                0 -> ChargingStation(
                    id = "corridor_ea_$idx",
                    name = "Electrify America - Mile ${mile.roundToInt()} Plaza",
                    networkId = "electrify_america",
                    networkName = "Electrify America",
                    address = "Interstate Exit ${mile.roundToInt()}",
                    cityState = "Corridor Mile ${mile.roundToInt()}",
                    lat = pt.lat,
                    lng = pt.lng,
                    connectors = listOf(ConnectorType.CCS1),
                    maxPowerKw = 350.0,
                    stallCount = 6,
                    distanceAlongRouteMiles = mile,
                    detourMiles = 0.6,
                    source = "Offline Corridor"
                )
                1 -> ChargingStation(
                    id = "corridor_tesla_$idx",
                    name = "Tesla Supercharger - Mile ${mile.roundToInt()}",
                    networkId = "tesla",
                    networkName = "Tesla Supercharger",
                    address = "Highway Service Center ${mile.roundToInt()}",
                    cityState = "Corridor Mile ${mile.roundToInt()}",
                    lat = pt.lat,
                    lng = pt.lng,
                    connectors = listOf(ConnectorType.NACS),
                    maxPowerKw = 250.0,
                    stallCount = 12,
                    distanceAlongRouteMiles = mile,
                    detourMiles = 0.5,
                    teslaNonTeslaCompatible = true,
                    source = "Offline Corridor"
                )
                2 -> ChargingStation(
                    id = "corridor_evgo_$idx",
                    name = "EVgo Fast Charge - Mile ${mile.roundToInt()}",
                    networkId = "evgo",
                    networkName = "EVgo",
                    address = "Travel Center Exit ${mile.roundToInt()}",
                    cityState = "Corridor Mile ${mile.roundToInt()}",
                    lat = pt.lat,
                    lng = pt.lng,
                    connectors = listOf(ConnectorType.CCS1),
                    maxPowerKw = 200.0,
                    stallCount = 4,
                    distanceAlongRouteMiles = mile,
                    detourMiles = 0.8,
                    source = "Offline Corridor"
                )
                else -> ChargingStation(
                    id = "corridor_cp_$idx",
                    name = "ChargePoint Express - Mile ${mile.roundToInt()}",
                    networkId = "chargepoint",
                    networkName = "ChargePoint",
                    address = "Regional Hub ${mile.roundToInt()}",
                    cityState = "Corridor Mile ${mile.roundToInt()}",
                    lat = pt.lat,
                    lng = pt.lng,
                    connectors = listOf(ConnectorType.CCS1),
                    maxPowerKw = 125.0,
                    stallCount = 4,
                    distanceAlongRouteMiles = mile,
                    detourMiles = 1.0,
                    source = "Offline Corridor"
                )
            }
            generated += station
            mile += stepMiles
            idx++
        }
        return (matched + generated).sortedBy { it.distanceAlongRouteMiles }
    }

    private fun samplePolyline(polyline: List<LatLngPoint>, fraction: Double): LatLngPoint {
        if (polyline.isEmpty()) return LatLngPoint(41.8781, -87.6298)
        if (polyline.size == 1) return polyline.first()
        val exactIndex = fraction * polyline.lastIndex
        val low = exactIndex.toInt().coerceIn(0, polyline.lastIndex - 1)
        val frac = exactIndex - low
        return GeoMath.interpolatePoint(polyline[low], polyline[low + 1], frac)
    }
}
