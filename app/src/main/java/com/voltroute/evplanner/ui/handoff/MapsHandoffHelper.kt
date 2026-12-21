package com.voltroute.evplanner.ui.handoff

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.PlannedTrip
import java.net.URLEncoder

/**
 * Builds and launches Google Maps navigation intents for individual DCFC stops
 * (google.navigation:q=lat,lng) and full multi-stop routes (https://www.google.com/maps/dir/?api=1...).
 */
object MapsHandoffHelper {

    fun buildStopNavigationUri(station: ChargingStation): Uri {
        return Uri.parse("google.navigation:q=${station.lat},${station.lng}")
    }

    fun buildStopFallbackWebUri(station: ChargingStation): Uri {
        return Uri.parse(
            "https://www.google.com/maps/search/?api=1&query=${station.lat},${station.lng}"
        )
    }

    fun buildMultiStopRouteUri(trip: PlannedTrip): Uri {
        val origPt = trip.route.verifiedOrigin?.toLatLng() ?: trip.route.origin
        val destPt = trip.route.verifiedDestination?.toLatLng() ?: trip.route.destination
        val origin = "${origPt.lat},${origPt.lng}"
        val destination = "${destPt.lat},${destPt.lng}"
        val waypoints = trip.stops.joinToString("|") { stop ->
            "${stop.station.lat},${stop.station.lng}"
        }
        val encodedWaypoints = URLEncoder.encode(waypoints, "UTF-8")
        val url = buildString {
            append("https://www.google.com/maps/dir/?api=1")
            append("&origin=$origin")
            append("&destination=$destination")
            if (waypoints.isNotBlank()) {
                append("&waypoints=$encodedWaypoints")
            }
            append("&travelmode=driving")
        }
        return Uri.parse(url)
    }

    fun navigateToStop(context: Context, station: ChargingStation): Boolean {
        val navIntent = Intent(Intent.ACTION_VIEW, buildStopNavigationUri(station)).apply {
            setPackage("com.google.android.apps.maps")
        }
        return try {
            context.startActivity(navIntent)
            true
        } catch (_: ActivityNotFoundException) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, buildStopFallbackWebUri(station)))
                true
            }.getOrDefault(false)
        }
    }

    fun openMultiStopRoute(context: Context, trip: PlannedTrip): Boolean {
        val uri = buildMultiStopRouteUri(trip)
        val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
        }
        return try {
            context.startActivity(mapsIntent)
            true
        } catch (_: ActivityNotFoundException) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                true
            }.getOrDefault(false)
        }
    }
}
