package com.voltroute.evplanner.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Android Auto Saved Trips screen (ListTemplate, template depth 2) displaying up to 5
 * pinned/recent synced trips so a trip planned on HP Googlebook 14 or phone loads onto
 * the Bolt EUV dash with a single tap.
 */
class SavedTripsCarScreen(
    carContext: CarContext,
    private val savedTripsFlow: StateFlow<List<SavedTripItem>>,
    private val onActivateTrip: (String) -> Unit
) : Screen(carContext) {

    private var scope: CoroutineScope? = null
    private var collectJob: Job? = null
    private var trips: List<SavedTripItem> = savedTripsFlow.value

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
                scope = s
                collectJob = s.launch {
                    savedTripsFlow.collect { list ->
                        trips = list
                        invalidate()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                collectJob?.cancel()
                scope?.cancel()
                scope = null
            }
        })
    }

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
        val topFive = trips
            .filter { !it.isDeleted }
            .sortedWith(compareByDescending<SavedTripItem> { it.isPinned }.thenByDescending { it.updatedAtEpochMs })
            .take(5)

        if (topFive.isEmpty()) {
            listBuilder.setNoItemsMessage(
                "No saved trips yet. Plan a route on your phone or Googlebook to load it here."
            )
        } else {
            topFive.forEach { item ->
                val trip = item.trip
                val pinPrefix = if (item.isPinned) "[Pinned] " else ""
                val activeSuffix = if (item.isActiveInCar) " • ACTIVE" else ""
                val title = "$pinPrefix${trip.route.originName} -> ${trip.route.destinationName}"
                val line1 = "${trip.route.totalDistanceMiles.roundToInt()} mi • ${trip.stops.size} stops • ${trip.vehicle.model}$activeSuffix"
                val line2 = "Plan $${"%.0f".format(trip.costSummary.totalWithPlanCost)} (Hold $${"%.0f".format(trip.costSummary.totalWithPlanPeakSingleHold)}) • ${item.syncStatus.label}"

                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(title)
                        .addText(line1)
                        .addText(line2)
                        .setOnClickListener {
                            onActivateTrip(item.id)
                            CarToast.makeText(
                                carContext,
                                "Loaded ${trip.route.destinationName}",
                                CarToast.LENGTH_SHORT
                            ).show()
                            screenManager.pop()
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setTitle("Saved Trips (Top 5)")
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}
