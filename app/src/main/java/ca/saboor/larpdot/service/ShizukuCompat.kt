package ca.saboor.larpdot.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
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

/**
 * Shared Shizuku availability, permission, manager-launch, and system-service wrapping helpers
 * used across Live Update suppression, DND mode resolution, and earbud battery metadata reads.
 */
internal object ShizukuCompat {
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
