package com.voltroute.evplanner.ui

import android.app.Application
import android.graphics.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.layout.FoldingFeature
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.ui.state.EvTripUiState
import com.voltroute.evplanner.ui.theme.VoltRouteTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AdaptiveComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun buildRichSampleState(): EvTripUiState {
        val bolt = SeedCatalog.defaultVehicles.first { it.id == SeedCatalog.DEFAULT_VEHICLE_ID }
        val route = RouteSummary(
            originName = "Chicago, IL",
            destinationName = "Minneapolis, MN",
            origin = LatLngPoint(41.8781, -87.6298),
            destination = LatLngPoint(44.9778, -93.2650),
            totalDistanceMiles = 410.0,
            baseDriveDurationMinutes = 370,
            polyline = listOf(LatLngPoint(41.8781, -87.6298), LatLngPoint(43.1257, -89.3067), LatLngPoint(44.9778, -93.2650)),
            elevationGainFeet = 800.0,
            providerName = "Offline Highway Model"
        )
        val stations = CorridorStationCatalog.findStationsAlongRoute(route)
        val planned = StopSchedulerEngine().planTrip(
            vehicle = bolt,
            conditions = TripConditions(),
            route = route,
            candidateStations = stations,
            networkRules = SeedCatalog.defaultNetworkRules
        )
        return EvTripUiState(
            vehicles = SeedCatalog.defaultVehicles,
            selectedVehicle = bolt,
            networkRules = SeedCatalog.defaultNetworkRules,
            plannedTrip = planned,
            allCandidateStations = stations,
            selectedStopIndex = planned.stops.firstOrNull()?.stopIndex
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun compactViewport_showsBottomNavBarAnd48dpInteractiveTargets() {
        val state = buildRichSampleState()
        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                RenderSampleApp(state = state)
            }
        }

        composeRule.onNodeWithTag("bottom_nav_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_rail").assertDoesNotExist()
        composeRule.onNodeWithText("2023 Chevrolet Bolt EUV", substring = true).assertIsDisplayed()

        // Sweep unclipped interactive clickables to ensure >= 48dp minimum touch targets
        val clickables = composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("Expected interactive controls", clickables.isNotEmpty())
        clickables.forEach { node ->
            val density = composeRule.density.density
            val widthDp = node.size.width / density
            val heightDp = node.size.height / density
            if (widthDp > 1f && heightDp > 1f) {
                assertTrue(
                    "Interactive node too small: ${widthDp}dp x ${heightDp}dp (${node.config})",
                    widthDp >= 48f && heightDp >= 48f
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun mediumViewport_showsNavRailAndTwoPanesWithoutBottomBar() {
        val state = buildRichSampleState()
        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                RenderSampleApp(state = state)
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("two_pane_layout").assertIsDisplayed()
        composeRule.onNodeWithTag("pane_divider").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun wideDesktopViewport_supportsKeyboardShortcutsAndEscapeDismissAndTextFocusYield() {
        var originVal = "Chicago, IL"
        val state = buildRichSampleState()
        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                RenderSampleApp(
                    state = state.copy(originQuery = originVal),
                    onOriginChange = { originVal = it }
                )
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()

        // F1 opens keyboard shortcuts dialog; Esc dismisses with zero prior Tabs
        composeRule.onNodeWithTag("two_pane_layout").performKeyInput { pressKey(Key.F1) }
        composeRule.onNodeWithText("Keyboard Shortcuts").assertIsDisplayed()
        composeRule.onNodeWithText("Keyboard Shortcuts").performKeyInput { pressKey(Key.Escape) }
        composeRule.onNodeWithText("Keyboard Shortcuts").assertDoesNotExist()

        // TextField receives typed text cleanly without global shortcut interception
        composeRule.onNodeWithTag("origin_input").performClick()
        composeRule.onNodeWithTag("origin_input").performTextInput("?")
        assertTrue(originVal.contains("?"))
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun foldableTabletopPosture_rendersTabletopSplitLayout() {
        val state = buildRichSampleState()
        val tabletopFeature = object : FoldingFeature {
            override val bounds: Rect = Rect(0, 400, 860, 408)
            override val isSeparating: Boolean = true
            override val occlusionType: FoldingFeature.OcclusionType = FoldingFeature.OcclusionType.NONE
            override val orientation: FoldingFeature.Orientation = FoldingFeature.Orientation.HORIZONTAL
            override val state: FoldingFeature.State = FoldingFeature.State.HALF_OPENED
        }

        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                RenderSampleApp(state = state, foldingFeature = tabletopFeature)
            }
        }

        composeRule.onNodeWithTag("tabletop_layout").assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable
    private fun RenderSampleApp(
        state: EvTripUiState,
        foldingFeature: FoldingFeature? = null,
        onOriginChange: (String) -> Unit = {}
    ) {
        VoltRouteApp(
            state = state,
            chargeCurveEngine = ChargeCurveEngine(),
            foldingFeature = foldingFeature,
            onSelectVehicle = {},
            onSaveCustomVehicle = {},
            onDeleteCustomVehicle = {},
            onToggleNacsAdapter = {},
            onOriginChange = onOriginChange,
            onDestinationChange = {},
            onSwapEndpoints = {},
            onApplyPreset = {},
            onRecalculate = {},
            onUpdateConditions = {},
            onSelectStop = {},
            onToggleSyncToCar = {},
            onSaveNetworkRule = {},
            onResetNetworkRules = {},
            onSaveApiKeys = { _, _ -> },
            onUpdatePaneSplitFraction = {},
            onNavigateStop = {},
            onOpenMultiStopMaps = {},
            onExportJson = {},
            onImportJson = {},
            onPrintTrip = {},
            onOpenNewWindow = {},
            onClearMessage = {}
        )
    }
}
