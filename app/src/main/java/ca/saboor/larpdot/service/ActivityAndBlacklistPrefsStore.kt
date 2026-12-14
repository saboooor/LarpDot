package ca.saboor.larpdot.service

import android.content.Context
import android.content.SharedPreferences
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.overlay.DEFAULT_ISLAND_PRIORITY_ORDER
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.normalizeIslandPriorityOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object ActivityAndBlacklistPrefsStore {
    private const val KEY_NOTIFICATION_ACTIVITIES_ENABLED = "notification_activities_enabled"
    private const val KEY_NOTIFICATION_LIVE_UPDATES_ENABLED = "notification_live_updates_enabled"
    private const val KEY_NOTIFICATION_PROGRESS_ENABLED = "notification_progress_enabled"
    private const val KEY_NOTIFICATION_NAVIGATION_ENABLED = "notification_navigation_enabled"
    private const val KEY_NOTIFICATION_CALLS_ENABLED = "notification_calls_enabled"
    private const val KEY_NOTIFICATION_TIMERS_ENABLED = "notification_timers_enabled"
    private const val KEY_NOTIFICATION_SCREEN_RECORDING_ENABLED = "notification_screen_recording_enabled"
    private const val KEY_NOTIFICATION_MESSAGES_ENABLED = "notification_messages_enabled"
    private const val KEY_NOTIFICATION_BATTERY_CHARGING_ENABLED = "notification_battery_charging_enabled"
    private const val KEY_NOTIFICATION_BATTERY_LOW_ENABLED = "notification_battery_low_enabled"
    private const val KEY_NOTIFICATION_SOUND_MODE_ENABLED = "notification_sound_mode_enabled"
    private const val KEY_NOTIFICATION_DND_ENABLED = "notification_dnd_enabled"
    private const val KEY_NOTIFICATION_BLUETOOTH_ENABLED = "notification_bluetooth_enabled"
    private const val KEY_NOTIFICATION_AUDIO_OUTPUT_ENABLED = "notification_audio_output_enabled"
    private const val KEY_NOTIFICATION_SYSTEM_STATUS_ENABLED = "notification_system_status_enabled"
    private const val KEY_NOTIFICATION_CHARGE_LIMIT_ALERT_ENABLED = "notification_charge_limit_alert_enabled"
    private const val KEY_NOTIFICATION_CHARGE_LIMIT_PERCENT = "notification_charge_limit_percent"
    private const val KEY_NOTIFICATION_LOW_BATTERY_THRESHOLD_PERCENT = "notification_low_battery_threshold_percent"
    private const val KEY_PERMANENT_CHARGING = "permanent_charging"
    private const val KEY_PERMANENT_LOW_BATTERY = "permanent_lowbattery"
    private const val KEY_PERMANENT_SOUND_MODE = "permanent_soundmode"
    private const val KEY_PERMANENT_DND = "permanent_dnd"
    private const val KEY_PERMANENT_BLUETOOTH = "permanent_bluetooth"
    private const val KEY_PERMANENT_AUDIO_OUTPUT = "permanent_audio_output"
    private const val KEY_PERMANENT_SYSTEM_STATUS = "permanent_system_status"
    private const val KEY_AUTO_EXPAND_LIVE_UPDATES = "auto_expand_live_updates"
    private const val KEY_AUTO_EXPAND_LIVE_UPDATES_ON_CHANGE = "auto_expand_live_updates_on_change"
    private const val KEY_AUTO_EXPAND_PROGRESS = "auto_expand_progress"
    private const val KEY_AUTO_EXPAND_NAVIGATION = "auto_expand_navigation"
    private const val KEY_AUTO_EXPAND_CALLS = "auto_expand_calls"
    private const val KEY_AUTO_EXPAND_TIMERS = "auto_expand_timers"
    private const val KEY_AUTO_EXPAND_SCREEN_RECORDING = "auto_expand_screen_recording"
    private const val KEY_AUTO_EXPAND_MESSAGES = "auto_expand_messages"
    private const val KEY_AUTO_EXPAND_CHARGING = "auto_expand_charging"
    private const val KEY_AUTO_EXPAND_LOW_BATTERY = "auto_expand_low_battery"
    private const val KEY_AUTO_EXPAND_CHARGE_LIMIT = "auto_expand_charge_limit"
    private const val KEY_AUTO_EXPAND_SOUND_MODE = "auto_expand_sound_mode"
    private const val KEY_AUTO_EXPAND_DND = "auto_expand_dnd"
    private const val KEY_AUTO_EXPAND_BLUETOOTH = "auto_expand_bluetooth"
    private const val KEY_AUTO_EXPAND_AUDIO_OUTPUT = "auto_expand_audio_output"
    private const val KEY_AUTO_EXPAND_SYSTEM_STATUS = "auto_expand_system_status"
    private const val KEY_NOTIFICATION_PROGRESS_OUTLINE_ENABLED = "notification_progress_outline_enabled"
    private const val KEY_NOTIFICATION_HIDE_STATUS_BAR_LIVE_UPDATES = "notification_hide_status_bar_live_updates"
    private const val KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES = "notification_minimize_status_bar_live_updates"
    private const val KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES_ONLY_WHEN_UNLOCKED =
        "notification_minimize_status_bar_live_updates_only_when_unlocked"
    private const val KEY_NOTIFICATION_USE_APP_COLOR_FOR_ICONS = "notification_use_app_color_for_icons"
    private const val KEY_NOTIFICATION_AMBIENT_GLOW = "notification_ambient_glow"
    private const val KEY_ACTIVITY_BUTTON_BACKGROUND = "activity_button_background"
    private const val KEY_ACTIVITY_BUTTON_CORNER_RADIUS = "activity_button_corner_radius"
    private const val KEY_ACTIVITY_BUTTON_M3_GROUP = "activity_button_m3_group"
    private const val KEY_ACTIVITY_BUTTON_COLOR_MODE = "activity_button_color_mode"
    private const val KEY_ACTIVITY_ALWAYS_SHOW_SECONDARY_INFO_IDS = "activity_always_show_secondary_info_ids"
    private const val KEY_ACTIVITY_COLLAPSE_RIGHT_WING_IDS = "activity_collapse_right_wing_ids"
    private const val KEY_APP_BLACKLIST_ENABLED = "app_blacklist_enabled"
    private const val KEY_APP_BLACKLIST = "app_blacklist"
    private const val KEY_ISLAND_PRIORITY_ORDER = "island_priority_order"

    private val _notificationActivitySettingsFlow = MutableStateFlow(NotificationActivitySettings())
    val notificationActivitySettingsFlow: StateFlow<NotificationActivitySettings> =
        _notificationActivitySettingsFlow.asStateFlow()
    private var isNotificationActivitySettingsInitialized = false

    private val _appBlacklistEnabledFlow = MutableStateFlow(true)
    val appBlacklistEnabledFlow: StateFlow<Boolean> = _appBlacklistEnabledFlow.asStateFlow()

    private val _blacklistedPackagesFlow = MutableStateFlow<Set<String>>(emptySet())
    val blacklistedPackagesFlow: StateFlow<Set<String>> = _blacklistedPackagesFlow.asStateFlow()
    private var isAppBlacklistInitialized = false

    private val _islandPriorityOrderFlow = MutableStateFlow(DEFAULT_ISLAND_PRIORITY_ORDER)
    val islandPriorityOrderFlow: StateFlow<List<IslandPriorityItem>> =
        _islandPriorityOrderFlow.asStateFlow()
    private var isIslandPriorityOrderInitialized = false

    private fun SharedPreferences.getAlertMode(
        legacyBoolKey: String,
        default: AutoAlertMode = AutoAlertMode.OFF,
    ): AutoAlertMode {
        val modeKey = "${legacyBoolKey}_mode"
        val stored = getString(modeKey, null)
        if (stored != null) return AutoAlertMode.fromName(stored, default)
        if (contains(legacyBoolKey)) {
            val legacy = runCatching { getBoolean(legacyBoolKey, false) }.getOrDefault(false)
            return if (legacy) AutoAlertMode.EXPAND else default
        }
        return default
    }

    private fun SharedPreferences.Editor.putAlertMode(
        legacyBoolKey: String,
        mode: AutoAlertMode,
    ) {
        putString("${legacyBoolKey}_mode", mode.name)
        putBoolean(legacyBoolKey, mode == AutoAlertMode.EXPAND)
    }

    fun getNotificationActivitySettings(prefs: SharedPreferences): NotificationActivitySettings {
        if (!isNotificationActivitySettingsInitialized) {
            _notificationActivitySettingsFlow.value = NotificationActivitySettings(
                enabled = prefs.getBoolean(KEY_NOTIFICATION_ACTIVITIES_ENABLED, true),
                liveUpdates = prefs.getBoolean(KEY_NOTIFICATION_LIVE_UPDATES_ENABLED, true),
                progress = prefs.getBoolean(KEY_NOTIFICATION_PROGRESS_ENABLED, true),
                navigation = prefs.getBoolean(KEY_NOTIFICATION_NAVIGATION_ENABLED, true),
                calls = prefs.getBoolean(KEY_NOTIFICATION_CALLS_ENABLED, true),
                timers = prefs.getBoolean(KEY_NOTIFICATION_TIMERS_ENABLED, true),
                screenRecording = prefs.getBoolean(KEY_NOTIFICATION_SCREEN_RECORDING_ENABLED, true),
                messages = prefs.getBoolean(KEY_NOTIFICATION_MESSAGES_ENABLED, false),
                batteryCharging = prefs.getBoolean(KEY_NOTIFICATION_BATTERY_CHARGING_ENABLED, true),
                batteryLow = prefs.getBoolean(KEY_NOTIFICATION_BATTERY_LOW_ENABLED, true),
                soundMode = prefs.getBoolean(KEY_NOTIFICATION_SOUND_MODE_ENABLED, true),
                dnd = prefs.getBoolean(KEY_NOTIFICATION_DND_ENABLED, true),
                bluetooth = prefs.getBoolean(KEY_NOTIFICATION_BLUETOOTH_ENABLED, true),
                audioOutput = prefs.getBoolean(KEY_NOTIFICATION_AUDIO_OUTPUT_ENABLED, true),
                systemStatus = prefs.getBoolean(KEY_NOTIFICATION_SYSTEM_STATUS_ENABLED, true),
                chargeLimitAlert = prefs.getBoolean(KEY_NOTIFICATION_CHARGE_LIMIT_ALERT_ENABLED, false),
                chargeLimitPercent = prefs.getInt(KEY_NOTIFICATION_CHARGE_LIMIT_PERCENT, 80).coerceIn(50, 100),
                lowBatteryThresholdPercent = prefs.getInt(KEY_NOTIFICATION_LOW_BATTERY_THRESHOLD_PERCENT, 15).coerceIn(10, 30),
                permanentCharging = prefs.getBoolean(KEY_PERMANENT_CHARGING, false),
                permanentLowBattery = prefs.getBoolean(KEY_PERMANENT_LOW_BATTERY, false),
                permanentSoundMode = prefs.getBoolean(KEY_PERMANENT_SOUND_MODE, false),
                permanentDnd = prefs.getBoolean(KEY_PERMANENT_DND, false),
                permanentBluetooth = prefs.getBoolean(KEY_PERMANENT_BLUETOOTH, false),
                permanentAudioOutput = prefs.getBoolean(KEY_PERMANENT_AUDIO_OUTPUT, false),
                permanentSystemStatus = prefs.getBoolean(KEY_PERMANENT_SYSTEM_STATUS, false),
                autoExpandLiveUpdates = prefs.getAlertMode(KEY_AUTO_EXPAND_LIVE_UPDATES, AutoAlertMode.ANNOUNCE),
                autoExpandLiveUpdatesOnChange = prefs.getAlertMode(KEY_AUTO_EXPAND_LIVE_UPDATES_ON_CHANGE, AutoAlertMode.OFF),
                autoExpandProgress = prefs.getAlertMode(KEY_AUTO_EXPAND_PROGRESS),
                autoExpandNavigation = prefs.getAlertMode(KEY_AUTO_EXPAND_NAVIGATION),
                autoExpandCalls = prefs.getAlertMode(KEY_AUTO_EXPAND_CALLS),
                autoExpandTimers = prefs.getAlertMode(KEY_AUTO_EXPAND_TIMERS),
                autoExpandScreenRecording = prefs.getAlertMode(KEY_AUTO_EXPAND_SCREEN_RECORDING),
                autoExpandMessages = prefs.getAlertMode(KEY_AUTO_EXPAND_MESSAGES, AutoAlertMode.ANNOUNCE),
                autoExpandCharging = prefs.getAlertMode(KEY_AUTO_EXPAND_CHARGING),
                autoExpandLowBattery = prefs.getAlertMode(KEY_AUTO_EXPAND_LOW_BATTERY),
                autoExpandChargeLimit = prefs.getAlertMode(KEY_AUTO_EXPAND_CHARGE_LIMIT),
                autoExpandSoundMode = prefs.getAlertMode(KEY_AUTO_EXPAND_SOUND_MODE),
                autoExpandDnd = prefs.getAlertMode(KEY_AUTO_EXPAND_DND),
                autoExpandBluetooth = prefs.getAlertMode(KEY_AUTO_EXPAND_BLUETOOTH),
                autoExpandAudioOutput = prefs.getAlertMode(KEY_AUTO_EXPAND_AUDIO_OUTPUT),
                autoExpandSystemStatus = prefs.getAlertMode(KEY_AUTO_EXPAND_SYSTEM_STATUS),
                turnDistanceMeters = prefs.getInt("glance_turnDistanceMeters", 0),
                alarmWindowHours = prefs.getInt("glance_alarmWindowHours", 0),
                calendarWindowMinutes = prefs.getInt("glance_calendarWindowMinutes", 0),
                calendarAllDay = prefs.getBoolean("glance_calendarAllDay", false),
                alarmRemaining = prefs.getBoolean("glance_alarmRemaining", false),
                codeTimeoutSeconds = prefs.getInt("glance_codeTimeout", 60).coerceIn(15, 120),
                weakSignal = prefs.getBoolean("glance_weakSignal", false),
                wifiAnnouncements = prefs.getBoolean("glance_wifiAnnouncements", false),
                pinnedClock = prefs.getBoolean("glance_pinnedClock", false),
                pinnedBattery = prefs.getBoolean("glance_pinnedBattery", false),
                pinnedBatteryLowOnly = prefs.getBoolean("glance_pinnedBatteryLowOnly", false),
                lockIndicator = prefs.getBoolean("glance_lockIndicator", false),
                verificationCodes = prefs.getBoolean("glance_verificationCodes", false),
                hotspotUsage = prefs.getBoolean("glance_hotspotUsage", false),
                notificationHub = prefs.getBoolean("glance_notificationHub", false),
                stillWhenIdle = prefs.getBoolean("glance_stillWhenIdle", false),
                progressOutline = prefs.getBoolean(KEY_NOTIFICATION_PROGRESS_OUTLINE_ENABLED, true),
                hideStatusBarLiveUpdates = prefs.getBoolean(KEY_NOTIFICATION_HIDE_STATUS_BAR_LIVE_UPDATES, false),
                minimizeStatusBarLiveUpdates = prefs.getBoolean(KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES, false),
                minimizeStatusBarLiveUpdatesOnlyWhenUnlocked = prefs.getBoolean(
                    KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES_ONLY_WHEN_UNLOCKED,
                    false,
                ),
                useAppColorForIcons = prefs.getBoolean(KEY_NOTIFICATION_USE_APP_COLOR_FOR_ICONS, false),
                ambientGlow = prefs.getBoolean(KEY_NOTIFICATION_AMBIENT_GLOW, true),
                buttonStyle = OverlayPreferences.PlaybackControlsStyle(
                    skipBackground = prefs.getBoolean(
                        KEY_ACTIVITY_BUTTON_BACKGROUND,
                        NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.skipBackground,
                    ),
                    cornerRadiusDp = prefs.getFloat(
                        KEY_ACTIVITY_BUTTON_CORNER_RADIUS,
                        NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.cornerRadiusDp,
                    ).coerceIn(0f, 32f),
                    material3ButtonGroup = prefs.getBoolean(
                        KEY_ACTIVITY_BUTTON_M3_GROUP,
                        NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.material3ButtonGroup,
                    ),
                    buttonColorMode = run {
                        val storedColorMode = prefs.getString(KEY_ACTIVITY_BUTTON_COLOR_MODE, null)
                        OverlayPreferences.ButtonColorMode.entries.firstOrNull { it.name == storedColorMode }
                    } ?: NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.buttonColorMode,
                ),
                alwaysShowSecondaryInfoIds = prefs.getStringSet(KEY_ACTIVITY_ALWAYS_SHOW_SECONDARY_INFO_IDS, emptySet())
                    ?.filter(String::isNotBlank)
                    ?.toSet()
                    ?: emptySet(),
                collapseRightWingIds = prefs.getStringSet(KEY_ACTIVITY_COLLAPSE_RIGHT_WING_IDS, emptySet())
                    ?.filter(String::isNotBlank)
                    ?.toSet()
                    ?: emptySet(),
            )
            isNotificationActivitySettingsInitialized = true
            NotificationActivityState.configure(_notificationActivitySettingsFlow.value)
        }
        return _notificationActivitySettingsFlow.value
    }

    fun setNotificationActivitySettings(
        context: Context,
        prefs: SharedPreferences,
        settings: NotificationActivitySettings,
    ) {
        PrefsBatcher.write(prefs) {
            putBoolean(KEY_NOTIFICATION_ACTIVITIES_ENABLED, settings.enabled)
            putBoolean(KEY_NOTIFICATION_LIVE_UPDATES_ENABLED, settings.liveUpdates)
            putBoolean(KEY_NOTIFICATION_PROGRESS_ENABLED, settings.progress)
            putBoolean(KEY_NOTIFICATION_NAVIGATION_ENABLED, settings.navigation)
            putBoolean(KEY_NOTIFICATION_CALLS_ENABLED, settings.calls)
            putBoolean(KEY_NOTIFICATION_TIMERS_ENABLED, settings.timers)
            putBoolean(KEY_NOTIFICATION_SCREEN_RECORDING_ENABLED, settings.screenRecording)
            putBoolean(KEY_NOTIFICATION_MESSAGES_ENABLED, settings.messages)
            putBoolean(KEY_NOTIFICATION_BATTERY_CHARGING_ENABLED, settings.batteryCharging)
            putBoolean(KEY_NOTIFICATION_BATTERY_LOW_ENABLED, settings.batteryLow)
            putBoolean(KEY_NOTIFICATION_SOUND_MODE_ENABLED, settings.soundMode)
            putBoolean(KEY_NOTIFICATION_DND_ENABLED, settings.dnd)
            putBoolean(KEY_NOTIFICATION_BLUETOOTH_ENABLED, settings.bluetooth)
            putBoolean(KEY_NOTIFICATION_AUDIO_OUTPUT_ENABLED, settings.audioOutput)
            putBoolean(KEY_NOTIFICATION_SYSTEM_STATUS_ENABLED, settings.systemStatus)
            putBoolean(KEY_NOTIFICATION_CHARGE_LIMIT_ALERT_ENABLED, settings.chargeLimitAlert)
            putInt(KEY_NOTIFICATION_CHARGE_LIMIT_PERCENT, settings.chargeLimitPercent.coerceIn(50, 100))
            putInt(KEY_NOTIFICATION_LOW_BATTERY_THRESHOLD_PERCENT, settings.lowBatteryThresholdPercent.coerceIn(10, 30))
            putBoolean(KEY_PERMANENT_CHARGING, settings.permanentCharging)
            putBoolean(KEY_PERMANENT_LOW_BATTERY, settings.permanentLowBattery)
            putBoolean(KEY_PERMANENT_SOUND_MODE, settings.permanentSoundMode)
            putBoolean(KEY_PERMANENT_DND, settings.permanentDnd)
            putBoolean(KEY_PERMANENT_BLUETOOTH, settings.permanentBluetooth)
            putBoolean(KEY_PERMANENT_AUDIO_OUTPUT, settings.permanentAudioOutput)
            putBoolean(KEY_PERMANENT_SYSTEM_STATUS, settings.permanentSystemStatus)
            putAlertMode(KEY_AUTO_EXPAND_LIVE_UPDATES, settings.autoExpandLiveUpdates)
            putAlertMode(KEY_AUTO_EXPAND_LIVE_UPDATES_ON_CHANGE, settings.autoExpandLiveUpdatesOnChange)
            putAlertMode(KEY_AUTO_EXPAND_PROGRESS, settings.autoExpandProgress)
            putAlertMode(KEY_AUTO_EXPAND_NAVIGATION, settings.autoExpandNavigation)
            putAlertMode(KEY_AUTO_EXPAND_CALLS, settings.autoExpandCalls)
            putAlertMode(KEY_AUTO_EXPAND_TIMERS, settings.autoExpandTimers)
            putAlertMode(KEY_AUTO_EXPAND_SCREEN_RECORDING, settings.autoExpandScreenRecording)
            putAlertMode(KEY_AUTO_EXPAND_MESSAGES, settings.autoExpandMessages)
            putAlertMode(KEY_AUTO_EXPAND_CHARGING, settings.autoExpandCharging)
            putAlertMode(KEY_AUTO_EXPAND_LOW_BATTERY, settings.autoExpandLowBattery)
            putAlertMode(KEY_AUTO_EXPAND_CHARGE_LIMIT, settings.autoExpandChargeLimit)
            putAlertMode(KEY_AUTO_EXPAND_SOUND_MODE, settings.autoExpandSoundMode)
            putAlertMode(KEY_AUTO_EXPAND_DND, settings.autoExpandDnd)
            putAlertMode(KEY_AUTO_EXPAND_BLUETOOTH, settings.autoExpandBluetooth)
            putAlertMode(KEY_AUTO_EXPAND_AUDIO_OUTPUT, settings.autoExpandAudioOutput)
            putAlertMode(KEY_AUTO_EXPAND_SYSTEM_STATUS, settings.autoExpandSystemStatus)
            putInt("glance_turnDistanceMeters", settings.turnDistanceMeters)
            putInt("glance_alarmWindowHours", settings.alarmWindowHours)
            putInt("glance_calendarWindowMinutes", settings.calendarWindowMinutes)
            putBoolean("glance_calendarAllDay", settings.calendarAllDay)
            putBoolean("glance_alarmRemaining", settings.alarmRemaining)
            putInt("glance_codeTimeout", settings.codeTimeoutSeconds)
            putBoolean("glance_weakSignal", settings.weakSignal)
            putBoolean("glance_wifiAnnouncements", settings.wifiAnnouncements)
            putBoolean("glance_pinnedClock", settings.pinnedClock)
            putBoolean("glance_pinnedBattery", settings.pinnedBattery)
            putBoolean("glance_pinnedBatteryLowOnly", settings.pinnedBatteryLowOnly)
            putBoolean("glance_lockIndicator", settings.lockIndicator)
            putBoolean("glance_verificationCodes", settings.verificationCodes)
            putBoolean("glance_hotspotUsage", settings.hotspotUsage)
            putBoolean("glance_notificationHub", settings.notificationHub)
            putBoolean("glance_stillWhenIdle", settings.stillWhenIdle)
            putBoolean(KEY_NOTIFICATION_PROGRESS_OUTLINE_ENABLED, settings.progressOutline)
            putBoolean(KEY_NOTIFICATION_HIDE_STATUS_BAR_LIVE_UPDATES, settings.hideStatusBarLiveUpdates)
            putBoolean(KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES, settings.minimizeStatusBarLiveUpdates)
            putBoolean(
                KEY_NOTIFICATION_MINIMIZE_STATUS_BAR_LIVE_UPDATES_ONLY_WHEN_UNLOCKED,
                settings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
            )
            putBoolean(KEY_NOTIFICATION_USE_APP_COLOR_FOR_ICONS, settings.useAppColorForIcons)
            putBoolean(KEY_NOTIFICATION_AMBIENT_GLOW, settings.ambientGlow)
            putBoolean(KEY_ACTIVITY_BUTTON_BACKGROUND, settings.buttonStyle.skipBackground)
            putFloat(KEY_ACTIVITY_BUTTON_CORNER_RADIUS, settings.buttonStyle.cornerRadiusDp.coerceIn(0f, 32f))
            putBoolean(KEY_ACTIVITY_BUTTON_M3_GROUP, settings.buttonStyle.material3ButtonGroup)
            putString(KEY_ACTIVITY_BUTTON_COLOR_MODE, settings.buttonStyle.buttonColorMode.name)
            putStringSet(KEY_ACTIVITY_ALWAYS_SHOW_SECONDARY_INFO_IDS, HashSet(settings.alwaysShowSecondaryInfoIds))
            putStringSet(KEY_ACTIVITY_COLLAPSE_RIGHT_WING_IDS, HashSet(settings.collapseRightWingIds))
        }
        _notificationActivitySettingsFlow.value = settings
        isNotificationActivitySettingsInitialized = true
        NotificationActivityState.configure(settings)
        SystemEventManager.syncDoNotDisturbState(context)
        SystemEventManager.syncSystemStatusStates(context)
        if (settings.permanentBluetooth) {
            SystemEventManager.syncConnectedBluetoothDevices(context)
        }
    }

    private fun ensureAppBlacklistInitialized(prefs: SharedPreferences) {
        if (!isAppBlacklistInitialized) {
            _appBlacklistEnabledFlow.value = prefs.getBoolean(KEY_APP_BLACKLIST_ENABLED, true)
            _blacklistedPackagesFlow.value = prefs.getStringSet(KEY_APP_BLACKLIST, emptySet())?.toSet() ?: emptySet()
            isAppBlacklistInitialized = true
        }
    }

    fun isAppBlacklistEnabled(prefs: SharedPreferences): Boolean {
        ensureAppBlacklistInitialized(prefs)
        return _appBlacklistEnabledFlow.value
    }

    fun setAppBlacklistEnabled(prefs: SharedPreferences, enabled: Boolean) {
        ensureAppBlacklistInitialized(prefs)
        PrefsBatcher.write(prefs) { putBoolean(KEY_APP_BLACKLIST_ENABLED, enabled) }
        _appBlacklistEnabledFlow.value = enabled
    }

    fun getBlacklistedPackages(prefs: SharedPreferences): Set<String> {
        ensureAppBlacklistInitialized(prefs)
        return _blacklistedPackagesFlow.value
    }

    fun setBlacklistedPackages(context: Context, prefs: SharedPreferences, packages: Set<String>) {
        ensureAppBlacklistInitialized(prefs)
        val filtered = packages.filter { it.isNotBlank() && it != context.packageName }.toSet()
        PrefsBatcher.write(prefs) { putStringSet(KEY_APP_BLACKLIST, HashSet(filtered)) }
        _blacklistedPackagesFlow.value = filtered
    }

    fun addBlacklistedPackage(context: Context, prefs: SharedPreferences, packageName: String) {
        if (packageName.isBlank() || packageName == context.packageName) return
        ensureAppBlacklistInitialized(prefs)
        setBlacklistedPackages(context, prefs, _blacklistedPackagesFlow.value + packageName)
    }

    fun removeBlacklistedPackage(context: Context, prefs: SharedPreferences, packageName: String) {
        ensureAppBlacklistInitialized(prefs)
        setBlacklistedPackages(context, prefs, _blacklistedPackagesFlow.value - packageName)
    }

    fun toggleBlacklistedPackage(context: Context, prefs: SharedPreferences, packageName: String) {
        if (packageName.isBlank() || packageName == context.packageName) return
        ensureAppBlacklistInitialized(prefs)
        if (_blacklistedPackagesFlow.value.contains(packageName)) {
            removeBlacklistedPackage(context, prefs, packageName)
        } else {
            addBlacklistedPackage(context, prefs, packageName)
        }
    }

    fun clearBlacklistedPackages(context: Context, prefs: SharedPreferences) {
        setBlacklistedPackages(context, prefs, emptySet())
    }

    fun getIslandPriorityOrder(prefs: SharedPreferences): List<IslandPriorityItem> {
        if (!isIslandPriorityOrderInitialized) {
            val raw = prefs.getString(KEY_ISLAND_PRIORITY_ORDER, null)
            val parsed = raw?.split(",")
                ?.mapNotNull(IslandPriorityItem::fromName)
                .orEmpty()
            _islandPriorityOrderFlow.value = normalizeIslandPriorityOrder(parsed)
            isIslandPriorityOrderInitialized = true
        }
        return _islandPriorityOrderFlow.value
    }

    fun setIslandPriorityOrder(prefs: SharedPreferences, order: List<IslandPriorityItem>) {
        val normalized = normalizeIslandPriorityOrder(order)
        PrefsBatcher.write(prefs) { putString(KEY_ISLAND_PRIORITY_ORDER, normalized.joinToString(",") { it.name }) }
        _islandPriorityOrderFlow.value = normalized
        isIslandPriorityOrderInitialized = true
    }
}
