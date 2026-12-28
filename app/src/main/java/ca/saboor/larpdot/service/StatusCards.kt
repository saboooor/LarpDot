package ca.saboor.larpdot.service

import android.content.Context
import android.text.format.DateFormat
import ca.saboor.larpdot.notification.NotificationActivitySettings
import java.util.Date
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal fun NotificationActivitySettings.pinnedStatus(): PinnedStatus? {
    if (!pinnedClock && !pinnedBattery) return null
    val limit = when {
        !pinnedBattery -> null
        pinnedBatteryLowOnly -> lowBatteryThresholdPercent
        else -> 100
    }
    return PinnedStatus(pinnedClock, limit)
}

internal data class PinnedStatus(val showClock: Boolean, val batteryLimit: Int?) {
    fun labels(clock: Flow<String>, battery: Flow<Int?>): Flow<String> {
        val time = if (showClock) clock else flowOf(null)
        val percent = if (batteryLimit == null) flowOf(null) else battery.map { level ->
            level?.takeIf { it <= batteryLimit }?.let { "$it%" }
        }.distinctUntilChanged()
        return combine(time, percent) { now, charge ->
            listOfNotNull(now, charge).joinToString(" · ")
        }.distinctUntilChanged()
    }
}

internal fun minuteTicks() = flow {
    while (true) {
        val now = System.currentTimeMillis()
        emit(now)
        delay(60_000 - now % 60_000)
    }
}

internal suspend fun watchPinned(c: Context, status: PinnedStatus) {
    val clock = minuteTicks().map { DateFormat.getTimeFormat(c).format(Date(it)) }
    try {
        status.labels(clock, SystemEventManager.placeholderData.map { it.batteryPercent }).collect { label ->
            publishGlance(IslandGlances.PINNED, label.takeIf(String::isNotEmpty)?.let {
                glance(IslandGlances.PINNED, "Status", "Clock & battery", it, it, 0)
            })
        }
    } finally { publishGlance(IslandGlances.PINNED, null) }
}

internal suspend fun watchLockIndicator() {
    var previouslyLocked = false
    try {
        ScreenStateTracker.isDeviceLocked.collectLatest { locked ->
            if (locked || previouslyLocked) {
                previouslyLocked = locked
                val label = if (locked) "Locked" else "Unlocked"
                publishGlance(IslandGlances.LOCK, glance(IslandGlances.LOCK, "Device", label, "", label, 0))
                if (!locked) { delay(2200); publishGlance(IslandGlances.LOCK, null) }
            }
        }
    } finally { publishGlance(IslandGlances.LOCK, null) }
}
