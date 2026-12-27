@file:Suppress("DEPRECATION")
package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.*
import android.net.*
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import android.text.format.Formatter
import ca.saboor.larpdot.notification.WeakSignalInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

internal fun weakSignalGlance(reading: WeakSignalInfo, open: PendingIntent? = null) =
    if (reading.bars in 0..1) {
        glance(IslandGlances.SIGNAL, "Network", "Weak ${if (reading.isWifi) "Wi-Fi" else "cellular"} signal",
            "${reading.bars} of 4 bars", reading.transport, 0L, open).copy(
            weakSignalInfo = reading,
            notificationColor = 0xFFFFBD66.toInt(),
        )
    } else null

internal suspend fun watchWeakSignal(context: Context) {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
    val wifi = context.getSystemService(WifiManager::class.java)
    val cell = context.getSystemService(TelephonyManager::class.java)
    val changes = Channel<Unit>(Channel.CONFLATED)
    var cellSignal: SignalStrength? = null
    val phone = object : PhoneStateListener() {
        override fun onSignalStrengthsChanged(signal: SignalStrength?) { cellSignal = signal; changes.trySend(Unit) }
    }
    val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) { changes.trySend(Unit) }
        override fun onLost(n: Network) { changes.trySend(Unit) }
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { changes.trySend(Unit) }
    }
    val listening = cell != null && runCatching { cell.listen(phone, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS) }.isSuccess
    val networkRegistered = runCatching { cm.registerDefaultNetworkCallback(network) }.isSuccess
    val rssiRegistered = context.tryRegisterReceiver(receiver, IntentFilter(WifiManager.RSSI_CHANGED_ACTION))
    changes.trySend(Unit)
    try {
        val open = PendingIntent.getActivity(context, 0, Intent(Settings.ACTION_WIRELESS_SETTINGS), PendingIntent.FLAG_IMMUTABLE)
        for (change in changes) {
            val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrElse { continue }
            if (caps == null) {
                publishGlance(IslandGlances.SIGNAL, null)
                continue
            }
            val internetStatus = when {
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> "Sign-in required"
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Internet available"
                else -> "Internet unconfirmed"
            }
            val reading = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                    val info = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) caps.transportInfo as? WifiInfo else null)
                        ?: runCatching { wifi?.connectionInfo }.getOrNull()
                    info?.takeIf { it.rssi in -126..-1 }?.let {
                        WeakSignalInfo(true, WifiManager.calculateSignalLevel(it.rssi, 5), it.rssi,
                            it.linkSpeed.takeIf { speed -> speed > 0 }, internetStatus)
                    }
                }
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> cellSignal?.let { signal ->
                    // A phone can report several radios. Only label a dBm value when the source is unambiguous.
                    val dbm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        signal.cellSignalStrengths.singleOrNull()?.dbm?.takeIf { it in -160..-1 } else null
                    WeakSignalInfo(false, signal.level, dbm, null, internetStatus)
                }
                else -> null
            }
            publishGlance(IslandGlances.SIGNAL, reading?.let { weakSignalGlance(it, open) })
        }
    } finally {
        changes.close()
        if (networkRegistered) runCatching { cm.unregisterNetworkCallback(network) }
        if (listening) runCatching { cell.listen(phone, PhoneStateListener.LISTEN_NONE) }
        if (rssiRegistered) context.releaseReceiver(receiver)
        publishGlance(IslandGlances.SIGNAL, null)
    }
}

internal object HotspotUsage {
    private val session = MutableStateFlow<Long?>(null)
    private var baseline: Long? = null
    val summary = MutableStateFlow<String?>(null)

    fun stateChanged(on: Boolean) {
        session.value = if (on) session.value ?: System.currentTimeMillis() else null
        baseline = null
        summary.value = null
    }

    suspend fun observe(context: Context) {
        try {
            session.combine(ShizukuCompat.status) { start, _ -> start }.collectLatest { start ->
                if (start == null) return@collectLatest
                while (currentCoroutineContext().isActive) {
                    val (total, clients) = withContext(Dispatchers.IO) {
                        tetheredBytes(context, start) to clientCount()
                    }
                    if (total != null && baseline == null) baseline = total
                    val bytes = total?.let { Formatter.formatShortFileSize(context, (it - (baseline ?: it)).coerceAtLeast(0)) }
                    summary.value = listOfNotNull(bytes?.let { "$it shared" },
                        clients?.let { "$it ${if (it == 1) "device" else "devices"}" }).joinToString(" · ").ifBlank { null }
                    delay(15_000L)
                }
            }
        } finally { summary.value = null }
    }

    private fun tetheredBytes(c: Context, start: Long): Long? {
        val manager = c.getSystemService(NetworkStatsManager::class.java) ?: return null
        if (!ForegroundAppTracker.refreshUsageAccess(c)) return null
        return runCatching {
            val now = System.currentTimeMillis()
            listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE).sumOf { type ->
                manager.queryDetailsForUid(type, null, start - 86_400_000L, now, NetworkStats.Bucket.UID_TETHERING).use { stats ->
                    val bucket = NetworkStats.Bucket()
                    var total = 0L
                    while (stats.getNextBucket(bucket)) total += bucket.rxBytes + bucket.txBytes
                    total
                }
            }
        }.getOrNull()
    }

    private fun clientCount(): Int? {
        if (!ShizukuCompat.isBinderReadyAndPermitted()) return null
        val dump = readServiceDump("tethering", emptyArray()) ?: return null
        return countClients(dump)
    }

    internal fun countClients(dump: String): Int? {
        val section = dump.lineSequence().dropWhile { it.trim() != "Client Information:" }.drop(1)
            .map(String::trim).takeWhile { it.startsWith("{") || it == "<empty>" }.toList()
        return section.takeIf { it.isNotEmpty() }?.sumOf { Regex("client: /").findAll(it).count() }
    }
}
