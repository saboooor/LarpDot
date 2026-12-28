package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.LockScreenNotificationPolicy
import ca.saboor.larpdot.service.findAppCustomNotificationContent

/** User-orderable island priority buckets; higher entries take the main island first. */
sealed class IslandPriorityItem(
    val name: String,
    val label: String,
    val subtitle: String,
) {
    data object SHORT_TERM_ALERTS : IslandPriorityItem(
        "SHORT_TERM_ALERTS", "Auto-Dismiss Alerts", "Temporary charging, Bluetooth, sound mode, screenshots",
    )
    data object LIVE_ACTIVITIES : IslandPriorityItem("LIVE_ACTIVITIES", "Live Activities", "Calls, timers, downloads & progress")
    data object MEDIA : IslandPriorityItem("MEDIA", "Music", "Now playing & audio controls")
    data object PINNED_SHORT_TERM : IslandPriorityItem(
        "PINNED_SHORT_TERM", "Pinned Alerts", "Pinned Bluetooth battery, charging, sound mode",
    )
    data object NAVIGATION : IslandPriorityItem("NAVIGATION", "Navigation", "Turn-by-turn maps & trips")
    data object FLASHLIGHT : IslandPriorityItem("FLASHLIGHT", "Flashlight", "Torch status & brightness")
    data class Provider(val component: String) : IslandPriorityItem("PROVIDER:$component", component.substringBefore('/'), "Island provider")
    data class Custom(val islandId: String) : IslandPriorityItem("CUSTOM:$islandId", "Custom Island", "Custom island layout")

    companion object {
        fun fromName(raw: String): IslandPriorityItem? {
            val name = raw.trim()
            if (name.startsWith("PROVIDER:")) return name.removePrefix("PROVIDER:").takeIf { '/' in it }?.let(::Provider)
            if (name.startsWith("CUSTOM:")) {
                return name.removePrefix("CUSTOM:").takeIf(String::isNotBlank)?.let(::Custom)
            }
            return DEFAULT_ISLAND_PRIORITY_ORDER.firstOrNull { it.name == name }
        }
    }
}

val DEFAULT_ISLAND_PRIORITY_ORDER: List<IslandPriorityItem> = listOf(
    IslandPriorityItem.SHORT_TERM_ALERTS,
    IslandPriorityItem.LIVE_ACTIVITIES,
    IslandPriorityItem.MEDIA,
    IslandPriorityItem.PINNED_SHORT_TERM,
    IslandPriorityItem.NAVIGATION,
    IslandPriorityItem.FLASHLIGHT,
)

fun normalizeIslandPriorityOrder(order: List<IslandPriorityItem>): List<IslandPriorityItem> {
    return (order + DEFAULT_ISLAND_PRIORITY_ORDER).distinct()
}

internal fun islandPriorityOrderWithCustom(
    order: List<IslandPriorityItem>,
    islands: List<CustomIsland>,
): List<IslandPriorityItem> {
    val customItems = islands.filterNot { it.isSwipeDownOnly }.map { IslandPriorityItem.Custom(it.id) }
    val savedItems = order.filter { it !is IslandPriorityItem.Custom || it in customItems }
    return normalizeIslandPriorityOrder(customItems.filterNot { it in savedItems } + savedItems)
}

internal fun islandPriorityScore(
    item: IslandPriorityItem,
    priorityOrder: List<IslandPriorityItem> = DEFAULT_ISLAND_PRIORITY_ORDER,
): Int {
    val normalized = normalizeIslandPriorityOrder(priorityOrder)
    val index = normalized.indexOf(item)
    return if (index >= 0) (normalized.size - index) * 100 else 100
}

/** A stable identity and priority are all a provider needs to participate in stacking. */
data class IslandCandidate<T>(val id: String, val priority: Int, val content: T)

data class IslandStack<T>(val ordered: List<IslandCandidate<T>>) {
    val primary get() = ordered.firstOrNull()
    val secondary get() = ordered.drop(1)
}

/** Higher priorities win; stable IDs break ties so content updates never shuffle slots. */
fun <T> resolveIslandStack(candidates: List<IslandCandidate<T>>): IslandStack<T> {
    require(candidates.map { it.id }.distinct().size == candidates.size) {
        "Island provider IDs must be unique"
    }
    return IslandStack(candidates.sortedWith(
        compareByDescending<IslandCandidate<T>> { it.priority }.thenBy { it.id },
    ))
}

/** Central adapter for the built-in providers. Keep priority decisions out of renderers. */
fun builtInIslandStack(
    music: Boolean,
    flashlight: Boolean,
    activity: Boolean,
    activityHasRightWing: Boolean = true,
    activityKind: NotificationActivityKind? = null,
    activityIsPinnedShortTerm: Boolean = false,
    priorityOrder: List<IslandPriorityItem> = DEFAULT_ISLAND_PRIORITY_ORDER,
): IslandStack<IslandType> {
    val normalized = normalizeIslandPriorityOrder(priorityOrder)
    val shortTermScore = islandPriorityScore(IslandPriorityItem.SHORT_TERM_ALERTS, normalized)
    val pinnedShortTermScore = islandPriorityScore(IslandPriorityItem.PINNED_SHORT_TERM, normalized)
    val liveActivityScore = islandPriorityScore(IslandPriorityItem.LIVE_ACTIVITIES, normalized)
    val mediaScore = islandPriorityScore(IslandPriorityItem.MEDIA, normalized)
    val navigationScore = islandPriorityScore(IslandPriorityItem.NAVIGATION, normalized)
    val flashlightScore = islandPriorityScore(IslandPriorityItem.FLASHLIGHT, normalized)

    return resolveIslandStack(buildList {
        if (activity) {
            val isShortTermKind = activityKind == NotificationActivityKind.BATTERY_CHARGING ||
                activityKind == NotificationActivityKind.BATTERY_LOW ||
                activityKind == NotificationActivityKind.SOUND_MODE ||
                activityKind == NotificationActivityKind.DND ||
                activityKind == NotificationActivityKind.BLUETOOTH ||
                activityKind == NotificationActivityKind.AUDIO_OUTPUT ||
                activityKind == NotificationActivityKind.SYSTEM_STATUS
            val priority = when {
                isShortTermKind && activityIsPinnedShortTerm -> pinnedShortTermScore
                isShortTermKind -> shortTermScore
                activityKind == NotificationActivityKind.NAVIGATION -> navigationScore
                activityHasRightWing -> liveActivityScore
                else -> minOf(liveActivityScore, mediaScore - 10)
            }
            add(IslandCandidate("live-activity", priority, IslandType.NOTIFICATION_ACTIVITY))
        }
        if (music) add(IslandCandidate("media", mediaScore, IslandType.MEDIA))
        if (flashlight) add(IslandCandidate("flashlight", flashlightScore, IslandType.FLASHLIGHT))
    })
}

/**
 * Splits secondary bubbles across the left and right sides of the camera based on how much
 * content sits on each side (including the main island's visible left and right wings).
 *
 * - Minimizes `|rightTotal - leftTotal|`.
 * - When the total content is odd or cannot be divided evenly (e.g. indivisible multi-item
 *   mini-pills), prefers placing more content on the right than on the left.
 * - Breaks ties among equally balanced splits by matching priority-ordered greedy placement
 *   earliest.
 * - Left items are reversed so higher-priority left bubbles stay closest to the main island while
 *   additional left bubbles grow outward to the left.
 */
internal data class SecondarySideSplit<T>(
    val left: List<T>,
    val right: List<T>,
)

internal fun <T> splitSecondarySlots(
    secondary: List<T>,
    primaryLeftContent: Int = 1,
    primaryRightContentWithRightBubble: Int = 1,
    primaryRightContentWithoutRightBubble: Int = primaryRightContentWithRightBubble,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    contentCount: (T) -> Int = { 1 },
): SecondarySideSplit<T> {
    when (wingPlacement) {
        CompactWingPlacement.LEADING -> return SecondarySideSplit(secondary.asReversed(), emptyList())
        CompactWingPlacement.TRAILING -> return SecondarySideSplit(emptyList(), secondary)
        CompactWingPlacement.SPLIT -> Unit
    }
    if (secondary.isEmpty()) return SecondarySideSplit(emptyList(), emptyList())

    val leftBase = primaryLeftContent.coerceAtLeast(0)
    val rightBaseWithBubble = primaryRightContentWithRightBubble.coerceAtLeast(0)
    val rightBaseWithoutBubble = primaryRightContentWithoutRightBubble.coerceAtLeast(0)
    val weights = IntArray(secondary.size) { index -> contentCount(secondary[index]).coerceAtLeast(1) }
    val totalSecondaryWeight = weights.sum()

    // canReach[i][r] is true iff items i..last can contribute total weight r to the right side.
    val canReach = Array(secondary.size + 1) { BooleanArray(totalSecondaryWeight + 1) }
    canReach[secondary.size][0] = true
    for (i in secondary.lastIndex downTo 0) {
        val w = weights[i]
        val next = canReach[i + 1]
        val curr = canReach[i]
        for (r in 0..totalSecondaryWeight) {
            curr[r] = next[r] || (r >= w && next[r - w])
        }
    }

    var targetRightWeight = 0
    var bestImbalance = Int.MAX_VALUE
    var bestMoreOnLeft = true
    for (r in 0..totalSecondaryWeight) {
        if (!canReach[0][r]) continue
        val leftTotal = leftBase + (totalSecondaryWeight - r)
        val rightTotal = (if (r > 0) rightBaseWithBubble else rightBaseWithoutBubble) + r
        val imbalance = kotlin.math.abs(rightTotal - leftTotal)
        val moreOnLeft = leftTotal > rightTotal
        if (imbalance < bestImbalance || (imbalance == bestImbalance && !moreOnLeft && bestMoreOnLeft)) {
            bestImbalance = imbalance
            bestMoreOnLeft = moreOnLeft
            targetRightWeight = r
        }
    }

    val left = mutableListOf<T>()
    val right = mutableListOf<T>()
    var remainingRight = targetRightWeight
    var runningLeft = leftBase
    var runningRight = if (targetRightWeight > 0) rightBaseWithBubble else rightBaseWithoutBubble

    for (i in secondary.indices) {
        val w = weights[i]
        val canPutRight = remainingRight >= w && canReach[i + 1][remainingRight - w]
        val canPutLeft = canReach[i + 1][remainingRight]
        val placeOnRight = when {
            canPutRight && canPutLeft -> runningRight <= runningLeft
            canPutRight -> true
            else -> false
        }
        if (placeOnRight) {
            right.add(secondary[i])
            remainingRight -= w
            runningRight += w
        } else {
            left.add(secondary[i])
            runningLeft += w
        }
    }

    return SecondarySideSplit(left = left.asReversed(), right = right)
}

/** Keep visible bubbles where they are unless a side runs out of room for a full dot. */
internal fun <T> keepSecondarySlotsOnTheirSide(
    secondary: List<T>,
    previous: SecondarySideSplit<T>,
    preferred: SecondarySideSplit<T>,
    leftRoom: Float,
    rightRoom: Float,
    dotStride: Float,
    leftWingCount: Int,
    rightWingCount: Int,
    extent: (T) -> Float,
): SecondarySideSplit<T> {
    val previousLeft = previous.left.toSet()
    val previousRight = previous.right.toSet()
    val preferredRight = preferred.right.toSet()
    val left = secondary.filterTo(mutableListOf()) { it in previousLeft }
    val right = secondary.filterTo(mutableListOf()) { it in previousRight }
    val leftCapacity = (leftRoom / dotStride).toInt().coerceAtLeast(0)
    val rightCapacity = (rightRoom / dotStride).toInt().coerceAtLeast(0)

    fun moveOverflow(from: MutableList<T>, to: MutableList<T>, capacity: Int, destinationCapacity: Int) {
        while (from.size > capacity && to.size < destinationCapacity) {
            to.add(from.removeAt(from.lastIndex))
        }
    }
    moveOverflow(left, right, leftCapacity, rightCapacity)
    moveOverflow(right, left, rightCapacity, leftCapacity)

    val assigned = (left + right).toSet()
    var leftSpace = leftRoom - leftWingCount * dotStride - left.sumOf { extent(it).toDouble() }.toFloat()
    var rightSpace = rightRoom - rightWingCount * dotStride - right.sumOf { extent(it).toDouble() }.toFloat()
    for (slot in secondary) {
        if (slot in assigned) continue
        val leftFits = left.size < leftCapacity
        val rightFits = right.size < rightCapacity
        val placeOnRight = when {
            leftFits != rightFits -> rightFits
            // Configuration reports whole dp before the window has a measured
            // pixel width. Rounding must not swap a centered camera's first dot
            // to the other side when an equal-size activity replaces it.
            kotlin.math.abs(leftSpace - rightSpace) < 1f -> slot in preferredRight
            else -> rightSpace > leftSpace
        }
        if (placeOnRight) {
            right.add(slot)
            rightSpace -= extent(slot)
        } else {
            left.add(slot)
            leftSpace -= extent(slot)
        }
    }
    val leftItems = left.toSet()
    val rightItems = right.toSet()
    return SecondarySideSplit(
        secondary.filter { it in leftItems }.asReversed(),
        secondary.filter { it in rightItems },
    )
}

/** Reserve room for dots while keeping the primary centered on the camera.
 * Secondary dots alternate across right and left sides, so each side holds at most ceil(dotCount / 2) dots.
 */
fun stackedPillWidth(requested: Float, thickness: Float, dotCount: Int, availableWidth: Float): Float {
    val maxSideDots = (dotCount + 1) / 2
    val dotExtent = (thickness + 8f) * maxSideDots
    return requested.coerceAtMost((availableWidth - 2f * dotExtent).coerceAtLeast(thickness))
}

fun stackedPillWidthWithExtents(
    requested: Float,
    thickness: Float,
    leftExtent: Float,
    rightExtent: Float,
    availableWidth: Float,
): Float {
    val maxExtent = maxOf(leftExtent, rightExtent)
    return requested.coerceAtMost((availableWidth - 2f * maxExtent).coerceAtLeast(thickness))
}

/** Identity stays stable when an individual notification's content changes. */
data class IslandSlot(
    val type: IslandType,
    val activityKey: String? = null,
    val customIslandId: String? = null,
) {
    val activity get() = resolveIslandSlotActivity(
        slot = this,
        primaryActivity = ca.saboor.larpdot.notification.NotificationActivityState.current.value,
        shortTerms = ca.saboor.larpdot.notification.NotificationActivityState.shortTermActivities.value,
        eligibleActivities = ca.saboor.larpdot.notification.NotificationActivityState.eligibleActivities.value,
    )
}

internal fun resolveIslandSlotActivity(
    slot: IslandSlot?,
    primaryActivity: ca.saboor.larpdot.notification.NotificationActivityInfo?,
    shortTerms: List<ca.saboor.larpdot.notification.NotificationActivityInfo>,
    eligibleActivities: List<ca.saboor.larpdot.notification.NotificationActivityInfo> = emptyList(),
): ca.saboor.larpdot.notification.NotificationActivityInfo? {
    val key = slot?.activityKey ?: return null
    return shortTerms.firstOrNull { it.key == key }
        ?: primaryActivity?.takeIf { it.key == key }
        ?: eligibleActivities.firstOrNull { it.key == key }
}

internal fun builtInIslandSlots(
    music: Boolean, flashlight: Boolean,
    activity: ca.saboor.larpdot.notification.NotificationActivityInfo?,
    shortTerms: List<ca.saboor.larpdot.notification.NotificationActivityInfo>,
    priorityOrder: List<IslandPriorityItem> = DEFAULT_ISLAND_PRIORITY_ORDER,
    custom: CustomIsland? = null,
    matchingNotification: Boolean = false,
    eligibleActivities: List<ca.saboor.larpdot.notification.NotificationActivityInfo> = listOfNotNull(activity) + shortTerms,
    customIslands: List<CustomIsland> = listOfNotNull(custom),
    matchingNotificationIds: Set<String> = if (matchingNotification && custom != null) setOf(custom.id) else emptySet(),
    activeNotifications: Map<String, CustomNotification> = emptyMap(),
    deviceLocked: Boolean = false,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
    includeAllActivities: Boolean = false,
): IslandStack<IslandSlot> {
    val normalized = islandPriorityOrderWithCustom(priorityOrder, customIslands)
    val base = builtInIslandStack(
        music = music,
        flashlight = flashlight,
        activity = activity != null,
        // Full cards never need the compact fallback that puts icon-only updates below music.
        activityHasRightWing = includeAllActivities || hasCompactStatusContent(activity),
        activityKind = activity?.kind,
        activityIsPinnedShortTerm = activity?.isPinnedShortTerm == true,
        priorityOrder = normalized,
    )
    val autoDismissSecondaryPriority = islandPriorityScore(IslandPriorityItem.SHORT_TERM_ALERTS, normalized) - 5
    val pinnedSecondaryPriority = islandPriorityScore(IslandPriorityItem.PINNED_SHORT_TERM, normalized) - 5
    val primaryLiveScore = base.ordered.firstOrNull { it.content == IslandType.NOTIFICATION_ACTIVITY }
        ?.priority?.takeIf { activity?.kind == NotificationActivityKind.LIVE_UPDATE }
    val liveScore = islandPriorityScore(IslandPriorityItem.LIVE_ACTIVITIES, normalized)
    val musicScore = islandPriorityScore(IslandPriorityItem.MEDIA, normalized)
    fun providerScore(key: String?): Int? {
        if (key == null || !key.startsWith("glance:provider:")) return null
        val provider = IslandPriorityItem.Provider(key.removePrefix("glance:provider:").substringBefore('#'))
        return if (provider in normalized) islandPriorityScore(provider, normalized) else 50
    }
    fun glanceScore(key: String?, fallback: Int): Int =
        if (IslandGlances.isPinned(key)) 1 else providerScore(key) ?: fallback
    val ongoingUpdates = eligibleActivities.filter { item ->
        (if (item.kind == NotificationActivityKind.GLANCE) !deviceLocked || item.key == "glance:lock"
         else includeAllActivities || item.kind == NotificationActivityKind.LIVE_UPDATE) &&
            item.key != activity?.key && shortTerms.none { it.key == item.key }
    }.distinctBy { it.key }.map { item ->
        val score = if (includeAllActivities || hasCompactStatusContent(item)) liveScore else minOf(liveScore, musicScore - 10)
        IslandCandidate(
            id = "live-update|${item.key}",
            priority = when {
                item.kind == NotificationActivityKind.GLANCE -> glanceScore(item.key, minOf(score, liveScore, musicScore) - 11)
                item.kind == NotificationActivityKind.NAVIGATION -> islandPriorityScore(IslandPriorityItem.NAVIGATION, normalized)
                primaryLiveScore != null -> minOf(score, primaryLiveScore - 1)
                else -> score
            },
            content = IslandSlot(IslandType.NOTIFICATION_ACTIVITY, item.key),
        )
    }
    val candidates = base.ordered.map {
        IslandCandidate(it.id, if (it.content == IslandType.NOTIFICATION_ACTIVITY) glanceScore(activity?.key, it.priority) else it.priority, IslandSlot(it.content,
            if (it.content == IslandType.NOTIFICATION_ACTIVITY) activity?.key else null))
    } + shortTerms.filter { it.key != activity?.key }.map { item ->
        val score = if (item.isPinnedShortTerm) pinnedSecondaryPriority else autoDismissSecondaryPriority
        IslandCandidate(item.key, score, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, item.key))
    }
    val allBuiltIns = candidates + ongoingUpdates
    val customCandidates = customIslands.mapNotNull { island ->
        val showCustom = when (island.visibility) {
            CustomIslandVisibility.SWIPE_DOWN -> false
            CustomIslandVisibility.IDLE -> allBuiltIns.isEmpty()
            CustomIslandVisibility.ALWAYS -> true
            CustomIslandVisibility.CONDITIONAL -> when (island.condition) {
                CustomIslandCondition.MUSIC -> music
                CustomIslandCondition.FLASHLIGHT -> flashlight
                CustomIslandCondition.LIVE_ACTIVITY -> {
                    val matchingActivities = if (island.activityKind == null) {
                        buildList {
                            activity?.let(::add)
                            addAll(shortTerms)
                            if (isEmpty()) addAll(eligibleActivities)
                        }
                    } else {
                        eligibleActivities.filter { it.kind == island.activityKind }
                    }
                    if (island.notificationRule.requireCustomContent) {
                        matchingActivities.any { act ->
                            findAppCustomNotificationContent(act, activeNotifications, deviceLocked, lockScreenPolicy) != null
                        }
                    } else if (island.activityKind == null) {
                        activity != null || shortTerms.isNotEmpty()
                    } else {
                        matchingActivities.isNotEmpty()
                    }
                }
                CustomIslandCondition.NOTIFICATION -> island.id in matchingNotificationIds
            }
        }
        if (!showCustom) null else {
            val priority = islandPriorityScore(IslandPriorityItem.Custom(island.id), normalized)
            IslandCandidate("custom|${island.id}", priority, IslandSlot(IslandType.CUSTOM, customIslandId = island.id))
        }
    }
    return resolveIslandStack(allBuiltIns + customCandidates)
}
