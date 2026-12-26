package ca.saboor.larpdot.starlink

import java.util.Locale

internal data class DishReport(val summary: String, val detail: String)

// Keep the headline stable even if the dish changes the order of its alert fields.
private val alertLabels = mapOf(
    StarlinkAlert.ThermalShutdown to "Thermal shutdown",
    StarlinkAlert.ThermalThrottle to "Thermal throttling",
    StarlinkAlert.MotorsStuck to "Dish motors stuck",
    StarlinkAlert.UnexpectedLocation to "Unexpected location",
    StarlinkAlert.MastNotNearVertical to "Mast tilted",
    StarlinkAlert.SlowEthernet to "Slow Ethernet link",
)

internal fun StarlinkStatus.campfireReport(locale: Locale = Locale.getDefault()): DishReport {
    val issues = buildList {
        for ((alert, label) in alertLabels) if (alert in alerts) add(label)
        if (currentlyObstructed) add("Obstructed")
    }
    val loss = dropRate?.takeIf { it in 0f..1f }?.let { "%.1f%% packet loss".format(locale, it * 100) }
    val summary = outage ?: issues.firstOrNull() ?: when {
        degraded && loss != null -> loss
        state == StarlinkState.Unknown -> "Dish reachable"
        else -> state.name
    }
    val detail = buildList {
        issues.filterNotTo(this) { it == summary }
        if (loss != null && loss != summary) add(loss)
        downlinkBps?.validMeasurement()?.let { add("Download  %.1f Mbps".format(locale, it / 1e6)) }
        uplinkBps?.validMeasurement()?.let { add("Upload  %.1f Mbps".format(locale, it / 1e6)) }
        pingMs?.validMeasurement()?.let { add("Latency  %.0f ms".format(locale, it)) }
        obstructionFraction?.takeIf { it in 0f..1f }?.let { add("Obstructed  %.1f%%".format(locale, it * 100)) }
        uptimeS?.takeIf { it >= 0 }?.let { add("Uptime  ${it / 3600}h ${it % 3600 / 60}m") }
    }
    return DishReport(summary, detail.joinToString("\n"))
}

private fun Float.validMeasurement() = takeIf { it.isFinite() && it >= 0 }
