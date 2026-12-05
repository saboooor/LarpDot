package ca.saboor.larpdot.service

import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure formatting and classification helpers for smart charging & battery alerts. */
object BatteryStatusFormatter {
    private const val BATTERY_PLUGGED_DOCK_COMPAT = 8

    enum class ChargingSource {
        AC,
        USB,
        WIRELESS,
        DOCK,
        UNKNOWN,
    }

    enum class ChargingState {
        CHARGING,
        FULL,
        PAUSED,
    }

    fun classifyChargingSource(plugged: Int): ChargingSource = when {
        (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> ChargingSource.WIRELESS
        (plugged and BATTERY_PLUGGED_DOCK_COMPAT) != 0 -> ChargingSource.DOCK
        (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> ChargingSource.USB
        (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> ChargingSource.AC
        else -> ChargingSource.UNKNOWN
    }

    fun classifyChargingState(status: Int, plugged: Int, percent: Int): ChargingState = when {
        status == BatteryManager.BATTERY_STATUS_FULL || (plugged > 0 && percent >= 100) -> ChargingState.FULL
        plugged > 0 && (status == BatteryManager.BATTERY_STATUS_NOT_CHARGING || status == BatteryManager.BATTERY_STATUS_DISCHARGING) ->
            ChargingState.PAUSED
        else -> ChargingState.CHARGING
    }

    /**
     * Estimates charging power in Watts from [BatteryManager.BATTERY_PROPERTY_CURRENT_NOW]
     * and battery voltage in millivolts. Handles OEM sign/unit differences gracefully.
     */
    fun estimateChargingWatts(currentNow: Int, voltageMilliVolts: Int): Float? {
        if (currentNow == 0 || currentNow == Int.MIN_VALUE || voltageMilliVolts <= 0) return null
        val absCurrent = abs(currentNow).toFloat()
        // Most modern Android devices report microamps (e.g. 2_500_000 uA = 2.5A),
        // while a few older HALs report milliamps (e.g. 2500 mA).
        val amps = if (absCurrent >= 10_000f) absCurrent / 1_000_000f else absCurrent / 1_000f
        val volts = voltageMilliVolts / 1_000f
        val watts = amps * volts
        return watts.takeIf { it in 1.0f..240.0f }
    }

    fun classifyChargingTitle(
        watts: Float?,
        source: ChargingSource = ChargingSource.AC,
        state: ChargingState = ChargingState.CHARGING,
    ): String = when (state) {
        ChargingState.FULL -> "Fully Charged"
        ChargingState.PAUSED -> "Charging Paused"
        ChargingState.CHARGING -> when (source) {
            ChargingSource.WIRELESS -> when {
                watts != null && watts >= 12f -> "Fast Wireless Charging"
                else -> "Wireless Charging"
            }
            ChargingSource.USB -> when {
                watts != null && watts >= 25f -> "Super Fast Charging"
                watts != null && watts >= 14f -> "Fast Charging"
                else -> "USB Charging"
            }
            ChargingSource.DOCK -> when {
                watts != null && watts >= 25f -> "Super Fast Charging"
                watts != null && watts >= 14f -> "Fast Charging"
                else -> "Dock Charging"
            }
            ChargingSource.AC, ChargingSource.UNKNOWN -> when {
                watts != null && watts >= 25f -> "Super Fast Charging"
                watts != null && watts >= 14f -> "Fast Charging"
                else -> "Charging"
            }
        }
    }

    fun formatTimeRemaining(millis: Long): String? {
        if (millis <= 0L) return null
        val totalMinutes = (millis / 60_000L).toInt()
        if (totalMinutes < 1) return "< 1m left"
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m left"
            hours > 0 -> "${hours}h left"
            else -> "${minutes}m left"
        }
    }

    const val WARM_BATTERY_CELSIUS = 42.0f

    fun tenthsCelsiusToCelsius(tenths: Int): Float? {
        if (tenths == Int.MIN_VALUE || tenths == 0) return null
        val celsius = tenths / 10f
        return celsius.takeIf { it in -20f..85f }
    }

    fun isBatteryWarm(celsius: Float?): Boolean = celsius != null && celsius >= WARM_BATTERY_CELSIUS

    fun formatTemperatureCelsius(celsius: Float?): String? {
        if (celsius == null) return null
        val rounded = celsius.roundToInt()
        return if (isBatteryWarm(celsius)) "${rounded}°C (Warm)" else "${rounded}°C"
    }

    fun buildChargingSubtitle(
        percent: Int,
        watts: Float?,
        timeRemainingMs: Long,
        temperatureCelsius: Float? = null,
        state: ChargingState = ChargingState.CHARGING,
    ): String {
        val parts = buildList {
            if (percent > 0) add("$percent%")
            when (state) {
                ChargingState.FULL -> add("Ready to unplug")
                ChargingState.PAUSED -> add("Holding charge")
                ChargingState.CHARGING -> {
                    if (watts != null) add("${watts.roundToInt()}W")
                    formatTimeRemaining(timeRemainingMs)?.let(::add)
                }
            }
            formatTemperatureCelsius(temperatureCelsius)?.let(::add)
        }
        return if (parts.isEmpty()) "Connected to power" else parts.joinToString(" • ")
    }

    fun buildLowBatterySubtitle(percent: Int, isPowerSaveMode: Boolean): String = when {
        percent > 0 && isPowerSaveMode -> "$percent% remaining • Battery Saver on"
        percent > 0 -> "$percent% remaining • Connect charger"
        isPowerSaveMode -> "Battery Saver is active"
        else -> "Battery is running low"
    }

    fun shouldTriggerChargeLimit(
        isCharging: Boolean,
        percent: Int,
        limitPercent: Int,
        alreadyNotified: Boolean,
    ): Boolean = isCharging && !alreadyNotified && percent >= limitPercent.coerceIn(50, 100)

    fun shouldTriggerLowBattery(
        isCharging: Boolean,
        percent: Int,
        thresholdPercent: Int,
        alreadyNotified: Boolean,
    ): Boolean = !isCharging && !alreadyNotified && percent in 1..thresholdPercent.coerceIn(5, 35)

    fun shouldResetLowBatteryAlert(
        isCharging: Boolean,
        percent: Int,
        thresholdPercent: Int,
    ): Boolean = isCharging || percent >= thresholdPercent.coerceIn(5, 35) + 3
}
