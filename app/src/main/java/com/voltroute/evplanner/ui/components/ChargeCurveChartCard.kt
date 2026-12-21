package com.voltroute.evplanner.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.voltroute.evplanner.core.engine.ChargeCurveEngine
import com.voltroute.evplanner.core.model.EvVehicle
import kotlin.math.roundToInt

/**
 * Renders the selected EV's realistic segmented DCFC charge curve (kW vs. 0-100% SoC),
 * highlighting the 10-80% charging window and displaying accurate 10-80% metrics.
 */
@Composable
fun ChargeCurveChartCard(
    vehicle: EvVehicle,
    chargeCurveEngine: ChargeCurveEngine,
    modifier: Modifier = Modifier
) {
    val session10to80 = chargeCurveEngine.estimateChargeSession(
        vehicle = vehicle,
        startSocPercent = 10,
        targetSocPercent = 80,
        stationMaxKw = 350.0
    )
    val points = chargeCurveEngine.sampledCurve(vehicle, stationMaxKw = 350.0)
    val maxKw = (vehicle.peakDcfcKw * 1.15).coerceAtLeast(60.0)

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryFill = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val bandColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${vehicle.displayName} DCFC Curve",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    Text(
                        text = "${vehicle.batteryUsableKwh.roundToInt()} kWh usable • ${vehicle.packVoltageV}V • ${vehicle.nativeConnector.displayName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${vehicle.peakDcfcKw.roundToInt()} kW peak",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(Modifier.height(10.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
            ) {
                if (size.minDimension <= 0f || points.size < 2) return@Canvas
                val leftPad = 8f
                val rightPad = 8f
                val topPad = 8f
                val bottomPad = 12f
                val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                // 10% - 80% sweet-spot band
                val x10 = leftPad + chartW * 0.10f
                val x80 = leftPad + chartW * 0.80f
                drawRect(
                    color = bandColor,
                    topLeft = Offset(x10, topPad),
                    size = Size(x80 - x10, chartH)
                )

                // Horizontal grid lines (25%, 50%, 75%, 100%)
                listOf(0.25f, 0.50f, 0.75f, 1.0f).forEach { frac ->
                    val y = topPad + chartH * (1f - frac)
                    drawLine(gridColor, Offset(leftPad, y), Offset(leftPad + chartW, y), strokeWidth = 1f)
                }

                // Segmented straight-line curve (no spline overshoot!)
                val linePath = Path()
                val fillPath = Path()
                points.forEachIndexed { idx, pt ->
                    val x = leftPad + (pt.socPercent / 100f) * chartW
                    val y = topPad + chartH * (1f - (pt.powerKw / maxKw).toFloat().coerceIn(0f, 1f))
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, topPad + chartH)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                    if (idx == points.lastIndex) {
                        fillPath.lineTo(x, topPad + chartH)
                        fillPath.close()
                    }
                }
                drawPath(fillPath, color = primaryFill)
                drawPath(
                    linePath,
                    color = primaryColor,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("0%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("10–80% Highlight", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text("100% SoC", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MetricChip(
                    label = "10–80% Time",
                    value = "~${session10to80.durationMinutes} min",
                    modifier = Modifier.weight(1f)
                )
                MetricChip(
                    label = "10–80% Avg",
                    value = "${"%.1f".format(session10to80.averagePowerKw)} kW",
                    modifier = Modifier.weight(1f)
                )
                MetricChip(
                    label = "Added",
                    value = "${"%.1f".format(session10to80.energyAddedKwh)} kWh",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun MetricChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
