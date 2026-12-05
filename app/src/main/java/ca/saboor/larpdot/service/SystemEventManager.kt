package ca.saboor.larpdot.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import ca.saboor.larpdot.notification.EarbudBatteryLevels
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Listens for system events (smart battery charging, charge limit, low battery, sound mode,
 * Do Not Disturb, Bluetooth devices, and audio output changes) and surfaces them in the Dynamic Island.
 */
object SystemEventManager {
    // Android publishes these events even though their constants are not in the public SDK.
    private const val BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    private const val ACTION_WIFI_AP_STATE_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED"
    private const val EXTRA_WIFI_AP_STATE = "wifi_state"
    private const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
    internal const val SYSTEM_STATUS_VPN_KEY = "system_status_vpn"
    internal const val SYSTEM_STATUS_AIRPLANE_KEY = "system_status_airplane"
    internal const val SYSTEM_STATUS_HOTSPOT_KEY = "system_status_hotspot"
    internal const val SYSTEM_STATUS_DISPLAY_KEY = "system_status_display"
    internal const val SYSTEM_STATUS_USB_KEY = "system_status_usb"
    internal const val SYSTEM_STATUS_THERMAL_KEY = "system_status_thermal"
    private val SYSTEM_STATUS_ALL_KEYS = listOf(
        SYSTEM_STATUS_VPN_KEY,
        SYSTEM_STATUS_AIRPLANE_KEY,
        SYSTEM_STATUS_HOTSPOT_KEY,
        SYSTEM_STATUS_DISPLAY_KEY,
        SYSTEM_STATUS_USB_KEY,
        SYSTEM_STATUS_THERMAL_KEY,
    )
    private const val EAR_BATTERY_REFRESH_MS = 60_000L
    private const val DEDUPE_WINDOW_MS = 1_800L
    internal const val AUDIO_OUTPUT_BT_COALESCE_MS = 300L
    private const val CHARGING_PD_REFRESH_DELAY_MS = 1_250L
    internal const val SOUND_MODE_DND_COALESCE_MS = 260L
    internal const val DND_SOUND_MODE_SUPPRESS_WINDOW_MS = 1_200L
    private val BATTERY_CHANGED_FILTER = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private val EARBUD_CANDIDATE_TYPES = setOf("Earbuds", "Headphones", "Headset", "Audio", "Bluetooth")

    private val btIsConnectedMethod by lazy {
        runCatching { BluetoothDevice::class.java.getMethod("isConnected") }.getOrElse {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) null
            else runCatching { HiddenApiBypass.getDeclaredMethod(BluetoothDevice::class.java, "isConnected") }.getOrNull()
        }
    }
    private val btGetBatteryLevelMethod by lazy {
        runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel") }.getOrNull()
    }
    private val btGetAliasNameMethod by lazy {
        runCatching { BluetoothDevice::class.java.getMethod("getAliasName") }.getOrNull()
    }

    private val bluetoothBatteryLevels = mutableMapOf<String, Int>()
    private val bluetoothCodecs = mutableMapOf<String, String>()
    private val earbudBatteryLevels = mutableMapOf<String, EarbudBatteryLevels>()
    private val connectedEarbudCandidates = mutableMapOf<String, BluetoothDevice>()
    private val earbudBatteryJobs = mutableMapOf<String, Job>()
    private val bluetoothCodecJobs = mutableMapOf<String, Job>()
    private val earbudProbeStartedAt = mutableMapOf<String, Long>()
    private val auxiliaryLeConnections = mutableSetOf<String>()
    private val recentBluetoothEvents = mutableMapOf<String, Pair<Boolean, Long>>()

    private var appContext: Context? = null
    private var isRegistered = false
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val dismissJobs = mutableMapOf<String, Job>()
    private var pendingSoundModeJob: Job? = null
    private var pendingAudioOutputJob: Job? = null
    private var chargingPdRefreshJob: Job? = null
    private var dndModeResolveJob: Job? = null
    private var lastDndTransitionElapsedMs: Long = -1L
    private var lastSoundModePostedElapsedMs: Long = -1L
    private var lastAudioOutputPostedElapsedMs: Long = -1L
    private var lastAudioOutputWasPermanent = false
    private var lastActiveDndModeName: String? = null
    private var lastRingerMode: Int? = null
    private var lastInterruptionFilter: Int? = null
    data class LiveSystemPlaceholderData(
        val batteryPercent: Int? = null,
        val chargingWatts: Int? = null,
        val bluetoothDevice: String? = null,
        val dndMode: String? = null,
    )

    private val _isDoNotDisturbActive = MutableStateFlow(false)
    val isDoNotDisturbActive: StateFlow<Boolean> = _isDoNotDisturbActive.asStateFlow()
    private val _placeholderData = MutableStateFlow(LiveSystemPlaceholderData())
    val placeholderData: StateFlow<LiveSystemPlaceholderData> = _placeholderData.asStateFlow()
    private var isChargingActive = false
    private var chargeLimitNotifiedForSession = false
    private var chargeLimitAlertActive = false
    private var lowBatteryNotifiedForSession = false
    private var lastLowBatteryPercent = -1
    private var lastChargingPercent = -1
    private var lastChargingWarmState = false
    private var lastChargingState: BatteryStatusFormatter.ChargingState? = null
    private var lastChargingSource: BatteryStatusFormatter.ChargingSource? = null
    @Volatile
    private var isVpnActive = false
    @Volatile
    private var vpnStateInitialized = false
    private var isAirplaneModeActive: Boolean? = null
    private var isHotspotActive: Boolean? = null
    private var lastUsbTransferTitle: String? = null
    private var activeExternalDisplayName: String? = null
    private var lastThermalStatus: Int = 0
    private var vpnNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var displayListener: DisplayManager.DisplayListener? = null
    private var thermalListener: Any? = null

    fun hasBluetoothPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            intent ?: return
            val action = intent.action ?: return
            val settings = OverlayPreferences.notificationActivitySettingsFlow.value

            when (action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isChargingActive = true
                    chargeLimitNotifiedForSession = false
                    chargeLimitAlertActive = false
                    if (settings.enabled && settings.batteryCharging) {
                        postChargingAlert(context, settings.permanentCharging)
                    }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isChargingActive = false
                    chargeLimitNotifiedForSession = false
                    chargeLimitAlertActive = false
                    lastChargingPercent = -1
                    lastChargingState = null
                    lastChargingSource = null
                    chargingPdRefreshJob?.cancel()
                    chargingPdRefreshJob = null
                    _placeholderData.update { it.copy(chargingWatts = null) }
                    dismissAlert("system_battery_charging")
                    dismissAlert("system_battery_charge_limit")
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val pct = extractBatteryPercent(intent)
                    if (pct > 0 && _placeholderData.value.batteryPercent != pct) {
                        _placeholderData.update { it.copy(batteryPercent = pct) }
                    }
                    if (settings.enabled) handleBatteryChanged(context, intent, settings)
                }
                Intent.ACTION_BATTERY_LOW -> {
                    if (settings.enabled && settings.batteryLow) {
                        val pct = getBatteryPercentage(context)
                        lowBatteryNotifiedForSession = true
                        lastLowBatteryPercent = pct
                        postLowBatteryAlert(context, pct, settings.permanentLowBattery)
                    }
                }
                Intent.ACTION_BATTERY_OKAY -> {
                    lowBatteryNotifiedForSession = false
                    lastLowBatteryPercent = -1
                    dismissAlert("system_battery_low")
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    if (lowBatteryNotifiedForSession && settings.enabled && settings.batteryLow && settings.permanentLowBattery) {
                        val pct = lastLowBatteryPercent.takeIf { it > 0 } ?: getBatteryPercentage(context)
                        postLowBatteryAlert(context, pct, permanent = true)
                    }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
                    val currentMode = am.ringerMode
                    if (lastRingerMode == null) {
                        lastRingerMode = currentMode
                        return
                    }
                    if (lastRingerMode == currentMode) return
                    lastRingerMode = currentMode

                    if (!settings.enabled || !settings.soundMode) return
                    val now = SystemClock.elapsedRealtime()
                    if (shouldSuppressSoundModeForDnd(settings.dnd, now, lastDndTransitionElapsedMs)) {
                        pendingSoundModeJob?.cancel()
                        pendingSoundModeJob = null
                        return
                    }
                    if (settings.dnd) {
                        // Coalesce briefly so an accompanying DND/Mode transition broadcast can suppress
                        // the redundant Silent/Ring alert triggered by Do Not Disturb.
                        pendingSoundModeJob?.cancel()
                        pendingSoundModeJob = scope.launch {
                            delay(SOUND_MODE_DND_COALESCE_MS)
                            val latest = OverlayPreferences.notificationActivitySettingsFlow.value
                            if (!latest.enabled || !latest.soundMode) return@launch
                            val checkNow = SystemClock.elapsedRealtime()
                            if (shouldSuppressSoundModeForDnd(latest.dnd, checkNow, lastDndTransitionElapsedMs)) {
                                return@launch
                            }
                            val (title, text) = classifySoundMode(currentMode)
                            lastSoundModePostedElapsedMs = checkNow
                            postAlert(
                                key = "system_sound_mode",
                                title = title,
                                text = text,
                                kind = NotificationActivityKind.SOUND_MODE,
                                permanent = latest.permanentSoundMode,
                            )
                        }
                    } else {
                        val (title, text) = classifySoundMode(currentMode)
                        lastSoundModePostedElapsedMs = now
                        postAlert(
                            key = "system_sound_mode",
                            title = title,
                            text = text,
                            kind = NotificationActivityKind.SOUND_MODE,
                            permanent = settings.permanentSoundMode,
                        )
                    }
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    handleInterruptionFilterChanged(context, settings)
                }
                NotificationManager.ACTION_CONSOLIDATED_NOTIFICATION_POLICY_CHANGED -> {
                    refreshActiveDoNotDisturbMode(context)
                }
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (!settings.enabled) return
                    val device = getBluetoothDevice(intent) ?: return
                    val connected = action == BluetoothDevice.ACTION_ACL_CONNECTED
                    val id = bluetoothId(device)
                    val transport = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getIntExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_AUTO)
                    } else BluetoothDevice.TRANSPORT_AUTO
                    if (transport != BluetoothDevice.TRANSPORT_BREDR) {
                        // Ignore an auxiliary link opened by an earbud probe on an already-connected device.
                        val probeAt = earbudProbeStartedAt[id]
                        if (connected && probeAt != null && recentBluetoothEvents[id]?.first == true &&
                            SystemClock.elapsedRealtime() - probeAt < EARBUD_BATTERY_READ_TIMEOUT_MS + DEDUPE_WINDOW_MS
                        ) {
                            auxiliaryLeConnections.add(id)
                            return
                        }
                        if (!connected && auxiliaryLeConnections.remove(id)) return
                    }
                    val battery = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1).takeIf { it in 0..100 }
                    handleBluetoothConnection(device, connected, battery, settings, isProfileAudioEvent = false)
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED -> {
                    if (!settings.enabled) return
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state != BluetoothProfile.STATE_CONNECTED && state != BluetoothProfile.STATE_DISCONNECTED) return
                    val device = getBluetoothDevice(intent) ?: return
                    val connected = state == BluetoothProfile.STATE_CONNECTED
                    handleBluetoothConnection(device, connected, null, settings, isProfileAudioEvent = true)
                }
                BATTERY_LEVEL_CHANGED -> {
                    val device = getBluetoothDevice(intent) ?: return
                    val id = bluetoothId(device)
                    val battery = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1).takeIf { it in 0..100 }
                    if (battery != null) bluetoothBatteryLevels[id] = battery else bluetoothBatteryLevels.remove(id)
                    // Update an existing alert without restarting its lifetime or bringing it back.
                    NotificationActivityState.updateBluetoothBattery("system_bluetooth_$id", battery)
                }
                BluetoothDevice.ACTION_ALIAS_CHANGED -> {
                    val device = getBluetoothDevice(intent) ?: return
                    val id = bluetoothId(device)
                    NotificationActivityState.updateBluetoothTitle("system_bluetooth_$id", getDeviceName(device))
                    AudioOutputTracker.refresh(notify = false)
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val enabled = intent.getBooleanExtra("state", false)
                    handleAirplaneModeChanged(enabled, settings)
                }
                ACTION_WIFI_AP_STATE_CHANGED -> {
                    val state = intent.getIntExtra(EXTRA_WIFI_AP_STATE, -1)
                    val enabled = classifyHotspotState(state) ?: return
                    handleHotspotStateChanged(enabled, settings)
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    handleUsbOtgEvent(intent, attached = true, settings = settings)
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    handleUsbOtgEvent(intent, attached = false, settings = settings)
                }
                ACTION_USB_STATE -> {
                    handleUsbTransferStateChanged(intent, settings)
                }
            }
        }
    }

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        // Hydrate activity settings flow once so high-frequency broadcasts read in memory.
        OverlayPreferences.getNotificationActivitySettings(app)
        AudioOutputTracker.init(app) { previous, current ->
            handleAudioOutputChanged(app, previous, current)
        }
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                addAction(NotificationManager.ACTION_CONSOLIDATED_NOTIFICATION_POLICY_CHANGED)
            }
            addAction(BATTERY_LEVEL_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                addAction(BluetoothDevice.ACTION_ALIAS_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            }
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(ACTION_WIFI_AP_STATE_CHANGED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_USB_STATE)
        }
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        lastRingerMode = am?.ringerMode
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        lastInterruptionFilter = nm?.currentInterruptionFilter
        _isDoNotDisturbActive.value = lastInterruptionFilter?.let { classifyDndFilter(it)?.isActive } == true
        isAirplaneModeActive = Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        val initialBattery = getBatteryPercentage(app).takeIf { it > 0 }
        if (initialBattery != null) {
            _placeholderData.update { it.copy(batteryPercent = initialBattery) }
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        isRegistered = true
        registerSystemStatusCallbacks(app)
        ShizukuEarbudBattery.initialize()
        scope.launch {
            var wasReady = false
            ShizukuEarbudBattery.status.collectLatest { status ->
                val ready = status == ShizukuBatteryStatus.READY
                if (ready != wasReady) {
                    wasReady = ready
                    // Revisit active alerts when permission is granted or Shizuku stops.
                    connectedEarbudCandidates.forEach { (id, device) ->
                        earbudBatteryJobs.remove(id)?.cancel()
                        refreshEarbudBatteries(device, id)
                    }
                    if (ready) syncConnectedBluetoothDevices(app)
                }
            }
        }
        syncDoNotDisturbState(app)
        syncSystemStatusStates(app)
        syncConnectedBluetoothDevices(app)
    }

    private fun registerSystemStatusCallbacks(context: Context) {
        val mainHandler = Handler(Looper.getMainLooper())

        // 1. VPN active/inactive via ConnectivityManager.registerDefaultNetworkCallback
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null && vpnNetworkCallback == null) {
            val initialCaps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            isVpnActive = initialCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            vpnStateInitialized = true
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    val hasVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                    mainHandler.post { handleVpnStateChanged(hasVpn) }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val hasVpn = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    if (vpnStateInitialized && hasVpn == isVpnActive) return
                    mainHandler.post { handleVpnStateChanged(hasVpn) }
                }

                override fun onLost(network: Network) {
                    val activeCaps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
                    val hasVpn = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                    if (vpnStateInitialized && hasVpn == isVpnActive) return
                    mainHandler.post { handleVpnStateChanged(hasVpn) }
                }
            }
            if (runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess) {
                vpnNetworkCallback = callback
            }
        }

        // 2. External display / screen mirroring via DisplayManager
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (dm != null && displayListener == null) {
            activeExternalDisplayName = findActiveExternalDisplayName(dm)
            val listener = object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) = refreshExternalDisplayState(dm)
                override fun onDisplayRemoved(displayId: Int) = refreshExternalDisplayState(dm)
                override fun onDisplayChanged(displayId: Int) {
                    if (displayId == Display.DEFAULT_DISPLAY) return
                    refreshExternalDisplayState(dm)
                }
            }
            if (runCatching { dm.registerDisplayListener(listener, mainHandler) }.isSuccess) {
                displayListener = listener
            }
        }

        // 3. System thermal throttling status (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener == null) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                lastThermalStatus = runCatching { pm.currentThermalStatus }.getOrDefault(0)
                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    mainHandler.post { handleThermalStatusChanged(status) }
                }
                if (runCatching { pm.addThermalStatusListener(context.mainExecutor, listener) }.isSuccess) {
                    thermalListener = listener
                }
            }
        }
    }

    private fun findActiveExternalDisplayName(dm: DisplayManager): String? {
        val displays = runCatching { dm.displays }.getOrNull().orEmpty()
        val match = displays.firstOrNull { display ->
            isExternalOrMirrorDisplay(display.displayId, display.flags, display.state)
        } ?: return null
        return match.name?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Built-in Screen", ignoreCase = true) }
            ?: "External Display"
    }

    private fun postOrDismissSystemStatus(
        key: String,
        active: Boolean,
        notifyInactive: Boolean,
        settings: NotificationActivitySettings,
        activeTitle: String,
        activeText: String,
        inactiveTitle: String,
        inactiveText: String,
    ) {
        if (!settings.enabled || !settings.systemStatus) {
            if (!active) dismissAlert(key)
            return
        }
        if (active) {
            postAlert(
                key = key,
                title = activeTitle,
                text = activeText,
                kind = NotificationActivityKind.SYSTEM_STATUS,
                permanent = settings.permanentSystemStatus,
            )
        } else if (notifyInactive) {
            if (settings.permanentSystemStatus) {
                dismissAlert(key)
            } else {
                postAlert(
                    key = key,
                    title = inactiveTitle,
                    text = inactiveText,
                    kind = NotificationActivityKind.SYSTEM_STATUS,
                    permanent = false,
                )
            }
        }
    }

    private fun handleVpnStateChanged(active: Boolean) {
        if (vpnStateInitialized && active == isVpnActive) return
        val wasActive = isVpnActive
        isVpnActive = active
        vpnStateInitialized = true
        postOrDismissSystemStatus(
            key = SYSTEM_STATUS_VPN_KEY,
            active = active,
            notifyInactive = wasActive,
            settings = OverlayPreferences.notificationActivitySettingsFlow.value,
            activeTitle = "VPN Connected",
            activeText = "Traffic routed through VPN",
            inactiveTitle = "VPN Disconnected",
            inactiveText = "Direct connection active",
        )
    }

    private fun handleAirplaneModeChanged(enabled: Boolean, settings: NotificationActivitySettings) {
        if (isAirplaneModeActive == enabled) return
        isAirplaneModeActive = enabled
        postOrDismissSystemStatus(
            key = SYSTEM_STATUS_AIRPLANE_KEY,
            active = enabled,
            notifyInactive = true,
            settings = settings,
            activeTitle = "Airplane Mode",
            activeText = "Wireless radios paused",
            inactiveTitle = "Airplane Mode Off",
            inactiveText = "Wireless radios restored",
        )
    }

    private fun handleHotspotStateChanged(enabled: Boolean, settings: NotificationActivitySettings) {
        if (isHotspotActive == enabled) return
        isHotspotActive = enabled
        postOrDismissSystemStatus(
            key = SYSTEM_STATUS_HOTSPOT_KEY,
            active = enabled,
            notifyInactive = true,
            settings = settings,
            activeTitle = "Hotspot Active",
            activeText = "Sharing mobile connection",
            inactiveTitle = "Hotspot Off",
            inactiveText = "Tethering stopped",
        )
    }

    private fun refreshExternalDisplayState(dm: DisplayManager) {
        val nextName = findActiveExternalDisplayName(dm)
        if (nextName == activeExternalDisplayName) return
        val previous = activeExternalDisplayName
        activeExternalDisplayName = nextName
        postOrDismissSystemStatus(
            key = SYSTEM_STATUS_DISPLAY_KEY,
            active = nextName != null,
            notifyInactive = previous != null,
            settings = OverlayPreferences.notificationActivitySettingsFlow.value,
            activeTitle = nextName.orEmpty(),
            activeText = "Screen mirroring / display active",
            inactiveTitle = "Display Disconnected",
            inactiveText = "${previous.orEmpty()} removed",
        )
    }

    private fun handleUsbOtgEvent(intent: Intent, attached: Boolean, settings: NotificationActivitySettings) {
        if (!settings.enabled || !settings.systemStatus) return
        val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        val label = device?.productName?.trim()?.takeIf { it.isNotEmpty() }
            ?: device?.manufacturerName?.trim()?.takeIf { it.isNotEmpty() }
            ?: "USB Device"
        postAlert(
            key = SYSTEM_STATUS_USB_KEY,
            title = if (attached) label else "$label Removed",
            text = if (attached) "USB accessory connected" else "USB device disconnected",
            kind = NotificationActivityKind.SYSTEM_STATUS,
            permanent = false,
        )
    }

    private fun handleUsbTransferStateChanged(intent: Intent, settings: NotificationActivitySettings) {
        val connected = intent.getBooleanExtra("connected", false)
        val mode = classifyUsbTransferMode(
            connected = connected,
            mtp = intent.getBooleanExtra("mtp", false),
            ptp = intent.getBooleanExtra("ptp", false),
            rndis = intent.getBooleanExtra("rndis", false),
            midi = intent.getBooleanExtra("midi", false),
            accessory = intent.getBooleanExtra("accessory", false),
        )
        if (mode == null) {
            if (lastUsbTransferTitle != null) {
                lastUsbTransferTitle = null
                dismissAlert(SYSTEM_STATUS_USB_KEY)
            }
            return
        }
        if (mode.first == lastUsbTransferTitle) return
        lastUsbTransferTitle = mode.first
        if (!settings.enabled || !settings.systemStatus) return
        postAlert(
            key = SYSTEM_STATUS_USB_KEY,
            title = mode.first,
            text = mode.second,
            kind = NotificationActivityKind.SYSTEM_STATUS,
            permanent = settings.permanentSystemStatus,
        )
    }

    private fun handleThermalStatusChanged(status: Int) {
        if (status == lastThermalStatus) return
        lastThermalStatus = status
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        val warning = classifyThermalWarning(status)
        if (warning == null || !settings.enabled || !settings.systemStatus) {
            dismissAlert(SYSTEM_STATUS_THERMAL_KEY)
            return
        }
        postAlert(
            key = SYSTEM_STATUS_THERMAL_KEY,
            title = warning.first,
            text = warning.second,
            kind = NotificationActivityKind.SYSTEM_STATUS,
            permanent = true,
        )
    }

    /** Keeps pinned System & Hardware alerts synchronized with user settings. */
    fun syncSystemStatusStates(context: Context) {
        val settings = OverlayPreferences.getNotificationActivitySettings(context)
        if (!settings.enabled || !settings.systemStatus) {
            SYSTEM_STATUS_ALL_KEYS.forEach(::dismissAlert)
            return
        }
        if (settings.permanentSystemStatus) {
            if (isVpnActive) {
                postAlert(SYSTEM_STATUS_VPN_KEY, "VPN Connected", "Traffic routed through VPN", NotificationActivityKind.SYSTEM_STATUS, permanent = true)
            } else {
                dismissAlert(SYSTEM_STATUS_VPN_KEY)
            }
            if (isAirplaneModeActive == true) {
                postAlert(SYSTEM_STATUS_AIRPLANE_KEY, "Airplane Mode", "Wireless radios paused", NotificationActivityKind.SYSTEM_STATUS, permanent = true)
            } else {
                dismissAlert(SYSTEM_STATUS_AIRPLANE_KEY)
            }
            if (isHotspotActive == true) {
                postAlert(SYSTEM_STATUS_HOTSPOT_KEY, "Hotspot Active", "Sharing mobile connection", NotificationActivityKind.SYSTEM_STATUS, permanent = true)
            } else {
                dismissAlert(SYSTEM_STATUS_HOTSPOT_KEY)
            }
            val displayName = activeExternalDisplayName
            if (displayName != null) {
                postAlert(SYSTEM_STATUS_DISPLAY_KEY, displayName, "Screen mirroring / display active", NotificationActivityKind.SYSTEM_STATUS, permanent = true)
            } else {
                dismissAlert(SYSTEM_STATUS_DISPLAY_KEY)
            }
        } else {
            dismissAlert(SYSTEM_STATUS_VPN_KEY)
            dismissAlert(SYSTEM_STATUS_AIRPLANE_KEY)
            dismissAlert(SYSTEM_STATUS_HOTSPOT_KEY)
            dismissAlert(SYSTEM_STATUS_DISPLAY_KEY)
        }
        val thermalWarning = classifyThermalWarning(lastThermalStatus)
        if (thermalWarning != null) {
            postAlert(SYSTEM_STATUS_THERMAL_KEY, thermalWarning.first, thermalWarning.second, NotificationActivityKind.SYSTEM_STATUS, permanent = true)
        } else {
            dismissAlert(SYSTEM_STATUS_THERMAL_KEY)
        }
    }

    fun openSystemStatusSettings(context: Context, key: String) {
        val primaryAction = when (key) {
            SYSTEM_STATUS_VPN_KEY -> Settings.ACTION_VPN_SETTINGS
            SYSTEM_STATUS_AIRPLANE_KEY -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            SYSTEM_STATUS_HOTSPOT_KEY -> Settings.ACTION_WIRELESS_SETTINGS
            SYSTEM_STATUS_DISPLAY_KEY -> Settings.ACTION_CAST_SETTINGS
            SYSTEM_STATUS_USB_KEY -> Settings.ACTION_DEVICE_INFO_SETTINGS
            SYSTEM_STATUS_THERMAL_KEY -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val primary = Intent(primaryAction).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val fallback = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        runCatching { context.startActivity(primary) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    /** Keeps pinned Do Not Disturb status aligned with the current system interruption filter. */
    fun syncDoNotDisturbState(context: Context) {
        val settings = OverlayPreferences.getNotificationActivitySettings(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val filter = nm.currentInterruptionFilter
        lastInterruptionFilter = filter
        val status = classifyDndFilter(filter)
        val active = status?.isActive == true
        _isDoNotDisturbActive.value = active
        if (!active) {
            lastActiveDndModeName = null
            _placeholderData.update { it.copy(dndMode = null) }
            dndModeResolveJob?.cancel()
            dndModeResolveJob = null
            dismissAlert("system_dnd")
            return
        }
        if (settings.enabled && settings.dnd && settings.permanentDnd) {
            dndModeResolveJob?.cancel()
            dndModeResolveJob = scope.launch {
                val activeMode = DndModeResolver.resolveActiveMode()
                lastActiveDndModeName = activeMode?.name?.takeIf { it.isNotBlank() }
                val resolved = resolveDndStatus(filter, activeMode) ?: return@launch
                _placeholderData.update { it.copy(dndMode = resolved.title) }
                postAlert(
                    key = "system_dnd",
                    title = resolved.title,
                    text = resolved.subtitle,
                    kind = NotificationActivityKind.DND,
                    permanent = true,
                )
            }
        } else {
            dismissAlert("system_dnd")
        }
    }

    /** Refreshes the active DND mode label when modes switch or a mode notification arrives while DND is active. */
    internal fun refreshActiveDoNotDisturbMode(context: Context) {
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        if (!settings.enabled || !settings.dnd) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val filter = nm.currentInterruptionFilter
        val baseStatus = classifyDndFilter(filter) ?: return
        if (!baseStatus.isActive) return

        dndModeResolveJob?.cancel()
        dndModeResolveJob = scope.launch {
            val activeMode = DndModeResolver.resolveActiveMode()
            val newName = activeMode?.name?.takeIf { it.isNotBlank() }
            if (newName == lastActiveDndModeName) return@launch
            lastActiveDndModeName = newName
            val resolved = resolveDndStatus(filter, activeMode) ?: return@launch
            _placeholderData.update { it.copy(dndMode = resolved.title) }
            postAlert(
                key = "system_dnd",
                title = resolved.title,
                text = resolved.subtitle,
                kind = NotificationActivityKind.DND,
                permanent = settings.permanentDnd,
            )
        }
    }

    private fun handleInterruptionFilterChanged(
        context: Context,
        settings: NotificationActivitySettings,
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val filter = nm.currentInterruptionFilter
        if (lastInterruptionFilter == null) {
            lastInterruptionFilter = filter
            return
        }
        if (lastInterruptionFilter == filter) return
        lastInterruptionFilter = filter
        val baseStatus = classifyDndFilter(filter) ?: return
        _isDoNotDisturbActive.value = baseStatus.isActive
        if (!baseStatus.isActive) {
            _placeholderData.update { it.copy(dndMode = null) }
        }
        if (!settings.enabled || !settings.dnd) {
            if (!baseStatus.isActive) lastActiveDndModeName = null
            else _placeholderData.update { it.copy(dndMode = baseStatus.title) }
            return
        }

        val now = SystemClock.elapsedRealtime()
        lastDndTransitionElapsedMs = now
        pendingSoundModeJob?.cancel()
        pendingSoundModeJob = null
        if (!settings.permanentSoundMode &&
            lastSoundModePostedElapsedMs > 0L &&
            now - lastSoundModePostedElapsedMs in 0..DND_SOUND_MODE_SUPPRESS_WINDOW_MS
        ) {
            dismissAlert("system_sound_mode")
        }

        dndModeResolveJob?.cancel()
        if (baseStatus.isActive) {
            dndModeResolveJob = scope.launch {
                val activeMode = DndModeResolver.resolveActiveMode()
                lastActiveDndModeName = activeMode?.name?.takeIf { it.isNotBlank() }
                val resolved = resolveDndStatus(filter, activeMode) ?: return@launch
                _placeholderData.update { it.copy(dndMode = resolved.title) }
                postAlert(
                    key = "system_dnd",
                    title = resolved.title,
                    text = resolved.subtitle,
                    kind = NotificationActivityKind.DND,
                    permanent = settings.permanentDnd,
                    isDndActive = true,
                )
            }
        } else {
            val previousModeName = lastActiveDndModeName
            lastActiveDndModeName = null
            if (settings.permanentDnd) {
                dismissAlert("system_dnd")
            } else {
                val resolved = resolveDndStatus(filter, activeMode = null, previousModeName = previousModeName) ?: return
                postAlert(
                    key = "system_dnd",
                    title = resolved.title,
                    text = resolved.subtitle,
                    kind = NotificationActivityKind.DND,
                    permanent = false,
                    dismissMs = 2_500L,
                    isDndActive = false,
                )
            }
        }
    }

    /**
     * Toggles Do Not Disturb directly from the expanded DND island when notification policy access is granted.
     * Falls back to opening notification policy / DND settings when permission is missing.
     */
    fun setDoNotDisturbActive(context: Context, active: Boolean): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        if (!nm.isNotificationPolicyAccessGranted) {
            val policyIntent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(policyIntent) }
                .onFailure { openDoNotDisturbSettings(context) }
            return false
        }
        val targetFilter = if (active) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        return runCatching {
            nm.setInterruptionFilter(targetFilter)
            true
        }.getOrDefault(false)
    }

    fun toggleCallMute(context: Context): Boolean? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return runCatching {
            val next = !am.isMicrophoneMute
            am.isMicrophoneMute = next
            am.isMicrophoneMute
        }.getOrNull()
    }

    fun toggleCallSpeaker(context: Context): Boolean? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val currentType = am.communicationDevice?.type
                if (currentType == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    am.clearCommunicationDevice()
                    false
                } else {
                    val speaker = am.availableCommunicationDevices
                        .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null && am.setCommunicationDevice(speaker)) true else false
                }
            } else {
                @Suppress("DEPRECATION")
                val next = !am.isSpeakerphoneOn
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = next
                next
            }
        }.getOrNull()
    }

    fun openDoNotDisturbSettings(context: Context) {
        val primary = Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallback = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(primary) }
            .onFailure { runCatching { context.startActivity(fallback) } }
    }

    fun openSoundSettings(context: Context) {
        val intent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * Switches the device ringer mode directly from the expanded Sound Mode island.
     * Falls back to DND policy settings if toggling Silent requires policy access.
     */
    fun setRingerMode(context: Context, ringerMode: Int): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val changed = runCatching {
            am.ringerMode = ringerMode
            true
        }.getOrElse { error ->
            if (error is SecurityException) {
                val policyIntent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(policyIntent) }
                    .onFailure { openSoundSettings(context) }
            }
            false
        }
        if (!changed) return false
        lastRingerMode = ringerMode
        pendingSoundModeJob?.cancel()
        pendingSoundModeJob = null
        lastSoundModePostedElapsedMs = SystemClock.elapsedRealtime()
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        val (title, text) = classifySoundMode(ringerMode)
        postAlert(
            key = "system_sound_mode",
            title = title,
            text = text,
            kind = NotificationActivityKind.SOUND_MODE,
            permanent = settings.permanentSoundMode,
        )
        return true
    }

    /** Refreshes currently connected Bluetooth devices (useful after granting Nearby Devices or pinning BT alerts). */
    @SuppressLint("MissingPermission")
    fun syncConnectedBluetoothDevices(context: Context) {
        val settings = OverlayPreferences.getNotificationActivitySettings(context)
        if (!settings.enabled || !settings.bluetooth || !settings.permanentBluetooth) return
        if (!hasBluetoothPermission(context)) return
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = btManager.adapter ?: return
        val bonded = try { adapter.bondedDevices.orEmpty() } catch (_: SecurityException) { emptySet() }
        for (device in bonded) {
            val connected = runCatching {
                btIsConnectedMethod?.invoke(device) as? Boolean == true
            }.getOrDefault(false)
            if (connected) {
                val battery = readBluetoothBatteryReflection(device)
                handleBluetoothConnection(device, connected = true, battery = battery, settings = settings)
            }
        }
    }

    private fun handleBatteryChanged(
        context: Context,
        intent: Intent,
        settings: NotificationActivitySettings,
    ) {
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pluggedInt = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugged = pluggedInt > 0
        val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pct = extractBatteryPercent(intent)

        if (!charging) {
            if (isChargingActive) {
                isChargingActive = false
                chargeLimitNotifiedForSession = false
                chargeLimitAlertActive = false
                lastChargingPercent = -1
                lastChargingState = null
                lastChargingSource = null
                chargingPdRefreshJob?.cancel()
                chargingPdRefreshJob = null
            }
            if (BatteryStatusFormatter.shouldResetLowBatteryAlert(false, pct, settings.lowBatteryThresholdPercent)) {
                if (lowBatteryNotifiedForSession) {
                    lowBatteryNotifiedForSession = false
                    lastLowBatteryPercent = -1
                    dismissAlert("system_battery_low")
                }
            } else if (settings.batteryLow) {
                if (BatteryStatusFormatter.shouldTriggerLowBattery(
                        isCharging = false,
                        percent = pct,
                        thresholdPercent = settings.lowBatteryThresholdPercent,
                        alreadyNotified = lowBatteryNotifiedForSession,
                    )
                ) {
                    lowBatteryNotifiedForSession = true
                    lastLowBatteryPercent = pct
                    postLowBatteryAlert(context, pct, settings.permanentLowBattery)
                } else if (settings.permanentLowBattery && lowBatteryNotifiedForSession && pct != lastLowBatteryPercent && pct > 0) {
                    lastLowBatteryPercent = pct
                    postLowBatteryAlert(context, pct, permanent = true)
                }
            }
            return
        }
        isChargingActive = true
        if (lowBatteryNotifiedForSession) {
            lowBatteryNotifiedForSession = false
            lastLowBatteryPercent = -1
            dismissAlert("system_battery_low")
        }

        // Smart charge limit / battery full alert (fires once per charging session).
        if (settings.chargeLimitAlert && BatteryStatusFormatter.shouldTriggerChargeLimit(
                isCharging = true,
                percent = pct,
                limitPercent = settings.chargeLimitPercent,
                alreadyNotified = chargeLimitNotifiedForSession,
            )
        ) {
            chargeLimitNotifiedForSession = true
            chargeLimitAlertActive = true
            chargingPdRefreshJob?.cancel()
            chargingPdRefreshJob = null
            // Avoid showing two simultaneous battery islands when permanent charging is pinned.
            if (settings.permanentCharging) {
                dismissAlert("system_battery_charging")
            }
            val isFull = settings.chargeLimitPercent >= 100
            postAlert(
                key = "system_battery_charge_limit",
                title = if (isFull) "Battery Full" else "Charge Limit Reached",
                text = if (isFull) "$pct% • Fully charged" else "$pct% reached • Unplug to protect battery",
                kind = NotificationActivityKind.BATTERY_CHARGING,
                permanent = false,
                progress = pct,
                progressMax = 100,
                batteryChargeLimitPercent = settings.chargeLimitPercent,
                dismissMs = 5_000L,
                onDismiss = {
                    chargeLimitAlertActive = false
                    val latest = OverlayPreferences.notificationActivitySettingsFlow.value
                    if (isChargingActive && latest.enabled && latest.batteryCharging && latest.permanentCharging) {
                        postChargingAlert(context, permanent = true)
                    }
                },
            )
        }

        // Keep pinned charging alert fresh with live percentage, wattage, source, state, temperature, and time-to-full.
        val tempC = BatteryStatusFormatter.tenthsCelsiusToCelsius(
            intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0),
        )
        val isWarm = BatteryStatusFormatter.isBatteryWarm(tempC)
        val chargingState = BatteryStatusFormatter.classifyChargingState(status, pluggedInt, pct)
        val chargingSource = BatteryStatusFormatter.classifyChargingSource(pluggedInt)
        if (settings.batteryCharging && settings.permanentCharging && !chargeLimitAlertActive &&
            (pct != lastChargingPercent || isWarm != lastChargingWarmState ||
                chargingState != lastChargingState || chargingSource != lastChargingSource)
        ) {
            lastChargingPercent = pct
            lastChargingWarmState = isWarm
            lastChargingState = chargingState
            lastChargingSource = chargingSource
            postChargingAlert(context, permanent = true, batteryIntent = intent)
        }
    }

    private fun postLowBatteryAlert(context: Context, percent: Int, permanent: Boolean) {
        val isPowerSave = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        postAlert(
            key = "system_battery_low",
            title = "Low Battery",
            text = BatteryStatusFormatter.buildLowBatterySubtitle(percent, isPowerSave),
            kind = NotificationActivityKind.BATTERY_LOW,
            permanent = permanent,
            progress = percent.takeIf { it > 0 },
            progressMax = 100,
        )
    }

    private fun readChargingSnapshot(context: Context, batteryIntent: Intent? = null): ChargingSnapshot {
        val statusIntent = batteryIntent ?: context.registerReceiver(null, BATTERY_CHANGED_FILTER)
        val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pluggedInt = statusIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val pct = extractBatteryPercent(statusIntent)
        val voltageMv = statusIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val tempC = BatteryStatusFormatter.tenthsCelsiusToCelsius(
            statusIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0,
        )
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentNow = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val watts = BatteryStatusFormatter.estimateChargingWatts(currentNow, voltageMv)
        _placeholderData.update { it.copy(batteryPercent = pct.takeIf { p -> p > 0 } ?: it.batteryPercent, chargingWatts = watts?.roundToInt()) }
        val timeRemainingMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { bm?.computeChargeTimeRemaining() ?: -1L }.getOrDefault(-1L)
        } else -1L
        val source = BatteryStatusFormatter.classifyChargingSource(pluggedInt)
        val state = BatteryStatusFormatter.classifyChargingState(status, pluggedInt, pct)
        return ChargingSnapshot(
            percent = pct,
            title = BatteryStatusFormatter.classifyChargingTitle(watts, source, state),
            subtitle = BatteryStatusFormatter.buildChargingSubtitle(pct, watts, timeRemainingMs, tempC, state),
            isWarm = BatteryStatusFormatter.isBatteryWarm(tempC),
            source = source,
            state = state,
            watts = watts,
            tempC = tempC?.takeIf { it > 0f },
            timeRemainingMs = timeRemainingMs.takeIf { it > 0L },
        )
    }

    private data class ChargingSnapshot(
        val percent: Int,
        val title: String,
        val subtitle: String,
        val isWarm: Boolean,
        val source: BatteryStatusFormatter.ChargingSource,
        val state: BatteryStatusFormatter.ChargingState,
        val watts: Float? = null,
        val tempC: Float? = null,
        val timeRemainingMs: Long? = null,
    )

    private fun postChargingAlert(
        context: Context,
        permanent: Boolean,
        batteryIntent: Intent? = null,
    ) {
        val snap = readChargingSnapshot(context, batteryIntent)
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        val limitPercent = settings.chargeLimitPercent.takeIf { settings.chargeLimitAlert && it in 50..100 }
        lastChargingPercent = snap.percent
        lastChargingWarmState = snap.isWarm
        lastChargingState = snap.state
        lastChargingSource = snap.source
        postAlert(
            key = "system_battery_charging",
            title = snap.title,
            text = snap.subtitle,
            kind = NotificationActivityKind.BATTERY_CHARGING,
            permanent = permanent,
            progress = snap.percent.takeIf { it > 0 },
            progressMax = 100,
            batteryWatts = snap.watts,
            batteryTempC = snap.tempC,
            batteryTimeRemainingMs = snap.timeRemainingMs,
            batteryChargeLimitPercent = limitPercent,
        )
        chargingPdRefreshJob?.cancel()
        chargingPdRefreshJob = null
        // USB-PD and fast wireless pads often finish power negotiation ~1s after plug-in.
        // Re-sample once while the transient popup is still visible so wattage/title updates live.
        if (!permanent && snap.state == BatteryStatusFormatter.ChargingState.CHARGING) {
            chargingPdRefreshJob = scope.launch {
                delay(CHARGING_PD_REFRESH_DELAY_MS)
                if (!isChargingActive || chargeLimitAlertActive || "system_battery_charging" !in dismissJobs) {
                    return@launch
                }
                val refreshed = readChargingSnapshot(context)
                if (refreshed.title != snap.title || refreshed.subtitle != snap.subtitle) {
                    lastChargingPercent = refreshed.percent
                    lastChargingWarmState = refreshed.isWarm
                    lastChargingState = refreshed.state
                    lastChargingSource = refreshed.source
                    NotificationActivityState.postSystemActivity(
                        NotificationActivityInfo(
                            key = "system_battery_charging",
                            packageName = "android",
                            appName = "System",
                            title = refreshed.title,
                            text = refreshed.subtitle,
                            kind = NotificationActivityKind.BATTERY_CHARGING,
                            progress = refreshed.percent.takeIf { it > 0 },
                            progressMax = 100,
                            progressIndeterminate = false,
                            chronometerBaseElapsedRealtime = null,
                            chronometerCountsDown = false,
                            postedAtMillis = System.currentTimeMillis(),
                            contentIntent = null,
                            actions = emptyList(),
                            appIcon = null,
                            isPinnedShortTerm = false,
                            batteryWatts = refreshed.watts,
                            batteryTempC = refreshed.tempC,
                            batteryTimeRemainingMs = refreshed.timeRemainingMs,
                            batteryChargeLimitPercent = limitPercent,
                        ),
                    )
                }
            }
        }
    }

    private fun handleBluetoothConnection(
        device: BluetoothDevice?,
        connected: Boolean,
        battery: Int?,
        settings: NotificationActivitySettings,
        isProfileAudioEvent: Boolean = false,
    ) {
        if (device == null) return
        val name = getDeviceName(device)
        val id = bluetoothId(device)
        if (!connected) {
            connectedEarbudCandidates.remove(id)
            earbudBatteryJobs.remove(id)?.cancel()
            bluetoothCodecJobs.remove(id)?.cancel()
            bluetoothCodecs.remove(id)
            earbudBatteryLevels.remove(id)
            earbudProbeStartedAt.remove(id)
        }
        if (!isUserFacingBluetoothDevice(device, name, isProfileAudioEvent)) {
            if (!connected) {
                bluetoothBatteryLevels.remove(id)
                dismissAlert("system_bluetooth_$id")
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        val prev = recentBluetoothEvents[id]
        if (prev != null && prev.first == connected && now - prev.second < DEDUPE_WINDOW_MS) {
            // Still update battery if a richer event arrived shortly after.
            if (battery != null && connected) {
                bluetoothBatteryLevels[id] = battery
                NotificationActivityState.updateBluetoothBattery("system_bluetooth_$id", battery)
            }
            return
        }
        recentBluetoothEvents[id] = connected to now

        if (!connected) {
            bluetoothBatteryLevels.remove(id)
            _placeholderData.update { data ->
                if (data.bluetoothDevice == name) data.copy(bluetoothDevice = null) else data
            }
        } else {
            val resolvedBattery = battery ?: readBluetoothBatteryReflection(device)
            if (resolvedBattery != null) bluetoothBatteryLevels[id] = resolvedBattery
            _placeholderData.update { it.copy(bluetoothDevice = name) }
        }
        if (!settings.bluetooth) return

        // Suppress any paired Audio Output connect/disconnect popup triggered by this Bluetooth event.
        pendingAudioOutputJob?.cancel()
        pendingAudioOutputJob = null
        if (!lastAudioOutputWasPermanent &&
            lastAudioOutputPostedElapsedMs > 0L &&
            now - lastAudioOutputPostedElapsedMs in 0..DEDUPE_WINDOW_MS
        ) {
            dismissAlert("system_audio_output")
        }

        val type = bluetoothDeviceType(device)
        if (!connected && settings.permanentBluetooth) {
            dismissAlert("system_bluetooth_$id")
            return
        }
        postAlert(
            key = "system_bluetooth_$id",
            title = name,
            text = "$type • ${if (connected) "Connected" else "Disconnected"}",
            kind = NotificationActivityKind.BLUETOOTH,
            permanent = settings.permanentBluetooth && connected,
            bluetoothDeviceType = type,
            bluetoothBatteryPercent = if (connected) bluetoothBatteryLevels[id] else null,
            bluetoothCodec = if (connected) bluetoothCodecs[id] else null,
            earbudBatteries = earbudBatteryLevels[id],
        )
        if (connected && type in EARBUD_CANDIDATE_TYPES) {
            connectedEarbudCandidates[id] = device
            refreshEarbudBatteries(device, id)
            refreshBluetoothCodec(device, id)
        }
    }

    private fun refreshBluetoothCodec(device: BluetoothDevice, id: String) {
        val context = appContext ?: return
        if (!hasBluetoothPermission(context)) return
        bluetoothCodecJobs.remove(id)?.cancel()
        bluetoothCodecJobs[id] = scope.launch {
            try {
                // Give A2DP a brief moment to negotiate codec right after ACL connect.
                delay(450L)
                val codec = ShizukuEarbudBattery.readActiveAudioCodec(context, device)
                if (codec != null) {
                    bluetoothCodecs[id] = codec
                    NotificationActivityState.updateBluetoothCodec("system_bluetooth_$id", codec)
                }
            } finally {
                if (bluetoothCodecJobs[id] == coroutineContext[Job]) bluetoothCodecJobs.remove(id)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun refreshEarbudBatteries(device: BluetoothDevice, id: String) {
        val context = appContext ?: return
        if (id in earbudBatteryJobs || !hasBluetoothPermission(context)) return
        val deviceType = try {
            device.type
        } catch (_: SecurityException) {
            return
        }
        val supportsLe = deviceType != BluetoothDevice.DEVICE_TYPE_CLASSIC
        if (!supportsLe && ShizukuEarbudBattery.status.value != ShizukuBatteryStatus.READY) {
            earbudBatteryLevels.remove(id)
            NotificationActivityState.updateEarbudBatteries("system_bluetooth_$id", null)
            return
        }

        earbudBatteryJobs[id] = scope.launch {
            try {
                var tryStandardRead = supportsLe
                var supportsStandardBattery = false
                var standardPreviouslyComplete = false
                while (hasBluetoothPermission(context)) {
                    val settings = OverlayPreferences.notificationActivitySettingsFlow.value
                    if (!settings.enabled || !settings.bluetooth) break

                    // Surface cached metadata promptly so the brief connection alert can show it
                    // while GATT discovery runs. Standard readings take precedence once available.
                    val metadata = if (standardPreviouslyComplete) null else {
                        ShizukuEarbudBattery.readMissingLevels(context, device)
                    }
                    if (!supportsStandardBattery && metadata != null) updateEarbudLevels(id, metadata)

                    val attemptedStandardRead = tryStandardRead
                    val standard = if (attemptedStandardRead) {
                        earbudProbeStartedAt[id] = SystemClock.elapsedRealtime()
                        readEarbudBatteryLevels(context, device)
                    } else null
                    supportsStandardBattery = supportsStandardBattery || standard != null
                    tryStandardRead = supportsStandardBattery
                    standardPreviouslyComplete = standard?.left != null && standard.right != null

                    // The system companion may populate its cache just after the connection broadcast.
                    val fallback = if (metadata == null && attemptedStandardRead && !standardPreviouslyComplete) {
                        ShizukuEarbudBattery.readMissingLevels(context, device, standard)
                    } else metadata
                    val levels = mergeEarbudBatteryLevels(standard, fallback)
                    updateEarbudLevels(id, levels)
                    if (!settings.permanentBluetooth) {
                        if (levels?.left == null || levels.right == null) {
                            delay(700L)
                            val latest = ShizukuEarbudBattery.readMissingLevels(context, device, standard)
                            updateEarbudLevels(id, mergeEarbudBatteryLevels(latest, levels))
                        }
                        break
                    }
                    if (!supportsStandardBattery && ShizukuEarbudBattery.status.value != ShizukuBatteryStatus.READY) break
                    delay(EAR_BATTERY_REFRESH_MS)
                }
            } finally {
                if (earbudBatteryJobs[id] == coroutineContext[Job]) earbudBatteryJobs.remove(id)
            }
        }
    }

    private fun updateEarbudLevels(id: String, levels: EarbudBatteryLevels?) {
        if (levels == null) earbudBatteryLevels.remove(id) else earbudBatteryLevels[id] = levels
        NotificationActivityState.updateEarbudBatteries("system_bluetooth_$id", levels)
    }

    private fun handleAudioOutputChanged(
        context: Context,
        previous: AudioOutputDevice,
        current: AudioOutputDevice,
    ) {
        val settings = OverlayPreferences.notificationActivitySettingsFlow.value
        if (!settings.enabled) return

        val now = SystemClock.elapsedRealtime()
        val isBtConnect = current.kind == AudioOutputKind.BLUETOOTH_AUDIO || current.kind == AudioOutputKind.CAR_AUDIO
        val isBtDisconnect = (previous.kind == AudioOutputKind.BLUETOOTH_AUDIO || previous.kind == AudioOutputKind.CAR_AUDIO) &&
            current.kind == AudioOutputKind.PHONE_SPEAKER
        val suppressedByBt = shouldSuppressAudioOutputForBluetooth(
            bluetoothAlertsEnabled = settings.bluetooth,
            previousKind = previous.kind,
            currentKind = current.kind,
            recentBluetoothEvents = recentBluetoothEvents.values,
            nowElapsedMs = now,
        )

        if (isBtConnect && !suppressedByBt && settings.bluetooth && !hasBluetoothPermission(context)) {
            // Fallback for devices without BLUETOOTH_CONNECT: AudioDeviceCallback still gives real earbud name!
            val label = if (current.kind == AudioOutputKind.CAR_AUDIO) "Car Audio" else "Bluetooth Audio"
            postAlert(
                key = "system_audio_output",
                title = current.name,
                text = "$label • Connected",
                kind = NotificationActivityKind.BLUETOOTH,
                permanent = settings.permanentBluetooth,
                bluetoothDeviceType = if (current.kind == AudioOutputKind.CAR_AUDIO) "Car audio" else "Audio",
            )
            return
        }

        if (!settings.audioOutput || suppressedByBt) {
            pendingAudioOutputJob?.cancel()
            pendingAudioOutputJob = null
            return
        }

        fun postAudioOutputAlert(latestSettings: NotificationActivitySettings, timestampMs: Long) {
            val subtitle = when (current.kind) {
                AudioOutputKind.PHONE_SPEAKER -> "Switched from ${previous.name}"
                AudioOutputKind.WIRED_HEADSET -> "Wired Audio"
                AudioOutputKind.USB_AUDIO -> "USB-C Audio"
                AudioOutputKind.CAR_AUDIO -> "Car Audio"
                AudioOutputKind.BLUETOOTH_AUDIO -> "Bluetooth Audio"
                AudioOutputKind.HEARING_AID -> "Hearing Aid"
                AudioOutputKind.EXTERNAL_DISPLAY -> "External Output"
                AudioOutputKind.REMOTE_CAST -> "Cast"
            }
            val permanent = latestSettings.permanentAudioOutput && current.isExternal
            lastAudioOutputPostedElapsedMs = timestampMs
            lastAudioOutputWasPermanent = permanent
            postAlert(
                key = "system_audio_output",
                title = current.name,
                text = subtitle,
                kind = NotificationActivityKind.AUDIO_OUTPUT,
                permanent = permanent,
                bluetoothDeviceType = subtitle,
            )
        }

        if ((isBtConnect || isBtDisconnect) && settings.bluetooth && hasBluetoothPermission(context)) {
            // Coalesce briefly so an accompanying Bluetooth connect/disconnect broadcast can suppress
            // the redundant Audio Output ("Switched from ...") popup when both fire together.
            pendingAudioOutputJob?.cancel()
            pendingAudioOutputJob = scope.launch {
                delay(AUDIO_OUTPUT_BT_COALESCE_MS)
                val latest = OverlayPreferences.notificationActivitySettingsFlow.value
                if (!latest.enabled || !latest.audioOutput) return@launch
                val checkNow = SystemClock.elapsedRealtime()
                if (shouldSuppressAudioOutputForBluetooth(
                        bluetoothAlertsEnabled = latest.bluetooth,
                        previousKind = previous.kind,
                        currentKind = current.kind,
                        recentBluetoothEvents = recentBluetoothEvents.values,
                        nowElapsedMs = checkNow,
                    )
                ) {
                    return@launch
                }
                postAudioOutputAlert(latest, checkNow)
            }
        } else {
            pendingAudioOutputJob?.cancel()
            pendingAudioOutputJob = null
            postAudioOutputAlert(settings, now)
        }
    }

    private fun postAlert(
        key: String,
        title: String,
        text: String,
        kind: NotificationActivityKind,
        permanent: Boolean,
        bluetoothDeviceType: String? = null,
        bluetoothBatteryPercent: Int? = null,
        bluetoothCodec: String? = null,
        earbudBatteries: EarbudBatteryLevels? = null,
        progress: Int? = null,
        progressMax: Int? = null,
        batteryWatts: Float? = null,
        batteryTempC: Float? = null,
        batteryTimeRemainingMs: Long? = null,
        batteryChargeLimitPercent: Int? = null,
        isDndActive: Boolean = false,
        dismissMs: Long = 3_500L,
        onDismiss: (() -> Unit)? = null,
    ) {
        val info = NotificationActivityInfo(
            key = key,
            bluetoothDeviceType = bluetoothDeviceType,
            bluetoothBatteryPercent = bluetoothBatteryPercent,
            bluetoothCodec = bluetoothCodec,
            earbudBatteryLevels = earbudBatteries,
            packageName = "android",
            appName = "System",
            title = title,
            text = text,
            kind = kind,
            progress = progress,
            progressMax = progressMax,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = System.currentTimeMillis(),
            contentIntent = null,
            actions = emptyList(),
            appIcon = null,
            isPinnedShortTerm = permanent,
            batteryWatts = batteryWatts,
            batteryTempC = batteryTempC,
            batteryTimeRemainingMs = batteryTimeRemainingMs,
            batteryChargeLimitPercent = batteryChargeLimitPercent,
            isDndActive = isDndActive,
        )
        NotificationActivityState.postSystemActivity(info)

        dismissJobs[key]?.cancel()
        if (!permanent) {
            dismissJobs[key] = scope.launch {
                delay(dismissMs)
                NotificationActivityState.removeSystemActivity(key)
                dismissJobs.remove(key)
                onDismiss?.invoke()
            }
        }
    }

    private fun dismissAlert(key: String) {
        dismissJobs.remove(key)?.cancel()
        NotificationActivityState.removeSystemActivity(key)
    }

    private fun getBatteryPercentage(context: Context): Int =
        extractBatteryPercent(context.registerReceiver(null, BATTERY_CHANGED_FILTER))

    private fun extractBatteryPercent(intent: Intent?): Int {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100 / scale) else 0
    }

    private fun readBluetoothBatteryReflection(device: BluetoothDevice?): Int? {
        if (device == null) return null
        return runCatching {
            val level = btGetBatteryLevelMethod?.invoke(device) as? Int
            level?.takeIf { it in 0..100 }
        }.getOrNull()
    }

    private fun bluetoothId(device: BluetoothDevice?): String =
        runCatching { device?.address }.getOrNull()?.takeIf { it.isNotBlank() } ?: getDeviceName(device)

    private fun getBluetoothDevice(intent: Intent): BluetoothDevice? =
        IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

    @SuppressLint("MissingPermission")
    private fun bluetoothDeviceType(device: BluetoothDevice?): String {
        val name = getDeviceName(device).lowercase()
        if (name.contains("buds") || name.contains("airpods") || name.contains("earpod") || name.contains("freebuds")) {
            return "Earbuds"
        }
        val deviceClass = try { device?.bluetoothClass } catch (_: SecurityException) { null } ?: return "Bluetooth"
        return when (deviceClass.deviceClass) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> "Headphones"
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "Headset"
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "Speaker"
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "Car audio"
            else -> when (deviceClass.majorDeviceClass) {
                BluetoothClass.Device.Major.COMPUTER -> "Computer"
                BluetoothClass.Device.Major.PHONE -> "Phone"
                BluetoothClass.Device.Major.WEARABLE -> "Watch"
                BluetoothClass.Device.Major.PERIPHERAL -> when {
                    (deviceClass.deviceClass and 0x0C) == 0x08 || (deviceClass.deviceClass and 0x0C) == 0x04 -> "Controller"
                    (deviceClass.deviceClass and 0xC0) == 0x40 -> "Keyboard"
                    (deviceClass.deviceClass and 0xC0) == 0x80 -> "Mouse"
                    (deviceClass.deviceClass and 0xC0) == 0xC0 -> "Keyboard / mouse"
                    else -> "Peripheral"
                }
                BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio"
                else -> "Bluetooth"
            }
        }
    }

    @SuppressLint("MissingPermission")
    internal fun getFriendlyBluetoothName(device: BluetoothDevice?): String {
        if (device == null) return "Bluetooth Device"
        val alias = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                device.alias
            } else {
                btGetAliasNameMethod?.invoke(device) as? String
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
        val rawName = try { device.name } catch (_: SecurityException) { null }
        return resolveFriendlyBluetoothName(alias = alias, rawName = rawName)
    }

    @SuppressLint("MissingPermission")
    private fun findBluetoothDeviceByAddress(context: Context, address: String?): BluetoothDevice? {
        if (address.isNullOrBlank() || !hasBluetoothPermission(context)) return null
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
        val adapter = btManager.adapter ?: return null
        return try {
            adapter.bondedDevices?.firstOrNull { it.address.equals(address, ignoreCase = true) }
                ?: adapter.getRemoteDevice(address)
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    internal fun lookupFriendlyBluetoothNameByAddress(context: Context, address: String?): String? {
        val matched = findBluetoothDeviceByAddress(context, address) ?: return null
        return getFriendlyBluetoothName(matched).takeUnless { it == "Bluetooth Device" }
    }

    @SuppressLint("MissingPermission")
    internal fun isCarAudioBluetoothAddress(context: Context, address: String?): Boolean {
        val matched = findBluetoothDeviceByAddress(context, address) ?: return false
        val deviceClass = try { matched.bluetoothClass?.deviceClass } catch (_: SecurityException) { null }
        return deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
    }

    private fun getDeviceName(device: BluetoothDevice?): String = getFriendlyBluetoothName(device)

    @SuppressLint("MissingPermission")
    private fun isUserFacingBluetoothDevice(
        device: BluetoothDevice,
        displayName: String,
        isProfileAudioEvent: Boolean,
    ): Boolean {
        val bondState = try { device.bondState } catch (_: SecurityException) { BluetoothDevice.BOND_NONE }
        val majorClass = try { device.bluetoothClass?.majorDeviceClass } catch (_: SecurityException) { null }
        val uuids = try { device.uuids?.map { it.uuid.toString() } } catch (_: SecurityException) { null }.orEmpty()
        return shouldSurfaceBluetoothDevice(
            bondState = bondState,
            majorDeviceClass = majorClass,
            uuids = uuids,
            displayName = displayName,
            isProfileAudioEvent = isProfileAudioEvent,
        )
    }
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
    return if (left != null || right != null || case != null) {
        EarbudBatteryLevels(
            left = left,
            right = right,
            case = case,
            leftCharging = leftCharging,
            rightCharging = rightCharging,
            caseCharging = caseCharging,
        )
    } else null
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
