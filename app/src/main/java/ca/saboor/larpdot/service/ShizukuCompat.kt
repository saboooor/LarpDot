package ca.saboor.larpdot.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

internal enum class ShizukuAccessState {
    NOT_RUNNING,
    UNSUPPORTED,
    NEEDS_PERMISSION,
    PERMISSION_DENIED,
    READY,
}

/** Access belongs to the app. Check extra permissions only for the feature that needs them. */
internal object ShizukuCompat {
    private const val PERMISSION_REQUEST = 110
    private val _status = MutableStateFlow(ShizukuAccessState.NOT_RUNNING)
    val status = _status.asStateFlow()

    fun initialize() {
        Shizuku.addBinderReceivedListenerSticky(::refreshStatus)
        Shizuku.addBinderDeadListener { _status.value = ShizukuAccessState.NOT_RUNNING }
        Shizuku.addRequestPermissionResultListener { _, _ -> refreshStatus() }
        refreshStatus()
    }

    fun refreshStatus() {
        _status.value = checkState()
    }

    fun requestPermission() {
        refreshStatus()
        if (status.value == ShizukuAccessState.NEEDS_PERMISSION) {
            runCatching { Shizuku.requestPermission(PERMISSION_REQUEST) }.onFailure { refreshStatus() }
        }
    }

    private val SHIZUKU_MANAGER_PACKAGES = listOf(
        "af.shizuku.plus.api",
        "moe.shizuku.privileged.api",
    )

    fun checkState(requiredRemotePermissions: List<String> = emptyList()): ShizukuAccessState =
        runCatching {
            when {
                !Shizuku.pingBinder() -> ShizukuAccessState.NOT_RUNNING
                Shizuku.isPreV11() -> ShizukuAccessState.UNSUPPORTED
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                    if (Shizuku.shouldShowRequestPermissionRationale()) {
                        ShizukuAccessState.PERMISSION_DENIED
                    } else {
                        ShizukuAccessState.NEEDS_PERMISSION
                    }
                requiredRemotePermissions.any { perm ->
                    Shizuku.checkRemotePermission(perm) != PackageManager.PERMISSION_GRANTED
                } -> ShizukuAccessState.UNSUPPORTED
                else -> ShizukuAccessState.READY
            }
        }.getOrDefault(ShizukuAccessState.NOT_RUNNING)

    fun isBinderReadyAndPermitted(): Boolean = checkState() == ShizukuAccessState.READY

    fun managerLaunchIntent(context: Context): Intent? =
        SHIZUKU_MANAGER_PACKAGES.firstNotNullOfOrNull { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)
        }

    fun wrapSystemService(serviceName: String): IBinder? {
        val binder = SystemServiceHelper.getSystemService(serviceName) ?: return null
        return ShizukuBinderWrapper(binder)
    }
}
