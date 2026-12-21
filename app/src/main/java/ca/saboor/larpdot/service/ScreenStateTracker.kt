package ca.saboor.larpdot.service

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockScreenNotificationPolicy(
    val showNotifications: Boolean = false,
    val allowPrivateNotifications: Boolean = false,
    val isSecureLockScreen: Boolean = true,
)

internal fun NotificationActivityInfo.visibleInExpandedList(
    notifications: Map<String, CustomNotification>,
    policy: LockScreenNotificationPolicy,
): Boolean = when {
    kind == NotificationActivityKind.GLANCE -> key == IslandGlances.LOCK
    isSystemActivity -> true
    // Never show an unranked or secret notification while waiting for its metadata.
    else -> notifications[key]?.takeIf { it.postedAt == postedAtMillis && it.packageName == packageName }
        ?.isVisibleOnLockScreen(policy) == true
}

object ScreenStateTracker {
    private const val SETTING_LOCK_SCREEN_SHOW_NOTIFICATIONS = "lock_screen_show_notifications"
    private const val SETTING_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS = "lock_screen_allow_private_notifications"

    private val _isScreenOn = MutableStateFlow(true)
    val isScreenOn: StateFlow<Boolean> = _isScreenOn.asStateFlow()

    // The panel can still be drawing the AOD transition after SCREEN_OFF.
    private val _displayState = MutableStateFlow(Display.STATE_UNKNOWN)
    internal val displayState = _displayState.asStateFlow()

    private val _isDeviceLocked = MutableStateFlow(false)
    val isDeviceLocked: StateFlow<Boolean> = _isDeviceLocked.asStateFlow()

    private val _lockScreenNotificationPolicy = MutableStateFlow(LockScreenNotificationPolicy())
    val lockScreenNotificationPolicy: StateFlow<LockScreenNotificationPolicy> =
        _lockScreenNotificationPolicy.asStateFlow()

    private var isInitialized = false
    private var appContext: Context? = null
    private var keyguardManager: KeyguardManager? = null

    private val lockScreenSettingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            appContext?.let(::updateLockScreenNotificationPolicy)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    _displayState.value = Display.STATE_ON
                    _isScreenOn.value = true
                    context?.let {
                        updateLockState(it)
                        updateLockScreenNotificationPolicy(it)
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    _isScreenOn.value = false
                    context?.getSystemService(DisplayManager::class.java)?.let(::updateDisplayState)
                    val km = keyguardManager ?: context?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    _isDeviceLocked.value = km?.let { it.isKeyguardLocked || it.isKeyguardSecure } ?: true
                    context?.let(::updateLockScreenNotificationPolicy)
                }
                Intent.ACTION_USER_PRESENT -> {
                    _displayState.value = Display.STATE_ON
                    _isDeviceLocked.value = false
                    _isScreenOn.value = true
                }
            }
        }
    }

    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true

        val ctx = context.applicationContext
        appContext = ctx
        keyguardManager = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val powerManager = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        _isScreenOn.value = powerManager?.isInteractive ?: true
        val displays = ctx.getSystemService(DisplayManager::class.java)
        if (displays != null) {
            displays.registerDisplayListener(object : DisplayManager.DisplayListener {
                override fun onDisplayChanged(id: Int) {
                    if (id == Display.DEFAULT_DISPLAY) updateDisplayState(displays)
                }
                override fun onDisplayAdded(id: Int) = Unit
                override fun onDisplayRemoved(id: Int) = Unit
            }, Handler(Looper.getMainLooper()))
            updateDisplayState(displays)
        }
        updateLockState(ctx)
        updateLockScreenNotificationPolicy(ctx)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        try {
            ctx.registerReceiver(receiver, filter)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        runCatching {
            val resolver = ctx.contentResolver
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(SETTING_LOCK_SCREEN_SHOW_NOTIFICATIONS),
                false,
                lockScreenSettingsObserver,
            )
            resolver.registerContentObserver(
                Settings.Secure.getUriFor(SETTING_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS),
                false,
                lockScreenSettingsObserver,
            )
        }
    }

    private fun updateDisplayState(displays: DisplayManager) {
        val state = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state
        _displayState.value = state ?: Display.STATE_UNKNOWN
    }

    private fun updateLockState(context: Context) {
        val km = keyguardManager ?: context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        _isDeviceLocked.value = km?.isKeyguardLocked ?: false
    }

    private fun updateLockScreenNotificationPolicy(context: Context) {
        val km = keyguardManager ?: context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isSecure = km?.isKeyguardSecure ?: true
        val showNotifications = runCatching {
            Settings.Secure.getInt(context.contentResolver, SETTING_LOCK_SCREEN_SHOW_NOTIFICATIONS, 0) != 0
        }.getOrDefault(false)
        val allowPrivate = runCatching {
            Settings.Secure.getInt(context.contentResolver, SETTING_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS, 0) != 0
        }.getOrDefault(false)
        _lockScreenNotificationPolicy.value = LockScreenNotificationPolicy(
            showNotifications = showNotifications,
            allowPrivateNotifications = allowPrivate,
            isSecureLockScreen = isSecure,
        )
    }
}
