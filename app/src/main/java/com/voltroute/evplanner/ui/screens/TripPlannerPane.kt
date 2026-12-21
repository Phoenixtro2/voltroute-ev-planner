package com.voltroute.evplanner.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.data.repo.CorridorPreset
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.CargoLoad
import com.voltroute.evplanner.core.model.HvacMode
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.core.model.VerifiedLocation
import com.voltroute.evplanner.ui.components.DesktopTooltipIconButton
import com.voltroute.evplanner.ui.components.MetricChip
import com.voltroute.evplanner.ui.components.VerticalScrollStateBar
import com.voltroute.evplanner.ui.components.trackTextInputFocus
import com.voltroute.evplanner.ui.state.AddressSearchTarget
import com.voltroute.evplanner.ui.state.EvTripUiState
import kotlin.math.roundToInt

@Composable
fun TripPlannerPane(
    state: EvTripUiState,
    onSelectVehicle: (String) -> Unit,
    onToggleNacsAdapter: () -> Unit,
    onOriginChange: (String) -> Unit,
    onDestinationChange: (String) -> Unit,
    onSearchVerify: (AddressSearchTarget) -> Unit,
    onSuggestionTapped: (AddressSearchTarget, AddressCandidate) -> Unit,
    onSwapEndpoints: () -> Unit,
    onApplyPreset: (CorridorPreset) -> Unit,
    onPlanRoute: () -> Unit,
    onUpdateConditions: ((TripConditions) -> TripConditions) -> Unit,
    onToggleSyncToCar: () -> Unit,
    onOpenMultiStopMaps: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    var vehicleMenuExpanded by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 24.dp)
        ) {
            if (state.isPlanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // 1. Vehicle Selector & NACS-to-CCS Adapter Toggle
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Vehicle & Connector",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))

                    Box {
                        OutlinedButton(
                            onClick = { vehicleMenuExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 480.dp)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .semantics { testTag = "vehicle_selector_button" }
                        ) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = state.selectedVehicle.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${state.selectedVehicle.peakDcfcKw.roundToInt()} kW • ${state.selectedVehicle.nativeConnector.displayName}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Select vehicle")
                        }

                        val menuFocus = remember { FocusRequester() }
                        DropdownMenu(
                            expanded = vehicleMenuExpanded,
                            onDismissRequest = { vehicleMenuExpanded = false },
                            modifier = Modifier
                                .focusRequester(menuFocus)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                                        vehicleMenuExpanded = false
                                        true
                                    } else {
                                        false
                                    }
                                }
                        ) {
                            LaunchedEffect(vehicleMenuExpanded) {
                                if (vehicleMenuExpanded) runCatching { menuFocus.requestFocus() }
                            }
                            state.vehicles.forEach { vehicle ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(vehicle.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(
                                                "${vehicle.batteryUsableKwh.roundToInt()} kWh • ${vehicle.packVoltageV}V • ${vehicle.nativeConnector.displayName} • ${vehicle.peakDcfcKw.roundToInt()} kW peak",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        vehicleMenuExpanded = false
                                        onSelectVehicle(vehicle.id)
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Has NACS-to-CCS Adapter",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (state.conditions.hasNacsAdapter) {
                                    "Includes compatible Tesla Supercharger V3/V4 sites"
                                } else {
                                    "Native ${state.selectedVehicle.nativeConnector.displayName} stations only"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.conditions.hasNacsAdapter,
                            onCheckedChange = { onToggleNacsAdapter() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .semantics { testTag = "nacs_adapter_switch" }
                        )
                    }
                }
            }

            // 2. Origin / Destination with Strict Address Verification (Search -> Verify -> Confirm)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Route Corridor (Verified)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        DesktopTooltipIconButton(
                            tooltip = "Swap origin and destination",
                            onClick = onSwapEndpoints
                        ) {
                            Icon(Icons.Default.SwapVert, contentDescription = "Swap origin and destination")
                        }
                    }

                    VerifiedAddressField(
                        label = "Origin",
                        query = state.originQuery,
                        verified = state.verifiedOrigin,
                        suggestions = state.originSuggestions,
                        isSearching = state.isSearchingOrigin,
                        inputTag = "origin_input",
                        badgeTag = "origin_verified_badge",
                        onQueryChange = onOriginChange,
                        onTriggerSearchVerify = { onSearchVerify(AddressSearchTarget.ORIGIN) },
                        onSuggestionClick = { onSuggestionTapped(AddressSearchTarget.ORIGIN, it) },
                        onMoveFocus = { dir -> focusManager.moveFocus(dir) }
                    )

                    Spacer(Modifier.height(10.dp))

                    VerifiedAddressField(
                        label = "Destination",
                        query = state.destinationQuery,
                        verified = state.verifiedDestination,
                        suggestions = state.destinationSuggestions,
                        isSearching = state.isSearchingDestination,
                        inputTag = "destination_input",
                        badgeTag = "destination_verified_badge",
                        onQueryChange = onDestinationChange,
                        onTriggerSearchVerify = { onSearchVerify(AddressSearchTarget.DESTINATION) },
                        onSuggestionClick = { onSuggestionTapped(AddressSearchTarget.DESTINATION, it) },
                        onMoveFocus = { dir -> focusManager.moveFocus(dir) }
                    )

                    Spacer(Modifier.height(10.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(CorridorStationCatalog.featuredPresets) { preset ->
                            FilterChip(
                                selected = state.originQuery.equals(preset.origin, ignoreCase = true) &&
                                    state.destinationQuery.equals(preset.destination, ignoreCase = true),
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.title, maxLines = 1, softWrap = false) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    val bothVerified = state.verifiedOrigin != null && state.verifiedDestination != null
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
                    ) {
                        Button(
                            onClick = onPlanRoute,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .semantics { testTag = "plan_route_button" }
                        ) {
                            Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (bothVerified) "Plan Route" else "Verify & Plan", maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = onToggleSyncToCar,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .semantics { testTag = "sync_car_button" }
                        ) {
                            Icon(
                                imageVector = if (state.isSyncedToCar) Icons.Default.CloudDone else Icons.Default.ElectricBolt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (state.isSyncedToCar) "Synced to Car" else "Sync to Car",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (state.plannedTrip != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onOpenMultiStopMaps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 480.dp)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Verified Multi-Stop Route in Google Maps", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // 3. Baseline EPA vs. Condition-Adjusted Range Card
            val range = state.plannedTrip?.rangeEstimate
            if (range != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Real-World Range Derating",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            MetricChip(
                                label = "Baseline EPA",
                                value = "${range.baselineEpaMiles.roundToInt()} mi",
                                modifier = Modifier.weight(1f)
                            )
                            MetricChip(
                                label = "Condition-Adjusted",
                                value = "${range.conditionAdjustedMiles.roundToInt()} mi",
                                modifier = Modifier.weight(1f)
                            )
                            MetricChip(
                                label = "Efficiency",
                                value = "${"%.2f".format(range.adjustedMilesPerKwh)} mi/kWh",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val waypoints = state.plannedTrip.route.waypointWeather
                        if (waypoints.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            val firstWp = waypoints.first()
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    text = "Open-Meteo: ${firstWp.weatherSummary} • ${firstWp.tempF.roundToInt()}°F • Wind ${firstWp.windSpeedMph.roundToInt()} mph • Climb ${state.plannedTrip.route.elevationGainFeet.roundToInt()} ft",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 4. Driving Conditions & Weather Overrides
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Conditions & Overrides",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilterChip(
                            selected = state.conditions.useLiveWeather,
                            onClick = {
                                onUpdateConditions { it.copy(useLiveWeather = !it.useLiveWeather) }
                            },
                            label = {
                                Text(
                                    if (state.conditions.useLiveWeather) "Live Weather" else "Manual Temp",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (state.conditions.useLiveWeather) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        )
                    }

                    ConditionSliderRow(
                        label = "Starting SoC",
                        valueText = "${state.conditions.startSocPercent}%",
                        value = state.conditions.startSocPercent.toFloat(),
                        valueRange = 20f..100f,
                        onValueChange = { v -> onUpdateConditions { it.copy(startSocPercent = v.roundToInt()) } }
                    )

                    ConditionSliderRow(
                        label = "Min Arrival Buffer",
                        valueText = "${state.conditions.minArrivalBufferPercent}%",
                        value = state.conditions.minArrivalBufferPercent.toFloat(),
                        valueRange = 5f..30f,
                        onValueChange = { v -> onUpdateConditions { it.copy(minArrivalBufferPercent = v.roundToInt()) } }
                    )

                    ConditionSliderRow(
                        label = "Highway Speed",
                        valueText = "${state.conditions.highwaySpeedMph} mph",
                        value = state.conditions.highwaySpeedMph.toFloat(),
                        valueRange = 55f..80f,
                        onValueChange = { v -> onUpdateConditions { it.copy(highwaySpeedMph = v.roundToInt()) } }
                    )

                    ConditionSliderRow(
                        label = "Ambient Temp",
                        valueText = "${state.conditions.ambientTempF.roundToInt()}°F",
                        value = state.conditions.ambientTempF.toFloat(),
                        valueRange = -5f..105f,
                        onValueChange = { v ->
                            onUpdateConditions { it.copy(ambientTempF = v.toDouble(), useLiveWeather = false) }
                        }
                    )

                    ConditionSliderRow(
                        label = "Headwind (+ head / - tail)",
                        valueText = "${state.conditions.headwindMph.roundToInt()} mph",
                        value = state.conditions.headwindMph.toFloat(),
                        valueRange = -20f..35f,
                        onValueChange = { v ->
                            onUpdateConditions { it.copy(headwindMph = v.toDouble(), useLiveWeather = false) }
                        }
                    )

                    Spacer(Modifier.height(4.dp))
                    Text("HVAC Load", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(HvacMode.entries) { mode ->
                            FilterChip(
                                selected = state.conditions.hvacMode == mode,
                                onClick = { onUpdateConditions { it.copy(hvacMode = mode) } },
                                label = { Text(mode.displayName, maxLines = 1, softWrap = false) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Roof / Cargo Load", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CargoLoad.entries) { load ->
                            FilterChip(
                                selected = state.conditions.cargoLoad == load,
                                onClick = { onUpdateConditions { it.copy(cargoLoad = load) } },
                                label = { Text(load.displayName, maxLines = 1, softWrap = false) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            )
                        }
                    }
                }
            }
        }

        VerticalScrollStateBar(
            scrollState = scrollState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun VerifiedAddressField(
    label: String,
    query: String,
    verified: VerifiedLocation?,
    suggestions: List<AddressCandidate>,
    isSearching: Boolean,
    inputTag: String,
    badgeTag: String,
    onQueryChange: (String) -> Unit,
    onTriggerSearchVerify: () -> Unit,
    onSuggestionClick: (AddressCandidate) -> Unit,
    onMoveFocus: (FocusDirection) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onTriggerSearchVerify() }),
            trailingIcon = {
                DesktopTooltipIconButton(
                    tooltip = "Search & verify $label",
                    onClick = onTriggerSearchVerify
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Verify $label")
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .trackTextInputFocus()
                .semantics { testTag = inputTag }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.Tab -> {
                                onMoveFocus(if (ev.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                                true
                            }
                            Key.Enter -> {
                                onTriggerSearchVerify()
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        )

        Spacer(Modifier.height(4.dp))

        // Compact Verified-Address Checkmark Pill (or Unverified Warning Pill)
        if (verified != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.semantics { testTag = badgeTag }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Verified address",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Verified: ${verified.shortCityState()} (${"%.4f".format(verified.lat)}, ${"%.4f".format(verified.lng)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .clickable(onClick = onTriggerSearchVerify)
                    .semantics { testTag = "${badgeTag}_unverified" }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Unverified address",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isSearching) "Searching Photon…" else "Tap Search to verify exact $label",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Ranked autocomplete suggestions (tapping any suggestion opens mandatory AddressVerificationSheet)
        if (verified == null && suggestions.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    suggestions.take(4).forEachIndexed { idx, candidate ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable { onSuggestionClick(candidate) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = candidate.primaryLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = candidate.formattedAddress,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Verify",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConditionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
