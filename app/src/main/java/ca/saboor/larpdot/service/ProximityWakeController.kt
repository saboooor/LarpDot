package ca.saboor.larpdot.service

import android.content.Context
import android.content.pm.PackageManager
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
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
    msSinceLastWake: Long,
    alreadyWokeForCurrentCover: Boolean,
    msSinceDisplayOff: Long = Long.MAX_VALUE,
    cooldownMs: Long = ProximityWakeController.WAKE_COOLDOWN_MS,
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
    if (alreadyWokeForCurrentCover) return false
    if (msSinceLastWake in 0 until cooldownMs) return false
    return true
}

/**
 * Monitors proximity sensor + display state while unlocked and immediately wakes the display
 * via Shizuku if Android's `PROXIMITY_SCREEN_OFF_WAKE_LOCK` blanks the screen (e.g. during calls
 * when reaching toward the Dynamic Island).
 */
object ProximityWakeController {
    private const val TAG = "ProximityWake"
    internal const val WAKE_COOLDOWN_MS = 1_500L
    internal const val RECENT_NEAR_WINDOW_MS = 1_200L
    private const val POWER_FALLBACK_DELAY_MS = 130L
    private const val INCALL_POWER_BUTTON_BEHAVIOR_HANGUP = 2

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var appContext: Context? = null
    @Volatile private var initialized = false
    private var monitoring = false

    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var displayManager: DisplayManager? = null
    private var powerManager: PowerManager? = null

    private var isProximityNear = false
    private var lastProximityNearElapsedMs = -1L
    private var lastDisplayState = Display.STATE_ON
    private var lastDisplayOffElapsedMs = -1L
    private var lastWakeElapsedMs = -1L
    private var alreadyWokeForCurrentCover = false
    private var wakeJob: Job? = null

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val sensor = proximitySensor ?: return
            val distance = event.values.firstOrNull() ?: return
            val maxRange = sensor.maximumRange.coerceAtLeast(0.1f)
            val near = distance < maxRange && distance < 5f
            val now = SystemClock.elapsedRealtime()
            if (near) {
                if (!isProximityNear) {
                    alreadyWokeForCurrentCover = false
                }
                isProximityNear = true
                lastProximityNearElapsedMs = now
                // If the display already blanked slightly before the sensor callback arrived, check now.
                checkAndWakeIfBlackedOut(now)
            } else {
                isProximityNear = false
                alreadyWokeForCurrentCover = false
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
                ScreenStateTracker.isScreenOn,
                ScreenStateTracker.isDeviceLocked,
            ) { enabled, screenOn, locked ->
                enabled && screenOn && !locked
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
        alreadyWokeForCurrentCover = false
        lastDisplayOffElapsedMs = -1L
        lastDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON

        runCatching {
            sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_UI, mainHandler)
            dm.registerDisplayListener(displayListener, mainHandler)
            monitoring = true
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
        alreadyWokeForCurrentCover = false
    }

    private fun checkAndWakeIfBlackedOut(nowElapsedMs: Long) {
        val dm = displayManager ?: return
        val pm = powerManager ?: return
        val currentDisplayState = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: return
        val prevState = lastDisplayState
        lastDisplayState = currentDisplayState

        if (currentDisplayState == Display.STATE_ON) {
            // Display came back on cleanly.
            lastDisplayOffElapsedMs = -1L
            return
        }
        if (currentDisplayState == Display.STATE_OFF && prevState != Display.STATE_OFF) {
            lastDisplayOffElapsedMs = nowElapsedMs
        }

        val msSinceNear = if (lastProximityNearElapsedMs > 0L) nowElapsedMs - lastProximityNearElapsedMs else Long.MAX_VALUE
        val msSinceDisplayOff = if (lastDisplayOffElapsedMs > 0L) nowElapsedMs - lastDisplayOffElapsedMs else Long.MAX_VALUE
        val msSinceWake = if (lastWakeElapsedMs > 0L) nowElapsedMs - lastWakeElapsedMs else Long.MAX_VALUE
        val shouldWake = shouldTriggerProximityWake(
            previousDisplayState = prevState,
            currentDisplayState = currentDisplayState,
            isInteractive = pm.isInteractive,
            isProximityNear = isProximityNear,
            msSinceProximityNear = msSinceNear,
            msSinceLastWake = msSinceWake,
            alreadyWokeForCurrentCover = alreadyWokeForCurrentCover,
            msSinceDisplayOff = msSinceDisplayOff,
        )
        if (!shouldWake) return

        alreadyWokeForCurrentCover = true
        lastWakeElapsedMs = nowElapsedMs
        triggerShizukuWake()
    }

    private fun triggerShizukuWake() {
        val ctx = appContext ?: return
        wakeJob?.cancel()
        wakeJob = scope.launch(Dispatchers.IO) {
            if (!ShizukuWakeApi.isReady()) return@launch
            // 1. Safe wake first: IPowerManager.wakeUp + KEYCODE_WAKEUP (never sleeps an awake screen).
            ShizukuWakeApi.wakeUpPowerManager()
            ShizukuWakeApi.injectKeyEvent(KeyEvent.KEYCODE_WAKEUP)

            // 2. Some devices require KEYCODE_POWER to override an active PROXIMITY_SCREEN_OFF_WAKE_LOCK.
            // Re-verify the display is still off & interactive, and never send power if "Power button ends call" is set.
            delay(POWER_FALLBACK_DELAY_MS)
            val dm = displayManager ?: return@launch
            val pm = powerManager ?: return@launch
            val stillBlanked = dm.getDisplay(Display.DEFAULT_DISPLAY)?.state == Display.STATE_OFF && pm.isInteractive
            if (!stillBlanked) return@launch
            val powerEndsCall = runCatching {
                Settings.Secure.getInt(ctx.contentResolver, "incall_power_button_behavior", 1) ==
                    INCALL_POWER_BUTTON_BEHAVIOR_HANGUP
            }.getOrDefault(false)
            if (!powerEndsCall) {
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
