package ca.saboor.larpdot.service

import android.app.KeyguardManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

// Match the vendor string, never a device-private numeric ID shared by unrelated sensors.
private const val VOICE_CALL_PROXIMITY = "com.google.sensor.prox_voice_call"

internal fun <T : Any> registerProximitySensor(
    callSensor: T?,
    defaultSensor: T?,
    register: (T) -> Boolean,
): T? = listOfNotNull(callSensor, defaultSensor).distinct().firstOrNull(register)

// Android intercepts a power key for a proximity blackout only while proximity is positive.
// Fail closed when a build does not expose the state, or the display is already recovering.
internal fun confirmsProximityBlackout(powerState: String?): Boolean {
    val lines = powerState?.lineSequence()?.take(48)?.map { it.trim() }?.toSet() ?: return false
    return "mWakefulness=Awake" in lines && "mProximityPositive=true" in lines &&
        "mInterceptedPowerKeyForProximity=false" in lines && "mWakefulnessChanging=true" !in lines
}

private const val POWER_BUTTON_BEHAVIOR_SCREEN_OFF = 1
private const val MAX_OVERRIDE_AGE_MS = 200L
// Keep repeated covers out of double-press camera gestures.
private const val POWER_KEY_COOLDOWN_MS = 700L

internal fun canOverrideProximity(
    powerButtonBehavior: Int,
    near: Boolean,
    elapsedSinceBlackout: Long,
    elapsedSincePowerKey: Long,
): Boolean = powerButtonBehavior == POWER_BUTTON_BEHAVIOR_SCREEN_OFF && near &&
    elapsedSinceBlackout in 0L..MAX_OVERRIDE_AGE_MS && elapsedSincePowerKey >= POWER_KEY_COOLDOWN_MS

internal fun shouldMonitorProximitySensor(
    enabled: Boolean,
    screenOn: Boolean,
    locked: Boolean,
): Boolean = enabled && screenOn && !locked

/**
 * Monitors proximity sensor + display state while unlocked and immediately wakes the display
 * via Shizuku if Android's `PROXIMITY_SCREEN_OFF_WAKE_LOCK` blanks the screen (e.g. during calls
 * or voice messages when reaching toward the Dynamic Island).
 */
object ProximityWakeController {
    private const val TAG = "ProximityWake"
    internal const val RECENT_NEAR_WINDOW_MS = 1_200L
    @Volatile private var lastPowerKeyMs = -POWER_KEY_COOLDOWN_MS

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var appContext: Context? = null
    @Volatile private var initialized = false
    private var monitoring = false

    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var displayManager: DisplayManager? = null
    private var powerManager: PowerManager? = null

    @Volatile private var isProximityNear = false
    private var lastProximityNearElapsedMs = -1L
    private var lastDisplayState = Display.STATE_ON
    private var pendingDisplayOffElapsedMs = -1L
    private var wakeJob: Job? = null

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val sensor = proximitySensor ?: return
            if (!monitoring || event.sensor != sensor) return
            val distance = event.values.firstOrNull() ?: return
            val maxRange = sensor.maximumRange.coerceAtLeast(0.1f)
            val near = distance < maxRange && distance < 5f
            val now = SystemClock.elapsedRealtime()
            if (near == isProximityNear) return
            isProximityNear = near
            if (near) {
                lastProximityNearElapsedMs = now
                // If the display already blanked slightly before the sensor callback arrived, check now.
                checkAndWakeIfBlackedOut(now)
            } else {
                wakeJob?.cancel()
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
        scope.launch {
            combine(
                OverlayPreferences.wakeOnProximityBlackoutFlow,
                ShizukuCompat.status,
                ScreenStateTracker.isScreenOn,
                ScreenStateTracker.isDeviceLocked,
            ) { enabled, access, screenOn, locked ->
                shouldMonitorProximitySensor(
                    enabled = enabled && access == ShizukuAccessState.READY,
                    screenOn = screenOn,
                    locked = locked,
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
        val callSensor = sm.getSensorList(Sensor.TYPE_ALL).firstOrNull { it.stringType == VOICE_CALL_PROXIMITY }
        val defaultSensor = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (callSensor == null && defaultSensor == null) return
        val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return

        sensorManager = sm
        displayManager = dm
        powerManager = pm
        isProximityNear = false
        lastProximityNearElapsedMs = -1L
        pendingDisplayOffElapsedMs = -1L
        lastDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON

        monitoring = true
        runCatching {
            proximitySensor = registerProximitySensor(callSensor, defaultSensor) { sensor ->
                runCatching {
                    sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_UI, mainHandler)
                }.getOrDefault(false)
            }
            checkNotNull(proximitySensor) { "No usable proximity sensor" }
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
        proximitySensor = null
        isProximityNear = false
    }

    private fun checkAndWakeIfBlackedOut(nowElapsedMs: Long) {
        if (!monitoring) return
        val dm = displayManager ?: return
        val pm = powerManager ?: return
        val currentDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: return
        val prevState = lastDisplayState
        lastDisplayState = currentDisplayState

        if (currentDisplayState != Display.STATE_OFF) {
            wakeJob?.cancel()
            wakeJob = null
            pendingDisplayOffElapsedMs = -1L
            return
        }
        if (prevState != Display.STATE_OFF) {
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
        val blackoutAt = pendingDisplayOffElapsedMs
        pendingDisplayOffElapsedMs = -1L
        triggerShizukuWake(blackoutAt)
    }

    private fun triggerShizukuWake(blackoutAt: Long) {
        val ctx = appContext ?: return
        val dm = displayManager ?: return
        val pm = powerManager ?: return
        val keyguard = ctx.getSystemService(KeyguardManager::class.java) ?: return
        fun stillBlanked() = pm.isInteractive && !keyguard.isKeyguardLocked &&
            !ScreenStateTracker.isDeviceLocked.value && OverlayPreferences.wakeOnProximityBlackoutFlow.value &&
            ShizukuCompat.status.value == ShizukuAccessState.READY &&
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_OFF

        wakeJob?.cancel()
        wakeJob = scope.launch(Dispatchers.IO) {
            if (!ShizukuWakeApi.isReady() || !stillBlanked()) return@launch
            val behavior = runCatching {
                Settings.Secure.getInt(
                    ctx.contentResolver, "incall_power_button_behavior", POWER_BUTTON_BEHAVIOR_SCREEN_OFF,
                )
            }.getOrDefault(0)
            fun canOverride(): Boolean {
                val now = SystemClock.elapsedRealtime()
                return canOverrideProximity(behavior, isProximityNear, now - blackoutAt, now - lastPowerKeyMs)
            }

            // The override lives inside system_server. Its power-key handler ignores the
            // current obstruction until the next sensor change. Never toggle a sleeping
            // device or send power when the key can end a call.
            if (canOverride()) {
                // Read only the power state header, once per candidate blackout.
                val state = runCatching {
                    readServiceDump(Context.POWER_SERVICE, emptyArray(), maxBytes = 2048, timeoutMs = 100)
                }.getOrNull()
                ensureActive()
                if (confirmsProximityBlackout(state) && stillBlanked() && canOverride()) {
                    lastPowerKeyMs = SystemClock.elapsedRealtime()
                    if (ShizukuWakeApi.injectKeyEvent(KeyEvent.KEYCODE_POWER)) return@launch
                }
            }

            // Wake-only commands cannot toggle the screen off or hang up a call.
            ensureActive()
            if (!stillBlanked()) return@launch
            ShizukuWakeApi.wakeUpPowerManager()
            ensureActive()
            if (stillBlanked()) ShizukuWakeApi.injectKeyEvent(KeyEvent.KEYCODE_WAKEUP)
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
                Class.forName("android.os.IPowerManager\$Stub").getDeclaredMethod(
                    "asInterface",
                    IBinder::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        private val powerWakeUpMethod: Method? by lazy {
            runCatching {
                val methods = Class.forName("android.os.IPowerManager").declaredMethods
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
                Class.forName("android.hardware.input.IInputManager\$Stub").getDeclaredMethod(
                    "asInterface",
                    IBinder::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        private val injectInputEventMethod: Method? by lazy {
            runCatching {
                Class.forName("android.hardware.input.IInputManager").getDeclaredMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType!!,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        fun isReady(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            ShizukuCompat.isBinderReadyAndPermitted()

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
