package ca.saboor.larpdot.service

import ca.saboor.larpdot.ui.overlay.CompactWingPlacement

/**
 * Right-side system status bar icons that SystemUI can hide via Settings.Secure `icon_blacklist`.
 * Slot lists include AOSP and common OEM aliases (aligned with sameerasw/essentials).
 * Entries earlier in the user's priority order are hidden first when right-side islands need room.
 */
enum class StatusBarHideableIcon(
    val id: String,
    val label: String,
    val subtitle: String,
    val slots: List<String>,
    val defaultEnabled: Boolean = true,
) {
    VOLUME(
        id = "volume",
        label = "Vibrate & mute",
        subtitle = "Ringer vibrate or silent indicator",
        slots = listOf("volume", "mute", "quiet"),
    ),
    ALARM(
        id = "alarm",
        label = "Alarm",
        subtitle = "Upcoming alarm clock indicator",
        slots = listOf("alarm", "alarm_clock"),
    ),
    NFC(
        id = "nfc",
        label = "NFC",
        subtitle = "NFC active indicator",
        slots = listOf("nfc", "nfc_on", "nfclock", "felica_lock"),
    ),
    ROTATE(
        id = "rotate",
        label = "Rotation lock",
        subtitle = "Auto-rotate off indicator",
        slots = listOf("rotate"),
    ),
    DATA_SAVER(
        id = "data_saver",
        label = "Data Saver",
        subtitle = "Background data restriction icon",
        slots = listOf("data_saver"),
    ),
    POWER_SAVER(
        id = "power_saver",
        label = "Battery Saver",
        subtitle = "Low-power mode indicator",
        slots = listOf("power_saver", "powersavingmode"),
    ),
    DND(
        id = "dnd",
        label = "Do Not Disturb",
        subtitle = "DND or priority mode icon",
        slots = listOf("do_not_disturb", "dnd", "zen"),
    ),
    VPN(
        id = "vpn",
        label = "VPN",
        subtitle = "Active VPN key indicator",
        slots = listOf("vpn"),
    ),
    LOCATION(
        id = "location",
        label = "Location",
        subtitle = "Active GPS or location icon",
        slots = listOf("location", "gps", "lbs"),
    ),
    CAST(
        id = "cast",
        label = "Cast",
        subtitle = "Screen casting indicator",
        slots = listOf("cast"),
    ),
    HOTSPOT(
        id = "hotspot",
        label = "Hotspot",
        subtitle = "Wi-Fi hotspot or tethering icon",
        slots = listOf("hotspot", "wifi_ap"),
    ),
    MANAGED_PROFILE(
        id = "managed_profile",
        label = "Work profile",
        subtitle = "Work profile briefcase icon",
        slots = listOf("managed_profile"),
    ),
    HEADSET(
        id = "headset",
        label = "Headset",
        subtitle = "Wired headphones indicator",
        slots = listOf("headset", "earphone", "headset_system"),
    ),
    SPEAKERPHONE(
        id = "speakerphone",
        label = "Speakerphone",
        subtitle = "Active speakerphone icon",
        slots = listOf("speakerphone"),
    ),
    VOLTE(
        id = "volte",
        label = "VoLTE & Wi-Fi Calling",
        subtitle = "HD voice, VoLTE, VoNR, or VoWiFi badge",
        slots = listOf("volte", "ims_volte", "volte_call", "unicom_call", "vonr", "ims_vonr", "wifi_calling", "vowifi"),
    ),
    BLUETOOTH(
        id = "bluetooth",
        label = "Bluetooth",
        subtitle = "Bluetooth status and headset battery icon",
        slots = listOf("bluetooth", "bluetooth_handsfree_battery", "ble_unlock_mode"),
    ),
    AIRPLANE_MODE(
        id = "airplane_mode",
        label = "Airplane mode",
        subtitle = "Airplane mode indicator",
        slots = listOf("airplane", "airplane_mode"),
        defaultEnabled = false,
    ),
    ETHERNET(
        id = "ethernet",
        label = "Ethernet",
        subtitle = "Wired network indicator",
        slots = listOf("ethernet"),
        defaultEnabled = false,
    ),
    WIFI(
        id = "wifi",
        label = "Wi-Fi",
        subtitle = "Wi-Fi signal bars",
        slots = listOf("wifi", "wifi_oxygen", "wifi_p2p"),
        defaultEnabled = false,
    ),
    MOBILE_DATA(
        id = "mobile_data",
        label = "Mobile signal",
        subtitle = "Cellular bars and network type",
        slots = listOf(
            "mobile",
            "data_connection",
            "phone_signal",
            "phone_signal_second_stub",
            "phone_evdo_signal",
            "cdma_eri",
            "wimax",
            "nosim",
        ),
        defaultEnabled = false,
    ),
    BATTERY(
        id = "battery",
        label = "Battery",
        subtitle = "Battery level icon",
        slots = listOf("battery"),
        defaultEnabled = false,
    );

    companion object {
        private val byId = entries.associateBy { it.id }

        fun fromId(raw: String?): StatusBarHideableIcon? = raw?.trim()?.let(byId::get)
    }
}

val DEFAULT_STATUS_BAR_ICON_ORDER: List<StatusBarHideableIcon> = StatusBarHideableIcon.entries.toList()

val DEFAULT_STATUS_BAR_ICON_ENABLED_IDS: Set<String> = StatusBarHideableIcon.entries
    .filter { it.defaultEnabled }
    .mapTo(linkedSetOf()) { it.id }

internal fun normalizeStatusBarIconOrder(stored: List<StatusBarHideableIcon>): List<StatusBarHideableIcon> {
    val result = ArrayList<StatusBarHideableIcon>(StatusBarHideableIcon.entries.size)
    val seen = HashSet<StatusBarHideableIcon>(StatusBarHideableIcon.entries.size)
    for (item in stored) {
        if (seen.add(item)) result.add(item)
    }
    for (item in DEFAULT_STATUS_BAR_ICON_ORDER) {
        if (seen.add(item)) result.add(item)
    }
    return result
}

internal fun normalizeStatusBarIconEnabledIds(stored: Set<String>): Set<String> =
    stored.mapNotNullTo(linkedSetOf()) { StatusBarHideableIcon.fromId(it)?.id }

internal data class IconBlacklistMerge(
    val mergedCsv: String?,
    val ownedSlots: Set<String>,
)

internal fun parseIconBlacklistSlots(raw: String?): LinkedHashSet<String> {
    val result = linkedSetOf<String>()
    if (raw.isNullOrBlank()) return result
    for (token in raw.split(',')) {
        val cleaned = token.trim()
        if (cleaned.isNotEmpty() && cleaned != "null") result.add(cleaned)
    }
    return result
}

/**
 * Merges LarpDot's dynamically hidden slots into Android's `icon_blacklist` without
 * disturbing any slots the user hid manually outside LarpDot.
 */
internal fun mergeIconBlacklist(
    currentRaw: String?,
    previousOwned: Set<String>,
    requestedOwned: Set<String>,
): IconBlacklistMerge {
    val current = parseIconBlacklistSlots(currentRaw)
    val userOwned = linkedSetOf<String>().apply {
        for (slot in current) {
            if (slot !in previousOwned) add(slot)
        }
    }
    val nextOwned = linkedSetOf<String>().apply {
        for (slot in requestedOwned) {
            if (slot.isNotBlank() && slot !in userOwned) add(slot)
        }
    }
    val merged = linkedSetOf<String>().apply {
        addAll(userOwned)
        addAll(nextOwned)
    }
    return IconBlacklistMerge(
        mergedCsv = merged.takeIf { it.isNotEmpty() }?.joinToString(","),
        ownedSlots = nextOwned,
    )
}

/**
 * Unshrunk right-side width (in dp) that the active compact island and right secondary bubbles
 * want beside the camera cutout, before status bar icon dodging shrinks or relocates them.
 */
internal fun desiredRightStatusBarExtentDp(
    configuredPlacement: CompactWingPlacement,
    hasPrimarySlot: Boolean,
    unshrunkRightWingDp: Float,
    unshrunkOneSidedPrimaryDp: Float,
    rightBubbleReserveDp: Float,
    allBubbleReserveDp: Float,
    physicalTrailingDp: Float,
): Float {
    if (!hasPrimarySlot && rightBubbleReserveDp <= 0f && allBubbleReserveDp <= 0f) return 0f
    val raw = when (configuredPlacement) {
        CompactWingPlacement.LEADING -> 0f
        CompactWingPlacement.TRAILING ->
            (if (hasPrimarySlot) unshrunkOneSidedPrimaryDp.coerceAtLeast(0f) else 0f) +
                allBubbleReserveDp.coerceAtLeast(0f)
        CompactWingPlacement.SPLIT ->
            (if (hasPrimarySlot) unshrunkRightWingDp.coerceAtLeast(0f) else 0f) +
                rightBubbleReserveDp.coerceAtLeast(0f)
    }
    return raw.coerceIn(0f, physicalTrailingDp.coerceAtLeast(0f))
}

internal data class HiddenIconRecord(
    val icon: StatusBarHideableIcon,
    val freedDp: Float,
)

internal data class IconHidePlanResult(
    val desiredHiddenIcons: List<StatusBarHideableIcon>,
    val awaitingProbeVerification: Boolean,
    val changed: Boolean,
)

/**
 * Pure state machine that dynamically hides right-side status bar icons one at a time in
 * user-configured priority order when [desiredRightDp] exceeds [availableRightDp], verifies
 * each hidden icon actually freed room, and restores hidden icons in reverse order (with
 * hysteresis) once space opens up.
 */
internal class RightStatusBarIconPlanner {
    companion object {
        internal const val CROWD_TOLERANCE_DP = 1f
        internal const val MIN_EFFECTIVE_GAIN_DP = 2f
        internal const val RESTORE_HYSTERESIS_DP = 4f
        internal const val ROOM_DROP_RESET_DP = 4f
    }

    private data class PendingProbe(
        val icon: StatusBarHideableIcon,
        val roomBeforeDp: Float,
    )

    private val hidden = mutableListOf<HiddenIconRecord>()
    private var pendingProbe: PendingProbe? = null
    private val ineffectiveIds = mutableSetOf<String>()
    private var lastObservedRoomDp: Float? = null
    private var lastOrder: List<StatusBarHideableIcon>? = null
    private var lastAppliedIcons: List<StatusBarHideableIcon> = emptyList()

    val hiddenIcons: List<StatusBarHideableIcon>
        get() = hidden.map { it.icon }

    fun reset(): IconHidePlanResult {
        hidden.clear()
        pendingProbe = null
        ineffectiveIds.clear()
        lastObservedRoomDp = null
        return emitResult(awaitingProbe = false)
    }

    /**
     * Advance one step using the latest measured [availableRightDp] and demand [desiredRightDp].
     * When [probeResultReady] is true and a probe was pending, [availableRightDp] is treated as
     * the post-change measurement for that probe.
     */
    fun step(
        enabled: Boolean,
        canControl: Boolean,
        desiredRightDp: Float,
        availableRightDp: Float,
        priorityOrder: List<StatusBarHideableIcon>,
        allowedIds: Set<String>,
        potentiallyVisibleIds: Set<String>,
        probeResultReady: Boolean = false,
    ): IconHidePlanResult {
        if (!enabled || !canControl || desiredRightDp <= 0f) {
            return reset()
        }

        val normalizedOrder = normalizeStatusBarIconOrder(priorityOrder)
        if (lastOrder != null && lastOrder != normalizedOrder) {
            // Reordering priority can make an earlier icon eligible again; clear skips and
            // reconcile any hidden icon that now sits behind a newly prioritized visible candidate.
            ineffectiveIds.clear()
            reconcilePriorityChange(normalizedOrder, allowedIds, potentiallyVisibleIds)
        }
        lastOrder = normalizedOrder

        // Immediately restore any icon the user unchecked/protected.
        hidden.removeAll { it.icon.id !in allowedIds }
        if (pendingProbe != null && pendingProbe!!.icon.id !in allowedIds) {
            pendingProbe = null
        }

        // Resolve an in-flight probe once the fresh bounds measurement arrives.
        val probe = pendingProbe
        if (probe != null) {
            if (!probeResultReady) {
                return emitResult(awaitingProbe = true)
            }
            val gain = availableRightDp - probe.roomBeforeDp
            pendingProbe = null
            if (gain >= MIN_EFFECTIVE_GAIN_DP) {
                hidden.add(HiddenIconRecord(probe.icon, freedDp = gain))
            } else {
                ineffectiveIds.add(probe.icon.id)
            }
            lastObservedRoomDp = availableRightDp
        } else {
            // If status bar icons appeared (room dropped noticeably), previously ineffective
            // icons might now be visible on the bar, so allow probing them again.
            val prev = lastObservedRoomDp
            if (prev != null && availableRightDp < prev - ROOM_DROP_RESET_DP) {
                ineffectiveIds.clear()
            }
            lastObservedRoomDp = availableRightDp
        }

        // Case 1: Still crowded — hide the next highest-priority eligible icon.
        if (desiredRightDp > availableRightDp + CROWD_TOLERANCE_DP) {
            val hiddenIds = hidden.mapTo(mutableSetOf()) { it.icon.id }
            val next = normalizedOrder.firstOrNull { icon ->
                icon.id in allowedIds &&
                    icon.id in potentiallyVisibleIds &&
                    icon.id !in hiddenIds &&
                    icon.id !in ineffectiveIds
            }
            if (next != null) {
                pendingProbe = PendingProbe(icon = next, roomBeforeDp = availableRightDp)
                return emitResult(awaitingProbe = true)
            }
            return emitResult(awaitingProbe = false)
        }

        // Case 2: Spare room available — restore hidden icons in reverse order (LIFO),
        // keeping a hysteresis margin so we never oscillate.
        var spareDp = availableRightDp - desiredRightDp
        while (hidden.isNotEmpty()) {
            val last = hidden.last()
            val neededToRestore = last.freedDp + RESTORE_HYSTERESIS_DP
            if (spareDp >= neededToRestore) {
                hidden.removeAt(hidden.lastIndex)
                spareDp -= last.freedDp
            } else {
                break
            }
        }
        return emitResult(awaitingProbe = false)
    }

    private fun reconcilePriorityChange(
        order: List<StatusBarHideableIcon>,
        allowedIds: Set<String>,
        potentiallyVisibleIds: Set<String>,
    ) {
        if (hidden.isEmpty()) return
        val rank = order.withIndex().associate { (index, icon) -> icon.id to index }
        // Keep hidden list sorted in priority order so LIFO restores always unhide the
        // lowest-hide-priority (most important to keep) icon first.
        hidden.sortBy { rank[it.icon.id] ?: Int.MAX_VALUE }
        val hiddenIds = hidden.mapTo(mutableSetOf()) { it.icon.id }
        val firstUnhiddenRank = order.indexOfFirst {
            it.id in allowedIds && it.id in potentiallyVisibleIds && it.id !in hiddenIds
        }
        if (firstUnhiddenRank >= 0) {
            // Release any hidden icon that the user now ranked AFTER an unhidden candidate,
            // so the newly prioritized icon hides instead on the next step.
            hidden.removeAll { (rank[it.icon.id] ?: Int.MAX_VALUE) > firstUnhiddenRank }
        }
    }

    private fun emitResult(awaitingProbe: Boolean): IconHidePlanResult {
        val current = buildList {
            for (record in hidden) add(record.icon)
            pendingProbe?.let { add(it.icon) }
        }
        val changed = current != lastAppliedIcons
        lastAppliedIcons = current
        return IconHidePlanResult(
            desiredHiddenIcons = current,
            awaitingProbeVerification = awaitingProbe,
            changed = changed,
        )
    }
}
