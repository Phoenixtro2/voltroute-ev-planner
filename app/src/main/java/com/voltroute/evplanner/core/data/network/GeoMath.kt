package com.voltroute.evplanner.core.data.network

import com.voltroute.evplanner.core.model.LatLngPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object GeoMath {
    private const val EARTH_RADIUS_MILES = 3958.7613

    fun haversineMiles(a: LatLngPoint, b: LatLngPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val h = sin(dLat / 2.0).pow(2.0) + cos(lat1) * cos(lat2) * sin(dLng / 2.0).pow(2.0)
        return 2.0 * EARTH_RADIUS_MILES * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    fun bearingDegrees(from: LatLngPoint, to: LatLngPoint): Double {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLng = Math.toRadians(to.lng - from.lng)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /**
     * Projects meteorological wind direction (degrees FROM which wind blows) onto
     * route travel bearing (degrees TO which vehicle travels). Positive = headwind, negative = tailwind.
     */
    fun headwindComponentMph(
        windSpeedMph: Double,
        windFromDeg: Double,
        routeBearingDeg: Double
    ): Double {
        val angleDiffRad = Math.toRadians(windFromDeg - routeBearingDeg)
        return windSpeedMph * cos(angleDiffRad)
    }

    fun interpolatePoint(a: LatLngPoint, b: LatLngPoint, fraction: Double): LatLngPoint {
        val t = fraction.coerceIn(0.0, 1.0)
        return LatLngPoint(
            lat = a.lat + (b.lat - a.lat) * t,
            lng = a.lng + (b.lng - a.lng) * t
        )
    }

    fun buildPolyline(origin: LatLngPoint, destination: LatLngPoint, segments: Int = 24): List<LatLngPoint> {
        return (0..segments).map { i ->
            val t = i.toDouble() / segments.toDouble()
            // Subtle natural highway arc offset so fallback maps remain realistic
            val arch = sin(t * Math.PI) * 0.08
            val dLat = destination.lat - origin.lat
            val dLng = destination.lng - origin.lng
            LatLngPoint(
                lat = origin.lat + dLat * t - dLng * arch * 0.12,
                lng = origin.lng + dLng * t + dLat * arch * 0.12
            )
        }
    }

    /**
     * Projects a station onto the nearest polyline vertex and returns (mileMarkerAlongRoute, perpendicularDetourMiles).
     */
    fun projectOntoRoute(
        point: LatLngPoint,
        polyline: List<LatLngPoint>,
        totalDistanceMiles: Double
    ): Pair<Double, Double> {
        if (polyline.size < 2) return 0.0 to haversineMiles(point, polyline.firstOrNull() ?: point)
        var cumulative = 0.0
        var bestDist = Double.MAX_VALUE
        var bestMile = 0.0
        val segLengths = DoubleArray(polyline.lastIndex) { i ->
            haversineMiles(polyline[i], polyline[i + 1])
        }
        val rawTotal = segLengths.sum().coerceAtLeast(0.001)
        val scale = totalDistanceMiles / rawTotal

        for (i in polyline.indices) {
            val d = haversineMiles(point, polyline[i])
            if (d < bestDist) {
                bestDist = d
                bestMile = cumulative * scale
            }
            if (i < segLengths.size) {
                cumulative += segLengths[i]
            }
        }
        return bestMile to bestDist
    }
}
