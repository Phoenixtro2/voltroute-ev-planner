package com.voltroute.evplanner

import android.app.assist.AssistContent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.lifecycleScope
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.voltroute.evplanner.core.data.sync.GoogleSignInHelper
import com.voltroute.evplanner.core.data.update.ApkUpdateDownloader
import com.voltroute.evplanner.ui.VoltRouteApp
import com.voltroute.evplanner.ui.handoff.MapsHandoffHelper
import com.voltroute.evplanner.ui.handoff.TripPdfPrinter
import com.voltroute.evplanner.ui.state.EvTripViewModel
import com.voltroute.evplanner.ui.theme.VoltRouteTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: EvTripViewModel by viewModels {
        val container = (application as VoltRouteApplication).container
        EvTripViewModel.Factory(
            vehicleRepository = container.vehicleRepository,
            networkRuleRepository = container.networkRuleRepository,
            tripRepository = container.tripRepository,
            preferencesRepository = container.preferencesRepository,
            routingRepository = container.routingRepository,
            chargerRepository = container.chargerRepository,
            geocodingRepository = container.geocodingRepository,
            verifiedLocationDao = container.verifiedLocationDao,
            tripSyncRepository = container.tripSyncRepository,
            updateCheckerRepository = container.updateCheckerRepository,
            stopSchedulerEngine = container.stopSchedulerEngine,
            chargeCurveEngine = container.chargeCurveEngine,
            rangeDeratingEngine = container.rangeDeratingEngine
        )
    }

    private val exportTripLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch {
                val payload = viewModel.exportTripHistoryBackupJson() ?: return@launch
                runCatching {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    }
                    viewModel.setStatusFeedback("Exported Trip History backup JSON")
                }
            }
        }
    }

    private val importTripLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            importFromUri(uri)
        }
    }

    override fun onStart() {
        super.onStart()
        (application as? VoltRouteApplication)?.container?.tripSyncRepository?.startForegroundListener()
    }

    override fun onStop() {
        (application as? VoltRouteApplication)?.container?.tripSyncRepository?.stopForegroundListener()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        addOnNewIntentListener { newIntent ->
            handleIncomingIntent(newIntent)
        }

        setContent {
            VoltRouteTheme {
                val uiState by viewModel.uiState.collectAsState()

                val foldingFeature by produceState<FoldingFeature?>(initialValue = null, this@MainActivity) {
                    WindowInfoTracker.getOrCreate(this@MainActivity)
                        .windowLayoutInfo(this@MainActivity)
                        .collect { info ->
                            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        }
                }

                DisposableEffect(this@MainActivity) {
                    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            viewModel.setOnlineStatus(true)
                        }

                        override fun onLost(network: Network) {
                            val active = cm?.activeNetwork
                            val caps = active?.let { cm.getNetworkCapabilities(it) }
                            val connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                            viewModel.setOnlineStatus(connected)
                        }
                    }
                    val initialCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
                    viewModel.setOnlineStatus(
                        initialCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != false
                    )
                    runCatching { cm?.registerDefaultNetworkCallback(callback) }
                    onDispose {
                        runCatching { cm?.unregisterNetworkCallback(callback) }
                    }
                }

                VoltRouteApp(
                    state = uiState,
                    chargeCurveEngine = viewModel.chargeCurveEngine,
                    foldingFeature = foldingFeature,
                    onSelectVehicle = viewModel::selectVehicle,
                    onSaveCustomVehicle = viewModel::saveCustomVehicle,
                    onDeleteCustomVehicle = viewModel::deleteCustomVehicle,
                    onToggleNacsAdapter = viewModel::toggleNacsAdapter,
                    onOriginChange = viewModel::updateOrigin,
                    onDestinationChange = viewModel::updateDestination,
                    onSearchVerify = viewModel::openVerificationForSearch,
                    onSuggestionTapped = viewModel::onSuggestionTapped,
                    onConfirmVerifiedLocation = viewModel::confirmVerifiedLocation,
                    onDismissVerification = viewModel::dismissVerificationSheet,
                    onSwapEndpoints = viewModel::swapEndpoints,
                    onApplyPreset = viewModel::applyCorridorPreset,
                    onPlanRoute = viewModel::requestPlanRouteWithVerificationGuard,
                    onUpdateConditions = viewModel::updateConditions,
                    onSelectStop = viewModel::selectStop,
                    onToggleSyncToCar = viewModel::toggleSyncToCar,
                    onSendSavedTripToCar = viewModel::sendSavedTripToCar,
                    onRerunSavedTripLiveWeather = viewModel::rerunSavedTripWithLiveWeather,
                    onTogglePinTrip = viewModel::togglePinTrip,
                    onDeleteSavedTrip = viewModel::deleteSavedTrip,
                    onSyncTripsNow = viewModel::syncTripsNow,
                    onSignInGoogle = {
                        lifecycleScope.launch {
                            GoogleSignInHelper.requestGoogleIdToken(this@MainActivity)
                                .onSuccess { token -> viewModel.signInWithGoogleToken(token) }
                                .onFailure { err -> viewModel.setStatusFeedback(err.message ?: "Google Sign-In unavailable") }
                        }
                    },
                    onSignOutGoogle = viewModel::signOutCloudSync,
                    onSaveNetworkRule = viewModel::saveNetworkRule,
                    onResetNetworkRules = viewModel::resetNetworkRules,
                    onSaveApiKeys = viewModel::saveApiKeys,
                    onSaveGitHubConfig = viewModel::saveGitHubUpdateConfig,
                    onCheckForUpdates = viewModel::checkForUpdatesManual,
                    onDismissUpdateBanner = viewModel::dismissUpdateBanner,
                    onOpenUpdateInGitHub = { info ->
                        ApkUpdateDownloader.openReleaseInBrowserOrObtainium(this@MainActivity, info.htmlUrl)
                    },
                    onDownloadUpdateApk = { info ->
                        val url = info.apkDownloadUrl ?: return@VoltRouteApp
                        ApkUpdateDownloader.startApkDownloadAndInstall(
                            activity = this@MainActivity,
                            downloadUrl = url,
                            fileName = info.apkFileName ?: "VoltRouteEV-v${info.latestVersionName}.apk",
                            githubToken = uiState.githubToken,
                            onStatus = viewModel::setStatusFeedback
                        )
                    },
                    onUpdatePaneSplitFraction = viewModel::updatePaneSplitFraction,
                    onNavigateStop = { station ->
                        MapsHandoffHelper.navigateToStop(this@MainActivity, station)
                    },
                    onOpenMultiStopMaps = {
                        uiState.plannedTrip?.let { trip ->
                            MapsHandoffHelper.openMultiStopRoute(this@MainActivity, trip)
                        }
                    },
                    onExportJson = {
                        exportTripLauncher.launch("voltroute_trip_history_backup.json")
                    },
                    onImportJson = {
                        importTripLauncher.launch(arrayOf("application/json", "text/plain"))
                    },
                    onPrintTrip = {
                        uiState.plannedTrip?.let { trip ->
                            TripPdfPrinter.printTripSheet(this@MainActivity, trip)
                        }
                    },
                    onOpenNewWindow = { openAdjacentWindow() },
                    onClearMessage = viewModel::clearStatusMessage
                )
            }
        }
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int
    ) {
        val shortcuts = listOf(
            KeyboardShortcutInfo("Show Keyboard Shortcuts", KeyEvent.KEYCODE_F1, 0),
            KeyboardShortcutInfo("Verify & Recalculate EV Route", KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Toggle Sync to Android Auto", KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Print PDF Trip Sheet", KeyEvent.KEYCODE_P, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Plan Tab", KeyEvent.KEYCODE_1, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Trip History Tab", KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Stops Tab", KeyEvent.KEYCODE_3, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("EV Garage & Rates Tab", KeyEvent.KEYCODE_4, KeyEvent.META_CTRL_ON),
            KeyboardShortcutInfo("Sync & Updates Tab", KeyEvent.KEYCODE_5, KeyEvent.META_CTRL_ON)
        )
        data?.add(KeyboardShortcutGroup("VoltRoute EV", shortcuts))
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        val trip = viewModel.uiState.value.plannedTrip ?: return
        outContent.webUri = MapsHandoffHelper.buildMultiStopRouteUri(trip)
    }

    private fun openAdjacentWindow() {
        val adjacentIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_MULTIPLE_TASK
            )
        }
        startActivity(adjacentIntent)
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_VIEW) return
        val uri = incoming.data ?: return
        if (uri.scheme == "content" || uri.scheme == "file") {
            importFromUri(uri)
        }
    }

    private fun importFromUri(uri: Uri) {
        val json = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull() ?: return
        viewModel.importTripSnapshotJson(json)
    }
}
