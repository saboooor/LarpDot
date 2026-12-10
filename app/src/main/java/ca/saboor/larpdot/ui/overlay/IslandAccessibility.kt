package ca.saboor.larpdot.ui.overlay

import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.CustomAccessibilityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind

internal val LocalIslandAccessibility = staticCompositionLocalOf<IslandAccessibility?> { null }

/** The touch window exposes actions for the separate, non-touchable Compose drawing window. */
internal class IslandAccessibility(private val host: View) : View.AccessibilityDelegate() {
    private data class ActionGroup(
        val description: String,
        val actions: List<CustomAccessibilityAction>,
    )

    private val groups = linkedMapOf<Any, ActionGroup>()
    private val ids = mutableMapOf<Pair<Any, String>, Int>()
    private var swipeDownFallback: (() -> Unit)? = null
    private var expanded = false

    init {
        host.accessibilityDelegate = this
        host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(owner: Any, description: String, actions: List<CustomAccessibilityAction>) {
        val previous = groups.put(owner, ActionGroup(description, actions))
        if (previous?.description != description || previous.actions.map { it.label } != actions.map { it.label }) {
            refresh()
        }
    }

    fun remove(owner: Any) {
        if (groups.remove(owner) != null) refresh()
        ids.keys.removeAll { it.first == owner }
    }

    fun setMode(isExpanded: Boolean, fallback: (() -> Unit)?) {
        val changed = expanded != isExpanded || (swipeDownFallback == null) != (fallback == null)
        expanded = isExpanded
        swipeDownFallback = fallback
        if (changed) refresh()
    }

    @Suppress("DEPRECATION")
    fun announce(message: String) {
        if (host.isAttachedToWindow) host.announceForAccessibility(message)
    }

    private fun visibleGroups() = groups.filterKeys { (it == ExpandedIslandAccessibilityOwner) == expanded }

    private fun refresh() {
        val visible = visibleGroups().values
        val description = when {
            visible.size == 1 -> visible.first().description
            visible.isNotEmpty() -> "LarpDot islands"
            swipeDownFallback != null -> "Open swipe-down island"
            else -> null
        }
        host.contentDescription = description
        host.importantForAccessibility = if (description != null) {
            View.IMPORTANT_FOR_ACCESSIBILITY_YES
        } else View.IMPORTANT_FOR_ACCESSIBILITY_NO
        if (host.isAttachedToWindow) host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        val visible = visibleGroups()
        for ((owner, group) in visible) {
            for (action in group.actions) {
                val id = ids.getOrPut(owner to action.label) { 0x02000000 or View.generateViewId() }
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, action.label))
            }
        }
        if (visible.isEmpty() && swipeDownFallback != null) {
            info.isClickable = true
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        }
    }

    override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
        val visible = visibleGroups()
        if (action == AccessibilityNodeInfo.ACTION_CLICK && visible.isEmpty()) {
            val fallback = swipeDownFallback ?: return super.performAccessibilityAction(host, action, args)
            fallback()
            return true
        }
        val (owner, label) = ids.entries.firstOrNull { it.value == action }?.key
            ?: return super.performAccessibilityAction(host, action, args)
        val callback = visible[owner]?.actions?.firstOrNull { it.label == label } ?: return false
        return callback.action()
    }
}

internal object ExpandedIslandAccessibilityOwner
internal object PrimaryIslandAccessibilityOwner

@Composable
internal fun RegisterIslandAccessibility(
    owner: Any,
    description: String,
    actions: List<CustomAccessibilityAction>,
) {
    val bridge = LocalIslandAccessibility.current ?: return
    DisposableEffect(bridge, owner) {
        onDispose { bridge.remove(owner) }
    }
    SideEffect { bridge.update(owner, description, actions) }
}

internal fun islandAccessibilityName(
    type: IslandType,
    customName: String? = null,
    activity: NotificationActivityInfo? = null,
): String = when (type) {
    IslandType.MEDIA -> "Music"
    IslandType.FLASHLIGHT -> "Flashlight"
    IslandType.NOTIFICATION_ACTIVITY -> activity
        ?.takeIf { it.kind == NotificationActivityKind.LIVE_UPDATE }
        ?.title?.takeIf(String::isNotBlank) ?: "Live Activity"
    IslandType.CUSTOM -> customName?.takeIf { it.isNotBlank() } ?: "Custom Island"
}
