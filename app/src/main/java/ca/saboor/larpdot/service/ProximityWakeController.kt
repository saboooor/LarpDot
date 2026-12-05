package ca.saboor.larpdot.service

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.Method

/**
 * Pure decision helper determining whether a display state transition represents a
 * proximity-sensor blackout (as opposed to an intentional power-button sleep or lock).
 */
internal fun shouldTriggerProximityWake(
    previousDisplayState: Int,
    currentDisplayState: Int,
    isInteractive: Boolean,
    isProximityNear: Boolean,
    msSinceProximityNear: Long,
    msSinceDisplayOff: Long = Long.MAX_VALUE,
    recentNearWindowMs: Long = ProximityWakeController.RECENT_NEAR_WINDOW_MS,
): Boolean {
    if (currentDisplayState != Display.STATE_OFF) return false
    val justTurnedOff = previousDisplayState != Display.STATE_OFF
    val recentlyTurnedOff = msSinceDisplayOff in 0..recentNearWindowMs
    if (!justTurnedOff && !recentlyTurnedOff) return false
    // Pressing the power button or timing out sets isInteractive = false; proximity blanking keeps it true.
    if (!isInteractive) return false
    val proximityCovered = isProximityNear || (msSinceProximityNear in 0..recentNearWindowMs)
    if (!proximityCovered) return false
    return true
}

/**
 * Pure decision helper determining whether the proximity sensor listener should be registered.
 * Only arms when a proximity blackout can occur (in a voice/VoIP call, ringing, or active call activity)
 * to avoid draining battery with continuous `SENSOR_DELAY_FASTEST` proximity polling while idle.
 */
internal fun shouldMonitorProximitySensor(
    enabled: Boolean,
    screenOn: Boolean,
    locked: Boolean,
    audioMode: Int,
    hasActiveCallActivity: Boolean,
): Boolean {
    if (!enabled || !screenOn || locked) return false
    val inCallOrComm = audioMode == AudioManager.MODE_IN_CALL ||
        audioMode == AudioManager.MODE_IN_COMMUNICATION ||
        audioMode == AudioManager.MODE_RINGTONE ||
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            audioMode == AudioManager.MODE_CALL_SCREENING)
    return inCallOrComm || hasActiveCallActivity
}

/**
 * Monitors proximity sensor + display state while unlocked during calls and immediately wakes the display
 * via Shizuku if Android's `PROXIMITY_SCREEN_OFF_WAKE_LOCK` blanks the screen (e.g. during calls
 * when reaching toward the Dynamic Island).
 */
object ProximityWakeController {
    private const val TAG = "ProximityWake"
    internal const val RECENT_NEAR_WINDOW_MS = 1_200L
    private const val POWER_FALLBACK_DELAY_MS = 85L
    private const val LEGACY_AUDIO_MODE_POLL_MS = 2_000L
    private const val INCALL_POWER_BUTTON_BEHAVIOR_HANGUP = 2

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var appContext: Context? = null
    @Volatile private var initialized = false
    private var monitoring = false
    private val audioModeFlow = MutableStateFlow(AudioManager.MODE_NORMAL)

    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var displayManager: DisplayManager? = null
    private var powerManager: PowerManager? = null

    private var isProximityNear = false
    private var lastProximityNearElapsedMs = -1L
    private var lastDisplayState = Display.STATE_ON
    private var pendingDisplayOffElapsedMs = -1L
    private var wakeJob: Job? = null

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val sensor = proximitySensor ?: return
            val distance = event.values.firstOrNull() ?: return
            val maxRange = sensor.maximumRange.coerceAtLeast(0.1f)
            val near = distance < maxRange && distance < 5f
            val now = SystemClock.elapsedRealtime()
            if (near) {
                isProximityNear = true
                lastProximityNearElapsedMs = now
                // If the display already blanked slightly before the sensor callback arrived, check now.
                checkAndWakeIfBlackedOut(now)
            } else {
                isProximityNear = false
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            checkAndWakeIfBlackedOut(SystemClock.elapsedRealtime())
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (initialized) return
        initialized = true
        val am = appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            audioModeFlow.value = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    am.addOnModeChangedListener(appContext!!.mainExecutor) { mode ->
                        audioModeFlow.value = mode
                    }
                }
            } else {
                scope.launch {
                    while (true) {
                        if (OverlayPreferences.wakeOnProximityBlackoutFlow.value && ScreenStateTracker.isScreenOn.value) {
                            audioModeFlow.value = runCatching { am.mode }.getOrDefault(AudioManager.MODE_NORMAL)
                        }
                        delay(LEGACY_AUDIO_MODE_POLL_MS)
                    }
                }
            }
        }
        val hasActiveCallFlow = NotificationActivityState.eligibleActivities
            .map { list -> list.any { it.kind == NotificationActivityKind.CALL } }
            .distinctUntilChanged()
        scope.launch {
            combine(
                OverlayPreferences.wakeOnProximityBlackoutFlow,
                ScreenStateTracker.isScreenOn,
                ScreenStateTracker.isDeviceLocked,
                audioModeFlow,
                hasActiveCallFlow,
            ) { enabled, screenOn, locked, audioMode, hasActiveCall ->
                shouldMonitorProximitySensor(
                    enabled = enabled,
                    screenOn = screenOn,
                    locked = locked,
                    audioMode = audioMode,
                    hasActiveCallActivity = hasActiveCall,
                )
            }.distinctUntilChanged().collectLatest { shouldMonitor ->
                if (shouldMonitor) startMonitoring() else stopMonitoring()
            }
        }
    }

    private fun startMonitoring() {
        if (monitoring) return
        val ctx = appContext ?: return
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return

        sensorManager = sm
        proximitySensor = sensor
        displayManager = dm
        powerManager = pm
        isProximityNear = false
        lastProximityNearElapsedMs = -1L
        pendingDisplayOffElapsedMs = -1L
        lastDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON

        monitoring = true
        runCatching {
            check(sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_FASTEST, mainHandler))
            dm.registerDisplayListener(displayListener, mainHandler)
        }.onFailure {
            Log.w(TAG, "Failed to register proximity wake listeners", it)
            stopMonitoring()
        }
    }

    private fun stopMonitoring() {
        wakeJob?.cancel()
        wakeJob = null
        if (monitoring) {
            runCatching { sensorManager?.unregisterListener(sensorListener) }
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        }
        monitoring = false
        isProximityNear = false
    }

    private fun checkAndWakeIfBlackedOut(nowElapsedMs: Long) {
        val dm = displayManager ?: return
        val pm = powerManager ?: return
        val currentDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: return
        val prevState = lastDisplayState
        lastDisplayState = currentDisplayState

        if (currentDisplayState == Display.STATE_ON) {
            wakeJob?.cancel()
            wakeJob = null
            pendingDisplayOffElapsedMs = -1L
            return
        }
        if (currentDisplayState == Display.STATE_OFF && prevState != Display.STATE_OFF) {
            pendingDisplayOffElapsedMs = nowElapsedMs
        }

        val msSinceNear = if (lastProximityNearElapsedMs > 0L) nowElapsedMs - lastProximityNearElapsedMs else Long.MAX_VALUE
        val msSinceDisplayOff = if (pendingDisplayOffElapsedMs > 0L) nowElapsedMs - pendingDisplayOffElapsedMs else Long.MAX_VALUE
        val shouldWake = shouldTriggerProximityWake(
            previousDisplayState = prevState,
            currentDisplayState = currentDisplayState,
            isInteractive = pm.isInteractive,
            isProximityNear = isProximityNear,
            msSinceProximityNear = msSinceNear,
            msSinceDisplayOff = msSinceDisplayOff,
        )
        if (!shouldWake) return

        // Consume this transition so duplicate callbacks don't restart the wake in flight.
        pendingDisplayOffElapsedMs = -1L
        triggerShizukuWake()
    }

    private fun triggerShizukuWake() {
        val ctx = appContext ?: return
        val dm = displayManager ?: return
        val pm = powerManager ?: return
        wakeJob?.cancel()
        wakeJob = scope.launch(Dispatchers.IO) {
            if (!ShizukuWakeApi.isReady()) return@launch
            val fallbackAt = SystemClock.elapsedRealtime() + POWER_FALLBACK_DELAY_MS
            // 1. Safe wake first: IPowerManager.wakeUp + KEYCODE_WAKEUP (never sleeps an awake screen).
            ShizukuWakeApi.wakeUpPowerManager()
            ensureActive()
            ShizukuWakeApi.injectKeyEvent(KeyEvent.KEYCODE_WAKEUP)

            // 2. Some devices require KEYCODE_POWER to override an active PROXIMITY_SCREEN_OFF_WAKE_LOCK.
            // Re-verify the display is still off & interactive, and never send power if "Power button ends call" is set.
            delay((fallbackAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            val canUsePower = runCatching {
                Settings.Secure.getInt(ctx.contentResolver, "incall_power_button_behavior", 1) !=
                    INCALL_POWER_BUTTON_BEHAVIOR_HANGUP
            }.getOrDefault(false)
            ensureActive()
            if (canUsePower && !ScreenStateTracker.isDeviceLocked.value && pm.isInteractive &&
                dm.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_OFF
            ) {
                ShizukuWakeApi.injectKeyEvent(KeyEvent.KEYCODE_POWER)
            }
        }
    }

    /** Fallback tap replay via Shizuku when Accessibility gesture dispatch is unavailable. */
    internal suspend fun injectTapIfReady(x: Float, y: Float): Boolean = withContext(Dispatchers.IO) {
        if (!ShizukuWakeApi.isReady()) return@withContext false
        ShizukuWakeApi.injectTap(x, y)
    }

    private object ShizukuWakeApi {
        private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0
        private const val WAKE_REASON_POWER_BUTTON = 1

        private val powerStubAsInterface: Method? by lazy {
            runCatching {
                HiddenApiBypass.getDeclaredMethod(
                    Class.forName("android.os.IPowerManager\$Stub"),
                    "asInterface",
                    IBinder::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        private val powerWakeUpMethod: Method? by lazy {
            runCatching {
                val methods = HiddenApiBypass.getDeclaredMethods(Class.forName("android.os.IPowerManager"))
                    .filterIsInstance<Method>()
                (
                    methods.firstOrNull {
                        it.name == "wakeUp" &&
                            it.parameterCount == 4 &&
                            it.parameterTypes[0] == Long::class.javaPrimitiveType &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[2] == String::class.java &&
                            it.parameterTypes[3] == String::class.java
                    } ?: methods.firstOrNull {
                        it.name == "wakeUp" &&
                            it.parameterCount == 3 &&
                            it.parameterTypes[0] == Long::class.javaPrimitiveType &&
                            it.parameterTypes[1] == String::class.java &&
                            it.parameterTypes[2] == String::class.java
                    }
                )?.apply { isAccessible = true }
            }.getOrNull()
        }

        private val inputStubAsInterface: Method? by lazy {
            runCatching {
                HiddenApiBypass.getDeclaredMethod(
                    Class.forName("android.hardware.input.IInputManager\$Stub"),
                    "asInterface",
                    IBinder::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        private val injectInputEventMethod: Method? by lazy {
            runCatching {
                HiddenApiBypass.getDeclaredMethod(
                    Class.forName("android.hardware.input.IInputManager"),
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType!!,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        fun isReady(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            runCatching {
                Shizuku.pingBinder() &&
                    !Shizuku.isPreV11() &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)

        fun wakeUpPowerManager(): Boolean = runCatching {
            val binder = SystemServiceHelper.getSystemService(Context.POWER_SERVICE) ?: return false
            val service = powerStubAsInterface?.invoke(null, ShizukuBinderWrapper(binder)) ?: return false
            val method = powerWakeUpMethod ?: return false
            if (method.parameterCount == 4) {
                method.invoke(
                    service,
                    SystemClock.uptimeMillis(),
                    WAKE_REASON_POWER_BUTTON,
                    "larpdot:proximity",
                    "com.android.shell",
                )
            } else {
                method.invoke(
                    service,
                    SystemClock.uptimeMillis(),
                    "larpdot:proximity",
                    "com.android.shell",
                )
            }
            true
        }.onFailure {
            Log.w(TAG, "IPowerManager.wakeUp via Shizuku failed", it)
        }.getOrDefault(false)

        fun injectKeyEvent(keyCode: Int): Boolean = runCatching {
            val binder = SystemServiceHelper.getSystemService(Context.INPUT_SERVICE) ?: return false
            val service = inputStubAsInterface?.invoke(null, ShizukuBinderWrapper(binder)) ?: return false
            val method = injectInputEventMethod ?: return false
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(
                now,
                now,
                KeyEvent.ACTION_DOWN,
                keyCode,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                0,
                InputDevice.SOURCE_KEYBOARD,
            )
            val up = KeyEvent(
                now,
                now + 10L,
                KeyEvent.ACTION_UP,
                keyCode,
                0,
                0,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                0,
                0,
                InputDevice.SOURCE_KEYBOARD,
            )
            val downOk = method.invoke(service, down, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean ?: false
            val upOk = method.invoke(service, up, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean ?: false
            downOk && upOk
        }.onFailure {
            Log.w(TAG, "injectKeyEvent($keyCode) via Shizuku failed", it)
        }.getOrDefault(false)

        fun injectTap(x: Float, y: Float): Boolean = runCatching {
            val binder = SystemServiceHelper.getSystemService(Context.INPUT_SERVICE) ?: return false
            val service = inputStubAsInterface?.invoke(null, ShizukuBinderWrapper(binder)) ?: return false
            val method = injectInputEventMethod ?: return false
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            val up = MotionEvent.obtain(downTime, downTime + 20L, MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            try {
                val downOk = method.invoke(service, down, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean ?: false
                val upOk = method.invoke(service, up, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean ?: false
                downOk && upOk
            } finally {
                down.recycle()
                up.recycle()
            }
        }.onFailure {
            Log.w(TAG, "injectTap via Shizuku failed", it)
        }.getOrDefault(false)
    }
}
