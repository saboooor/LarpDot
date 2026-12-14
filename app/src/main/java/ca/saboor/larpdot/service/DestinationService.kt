package ca.saboor.larpdot.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import ca.saboor.larpdot.R
import ca.saboor.larpdot.notification.NotificationActivityAction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.UUID
import kotlin.math.roundToInt

internal data class Destination(val name: String, val latitude: Double, val longitude: Double,
    val session: String = UUID.randomUUID().toString(), val paused: Boolean = false,
    val remaining: Float? = null, val initial: Float? = null) {
    val progress: Int? get() {
        val start = initial ?: return null
        val left = remaining ?: return null
        return if (start == 0f) (if (left == 0f) 100 else 0)
        else ((1 - left / start) * 100).roundToInt().coerceIn(0, 100)
    }
    val distance: String get() = remaining?.let {
        if (it < 1000) "${it.roundToInt()} m" else "%.1f km".format(it / 1000)
    } ?: "Waiting for location"
}

class DestinationService : Service(), LocationListener {
    companion object {
        internal const val KEY = "glance:destination"
        private const val CHANNEL = "destination_tracking"
        private const val ID = 7341
        private val current = MutableStateFlow<Destination?>(null)
        internal val trip = current.asStateFlow()
        internal fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        internal fun start(c: Context, name: String, lat: Double, lon: Double) {
            c.startForegroundService(Intent(c, DestinationService::class.java).setAction("start")
                .putExtra("name", name.trim().take(100)).putExtra("lat", lat).putExtra("lon", lon))
        }
        internal fun control(c: Context, action: String, trip: Destination) =
            Intent(c, DestinationService::class.java).setAction(action).setData(Uri.parse("larpdot:trip/${trip.session}"))
    }
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val manager by lazy { getSystemService(LocationManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Destination tracking", NotificationManager.IMPORTANCE_LOW))
        scope.launch {
            combine(OverlayPreferences.isEnabledFlow, OverlayPreferences.notificationActivitySettingsFlow) { on, prefs -> on && prefs.enabled }
                .collect { if (!it && current.value != null) stopSelf() }
        }
    }
    override fun onBind(intent: Intent): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val previous = current.value
        if (intent?.action == "start") {
            val lat = intent.getDoubleExtra("lat", Double.NaN)
            val lon = intent.getDoubleExtra("lon", Double.NaN)
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0 || !allowed(this) ||
                !OverlayPreferences.isEnabledFlow.value || !OverlayPreferences.notificationActivitySettingsFlow.value.enabled) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            current.value = Destination(intent.getStringExtra("name").orEmpty().ifBlank { "Destination" }, lat, lon)
        } else if (previous != null && intent != null && intent.data == control(this, "stop", previous).data) {
            when (intent.action) {
                "stop" -> { stopSelf(); return START_NOT_STICKY }
                "pause" -> current.value = previous.copy(paused = true)
                "resume" -> current.value = previous.copy(paused = false)
                else -> return START_NOT_STICKY
            }
        } else {
            if (previous == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        try {
            render(foreground = intent.action == "start")
            manager.removeUpdates(this)
            if (current.value?.paused == false) listen()
        } catch (_: SecurityException) { stopSelf() }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun listen() {
        val providers = manager.allProviders.filter { it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER }
        for (provider in providers) {
            if (provider == LocationManager.GPS_PROVIDER && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) continue
            manager.requestLocationUpdates(provider, 5000L, 5f, this)
        }
    }
    override fun onLocationChanged(location: Location) {
        val trip = current.value?.takeUnless { it.paused } ?: return
        val meters = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, trip.latitude, trip.longitude, meters)
        current.value = trip.copy(remaining = meters[0], initial = trip.initial ?: meters[0])
        render(foreground = false)
    }
    override fun onProviderEnabled(provider: String) = render(foreground = false)
    override fun onProviderDisabled(provider: String) = render(foreground = false)
    @Deprecated("Legacy location callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    private fun render(foreground: Boolean) {
        val trip = current.value ?: return
        fun button(action: String) = PendingIntent.getService(this, 0, control(this, action, trip), PendingIntent.FLAG_IMMUTABLE)
        val pause = if (trip.paused) "Resume" else "Pause"
        val toggle = button(if (trip.paused) "resume" else "pause")
        val stop = button("stop")
        fun action(label: String, pending: PendingIntent) = Notification.Action.Builder(null, label, pending).apply {
            if (Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true)
        }.build()
        val text = when {
            trip.paused -> "Paused · ${trip.distance}"
            !androidx.core.location.LocationManagerCompat.isLocationEnabled(manager) -> "Turn on Location"
            else -> trip.distance
        }
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_qs_island)
            .setContentTitle(trip.name).setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(action(pause, toggle))
            .addAction(action("Stop", stop)).build()
        if (foreground) startForeground(ID, notification)
        else if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            notifications.notify(ID, notification)
        }
        publishGlance(KEY, glance(KEY, "Destination", trip.name, "Straight-line distance · $text",
            if (trip.paused) "Paused" else trip.remaining?.let { trip.distance } ?: "Locating", 0L)
            .copy(progress = trip.progress, progressMax = 100, actions = listOf(NotificationActivityAction(pause, toggle),
                NotificationActivityAction("Stop", stop))))
    }
    override fun onDestroy() {
        scope.cancel()
        try { manager.removeUpdates(this) } catch (_: SecurityException) { /* Permission was revoked. */ }
        publishGlance(KEY, null)
        current.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
