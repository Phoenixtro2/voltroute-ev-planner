package com.voltroute.evplanner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.model.ChargingStation
import com.voltroute.evplanner.core.model.DesertSeverity
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive pure-Compose EV route map preview displaying the OSRM/fallback highway polyline,
 * compatible stations, scheduled DCFC stops, Charger Desert warning legs, and zoom/pan controls.
 */
@Composable
fun RouteMapPreviewCard(
    trip: PlannedTrip?,
    candidateStations: List<ChargingStation>,
    selectedStopIndex: Int?,
    onSelectStop: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var panX by rememberSaveable { mutableFloatStateOf(0f) }
    var panY by rememberSaveable { mutableFloatStateOf(0f) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = surfaceBg,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (trip != null) {
                            "${trip.route.originName} -> ${trip.route.destinationName}"
                        } else {
                            "Interactive Route Preview"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Text(
                        text = if (trip != null) {
                            "${trip.route.totalDistanceMiles.roundToInt()} mi • ${trip.stops.size} stops • ${trip.route.providerName}"
                        } else {
                            "Enter origin and destination to preview corridor"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                DesktopTooltipIconButton(
                    tooltip = "Zoom out",
                    onClick = { zoom = (zoom - 0.35f).coerceIn(1f, 3.5f) }
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Zoom out")
                }
                DesktopTooltipIconButton(
                    tooltip = "Zoom in",
                    onClick = { zoom = (zoom + 0.35f).coerceIn(1f, 3.5f) }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Zoom in")
                }
                DesktopTooltipIconButton(
                    tooltip = "Reset map view",
                    onClick = {
                        zoom = 1f
                        panX = 0f
                        panY = 0f
                    }
                ) {
                    Icon(Icons.Default.CenterFocusStrong, contentDescription = "Reset map view")
                }
            }

            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .clipToBounds()
                    .semantics { contentDescription = "Interactive EV route map canvas" }
                    // Ctrl + Mouse Wheel zoom
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type == PointerEventType.Scroll && event.keyboardModifiers.isCtrlPressed) {
                                    val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                                    if (deltaY != 0f) {
                                        zoom = (zoom - deltaY * 0.25f).coerceIn(1f, 3.5f)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    }
                    // Touch-only 2-finger pinch zoom & tap-to-select stop
                    .pointerInput(trip) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var sawStylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
                            var moved = false
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.type == PointerType.Stylus || it.type == PointerType.Eraser }) {
                                    sawStylus = true
                                }
                                val pressedTouchCount = event.changes.count {
                                    it.pressed && it.type == PointerType.Touch
                                }
                                if (!sawStylus && pressedTouchCount >= 2) {
                                    val zoomDelta = event.calculateZoom()
                                    val panDelta = event.calculatePan()
                                    if (zoomDelta != 1f || panDelta != Offset.Zero) {
                                        moved = true
                                        zoom = (zoom * zoomDelta).coerceIn(1f, 3.5f)
                                        panX = (panX + panDelta.x).coerceIn(-220f, 220f)
                                        panY = (panY + panDelta.y).coerceIn(-140f, 140f)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                                if (event.changes.none { it.pressed }) {
                                    if (!moved && trip != null && trip.stops.isNotEmpty()) {
                                        val tap = down.position
                                        val bounds = computeBounds(trip.route.polyline)
                                        val hit = trip.stops.minByOrNull { stop ->
                                            val pt = project(
                                                LatLngPoint(stop.station.lat, stop.station.lng),
                                                bounds,
                                                size.width.toFloat(),
                                                size.height.toFloat(),
                                                zoom,
                                                panX,
                                                panY
                                            )
                                            hypot(pt.x - tap.x, pt.y - tap.y)
                                        }
                                        if (hit != null) {
                                            val hitPt = project(
                                                LatLngPoint(hit.station.lat, hit.station.lng),
                                                bounds,
                                                size.width.toFloat(),
                                                size.height.toFloat(),
                                                zoom,
                                                panX,
                                                panY
                                            )
                                            if (hypot(hitPt.x - tap.x, hitPt.y - tap.y) <= 44f) {
                                                onSelectStop(hit.stopIndex)
                                            }
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.minDimension <= 0f) return@Canvas

                    // Subtle coordinate grid lines
                    val cols = 6
                    val rows = 4
                    for (c in 1 until cols) {
                        val x = size.width * (c / cols.toFloat())
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                    for (r in 1 until rows) {
                        val y = size.height * (r / rows.toFloat())
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }

                    val activeTrip = trip ?: return@Canvas
                    val polyline = activeTrip.route.polyline
                    if (polyline.size < 2) return@Canvas

                    val bounds = computeBounds(polyline)
                    val screenPts = polyline.map {
                        project(it, bounds, size.width, size.height, zoom, panX, panY)
                    }

                    // Route polyline
                    val path = Path().apply {
                        moveTo(screenPts.first().x, screenPts.first().y)
                        screenPts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = path,
                        color = primaryColor.copy(alpha = 0.25f),
                        style = Stroke(width = 12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = primaryColor,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Highlight Charger Desert segments
                    activeTrip.stops.forEachIndexed { idx, stop ->
                        val alert = stop.desertAlertAfterStop ?: return@forEachIndexed
                        val fromPt = project(
                            LatLngPoint(stop.station.lat, stop.station.lng),
                            bounds, size.width, size.height, zoom, panX, panY
                        )
                        val nextGeo = activeTrip.stops.getOrNull(idx + 1)?.let {
                            LatLngPoint(it.station.lat, it.station.lng)
                        } ?: activeTrip.route.destination
                        val toPt = project(nextGeo, bounds, size.width, size.height, zoom, panX, panY)
                        val warnColor = if (alert.severity == DesertSeverity.CRITICAL) errorColor else tertiaryColor
                        drawLine(
                            color = warnColor,
                            start = fromPt,
                            end = toPt,
                            strokeWidth = 6f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        )
                    }

                    // Candidate corridor stations (subtle dots)
                    candidateStations.forEach { st ->
                        val pt = project(LatLngPoint(st.lat, st.lng), bounds, size.width, size.height, zoom, panX, panY)
                        drawCircle(
                            color = secondaryColor.copy(alpha = 0.45f),
                            radius = 4.5f,
                            center = pt
                        )
                    }

                    // Origin & Destination anchors
                    drawCircle(color = primaryColor, radius = 9f, center = screenPts.first())
                    drawCircle(color = onPrimary, radius = 4f, center = screenPts.first())
                    drawCircle(color = tertiaryColor, radius = 9.5f, center = screenPts.last())
                    drawCircle(color = onPrimary, radius = 4f, center = screenPts.last())

                    // Scheduled DCFC Stop pins
                    activeTrip.stops.forEach { stop ->
                        val pt = project(
                            LatLngPoint(stop.station.lat, stop.station.lng),
                            bounds, size.width, size.height, zoom, panX, panY
                        )
                        val isSelected = stop.stopIndex == selectedStopIndex
                        val pinColor = when {
                            stop.desertAlertAfterStop?.severity == DesertSeverity.CRITICAL -> errorColor
                            stop.desertAlertAfterStop != null -> tertiaryColor
                            else -> primaryColor
                        }
                        if (isSelected) {
                            drawCircle(color = pinColor.copy(alpha = 0.28f), radius = 19f, center = pt)
                        }
                        drawCircle(color = pinColor, radius = if (isSelected) 12.5f else 10f, center = pt)
                        drawCircle(color = onPrimary, radius = 4.5f, center = pt)
                    }
                }

                // Compact legend overlay
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    LegendDot(primaryColor, "Scheduled Stop")
                    LegendDot(tertiaryColor, "Desert Caution")
                    LegendDot(errorColor, "Critical")
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

private data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double
)

private fun computeBounds(points: List<LatLngPoint>): GeoBounds {
    val minLat = points.minOf { it.lat }
    val maxLat = points.maxOf { it.lat }
    val minLng = points.minOf { it.lng }
    val maxLng = points.maxOf { it.lng }
    val latPad = ((maxLat - minLat) * 0.16).coerceAtLeast(0.12)
    val lngPad = ((maxLng - minLng) * 0.16).coerceAtLeast(0.15)
    return GeoBounds(minLat - latPad, maxLat + latPad, minLng - lngPad, maxLng + lngPad)
}

private fun project(
    pt: LatLngPoint,
    bounds: GeoBounds,
    width: Float,
    height: Float,
    zoom: Float,
    panX: Float,
    panY: Float
): Offset {
    val pad = 26f
    val innerW = (width - pad * 2f).coerceAtLeast(1f)
    val innerH = (height - pad * 2f).coerceAtLeast(1f)
    val xNorm = ((pt.lng - bounds.minLng) / (bounds.maxLng - bounds.minLng).coerceAtLeast(0.001)).toFloat()
    val yNorm = 1f - ((pt.lat - bounds.minLat) / (bounds.maxLat - bounds.minLat).coerceAtLeast(0.001)).toFloat()
    val baseX = pad + xNorm * innerW
    val baseY = pad + yNorm * innerH
    val cx = width / 2f
    val cy = height / 2f
    return Offset(
        x = cx + (baseX - cx) * zoom + panX,
        y = cy + (baseY - cy) * zoom + panY
    )
}
