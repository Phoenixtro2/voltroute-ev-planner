package com.voltroute.evplanner.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.model.ChargeCurvePoint
import com.voltroute.evplanner.core.model.ConnectorType
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.ui.components.BoundedEscapeDialog
import com.voltroute.evplanner.ui.components.ChargeCurveChartCard
import com.voltroute.evplanner.ui.components.DesktopTooltipIconButton
import com.voltroute.evplanner.ui.components.VerticalScrollStateBar
import com.voltroute.evplanner.ui.components.trackTextInputFocus
import com.voltroute.evplanner.ui.state.EvTripUiState
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun VehicleGaragePane(
    state: EvTripUiState,
    chargeCurveEngine: ChargeCurveEngine,
    onSelectVehicle: (String) -> Unit,
    onSaveCustomVehicle: (EvVehicle) -> Unit,
    onDeleteCustomVehicle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var showCustomDialog by rememberSaveable { mutableStateOf(false) }

    // RememberSaveable draft fields so configuration changes / recreate() preserve dialog edits
    var draftYear by rememberSaveable { mutableStateOf("2025") }
    var draftMake by rememberSaveable { mutableStateOf("") }
    var draftModel by rememberSaveable { mutableStateOf("") }
    var draftUsableKwh by rememberSaveable { mutableStateOf("75") }
    var draftVoltage by rememberSaveable { mutableStateOf("400") }
    var draftEpaMiles by rememberSaveable { mutableStateOf("280") }
    var draftPeakKw by rememberSaveable { mutableStateOf("180") }
    var draftConnector by rememberSaveable { mutableStateOf(ConnectorType.CCS1.name) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 22.dp, top = 12.dp, bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "EV Garage & Charge Curves",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { showCustomDialog = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics { testTag = "add_custom_ev_button" }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Custom EV", maxLines = 1, softWrap = false)
                }
            }

            ChargeCurveChartCard(
                vehicle = state.selectedVehicle,
                chargeCurveEngine = chargeCurveEngine
            )

            state.vehicles.forEach { vehicle ->
                val selected = vehicle.id == state.selectedVehicle.id
                val interactionSource = remember { MutableInteractionSource() }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(interactionSource = interactionSource, indication = null) {
                            onSelectVehicle(vehicle.id)
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            Icons.Default.DirectionsCar,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = vehicle.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${vehicle.batteryUsableKwh.roundToInt()} kWh usable • ${vehicle.packVoltageV}V • ${vehicle.nativeConnector.displayName} • EPA ${vehicle.epaRangeMiles.roundToInt()} mi • ${vehicle.peakDcfcKw.roundToInt()} kW peak",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (vehicle.notes.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = vehicle.notes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (vehicle.isCustom) {
                            DesktopTooltipIconButton(
                                tooltip = "Delete custom EV",
                                onClick = { onDeleteCustomVehicle(vehicle.id) }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete custom EV")
                            }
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

    if (showCustomDialog) {
        BoundedEscapeDialog(
            onDismissRequest = { showCustomDialog = false },
            autoFocusContainer = false
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Add Custom EV Profile", style = MaterialTheme.typography.headlineSmall)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftYear,
                        onValueChange = { draftYear = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Year") },
                        singleLine = true,
                        modifier = Modifier.weight(0.35f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftMake,
                        onValueChange = { draftMake = it },
                        label = { Text("Make") },
                        singleLine = true,
                        modifier = Modifier.weight(0.65f).trackTextInputFocus().semantics { testTag = "custom_ev_make" }
                    )
                }

                OutlinedTextField(
                    value = draftModel,
                    onValueChange = { draftModel = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().trackTextInputFocus().semantics { testTag = "custom_ev_model" }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftUsableKwh,
                        onValueChange = { draftUsableKwh = it },
                        label = { Text("Usable kWh") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftVoltage,
                        onValueChange = { draftVoltage = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Pack V") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftEpaMiles,
                        onValueChange = { draftEpaMiles = it },
                        label = { Text("EPA Miles") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftPeakKw,
                        onValueChange = { draftPeakKw = it },
                        label = { Text("Peak kW") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ConnectorType.CCS1, ConnectorType.NACS).forEach { conn ->
                        FilterChip(
                            selected = draftConnector == conn.name,
                            onClick = { draftConnector = conn.name },
                            label = { Text(conn.displayName, maxLines = 1, softWrap = false) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { showCustomDialog = false },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val peak = (draftPeakKw.toDoubleOrNull() ?: 150.0).coerceIn(25.0, 400.0)
                            val usable = (draftUsableKwh.toDoubleOrNull() ?: 75.0).coerceIn(20.0, 220.0)
                            val epa = (draftEpaMiles.toDoubleOrNull() ?: 270.0).coerceIn(70.0, 600.0)
                            val custom = EvVehicle(
                                id = "custom_${UUID.randomUUID().toString().take(8)}",
                                year = draftYear.toIntOrNull() ?: 2025,
                                make = draftMake.trim().ifBlank { "Custom" },
                                model = draftModel.trim().ifBlank { "EV" },
                                batteryGrossKwh = usable * 1.05,
                                batteryUsableKwh = usable,
                                packVoltageV = (draftVoltage.toIntOrNull() ?: 400).coerceIn(250, 950),
                                nativeConnector = runCatching { ConnectorType.valueOf(draftConnector) }.getOrDefault(ConnectorType.CCS1),
                                epaRangeMiles = epa,
                                peakDcfcKw = peak,
                                isCustom = true,
                                notes = "User-defined custom EV profile.",
                                chargeCurve = listOf(
                                    ChargeCurvePoint(0, peak * 0.85),
                                    ChargeCurvePoint(10, peak * 0.96),
                                    ChargeCurvePoint(30, peak),
                                    ChargeCurvePoint(50, peak * 0.88),
                                    ChargeCurvePoint(65, peak * 0.65),
                                    ChargeCurvePoint(80, peak * 0.42),
                                    ChargeCurvePoint(90, peak * 0.22),
                                    ChargeCurvePoint(100, (peak * 0.10).coerceAtLeast(6.0))
                                )
                            )
                            onSaveCustomVehicle(custom)
                            draftMake = ""
                            draftModel = ""
                            showCustomDialog = false
                        },
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { testTag = "save_custom_ev_button" }
                    ) {
                        Text("Save EV")
                    }
                }
            }
        }
    }
}
