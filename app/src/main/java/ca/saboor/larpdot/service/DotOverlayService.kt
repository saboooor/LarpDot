package ca.saboor.larpdot.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import android.view.WindowManager
import ca.saboor.larpdot.flashlight.FlashlightController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Standard system overlay service that acts as a fallback when Accessibility Service is not enabled.
 * Uses TYPE_APPLICATION_OVERLAY in WindowManager.
 */
class DotOverlayService : Service() {
    private val overlayHost = OverlayHostCoordinator()
    private var serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // If accessibility service is already actively handling the overlay, do not create duplicate
        if (DotAccessibilityService.isServiceConnected.value) {
            stopSelf()
            return
        }

        overlayHost.attach(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        _isRunning.value = true

        serviceScope.launch {
            overlayHost.requests()
                .combine(OverlayPreferences.isEnabledFlow) { request, enabled -> request to enabled }
                .distinctUntilChanged()
                .collectLatest { (request, enabled) ->
                    // Only the accessibility host can distinguish a secure lock screen from its unlock prompt.
                    if (enabled && !request.checkKeyguard && request.presentation != OverlayPresentation.HIDDEN) {
                        overlayHost.show(request.presentation, request.hideCompact)
                    } else {
                        overlayHost.hide(
                            immediate = request.checkKeyguard,
                            pendingDisplayState = request.pendingDisplayState.takeIf { enabled },
                        )
                        if (!enabled && !OverlayPreferences.isEnabledFlow.value) stopSelf()
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "ca.saboor.larpdot.ACTION_TOGGLE_FLASHLIGHT") {
            FlashlightController.toggleFlashlight()
        }

        if (DotAccessibilityService.isServiceConnected.value) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!OverlayPreferences.isOverlayEnabled(this)) return START_NOT_STICKY

        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayHost.onConfigurationChanged(newConfig)
    }

    override fun onDestroy() {
        _isRunning.value = false
        serviceJob.cancel()
        overlayHost.destroy()
        super.onDestroy()
    }

    companion object {
        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
        fun start(context: Context) {
            if (!OverlayPreferences.isOverlayEnabled(context)) return
            try {
                val intent = Intent(context, DotOverlayService::class.java)
                context.startService(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, DotOverlayService::class.java)
                context.stopService(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
