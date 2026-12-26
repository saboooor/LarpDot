package ca.saboor.larpdot.service

import android.view.accessibility.AccessibilityNodeInfo

internal enum class SystemUiVisibility { ALLOWED, SHADE, VOLUME, BLOCKED }

/** Check only public System UI containers, never field values or keypad buttons. */
internal object KeyguardLayout {
    private const val ID = "com.android.systemui:id/"
    private val credentialPanels = listOf(
        "keyguard_security_container", "keyguard_bouncer_container", "bouncer_message_view",
        "keyguard_pin_view", "keyguard_pattern_view", "keyguard_password_view", "pin_container",
    )
    private val legacyLockViews = listOf(
        "keyguard_header", "keyguard_status_view", "keyguard_status_bar",
        "keyguard_clock_container",
    )

    fun hasVolumeDialog(root: AccessibilityNodeInfo): Boolean =
        root.hasVisible("volume_dialog") || root.hasVisible("volume_dialog_container") ||
            root.hasVisible("volume_dialog_slider") || root.hasVisible("volume_row_slider")

    fun visibility(root: AccessibilityNodeInfo): SystemUiVisibility {
        val rootId = root.viewIdResourceName
        val composedPanel = rootId == ID + "legacy_window_root" &&
            root.hasVisible("quick_settings_container") { it.hasQuickSettingsPanel() }
        return visibility(rootId, composedPanel) { root.hasVisible(it) }
    }

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.hasVisible(
        name: String,
        matches: (AccessibilityNodeInfo) -> Boolean = { true },
    ): Boolean {
        val nodes = findAccessibilityNodeInfosByViewId(ID + name)
        return try {
            nodes.any { it.isVisibleToUser && matches(it) }
        } finally {
            nodes.forEach { it.recycle() }
        }
    }

    // Compose exposes virtual panels that findAccessibilityNodeInfosByViewId cannot find.
    // Follow only the unnamed wrappers inside Quick Settings and stop before the tiles.
    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.hasQuickSettingsPanel(depth: Int = 0): Boolean {
        if (depth >= 5) return false
        for (index in 0 until minOf(childCount, 4)) {
            val child = getChild(index) ?: continue
            try {
                when (child.viewIdResourceName) {
                    ID + "expanded_qs_scroll_view", ID + "quick_settings_panel", ID + "quick_qs_panel" ->
                        if (child.isVisibleToUser) return true
                    null -> if (childCount == 1 && child.hasQuickSettingsPanel(depth + 1)) return true
                }
            } finally {
                child.recycle()
            }
        }
        return false
    }

    internal fun visibility(
        rootId: String?,
        composedPanel: Boolean = false,
        visible: (String) -> Boolean,
    ): SystemUiVisibility {
        val scene = rootId == ID + "scene_window_root"
        val shade = composedPanel || visible("quick_qs_panel") || visible("quick_settings_panel")
        // SceneContainer keeps the lock screen and its indication area mounted behind the
        // credential prompt. The prompt itself may be private, but the header leaves the scene.
        if (!shade) {
            val lock = if (scene) visible("keyguard_header") else legacyLockViews.any(visible)
            if (!lock) return SystemUiVisibility.BLOCKED
        }
        if (credentialPanels.any(visible)) return SystemUiVisibility.BLOCKED
        return if (shade) SystemUiVisibility.SHADE else SystemUiVisibility.ALLOWED
    }
}

internal fun SystemUiVisibility.withVolumeWindow(visible: Boolean): SystemUiVisibility =
    if (visible && this == SystemUiVisibility.ALLOWED) SystemUiVisibility.VOLUME else this
