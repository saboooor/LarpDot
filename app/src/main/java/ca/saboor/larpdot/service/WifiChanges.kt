package ca.saboor.larpdot.service

import android.content.Context
import android.net.*
import android.net.wifi.WifiManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Suppress("DEPRECATION")
internal suspend fun watchWifiChanges(context: Context) {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    // Keep the last good snapshot on query failure to avoid announcing a false disconnect.
    fun connection() = runCatching {
        cm.allNetworks.firstOrNull {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }
    fun name() = runCatching { wifi?.connectionInfo?.ssid?.trim('"') }.getOrNull()
        ?.takeUnless { it.isBlank() || it == WifiManager.UNKNOWN_SSID }
    val key = "glance:wifi"
    var network = connection().getOrElse { return }
    var lastName = if (network != null) name() else null
    try {
        callbackFlow {
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { trySend(Unit) }
                override fun onLost(network: Network) { trySend(Unit) }
            }
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            if (runCatching { cm.registerNetworkCallback(request, callback) }.isFailure) {
                // Android may refuse registration at the per-app callback limit.
                close()
                return@callbackFlow
            }
            trySend(Unit)
            awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
        }.conflate().transformLatest {
            delay(300)
            val current = connection().getOrElse { return@transformLatest }
            if (current != network) {
                network = current
                if (current != null) lastName = name()
                emit(glance(key, "Wi-Fi", if (current != null) "Wi-Fi connected" else "Wi-Fi disconnected",
                    lastName.orEmpty(), "Wi-Fi", System.currentTimeMillis()))
                if (current == null) lastName = null
            }
        }.collectLatest {
            publishGlance(key, it)
            delay(4_000)
            publishGlance(key, null)
        }
    } finally { publishGlance(key, null) }
}
