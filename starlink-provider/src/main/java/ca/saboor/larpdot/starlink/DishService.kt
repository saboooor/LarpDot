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
    @Volatile private var generation = 0
    private val poll = Runnable { refresh() }
    private val endpoint = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            if (worker.isShutdown) return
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
            // A settings change or disconnect can invalidate work queued behind a slow read.
            if (generation != version) return@execute
            val status = try {
                readStatus()
            } catch (_: RuntimeException) {
                // Network access can disappear during lookup. Clear stale data and retry on the next poll.
                null
            }
            main.post {
                if (generation == version && host != null) {
                    send(status)
                    if (host != null) main.postDelayed(poll, 10_000)
                }
            }
        }
    }
    private fun readStatus(): StarlinkStatus? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return null
        return StarlinkClient.fetchStatus(connect = { network.openConnection(it, java.net.Proxy.NO_PROXY) })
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
            val report = status.campfireReport()
            b.putString("campfireTitle", getString(R.string.provider_name))
            b.putString("campfireSummary", report.summary)
            b.putString("campfireDetail", report.detail)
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
