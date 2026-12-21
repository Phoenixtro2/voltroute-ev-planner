package com.voltroute.evplanner.ui.handoff

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.voltroute.evplanner.core.model.PlannedTrip
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Prints a clean PDF EV Trip Sheet (route summary, range derating, scheduled DCFC stops,
 * charger desert advisories, and With Plan vs. Without Plan pre-charge holds).
 * Always accepts an Activity Context as required by Android PrintManager.
 */
object TripPdfPrinter {

    fun printTripSheet(activity: Activity, trip: PlannedTrip): Boolean {
        val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val jobName = "VoltRoute_${trip.route.originName.take(12)}_to_${trip.route.destinationName.take(12)}"
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
        printManager.print(jobName, TripPrintAdapter(trip), PrintAttributes.Builder().build())
        return true
    }

    private class TripPrintAdapter(
        private val trip: PlannedTrip
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("VoltRoute_Trip_Plan.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            val doc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(612, 792, 1).create()
                val page = doc.startPage(pageInfo)
                val canvas = page.canvas

                val titlePaint = Paint().apply {
                    color = Color.BLACK
                    textSize = 18f
                    isFakeBoldText = true
                }
                val headerPaint = Paint().apply {
                    color = Color.rgb(0, 106, 92)
                    textSize = 13f
                    isFakeBoldText = true
                }
                val bodyPaint = Paint().apply {
                    color = Color.DKGRAY
                    textSize = 10.5f
                }

                var y = 48f
                canvas.drawText("VoltRoute EV — Trip & Pre-Charge Plan", 36f, y, titlePaint)
                y += 24f
                canvas.drawText(
                    "${trip.route.originName} -> ${trip.route.destinationName} (${trip.route.totalDistanceMiles.roundToInt()} mi)",
                    36f, y, headerPaint
                )
                y += 18f
                canvas.drawText(
                    "Vehicle: ${trip.vehicle.displayName} • Baseline EPA: ${trip.rangeEstimate.baselineEpaMiles.roundToInt()} mi • Adjusted: ${trip.rangeEstimate.conditionAdjustedMiles.roundToInt()} mi",
                    36f, y, bodyPaint
                )
                y += 16f
                canvas.drawText(
                    "Start SoC: ${trip.conditions.startSocPercent}% • Speed: ${trip.conditions.highwaySpeedMph} mph • HVAC: ${trip.conditions.hvacMode.displayName} • Final SoC: ${trip.finalArrivalSocPercent}%",
                    36f, y, bodyPaint
                )
                y += 22f
                canvas.drawText(
                    "Trip Cost — With Plan: $${"%.2f".format(trip.costSummary.totalWithPlanCost)} (Peak Hold $${"%.0f".format(trip.costSummary.totalWithPlanPeakSingleHold)}) | Guest: $${"%.2f".format(trip.costSummary.totalWithoutPlanCost)} (Peak Hold $${"%.0f".format(trip.costSummary.totalWithoutPlanPeakSingleHold)})",
                    36f, y, headerPaint
                )
                y += 24f
                canvas.drawText("Scheduled Charging Stops (${trip.stops.size})", 36f, y, headerPaint)
                y += 18f

                trip.stops.forEach { stop ->
                    if (y > 740f) return@forEach
                    canvas.drawText(
                        "#${stop.stopIndex} ${stop.station.name} (${stop.station.networkName}, ${stop.station.maxPowerKw.toInt()} kW)",
                        36f, y, bodyPaint
                    )
                    y += 14f
                    canvas.drawText(
                        "   Arr ${stop.arrivalSocPercent}% -> Dep ${stop.departSocPercent}% (+${"%.1f".format(stop.energyAddedKwh)} kWh, ${stop.estimatedChargeMinutes} min) | Plan $${"%.2f".format(stop.costComparison.withPlan.totalSessionCost)} (Min $${"%.0f".format(stop.costComparison.withPlan.minimumFundsToStart)}) | Guest $${"%.2f".format(stop.costComparison.withoutPlan.totalSessionCost)} (Min $${"%.0f".format(stop.costComparison.withoutPlan.minimumFundsToStart)})",
                        36f, y, bodyPaint
                    )
                    y += 18f
                }

                doc.finishPage(page)
                FileOutputStream(destination.fileDescriptor).use { out ->
                    doc.writeTo(out)
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } finally {
                doc.close()
            }
        }
    }
}
