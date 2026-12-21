package com.voltroute.evplanner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.BuildConfig
import com.voltroute.evplanner.core.data.sync.SavedTripItem
import com.voltroute.evplanner.core.data.sync.TripSyncStatus
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.ui.components.BoundedEscapeDialog
import com.voltroute.evplanner.ui.components.ChargerDesertBanner
import com.voltroute.evplanner.ui.components.DesktopTooltipIconButton
import com.voltroute.evplanner.ui.components.MetricChip
import com.voltroute.evplanner.ui.components.PlannedStopCard
import com.voltroute.evplanner.ui.components.TripCostSummaryCard
import com.voltroute.evplanner.ui.components.VerticalLazyListScrollbar
import com.voltroute.evplanner.ui.components.trackTextInputFocus
import com.voltroute.evplanner.ui.state.EvTripUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class TripHistoryFilter(val label: String) {
    RECENT("Recent Searches"),
    PINNED("Saved / Pinned"),
    ACTIVE_IN_CAR("Active in Car")
}

@Composable
fun SavedTripsScreen(
    state: EvTripUiState,
    onSendToAndroidAuto: (String) -> Unit,
    onRerunWithLiveWeather: (SavedTripItem) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteTrip: (String) -> Unit,
    onSyncNow: () -> Unit,
    onNavigateStop: (ChargingStation) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeFilter by rememberSaveable { mutableStateOf(TripHistoryFilter.RECENT) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var reviewingTripId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val filteredTrips = state.savedTrips
        .filter { !it.isDeleted }
        .filter { item ->
            when (activeFilter) {
                TripHistoryFilter.RECENT -> true
                TripHistoryFilter.PINNED -> item.isPinned
                TripHistoryFilter.ACTIVE_IN_CAR -> item.isActiveInCar
            }
        }
        .filter { item ->
            val q = searchQuery.trim().lowercase()
            if (q.isEmpty()) true else {
                val r = item.trip.route
                r.originName.lowercase().contains(q) ||
                    r.destinationName.lowercase().contains(q) ||
                    r.verifiedOrigin?.formattedAddress?.lowercase()?.contains(q) == true ||
                    r.verifiedDestination?.formattedAddress?.lowercase()?.contains(q) == true ||
                    r.verifiedDestination?.city?.lowercase()?.contains(q) == true ||
                    r.verifiedDestination?.state?.lowercase()?.contains(q) == true ||
                    item.notes.lowercase().contains(q) ||
                    item.trip.vehicle.displayName.lowercase().contains(q)
            }
        }

    val reviewingItem = state.savedTrips.firstOrNull { it.id == reviewingTripId && !it.isDeleted }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 24.dp),
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTag = "saved_trips_list" }
        ) {
            item(key = "trips_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trip History & Sync",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = state.syncAccountState.statusBadgeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DesktopTooltipIconButton(
                            tooltip = "Sync trip history now",
                            onClick = onSyncNow
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = "Sync now")
                        }
                    }

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search trips by destination, city, state, or notes") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .trackTextInputFocus()
                            .semantics { testTag = "trips_search_input" }
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TripHistoryFilter.entries) { filter ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { activeFilter = filter },
                                label = { Text(filter.label, maxLines = 1, softWrap = false) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            )
                        }
                    }
                }
            }

            if (filteredTrips.isEmpty()) {
                item(key = "trips_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Text(
                                text = "No matching trips in ${activeFilter.label}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Plan a route in the Plan tab and it will automatically appear here for cross-device review.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredTrips, key = { it.id }) { item ->
                    SavedTripCard(
                        item = item,
                        currentAppVersionCode = BuildConfig.VERSION_CODE,
                        onOpenReview = { reviewingTripId = item.id },
                        onTogglePin = { onTogglePin(item.id) },
                        onSendToCar = { onSendToAndroidAuto(item.id) }
                    )
                }
            }
        }

        VerticalLazyListScrollbar(
            listState = listState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }

    if (reviewingItem != null) {
        TripReviewDialog(
            item = reviewingItem,
            currentAppVersionCode = BuildConfig.VERSION_CODE,
            onDismiss = { reviewingTripId = null },
            onSendToCar = {
                onSendToAndroidAuto(reviewingItem.id)
                reviewingTripId = null
            },
            onRerunLiveWeather = {
                onRerunWithLiveWeather(reviewingItem)
                reviewingTripId = null
            },
            onTogglePin = { onTogglePin(reviewingItem.id) },
            onDelete = {
                onDeleteTrip(reviewingItem.id)
                reviewingTripId = null
            },
            onNavigateStop = onNavigateStop
        )
    }
}

@Composable
private fun SavedTripCard(
    item: SavedTripItem,
    currentAppVersionCode: Int,
    onOpenReview: () -> Unit,
    onTogglePin: () -> Unit,
    onSendToCar: () -> Unit
) {
    val trip = item.trip
    val originLabel = trip.route.verifiedOrigin?.shortCityState() ?: trip.route.originName
    val destLabel = trip.route.verifiedDestination?.shortCityState() ?: trip.route.destinationName
    val dateLabel = rememberDateLabel(item.updatedAtEpochMs)
    val isFromOlderDevice = item.appVersionCode > 0 && item.appVersionCode < currentAppVersionCode
    val isFromNewerDevice = item.appVersionCode > currentAppVersionCode

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = if (item.isActiveInCar) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onOpenReview)
            .semantics { testTag = "saved_trip_card_${item.id}" }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$originLabel -> $destLabel",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${trip.route.totalDistanceMiles.roundToInt()} mi • $dateLabel • ${trip.vehicle.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                DesktopTooltipIconButton(
                    tooltip = if (item.isPinned) "Unpin trip" else "Pin trip",
                    onClick = onTogglePin
                ) {
                    Icon(
                        imageVector = if (item.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (item.isPinned) "Unpin trip" else "Pin trip",
                        tint = if (item.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MetricChip("Stops", "${trip.stops.size}", Modifier.weight(1f))
                MetricChip("Plan Cost", "$${"%.2f".format(trip.costSummary.totalWithPlanCost)}", Modifier.weight(1f))
                MetricChip("Peak Hold", "$${"%.0f".format(trip.costSummary.totalWithPlanPeakSingleHold)}", Modifier.weight(1f))
            }

            // Status pills: Sync Status, Active in Car, and Version Check indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                SyncStatusChip(status = item.syncStatus)

                if (item.isActiveInCar) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "Active in Car",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (isFromOlderDevice || isFromNewerDevice) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (isFromOlderDevice) {
                                    "${item.lastSyncedFromDevice.ifBlank { "Device" }} behind (b${item.appVersionCode})"
                                } else {
                                    "Newer app on ${item.lastSyncedFromDevice.ifBlank { "other device" }} (b${item.appVersionCode})"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onSendToCar,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send to Android Auto", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun SyncStatusChip(status: TripSyncStatus) {
    val (icon, bg, fg) = when (status) {
        TripSyncStatus.SYNCED -> Triple(
            Icons.Default.CloudDone,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        TripSyncStatus.PENDING_UPLOAD -> Triple(
            Icons.Default.CloudUpload,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        TripSyncStatus.OFFLINE, TripSyncStatus.LOCAL_ONLY -> Triple(
            Icons.Default.CloudOff,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Surface(shape = CircleShape, color = bg) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun TripReviewDialog(
    item: SavedTripItem,
    currentAppVersionCode: Int,
    onDismiss: () -> Unit,
    onSendToCar: () -> Unit,
    onRerunLiveWeather: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onNavigateStop: (ChargingStation) -> Unit
) {
    val trip = item.trip
    BoundedEscapeDialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Trip Review",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "${trip.route.originName} -> ${trip.route.destinationName} (${trip.route.totalDistanceMiles.roundToInt()} mi)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            // Verified address details
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Origin: ${trip.route.verifiedOrigin?.formattedAddress ?: trip.route.originName}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Destination: ${trip.route.verifiedDestination?.formattedAddress ?: trip.route.destinationName}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Vehicle: ${trip.vehicle.displayName} • Start ${trip.conditions.startSocPercent}% • ${trip.conditions.highwaySpeedMph} mph • HVAC ${trip.conditions.hvacMode.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Saved from ${item.lastSyncedFromDevice.ifBlank { "this device" }} (build ${item.appVersionCode}, current build $currentAppVersionCode)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            TripCostSummaryCard(summary = trip.costSummary, stopCount = trip.stops.size)

            trip.desertAlerts.forEach { alert ->
                ChargerDesertBanner(alert = alert)
            }

            trip.stops.forEach { stop ->
                PlannedStopCard(
                    stop = stop,
                    selected = false,
                    onSelect = {},
                    onNavigateStop = { onNavigateStop(stop.station) }
                )
            }

            // Primary actions
            Button(
                onClick = onSendToCar,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Send to Android Auto")
            }

            FilledTonalButton(
                onClick = onRerunLiveWeather,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Re-run with Live Weather")
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onTogglePin,
                    modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text(if (item.isPinned) "Unpin" else "Pin", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", maxLines = 1, softWrap = false)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text("Close")
                }
            }
        }
    }
}

private fun rememberDateLabel(epochMs: Long): String {
    if (epochMs <= 0L) return "Just now"
    return SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(epochMs))
}
