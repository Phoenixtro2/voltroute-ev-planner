package com.voltroute.evplanner.car

import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.HostException
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import com.voltroute.evplanner.R
import com.voltroute.evplanner.core.model.DesertSeverity
import com.voltroute.evplanner.core.model.PlannedChargingStop
import com.voltroute.evplanner.core.model.PlannedTrip

/**
 * Android Auto Screen 2: PaneTemplate displaying stop telemetry, arrival/depart SoC,
 * charge duration, With Plan vs. Without Plan cost & pre-charge hold breakdown,
 * active Charger Desert alert, and Google Maps navigation handoff.
 */
class StopDetailScreen(
    carContext: CarContext,
    private val stop: PlannedChargingStop,
    private val trip: PlannedTrip,
    private val preferPlanPricing: Boolean = true
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val paneBuilder = Pane.Builder()

        // Row 1: Charging session telemetry
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Charge ${stop.arrivalSocPercent}% -> ${stop.departSocPercent}% (${stop.estimatedChargeMinutes} min)")
                .addText(
                    "+${"%.1f".format(stop.energyAddedKwh)} kWh • Avg ${"%.1f".format(stop.averageChargeKw)} kW • ${stop.station.networkName}"
                )
                .build()
        )

        // Row 2: Side-by-side With Plan vs Without Plan Cost & Pre-Auth Hold
        val plan = stop.costComparison.withPlan
        val guest = stop.costComparison.withoutPlan
        paneBuilder.addRow(
            Row.Builder()
                .setTitle("Pre-Charge Hold vs. Est. Cost")
                .addText(
                    "With Plan: $${"%.2f".format(plan.totalSessionCost)} (Min Start $${"%.0f".format(plan.minimumFundsToStart)}, Peak Hold $${"%.0f".format(plan.totalHoldDuringSession)})"
                )
                .addText(
                    "Guest: $${"%.2f".format(guest.totalSessionCost)} (Min Start $${"%.0f".format(guest.minimumFundsToStart)} Hold)"
                )
                .build()
        )

        // Row 3: Active Charger Desert alert (if applicable) or station address & trip peak hold
        val desertAlert = stop.desertAlertAfterStop
        if (desertAlert != null) {
            val alertColor = if (desertAlert.severity == DesertSeverity.CRITICAL) {
                CarColor.RED
            } else {
                CarColor.YELLOW
            }
            val coloredRecommendation = SpannableString(desertAlert.recommendation).apply {
                setSpan(ForegroundCarColorSpan.create(alertColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle(desertAlert.headline)
                    .addText(coloredRecommendation)
                    .build()
            )
        } else {
            val peakHold = if (preferPlanPricing) {
                trip.costSummary.totalWithPlanPeakSingleHold
            } else {
                trip.costSummary.totalWithoutPlanPeakSingleHold
            }
            paneBuilder.addRow(
                Row.Builder()
                    .setTitle(stop.station.cityState.ifBlank { stop.station.address })
                    .addText("Trip Peak Hold: $${"%.0f".format(peakHold)} • ${stop.costComparison.idleFeeSummary}")
                    .build()
            )
        }

        // Primary Action: Navigate in Google Maps via CarContext.startCarApp
        val navAction = Action.Builder()
            .setTitle("Navigate in Google Maps")
            .setIcon(
                CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_navigate))
                    .build()
            )
            .setBackgroundColor(CarColor.PRIMARY)
            .setOnClickListener { launchGoogleMapsNavigation() }
            .build()

        val backAction = Action.Builder()
            .setTitle("All Stops")
            .setOnClickListener { screenManager.pop() }
            .build()

        paneBuilder.addAction(navAction)
        paneBuilder.addAction(backAction)

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("#${stop.stopIndex} ${stop.station.name}")
            .setHeaderAction(Action.BACK)
            .build()
    }

    internal fun launchGoogleMapsNavigation() {
        val uri = Uri.parse("geo:${stop.station.lat},${stop.station.lng}")
        val intent = Intent(CarContext.ACTION_NAVIGATE, uri)
        try {
            carContext.startCarApp(intent)
        } catch (e: HostException) {
            CarToast.makeText(
                carContext,
                "Navigation handoff failed: ${e.message ?: "Host unavailable"}",
                CarToast.LENGTH_LONG
            ).show()
        }
    }
}
