package com.voltroute.evplanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.data.network.GeoMath
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressGuardrails
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.VerifiedLocation
import kotlin.math.roundToInt

/**
 * Mandatory "Search -> Verify -> Confirm" modal sheet preventing silent auto-selection of
 * ambiguous or wrong addresses. Displays full structured components, precision badge, distance &
 * bearing, interactive Nudge Pin preview map, ambiguity disambiguation chips, and ZIP/state
 * mismatch confirmation guardrails.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressVerificationSheet(
    targetLabel: String, // "Origin" or "Destination"
    rawSearchQuery: String,
    candidates: List<AddressCandidate>,
    initialSelectedCandidate: AddressCandidate?,
    referencePoint: LatLngPoint?,
    referenceLabel: String,
    onConfirm: (VerifiedLocation) -> Unit,
    onEditSearch: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCandidateId by rememberSaveable(initialSelectedCandidate?.id, candidates.size) {
        mutableStateOf(initialSelectedCandidate?.id)
    }
    val selected = candidates.firstOrNull { it.id == selectedCandidateId }

    var nudgedLat by rememberSaveable(selected?.id) { mutableDoubleStateOf(selected?.lat ?: 0.0) }
    var nudgedLng by rememberSaveable(selected?.id) { mutableDoubleStateOf(selected?.lng ?: 0.0) }
    var mismatchAcknowledged by rememberSaveable(selected?.id, rawSearchQuery) { mutableStateOf(false) }

    BoundedEscapeDialog(
        onDismissRequest = onDismiss,
        autoFocusContainer = true
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .padding(20.dp)
                .semantics { testTag = "address_verification_sheet" }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selected == null) "Select $targetLabel Match" else "Verify $targetLabel Address",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Query: \"$rawSearchQuery\"",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (candidates.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No matching addresses found for \"$rawSearchQuery\". Edit your search to include city, state, or ZIP code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onEditSearch,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Edit Search")
                    }
                }
                return@Column
            }

            if (selected == null) {
                // Step 2a: Ranked candidate list (never silently auto-selected!)
                Text(
                    text = "Choose a match below to inspect its exact street, ZIP, and map pin:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    candidates.forEach { candidate ->
                        CandidateSelectionRow(
                            candidate = candidate,
                            referencePoint = referencePoint,
                            onSelect = {
                                selectedCandidateId = candidate.id
                                nudgedLat = candidate.lat
                                nudgedLng = candidate.lng
                                mismatchAcknowledged = false
                            }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = onEditSearch,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Edit Search")
                    }
                }
            } else {
                // Step 2b: Detailed verification of selected candidate (scrollable body + sticky confirm footer)
                val analysis = AddressGuardrails.analyze(rawSearchQuery, selected, candidates)

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Precision Badge (Green / Amber / Red)
                    PrecisionBadgePill(precision = selected.precisionLevel)

                // Ambiguity warning banner if same street exists in other cities/states
                if (analysis.hasAmbiguity) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "ambiguity_warning_banner" }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Multiple Cities Share This Street",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Tap the intended city/state/ZIP if this isn't right:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                (listOf(selected) + analysis.ambiguousPeers).forEach { peer ->
                                    val chipLabel = listOf(peer.city, peer.state, peer.postalCode)
                                        .filter { it.isNotBlank() }
                                        .joinToString(", ")
                                        .ifBlank { peer.primaryLabel }
                                    FilterChip(
                                        selected = peer.id == selected.id,
                                        onClick = {
                                            selectedCandidateId = peer.id
                                            nudgedLat = peer.lat
                                            nudgedLng = peer.lng
                                            mismatchAcknowledged = false
                                        },
                                        label = { Text(chipLabel, maxLines = 1, softWrap = false) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Red ZIP / State mismatch alert with mandatory confirmation checkbox
                if (analysis.hasHardMismatch) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "mismatch_alert_banner" }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Error,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "ZIP / State Mismatch Detected",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            val details = buildList {
                                if (analysis.zipMismatch) {
                                    add("You typed ZIP ${analysis.typedZip}, but this result is ${analysis.resultZip ?: "missing ZIP"}.")
                                }
                                if (analysis.stateMismatch) {
                                    add("You typed state ${analysis.typedStateCode}, but this result is ${analysis.resultStateCode ?: selected.state.ifBlank { "unknown state" }}.")
                                }
                            }.joinToString(" ")
                            Text(
                                text = details,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { mismatchAcknowledged = !mismatchAcknowledged }
                                    .semantics { testTag = "mismatch_confirm_checkbox" }
                            ) {
                                Checkbox(
                                    checked = mismatchAcknowledged,
                                    onCheckedChange = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "I verified this mismatch and still want to use this location",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Full Structured Address Breakdown
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        if (selected.placeName.isNotBlank()) {
                            AddressFieldRow("Place / POI", selected.placeName)
                        }
                        AddressFieldRow("Street", selected.streetLine.ifBlank { "(Not specified)" })
                        AddressFieldRow("City", selected.city.ifBlank { "(Not specified)" })
                        if (selected.county.isNotBlank()) {
                            AddressFieldRow("County", selected.county)
                        }
                        AddressFieldRow("State", selected.state.ifBlank { "(Not specified)" })
                        AddressFieldRow("ZIP / Postal", selected.postalCode.ifBlank { "(Not specified)" })
                        AddressFieldRow("Country", selected.country.ifBlank { "United States" })

                        if (referencePoint != null) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            val distMiles = GeoMath.haversineMiles(referencePoint, LatLngPoint(nudgedLat, nudgedLng))
                            val bearing = GeoMath.bearingDegrees(referencePoint, LatLngPoint(nudgedLat, nudgedLng))
                            val compass = AddressGuardrails.compassBearingLabel(bearing)
                            AddressFieldRow(
                                label = "From $referenceLabel",
                                value = "${distMiles.roundToInt()} mi $compass (${"%.4f".format(nudgedLat)}, ${"%.4f".format(nudgedLng)})"
                            )
                        }
                    }
                }

                    // Interactive Nudge Pin Preview Map
                    PinNudgePreviewCanvas(
                        baseLat = selected.lat,
                        baseLng = selected.lng,
                        pinLat = nudgedLat,
                        pinLng = nudgedLng,
                        onNudge = { newLat, newLng ->
                            nudgedLat = newLat
                            nudgedLng = newLng
                        },
                        onReset = {
                            nudgedLat = selected.lat
                            nudgedLng = selected.lng
                        }
                    )
                }

                // Sticky Footer Actions: Confirm (primary), Choose Another Match, Edit Search
                val canConfirm = !analysis.hasHardMismatch || mismatchAcknowledged
                Button(
                    onClick = {
                        onConfirm(
                            selected.toVerifiedLocation(
                                finalLat = nudgedLat,
                                finalLng = nudgedLng,
                                verifiedAtEpochMs = System.currentTimeMillis()
                            )
                        )
                    },
                    enabled = canConfirm,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics { testTag = "confirm_location_button" }
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Confirm This Location")
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { selectedCandidateId = null },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text("Choose Another Match", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = onEditSearch,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text("Edit Search", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateSelectionRow(
    candidate: AddressCandidate,
    referencePoint: LatLngPoint?,
    onSelect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = candidate.primaryLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (referencePoint != null) {
                    val dist = GeoMath.haversineMiles(referencePoint, LatLngPoint(candidate.lat, candidate.lng))
                    Text(
                        text = "${dist.roundToInt()} mi",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = candidate.formattedAddress,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            PrecisionBadgePill(precision = candidate.precisionLevel)
        }
    }
}

@Composable
fun PrecisionBadgePill(
    precision: AddressPrecisionLevel,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (precision) {
        AddressPrecisionLevel.EXACT_ROOFTOP ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        AddressPrecisionLevel.STREET_LEVEL ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        AddressPrecisionLevel.CITY_REGION_ONLY ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier.semantics { testTag = "precision_badge_${precision.name}" }
    ) {
        Text(
            text = precision.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AddressFieldRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PinNudgePreviewCanvas(
    baseLat: Double,
    baseLng: Double,
    pinLat: Double,
    pinLng: Double,
    onNudge: (Double, Double) -> Unit,
    onReset: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val spanDeg = 0.012 // ~0.8 mi viewport for street-level entrance nudging

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.EditLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = primary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Nudge Pin (tap or drag entrance)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                DesktopTooltipIconButton(
                    tooltip = "Reset pin to geocoded point",
                    onClick = onReset
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Reset pin")
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clipToBounds()
                    .pointerHoverIcon(PointerIcon.Crosshair)
                    .pointerInput(baseLat, baseLng) {
                        detectTapGestures { offset ->
                            if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                            val normX = (offset.x / size.width.toFloat()) - 0.5f
                            val normY = 0.5f - (offset.y / size.height.toFloat())
                            onNudge(baseLat + normY * spanDeg, baseLng + normX * spanDeg)
                        }
                    }
                    .pointerInput(baseLat, baseLng, pinLat, pinLng) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            if (size.width <= 0 || size.height <= 0) return@detectDragGestures
                            val dLng = (dragAmount.x / size.width.toFloat()) * spanDeg
                            val dLat = -(dragAmount.y / size.height.toFloat()) * spanDeg
                            onNudge(
                                (pinLat + dLat).coerceIn(baseLat - spanDeg * 0.48, baseLat + spanDeg * 0.48),
                                (pinLng + dLng).coerceIn(baseLng - spanDeg * 0.48, baseLng + spanDeg * 0.48)
                            )
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.minDimension <= 0f) return@Canvas
                    for (i in 1..4) {
                        val x = size.width * (i / 5f)
                        val y = size.height * (i / 5f)
                        drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f)
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
                    }
                    // Reference crosshair at original geocoded location
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    drawCircle(Color.Gray.copy(alpha = 0.35f), radius = 7f, center = Offset(cx, cy))

                    // Current nudged pin position
                    val px = cx + (((pinLng - baseLng) / spanDeg).toFloat() * size.width)
                    val py = cy - (((pinLat - baseLat) / spanDeg).toFloat() * size.height)
                    val pinCenter = Offset(px.coerceIn(14f, size.width - 14f), py.coerceIn(14f, size.height - 14f))
                    drawCircle(primary.copy(alpha = 0.25f), radius = 18f, center = pinCenter)
                    drawCircle(primary, radius = 10f, center = pinCenter)
                    drawCircle(onPrimary, radius = 4f, center = pinCenter)
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Exact Coordinates: ${"%.5f".format(pinLat)}, ${"%.5f".format(pinLng)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
