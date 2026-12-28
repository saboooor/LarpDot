package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.SystemClock
import android.provider.Settings
import ca.saboor.larpdot.notification.NetworkSpeed
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal const val SPEED_SAMPLES = 15
private const val SAMPLE_INTERVAL_MS = 2_000L

/** Device totals are cumulative. Never turn a counter reset or a suspended sampler into a spike. */
internal class NetworkSpeedSampler(private val transfersOnly: Boolean) {
    private var previousTime = -1L
    private var previousRx = 0L
    private var previousTx = 0L
    private var visibleUntil = -1L
    private var recent = emptyList<NetworkSpeed>()

    fun sample(nowMs: Long, rx: Long, tx: Long): List<NetworkSpeed> {
        val elapsed = nowMs - previousTime
        if (previousTime < 0 || elapsed !in 1L..(SAMPLE_INTERVAL_MS * 3) || rx < previousRx || tx < previousTx) {
            recent = emptyList()
            visibleUntil = -1L
        } else {
            fun rate(bytes: Long) = (bytes * 1000.0 / elapsed).toLong()
            val speed = NetworkSpeed(rate(rx - previousRx), rate(tx - previousTx))
            recent = recent.takeLast(SPEED_SAMPLES - 1) + speed
            // Bridge short gaps in a transfer without keeping the island up for background chatter.
            if (maxOf(speed.download, speed.upload) >= 100_000) visibleUntil = nowMs + 6_000L
        }
        previousTime = if (rx < 0 || tx < 0) -1L else nowMs
        previousRx = rx
        previousTx = tx
        return if (transfersOnly && nowMs >= visibleUntil) emptyList() else recent
    }
}

internal fun formatNetworkSpeed(bytesPerSecond: Long, locale: Locale = Locale.getDefault()): String {
    if (bytesPerSecond < 1_000) return "$bytesPerSecond B/s"
    val (divisor, unit) = when {
        bytesPerSecond < 999_500L -> 1_000.0 to "kB/s"
        bytesPerSecond < 999_500_000L -> 1_000_000.0 to "MB/s"
        else -> 1_000_000_000.0 to "GB/s"
    }
    val value = bytesPerSecond / divisor
    return String.format(locale, if (value < 9.95) "%.1f %s" else "%.0f %s", value, unit)
}

internal fun networkSpeedGlance(samples: List<NetworkSpeed>, open: PendingIntent? = null) =
    samples.lastOrNull()?.let { speed ->
        val down = formatNetworkSpeed(speed.download)
        val up = formatNetworkSpeed(speed.upload)
        glance(IslandGlances.SPEED, "Network speed", "Network speed", "↓ $down · ↑ $up",
            if (speed.upload > speed.download) up else down, 0L, open).copy(networkSpeeds = samples)
    }

internal suspend fun watchNetworkSpeed(c: Context, transfersOnly: Boolean) {
    val open = runCatching {
        PendingIntent.getActivity(c, 0, Intent(Settings.ACTION_WIRELESS_SETTINGS), PendingIntent.FLAG_IMMUTABLE)
    }.getOrNull()
    val sampler = NetworkSpeedSampler(transfersOnly)
    try {
        flow {
            while (true) {
                val rx: Long
                val tx: Long
                try {
                    rx = TrafficStats.getTotalRxBytes()
                    tx = TrafficStats.getTotalTxBytes()
                } catch (_: RuntimeException) {
                    // Some devices restrict access to network counters.
                    break
                }
                if (rx < 0 || tx < 0) break
                emit(sampler.sample(SystemClock.elapsedRealtime(), rx, tx))
                delay(SAMPLE_INTERVAL_MS)
            }
        }.flowOn(Dispatchers.IO).distinctUntilChanged().collect {
            publishGlance(IslandGlances.SPEED, networkSpeedGlance(it, open))
        }
    } finally {
        publishGlance(IslandGlances.SPEED, null)
    }
}
