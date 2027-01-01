package ca.saboor.larpdot.ui.overlay

import android.app.PendingIntent
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.CustomAccessibilityAction
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind

internal val LocalIslandAccessibility = staticCompositionLocalOf<IslandAccessibility?> { null }

/** The touch window exposes actions for the separate, non-touchable Compose drawing window. */
internal class IslandAccessibility(private val host: View) : View.AccessibilityDelegate() {
    private data class ActionGroup(
        val target: Any?,
        val description: String,
        val actions: List<CustomAccessibilityAction>,
        val ids: List<Int>,
    )

    private val groups = linkedMapOf<Any, ActionGroup>()
    private var swipeDownFallback: (() -> Unit)? = null
    private var expanded = false

    init {
        host.accessibilityDelegate = this
        host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun update(owner: Any, description: String, actions: List<CustomAccessibilityAction>, target: Any? = null) {
        // Android may send an action from a cached node after the island has changed. Keep IDs
        // through an ordinary recomposition, but retire them when the target or menu changes.
        val previous = groups[owner]?.takeIf {
            it.target == target && it.description == description && it.actions.size == actions.size &&
                actions.indices.all { index -> it.actions[index].label == actions[index].label }
        }
        val ids = previous?.ids ?: List(actions.size) { 0x02000000 or View.generateViewId() }
        groups[owner] = ActionGroup(target, description, actions, ids)
        if (previous == null) refresh()
    }

    fun remove(owner: Any) {
        if (groups.remove(owner) != null) refresh()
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
            swipeDownFallback != null -> "Open Campfire"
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
        // Identical app button titles and privacy-filtered bubble names must remain distinguishable.
        // Number only duplicate labels, without exposing any hidden notification text.
        val totals = visible.values.flatMap { it.actions }.groupingBy { it.label }.eachCount()
        val seen = mutableMapOf<String, Int>()
        for (group in visible.values) {
            group.actions.forEachIndexed { index, action ->
                val total = totals.getValue(action.label)
                val label = if (total == 1) action.label else {
                    val position = (seen[action.label] ?: 0) + 1
                    seen[action.label] = position
                    "${action.label} ($position of $total)"
                }
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(group.ids[index], label))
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
        for (group in visible.values) {
            val index = group.ids.indexOf(action)
            if (index >= 0) return group.actions[index].action()
        }
        return super.performAccessibilityAction(host, action, args)
    }
}

internal object ExpandedIslandAccessibilityOwner
internal object PrimaryIslandAccessibilityOwner

// Include the actual intents so an update replacing an action under the same title also retires
// the cached command. Progress, chronometer ticks and artwork do not affect command identity.
private data class NotificationCommandTarget(
    val key: String,
    val startedAtMillis: Long,
    val channelId: String?,
    val contentIntent: PendingIntent?,
    val actions: List<NotificationActivityAction>,
)

@Composable
internal fun RegisterIslandAccessibility(
    owner: Any,
    description: String,
    actions: List<CustomAccessibilityAction>,
    activity: NotificationActivityInfo? = null,
) {
    val bridge = LocalIslandAccessibility.current ?: return
    val target = activity?.let {
        NotificationCommandTarget(it.key, it.startedAtMillis, it.channelId, it.contentIntent, it.actions)
    }
    DisposableEffect(bridge, owner) {
        onDispose { bridge.remove(owner) }
    }
    SideEffect { bridge.update(owner, description, actions, target) }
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
