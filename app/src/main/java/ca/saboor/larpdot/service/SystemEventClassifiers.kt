package ca.saboor.larpdot.service

import android.app.NotificationManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.media.AudioManager
import android.view.Display
import ca.saboor.larpdot.notification.EarbudBatteryLevels

internal fun earbudBatteryLevelsOrNull(
    left: Int?,
    right: Int?,
    case: Int? = null,
    leftCharging: Boolean = false,
    rightCharging: Boolean = false,
    caseCharging: Boolean = false,
): EarbudBatteryLevels? {
    if (left == null && right == null && case == null) return null
    return EarbudBatteryLevels(left, right, case, leftCharging, rightCharging, caseCharging)
}

internal fun mergeEarbudBatteryLevels(
    standard: EarbudBatteryLevels?,
    metadata: EarbudBatteryLevels?,
): EarbudBatteryLevels? {
    val left = standard?.left ?: metadata?.left
    val right = standard?.right ?: metadata?.right
    val case = standard?.case ?: metadata?.case
    val leftCharging = (standard?.leftCharging == true) || (metadata?.leftCharging == true)
    val rightCharging = (standard?.rightCharging == true) || (metadata?.rightCharging == true)
    val caseCharging = (standard?.caseCharging == true) || (metadata?.caseCharging == true)
    return earbudBatteryLevelsOrNull(left, right, case, leftCharging, rightCharging, caseCharging)
}

private val RAW_MAC_REGEX = Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$")
private val LE_PREFIX_REGEX = Regex("^LE[_\\-\\s]+", RegexOption.IGNORE_CASE)

private val ACCESSORY_PROFILE_SHORT_UUIDS = setOf(
    "110b", // A2DP Audio Sink (headphones, earbuds, speakers, car)
    "111e", // HFP Handsfree Unit
    "1108", // HSP Headset
    "1124", // Classic HID (controllers, keyboards, mice)
    "1812", // BLE HID over GATT (HOGP)
    "184e", // LE Audio ASCS
    "1850", // LE Audio PACS
    "184f", // LE Audio BASS
    "1853", // LE Audio CSIS
    "1844", // LE Audio VCS
    "1855", // LE Audio TMAS
    "1854", // Hearing Access Profile (HAP)
    "fdf0", // Android Hearing Aid (ASHA)
)

private val TRACKER_SHORT_UUIDS = setOf(
    "feaa", // Eddystone / Google Find Hub (FMDN)
    "feed", // Tile
    "feec", // Tile
    "fd5a", // Samsung SmartTag
    "fd44", // Apple Find My
    "fe33", // Chipolo
)

private const val GOOGLE_FMDN_FULL_UUID = "15190001-12f4-c226-88ed-2ac5579f2a85"

private fun shortBluetoothUuid(uuid: String): String? {
    val normalized = uuid.trim().lowercase()
    return if (normalized.startsWith("0000") && normalized.endsWith("-0000-1000-8000-00805f9b34fb") && normalized.length == 36) {
        normalized.substring(4, 8)
    } else {
        null
    }
}

/**
 * Matches Android's Bluetooth Quick Settings visibility: only surfaces bonded user-facing
 * accessories (audio devices, wearables, HID peripherals) and suppresses background ACL peers
 * such as Find Hub trackers, other phones, Quick Share / Phone Hub links, and unnamed BLE beacons.
 */
internal fun shouldSurfaceBluetoothDevice(
    bondState: Int,
    majorDeviceClass: Int?,
    uuids: Collection<String>,
    displayName: String?,
    isProfileAudioEvent: Boolean = false,
): Boolean {
    if (majorDeviceClass == BluetoothClass.Device.Major.PHONE) return false
    if (isProfileAudioEvent) return true
    if (bondState != BluetoothDevice.BOND_BONDED) return false

    val cleanName = displayName?.trim().orEmpty()
    if (cleanName.isEmpty() || cleanName == "Bluetooth Device" || RAW_MAC_REGEX.matches(cleanName)) {
        return false
    }

    val normalizedUuids = uuids.map { it.trim().lowercase() }
    val shortUuids = normalizedUuids.mapNotNull(::shortBluetoothUuid).toSet()
    val hasAccessoryProfile = shortUuids.any { it in ACCESSORY_PROFILE_SHORT_UUIDS }
    val hasTrackerUuid = GOOGLE_FMDN_FULL_UUID in normalizedUuids || shortUuids.any { it in TRACKER_SHORT_UUIDS }

    return when (majorDeviceClass) {
        BluetoothClass.Device.Major.AUDIO_VIDEO,
        BluetoothClass.Device.Major.WEARABLE,
        -> true
        BluetoothClass.Device.Major.PERIPHERAL -> hasAccessoryProfile || !hasTrackerUuid
        BluetoothClass.Device.Major.COMPUTER,
        BluetoothClass.Device.Major.NETWORKING,
        BluetoothClass.Device.Major.IMAGING,
        BluetoothClass.Device.Major.TOY,
        BluetoothClass.Device.Major.HEALTH,
        -> false
        else -> hasAccessoryProfile
    }
}

internal fun resolveFriendlyBluetoothName(alias: String?, rawName: String?): String {
    val cleanAlias = alias?.trim()?.takeIf { it.isNotEmpty() }
    val cleanRaw = rawName?.trim()?.takeIf { it.isNotEmpty() }
    if (cleanAlias != null && cleanAlias != cleanRaw) {
        return cleanAlias
    }
    val candidate = cleanAlias ?: cleanRaw ?: return "Bluetooth Device"
    return candidate.replace(LE_PREFIX_REGEX, "").trim().ifEmpty { candidate }
}

internal data class DndStatus(
    val isActive: Boolean,
    val title: String,
    val subtitle: String,
)

internal fun classifyDndFilter(filter: Int): DndStatus? = when (filter) {
    NotificationManager.INTERRUPTION_FILTER_ALL -> DndStatus(
        isActive = false,
        title = "Do Not Disturb Off",
        subtitle = "Notifications resumed",
    )
    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> DndStatus(
        isActive = true,
        title = "Do Not Disturb",
        subtitle = "Priority interruptions only",
    )
    NotificationManager.INTERRUPTION_FILTER_ALARMS -> DndStatus(
        isActive = true,
        title = "Do Not Disturb",
        subtitle = "Alarms only",
    )
    NotificationManager.INTERRUPTION_FILTER_NONE -> DndStatus(
        isActive = true,
        title = "Total Silence",
        subtitle = "All sounds and alerts muted",
    )
    else -> null
}

internal fun shouldSuppressAudioOutputForBluetooth(
    bluetoothAlertsEnabled: Boolean,
    previousKind: AudioOutputKind,
    currentKind: AudioOutputKind,
    recentBluetoothEvents: Collection<Pair<Boolean, Long>>,
    nowElapsedMs: Long,
    dedupeWindowMs: Long = 1_800L,
): Boolean {
    if (!bluetoothAlertsEnabled) return false
    val isBtConnect = currentKind == AudioOutputKind.BLUETOOTH_AUDIO || currentKind == AudioOutputKind.CAR_AUDIO
    val isBtDisconnect = (previousKind == AudioOutputKind.BLUETOOTH_AUDIO || previousKind == AudioOutputKind.CAR_AUDIO) &&
        currentKind == AudioOutputKind.PHONE_SPEAKER
    return when {
        isBtConnect -> recentBluetoothEvents.any { (conn, ts) -> conn && nowElapsedMs - ts in 0..dedupeWindowMs }
        isBtDisconnect -> recentBluetoothEvents.any { (conn, ts) -> !conn && nowElapsedMs - ts in 0..dedupeWindowMs }
        else -> false
    }
}

internal fun shouldSuppressSoundModeForDnd(
    dndAlertsEnabled: Boolean,
    nowElapsedMs: Long,
    lastDndTransitionElapsedMs: Long,
    suppressWindowMs: Long = SystemEventManager.DND_SOUND_MODE_SUPPRESS_WINDOW_MS,
): Boolean {
    if (!dndAlertsEnabled) return false
    if (lastDndTransitionElapsedMs < 0L) return false
    val elapsed = nowElapsedMs - lastDndTransitionElapsedMs
    return elapsed in 0..suppressWindowMs
}

internal fun isDndOffTitle(title: String): Boolean {
    val trimmed = title.trim()
    return trimmed.equals("Off", ignoreCase = true) || trimmed.endsWith(" Off", ignoreCase = true)
}

internal fun resolveDndStatus(
    filter: Int,
    activeMode: ActiveDndMode?,
    previousModeName: String? = null,
): DndStatus? {
    val base = classifyDndFilter(filter) ?: return null
    if (!base.isActive) {
        val prev = previousModeName?.trim()?.takeIf { it.isNotEmpty() }
        return if (prev != null) {
            DndStatus(
                isActive = false,
                title = "$prev Off",
                subtitle = base.subtitle,
            )
        } else {
            base
        }
    }
    if (activeMode == null) return base
    val filterSummary = when (filter) {
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> "Alarms only"
        NotificationManager.INTERRUPTION_FILTER_NONE -> "Total silence"
        else -> "Priority only"
    }
    val modeName = activeMode.name.trim()
    val triggerSummary = activeMode.triggerSummary?.trim()?.takeIf { it.isNotEmpty() }
    if (modeName.isEmpty()) {
        val subtitle = if (triggerSummary != null) "$triggerSummary • $filterSummary" else base.subtitle
        return DndStatus(
            isActive = true,
            title = base.title,
            subtitle = subtitle,
        )
    }
    val subtitle = when {
        activeMode.extraActiveModeCount > 0 && triggerSummary != null ->
            "$triggerSummary • +${activeMode.extraActiveModeCount} more"
        activeMode.extraActiveModeCount > 0 ->
            "$filterSummary • +${activeMode.extraActiveModeCount} more"
        triggerSummary != null ->
            "$triggerSummary • $filterSummary"
        else ->
            "Do Not Disturb • $filterSummary"
    }
    return DndStatus(
        isActive = true,
        title = modeName,
        subtitle = subtitle,
    )
}

internal fun classifySoundMode(ringerMode: Int): Pair<String, String> = when (ringerMode) {
    AudioManager.RINGER_MODE_SILENT -> "Silent Mode" to "Calls and alerts muted"
    AudioManager.RINGER_MODE_VIBRATE -> "Vibrate Mode" to "Calls and alerts will vibrate"
    else -> "Ring Mode" to "Calls and alerts will ring"
}

internal fun isSystemStatusInactiveTitle(title: String): Boolean {
    val trimmed = title.trim()
    return trimmed.endsWith(" Off", ignoreCase = true) ||
        trimmed.endsWith(" Disconnected", ignoreCase = true) ||
        trimmed.endsWith(" Removed", ignoreCase = true)
}

internal fun classifyHotspotState(wifiApState: Int): Boolean? = when (wifiApState) {
    13 -> true   // WifiManager.WIFI_AP_STATE_ENABLED
    11 -> false  // WifiManager.WIFI_AP_STATE_DISABLED
    else -> null
}

internal fun classifyUsbTransferMode(
    connected: Boolean,
    mtp: Boolean,
    ptp: Boolean,
    rndis: Boolean,
    midi: Boolean,
    accessory: Boolean,
): Pair<String, String>? {
    if (!connected) return null
    return when {
        rndis -> "USB Tethering" to "Sharing mobile data"
        mtp -> "USB File Transfer" to "MTP connected"
        ptp -> "USB Photo Transfer" to "PTP connected"
        midi -> "USB MIDI" to "MIDI device active"
        accessory -> "USB Accessory" to "Connected"
        else -> null
    }
}

internal fun classifyThermalWarning(thermalStatus: Int): Pair<String, String>? = when {
    thermalStatus >= 5 -> "Thermal Emergency" to "Let device cool down"
    thermalStatus == 4 -> "Device Overheating" to "Cooling down to protect hardware"
    thermalStatus == 3 -> "Device Warm" to "Performance may be reduced"
    else -> null
}

internal fun isExternalOrMirrorDisplay(
    displayId: Int,
    flags: Int,
    state: Int,
): Boolean {
    if (displayId == Display.DEFAULT_DISPLAY) return false
    if (state == Display.STATE_OFF) return false
    val isPresentation = (flags and Display.FLAG_PRESENTATION) != 0
    val isPrivate = (flags and Display.FLAG_PRIVATE) != 0
    return isPresentation || !isPrivate
}
