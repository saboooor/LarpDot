@file:Suppress("DEPRECATION")
package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.*
import android.net.*
import android.net.wifi.WifiManager
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import android.text.format.Formatter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

internal suspend fun watchWeakSignal(context: Context) {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
    val wifi = context.getSystemService(WifiManager::class.java)
    val cell = context.getSystemService(TelephonyManager::class.java)
    val changes = Channel<Unit>(Channel.CONFLATED)
    var bars: Int? = null
    val phone = object : PhoneStateListener() {
        override fun onSignalStrengthsChanged(signal: SignalStrength?) { bars = signal?.level; changes.trySend(Unit) }
    }
    val network = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, caps: NetworkCapabilities) { changes.trySend(Unit) }
        override fun onLost(n: Network) { changes.trySend(Unit) }
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { changes.trySend(Unit) }
    }
    runCatching { cell?.listen(phone, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS) }
    runCatching { cm.registerDefaultNetworkCallback(network) }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(WifiManager.RSSI_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
    changes.trySend(Unit)
    val open = PendingIntent.getActivity(context, 0, Intent(Settings.ACTION_WIRELESS_SETTINGS), PendingIntent.FLAG_IMMUTABLE)
    try {
        for (change in changes) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            val status = when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> {
                    val rssi = runCatching { wifi?.connectionInfo?.rssi }.getOrNull()
                    rssi?.takeIf { it in -126..-1 }?.let { "Wi-Fi" to WifiManager.calculateSignalLevel(it, 5) }
                }
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> bars?.let { "Cellular" to it }
                else -> null
            }
            publishGlance(IslandGlances.SIGNAL, status?.takeIf { it.second <= 1 }?.let { (type, level) ->
                glance(IslandGlances.SIGNAL, "Network", "Weak ${type.lowercase()} signal", "$level of 4 bars", type, 0L, open)
            })
        }
    } finally {
        changes.close()
        runCatching { cm.unregisterNetworkCallback(network) }
        runCatching { cell?.listen(phone, PhoneStateListener.LISTEN_NONE) }
        context.unregisterReceiver(receiver)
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
            session.collectLatest { start ->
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
