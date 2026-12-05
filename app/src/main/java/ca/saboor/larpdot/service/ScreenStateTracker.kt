package ca.saboor.larpdot.service

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockScreenNotificationPolicy(
    val showNotifications: Boolean = false,
    val allowPrivateNotifications: Boolean = false,
    val isSecureLockScreen: Boolean = true,
)

object ScreenStateTracker {
    private const val SETTING_LOCK_SCREEN_SHOW_NOTIFICATIONS = "lock_screen_show_notifications"
    private const val SETTING_LOCK_SCREEN_ALLOW_PRIVATE_NOTIFICATIONS = "lock_screen_allow_private_notifications"

    private val _isScreenOn = MutableStateFlow(true)
    val isScreenOn: StateFlow<Boolean> = _isScreenOn.asStateFlow()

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
                    _isScreenOn.value = true
                    context?.let {
                        updateLockState(it)
                        updateLockScreenNotificationPolicy(it)
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    _isScreenOn.value = false
                    val km = keyguardManager ?: context?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    _isDeviceLocked.value = km?.let { it.isKeyguardLocked || it.isKeyguardSecure } ?: true
                    context?.let(::updateLockScreenNotificationPolicy)
                }
                Intent.ACTION_USER_PRESENT -> {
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
