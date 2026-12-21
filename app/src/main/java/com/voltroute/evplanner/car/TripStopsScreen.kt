package com.voltroute.evplanner.car

import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ForegroundCarColorSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.voltroute.evplanner.R
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import com.voltroute.evplanner.core.model.DesertSeverity
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Android Auto Screen 1: Uses PlaceListMapTemplate so Android Auto draws the map automatically,
 * displaying the active trip's scheduled DCFC stops, arrival SoC, charger desert warnings,
 * and an ActionStrip with Saved Trips (ListTemplate) and Refresh.
 */
class TripStopsScreen(
    carContext: CarContext,
    private val activeTripFlow: StateFlow<PlannedTrip?>,
    private val savedTripsFlow: StateFlow<List<SavedTripItem>> = MutableStateFlow(emptyList()),
    private val onActivateSavedTrip: (String) -> Unit = {},
    private val energyProvider: CarHardwareEnergyProvider? = null
) : Screen(carContext) {

    private var screenScope: CoroutineScope? = null
    private var collectorJob: Job? = null
    private var currentTrip: PlannedTrip? = activeTripFlow.value
    private var currentTelemetry: CarEnergyTelemetry = CarEnergyTelemetry()

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                energyProvider?.startListening()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                screenScope = scope
                collectorJob = scope.launch {
                    launch {
                        activeTripFlow.collect { trip ->
                            currentTrip = trip
                            invalidate()
                        }
                    }
                    launch {
                        energyProvider?.telemetry?.collect { telemetry ->
                            currentTelemetry = telemetry
                            invalidate()
                        }
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                energyProvider?.stopListening()
                collectorJob?.cancel()
                screenScope?.cancel()
                screenScope = null
            }
        })
    }

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val trip = currentTrip
        val title = when {
            trip == null -> "VoltRoute EV — Waiting for Trip"
            !trip.isSyncedToCar -> "VoltRoute EV — Tap Saved or Sync"
            else -> {
                val liveSuffix = currentTelemetry.batteryPercent?.let { " • Car $it%" }.orEmpty()
                "${trip.vehicle.model}: ${trip.stops.size} Stops$liveSuffix"
            }
        }

        // Keep ActionStrip cleanly at 2 actions for universal Android Auto head-unit compliance
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Saved Trips")
                    .setOnClickListener {
                        screenManager.push(
                            SavedTripsCarScreen(
                                carContext = carContext,
                                savedTripsFlow = savedTripsFlow,
                                onActivateTrip = onActivateSavedTrip
                            )
                        )
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(
                        CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_car_refresh))
                            .build()
                    )
                    .setTitle("Refresh")
                    .setOnClickListener {
                        currentTrip = activeTripFlow.value
                        CarToast.makeText(carContext, "Synced latest trip", CarToast.LENGTH_SHORT).show()
                        invalidate()
                    }
                    .build()
            )
            .build()

        val listBuilder = ItemList.Builder()
        var anchorLocation: CarLocation? = null

        if (trip == null || !trip.isSyncedToCar) {
            listBuilder.setNoItemsMessage(
                "Tap 'Saved Trips' above to load a synced trip, or toggle 'Sync to Car' on your phone."
            )
        } else if (trip.stops.isEmpty()) {
            val destPt = trip.route.verifiedDestination?.toLatLng() ?: trip.route.destination
            anchorLocation = CarLocation.create(destPt.lat, destPt.lng)
            val destMetadata = Metadata.Builder()
                .setPlace(
                    Place.Builder(anchorLocation)
                        .setMarker(
                            PlaceMarker.Builder()
                                .setColor(CarColor.GREEN)
                                .setLabel("END")
                                .build()
                        )
                        .build()
                )
                .build()
            val distanceText = SpannableString("   Direct to ${trip.route.destinationName}").apply {
                setSpan(
                    DistanceSpan.create(Distance.create(trip.route.totalDistanceMiles, Distance.UNIT_MILES)),
                    0,
                    1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("No Charging Stops Needed")
                    .addText(distanceText)
                    .addText("Arrive at ${trip.finalArrivalSocPercent}% SoC")
                    .setMetadata(destMetadata)
                    .setBrowsable(false)
                    .build()
            )
        } else {
            val firstStop = trip.stops.first()
            anchorLocation = CarLocation.create(firstStop.station.lat, firstStop.station.lng)

            trip.stops.take(6).forEach { stop ->
                val markerColor = when (stop.desertAlertAfterStop?.severity) {
                    DesertSeverity.CRITICAL -> CarColor.RED
                    DesertSeverity.CAUTION -> CarColor.YELLOW
                    else -> CarColor.GREEN
                }
                val place = Place.Builder(CarLocation.create(stop.station.lat, stop.station.lng))
                    .setMarker(
                        PlaceMarker.Builder()
                            .setLabel("${stop.stopIndex}")
                            .setColor(markerColor)
                            .build()
                    )
                    .build()

                val plan = stop.costComparison.withPlan
                val guest = stop.costComparison.withoutPlan
                val line1 = SpannableString(
                    "   Arr ${stop.arrivalSocPercent}% -> ${stop.departSocPercent}% • ${stop.estimatedChargeMinutes}m • Plan $${"%.0f".format(plan.totalSessionCost)} / Guest $${"%.0f".format(guest.minimumFundsToStart)} Hold"
                ).apply {
                    setSpan(
                        DistanceSpan.create(
                            Distance.create(stop.station.distanceAlongRouteMiles, Distance.UNIT_MILES)
                        ),
                        0,
                        1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }

                val rowBuilder = Row.Builder()
                    .setTitle("#${stop.stopIndex} ${stop.station.name}")
                    .addText(line1)
                    .setMetadata(Metadata.Builder().setPlace(place).build())
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(
                            StopDetailScreen(
                                carContext = carContext,
                                stop = stop,
                                trip = trip,
                                preferPlanPricing = true
                            )
                        )
                    }

                val desertAlert = stop.desertAlertAfterStop
                if (desertAlert != null) {
                    val warningSpan = SpannableString("DESERT ALERT: Charge to ${desertAlert.recommendedDepartSocPercent}%+").apply {
                        val color = if (desertAlert.severity == DesertSeverity.CRITICAL) CarColor.RED else CarColor.YELLOW
                        setSpan(ForegroundCarColorSpan.create(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    rowBuilder.addText(warningSpan)
                } else {
                    rowBuilder.addText("${stop.station.networkName} • ${stop.station.maxPowerKw.toInt()} kW")
                }

                listBuilder.addItem(rowBuilder.build())
            }
        }

        val templateBuilder = PlaceListMapTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)
            .setItemList(listBuilder.build())

        if (anchorLocation != null) {
            templateBuilder.setAnchor(Place.Builder(anchorLocation).build())
        }

        return templateBuilder.build()
    }
}
