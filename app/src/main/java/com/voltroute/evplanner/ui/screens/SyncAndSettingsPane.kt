package com.voltroute.evplanner.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.BuildConfig
import com.voltroute.evplanner.core.data.update.ApkUpdateDownloader
import com.voltroute.evplanner.core.data.update.ReleaseUpdateInfo
import com.voltroute.evplanner.ui.components.VerticalScrollStateBar
import com.voltroute.evplanner.ui.components.trackTextInputFocus
import com.voltroute.evplanner.ui.state.EvTripUiState

@Composable
fun SyncAndSettingsPane(
    state: EvTripUiState,
    onToggleSyncToCar: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSignOutGoogle: () -> Unit,
    onSyncTripsNow: () -> Unit,
    onSaveApiKeys: (String, String, String) -> Unit,
    onSaveGitHubConfig: (String, String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenUpdateInGitHub: (ReleaseUpdateInfo) -> Unit,
    onDownloadUpdateApk: (ReleaseUpdateInfo) -> Unit,
    onOpenMultiStopMaps: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onPrintTrip: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onShowShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var nlrKeyDraft by rememberSaveable(state.nlrApiKey) { mutableStateOf(state.nlrApiKey) }
    var googleRoutesKeyDraft by rememberSaveable(state.googleRoutesApiKey) { mutableStateOf(state.googleRoutesApiKey) }
    var googlePlacesKeyDraft by rememberSaveable(state.googlePlacesApiKey) { mutableStateOf(state.googlePlacesApiKey) }
    var githubRepoDraft by rememberSaveable(state.githubRepoSlug) { mutableStateOf(state.githubRepoSlug) }
    var githubTokenDraft by rememberSaveable(state.githubToken) { mutableStateOf(state.githubToken) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 24.dp)
        ) {
            // 1. Cross-Device Cloud Sync Card (Offline-First Room + Firestore)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cross-Device Cloud Sync",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = state.syncAccountState.statusBadgeLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { testTag = "sync_account_status" }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
                        if (state.syncAccountState.isSignedIn) {
                            FilledTonalButton(
                                onClick = onSyncTripsNow,
                                modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Now", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onSignOutGoogle,
                                modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Text("Sign Out", maxLines = 1, softWrap = false)
                            }
                        } else {
                            Button(
                                onClick = onSignInGoogle,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Text("Sign in with Google to Sync", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // 2. Android Auto Live Sync Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (state.isSyncedToCar) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (state.isSyncedToCar) Icons.Default.CloudDone else Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Start / Sync to Android Auto",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (state.isSyncedToCar) {
                                        "Live Room + StateFlow sync active on car head unit"
                                    } else {
                                        "Enable to push scheduled stops & holds to Android Auto"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = state.isSyncedToCar,
                            onCheckedChange = { onToggleSyncToCar() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onOpenMultiStopMaps,
                        enabled = state.plannedTrip != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 480.dp)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Full Trip in Google Maps")
                    }
                }
            }

            // 3. About & Updates (Version Tracking + GitHub Release Checker)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "About & Updates",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text(
                        text = "v${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE} · ${ApkUpdateDownloader.deviceAbiSummary()}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { testTag = "about_version_text" }
                    )

                    val update = state.availableUpdate
                    if (update != null && update.isUpdateAvailable) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "Update Available: v${update.latestVersionName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = update.releaseNotes.take(220),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onDownloadUpdateApk(update) },
                                        enabled = !update.apkDownloadUrl.isNullOrBlank(),
                                        modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download APK", maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = { onOpenUpdateInGitHub(update) },
                                        modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Text("Obtainium / GitHub", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = githubRepoDraft,
                        onValueChange = { githubRepoDraft = it },
                        label = { Text("GitHub Repo (owner/repo)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp).trackTextInputFocus()
                    )

                    OutlinedTextField(
                        value = githubTokenDraft,
                        onValueChange = { githubTokenDraft = it },
                        label = { Text("GitHub Token (optional, encrypted in DataStore)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp).trackTextInputFocus()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
                        FilledTonalButton(
                            onClick = { onSaveGitHubConfig(githubRepoDraft, githubTokenDraft) },
                            modifier = Modifier.weight(1f).defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Text("Save Repo", maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = onCheckForUpdates,
                            enabled = !state.isCheckingUpdates,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics { testTag = "check_updates_button" }
                        ) {
                            Text(
                                text = if (state.isCheckingUpdates) "Checking…" else "Check for Updates",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 4. Optional Live Data Provider API Keys
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Live Data Providers (Optional Keys)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Defaults to free Photon geocoding, OSRM routing, Open-Meteo weather, and corridor stations. Drop in API keys anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = nlrKeyDraft,
                        onValueChange = { nlrKeyDraft = it },
                        label = { Text("NLR Alt-Fuel Stations API Key (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp).trackTextInputFocus()
                    )

                    OutlinedTextField(
                        value = googleRoutesKeyDraft,
                        onValueChange = { googleRoutesKeyDraft = it },
                        label = { Text("Google Routes API Key (optional drop-in)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp).trackTextInputFocus()
                    )

                    OutlinedTextField(
                        value = googlePlacesKeyDraft,
                        onValueChange = { googlePlacesKeyDraft = it },
                        label = { Text("Google Places API (New) Key (optional drop-in)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp).trackTextInputFocus()
                    )

                    Button(
                        onClick = { onSaveApiKeys(nlrKeyDraft, googleRoutesKeyDraft, googlePlacesKeyDraft) },
                        modifier = Modifier
                            .widthIn(max = 480.dp)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save & Refresh Data")
                    }
                }
            }

            // 5. Trip History Backup, Print & Workspace
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Trip History Backup, Print & Workspace",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onExportJson,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export History", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onImportJson,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import History", maxLines = 1, softWrap = false)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onPrintTrip,
                            enabled = state.plannedTrip != null,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .semantics { testTag = "print_trip_button" }
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Print PDF", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = onOpenNewWindow,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("New Window", maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedButton(
                        onClick = onShowShortcuts,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 480.dp)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Default.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Keyboard Shortcuts (F1)")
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
