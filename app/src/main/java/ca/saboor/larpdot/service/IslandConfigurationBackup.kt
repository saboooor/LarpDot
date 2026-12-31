package ca.saboor.larpdot.service

import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.IslandCutoutMode
import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.internal.Streams
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.ui.overlay.DEFAULT_ISLAND_PRIORITY_ORDER
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity
import ca.saboor.larpdot.ui.overlay.normalizeIslandPriorityOrder

data class IslandBackupConfig(
    val islandOutlineMode: OverlayPreferences.IslandOutlineMode = OverlayPreferences.IslandOutlineMode.DYNAMIC,
    val tintIslandOutline: Boolean = true,
    val dodgeStatusBarIcons: Boolean = true,
    val hideRightStatusBarIcons: Boolean = false,
    val hideRightStatusBarIconOrder: List<StatusBarHideableIcon> = DEFAULT_STATUS_BAR_ICON_ORDER,
    val hideRightStatusBarIconEnabledIds: Set<String> = DEFAULT_STATUS_BAR_ICON_ENABLED_IDS,
    val smallerBubblesMode: OverlayPreferences.SmallerBubblesMode = OverlayPreferences.SmallerBubblesMode.OFF,
    val islandSpacingDp: Float = OverlayPreferences.DEFAULT_ISLAND_SPACING_DP,
    val minimizedMaxWidthPercent: Float = 72f,
    val textSizePercent: Float = OverlayPreferences.DEFAULT_TEXT_SIZE_PERCENT,
    val islandCutoutMode: IslandCutoutMode = IslandCutoutMode.AUTO,
    val attachSecondaryBubbles: Boolean = false,
    val compactCornerRadius: Float = 18f,
    val notchUpperCornerRadius: Float = OverlayPreferences.DEFAULT_NOTCH_UPPER_CORNER_RADIUS,
    val notchLowerCornerRadius: Float = OverlayPreferences.DEFAULT_NOTCH_LOWER_CORNER_RADIUS,
    val islandCornerRadius: Float = OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS,
    val islandSquircleEnabled: Boolean = true,
    val islandBackgroundColorRgb: Int = 0x000000,
    val islandBackgroundColorMaterialYou: Boolean = false,
    val musicExpandedBackground: OverlayPreferences.MusicExpandedBackground =
        OverlayPreferences.MusicExpandedBackground(),
    val activityExpandedBackgroundColor: OverlayPreferences.IslandBackgroundColorSetting =
        OverlayPreferences.IslandBackgroundColorSetting(),
    val flashlightExpandedBackgroundColor: OverlayPreferences.IslandBackgroundColorSetting =
        OverlayPreferences.IslandBackgroundColorSetting(),
    val expandedBackgroundOpacity: Float = 1f,
    val backdropBlurMode: OverlayPreferences.BackdropBlurMode = OverlayPreferences.BackdropBlurMode.OFF,
    val backdropBlurRadius: Float = 28f,
    val cameraCoverStyle: OverlayPreferences.CameraCoverStyle = OverlayPreferences.CameraCoverStyle.GRADIENT,
    val cameraCoverGradientEnd: Float = OverlayPreferences.DEFAULT_CAMERA_COVER_GRADIENT_END,
    val cameraCoverSoftness: Float = OverlayPreferences.DEFAULT_CAMERA_COVER_SOFTNESS,
    val minimizedAlbumArtStyle: OverlayPreferences.AlbumArtStyle = OverlayPreferences.AlbumArtStyle.NESTED,
    val minimizedAlbumArtShape: OverlayPreferences.NestedAlbumArtShape = OverlayPreferences.NestedAlbumArtShape.CIRCLE,
    val minimizedAlbumArtRotation: Float = 0f,
    val showExpandedAlbumArt: Boolean = true,
    val expandedAlbumArtShape: OverlayPreferences.NestedAlbumArtShape = OverlayPreferences.NestedAlbumArtShape.ROUNDED_SQUARE,
    val expandedAlbumArtRotation: Float = 0f,
    val audioOutputStyle: OverlayPreferences.AudioOutputStyle = OverlayPreferences.AudioOutputStyle.CHIP,
    val expandedAudioOutputPosition: OverlayPreferences.ExpandedAudioOutputPosition = OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST,
    val audioOutputBackground: Boolean = true,
    val bpmChipBackground: Boolean = true,
    val expandedPlayerWidthFraction: Float = 1f,
    val expandedArtworkPosition: OverlayPreferences.ExpandedArtworkPosition = OverlayPreferences.ExpandedArtworkPosition.BESIDE,
    val expandedAppActionsPosition: OverlayPreferences.ExpandedAppActionsPosition = OverlayPreferences.ExpandedAppActionsPosition.BESIDE_PROGRESS,
    val expandedArtworkSize: OverlayPreferences.ExpandedArtworkSize = OverlayPreferences.ExpandedArtworkSize.SMALL,
    val expandedPlayPausePosition: OverlayPreferences.ExpandedPlayPausePosition = OverlayPreferences.ExpandedPlayPausePosition.AUTO,
    val expandedSkipPosition: OverlayPreferences.ExpandedSkipPosition = OverlayPreferences.ExpandedSkipPosition.AUTO,
    val expandedBpmPosition: OverlayPreferences.ExpandedBpmPosition = OverlayPreferences.ExpandedBpmPosition.TOP_RIGHT,
    val expandedTrackTextSize: OverlayPreferences.ExpandedTrackTextSize = OverlayPreferences.ExpandedTrackTextSize.LARGE,
    val expandedVisualizerStyle: OverlayPreferences.ExpandedVisualizerStyle = OverlayPreferences.ExpandedVisualizerStyle.ROUNDED,
    val expandedVisualizerPosition: OverlayPreferences.ExpandedVisualizerPosition = OverlayPreferences.ExpandedVisualizerPosition.HEADER,
    val showProgressSquiggles: Boolean = true,
    val progressBarColorMode: OverlayPreferences.MusicColorMode = OverlayPreferences.MusicColorMode.WHITE,
    val progressTimestampPlacement: OverlayPreferences.ProgressTimestampPlacement =
        OverlayPreferences.ProgressTimestampPlacement.HIDDEN,
    val playbackPlayPauseBg: Boolean = true,
    val playbackSkipBg: Boolean = false,
    val playbackCornerRadiusDp: Float = 22f,
    val playbackM3ButtonGroup: Boolean = false,
    val playPauseColorMode: OverlayPreferences.MusicColorMode = OverlayPreferences.MusicColorMode.WHITE,
    val trackInfoShowTitle: Boolean = true,
    val trackInfoShowArtist: Boolean = true,
    val trackInfoShowAlbum: Boolean = false,
    val trackInfoAlbumBesideArtist: Boolean = false,
    val trackTitleColorMode: OverlayPreferences.MusicColorMode = OverlayPreferences.MusicColorMode.WHITE,
    val trackDetailsColorMode: OverlayPreferences.MusicColorMode = OverlayPreferences.MusicColorMode.WHITE,
    val visualizerColorMode: OverlayPreferences.MusicColorMode = OverlayPreferences.MusicColorMode.GRADIENT,
    val minimizedMusicLeftSide: OverlayPreferences.MinimizedMusicSideContent = OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART,
    val minimizedMusicRightSide: OverlayPreferences.MinimizedMusicSideContent = OverlayPreferences.MinimizedMusicSideContent.VISUALIZER,
    val showMinimizedProgressOutline: Boolean = true,
    val showExpandedProgressOutline: Boolean = true,
    val showMinimizedDominantGlow: Boolean = true,
    val showExpandedDominantGlow: Boolean = true,
    val expandedGlowLeft: Boolean = true,
    val expandedGlowRight: Boolean = true,
    val expandedGlowTop: Boolean = false,
    val expandedGlowBottom: Boolean = true,
    val minimizedBpmPulseEnabled: Boolean = true,
    val expandedBpmPulseEnabled: Boolean = true,
    val pulseAmount: Float = 1f,
    val pulseEntireIslandEnabled: Boolean = false,
    val waveformBandCount: Int = OverlayPreferences.DEFAULT_WAVEFORM_BAND_COUNT,
    val waveformBarWidth: Float = 2.5f,
    val waveformBarSpacing: Float = 1.5f,
    val minimizedFlashlightLeftSide: OverlayPreferences.MinimizedFlashlightSideContent = OverlayPreferences.MinimizedFlashlightSideContent.ICON,
    val minimizedFlashlightRightSide: OverlayPreferences.MinimizedFlashlightSideContent = OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS,
    val showExpandedFlashlightOutline: Boolean = true,
    val showFlashlightStepDots: Boolean = true,
    val flashlightBeamStyle: OverlayPreferences.FlashlightBeamStyle = OverlayPreferences.FlashlightBeamStyle.REGULAR,
    val flashlightOrientation: OverlayPreferences.FlashlightOrientation = OverlayPreferences.FlashlightOrientation.VERTICAL,
    val musicPauseTimeoutSeconds: Int = OverlayPreferences.DEFAULT_MUSIC_PAUSE_TIMEOUT_SECONDS,
    val musicQuickSeekSeconds: Int = OverlayPreferences.DEFAULT_MUSIC_QUICK_SEEK_SECONDS,
    val musicSecondaryBubbleSwipeControl: Boolean = false,
    val musicAlwaysShowSecondaryInfo: Boolean = false,
    val musicCollapseRightWing: Boolean = false,
    val flashlightAlwaysShowSecondaryInfo: Boolean = false,
    val flashlightCollapseRightWing: Boolean = false,
    val tapToExpand: Boolean = false,
    val hapticMode: OverlayPreferences.HapticMode = OverlayPreferences.HapticMode.ON,
    val expandedAutoCollapseSeconds: Int = OverlayPreferences.DEFAULT_EXPANDED_AUTO_COLLAPSE_SECONDS,
    val holdToExpandDurationMs: Int = OverlayPreferences.DEFAULT_HOLD_TO_EXPAND_DURATION_MS,
    val wideIdleSwipe: Boolean = false,
    val swipeDownSensitivity: SwipeDownSensitivity = SwipeDownSensitivity.BALANCED,
    val animationSpeed: OverlayPreferences.AnimationSpeed = OverlayPreferences.AnimationSpeed.AUTOMATIC,
    val hideWhenScreenOff: Boolean = true,
    val hideOnLockScreen: Boolean = false,
    val expandedIslandList: ExpandedIslandListMode = ExpandedIslandListMode.OFF,
    val fingerprintOpening: FingerprintOpening = FingerprintOpening(),
    val lockListLayout: ExpandedListLayout = ExpandedListLayout(),
    val ambientListLayout: ExpandedListLayout = ExpandedListLayout(),
    val hideInFullscreen: Boolean = false,
    val hideInLandscape: Boolean = false,
    val hideInDnd: Boolean = false,
    val hideInRelatedApp: Boolean = true,
    val breadcrumbsEnabled: Boolean = true,
    val breadcrumbOffsetXDp: Float = 0f,
    val breadcrumbOffsetYDp: Float = 0f,
    val rightSwipeFullShadeEnabled: Boolean = false,
    val wakeOnProximityBlackout: Boolean = false,
    val songChangeAlertMode: AutoAlertMode = AutoAlertMode.ANNOUNCE,
    val expandedShowTrackInfo: Boolean = true,
    val expandedShowProgress: Boolean = true,
    val expandedShowMainControls: Boolean = true,
    val expandedShowSkipPrevious: Boolean = true,
    val expandedShowPlayPause: Boolean = true,
    val expandedShowSkipNext: Boolean = true,
    val expandedShowAppActions: Boolean = true,
    val expandedShowVisualizer: Boolean = true,
    val expandedShowBpm: Boolean = true,
    val expandedShowPlaybackSpeed: Boolean = true,
    val expandedShowSessionSwitcher: Boolean = true,
    val expandedShowUpNext: Boolean = true,
    val visualizerPreviewFallback: Boolean = true,
    val visualizerBpmFallback: Boolean = true,
    val previewAudioSource: OverlayPreferences.PreviewAudioSource = OverlayPreferences.PreviewAudioSource.AUTO,
    val activitiesEnabled: Boolean = true,
    val activityLiveUpdates: Boolean = true,
    val activityProgress: Boolean = true,
    val activityNavigation: Boolean = true,
    val activityCalls: Boolean = true,
    val activityTimers: Boolean = true,
    val activityScreenRecording: Boolean = true,
    val activityMessages: Boolean = false,
    val activityBatteryCharging: Boolean = true,
    val activityBatteryLow: Boolean = true,
    val activitySoundMode: Boolean = true,
    val activityDnd: Boolean = true,
    val activityBluetooth: Boolean = true,
    val activityAudioOutput: Boolean = true,
    val activitySystemStatus: Boolean = true,
    val activityChargeLimitAlert: Boolean = false,
    val activityChargeLimitPercent: Int = 80,
    val activityLowBatteryThresholdPercent: Int = 15,
    val activityPermanentCharging: Boolean = false,
    val activityPermanentLowBattery: Boolean = false,
    val activityPermanentSoundMode: Boolean = false,
    val activityPermanentDnd: Boolean = false,
    val activityPermanentBluetooth: Boolean = false,
    val activityPermanentAudioOutput: Boolean = false,
    val activityPermanentSystemStatus: Boolean = false,
    val activityAutoExpandLiveUpdates: AutoAlertMode = AutoAlertMode.ANNOUNCE,
    val activityAutoExpandLiveUpdatesOnChange: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandProgress: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandNavigation: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandCalls: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandTimers: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandScreenRecording: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandMessages: AutoAlertMode = AutoAlertMode.ANNOUNCE,
    val activityAutoExpandCharging: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandLowBattery: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandChargeLimit: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandSoundMode: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandDnd: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandBluetooth: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandAudioOutput: AutoAlertMode = AutoAlertMode.OFF,
    val activityAutoExpandSystemStatus: AutoAlertMode = AutoAlertMode.OFF,
    val activityTurnDistanceMeters: Int = 0,
    val activityAlarmWindowHours: Int = 0,
    val activityCalendarWindowMinutes: Int = 0,
    val activityCalendarAllDay: Boolean = false,
    val activityAlarmRemaining: Boolean = false,
    val activityWeakSignal: Boolean = false,
    val activityWifiAnnouncements: Boolean = false,
    val activityHotspotUsage: Boolean = false,
    val activityStillWhenIdle: Boolean = false,
    val activityProgressOutline: Boolean = true,
    val activityMinimizeStatusBarLiveUpdates: Boolean = false,
    val activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked: Boolean = false,
    val activityUseAppColorForIcons: Boolean = false,
    val activityAmbientGlow: Boolean = true,
    val activityButtonBackground: Boolean = NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.skipBackground,
    val activityButtonCornerRadius: Float = NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.cornerRadiusDp,
    val activityButtonM3Group: Boolean = NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.material3ButtonGroup,
    val activityButtonColorMode: OverlayPreferences.ButtonColorMode = NotificationActivitySettings.DEFAULT_ACTIVITY_BUTTON_STYLE.buttonColorMode,
    val activityAlwaysShowSecondaryInfoIds: Set<String> = emptySet(),
    val activityCollapseRightWingIds: Set<String> = emptySet(),
    val islandPriorityOrder: List<IslandPriorityItem> = DEFAULT_ISLAND_PRIORITY_ORDER,
    val expandedListPriorityOrder: List<IslandPriorityItem> = DEFAULT_ISLAND_PRIORITY_ORDER,
    val cutoutManualEnabled: Boolean? = null,
    val cutoutOffsetX: Float? = null,
    val cutoutOffsetY: Float? = null,
    val cutoutDiameterDp: Float? = null,
    val cutoutProfiles: Map<String, OverlayPreferences.CutoutConfig>? = null,
    val appBlacklistEnabled: Boolean? = null,
    val blacklistedPackages: Set<String>? = null,
    val mutedNotificationChannels: Set<String>? = null,
    val customIslandsJson: String? = null,
    val automationIntentsEnabled: Boolean = false,
    val expandedShowSyncedLyrics: Boolean = false,
    val expandedLyricsPosition: OverlayPreferences.ExpandedLyricsPosition = OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER,
    val activityPinnedClock: Boolean = false,
    val activityPinnedBattery: Boolean = false,
    val activityPinnedBatteryLowOnly: Boolean = false,
    val activityLockIndicator: Boolean = false,
    val activityNetworkSpeed: Boolean = false,
    val activitySpeedTransfersOnly: Boolean = true,
    val activityWorldClockEnabled: Boolean = false,
    val activityWorldClockZone: String = "",
    val activityStorageThresholdPercent: Int = 0,
)

data class BackupRestoreSummary(
    val restoredCustomIslands: Int = 0,
    val restoredBlacklistedApps: Int = 0,
    val restoredMutedChannels: Int = 0,
    val restoredCutoutProfiles: Int = 0,
)

object IslandConfigurationBackup {
    private const val BACKUP_VERSION = 2

    private fun applyVisualAppearance(context: Context, config: IslandBackupConfig) {
        OverlayPreferences.setIslandOutlineMode(context, config.islandOutlineMode)
        OverlayPreferences.setTintIslandOutlineEnabled(context, config.tintIslandOutline)
        OverlayPreferences.setDodgeStatusBarIcons(context, config.dodgeStatusBarIcons)
        OverlayPreferences.setHideRightStatusBarIcons(context, config.hideRightStatusBarIcons)
        OverlayPreferences.setHideRightStatusBarIconOrder(context, config.hideRightStatusBarIconOrder)
        OverlayPreferences.setHideRightStatusBarIconEnabledIds(context, config.hideRightStatusBarIconEnabledIds)
        OverlayPreferences.setSmallerBubblesMode(context, config.smallerBubblesMode)
        OverlayPreferences.setIslandSpacingDp(context, config.islandSpacingDp)
        OverlayPreferences.setTextSizePercent(context, config.textSizePercent)
        OverlayPreferences.setIslandCutoutMode(context, config.islandCutoutMode)
        OverlayPreferences.setAttachSecondaryBubbles(context, config.attachSecondaryBubbles)
        OverlayPreferences.setCompactCornerRadius(context, config.compactCornerRadius)
        OverlayPreferences.setNotchUpperCornerRadius(context, config.notchUpperCornerRadius)
        OverlayPreferences.setNotchLowerCornerRadius(context, config.notchLowerCornerRadius)
        OverlayPreferences.setIslandCornerRadius(context, config.islandCornerRadius)
        OverlayPreferences.setIslandSquircleEnabled(context, config.islandSquircleEnabled)
        OverlayPreferences.setIslandBackgroundColorRgb(context, config.islandBackgroundColorRgb)
        OverlayPreferences.setIslandBackgroundColorMaterialYou(context, config.islandBackgroundColorMaterialYou)
        OverlayPreferences.setMusicExpandedBackground(context, config.musicExpandedBackground)
        OverlayPreferences.setActivityExpandedBackgroundColor(context, config.activityExpandedBackgroundColor)
        OverlayPreferences.setFlashlightExpandedBackgroundColor(context, config.flashlightExpandedBackgroundColor)
        OverlayPreferences.setExpandedBackgroundOpacity(context, config.expandedBackgroundOpacity)
        OverlayPreferences.setBackdropBlurMode(context, config.backdropBlurMode)
        OverlayPreferences.setBackdropBlurRadius(context, config.backdropBlurRadius)
        OverlayPreferences.setCameraCoverStyle(context, config.cameraCoverStyle)
        OverlayPreferences.setCameraCoverGradientEnd(context, config.cameraCoverGradientEnd)
        OverlayPreferences.setCameraCoverSoftness(context, config.cameraCoverSoftness)
        OverlayPreferences.setMinimizedAlbumArtStyle(context, config.minimizedAlbumArtStyle)
        OverlayPreferences.setMinimizedAlbumArtShape(context, config.minimizedAlbumArtShape)
        OverlayPreferences.setMinimizedAlbumArtRotation(context, config.minimizedAlbumArtRotation)
        OverlayPreferences.setShowExpandedAlbumArtEnabled(context, config.showExpandedAlbumArt)
        OverlayPreferences.setExpandedAlbumArtShape(context, config.expandedAlbumArtShape)
        OverlayPreferences.setExpandedAlbumArtRotation(context, config.expandedAlbumArtRotation)
        OverlayPreferences.setExpandedPlayerWidthFraction(context, config.expandedPlayerWidthFraction)
        OverlayPreferences.setExpandedArtworkPosition(context, config.expandedArtworkPosition)
        OverlayPreferences.setExpandedAppActionsPosition(context, config.expandedAppActionsPosition)
        OverlayPreferences.setAudioOutputStyle(context, config.audioOutputStyle)
        OverlayPreferences.setExpandedAudioOutputPosition(context, config.expandedAudioOutputPosition)
        OverlayPreferences.setAudioOutputBackgroundEnabled(context, config.audioOutputBackground)
        OverlayPreferences.setBpmChipBackgroundEnabled(context, config.bpmChipBackground)
        OverlayPreferences.setExpandedArtworkSize(context, config.expandedArtworkSize)
        OverlayPreferences.setExpandedPlayPausePosition(context, config.expandedPlayPausePosition)
        OverlayPreferences.setExpandedSkipPosition(context, config.expandedSkipPosition)
        OverlayPreferences.setExpandedBpmPosition(context, config.expandedBpmPosition)
        OverlayPreferences.setExpandedLyricsPosition(context, config.expandedLyricsPosition)
        OverlayPreferences.setExpandedTrackTextSize(context, config.expandedTrackTextSize)
        OverlayPreferences.setExpandedVisualizerStyle(context, config.expandedVisualizerStyle)
        OverlayPreferences.setExpandedVisualizerPosition(context, config.expandedVisualizerPosition)
        OverlayPreferences.setShowProgressSquigglesEnabled(context, config.showProgressSquiggles)
        OverlayPreferences.setProgressBarColorMode(context, config.progressBarColorMode)
        OverlayPreferences.setPlayPauseColorMode(context, config.playPauseColorMode)
        OverlayPreferences.setVisualizerColorMode(context, config.visualizerColorMode)
        OverlayPreferences.setProgressTimestampPlacement(context, config.progressTimestampPlacement)
        OverlayPreferences.setPlaybackControlsStyle(
            context,
            OverlayPreferences.PlaybackControlsStyle(
                playPauseBackground = config.playbackPlayPauseBg,
                skipBackground = config.playbackSkipBg,
                cornerRadiusDp = config.playbackCornerRadiusDp,
                material3ButtonGroup = config.playbackM3ButtonGroup,
                playPauseAccentColor = config.playPauseColorMode == OverlayPreferences.MusicColorMode.SOLID,
            ),
        )
        OverlayPreferences.setTrackInfoStyle(
            context,
            OverlayPreferences.TrackInfoStyle(
                showTitle = config.trackInfoShowTitle,
                showArtist = config.trackInfoShowArtist,
                showAlbum = config.trackInfoShowAlbum,
                albumBesideArtist = config.trackInfoAlbumBesideArtist,
                titleColorMode = config.trackTitleColorMode,
                detailsColorMode = config.trackDetailsColorMode,
            ),
        )
        OverlayPreferences.setMinimizedMusicLeftSide(context, config.minimizedMusicLeftSide)
        OverlayPreferences.setMinimizedMusicRightSide(context, config.minimizedMusicRightSide)
        OverlayPreferences.setShowMinimizedProgressOutlineEnabled(context, config.showMinimizedProgressOutline)
        OverlayPreferences.setShowExpandedProgressOutlineEnabled(context, config.showExpandedProgressOutline)
        OverlayPreferences.setShowMinimizedDominantColorGlowEnabled(context, config.showMinimizedDominantGlow)
        OverlayPreferences.setShowExpandedDominantColorGlowEnabled(context, config.showExpandedDominantGlow)
        OverlayPreferences.setExpandedGlowSides(
            context,
            OverlayPreferences.ExpandedGlowSides(
                left = config.expandedGlowLeft,
                right = config.expandedGlowRight,
                top = config.expandedGlowTop,
                bottom = config.expandedGlowBottom,
            ),
        )
        OverlayPreferences.setMinimizedBpmPulseEnabled(context, config.minimizedBpmPulseEnabled)
        OverlayPreferences.setExpandedBpmPulseEnabled(context, config.expandedBpmPulseEnabled)
        OverlayPreferences.setPulseAmount(context, config.pulseAmount)
        OverlayPreferences.setPulseEntireIslandEnabled(context, config.pulseEntireIslandEnabled)
        OverlayPreferences.setWaveformBandCount(context, config.waveformBandCount)
        OverlayPreferences.setWaveformBarWidth(context, config.waveformBarWidth)
        OverlayPreferences.setWaveformBarSpacing(context, config.waveformBarSpacing)
        OverlayPreferences.setMinimizedFlashlightLeftSide(context, config.minimizedFlashlightLeftSide)
        OverlayPreferences.setMinimizedFlashlightRightSide(context, config.minimizedFlashlightRightSide)
        OverlayPreferences.setShowExpandedFlashlightOutlineEnabled(context, config.showExpandedFlashlightOutline)
        OverlayPreferences.setShowFlashlightStepDotsEnabled(context, config.showFlashlightStepDots)
        OverlayPreferences.setFlashlightBeamStyle(context, config.flashlightBeamStyle)
        OverlayPreferences.setFlashlightOrientation(context, config.flashlightOrientation)
    }

    private val KNOWN_BACKUP_KEYS: Set<String> by lazy {
        // Presets, bundles and other documents also carry a version. Only an
        // actual setting identifies a backup, including older partial exports.
        JsonParser.parseString(toJson(IslandBackupConfig())).asJsonObject.keySet() - "version" + setOf(
            "visualizerMode", // Older backups selected one source. Use the automatic defaults.
            "expandedPlayerLayout",
            "expandedPlayerWidth",
            "progressBarAccentColor",
            "playbackPlayPauseAccent",
            "trackInfoTitleAccent",
            "flashlightExpandedStyle",
            "flashlightBeamBlur",
            "flashlightBeamAccentColor",
            "cutoutManualEnabled",
            "cutoutOffsetX",
            "cutoutOffsetY",
            "cutoutDiameterDp",
            "cutoutProfiles",
            "appBlacklistEnabled",
            "blacklistedPackages",
            "mutedNotificationChannels",
            "customIslands",
            "automationIntentsEnabled",
        )
    }

    fun toJson(config: IslandBackupConfig): String {
        val entries = buildList<Pair<String, String>> {
            add("version" to BACKUP_VERSION.toString())
            add("islandOutlineMode" to quote(config.islandOutlineMode.name))
            add("tintIslandOutline" to config.tintIslandOutline.toString())
            add("dodgeStatusBarIcons" to config.dodgeStatusBarIcons.toString())
            add("hideRightStatusBarIcons" to config.hideRightStatusBarIcons.toString())
            add("hideRightStatusBarIconOrder" to quote(config.hideRightStatusBarIconOrder.joinToString(",") { it.id }))
            add("hideRightStatusBarIconEnabledIds" to quote(config.hideRightStatusBarIconEnabledIds.joinToString(",")))
            add("smallerBubblesMode" to quote(config.smallerBubblesMode.name))
            add("islandSpacingDp" to config.islandSpacingDp.toString())
            add("minimizedMaxWidthPercent" to config.minimizedMaxWidthPercent.toString())
            add("textSizePercent" to config.textSizePercent.toString())
            add("islandCutoutMode" to quote(config.islandCutoutMode.name))
            add("attachSecondaryBubbles" to config.attachSecondaryBubbles.toString())
            add("compactCornerRadius" to config.compactCornerRadius.toString())
            add("notchUpperCornerRadius" to config.notchUpperCornerRadius.toString())
            add("notchLowerCornerRadius" to config.notchLowerCornerRadius.toString())
            add("islandCornerRadius" to config.islandCornerRadius.toString())
            add("islandSquircleEnabled" to config.islandSquircleEnabled.toString())
            add("islandBackgroundColorRgb" to (config.islandBackgroundColorRgb and 0xFFFFFF).toString())
            add("islandBackgroundColorMaterialYou" to config.islandBackgroundColorMaterialYou.toString())
            add("musicExpandedBackgroundColor" to quote(config.musicExpandedBackground.solidColor.serialize()))
            add("activityExpandedBackgroundColor" to quote(config.activityExpandedBackgroundColor.serialize()))
            add("flashlightExpandedBackgroundColor" to quote(config.flashlightExpandedBackgroundColor.serialize()))
            add("expandedBackgroundOpacity" to config.expandedBackgroundOpacity.toString())
            add("backdropBlurMode" to quote(config.backdropBlurMode.name))
            add("backdropBlurEnabled" to (config.backdropBlurMode != OverlayPreferences.BackdropBlurMode.OFF).toString())
            add("backdropBlurRadius" to config.backdropBlurRadius.toString())
            add("cameraCoverStyle" to quote(config.cameraCoverStyle.name))
            add("cameraCoverGradientEnd" to config.cameraCoverGradientEnd.toString())
            add("cameraCoverSoftness" to config.cameraCoverSoftness.toString())
            add("minimizedAlbumArtStyle" to quote(config.minimizedAlbumArtStyle.name))
            add("minimizedAlbumArtShape" to quote(config.minimizedAlbumArtShape.name))
            add("minimizedAlbumArtRotation" to config.minimizedAlbumArtRotation.toString())
            add("expandedAlbumArtStyle" to quote(config.musicExpandedBackground.artworkStyle.name))
            add("showExpandedAlbumArt" to config.showExpandedAlbumArt.toString())
            add("expandedAlbumArtShape" to quote(config.expandedAlbumArtShape.name))
            add("expandedAlbumArtRotation" to config.expandedAlbumArtRotation.toString())
            add("expandedPlayerWidthFraction" to config.expandedPlayerWidthFraction.toString())
            add("expandedArtworkPosition" to quote(config.expandedArtworkPosition.name))
            add("expandedAppActionsPosition" to quote(config.expandedAppActionsPosition.name))
            add("audioOutputStyle" to quote(config.audioOutputStyle.name))
            add("expandedAudioOutputPosition" to quote(config.expandedAudioOutputPosition.name))
            add("audioOutputBackground" to config.audioOutputBackground.toString())
            add("bpmChipBackground" to config.bpmChipBackground.toString())
            add("expandedArtworkSize" to quote(config.expandedArtworkSize.name))
            add("expandedPlayPausePosition" to quote(config.expandedPlayPausePosition.name))
            add("expandedSkipPosition" to quote(config.expandedSkipPosition.name))
            add("expandedBpmPosition" to quote(config.expandedBpmPosition.name))
            add("expandedLyricsPosition" to quote(config.expandedLyricsPosition.name))
            add("expandedTrackTextSize" to quote(config.expandedTrackTextSize.name))
            add("expandedVisualizerStyle" to quote(config.expandedVisualizerStyle.name))
            add("expandedVisualizerPosition" to quote(config.expandedVisualizerPosition.name))
            add("showProgressSquiggles" to config.showProgressSquiggles.toString())
            add("progressBarColorMode" to quote(config.progressBarColorMode.name))
            add("progressTimestampPlacement" to quote(config.progressTimestampPlacement.name))
            add("playbackPlayPauseBg" to config.playbackPlayPauseBg.toString())
            add("playbackSkipBg" to config.playbackSkipBg.toString())
            add("playbackCornerRadiusDp" to config.playbackCornerRadiusDp.toString())
            add("playbackM3ButtonGroup" to config.playbackM3ButtonGroup.toString())
            add("playPauseColorMode" to quote(config.playPauseColorMode.name))
            add("trackInfoShowTitle" to config.trackInfoShowTitle.toString())
            add("trackInfoShowArtist" to config.trackInfoShowArtist.toString())
            add("trackInfoShowAlbum" to config.trackInfoShowAlbum.toString())
            add("trackInfoAlbumBesideArtist" to config.trackInfoAlbumBesideArtist.toString())
            add("trackTitleColorMode" to quote(config.trackTitleColorMode.name))
            add("trackDetailsColorMode" to quote(config.trackDetailsColorMode.name))
            add("visualizerColorMode" to quote(config.visualizerColorMode.name))
            add("minimizedMusicLeftSide" to quote(config.minimizedMusicLeftSide.name))
            add("minimizedMusicRightSide" to quote(config.minimizedMusicRightSide.name))
            add("showMinimizedProgressOutline" to config.showMinimizedProgressOutline.toString())
            add("showExpandedProgressOutline" to config.showExpandedProgressOutline.toString())
            add("showMinimizedDominantGlow" to config.showMinimizedDominantGlow.toString())
            add("showExpandedDominantGlow" to config.showExpandedDominantGlow.toString())
            add("expandedGlowLeft" to config.expandedGlowLeft.toString())
            add("expandedGlowRight" to config.expandedGlowRight.toString())
            add("expandedGlowTop" to config.expandedGlowTop.toString())
            add("expandedGlowBottom" to config.expandedGlowBottom.toString())
            add("minimizedBpmPulseEnabled" to config.minimizedBpmPulseEnabled.toString())
            add("expandedBpmPulseEnabled" to config.expandedBpmPulseEnabled.toString())
            add("pulseAmount" to config.pulseAmount.toString())
            add("pulseEntireIslandEnabled" to config.pulseEntireIslandEnabled.toString())
            add("waveformBandCount" to config.waveformBandCount.toString())
            add("waveformBarWidth" to config.waveformBarWidth.toString())
            add("waveformBarSpacing" to config.waveformBarSpacing.toString())
            add("minimizedFlashlightLeftSide" to quote(config.minimizedFlashlightLeftSide.name))
            add("minimizedFlashlightRightSide" to quote(config.minimizedFlashlightRightSide.name))
            add("showExpandedFlashlightOutline" to config.showExpandedFlashlightOutline.toString())
            add("showFlashlightStepDots" to config.showFlashlightStepDots.toString())
            add("flashlightBeamStyle" to quote(config.flashlightBeamStyle.name))
            add("flashlightOrientation" to quote(config.flashlightOrientation.name))
            add("musicPauseTimeoutSeconds" to config.musicPauseTimeoutSeconds.toString())
            add("musicQuickSeekSeconds" to config.musicQuickSeekSeconds.toString())
            add("musicSecondaryBubbleSwipeControl" to config.musicSecondaryBubbleSwipeControl.toString())
            add("musicAlwaysShowSecondaryInfo" to config.musicAlwaysShowSecondaryInfo.toString())
            add("musicCollapseRightWing" to config.musicCollapseRightWing.toString())
            add("flashlightAlwaysShowSecondaryInfo" to config.flashlightAlwaysShowSecondaryInfo.toString())
            add("flashlightCollapseRightWing" to config.flashlightCollapseRightWing.toString())
            add("tapToExpand" to config.tapToExpand.toString())
            add("hapticMode" to quote(config.hapticMode.name))
            add("hapticsEnabled" to (config.hapticMode != OverlayPreferences.HapticMode.OFF).toString())
            add("expandedAutoCollapseSeconds" to config.expandedAutoCollapseSeconds.toString())
            add("holdToExpandDurationMs" to config.holdToExpandDurationMs.toString())
            add("wideIdleSwipe" to config.wideIdleSwipe.toString())
            add("swipeDownSensitivity" to quote(config.swipeDownSensitivity.name))
            add("animationSpeed" to quote(config.animationSpeed.name))
            add("hideWhenScreenOff" to config.hideWhenScreenOff.toString())
            add("hideOnLockScreen" to config.hideOnLockScreen.toString())
            add("expandedIslandList" to quote(config.expandedIslandList.name))
            add("listFingerprintOpening" to config.fingerprintOpening.enabled.toString())
            add("listFingerprintBottom" to config.fingerprintOpening.bottomPercent.toString())
            fun addLayout(prefix: String, layout: ExpandedListLayout) {
                add("${prefix}MaxCards" to layout.maxCards.toString())
                add("${prefix}TopPercent" to layout.topPercent.toString())
                add("${prefix}HorizontalPercent" to layout.horizontalPercent.toString())
                add("${prefix}WidthPercent" to layout.widthPercent.toString())
                add("${prefix}HeightPercent" to layout.heightPercent.toString())
                add("${prefix}AnchorBottom" to layout.anchorBottom.toString())
                add("${prefix}BottomPercent" to layout.bottomPercent.toString())
                add("${prefix}BlackWithOutline" to layout.blackWithOutline.toString())
            }
            addLayout("lockList", config.lockListLayout)
            addLayout("ambientList", config.ambientListLayout)
            add("hideInFullscreen" to config.hideInFullscreen.toString())
            add("hideInLandscape" to config.hideInLandscape.toString())
            add("hideInDnd" to config.hideInDnd.toString())
            add("hideInRelatedApp" to config.hideInRelatedApp.toString())
            add("breadcrumbsEnabled" to config.breadcrumbsEnabled.toString())
            add("breadcrumbOffsetXDp" to config.breadcrumbOffsetXDp.toString())
            add("breadcrumbOffsetYDp" to config.breadcrumbOffsetYDp.toString())
            add("rightSwipeFullShadeEnabled" to config.rightSwipeFullShadeEnabled.toString())
            add("wakeOnProximityBlackout" to config.wakeOnProximityBlackout.toString())
            add("songChangeAlertMode" to quote(config.songChangeAlertMode.name))
            add("showSongAnnouncement" to (config.songChangeAlertMode == AutoAlertMode.ANNOUNCE).toString())
            add("expandedShowTrackInfo" to config.expandedShowTrackInfo.toString())
            add("expandedShowProgress" to config.expandedShowProgress.toString())
            add("expandedShowMainControls" to config.expandedShowMainControls.toString())
            add("expandedShowSkipPrevious" to config.expandedShowSkipPrevious.toString())
            add("expandedShowPlayPause" to config.expandedShowPlayPause.toString())
            add("expandedShowSkipNext" to config.expandedShowSkipNext.toString())
            add("expandedShowAppActions" to config.expandedShowAppActions.toString())
            add("expandedShowVisualizer" to config.expandedShowVisualizer.toString())
            add("expandedShowBpm" to config.expandedShowBpm.toString())
            add("expandedShowPlaybackSpeed" to config.expandedShowPlaybackSpeed.toString())
            add("expandedShowSessionSwitcher" to config.expandedShowSessionSwitcher.toString())
            add("expandedShowUpNext" to config.expandedShowUpNext.toString())
            add("expandedShowSyncedLyrics" to config.expandedShowSyncedLyrics.toString())
            add("visualizerPreviewFallback" to config.visualizerPreviewFallback.toString())
            add("visualizerBpmFallback" to config.visualizerBpmFallback.toString())
            add("previewAudioSource" to quote(config.previewAudioSource.name))
            add("activitiesEnabled" to config.activitiesEnabled.toString())
            add("activityLiveUpdates" to config.activityLiveUpdates.toString())
            add("activityProgress" to config.activityProgress.toString())
            add("activityNavigation" to config.activityNavigation.toString())
            add("activityCalls" to config.activityCalls.toString())
            add("activityTimers" to config.activityTimers.toString())
            add("activityScreenRecording" to config.activityScreenRecording.toString())
            add("activityMessages" to config.activityMessages.toString())
            add("activityBatteryCharging" to config.activityBatteryCharging.toString())
            add("activityBatteryLow" to config.activityBatteryLow.toString())
            add("activitySoundMode" to config.activitySoundMode.toString())
            add("activityDnd" to config.activityDnd.toString())
            add("activityBluetooth" to config.activityBluetooth.toString())
            add("activityAudioOutput" to config.activityAudioOutput.toString())
            add("activitySystemStatus" to config.activitySystemStatus.toString())
            add("activityChargeLimitAlert" to config.activityChargeLimitAlert.toString())
            add("activityChargeLimitPercent" to config.activityChargeLimitPercent.toString())
            add("activityLowBatteryThresholdPercent" to config.activityLowBatteryThresholdPercent.toString())
            add("activityPermanentCharging" to config.activityPermanentCharging.toString())
            add("activityPermanentLowBattery" to config.activityPermanentLowBattery.toString())
            add("activityPermanentSoundMode" to config.activityPermanentSoundMode.toString())
            add("activityPermanentDnd" to config.activityPermanentDnd.toString())
            add("activityPermanentBluetooth" to config.activityPermanentBluetooth.toString())
            add("activityPermanentAudioOutput" to config.activityPermanentAudioOutput.toString())
            add("activityPermanentSystemStatus" to config.activityPermanentSystemStatus.toString())
            add("activityAutoExpandLiveUpdates" to quote(config.activityAutoExpandLiveUpdates.name))
            add("activityAutoExpandLiveUpdatesOnChange" to quote(config.activityAutoExpandLiveUpdatesOnChange.name))
            add("activityAutoExpandProgress" to quote(config.activityAutoExpandProgress.name))
            add("activityAutoExpandNavigation" to quote(config.activityAutoExpandNavigation.name))
            add("activityAutoExpandCalls" to quote(config.activityAutoExpandCalls.name))
            add("activityAutoExpandTimers" to quote(config.activityAutoExpandTimers.name))
            add("activityAutoExpandScreenRecording" to quote(config.activityAutoExpandScreenRecording.name))
            add("activityAutoExpandMessages" to quote(config.activityAutoExpandMessages.name))
            add("activityAutoExpandCharging" to quote(config.activityAutoExpandCharging.name))
            add("activityAutoExpandLowBattery" to quote(config.activityAutoExpandLowBattery.name))
            add("activityAutoExpandChargeLimit" to quote(config.activityAutoExpandChargeLimit.name))
            add("activityAutoExpandSoundMode" to quote(config.activityAutoExpandSoundMode.name))
            add("activityAutoExpandDnd" to quote(config.activityAutoExpandDnd.name))
            add("activityAutoExpandBluetooth" to quote(config.activityAutoExpandBluetooth.name))
            add("activityAutoExpandAudioOutput" to quote(config.activityAutoExpandAudioOutput.name))
            add("activityAutoExpandSystemStatus" to quote(config.activityAutoExpandSystemStatus.name))
            add("activityTurnDistanceMeters" to config.activityTurnDistanceMeters.toString())
            add("activityAlarmWindowHours" to config.activityAlarmWindowHours.toString())
            add("activityCalendarWindowMinutes" to config.activityCalendarWindowMinutes.toString())
            add("activityCalendarAllDay" to config.activityCalendarAllDay.toString())
            add("activityAlarmRemaining" to config.activityAlarmRemaining.toString())
            add("activityWeakSignal" to config.activityWeakSignal.toString())
            add("activityStorageThresholdPercent" to config.activityStorageThresholdPercent.toString())
            add("activityNetworkSpeed" to config.activityNetworkSpeed.toString())
            add("activitySpeedTransfersOnly" to config.activitySpeedTransfersOnly.toString())
            add("activityWifiAnnouncements" to config.activityWifiAnnouncements.toString())
            add("activityPinnedClock" to config.activityPinnedClock.toString())
            add("activityWorldClockEnabled" to config.activityWorldClockEnabled.toString())
            add("activityWorldClockZone" to quote(config.activityWorldClockZone))
            add("activityPinnedBattery" to config.activityPinnedBattery.toString())
            add("activityPinnedBatteryLowOnly" to config.activityPinnedBatteryLowOnly.toString())
            add("activityLockIndicator" to config.activityLockIndicator.toString())
            add("activityHotspotUsage" to config.activityHotspotUsage.toString())
            add("activityStillWhenIdle" to config.activityStillWhenIdle.toString())
            add("activityProgressOutline" to config.activityProgressOutline.toString())
            add("activityMinimizeStatusBarLiveUpdates" to config.activityMinimizeStatusBarLiveUpdates.toString())
            add("activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked" to config.activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked.toString())
            add("activityUseAppColorForIcons" to config.activityUseAppColorForIcons.toString())
            add("activityAmbientGlow" to config.activityAmbientGlow.toString())
            add("activityButtonBackground" to config.activityButtonBackground.toString())
            add("activityButtonCornerRadius" to config.activityButtonCornerRadius.toString())
            add("activityButtonM3Group" to config.activityButtonM3Group.toString())
            add("activityButtonColorMode" to quote(config.activityButtonColorMode.name))
            add("activityAlwaysShowSecondaryInfoIds" to quote(config.activityAlwaysShowSecondaryInfoIds.sorted().joinToString(",")))
            add("activityCollapseRightWingIds" to quote(config.activityCollapseRightWingIds.sorted().joinToString(",")))
            add("islandPriorityOrder" to quote(normalizeIslandPriorityOrder(config.islandPriorityOrder).joinToString(",") { it.name }))
            add("expandedListPriorityOrder" to quote(normalizeIslandPriorityOrder(config.expandedListPriorityOrder).joinToString(",") { it.name }))
            add("automationIntentsEnabled" to config.automationIntentsEnabled.toString())
            config.cutoutManualEnabled?.let { add("cutoutManualEnabled" to it.toString()) }
            config.cutoutOffsetX?.let { add("cutoutOffsetX" to it.toString()) }
            config.cutoutOffsetY?.let { add("cutoutOffsetY" to it.toString()) }
            config.cutoutDiameterDp?.let { add("cutoutDiameterDp" to it.toString()) }
            config.cutoutProfiles?.takeIf { it.isNotEmpty() }?.let {
                add("cutoutProfiles" to OverlayPreferences.encodeCutoutProfilesJson(it))
            }
            config.appBlacklistEnabled?.let { add("appBlacklistEnabled" to it.toString()) }
            config.blacklistedPackages?.let { pkgs ->
                add("blacklistedPackages" to JsonArray().apply { pkgs.sorted().forEach(::add) }.toString())
            }
            config.mutedNotificationChannels?.let { channels ->
                add("mutedNotificationChannels" to JsonArray().apply { channels.sorted().forEach(::add) }.toString())
            }
            config.customIslandsJson?.takeIf { it.isNotBlank() }?.let { rawIslands ->
                runCatching { JsonParser.parseString(rawIslands) }.getOrNull()?.takeIf { it.isJsonObject }?.let {
                    add("customIslands" to it.toString())
                }
            }
        }
        return entries.joinToString(
            separator = ",\n",
            prefix = "{\n",
            postfix = "\n}",
        ) { (key, value) -> "  \"$key\": $value" }
    }

    private class BackupFieldReader(private val fields: Map<String, String>) {
        operator fun get(key: String): String? = fields[key]
        fun bool(key: String, default: Boolean): Boolean = fields[key]?.toBooleanStrictOrNull() ?: default
        fun boolOrNull(key: String): Boolean? = fields[key]?.toBooleanStrictOrNull()
        fun int(key: String, default: Int, min: Int, max: Int): Int =
            (fields[key]?.toIntOrNull() ?: default).coerceIn(min, max)
        fun finiteFloat(key: String): Float? = fields[key]?.toFloatOrNull()?.takeIf(Float::isFinite)
        fun float(key: String, default: Float, min: Float, max: Float): Float =
            (finiteFloat(key) ?: default).coerceIn(min, max)
        fun csvSet(key: String, default: Set<String>): Set<String> = fields[key]
            ?.split(",")
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            ?: default
        fun musicColorMode(key: String, legacyKey: String, default: OverlayPreferences.MusicColorMode): OverlayPreferences.MusicColorMode =
            OverlayPreferences.MusicColorMode.fromName(fields[key])
                ?: fields[legacyKey]?.toBooleanStrictOrNull()?.let { OverlayPreferences.MusicColorMode.fromAccent(it) }
                ?: default
    }

    fun fromJson(raw: String): IslandBackupConfig? {
        val fields = parseBackupFields(raw) ?: return null
        if (fields.isEmpty()) return null
        val packages = fields["blacklistedPackages"]?.let { parseStringArrayField(it) ?: return null }
        if (packages?.any { !validPackageName(it) } == true) return null
        val channels = fields["mutedNotificationChannels"]?.let { rawChannels ->
            val entries = parseStringArrayField(rawChannels) ?: return null
            entries.mapTo(linkedSetOf()) { entry ->
                val (pkg, channel) = ActivityMuteStore.parseChannelKey(entry) ?: return null
                if (!validPackageName(pkg)) return null
                ActivityMuteStore.channelKey(pkg, channel)
            }
        }
        val r = BackupFieldReader(fields)
        val defaults = IslandBackupConfig()
        val worldClockZone = clockZone(r["activityWorldClockZone"])?.id.orEmpty()
        fun layout(prefix: String): ExpandedListLayout {
            val base = ExpandedListLayout()
            return ExpandedListLayout(
                r["${prefix}MaxCards"]?.toIntOrNull() ?: base.maxCards,
                r["${prefix}TopPercent"]?.toIntOrNull() ?: base.topPercent,
                r["${prefix}HorizontalPercent"]?.toIntOrNull() ?: base.horizontalPercent,
                r["${prefix}WidthPercent"]?.toIntOrNull() ?: base.widthPercent,
                r["${prefix}HeightPercent"]?.toIntOrNull() ?: base.heightPercent,
                r.bool("${prefix}AnchorBottom", base.anchorBottom),
                r["${prefix}BottomPercent"]?.toIntOrNull() ?: base.bottomPercent,
                r.bool("${prefix}BlackWithOutline", base.blackWithOutline),
            ).normalized()
        }
        val legacyPlayerOptions = OverlayPreferences.legacyExpandedPlayerOptions(r["expandedPlayerLayout"])
        fun priority(key: String) = r[key]?.takeIf(String::isNotBlank)?.let { rawPriority ->
            normalizeIslandPriorityOrder(rawPriority.split(",").mapNotNull(IslandPriorityItem::fromName))
        }
        val parsedPriority = priority("islandPriorityOrder") ?: defaults.islandPriorityOrder
        return IslandBackupConfig(
            islandOutlineMode = enumOrDefault(r["islandOutlineMode"], defaults.islandOutlineMode),
            tintIslandOutline = r.bool("tintIslandOutline", defaults.tintIslandOutline),
            dodgeStatusBarIcons = r.bool("dodgeStatusBarIcons", defaults.dodgeStatusBarIcons),
            hideRightStatusBarIcons = r.bool("hideRightStatusBarIcons", defaults.hideRightStatusBarIcons),
            hideRightStatusBarIconOrder = r["hideRightStatusBarIconOrder"]?.takeIf(String::isNotBlank)?.let { raw ->
                normalizeStatusBarIconOrder(raw.split(",").mapNotNull(StatusBarHideableIcon::fromId))
            } ?: defaults.hideRightStatusBarIconOrder,
            hideRightStatusBarIconEnabledIds = r["hideRightStatusBarIconEnabledIds"]?.let { raw ->
                normalizeStatusBarIconEnabledIds(raw.split(",").filter { it.isNotBlank() }.toSet())
            } ?: defaults.hideRightStatusBarIconEnabledIds,
            smallerBubblesMode = enumOrDefault(r["smallerBubblesMode"], defaults.smallerBubblesMode),
            islandSpacingDp = r.float("islandSpacingDp", defaults.islandSpacingDp, 0f, 24f),
            minimizedMaxWidthPercent = r.float("minimizedMaxWidthPercent", defaults.minimizedMaxWidthPercent, 40f, 100f),
            textSizePercent = r.float(
                "textSizePercent",
                defaults.textSizePercent,
                OverlayPreferences.MIN_TEXT_SIZE_PERCENT,
                OverlayPreferences.MAX_TEXT_SIZE_PERCENT,
            ),
            islandCutoutMode = enumOrDefault(r["islandCutoutMode"], defaults.islandCutoutMode),
            attachSecondaryBubbles = r.bool("attachSecondaryBubbles", defaults.attachSecondaryBubbles),
            compactCornerRadius = r.float("compactCornerRadius", defaults.compactCornerRadius, 0f, OverlayPreferences.MAX_COMPACT_CORNER_RADIUS),
            notchUpperCornerRadius = r.float("notchUpperCornerRadius", defaults.notchUpperCornerRadius, 0f, OverlayPreferences.MAX_COMPACT_CORNER_RADIUS),
            notchLowerCornerRadius = r.float("notchLowerCornerRadius", defaults.notchLowerCornerRadius, 0f, OverlayPreferences.MAX_COMPACT_CORNER_RADIUS),
            islandCornerRadius = r.float("islandCornerRadius", defaults.islandCornerRadius, OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS, 100f),
            islandSquircleEnabled = r.bool("islandSquircleEnabled", defaults.islandSquircleEnabled),
            islandBackgroundColorRgb = r.int("islandBackgroundColorRgb", defaults.islandBackgroundColorRgb, 0x000000, 0xFFFFFF),
            islandBackgroundColorMaterialYou = r.bool("islandBackgroundColorMaterialYou", defaults.islandBackgroundColorMaterialYou),
            musicExpandedBackground = OverlayPreferences.MusicExpandedBackground.fromSaved(
                styleName = r["expandedAlbumArtStyle"],
                color = r["musicExpandedBackgroundColor"],
            ),
            activityExpandedBackgroundColor = r["activityExpandedBackgroundColor"]?.let(OverlayPreferences.IslandBackgroundColorSetting::parse)
                ?: defaults.activityExpandedBackgroundColor,
            flashlightExpandedBackgroundColor = r["flashlightExpandedBackgroundColor"]?.let(OverlayPreferences.IslandBackgroundColorSetting::parse)
                ?: defaults.flashlightExpandedBackgroundColor,
            expandedBackgroundOpacity = r.float("expandedBackgroundOpacity", defaults.expandedBackgroundOpacity, 0f, 1f),
            backdropBlurMode = OverlayPreferences.BackdropBlurMode.fromSavedValue(
                r["backdropBlurMode"], r.bool("backdropBlurEnabled", false),
            ),
            backdropBlurRadius = r.float("backdropBlurRadius", defaults.backdropBlurRadius, 5f, 120f),
            cameraCoverStyle = if (r["cameraCoverStyle"] == "CANOPY") {
                OverlayPreferences.CameraCoverStyle.RADIAL
            } else {
                enumOrDefault(r["cameraCoverStyle"], defaults.cameraCoverStyle)
            },
            cameraCoverGradientEnd = r.float("cameraCoverGradientEnd", defaults.cameraCoverGradientEnd, 0.25f, 1.0f),
            cameraCoverSoftness = r.float("cameraCoverSoftness", defaults.cameraCoverSoftness, 0.0f, 1.0f),
            minimizedAlbumArtStyle = enumOrDefault(r["minimizedAlbumArtStyle"], defaults.minimizedAlbumArtStyle),
            minimizedAlbumArtShape = enumOrDefault(r["minimizedAlbumArtShape"], defaults.minimizedAlbumArtShape),
            minimizedAlbumArtRotation = r.float("minimizedAlbumArtRotation", defaults.minimizedAlbumArtRotation, 0f, 360f),
            showExpandedAlbumArt = r.bool("showExpandedAlbumArt", defaults.showExpandedAlbumArt),
            expandedAlbumArtShape = enumOrDefault(r["expandedAlbumArtShape"], defaults.expandedAlbumArtShape),
            expandedAlbumArtRotation = r.float("expandedAlbumArtRotation", defaults.expandedAlbumArtRotation, 0f, 360f),
            expandedPlayerWidthFraction = r.float(
                "expandedPlayerWidthFraction",
                OverlayPreferences.legacyExpandedPlayerWidthFraction(
                    r["expandedPlayerWidth"].takeUnless { legacyPlayerOptions?.usedSavedPositions == false },
                ) ?: legacyPlayerOptions?.widthFraction ?: defaults.expandedPlayerWidthFraction,
                0f, 1f,
            ),
            expandedArtworkPosition = enumOrDefault(
                r["expandedArtworkPosition"].takeUnless { legacyPlayerOptions?.usedSavedPositions == false },
                legacyPlayerOptions?.artworkPosition ?: defaults.expandedArtworkPosition,
            ),
            expandedAppActionsPosition = enumOrDefault(
                r["expandedAppActionsPosition"].takeUnless { legacyPlayerOptions?.usedSavedPositions == false },
                legacyPlayerOptions?.actionsPosition ?: defaults.expandedAppActionsPosition,
            ),
            audioOutputStyle = enumOrDefault(r["audioOutputStyle"], defaults.audioOutputStyle),
            expandedAudioOutputPosition = enumOrDefault(r["expandedAudioOutputPosition"], defaults.expandedAudioOutputPosition),
            audioOutputBackground = r.bool("audioOutputBackground", defaults.audioOutputBackground),
            bpmChipBackground = r.bool("bpmChipBackground", defaults.bpmChipBackground),
            expandedArtworkSize = enumOrDefault(r["expandedArtworkSize"], legacyPlayerOptions?.artworkSize ?: defaults.expandedArtworkSize),
            expandedPlayPausePosition = enumOrDefault(r["expandedPlayPausePosition"], legacyPlayerOptions?.playPausePosition ?: defaults.expandedPlayPausePosition),
            expandedSkipPosition = enumOrDefault(r["expandedSkipPosition"], legacyPlayerOptions?.skipPosition ?: defaults.expandedSkipPosition),
            expandedBpmPosition = enumOrDefault(r["expandedBpmPosition"], legacyPlayerOptions?.bpmPosition ?: defaults.expandedBpmPosition),
            expandedLyricsPosition = enumOrDefault(r["expandedLyricsPosition"], defaults.expandedLyricsPosition),
            expandedTrackTextSize = enumOrDefault(r["expandedTrackTextSize"], legacyPlayerOptions?.trackTextSize ?: defaults.expandedTrackTextSize),
            expandedVisualizerStyle = enumOrDefault(r["expandedVisualizerStyle"], legacyPlayerOptions?.visualizerStyle ?: defaults.expandedVisualizerStyle),
            expandedVisualizerPosition = enumOrDefault(r["expandedVisualizerPosition"], defaults.expandedVisualizerPosition),
            showProgressSquiggles = r.bool("showProgressSquiggles", defaults.showProgressSquiggles),
            progressBarColorMode = r.musicColorMode("progressBarColorMode", "progressBarAccentColor", defaults.progressBarColorMode),
            progressTimestampPlacement = enumOrDefault(r["progressTimestampPlacement"], defaults.progressTimestampPlacement),
            playbackPlayPauseBg = r.bool("playbackPlayPauseBg", defaults.playbackPlayPauseBg),
            playbackSkipBg = r.bool("playbackSkipBg", defaults.playbackSkipBg),
            playbackCornerRadiusDp = r.float("playbackCornerRadiusDp", defaults.playbackCornerRadiusDp, 0f, 32f),
            playbackM3ButtonGroup = r.bool("playbackM3ButtonGroup", defaults.playbackM3ButtonGroup),
            playPauseColorMode = r.musicColorMode("playPauseColorMode", "playbackPlayPauseAccent", defaults.playPauseColorMode),
            trackInfoShowTitle = r.bool("trackInfoShowTitle", defaults.trackInfoShowTitle),
            trackInfoShowArtist = r.bool("trackInfoShowArtist", defaults.trackInfoShowArtist),
            trackInfoShowAlbum = r.bool("trackInfoShowAlbum", defaults.trackInfoShowAlbum),
            trackInfoAlbumBesideArtist = r.bool("trackInfoAlbumBesideArtist", defaults.trackInfoAlbumBesideArtist),
            trackTitleColorMode = r.musicColorMode("trackTitleColorMode", "trackInfoTitleAccent", defaults.trackTitleColorMode),
            trackDetailsColorMode = enumOrDefault(r["trackDetailsColorMode"], defaults.trackDetailsColorMode),
            visualizerColorMode = enumOrDefault(r["visualizerColorMode"], defaults.visualizerColorMode),
            minimizedMusicLeftSide = enumOrDefault(r["minimizedMusicLeftSide"], defaults.minimizedMusicLeftSide),
            minimizedMusicRightSide = enumOrDefault(r["minimizedMusicRightSide"], defaults.minimizedMusicRightSide),
            showMinimizedProgressOutline = r.bool("showMinimizedProgressOutline", defaults.showMinimizedProgressOutline),
            showExpandedProgressOutline = r.bool("showExpandedProgressOutline", defaults.showExpandedProgressOutline),
            showMinimizedDominantGlow = r.bool("showMinimizedDominantGlow", defaults.showMinimizedDominantGlow),
            showExpandedDominantGlow = r.bool("showExpandedDominantGlow", defaults.showExpandedDominantGlow),
            expandedGlowLeft = r.bool("expandedGlowLeft", defaults.expandedGlowLeft),
            expandedGlowRight = r.bool("expandedGlowRight", defaults.expandedGlowRight),
            expandedGlowTop = r.bool("expandedGlowTop", defaults.expandedGlowTop),
            expandedGlowBottom = r.bool("expandedGlowBottom", defaults.expandedGlowBottom),
            minimizedBpmPulseEnabled = r.bool("minimizedBpmPulseEnabled", defaults.minimizedBpmPulseEnabled),
            expandedBpmPulseEnabled = r.bool("expandedBpmPulseEnabled", defaults.expandedBpmPulseEnabled),
            pulseAmount = r.float("pulseAmount", defaults.pulseAmount, 0.25f, 3.0f),
            pulseEntireIslandEnabled = r.bool("pulseEntireIslandEnabled", defaults.pulseEntireIslandEnabled),
            waveformBandCount = r.int("waveformBandCount", defaults.waveformBandCount, 0, 30),
            waveformBarWidth = r.float("waveformBarWidth", defaults.waveformBarWidth, 0.5f, 6f),
            waveformBarSpacing = r.float("waveformBarSpacing", defaults.waveformBarSpacing, 0f, 8f),
            minimizedFlashlightLeftSide = enumOrDefault(r["minimizedFlashlightLeftSide"], defaults.minimizedFlashlightLeftSide),
            minimizedFlashlightRightSide = enumOrDefault(r["minimizedFlashlightRightSide"], defaults.minimizedFlashlightRightSide),
            showExpandedFlashlightOutline = r.bool("showExpandedFlashlightOutline", defaults.showExpandedFlashlightOutline),
            showFlashlightStepDots = r.bool("showFlashlightStepDots", defaults.showFlashlightStepDots),
            flashlightBeamStyle = enumOrDefault(
                r["flashlightBeamStyle"],
                when {
                    r["flashlightExpandedStyle"] == "SLIDER" -> OverlayPreferences.FlashlightBeamStyle.SLIDER
                    r.boolOrNull("flashlightBeamBlur") == true -> OverlayPreferences.FlashlightBeamStyle.BLURRED
                    else -> defaults.flashlightBeamStyle
                },
            ),
            flashlightOrientation = enumOrDefault(
                r["flashlightOrientation"],
                if (r["flashlightExpandedStyle"] == "SLIDER") {
                    OverlayPreferences.FlashlightOrientation.HORIZONTAL
                } else {
                    defaults.flashlightOrientation
                },
            ),
            musicPauseTimeoutSeconds = r.int("musicPauseTimeoutSeconds", defaults.musicPauseTimeoutSeconds, 0, 300),
            musicQuickSeekSeconds = r.int("musicQuickSeekSeconds", defaults.musicQuickSeekSeconds, 5, 60),
            musicSecondaryBubbleSwipeControl = r.bool("musicSecondaryBubbleSwipeControl", defaults.musicSecondaryBubbleSwipeControl),
            musicAlwaysShowSecondaryInfo = r.bool("musicAlwaysShowSecondaryInfo", defaults.musicAlwaysShowSecondaryInfo),
            musicCollapseRightWing = r.bool("musicCollapseRightWing", defaults.musicCollapseRightWing),
            flashlightAlwaysShowSecondaryInfo = r.bool("flashlightAlwaysShowSecondaryInfo", defaults.flashlightAlwaysShowSecondaryInfo),
            flashlightCollapseRightWing = r.bool("flashlightCollapseRightWing", defaults.flashlightCollapseRightWing),
            tapToExpand = r.bool("tapToExpand", defaults.tapToExpand),
            hapticMode = OverlayPreferences.HapticMode.fromSavedValue(
                r["hapticMode"], r.bool("hapticsEnabled", true),
            ),
            expandedAutoCollapseSeconds = r.int("expandedAutoCollapseSeconds", defaults.expandedAutoCollapseSeconds, 0, 120),
            holdToExpandDurationMs = r.int(
                "holdToExpandDurationMs",
                defaults.holdToExpandDurationMs,
                OverlayPreferences.MIN_HOLD_TO_EXPAND_DURATION_MS,
                OverlayPreferences.MAX_HOLD_TO_EXPAND_DURATION_MS,
            ),
            wideIdleSwipe = r.bool("wideIdleSwipe", defaults.wideIdleSwipe),
            swipeDownSensitivity = enumOrDefault(r["swipeDownSensitivity"], defaults.swipeDownSensitivity),
            animationSpeed = enumOrDefault(r["animationSpeed"], defaults.animationSpeed),
            hideWhenScreenOff = r.bool("hideWhenScreenOff", defaults.hideWhenScreenOff),
            hideOnLockScreen = r.bool("hideOnLockScreen", defaults.hideOnLockScreen),
            expandedIslandList = enumOrDefault(r["expandedIslandList"], defaults.expandedIslandList),
            fingerprintOpening = FingerprintOpening(
                r.bool("listFingerprintOpening", defaults.fingerprintOpening.enabled),
                r.float("listFingerprintBottom", defaults.fingerprintOpening.bottomPercent, 5f, 50f),
            ).normalized(),
            lockListLayout = layout("lockList"),
            ambientListLayout = layout("ambientList"),
            hideInFullscreen = r.bool("hideInFullscreen", defaults.hideInFullscreen),
            hideInLandscape = r.bool("hideInLandscape", defaults.hideInLandscape),
            hideInDnd = r.bool("hideInDnd", defaults.hideInDnd),
            hideInRelatedApp = r.bool("hideInRelatedApp", defaults.hideInRelatedApp),
            breadcrumbsEnabled = r.bool("breadcrumbsEnabled", defaults.breadcrumbsEnabled),
            breadcrumbOffsetXDp = r.float("breadcrumbOffsetXDp", defaults.breadcrumbOffsetXDp, -30f, 160f),
            breadcrumbOffsetYDp = r.float("breadcrumbOffsetYDp", defaults.breadcrumbOffsetYDp, -10f, 60f),
            rightSwipeFullShadeEnabled = r.bool("rightSwipeFullShadeEnabled", defaults.rightSwipeFullShadeEnabled),
            wakeOnProximityBlackout = r.bool("wakeOnProximityBlackout", defaults.wakeOnProximityBlackout),
            songChangeAlertMode = r["songChangeAlertMode"]?.let { AutoAlertMode.fromLegacySongPref(it, defaults.songChangeAlertMode) }
                ?: AutoAlertMode.fromLegacySongPref(r["showSongAnnouncement"], defaults.songChangeAlertMode),
            expandedShowTrackInfo = r.bool("expandedShowTrackInfo", defaults.expandedShowTrackInfo),
            expandedShowProgress = r.bool("expandedShowProgress", defaults.expandedShowProgress),
            expandedShowMainControls = r.bool("expandedShowMainControls", defaults.expandedShowMainControls),
            expandedShowSkipPrevious = r.bool("expandedShowSkipPrevious", defaults.expandedShowSkipPrevious),
            expandedShowPlayPause = r.bool("expandedShowPlayPause", defaults.expandedShowPlayPause),
            expandedShowSkipNext = r.bool("expandedShowSkipNext", defaults.expandedShowSkipNext),
            expandedShowAppActions = r.bool("expandedShowAppActions", defaults.expandedShowAppActions),
            expandedShowVisualizer = r.bool("expandedShowVisualizer", defaults.expandedShowVisualizer),
            expandedShowBpm = r.bool("expandedShowBpm", defaults.expandedShowBpm),
            expandedShowPlaybackSpeed = r.bool("expandedShowPlaybackSpeed", defaults.expandedShowPlaybackSpeed),
            expandedShowSessionSwitcher = r.bool("expandedShowSessionSwitcher", defaults.expandedShowSessionSwitcher),
            expandedShowUpNext = r.bool("expandedShowUpNext", defaults.expandedShowUpNext),
            expandedShowSyncedLyrics = r.bool("expandedShowSyncedLyrics", defaults.expandedShowSyncedLyrics),
            visualizerPreviewFallback = r.bool("visualizerPreviewFallback", defaults.visualizerPreviewFallback),
            visualizerBpmFallback = r.bool("visualizerBpmFallback", defaults.visualizerBpmFallback),
            previewAudioSource = enumOrDefault(r["previewAudioSource"], defaults.previewAudioSource),
            activitiesEnabled = r.bool("activitiesEnabled", defaults.activitiesEnabled),
            activityLiveUpdates = r.bool("activityLiveUpdates", defaults.activityLiveUpdates),
            activityProgress = r.bool("activityProgress", defaults.activityProgress),
            activityNavigation = r.bool("activityNavigation", defaults.activityNavigation),
            activityCalls = r.bool("activityCalls", defaults.activityCalls),
            activityTimers = r.bool("activityTimers", defaults.activityTimers),
            activityScreenRecording = r.bool("activityScreenRecording", defaults.activityScreenRecording),
            activityMessages = r.bool("activityMessages", defaults.activityMessages),
            activityBatteryCharging = r.bool("activityBatteryCharging", defaults.activityBatteryCharging),
            activityBatteryLow = r.bool("activityBatteryLow", defaults.activityBatteryLow),
            activitySoundMode = r.bool("activitySoundMode", defaults.activitySoundMode),
            activityDnd = r.bool("activityDnd", defaults.activityDnd),
            activityBluetooth = r.bool("activityBluetooth", defaults.activityBluetooth),
            activityAudioOutput = r.bool("activityAudioOutput", defaults.activityAudioOutput),
            activitySystemStatus = r.bool("activitySystemStatus", defaults.activitySystemStatus),
            activityChargeLimitAlert = r.bool("activityChargeLimitAlert", defaults.activityChargeLimitAlert),
            activityChargeLimitPercent = r.int("activityChargeLimitPercent", defaults.activityChargeLimitPercent, 70, 100),
            activityLowBatteryThresholdPercent = r.int("activityLowBatteryThresholdPercent", defaults.activityLowBatteryThresholdPercent, 10, 30),
            activityPermanentCharging = r.bool("activityPermanentCharging", defaults.activityPermanentCharging),
            activityPermanentLowBattery = r.bool("activityPermanentLowBattery", defaults.activityPermanentLowBattery),
            activityPermanentSoundMode = r.bool("activityPermanentSoundMode", defaults.activityPermanentSoundMode),
            activityPermanentDnd = r.bool("activityPermanentDnd", defaults.activityPermanentDnd),
            activityPermanentBluetooth = r.bool("activityPermanentBluetooth", defaults.activityPermanentBluetooth),
            activityPermanentAudioOutput = r.bool("activityPermanentAudioOutput", defaults.activityPermanentAudioOutput),
            activityPermanentSystemStatus = r.bool("activityPermanentSystemStatus", defaults.activityPermanentSystemStatus),
            activityAutoExpandLiveUpdates = AutoAlertMode.fromName(r["activityAutoExpandLiveUpdates"], defaults.activityAutoExpandLiveUpdates),
            activityAutoExpandLiveUpdatesOnChange = AutoAlertMode.fromName(r["activityAutoExpandLiveUpdatesOnChange"], defaults.activityAutoExpandLiveUpdatesOnChange),
            activityAutoExpandProgress = AutoAlertMode.fromName(r["activityAutoExpandProgress"], defaults.activityAutoExpandProgress),
            activityAutoExpandNavigation = AutoAlertMode.fromName(r["activityAutoExpandNavigation"], defaults.activityAutoExpandNavigation),
            activityAutoExpandCalls = AutoAlertMode.fromName(r["activityAutoExpandCalls"], defaults.activityAutoExpandCalls),
            activityAutoExpandTimers = AutoAlertMode.fromName(r["activityAutoExpandTimers"], defaults.activityAutoExpandTimers),
            activityAutoExpandScreenRecording = AutoAlertMode.fromName(r["activityAutoExpandScreenRecording"], defaults.activityAutoExpandScreenRecording),
            activityAutoExpandMessages = AutoAlertMode.fromName(r["activityAutoExpandMessages"], defaults.activityAutoExpandMessages),
            activityAutoExpandCharging = AutoAlertMode.fromName(r["activityAutoExpandCharging"], defaults.activityAutoExpandCharging),
            activityAutoExpandLowBattery = AutoAlertMode.fromName(r["activityAutoExpandLowBattery"], defaults.activityAutoExpandLowBattery),
            activityAutoExpandChargeLimit = AutoAlertMode.fromName(r["activityAutoExpandChargeLimit"], defaults.activityAutoExpandChargeLimit),
            activityAutoExpandSoundMode = AutoAlertMode.fromName(r["activityAutoExpandSoundMode"], defaults.activityAutoExpandSoundMode),
            activityAutoExpandDnd = AutoAlertMode.fromName(r["activityAutoExpandDnd"], defaults.activityAutoExpandDnd),
            activityAutoExpandBluetooth = AutoAlertMode.fromName(r["activityAutoExpandBluetooth"], defaults.activityAutoExpandBluetooth),
            activityAutoExpandAudioOutput = AutoAlertMode.fromName(r["activityAutoExpandAudioOutput"], defaults.activityAutoExpandAudioOutput),
            activityAutoExpandSystemStatus = AutoAlertMode.fromName(r["activityAutoExpandSystemStatus"], defaults.activityAutoExpandSystemStatus),
            activityTurnDistanceMeters = r.int("activityTurnDistanceMeters", defaults.activityTurnDistanceMeters, 0, 2000),
            activityAlarmWindowHours = r.int("activityAlarmWindowHours", defaults.activityAlarmWindowHours, 0, 24),
            activityCalendarWindowMinutes = r.int("activityCalendarWindowMinutes", defaults.activityCalendarWindowMinutes, 0, 1440),
            activityCalendarAllDay = r.bool("activityCalendarAllDay", defaults.activityCalendarAllDay),
            activityAlarmRemaining = r.bool("activityAlarmRemaining", defaults.activityAlarmRemaining),
            activityWeakSignal = r.bool("activityWeakSignal", defaults.activityWeakSignal),
            activityStorageThresholdPercent = r["activityStorageThresholdPercent"]?.toIntOrNull()
                ?.takeIf { it in storageThresholds } ?: 0,
            activityNetworkSpeed = r.bool("activityNetworkSpeed", defaults.activityNetworkSpeed),
            activitySpeedTransfersOnly = r.bool("activitySpeedTransfersOnly", defaults.activitySpeedTransfersOnly),
            activityWifiAnnouncements = r.bool("activityWifiAnnouncements", defaults.activityWifiAnnouncements),
            activityPinnedClock = r.bool("activityPinnedClock", defaults.activityPinnedClock),
            activityWorldClockEnabled = worldClockZone.isNotEmpty() && r.bool("activityWorldClockEnabled", false),
            activityWorldClockZone = worldClockZone,
            activityPinnedBattery = r.bool("activityPinnedBattery", defaults.activityPinnedBattery),
            activityPinnedBatteryLowOnly = r.bool("activityPinnedBatteryLowOnly", defaults.activityPinnedBatteryLowOnly),
            activityLockIndicator = r.bool("activityLockIndicator", defaults.activityLockIndicator),
            activityHotspotUsage = r.bool("activityHotspotUsage", defaults.activityHotspotUsage),
            activityStillWhenIdle = r.bool("activityStillWhenIdle", defaults.activityStillWhenIdle),
            activityProgressOutline = r.bool("activityProgressOutline", defaults.activityProgressOutline),
            activityMinimizeStatusBarLiveUpdates = r.bool("activityMinimizeStatusBarLiveUpdates", defaults.activityMinimizeStatusBarLiveUpdates),
            activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked = r.bool(
                "activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked",
                defaults.activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
            ),
            activityUseAppColorForIcons = r.bool("activityUseAppColorForIcons", defaults.activityUseAppColorForIcons),
            activityAmbientGlow = r.bool("activityAmbientGlow", defaults.activityAmbientGlow),
            activityButtonBackground = r.bool("activityButtonBackground", defaults.activityButtonBackground),
            activityButtonCornerRadius = r.float("activityButtonCornerRadius", defaults.activityButtonCornerRadius, 0f, 32f),
            activityButtonM3Group = r.bool("activityButtonM3Group", defaults.activityButtonM3Group),
            activityButtonColorMode = enumOrDefault(r["activityButtonColorMode"], defaults.activityButtonColorMode),
            activityAlwaysShowSecondaryInfoIds = r.csvSet("activityAlwaysShowSecondaryInfoIds", defaults.activityAlwaysShowSecondaryInfoIds),
            activityCollapseRightWingIds = r.csvSet("activityCollapseRightWingIds", defaults.activityCollapseRightWingIds),
            islandPriorityOrder = parsedPriority,
            expandedListPriorityOrder = priority("expandedListPriorityOrder") ?: parsedPriority,
            cutoutManualEnabled = r.boolOrNull("cutoutManualEnabled"),
            cutoutOffsetX = r.finiteFloat("cutoutOffsetX"),
            cutoutOffsetY = r.finiteFloat("cutoutOffsetY"),
            cutoutDiameterDp = r.finiteFloat("cutoutDiameterDp"),
            cutoutProfiles = r["cutoutProfiles"]?.let(OverlayPreferences::decodeCutoutProfilesJson)?.takeIf { it.isNotEmpty() },
            appBlacklistEnabled = r.boolOrNull("appBlacklistEnabled"),
            blacklistedPackages = packages,
            mutedNotificationChannels = channels,
            customIslandsJson = fields["customIslands"],
            automationIntentsEnabled = r.bool("automationIntentsEnabled", defaults.automationIntentsEnabled),
        )
    }

    // Streams.parse silently keeps the last occurrence of a field, even if
    // that would replace a populated islands or components array with [].
    private fun readIslandValue(reader: JsonReader): JsonElement = when (reader.peek()) {
        JsonToken.BEGIN_OBJECT -> JsonObject().apply {
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                check(!has(key))
                add(key, readIslandValue(reader))
            }
            reader.endObject()
        }
        JsonToken.BEGIN_ARRAY -> JsonArray().apply {
            reader.beginArray()
            while (reader.hasNext()) add(readIslandValue(reader))
            reader.endArray()
        }
        else -> Streams.parse(reader)
    }

    // Local recovery can salvage some records. A restore replaces the user's
    // entire collection, so every layout, component and page must survive.
    private fun readIslandCollection(reader: JsonReader): String {
        val root = readIslandValue(reader).asJsonObject
        val settings = CustomIslandJsonCodec.decodeSettings(root)
        val saved = root.getAsJsonArray("islands")
        val ids = mutableSetOf<String>()
        check(settings.islands.size == saved.size())
        settings.islands.forEachIndexed { index, island ->
            val entry = saved[index].asJsonObject
            check(entry.getAsJsonPrimitive("id").isString && ids.add(island.id))
            check((entry.getAsJsonArray("pages")?.size() ?: 0) == island.extraPages.size)
            val components = entry.getAsJsonArray("components")
            check((components?.size() ?: 0) == island.components.size)
            val componentIds = mutableSetOf<String>()
            island.components.forEachIndexed { i, component ->
                val item = components[i].asJsonObject
                // Older documents can omit component IDs.
                check(item.getAsJsonPrimitive("id")?.isString != false && componentIds.add(component.id))
                item.getAsJsonPrimitive("page")?.let { check(it.isString && it.asString == component.pageId) }
            }
        }
        root.getAsJsonArray("activeIds")?.forEach {
            check(it.asJsonPrimitive.isString && it.asString in ids)
        }
        root.getAsJsonPrimitive("swipeDown")?.let { id ->
            check(id.isString && (id.asString.isBlank() || settings.existingSwipeDownIsland?.id == id.asString))
        }
        return root.toString()
    }

    private val packageSegment = Regex("[A-Za-z][A-Za-z0-9_]*")

    private fun validPackageName(name: String) = name.splitToSequence('.').all(packageSegment::matches)

    // Empty lists clear existing data. Never turn a malformed list into a partial or empty one.
    private fun parseStringArrayField(raw: String): Set<String>? {
        val value = raw.trim()
        if (value.isEmpty()) return emptySet()
        val entries = if (value.startsWith('[')) {
            runCatching {
                JsonReader(StringReader(value)).use { reader ->
                    reader.strictness = Strictness.STRICT
                    reader.beginArray()
                    val items = buildList {
                        while (reader.hasNext()) {
                            check(reader.peek() == JsonToken.STRING)
                            add(reader.nextString())
                        }
                    }
                    reader.endArray()
                    check(reader.peek() == JsonToken.END_DOCUMENT)
                    items
                }
            }.getOrNull() ?: return null
        } else {
            value.split(',') // Legacy comma-separated list
        }
        return entries.mapTo(linkedSetOf()) { it.trim().ifEmpty { return null } }
    }

    private fun quote(value: String): String = JsonPrimitive(value).toString()

    // A restore replaces every display profile. Detect duplicates before Gson
    // collapses them and avoid the local loader's fallback for invalid fields.
    private fun readProfiles(reader: JsonReader): String {
        val profiles = JsonObject()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            check(key.isNotBlank() && !profiles.has(key))
            val profile = JsonObject()
            reader.beginObject()
            while (reader.hasNext()) {
                val field = reader.nextName()
                check(!profile.has(field))
                val value = Streams.parse(reader)
                when (field) {
                    "x", "y", "d" -> check(value.asJsonPrimitive.asString.toFloat().isFinite())
                    "enabled" -> value.asJsonPrimitive.asString.toBooleanStrict()
                    "contentAlignment" -> CompactContentAlignment.valueOf(value.asJsonPrimitive.asString)
                    else -> continue
                }
                profile.add(field, value)
            }
            reader.endObject()
            check(profile.size() > 0)
            profiles.add(key, profile)
        }
        reader.endObject()
        return profiles.toString()
    }

    private fun readBackupValue(reader: JsonReader, key: String): String {
        if (key == "cutoutProfiles" || key == "customIslands") {
            fun collection(source: JsonReader) =
                if (key == "cutoutProfiles") readProfiles(source) else readIslandCollection(source)
            if (reader.peek() != JsonToken.STRING) return collection(reader)
            // Keep accepting the JSON-encoded form, with the same validation.
            return JsonReader(StringReader(reader.nextString())).use { nested ->
                nested.strictness = Strictness.STRICT
                val json = collection(nested)
                check(nested.peek() == JsonToken.END_DOCUMENT)
                json
            }
        }
        return when (reader.peek()) {
            JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> Streams.parse(reader).toString()
        }
    }

    private fun parseBackupFields(raw: String): Map<String, String>? = runCatching {
        JsonReader(StringReader(raw)).use { reader ->
            reader.strictness = Strictness.STRICT
            reader.beginObject()
            val fields = buildMap {
                val seen = mutableSetOf<String>()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    if (key !in KNOWN_BACKUP_KEYS) {
                        // Newer backups can carry additional structured settings.
                        reader.skipValue()
                        continue
                    }
                    // Null is omitted but still counts as a declaration. Never let a
                    // duplicate silently override the setting shown during review.
                    check(seen.add(key))
                    val token = reader.peek()
                    if (token == JsonToken.NULL) {
                        reader.nextNull()
                        continue
                    }
                    when (key) {
                        "blacklistedPackages", "mutedNotificationChannels" ->
                            check(token == JsonToken.BEGIN_ARRAY || token == JsonToken.STRING)
                        "customIslands", "cutoutProfiles" ->
                            check(token == JsonToken.BEGIN_OBJECT || token == JsonToken.STRING)
                        else -> check(token != JsonToken.BEGIN_OBJECT && token != JsonToken.BEGIN_ARRAY)
                    }
                    put(key, readBackupValue(reader, key))
                }
            }
            reader.endObject()
            check(reader.peek() == JsonToken.END_DOCUMENT)
            fields
        }
    }.getOrNull()

    fun exportFromPreferences(
        context: Context,
        includeCustomIslands: Boolean = true,
        includeBlacklist: Boolean = true,
        includeCutout: Boolean = true,
    ): String {
        OverlayPreferences.loadIslandAppearance(context)
        OverlayPreferences.initializeMusicSettings(context)
        val cutout = OverlayPreferences.getCutoutConfig(context)
        val cutoutProfiles = if (includeCutout) OverlayPreferences.getAllCutoutProfiles(context) else null
        val playback = OverlayPreferences.getPlaybackControlsStyle(context)
        val trackInfo = OverlayPreferences.getTrackInfoStyle(context)
        val glowSides = OverlayPreferences.getExpandedGlowSides(context)
        val expandedVisibility = OverlayPreferences.getExpandedElementVisibility(context)
        val activities = OverlayPreferences.getNotificationActivitySettings(context)
        val portableCustomIslandsJson = if (includeCustomIslands) {
            val current = CustomIslandStore.settings.value
            if (current.islands.isNotEmpty()) {
                val portable = current.copy(
                    islands = current.islands.map { CustomIslandPresetCodec.stripDeviceLocalWidgets(it).first },
                    pending = null,
                )
                CustomIslandJsonCodec.encodeSettings(portable).toString()
            } else {
                null
            }
        } else {
            null
        }
        val config = IslandBackupConfig(
            islandOutlineMode = OverlayPreferences.getIslandOutlineMode(context),
            tintIslandOutline = OverlayPreferences.isTintIslandOutlineEnabled(context),
            dodgeStatusBarIcons = OverlayPreferences.dodgeStatusBarIconsFlow.value,
            hideRightStatusBarIcons = OverlayPreferences.hideRightStatusBarIconsFlow.value,
            hideRightStatusBarIconOrder = OverlayPreferences.hideRightStatusBarIconOrderFlow.value,
            hideRightStatusBarIconEnabledIds = OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow.value,
            smallerBubblesMode = OverlayPreferences.getSmallerBubblesMode(context),
            islandSpacingDp = OverlayPreferences.getIslandSpacingDp(context),
            minimizedMaxWidthPercent = OverlayPreferences.minimizedMaxWidthPercent.value,
            textSizePercent = OverlayPreferences.textSizePercentFlow.value,
            islandCutoutMode = OverlayPreferences.islandCutoutModeFlow.value,
            attachSecondaryBubbles = OverlayPreferences.attachSecondaryBubblesFlow.value,
            compactCornerRadius = OverlayPreferences.compactCornerRadiusFlow.value,
            notchUpperCornerRadius = OverlayPreferences.notchUpperCornerRadiusFlow.value,
            notchLowerCornerRadius = OverlayPreferences.notchLowerCornerRadiusFlow.value,
            islandCornerRadius = OverlayPreferences.islandCornerRadius.value,
            islandSquircleEnabled = OverlayPreferences.islandSquircleEnabled.value,
            islandBackgroundColorRgb = OverlayPreferences.islandBackgroundColorRgb.value,
            islandBackgroundColorMaterialYou = OverlayPreferences.islandBackgroundColorMaterialYou.value,
            musicExpandedBackground = OverlayPreferences.getMusicExpandedBackground(context),
            activityExpandedBackgroundColor = OverlayPreferences.getActivityExpandedBackgroundColor(context),
            flashlightExpandedBackgroundColor = OverlayPreferences.getFlashlightExpandedBackgroundColor(context),
            expandedBackgroundOpacity = OverlayPreferences.expandedBackgroundOpacity.value,
            backdropBlurMode = OverlayPreferences.backdropBlurMode.value,
            backdropBlurRadius = OverlayPreferences.backdropBlurRadius.value,
            cameraCoverStyle = OverlayPreferences.getCameraCoverStyle(context),
            cameraCoverGradientEnd = OverlayPreferences.getCameraCoverGradientEnd(context),
            cameraCoverSoftness = OverlayPreferences.getCameraCoverSoftness(context),
            minimizedAlbumArtStyle = OverlayPreferences.getMinimizedAlbumArtStyle(context),
            minimizedAlbumArtShape = OverlayPreferences.getMinimizedAlbumArtShape(context),
            minimizedAlbumArtRotation = OverlayPreferences.getMinimizedAlbumArtRotation(context),
            showExpandedAlbumArt = OverlayPreferences.isShowExpandedAlbumArtEnabled(context),
            expandedAlbumArtShape = OverlayPreferences.getExpandedAlbumArtShape(context),
            expandedAlbumArtRotation = OverlayPreferences.getExpandedAlbumArtRotation(context),
            expandedPlayerWidthFraction = OverlayPreferences.getExpandedPlayerWidthFraction(context),
            expandedArtworkPosition = OverlayPreferences.getExpandedArtworkPosition(context),
            expandedAppActionsPosition = OverlayPreferences.getExpandedAppActionsPosition(context),
            audioOutputStyle = OverlayPreferences.getAudioOutputStyle(context),
            expandedAudioOutputPosition = OverlayPreferences.getExpandedAudioOutputPosition(context),
            audioOutputBackground = OverlayPreferences.isAudioOutputBackgroundEnabled(context),
            bpmChipBackground = OverlayPreferences.isBpmChipBackgroundEnabled(context),
            expandedArtworkSize = OverlayPreferences.getExpandedArtworkSize(context),
            expandedPlayPausePosition = OverlayPreferences.getExpandedPlayPausePosition(context),
            expandedSkipPosition = OverlayPreferences.getExpandedSkipPosition(context),
            expandedBpmPosition = OverlayPreferences.getExpandedBpmPosition(context),
            expandedLyricsPosition = OverlayPreferences.getExpandedLyricsPosition(context),
            expandedTrackTextSize = OverlayPreferences.getExpandedTrackTextSize(context),
            expandedVisualizerStyle = OverlayPreferences.getExpandedVisualizerStyle(context),
            expandedVisualizerPosition = OverlayPreferences.getExpandedVisualizerPosition(context),
            showProgressSquiggles = OverlayPreferences.isShowProgressSquigglesEnabled(context),
            progressBarColorMode = OverlayPreferences.getProgressBarColorMode(context),
            progressTimestampPlacement = OverlayPreferences.getProgressTimestampPlacement(context),
            playbackPlayPauseBg = playback.playPauseBackground,
            playbackSkipBg = playback.skipBackground,
            playbackCornerRadiusDp = playback.cornerRadiusDp,
            playbackM3ButtonGroup = playback.material3ButtonGroup,
            playPauseColorMode = OverlayPreferences.getPlayPauseColorMode(context),
            trackInfoShowTitle = trackInfo.showTitle,
            trackInfoShowArtist = trackInfo.showArtist,
            trackInfoShowAlbum = trackInfo.showAlbum,
            trackInfoAlbumBesideArtist = trackInfo.albumBesideArtist,
            trackTitleColorMode = trackInfo.titleColorMode,
            trackDetailsColorMode = trackInfo.detailsColorMode,
            visualizerColorMode = OverlayPreferences.getVisualizerColorMode(context),
            minimizedMusicLeftSide = OverlayPreferences.getMinimizedMusicLeftSide(context),
            minimizedMusicRightSide = OverlayPreferences.getMinimizedMusicRightSide(context),
            showMinimizedProgressOutline = OverlayPreferences.isShowMinimizedProgressOutlineEnabled(context),
            showExpandedProgressOutline = OverlayPreferences.isShowExpandedProgressOutlineEnabled(context),
            showMinimizedDominantGlow = OverlayPreferences.isShowMinimizedDominantColorGlowEnabled(context),
            showExpandedDominantGlow = OverlayPreferences.isShowExpandedDominantColorGlowEnabled(context),
            expandedGlowLeft = glowSides.left,
            expandedGlowRight = glowSides.right,
            expandedGlowTop = glowSides.top,
            expandedGlowBottom = glowSides.bottom,
            minimizedBpmPulseEnabled = OverlayPreferences.isMinimizedBpmPulseEnabled(context),
            expandedBpmPulseEnabled = OverlayPreferences.isExpandedBpmPulseEnabled(context),
            pulseAmount = OverlayPreferences.getPulseAmount(context),
            pulseEntireIslandEnabled = OverlayPreferences.isPulseEntireIslandEnabled(context),
            waveformBandCount = OverlayPreferences.waveformBandCountFlow.value,
            waveformBarWidth = OverlayPreferences.waveformBarWidthFlow.value,
            waveformBarSpacing = OverlayPreferences.waveformBarSpacingFlow.value,
            minimizedFlashlightLeftSide = OverlayPreferences.getMinimizedFlashlightLeftSide(context),
            minimizedFlashlightRightSide = OverlayPreferences.getMinimizedFlashlightRightSide(context),
            showExpandedFlashlightOutline = OverlayPreferences.isShowExpandedFlashlightOutlineEnabled(context),
            showFlashlightStepDots = OverlayPreferences.isShowFlashlightStepDotsEnabled(context),
            flashlightBeamStyle = OverlayPreferences.getFlashlightBeamStyle(context),
            flashlightOrientation = OverlayPreferences.getFlashlightOrientation(context),
            musicPauseTimeoutSeconds = OverlayPreferences.getMusicPauseTimeoutSeconds(context),
            musicQuickSeekSeconds = OverlayPreferences.getMusicQuickSeekSeconds(context),
            musicSecondaryBubbleSwipeControl = OverlayPreferences.isMusicSecondaryBubbleSwipeControlEnabled(context),
            musicAlwaysShowSecondaryInfo = OverlayPreferences.isMusicAlwaysShowSecondaryInfoEnabled(context),
            musicCollapseRightWing = OverlayPreferences.isMusicCollapseRightWingEnabled(context),
            flashlightAlwaysShowSecondaryInfo = OverlayPreferences.isFlashlightAlwaysShowSecondaryInfoEnabled(context),
            flashlightCollapseRightWing = OverlayPreferences.isFlashlightCollapseRightWingEnabled(context),
            tapToExpand = OverlayPreferences.isTapToExpandEnabled(context),
            hapticMode = OverlayPreferences.getHapticMode(context),
            expandedAutoCollapseSeconds = OverlayPreferences.getExpandedAutoCollapseSeconds(context),
            holdToExpandDurationMs = OverlayPreferences.getHoldToExpandDurationMs(context),
            wideIdleSwipe = OverlayPreferences.isWideIdleSwipeEnabled(context),
            swipeDownSensitivity = OverlayPreferences.getSwipeDownSensitivity(context),
            animationSpeed = OverlayPreferences.getAnimationSpeed(context),
            hideWhenScreenOff = OverlayPreferences.isHideWhenScreenOffEnabled(context),
            hideOnLockScreen = OverlayPreferences.isHideOnLockScreenEnabled(context),
            expandedIslandList = OverlayPreferences.getExpandedIslandList(context),
            fingerprintOpening = OverlayPreferences.getFingerprintOpening(context),
            lockListLayout = OverlayPreferences.getExpandedListLayout(context, ambient = false),
            ambientListLayout = OverlayPreferences.getExpandedListLayout(context, ambient = true),
            hideInFullscreen = OverlayPreferences.isHideInFullscreenEnabled(context),
            hideInLandscape = OverlayPreferences.isHideInLandscapeEnabled(context),
            hideInDnd = OverlayPreferences.isHideInDndEnabled(context),
            hideInRelatedApp = OverlayPreferences.isHideInRelatedAppEnabled(context),
            breadcrumbsEnabled = OverlayPreferences.isBreadcrumbsEnabled(context),
            breadcrumbOffsetXDp = OverlayPreferences.getBreadcrumbOffsetXDp(context),
            breadcrumbOffsetYDp = OverlayPreferences.getBreadcrumbOffsetYDp(context),
            rightSwipeFullShadeEnabled = OverlayPreferences.isRightSwipeFullShadeEnabled(context),
            wakeOnProximityBlackout = OverlayPreferences.isWakeOnProximityBlackoutEnabled(context),
            songChangeAlertMode = OverlayPreferences.getSongChangeAlertMode(context),
            expandedShowTrackInfo = expandedVisibility.trackInfo,
            expandedShowProgress = expandedVisibility.progress,
            expandedShowMainControls = expandedVisibility.mainControls,
            expandedShowSkipPrevious = expandedVisibility.skipPrevious,
            expandedShowPlayPause = expandedVisibility.playPause,
            expandedShowSkipNext = expandedVisibility.skipNext,
            expandedShowAppActions = expandedVisibility.appActions,
            expandedShowVisualizer = expandedVisibility.visualizer,
            expandedShowBpm = expandedVisibility.bpm,
            expandedShowPlaybackSpeed = expandedVisibility.playbackSpeed,
            expandedShowSessionSwitcher = expandedVisibility.sessionSwitcher,
            expandedShowUpNext = expandedVisibility.upNext,
            expandedShowSyncedLyrics = expandedVisibility.syncedLyrics,
            visualizerPreviewFallback = OverlayPreferences.isVisualizerPreviewFallbackEnabled(context),
            visualizerBpmFallback = OverlayPreferences.isVisualizerBpmFallbackEnabled(context),
            previewAudioSource = OverlayPreferences.getPreviewAudioSource(context),
            activitiesEnabled = activities.enabled,
            activityLiveUpdates = activities.liveUpdates,
            activityProgress = activities.progress,
            activityNavigation = activities.navigation,
            activityCalls = activities.calls,
            activityTimers = activities.timers,
            activityScreenRecording = activities.screenRecording,
            activityMessages = activities.messages,
            activityBatteryCharging = activities.batteryCharging,
            activityBatteryLow = activities.batteryLow,
            activitySoundMode = activities.soundMode,
            activityDnd = activities.dnd,
            activityBluetooth = activities.bluetooth,
            activityAudioOutput = activities.audioOutput,
            activitySystemStatus = activities.systemStatus,
            activityChargeLimitAlert = activities.chargeLimitAlert,
            activityChargeLimitPercent = activities.chargeLimitPercent,
            activityLowBatteryThresholdPercent = activities.lowBatteryThresholdPercent,
            activityPermanentCharging = activities.permanentCharging,
            activityPermanentLowBattery = activities.permanentLowBattery,
            activityPermanentSoundMode = activities.permanentSoundMode,
            activityPermanentDnd = activities.permanentDnd,
            activityPermanentBluetooth = activities.permanentBluetooth,
            activityPermanentAudioOutput = activities.permanentAudioOutput,
            activityPermanentSystemStatus = activities.permanentSystemStatus,
            activityAutoExpandLiveUpdates = activities.autoExpandLiveUpdates,
            activityAutoExpandLiveUpdatesOnChange = activities.autoExpandLiveUpdatesOnChange,
            activityAutoExpandProgress = activities.autoExpandProgress,
            activityAutoExpandNavigation = activities.autoExpandNavigation,
            activityAutoExpandCalls = activities.autoExpandCalls,
            activityAutoExpandTimers = activities.autoExpandTimers,
            activityAutoExpandScreenRecording = activities.autoExpandScreenRecording,
            activityAutoExpandMessages = activities.autoExpandMessages,
            activityAutoExpandCharging = activities.autoExpandCharging,
            activityAutoExpandLowBattery = activities.autoExpandLowBattery,
            activityAutoExpandChargeLimit = activities.autoExpandChargeLimit,
            activityAutoExpandSoundMode = activities.autoExpandSoundMode,
            activityAutoExpandDnd = activities.autoExpandDnd,
            activityAutoExpandBluetooth = activities.autoExpandBluetooth,
            activityAutoExpandAudioOutput = activities.autoExpandAudioOutput,
            activityAutoExpandSystemStatus = activities.autoExpandSystemStatus,
            activityTurnDistanceMeters = activities.turnDistanceMeters,
            activityAlarmWindowHours = activities.alarmWindowHours,
            activityCalendarWindowMinutes = activities.calendarWindowMinutes,
            activityCalendarAllDay = activities.calendarAllDay,
            activityAlarmRemaining = activities.alarmRemaining,
            activityWeakSignal = activities.weakSignal,
            activityStorageThresholdPercent = activities.storageThresholdPercent,
            activityNetworkSpeed = activities.networkSpeed,
            activitySpeedTransfersOnly = activities.speedTransfersOnly,
            activityWifiAnnouncements = activities.wifiAnnouncements,
            activityPinnedClock = activities.pinnedClock,
            activityWorldClockEnabled = activities.worldClockEnabled,
            activityWorldClockZone = activities.worldClockZone,
            activityPinnedBattery = activities.pinnedBattery,
            activityPinnedBatteryLowOnly = activities.pinnedBatteryLowOnly,
            activityLockIndicator = activities.lockIndicator,
            activityHotspotUsage = activities.hotspotUsage,
            activityStillWhenIdle = activities.stillWhenIdle,
            activityProgressOutline = activities.progressOutline,
            activityMinimizeStatusBarLiveUpdates = activities.minimizeStatusBarLiveUpdates,
            activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked = activities.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
            activityUseAppColorForIcons = activities.useAppColorForIcons,
            activityAmbientGlow = activities.ambientGlow,
            activityButtonBackground = activities.buttonStyle.skipBackground,
            activityButtonCornerRadius = activities.buttonStyle.cornerRadiusDp,
            activityButtonM3Group = activities.buttonStyle.material3ButtonGroup,
            activityButtonColorMode = activities.buttonStyle.buttonColorMode,
            activityAlwaysShowSecondaryInfoIds = activities.alwaysShowSecondaryInfoIds,
            activityCollapseRightWingIds = activities.collapseRightWingIds,
            islandPriorityOrder = OverlayPreferences.getIslandPriorityOrder(context),
            expandedListPriorityOrder = OverlayPreferences.getExpandedListPriorityOrder(context),
            cutoutManualEnabled = if (includeCutout) cutout.isManualEnabled else null,
            cutoutOffsetX = if (includeCutout) cutout.offsetX else null,
            cutoutOffsetY = if (includeCutout) cutout.offsetY else null,
            cutoutDiameterDp = if (includeCutout) cutout.customDiameterDp else null,
            cutoutProfiles = cutoutProfiles?.takeIf { it.isNotEmpty() },
            appBlacklistEnabled = if (includeBlacklist) OverlayPreferences.isAppBlacklistEnabled(context) else null,
            blacklistedPackages = if (includeBlacklist) OverlayPreferences.getBlacklistedPackages(context) else null,
            mutedNotificationChannels = if (includeBlacklist) OverlayPreferences.getMutedNotificationChannels(context) else null,
            customIslandsJson = portableCustomIslandsJson,
            automationIntentsEnabled = OverlayPreferences.isAutomationIntentsEnabled(context),
        )
        return toJson(config)
    }

    fun applyToPreferences(
        context: Context,
        config: IslandBackupConfig,
        includeCutout: Boolean = true,
        includeCustomIslands: Boolean = true,
        includeBlacklist: Boolean = true,
    ): BackupRestoreSummary = applyToPreferences(
        context, BackupRestorePlan(config, includeCutout, includeCustomIslands, includeBlacklist),
    ).summary

    internal fun applyToPreferences(context: Context, plan: BackupRestorePlan): BackupRestoreResult {
        val config = plan.config
        OverlayPreferences.withBatchEdit(context) {
            applyVisualAppearance(context, config)
            OverlayPreferences.setMinimizedMaxWidthPercent(context, config.minimizedMaxWidthPercent)
            OverlayPreferences.setMusicPauseTimeoutSeconds(context, config.musicPauseTimeoutSeconds)
            OverlayPreferences.setMusicQuickSeekSeconds(context, config.musicQuickSeekSeconds)
            OverlayPreferences.setMusicSecondaryBubbleSwipeControlEnabled(context, config.musicSecondaryBubbleSwipeControl)
            OverlayPreferences.setMusicAlwaysShowSecondaryInfoEnabled(context, config.musicAlwaysShowSecondaryInfo)
            OverlayPreferences.setMusicCollapseRightWingEnabled(context, config.musicCollapseRightWing)
            OverlayPreferences.setFlashlightAlwaysShowSecondaryInfoEnabled(context, config.flashlightAlwaysShowSecondaryInfo)
            OverlayPreferences.setFlashlightCollapseRightWingEnabled(context, config.flashlightCollapseRightWing)
            OverlayPreferences.setTapToExpandEnabled(context, config.tapToExpand)
            OverlayPreferences.setHapticMode(context, config.hapticMode)
            OverlayPreferences.setExpandedAutoCollapseSeconds(context, config.expandedAutoCollapseSeconds)
            OverlayPreferences.setHoldToExpandDurationMs(context, config.holdToExpandDurationMs)
            OverlayPreferences.setWideIdleSwipeEnabled(context, config.wideIdleSwipe)
            OverlayPreferences.setSwipeDownSensitivity(context, config.swipeDownSensitivity)
            OverlayPreferences.setAnimationSpeed(context, config.animationSpeed)
            OverlayPreferences.setHideWhenScreenOffEnabled(context, config.hideWhenScreenOff)
            OverlayPreferences.setHideOnLockScreenEnabled(context, config.hideOnLockScreen)
            OverlayPreferences.setExpandedListLayout(context, ambient = false, config.lockListLayout)
            OverlayPreferences.setExpandedListLayout(context, ambient = true, config.ambientListLayout)
            OverlayPreferences.setFingerprintOpening(context, config.fingerprintOpening)
            OverlayPreferences.setExpandedIslandList(context, config.expandedIslandList)
            OverlayPreferences.setHideInFullscreenEnabled(context, config.hideInFullscreen)
            OverlayPreferences.setHideInLandscapeEnabled(context, config.hideInLandscape)
            OverlayPreferences.setHideInDndEnabled(context, config.hideInDnd)
            OverlayPreferences.setHideInRelatedAppEnabled(context, config.hideInRelatedApp)
            OverlayPreferences.setBreadcrumbsEnabled(context, config.breadcrumbsEnabled)
            OverlayPreferences.setBreadcrumbOffsetXDp(context, config.breadcrumbOffsetXDp)
            OverlayPreferences.setBreadcrumbOffsetYDp(context, config.breadcrumbOffsetYDp)
            OverlayPreferences.setRightSwipeFullShadeEnabled(context, config.rightSwipeFullShadeEnabled)
            OverlayPreferences.setWakeOnProximityBlackoutEnabled(context, config.wakeOnProximityBlackout)
            OverlayPreferences.setSongChangeAlertMode(context, config.songChangeAlertMode)
            OverlayPreferences.setExpandedElementVisibility(
                context,
                OverlayPreferences.ExpandedElementVisibility(
                    trackInfo = config.expandedShowTrackInfo,
                    progress = config.expandedShowProgress,
                    mainControls = config.expandedShowMainControls,
                    skipPrevious = config.expandedShowSkipPrevious,
                    playPause = config.expandedShowPlayPause,
                    skipNext = config.expandedShowSkipNext,
                    appActions = config.expandedShowAppActions,
                    visualizer = config.expandedShowVisualizer,
                    bpm = config.expandedShowBpm,
                    playbackSpeed = config.expandedShowPlaybackSpeed,
                    sessionSwitcher = config.expandedShowSessionSwitcher,
                    upNext = config.expandedShowUpNext,
                    syncedLyrics = config.expandedShowSyncedLyrics,
                ),
            )
            OverlayPreferences.setVisualizerPreviewFallbackEnabled(context, config.visualizerPreviewFallback)
            OverlayPreferences.setVisualizerBpmFallbackEnabled(context, config.visualizerBpmFallback)
            OverlayPreferences.setPreviewAudioSource(context, config.previewAudioSource)
            OverlayPreferences.setNotificationActivitySettings(
                context,
                NotificationActivitySettings(
                    enabled = config.activitiesEnabled,
                    liveUpdates = config.activityLiveUpdates,
                    progress = config.activityProgress,
                    navigation = config.activityNavigation,
                    calls = config.activityCalls,
                    timers = config.activityTimers,
                    screenRecording = config.activityScreenRecording,
                    messages = config.activityMessages,
                    batteryCharging = config.activityBatteryCharging,
                    batteryLow = config.activityBatteryLow,
                    soundMode = config.activitySoundMode,
                    dnd = config.activityDnd,
                    bluetooth = config.activityBluetooth,
                    audioOutput = config.activityAudioOutput,
                    systemStatus = config.activitySystemStatus,
                    chargeLimitAlert = config.activityChargeLimitAlert,
                    chargeLimitPercent = config.activityChargeLimitPercent,
                    lowBatteryThresholdPercent = config.activityLowBatteryThresholdPercent,
                    permanentCharging = config.activityPermanentCharging,
                    permanentLowBattery = config.activityPermanentLowBattery,
                    permanentSoundMode = config.activityPermanentSoundMode,
                    permanentDnd = config.activityPermanentDnd,
                    permanentBluetooth = config.activityPermanentBluetooth,
                    permanentAudioOutput = config.activityPermanentAudioOutput,
                    permanentSystemStatus = config.activityPermanentSystemStatus,
                    autoExpandLiveUpdates = config.activityAutoExpandLiveUpdates,
                    autoExpandLiveUpdatesOnChange = config.activityAutoExpandLiveUpdatesOnChange,
                    autoExpandProgress = config.activityAutoExpandProgress,
                    autoExpandNavigation = config.activityAutoExpandNavigation,
                    autoExpandCalls = config.activityAutoExpandCalls,
                    autoExpandTimers = config.activityAutoExpandTimers,
                    autoExpandScreenRecording = config.activityAutoExpandScreenRecording,
                    autoExpandMessages = config.activityAutoExpandMessages,
                    autoExpandCharging = config.activityAutoExpandCharging,
                    autoExpandLowBattery = config.activityAutoExpandLowBattery,
                    autoExpandChargeLimit = config.activityAutoExpandChargeLimit,
                    autoExpandSoundMode = config.activityAutoExpandSoundMode,
                    autoExpandDnd = config.activityAutoExpandDnd,
                    autoExpandBluetooth = config.activityAutoExpandBluetooth,
                    autoExpandAudioOutput = config.activityAutoExpandAudioOutput,
                    autoExpandSystemStatus = config.activityAutoExpandSystemStatus,
                    turnDistanceMeters = config.activityTurnDistanceMeters,
                    alarmWindowHours = config.activityAlarmWindowHours,
                    calendarWindowMinutes = config.activityCalendarWindowMinutes,
                    calendarAllDay = config.activityCalendarAllDay,
                    alarmRemaining = config.activityAlarmRemaining,
                    weakSignal = config.activityWeakSignal,
                    storageThresholdPercent = config.activityStorageThresholdPercent,
                    networkSpeed = config.activityNetworkSpeed,
                    speedTransfersOnly = config.activitySpeedTransfersOnly,
                    wifiAnnouncements = config.activityWifiAnnouncements,
                    pinnedClock = config.activityPinnedClock,
                    worldClockEnabled = config.activityWorldClockEnabled,
                    worldClockZone = config.activityWorldClockZone,
                    pinnedBattery = config.activityPinnedBattery,
                    pinnedBatteryLowOnly = config.activityPinnedBatteryLowOnly,
                    lockIndicator = config.activityLockIndicator,
                    hotspotUsage = config.activityHotspotUsage,
                    stillWhenIdle = config.activityStillWhenIdle,
                    progressOutline = config.activityProgressOutline,
                    minimizeStatusBarLiveUpdates = config.activityMinimizeStatusBarLiveUpdates,
                    minimizeStatusBarLiveUpdatesOnlyWhenUnlocked = config.activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked,
                    useAppColorForIcons = config.activityUseAppColorForIcons,
                    ambientGlow = config.activityAmbientGlow,
                    buttonStyle = OverlayPreferences.PlaybackControlsStyle(
                        skipBackground = config.activityButtonBackground,
                        cornerRadiusDp = config.activityButtonCornerRadius.coerceIn(0f, 32f),
                        material3ButtonGroup = config.activityButtonM3Group,
                        buttonColorMode = config.activityButtonColorMode,
                    ),
                    alwaysShowSecondaryInfoIds = config.activityAlwaysShowSecondaryInfoIds,
                    collapseRightWingIds = config.activityCollapseRightWingIds,
                ),
            )
            OverlayPreferences.setIslandPriorityOrder(context, config.islandPriorityOrder)
            OverlayPreferences.setExpandedListPriorityOrder(context, config.expandedListPriorityOrder)
            OverlayPreferences.setAutomationIntentsEnabled(context, config.automationIntentsEnabled)

            plan.profiles?.let { OverlayPreferences.setAllCutoutProfiles(context, it) }
            plan.manualCutoutEnabled?.let { enabled ->
                val current = OverlayPreferences.getCutoutConfig(context)
                OverlayPreferences.setCutoutConfig(
                    context,
                    current.copy(
                        isManualEnabled = enabled,
                        offsetX = config.cutoutOffsetX ?: current.offsetX,
                        offsetY = config.cutoutOffsetY ?: current.offsetY,
                        customDiameterDp = config.cutoutDiameterDp ?: current.customDiameterDp,
                    ),
                )
            }

            plan.blacklistEnabled?.let { OverlayPreferences.setAppBlacklistEnabled(context, it) }
            plan.blacklistedPackages?.let { OverlayPreferences.setBlacklistedPackages(context, it) }
            plan.mutedChannels?.let { OverlayPreferences.setMutedNotificationChannels(context, it) }
        }

        var restoredCustomIslands = 0
        var islandsFailed = false
        plan.customIslands?.let { decoded ->
            if (CustomIslandStore.replacePortableIslands(
                    islands = decoded.islands,
                    activeIds = decoded.activeIds,
                    swipeDownId = decoded.swipeDownId,
                )
            ) {
                restoredCustomIslands = decoded.islands.size
            } else {
                islandsFailed = true
            }
        }

        val summary = BackupRestoreSummary(
            restoredCustomIslands = restoredCustomIslands,
            restoredBlacklistedApps = plan.blacklistedPackages?.size ?: 0,
            restoredMutedChannels = plan.mutedChannels?.size ?: 0,
            restoredCutoutProfiles = plan.profiles?.size ?: if (plan.manualCutoutEnabled != null) 1 else 0,
        )
        return BackupRestoreResult(summary, islandsFailed)
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        if (name.isNullOrBlank()) default else enumValues<T>().firstOrNull { it.name == name } ?: default
}
