package com.voltroute.evplanner.car

import androidx.car.app.CarContext
import androidx.car.app.HostException
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.EnergyLevel
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class CarEnergyTelemetry(
    val batteryPercent: Int? = null,
    val rangeRemainingMiles: Double? = null,
    val isLiveFromVehicle: Boolean = false,
    val statusLabel: String = "Manual SoC"
)

/**
 * Clean wrapper around CarHardwareManager.carInfo (addEnergyLevelListener) that
 * degrades gracefully to manual SoC when the head unit or vehicle does not expose
 * battery telemetry over Android Auto.
 */
class CarHardwareEnergyProvider(
    private val carContext: CarContext
) {
    private val _telemetry = MutableStateFlow(CarEnergyTelemetry())
    val telemetry: StateFlow<CarEnergyTelemetry> = _telemetry.asStateFlow()

    private var activeListener: OnCarDataAvailableListener<EnergyLevel>? = null

    fun startListening() {
        val apiLevel = runCatching { carContext.carAppApiLevel }.getOrDefault(0)
        if (apiLevel < 3) {
            _telemetry.value = CarEnergyTelemetry(
                isLiveFromVehicle = false,
                statusLabel = "Manual SoC (Car API < 3)"
            )
            return
        }

        val listener = OnCarDataAvailableListener<EnergyLevel> { data ->
            val battery = data.batteryPercent
            val range = data.rangeRemainingMeters
            val soc = if (battery.status == CarValue.STATUS_SUCCESS) {
                battery.value?.roundToInt()?.coerceIn(0, 100)
            } else {
                null
            }
            val rangeMi = if (range.status == CarValue.STATUS_SUCCESS) {
                range.value?.let { it / 1609.344 }
            } else {
                null
            }
            if (soc != null || rangeMi != null) {
                _telemetry.value = CarEnergyTelemetry(
                    batteryPercent = soc,
                    rangeRemainingMiles = rangeMi,
                    isLiveFromVehicle = true,
                    statusLabel = "Live Car SoC"
                )
            } else {
                _telemetry.value = CarEnergyTelemetry(
                    isLiveFromVehicle = false,
                    statusLabel = "Manual SoC (Unavailable)"
                )
            }
        }

        try {
            val hardwareManager = carContext.getCarService(CarHardwareManager::class.java)
            val executor = ContextCompat.getMainExecutor(carContext)
            hardwareManager.carInfo.addEnergyLevelListener(executor, listener)
            activeListener = listener
        } catch (_: SecurityException) {
            _telemetry.value = CarEnergyTelemetry(statusLabel = "Manual SoC (No Permission)")
        } catch (_: HostException) {
            _telemetry.value = CarEnergyTelemetry(statusLabel = "Manual SoC (Host Unsupported)")
        } catch (_: UnsupportedOperationException) {
            _telemetry.value = CarEnergyTelemetry(statusLabel = "Manual SoC (Not Supported)")
        } catch (_: Throwable) {
            _telemetry.value = CarEnergyTelemetry(statusLabel = "Manual SoC")
        }
    }

    fun stopListening() {
        val listener = activeListener ?: return
        activeListener = null
        runCatching {
            val hardwareManager = carContext.getCarService(CarHardwareManager::class.java)
            hardwareManager.carInfo.removeEnergyLevelListener(listener)
        }
    }
}
