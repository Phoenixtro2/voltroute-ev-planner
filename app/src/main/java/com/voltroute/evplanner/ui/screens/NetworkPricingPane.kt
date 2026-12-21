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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.ui.components.BoundedEscapeDialog
import com.voltroute.evplanner.ui.components.DesktopTooltipIconButton
import com.voltroute.evplanner.ui.components.MetricChip
import com.voltroute.evplanner.ui.components.VerticalScrollStateBar
import com.voltroute.evplanner.ui.components.trackTextInputFocus
import com.voltroute.evplanner.ui.state.EvTripUiState

@Composable
fun NetworkPricingPane(
    state: EvTripUiState,
    onSaveRule: (NetworkPricingRule) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var editingRuleId by rememberSaveable { mutableStateOf<String?>(null) }

    var draftGuestRate by rememberSaveable { mutableStateOf("") }
    var draftGuestHold by rememberSaveable { mutableStateOf("") }
    var draftGuestFee by rememberSaveable { mutableStateOf("") }
    var draftPlanRate by rememberSaveable { mutableStateOf("") }
    var draftPlanHold by rememberSaveable { mutableStateOf("") }
    var draftPlanMonthly by rememberSaveable { mutableStateOf("") }
    var draftIncrementalStep by rememberSaveable { mutableStateOf("") }
    var draftIdleFee by rememberSaveable { mutableStateOf("") }

    val editingRule = state.networkRules.firstOrNull { it.networkId == editingRuleId }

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
                    text = "Network Rates & Pre-Auth Holds",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onResetDefaults,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(Icons.Default.Restore, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Defaults", maxLines = 1, softWrap = false)
                }
            }

            state.networkRules.forEach { rule ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rule.networkName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Idle fee: $${"%.2f".format(rule.idleFeePerMin)}/min after ${rule.idleGraceMinutes} min",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DesktopTooltipIconButton(
                                tooltip = "Edit ${rule.networkName} pricing & holds",
                                onClick = {
                                    editingRuleId = rule.networkId
                                    draftGuestRate = "%.2f".format(rule.guestRatePerKwh)
                                    draftGuestHold = "%.2f".format(rule.guestPreAuthHold)
                                    draftGuestFee = "%.2f".format(rule.guestSessionFee)
                                    draftPlanRate = "%.2f".format(rule.planRatePerKwh)
                                    draftPlanHold = "%.2f".format(rule.planStartHold)
                                    draftPlanMonthly = "%.2f".format(rule.planMonthlyFee)
                                    draftIncrementalStep = "%.2f".format(rule.incrementalHoldStep)
                                    draftIdleFee = "%.2f".format(rule.idleFeePerMin)
                                }
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit ${rule.networkName}")
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            MetricChip(
                                label = "Guest (${rule.guestTierName})",
                                value = "$${"%.2f".format(rule.guestRatePerKwh)}/kWh • $${"%.0f".format(rule.guestPreAuthHold)} hold",
                                modifier = Modifier.weight(1f)
                            )
                            MetricChip(
                                label = "Plan (${rule.planTierName})",
                                value = "$${"%.2f".format(rule.planRatePerKwh)}/kWh • $${"%.0f".format(rule.planStartHold)} start",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (rule.notes.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = rule.notes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

    if (editingRule != null) {
        BoundedEscapeDialog(
            onDismissRequest = { editingRuleId = null },
            autoFocusContainer = false
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Edit ${editingRule.networkName}", style = MaterialTheme.typography.headlineSmall)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftGuestRate,
                        onValueChange = { draftGuestRate = it },
                        label = { Text("Guest $/kWh") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftGuestHold,
                        onValueChange = { draftGuestHold = it },
                        label = { Text("Guest Hold $") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftPlanRate,
                        onValueChange = { draftPlanRate = it },
                        label = { Text("Plan $/kWh") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftPlanHold,
                        onValueChange = { draftPlanHold = it },
                        label = { Text("Plan Start Hold $") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftPlanMonthly,
                        onValueChange = { draftPlanMonthly = it },
                        label = { Text("Monthly Fee $") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftGuestFee,
                        onValueChange = { draftGuestFee = it },
                        label = { Text("Guest Session Fee $") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftIncrementalStep,
                        onValueChange = { draftIncrementalStep = it },
                        label = { Text("Incremental Hold $") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                    OutlinedTextField(
                        value = draftIdleFee,
                        onValueChange = { draftIdleFee = it },
                        label = { Text("Idle $/min") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).trackTextInputFocus()
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { editingRuleId = null },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSaveRule(
                                editingRule.copy(
                                    guestRatePerKwh = draftGuestRate.toDoubleOrNull() ?: editingRule.guestRatePerKwh,
                                    guestPreAuthHold = draftGuestHold.toDoubleOrNull() ?: editingRule.guestPreAuthHold,
                                    guestSessionFee = draftGuestFee.toDoubleOrNull() ?: editingRule.guestSessionFee,
                                    planRatePerKwh = draftPlanRate.toDoubleOrNull() ?: editingRule.planRatePerKwh,
                                    planStartHold = draftPlanHold.toDoubleOrNull() ?: editingRule.planStartHold,
                                    planMonthlyFee = draftPlanMonthly.toDoubleOrNull() ?: editingRule.planMonthlyFee,
                                    incrementalHoldStep = draftIncrementalStep.toDoubleOrNull() ?: editingRule.incrementalHoldStep,
                                    idleFeePerMin = draftIdleFee.toDoubleOrNull() ?: editingRule.idleFeePerMin
                                )
                            )
                            editingRuleId = null
                        },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Save Rule")
                    }
                }
            }
        }
    }
}
