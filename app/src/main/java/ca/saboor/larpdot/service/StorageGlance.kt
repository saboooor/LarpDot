package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import ca.saboor.larpdot.notification.NotificationActivityInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

internal val storageThresholds = listOf(0, 5, 10, 100)

internal fun storageGlance(
    available: Long,
    total: Long,
    threshold: Int,
    open: PendingIntent? = null,
    format: (Long) -> String,
): NotificationActivityInfo? {
    if (threshold == 0 || threshold !in storageThresholds || total <= 0 || available !in 0L..total) return null
    // Compare before rounding the label, without overflowing the byte count.
    val limit = total / 100 * threshold + total % 100 * threshold / 100
    if (available > limit) return null
    val free = format(available)
    val used = total - available
    return glance(IslandGlances.STORAGE, "Internal storage", "$free free",
        "${format(used)} of ${format(total)} used", free, 0L, open).copy(
        // Generic progress replaces the compact label with a percentage ring.
        storageUsedFraction = used.toFloat() / total,
        notificationColor = if (available <= total / 10) 0xFFFFBD66.toInt() else 0xFF80DBFF.toInt(),
    )
}

internal suspend fun watchStorage(c: Context, threshold: Int) {
    val open = runCatching {
        val settings = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        if (settings.resolveActivity(c.packageManager) != null) {
            PendingIntent.getActivity(c, 0, settings, PendingIntent.FLAG_IMMUTABLE)
        } else null
    }.getOrNull()
    try {
        minuteTicks().map {
            try {
                val disk = StatFs(Environment.getDataDirectory().absolutePath)
                storageGlance(disk.availableBytes, disk.totalBytes, threshold, open) {
                    Formatter.formatShortFileSize(c, it)
                }
            } catch (_: RuntimeException) {
                // Don't leave a stale reading up while the volume is unavailable.
                null
            }
        }.flowOn(Dispatchers.IO).distinctUntilChanged().collect { publishGlance(IslandGlances.STORAGE, it) }
    } finally {
        publishGlance(IslandGlances.STORAGE, null)
    }
}
