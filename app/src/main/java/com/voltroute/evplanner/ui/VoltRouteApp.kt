package com.voltroute.evplanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ElectricCar
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import com.voltroute.evplanner.core.data.repo.CorridorPreset
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.ui.components.BoundedEscapeDialog
import com.voltroute.evplanner.ui.components.ChargeCurveChartCard
import com.voltroute.evplanner.ui.components.DesktopTooltipIconButton
import com.voltroute.evplanner.ui.components.DraggablePaneDivider
import com.voltroute.evplanner.ui.components.LocalTextInputFocusTracker
import com.voltroute.evplanner.ui.components.TextInputFocusTracker
import com.voltroute.evplanner.ui.components.TripCostSummaryCard
import com.voltroute.evplanner.ui.screens.NetworkPricingPane
import com.voltroute.evplanner.ui.screens.StopsAndMapPane
import com.voltroute.evplanner.ui.screens.SyncAndSettingsPane
import com.voltroute.evplanner.ui.screens.TripPlannerPane
import com.voltroute.evplanner.ui.screens.VehicleGaragePane
import com.voltroute.evplanner.ui.state.AppDestination
import com.voltroute.evplanner.ui.state.EvTripUiState

@Composable
fun VoltRouteApp(
    state: EvTripUiState,
    chargeCurveEngine: ChargeCurveEngine,
    foldingFeature: FoldingFeature? = null,
    onSelectVehicle: (String) -> Unit,
    onSaveCustomVehicle: (EvVehicle) -> Unit,
    onDeleteCustomVehicle: (String) -> Unit,
    onToggleNacsAdapter: () -> Unit,
    onOriginChange: (String) -> Unit,
    onDestinationChange: (String) -> Unit,
    onSwapEndpoints: () -> Unit,
    onApplyPreset: (CorridorPreset) -> Unit,
    onRecalculate: () -> Unit,
    onUpdateConditions: ((TripConditions) -> TripConditions) -> Unit,
    onSelectStop: (Int) -> Unit,
    onToggleSyncToCar: () -> Unit,
    onSaveNetworkRule: (NetworkPricingRule) -> Unit,
    onResetNetworkRules: () -> Unit,
    onSaveApiKeys: (String, String) -> Unit,
    onUpdatePaneSplitFraction: (Float) -> Unit,
    onNavigateStop: (ChargingStation) -> Unit,
    onOpenMultiStopMaps: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onPrintTrip: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onClearMessage: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(AppDestination.PLAN) }
    var showShortcutsDialog by rememberSaveable { mutableStateOf(false) }
    val textFocusTracker = remember { TextInputFocusTracker() }
    val rootFocusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearMessage()
        }
    }

    CompositionLocalProvider(LocalTextInputFocusTracker provides textFocusTracker) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .focusRequester(rootFocusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // F1 always opens shortcuts help
                    if (event.key == Key.F1) {
                        showShortcutsDialog = !showShortcutsDialog
                        return@onPreviewKeyEvent true
                    }
                    if (event.key == Key.Escape && showShortcutsDialog) {
                        showShortcutsDialog = false
                        return@onPreviewKeyEvent true
                    }
                    // Yield ALL printable keys, Space, Enter, Shift+/, and Ctrl+Z/A/C/X/V when typing
                    if (textFocusTracker.isTextInputFocused) {
                        return@onPreviewKeyEvent false
                    }
                    if (event.isCtrlPressed) {
                        when (event.key) {
                            Key.R -> { onRecalculate(); true }
                            Key.S -> { onToggleSyncToCar(); true }
                            Key.P -> { onPrintTrip(); true }
                            Key.One -> { activeTab = AppDestination.PLAN; true }
                            Key.Two -> { activeTab = AppDestination.STOPS; true }
                            Key.Three -> { activeTab = AppDestination.GARAGE; true }
                            Key.Four -> { activeTab = AppDestination.RATES; true }
                            Key.Five -> { activeTab = AppDestination.SYNC; true }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        ) {
            val widthDp = maxWidth
            val isCompact = widthDp < 600.dp
            val isExpanded3Pane = widthDp >= 1360.dp
            val isTabletop = foldingFeature?.state == FoldingFeature.State.HALF_OPENED &&
                foldingFeature.orientation == FoldingFeature.Orientation.HORIZONTAL
            val isBook = foldingFeature?.state == FoldingFeature.State.HALF_OPENED &&
                foldingFeature.orientation == FoldingFeature.Orientation.VERTICAL

            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    VoltRouteTopBar(
                        state = state,
                        onPrintTrip = onPrintTrip,
                        onShowShortcuts = { showShortcutsDialog = true }
                    )
                },
                bottomBar = {
                    if (isCompact) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .semantics { testTag = "bottom_nav_bar" }
                        ) {
                            AppDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = activeTab == dest,
                                    onClick = { activeTab = dest },
                                    icon = { Icon(dest.icon(), contentDescription = dest.label) },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (!isCompact) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .widthIn(min = 88.dp)
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .semantics { testTag = "nav_rail" }
                        ) {
                            Spacer(Modifier.height(8.dp))
                            AppDestination.entries.forEach { dest ->
                                NavigationRailItem(
                                    selected = activeTab == dest,
                                    onClick = { activeTab = dest },
                                    icon = { Icon(dest.icon(), contentDescription = dest.label) },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                )
                            }
                        }
                    }

                    // Adaptive Pane Container
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = if (isCompact) 0.dp else 10.dp, vertical = if (isCompact) 0.dp else 8.dp)
                    ) {
                        val contentWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
                        val minPanePx = with(LocalDensity.current) { 260.dp.toPx() }

                        when {
                            isTabletop -> {
                                // Foldable half-opened horizontal tabletop: map/stops on top half, controls on bottom half
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize().semantics { testTag = "tabletop_layout" }
                                ) {
                                    PaneSurface(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        StopsAndMapPane(
                                            state = state,
                                            onSelectStop = onSelectStop,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps
                                        )
                                    }
                                    PaneSurface(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        PrimaryDestinationContent(
                                            activeTab = activeTab,
                                            state = state,
                                            chargeCurveEngine = chargeCurveEngine,
                                            onSelectVehicle = onSelectVehicle,
                                            onSaveCustomVehicle = onSaveCustomVehicle,
                                            onDeleteCustomVehicle = onDeleteCustomVehicle,
                                            onToggleNacsAdapter = onToggleNacsAdapter,
                                            onOriginChange = onOriginChange,
                                            onDestinationChange = onDestinationChange,
                                            onSwapEndpoints = onSwapEndpoints,
                                            onApplyPreset = onApplyPreset,
                                            onRecalculate = onRecalculate,
                                            onUpdateConditions = onUpdateConditions,
                                            onSelectStop = onSelectStop,
                                            onToggleSyncToCar = onToggleSyncToCar,
                                            onSaveNetworkRule = onSaveNetworkRule,
                                            onResetNetworkRules = onResetNetworkRules,
                                            onSaveApiKeys = onSaveApiKeys,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps,
                                            onExportJson = onExportJson,
                                            onImportJson = onImportJson,
                                            onPrintTrip = onPrintTrip,
                                            onOpenNewWindow = onOpenNewWindow,
                                            onShowShortcuts = { showShortcutsDialog = true }
                                        )
                                    }
                                }
                            }

                            isCompact -> {
                                PrimaryDestinationContent(
                                    activeTab = activeTab,
                                    state = state,
                                    chargeCurveEngine = chargeCurveEngine,
                                    onSelectVehicle = onSelectVehicle,
                                    onSaveCustomVehicle = onSaveCustomVehicle,
                                    onDeleteCustomVehicle = onDeleteCustomVehicle,
                                    onToggleNacsAdapter = onToggleNacsAdapter,
                                    onOriginChange = onOriginChange,
                                    onDestinationChange = onDestinationChange,
                                    onSwapEndpoints = onSwapEndpoints,
                                    onApplyPreset = onApplyPreset,
                                    onRecalculate = onRecalculate,
                                    onUpdateConditions = onUpdateConditions,
                                    onSelectStop = onSelectStop,
                                    onToggleSyncToCar = onToggleSyncToCar,
                                    onSaveNetworkRule = onSaveNetworkRule,
                                    onResetNetworkRules = onResetNetworkRules,
                                    onSaveApiKeys = onSaveApiKeys,
                                    onNavigateStop = onNavigateStop,
                                    onOpenMultiStopMaps = onOpenMultiStopMaps,
                                    onExportJson = onExportJson,
                                    onImportJson = onImportJson,
                                    onPrintTrip = onPrintTrip,
                                    onOpenNewWindow = onOpenNewWindow,
                                    onShowShortcuts = { showShortcutsDialog = true }
                                )
                            }

                            isExpanded3Pane -> {
                                // >= 1360.dp Desktop: 3 panes (Active Workspace | Stops & Map | Charge Curve & Cost Insights)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize().semantics { testTag = "three_pane_layout" }
                                ) {
                                    PaneSurface(modifier = Modifier.weight(0.34f).fillMaxHeight()) {
                                        PrimaryDestinationContent(
                                            activeTab = if (activeTab == AppDestination.STOPS) AppDestination.PLAN else activeTab,
                                            state = state,
                                            chargeCurveEngine = chargeCurveEngine,
                                            onSelectVehicle = onSelectVehicle,
                                            onSaveCustomVehicle = onSaveCustomVehicle,
                                            onDeleteCustomVehicle = onDeleteCustomVehicle,
                                            onToggleNacsAdapter = onToggleNacsAdapter,
                                            onOriginChange = onOriginChange,
                                            onDestinationChange = onDestinationChange,
                                            onSwapEndpoints = onSwapEndpoints,
                                            onApplyPreset = onApplyPreset,
                                            onRecalculate = onRecalculate,
                                            onUpdateConditions = onUpdateConditions,
                                            onSelectStop = onSelectStop,
                                            onToggleSyncToCar = onToggleSyncToCar,
                                            onSaveNetworkRule = onSaveNetworkRule,
                                            onResetNetworkRules = onResetNetworkRules,
                                            onSaveApiKeys = onSaveApiKeys,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps,
                                            onExportJson = onExportJson,
                                            onImportJson = onImportJson,
                                            onPrintTrip = onPrintTrip,
                                            onOpenNewWindow = onOpenNewWindow,
                                            onShowShortcuts = { showShortcutsDialog = true }
                                        )
                                    }
                                    PaneSurface(modifier = Modifier.weight(0.38f).fillMaxHeight()) {
                                        StopsAndMapPane(
                                            state = state,
                                            onSelectStop = onSelectStop,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps
                                        )
                                    }
                                    PaneSurface(modifier = Modifier.weight(0.28f).fillMaxHeight()) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxSize().padding(14.dp)
                                        ) {
                                            Text("Vehicle Curve & Holds", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                            ChargeCurveChartCard(
                                                vehicle = state.selectedVehicle,
                                                chargeCurveEngine = chargeCurveEngine
                                            )
                                            state.plannedTrip?.let { trip ->
                                                TripCostSummaryCard(
                                                    summary = trip.costSummary,
                                                    stopCount = trip.stops.size
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            else -> {
                                // 600..1359.dp Medium / Googlebook / Book Foldable: 2 panes with draggable divider
                                val effectiveSplit = if (isBook) 0.50f else state.paneSplitFraction
                                Row(
                                    modifier = Modifier.fillMaxSize().semantics {
                                        testTag = if (isBook) "book_layout" else "two_pane_layout"
                                    }
                                ) {
                                    PaneSurface(
                                        modifier = Modifier
                                            .weight(effectiveSplit)
                                            .fillMaxHeight()
                                            .semantics { testTag = "primary_pane" }
                                    ) {
                                        PrimaryDestinationContent(
                                            activeTab = if (activeTab == AppDestination.STOPS) AppDestination.PLAN else activeTab,
                                            state = state,
                                            chargeCurveEngine = chargeCurveEngine,
                                            onSelectVehicle = onSelectVehicle,
                                            onSaveCustomVehicle = onSaveCustomVehicle,
                                            onDeleteCustomVehicle = onDeleteCustomVehicle,
                                            onToggleNacsAdapter = onToggleNacsAdapter,
                                            onOriginChange = onOriginChange,
                                            onDestinationChange = onDestinationChange,
                                            onSwapEndpoints = onSwapEndpoints,
                                            onApplyPreset = onApplyPreset,
                                            onRecalculate = onRecalculate,
                                            onUpdateConditions = onUpdateConditions,
                                            onSelectStop = onSelectStop,
                                            onToggleSyncToCar = onToggleSyncToCar,
                                            onSaveNetworkRule = onSaveNetworkRule,
                                            onResetNetworkRules = onResetNetworkRules,
                                            onSaveApiKeys = onSaveApiKeys,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps,
                                            onExportJson = onExportJson,
                                            onImportJson = onImportJson,
                                            onPrintTrip = onPrintTrip,
                                            onOpenNewWindow = onOpenNewWindow,
                                            onShowShortcuts = { showShortcutsDialog = true }
                                        )
                                    }
                                    DraggablePaneDivider(
                                        totalWidthPx = contentWidthPx,
                                        currentFraction = effectiveSplit,
                                        minPaneWidthPx = minPanePx,
                                        onFractionChange = onUpdatePaneSplitFraction,
                                        modifier = Modifier.semantics { testTag = "pane_divider" }
                                    )
                                    PaneSurface(
                                        modifier = Modifier
                                            .weight(1f - effectiveSplit)
                                            .fillMaxHeight()
                                            .semantics { testTag = "secondary_pane" }
                                    ) {
                                        StopsAndMapPane(
                                            state = state,
                                            onSelectStop = onSelectStop,
                                            onNavigateStop = onNavigateStop,
                                            onOpenMultiStopMaps = onOpenMultiStopMaps
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showShortcutsDialog) {
        BoundedEscapeDialog(onDismissRequest = { showShortcutsDialog = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Text("Keyboard Shortcuts", style = MaterialTheme.typography.headlineSmall)
                ShortcutRow("F1", "Show / hide keyboard shortcuts")
                ShortcutRow("Ctrl + R", "Recalculate EV route & live weather")
                ShortcutRow("Ctrl + S", "Toggle Start / Sync to Android Auto")
                ShortcutRow("Ctrl + P", "Print / export PDF trip sheet")
                ShortcutRow("Ctrl + 1..5", "Switch Plan, Stops, Garage, Rates, Sync")
                ShortcutRow("Ctrl + Scroll", "Zoom interactive route map preview")
                ShortcutRow("Esc", "Dismiss active dialog or menu")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { showShortcutsDialog = false },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }
}

@Composable
private fun VoltRouteTopBar(
    state: EvTripUiState,
    onPrintTrip: () -> Unit,
    onShowShortcuts: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().statusBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ElectricCar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "VoltRoute EV",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            // Live Online/Offline connectivity badge
            Surface(
                shape = CircleShape,
                color = if (state.isOnline) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (state.isOnline) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = if (state.isOnline) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (state.isOnline) "Online" else "Offline",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        color = if (state.isOnline) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            DesktopTooltipIconButton(
                tooltip = "Print PDF trip sheet (Ctrl+P)",
                enabled = state.plannedTrip != null,
                onClick = onPrintTrip
            ) {
                Icon(Icons.Default.Print, contentDescription = "Print PDF trip sheet")
            }

            DesktopTooltipIconButton(
                tooltip = "Keyboard shortcuts (F1)",
                onClick = onShowShortcuts
            ) {
                Icon(Icons.Default.Keyboard, contentDescription = "Keyboard shortcuts")
            }
        }
    }
}

@Composable
private fun PaneSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.clip(RoundedCornerShape(20.dp))
    ) {
        content()
    }
}

@Composable
private fun PrimaryDestinationContent(
    activeTab: AppDestination,
    state: EvTripUiState,
    chargeCurveEngine: ChargeCurveEngine,
    onSelectVehicle: (String) -> Unit,
    onSaveCustomVehicle: (EvVehicle) -> Unit,
    onDeleteCustomVehicle: (String) -> Unit,
    onToggleNacsAdapter: () -> Unit,
    onOriginChange: (String) -> Unit,
    onDestinationChange: (String) -> Unit,
    onSwapEndpoints: () -> Unit,
    onApplyPreset: (CorridorPreset) -> Unit,
    onRecalculate: () -> Unit,
    onUpdateConditions: ((TripConditions) -> TripConditions) -> Unit,
    onSelectStop: (Int) -> Unit,
    onToggleSyncToCar: () -> Unit,
    onSaveNetworkRule: (NetworkPricingRule) -> Unit,
    onResetNetworkRules: () -> Unit,
    onSaveApiKeys: (String, String) -> Unit,
    onNavigateStop: (ChargingStation) -> Unit,
    onOpenMultiStopMaps: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onPrintTrip: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onShowShortcuts: () -> Unit
) {
    when (activeTab) {
        AppDestination.PLAN -> TripPlannerPane(
            state = state,
            onSelectVehicle = onSelectVehicle,
            onToggleNacsAdapter = onToggleNacsAdapter,
            onOriginChange = onOriginChange,
            onDestinationChange = onDestinationChange,
            onSwapEndpoints = onSwapEndpoints,
            onApplyPreset = onApplyPreset,
            onRecalculate = onRecalculate,
            onUpdateConditions = onUpdateConditions,
            onToggleSyncToCar = onToggleSyncToCar,
            onOpenMultiStopMaps = onOpenMultiStopMaps
        )
        AppDestination.STOPS -> StopsAndMapPane(
            state = state,
            onSelectStop = onSelectStop,
            onNavigateStop = onNavigateStop,
            onOpenMultiStopMaps = onOpenMultiStopMaps
        )
        AppDestination.GARAGE -> VehicleGaragePane(
            state = state,
            chargeCurveEngine = chargeCurveEngine,
            onSelectVehicle = onSelectVehicle,
            onSaveCustomVehicle = onSaveCustomVehicle,
            onDeleteCustomVehicle = onDeleteCustomVehicle
        )
        AppDestination.RATES -> NetworkPricingPane(
            state = state,
            onSaveRule = onSaveNetworkRule,
            onResetDefaults = onResetNetworkRules
        )
        AppDestination.SYNC -> SyncAndSettingsPane(
            state = state,
            onToggleSyncToCar = onToggleSyncToCar,
            onSaveApiKeys = onSaveApiKeys,
            onOpenMultiStopMaps = onOpenMultiStopMaps,
            onExportJson = onExportJson,
            onImportJson = onImportJson,
            onPrintTrip = onPrintTrip,
            onOpenNewWindow = onOpenNewWindow,
            onShowShortcuts = onShowShortcuts
        )
    }
}

@Composable
private fun ShortcutRow(keys: String, description: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                text = keys,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

private fun AppDestination.icon() = when (this) {
    AppDestination.PLAN -> Icons.Default.Route
    AppDestination.STOPS -> Icons.Default.EvStation
    AppDestination.GARAGE -> Icons.Default.ElectricCar
    AppDestination.RATES -> Icons.Default.AttachMoney
    AppDestination.SYNC -> Icons.Default.DirectionsCar
}
