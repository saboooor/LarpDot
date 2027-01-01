package ca.saboor.larpdot.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal object StatusBarIconBounds {
    val visible = MutableStateFlow<List<IntRect>>(emptyList())
    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()
    private val refreshSignal = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val icons = setOf("clock", "battery", "mobile_combo", "wifi_combo", "ongoing_activity_chip", "ongoing_call_chip")
    private val groups = setOf("notificationIcons", "statusIcons", "system_icons", "notification_icon_area_inner")

    fun refreshNow() {
        refreshSignal.tryEmit(Unit)
    }

    suspend fun observe(service: AccessibilityService) {
        combine(visible.subscriptionCount, ScreenStateTracker.isScreenOn) { subscribers, screenOn ->
            subscribers > 0 && screenOn
        }.distinctUntilChanged().collectLatest { needed ->
            if (!needed) {
                visible.value = emptyList()
                _revision.value += 1L
                return@collectLatest
            }
            while (true) {
                visible.value = withContext(Dispatchers.IO) { runCatching { read(service.windows.orEmpty()) }.getOrDefault(emptyList()) }
                _revision.value += 1L
                withTimeoutOrNull(1000) { refreshSignal.first() }
            }
        }
    }

    @Suppress("DEPRECATION")
    internal fun read(windows: List<AccessibilityWindowInfo>): List<IntRect> {
        val result = linkedSetOf<IntRect>()
        val rect = Rect()
        try {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM ||
                    (Build.VERSION.SDK_INT >= 30 && window.displayId != Display.DEFAULT_DISPLAY)) continue
                window.getBoundsInScreen(rect)
                if (rect.top != 0 || rect.height() !in 1..(rect.width() / 4)) continue
                val root = window.root ?: continue
                try {
                    if (root.packageName != "com.android.systemui") continue
                    collectIcons(root, result)
                } finally { root.recycle() }
            }
        } finally { windows.forEach { it.recycle() } }
        return result.toList()
    }

    @Suppress("DEPRECATION")
    internal fun collectIcons(root: AccessibilityNodeInfo, result: MutableSet<IntRect>) {
        var visited = 0
        val rect = Rect()
        fun walk(node: AccessibilityNodeInfo, insideIcons: Boolean, insideStart: Boolean) {
            if (++visited > 256) return
            val id = node.viewIdResourceName?.substringAfterLast('/')
            // Pixel SystemUI wraps the visible status bar in an invisible
            // AndroidViewHolder. Visibility applies to the icon, not its ancestors.
            val clock = insideStart && id == null && node.className == "android.widget.TextView"
            val iconGroup = insideIcons || id in groups
            val namedIcon = id in icons
            // A fresh window root can still return cached children. Refresh both
            // group membership and icon bounds before using them on this tick.
            if ((iconGroup || namedIcon || clock) && !node.refresh()) return
            val children = node.childCount
            if (node.isVisibleToUser && (namedIcon || (children == 0 && (insideIcons || clock)))) {
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty) result += IntRect(rect.left, rect.top, rect.right, rect.bottom)
                return
            }
            val startSide = insideStart || id == "status_bar_start_side_content"
            for (index in 0 until children) {
                if (visited >= 256) break
                val child = node.getChild(index) ?: continue
                try { walk(child, iconGroup, startSide) } finally { child.recycle() }
            }
        }
        walk(root, false, false)
    }
}

internal const val STATUS_ICON_MARGIN_DP = 3f
private const val STATUS_ICON_RETURN_THRESHOLD_DP = 8f

/** Compare each edge with the last room used for layout, so gradual changes still add up. */
internal fun stableStatusBarRoomPx(previous: Float, measured: Float, preferredWidth: Float, density: Float): Float {
    // Keep 1 dp of clearance. At or below the preferred width statusBarWingRoom
    // may have already used the entire margin, so tightening must take effect immediately.
    val spare = if (measured > preferredWidth) (STATUS_ICON_MARGIN_DP - 1f) * density else 0f
    // Wait for more than a clock digit's worth of space before moving back.
    val returnThreshold = previous + STATUS_ICON_RETURN_THRESHOLD_DP * density
    return if (measured in (previous - spare)..returnThreshold) previous else measured
}

/** Physical space from each edge of the camera to the nearest icon in the same horizontal strip. */
internal fun statusBarWingRoom(
    icons: List<IntRect>, centerX: Float, centerY: Float, span: Float, height: Float,
    screenWidth: Float, margin: Float, preferredWidth: Float = 0f,
): Pair<Float, Float> {
    val start = centerX - span / 2
    val end = centerX + span / 2
    var left = start
    var right = screenWidth - end
    // SystemUI includes the icon's transparent padding in its bounds. Give up the
    // extra gap before shrinking a padded wing, without crossing the icon slot.
    fun available(gap: Float) = maxOf(gap - margin, minOf(gap, preferredWidth))
    for (icon in icons) {
        if (icon.bottom <= centerY - height / 2 || icon.top >= centerY + height / 2) continue
        if (icon.left < centerX) left = minOf(left, available(start - icon.right))
        if (icon.right > centerX) right = minOf(right, available(icon.left - end))
    }
    return left.coerceAtLeast(0f) to right.coerceAtLeast(0f)
}
