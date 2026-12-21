package com.voltroute.evplanner.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.ui.components.ChargerDesertBanner
import com.voltroute.evplanner.ui.components.MetricChip
import com.voltroute.evplanner.ui.components.PlannedStopCard
import com.voltroute.evplanner.ui.components.RouteMapPreviewCard
import com.voltroute.evplanner.ui.components.TripCostSummaryCard
import com.voltroute.evplanner.ui.components.VerticalLazyListScrollbar
import com.voltroute.evplanner.ui.state.EvTripUiState
import kotlin.math.roundToInt

@Composable
fun StopsAndMapPane(
    state: EvTripUiState,
    onSelectStop: (Int) -> Unit,
    onNavigateStop: (ChargingStation) -> Unit,
    onOpenMultiStopMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val trip = state.plannedTrip

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "route_map_preview") {
                RouteMapPreviewCard(
                    trip = trip,
                    candidateStations = state.allCandidateStations,
                    selectedStopIndex = state.selectedStopIndex,
                    onSelectStop = onSelectStop
                )
            }

            if (trip != null) {
                item(key = "trip_kpi_strip") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                MetricChip(
                                    label = "Total Time",
                                    value = formatMinutes(trip.totalTripMinutes),
                                    modifier = Modifier.weight(1f)
                                )
                                MetricChip(
                                    label = "Charging",
                                    value = "${trip.totalChargingMinutes} min",
                                    modifier = Modifier.weight(1f)
                                )
                                MetricChip(
                                    label = "Dest SoC",
                                    value = "${trip.finalArrivalSocPercent}%",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = onOpenMultiStopMaps,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Send All ${trip.stops.size} Stops to Google Maps", maxLines = 1)
                            }
                        }
                    }
                }

                // Standalone desert alerts when there are 0 stops or pre-first-stop deserts
                val topLevelAlerts = trip.desertAlerts.filter { alert ->
                    trip.stops.none { it.desertAlertAfterStop == alert }
                }
                items(topLevelAlerts, key = { "alert_${it.headline}_${it.recommendedDepartSocPercent}" }) { alert ->
                    ChargerDesertBanner(alert = alert)
                }

                item(key = "trip_cost_summary") {
                    TripCostSummaryCard(
                        summary = trip.costSummary,
                        stopCount = trip.stops.size
                    )
                }

                if (trip.stops.isEmpty()) {
                    item(key = "no_stops_needed") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "No DC Fast Charging Needed",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "${trip.route.totalDistanceMiles.roundToInt()} mi trip finishes at ${trip.finalArrivalSocPercent}% SoC (above ${trip.conditions.minArrivalBufferPercent}% safety buffer).",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                } else {
                    items(trip.stops, key = { "stop_${it.stopIndex}_${it.station.id}" }) { stop ->
                        PlannedStopCard(
                            stop = stop,
                            selected = stop.stopIndex == state.selectedStopIndex,
                            onSelect = { onSelectStop(stop.stopIndex) },
                            onNavigateStop = { onNavigateStop(stop.station) }
                        )
                    }
                }
            }
        }

        VerticalLazyListScrollbar(
            listState = listState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

private fun formatMinutes(totalMinutes: Int): String {
    val hrs = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"
}
