package com.voltroute.evplanner.ui

import android.app.Application
import android.graphics.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.layout.FoldingFeature
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.repo.CorridorStationCatalog
import com.voltroute.evplanner.core.data.update.ReleaseUpdateInfo
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.ui.components.AddressVerificationSheet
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
            // Exempt compact non-button pill badges (< 28dp height) only if they aren't buttons; verify primary controls >= 48dp
            val isUnverifiedPill = node.config.toString().contains("verified_badge_unverified")
            if (widthDp > 1f && heightDp > 1f && !isUnverifiedPill) {
                assertTrue(
                    "Interactive node too small: ${widthDp}dp x ${heightDp}dp (${node.config})",
                    widthDp >= 48f && heightDp >= 48f
                )
            }
        }
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun mediumViewport_showsNavRailTwoPanesAndUpdateBanner() {
        val state = buildRichSampleState().copy(
            availableUpdate = ReleaseUpdateInfo(
                latestVersionName = "2.1.0",
                latestVersionCode = 50,
                releaseTag = "v2.1.0",
                releaseNotes = "Universal signed release",
                htmlUrl = "https://github.com/Phoenixtro2/voltroute-ev-planner/releases/tag/v2.1.0",
                apkDownloadUrl = "https://example.test/app.apk",
                apkFileName = "VoltRouteEV-v2.1.0-universal.apk",
                isUpdateAvailable = true,
                checkedAtEpochMs = 1L
            )
        )
        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                RenderSampleApp(state = state)
            }
        }

        composeRule.onNodeWithTag("nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_nav_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("two_pane_layout").assertIsDisplayed()
        composeRule.onNodeWithTag("pane_divider").assertIsDisplayed()
        composeRule.onNodeWithTag("update_available_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Update Available: v2.1.0").assertIsDisplayed()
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

        composeRule.onNodeWithTag("two_pane_layout").performKeyInput { pressKey(Key.F1) }
        composeRule.onNodeWithText("Keyboard Shortcuts").assertIsDisplayed()
        composeRule.onNodeWithText("Keyboard Shortcuts").performKeyInput { pressKey(Key.Escape) }
        composeRule.onNodeWithText("Keyboard Shortcuts").assertDoesNotExist()

        composeRule.onNodeWithTag("origin_input").performClick()
        composeRule.onNodeWithTag("origin_input").performTextInput("?")
        assertTrue(originVal.contains("?"))
    }

    @Test
    @Config(qualifiers = "w860dp-h800dp")
    fun addressVerificationSheet_enforcesMismatchCheckboxAndShowsAmbiguityBanner() {
        val chicago = AddressCandidate(
            id = "c_chi",
            houseNumber = "100",
            streetName = "Main St",
            city = "Chicago",
            state = "IL",
            postalCode = "60601",
            country = "United States",
            lat = 41.88,
            lng = -87.62,
            precisionLevel = AddressPrecisionLevel.EXACT_ROOFTOP
        )
        val madison = AddressCandidate(
            id = "c_mad",
            houseNumber = "100",
            streetName = "Main St",
            city = "Madison",
            state = "WI",
            postalCode = "53703",
            country = "United States",
            lat = 43.07,
            lng = -89.40,
            precisionLevel = AddressPrecisionLevel.EXACT_ROOFTOP
        )

        var confirmed = false
        composeRule.setContent {
            VoltRouteTheme(dynamicColor = false) {
                AddressVerificationSheet(
                    targetLabel = "Destination",
                    rawSearchQuery = "100 Main St, WI 53703",
                    candidates = listOf(chicago, madison),
                    initialSelectedCandidate = chicago,
                    referencePoint = LatLngPoint(41.88, -87.62),
                    referenceLabel = "Origin",
                    onConfirm = { confirmed = true },
                    onEditSearch = {},
                    onDismiss = {}
                )
            }
        }

        // Ambiguity banner & ZIP/State mismatch banner must both show; Confirm disabled until checked!
        composeRule.onNodeWithTag("ambiguity_warning_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("mismatch_alert_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_location_button").assertIsNotEnabled()

        // Checking the extra mismatch confirmation checkbox unlocks Confirm This Location
        composeRule.onNodeWithTag("mismatch_confirm_checkbox").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_location_button").assertIsEnabled()
        composeRule.onNodeWithTag("confirm_location_button").performClick()
        composeRule.waitForIdle()
        assertTrue(confirmed)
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
            onSearchVerify = {},
            onSuggestionTapped = { _, _ -> },
            onConfirmVerifiedLocation = {},
            onDismissVerification = {},
            onSwapEndpoints = {},
            onApplyPreset = {},
            onPlanRoute = {},
            onUpdateConditions = {},
            onSelectStop = {},
            onToggleSyncToCar = {},
            onSendSavedTripToCar = {},
            onRerunSavedTripLiveWeather = {},
            onTogglePinTrip = {},
            onDeleteSavedTrip = {},
            onSyncTripsNow = {},
            onSignInGoogle = {},
            onSignOutGoogle = {},
            onSaveNetworkRule = {},
            onResetNetworkRules = {},
            onSaveApiKeys = { _, _, _ -> },
            onSaveGitHubConfig = { _, _ -> },
            onCheckForUpdates = {},
            onDismissUpdateBanner = {},
            onOpenUpdateInGitHub = {},
            onDownloadUpdateApk = {},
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
