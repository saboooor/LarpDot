package ca.saboor.larpdot.starlink

import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import java.util.concurrent.Executors

class DishService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var host: Messenger? = null
    private var generation = 0
    private val poll = Runnable { refresh() }
    private val endpoint = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (packageManager.getPackagesForUid(msg.sendingUid)?.contains("ca.saboor.larpdot") != true) return
            when (msg.what) {
                1 -> if (msg.arg1 == 1) { host = msg.replyTo; restart() }
                8 -> if (host != null && host?.binder == msg.replyTo?.binder && msg.data.getString("id") == "enabled") {
                    val enabled = msg.data.getBoolean("checked") && canReadDish()
                    providerPrefs().edit().putBoolean("enabled", enabled).apply()
                    send(null)
                }
                2 -> if (host?.binder == msg.replyTo?.binder) { host = null; restart() }
            }
        }
    })
    override fun onCreate() {
        super.onCreate()
        providerPrefs().registerOnSharedPreferenceChangeListener(this)
    }
    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) { restart() }
    private fun restart() {
        generation++
        main.removeCallbacks(poll)
        if (host != null) refresh()
    }
    private fun refresh() {
        if (!providerPrefs().getBoolean("enabled", false) || !canReadDish()) { send(null); return }
        val version = generation
        worker.execute {
            val cm = getSystemService(ConnectivityManager::class.java)
            val network = cm.activeNetwork
            val caps = network?.let(cm::getNetworkCapabilities)
            val status = if (network != null && caps != null && (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                StarlinkClient.fetchStatus(connect = { network.openConnection(it, java.net.Proxy.NO_PROXY) })
            } else null
            main.post {
                if (generation == version && host != null) {
                    send(status)
                    if (host != null) main.postDelayed(poll, 10_000)
                }
            }
        }
    }
    private fun send(status: StarlinkStatus?) {
        val b = Bundle().apply {
            if (canReadDish()) putParcelableArrayList("options", arrayListOf(Bundle().apply {
                putString("id", "enabled")
                putString("label", this@DishService.getString(R.string.enable_dish))
                putBoolean("checked", providerPrefs().getBoolean("enabled", false))
            }))
        }
        if (status != null) {
            b.putString("campfireTitle", "Starlink dish")
            b.putString("campfireSummary", status.outage ?: if (status.degraded) "Degraded connection" else when (status.state) {
                StarlinkState.Unknown -> "Dish reachable"
                else -> status.state.name
            })
            b.putString("campfireDetail", buildList {
                status.downlinkBps?.let { add("Download  %.1f Mbps".format(it / 1e6)) }
                status.uplinkBps?.let { add("Upload  %.1f Mbps".format(it / 1e6)) }
                status.pingMs?.let { add("Latency  %.0f ms".format(it)) }
                status.obstructionFraction?.let { add("Obstructed  %.1f%%".format(it * 100)) }
                if (status.currentlyObstructed) add("Dish currently obstructed")
                status.uptimeS?.let { add("Uptime  ${it / 3600}h ${it % 3600 / 60}m") }
            }.joinToString("\n"))
        }
        try { host?.send(Message.obtain(null, 3).apply { data = b }) }
        catch (_: RemoteException) { host = null }
    }
    override fun onBind(intent: Intent) = endpoint.binder
    override fun onUnbind(intent: Intent): Boolean { host = null; restart(); return false }
    override fun onDestroy() {
        host = null
        restart()
        providerPrefs().unregisterOnSharedPreferenceChangeListener(this)
        worker.shutdownNow()
        super.onDestroy()
    }
}
