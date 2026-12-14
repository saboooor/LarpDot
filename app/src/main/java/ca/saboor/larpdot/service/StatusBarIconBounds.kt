package ca.saboor.larpdot.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

internal object StatusBarIconBounds {
    val visible = MutableStateFlow<List<IntRect>>(emptyList())
    private val icons = setOf("clock", "battery", "mobile_combo", "wifi_combo", "ongoing_activity_chip", "ongoing_call_chip")
    private val groups = setOf("notificationIcons", "statusIcons", "system_icons", "notification_icon_area_inner")

    suspend fun observe(service: AccessibilityService) {
        combine(visible.subscriptionCount, ScreenStateTracker.isScreenOn) { subscribers, screenOn ->
            subscribers > 0 && screenOn
        }.distinctUntilChanged().collectLatest { needed ->
            if (!needed) { visible.value = emptyList(); return@collectLatest }
            while (true) {
                visible.value = withContext(Dispatchers.IO) { runCatching { read(service.windows.orEmpty()) }.getOrDefault(emptyList()) }
                delay(1000)
            }
        }
    }

    @Suppress("DEPRECATION")
    internal fun read(windows: List<AccessibilityWindowInfo>): List<IntRect> {
        val result = mutableListOf<IntRect>()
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
                    var visited = 0
                    fun walk(node: AccessibilityNodeInfo, insideIcons: Boolean) {
                        if (++visited > 256 || !node.isVisibleToUser) return
                        val id = node.viewIdResourceName?.substringAfterLast('/')
                        val children = node.childCount
                        if (id in icons || (insideIcons && children == 0)) {
                            node.getBoundsInScreen(rect)
                            if (!rect.isEmpty) result += IntRect(rect.left, rect.top, rect.right, rect.bottom)
                        } else {
                            for (index in 0 until children) {
                                if (visited >= 256) break
                                val child = node.getChild(index) ?: continue
                                try { walk(child, insideIcons || id in groups) } finally { child.recycle() }
                            }
                        }
                    }
                    walk(root, false)
                } finally { root.recycle() }
            }
        } finally { windows.forEach { it.recycle() } }
        return result
    }
}

/** Physical space from each edge of the camera to the nearest icon in the same horizontal strip. */
internal fun statusBarWingRoom(icons: List<IntRect>, centerX: Float, centerY: Float,
    span: Float, height: Float, screenWidth: Float, margin: Float): Pair<Float, Float> {
    var left = 0f
    var right = screenWidth
    for (icon in icons) {
        if (icon.bottom <= centerY - height / 2 || icon.top >= centerY + height / 2) continue
        if (icon.left < centerX) left = maxOf(left, icon.right + margin)
        if (icon.right > centerX) right = minOf(right, icon.left - margin)
    }
    return (centerX - span / 2 - left).coerceAtLeast(0f) to (right - centerX - span / 2).coerceAtLeast(0f)
}
