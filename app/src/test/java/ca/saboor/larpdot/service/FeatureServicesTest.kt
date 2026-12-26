package ca.saboor.larpdot.service

import android.app.NotificationManager
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import org.junit.Assert.*
import org.junit.Test

class FeatureServicesTest {

    @Test fun audioOutputPrefersExternalRoutesInPriorityOrder() {
        val speaker = selectPrimaryAudioOutput(emptyList())
        assertEquals(AudioOutputKind.PHONE_SPEAKER, speaker.kind)
        assertFalse(speaker.isExternal)

        val usb = AudioOutputDevice("usb:1", "USB-C DAC", AudioOutputKind.USB_AUDIO, true)
        val buds = AudioOutputDevice("bt:1", "Pixel Buds Pro", AudioOutputKind.BLUETOOTH_AUDIO, true)
        val car = AudioOutputDevice("car:1", "Car Audio", AudioOutputKind.CAR_AUDIO, true)

        assertEquals(usb, selectPrimaryAudioOutput(listOf(usb)))
        assertEquals(buds, selectPrimaryAudioOutput(listOf(usb, buds)))
        assertEquals(car, selectPrimaryAudioOutput(listOf(usb, buds, car)))
    }

    @Test fun batteryFormatterHandlesUnitsTimeAndChargeLimit() {
        // Microamps (Pixel/standard HAL) and milliamps (legacy HAL)
        val microAmpWatts = BatteryStatusFormatter.estimateChargingWatts(-4_500_000, 4_200)!!
        assertEquals(18.9f, microAmpWatts, 0.2f)
        assertEquals("Fast Charging", BatteryStatusFormatter.classifyChargingTitle(microAmpWatts))

        val superFastWatts = BatteryStatusFormatter.estimateChargingWatts(7_000_000, 4_300)!!
        assertEquals("Super Fast Charging", BatteryStatusFormatter.classifyChargingTitle(superFastWatts))

        val milliAmpWatts = BatteryStatusFormatter.estimateChargingWatts(2_000, 4_000)!!
        assertEquals(8.0f, milliAmpWatts, 0.1f)
        assertEquals("Charging", BatteryStatusFormatter.classifyChargingTitle(milliAmpWatts))

        assertNull(BatteryStatusFormatter.estimateChargingWatts(0, 4_000))
        assertEquals("1h 15m left", BatteryStatusFormatter.formatTimeRemaining(75 * 60_000L))
        assertEquals("42m left", BatteryStatusFormatter.formatTimeRemaining(42 * 60_000L))
        assertEquals("< 1m left", BatteryStatusFormatter.formatTimeRemaining(20_000L))
        assertNull(BatteryStatusFormatter.formatTimeRemaining(-1L))

        assertEquals(
            "64% • 27W • 24m left",
            BatteryStatusFormatter.buildChargingSubtitle(64, 27.1f, 24 * 60_000L),
        )
        assertEquals(
            "64% • 27W • 24m left • 34°C",
            BatteryStatusFormatter.buildChargingSubtitle(64, 27.1f, 24 * 60_000L, 34.2f),
        )
        assertEquals(
            "82% • 18W • 43°C (Warm)",
            BatteryStatusFormatter.buildChargingSubtitle(82, 18.0f, -1L, 42.6f),
        )
        assertEquals(36.5f, BatteryStatusFormatter.tenthsCelsiusToCelsius(365)!!, 0.01f)
        assertNull(BatteryStatusFormatter.tenthsCelsiusToCelsius(0))
        assertNull(BatteryStatusFormatter.tenthsCelsiusToCelsius(9999))
        assertFalse(BatteryStatusFormatter.isBatteryWarm(38.0f))
        assertTrue(BatteryStatusFormatter.isBatteryWarm(42.0f))

        assertTrue(BatteryStatusFormatter.shouldTriggerChargeLimit(true, 80, 80, false))
        assertFalse(BatteryStatusFormatter.shouldTriggerChargeLimit(true, 79, 80, false))
        assertFalse(BatteryStatusFormatter.shouldTriggerChargeLimit(true, 85, 80, true))
        assertFalse(BatteryStatusFormatter.shouldTriggerChargeLimit(false, 90, 80, false))
    }

    @Test fun fullscreenDetectorClassifiesImmersiveAndGames() {
        assertTrue(FullscreenStateTracker.isWindowCoveringScreen(0, 0, 1080, 2400, 1080, 2400))
        assertFalse(FullscreenStateTracker.isWindowCoveringScreen(0, 100, 1080, 2400, 1080, 2400))
        assertTrue(FullscreenStateTracker.isFullscreenState(appCoversFullScreen = true, statusBarVisible = false, isGame = false))
        assertFalse(FullscreenStateTracker.isFullscreenState(appCoversFullScreen = true, statusBarVisible = true, isGame = false))
        assertTrue(FullscreenStateTracker.isFullscreenState(appCoversFullScreen = false, statusBarVisible = true, isGame = true))
    }

    @Test fun flashlightTileSubtitleReflectsAvailabilityBoostAndStrength() {
        assertEquals(
            "Unavailable",
            formatFlashlightTileSubtitle(false, false, false, true, 5, 10),
        )
        assertEquals(
            "Off",
            formatFlashlightTileSubtitle(true, false, false, true, 5, 10),
        )
        assertEquals(
            "50%",
            formatFlashlightTileSubtitle(true, true, false, true, 5, 10),
        )
        assertEquals(
            "Boost • 100%",
            formatFlashlightTileSubtitle(true, true, true, true, 10, 10),
        )
        assertEquals(
            "On",
            formatFlashlightTileSubtitle(true, true, false, false, 1, 1),
        )
    }

    @Test fun automaticExpandedRadiusAndDynamicOutlineSurviveBackupAndDefaults() {
        val defaults = IslandBackupConfig()
        assertEquals(OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS, defaults.islandCornerRadius, 0f)
        assertEquals(defaults, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(defaults)))
        val withoutRadius = IslandConfigurationBackup.fromJson("""{"compactCornerRadius": 12}""")
        assertEquals(defaults.islandCornerRadius, requireNotNull(withoutRadius).islandCornerRadius, 0f)
        assertEquals(OverlayPreferences.IslandOutlineMode.DYNAMIC, withoutRadius.islandOutlineMode)
        assertTrue(withoutRadius.tintIslandOutline)
        assertTrue(withoutRadius.dodgeStatusBarIcons)
        assertFalse(withoutRadius.wideIdleSwipe)
    }

    @Test fun automaticPositionsUseThePlaybackRowOnNarrowScreens() {
        val defaults = IslandBackupConfig()
        val playPause = defaults.expandedPlayPausePosition
        val skip = defaults.expandedSkipPosition
        assertEquals(OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW, playPause.resolve(360))
        assertEquals(OverlayPreferences.ExpandedSkipPosition.PLAYBACK_ROW, skip.resolve(360))
        assertEquals(OverlayPreferences.ExpandedPlayPausePosition.HEADER, playPause.resolve(448))
        assertEquals(OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS, skip.resolve(448))
        assertEquals(
            OverlayPreferences.ExpandedPlayPausePosition.HEADER,
            OverlayPreferences.ExpandedPlayPausePosition.HEADER.resolve(360),
        )
        assertEquals(
            OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS,
            OverlayPreferences.ExpandedSkipPosition.BESIDE_PROGRESS.resolve(360),
        )
    }

    @Test fun legacyBubbleMotionPreferenceIsIgnoredOnImportAndOmittedFromBackups() {
        val imported = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"liquidBubbleMotion":false,"islandSpacingDp":4}""",
        ))
        assertEquals(4f, imported.islandSpacingDp, 0f)
        assertFalse(IslandConfigurationBackup.toJson(imported).contains("liquidBubbleMotion"))
    }

    @Test fun existingHapticsChoicesAndPlayfulModeSurviveBackups() {
        fun restore(json: String) = requireNotNull(IslandConfigurationBackup.fromJson(json)).hapticMode
        assertEquals(OverlayPreferences.HapticMode.OFF, restore("""{"hapticsEnabled":false}"""))
        assertEquals(OverlayPreferences.HapticMode.ON, restore("""{"hapticsEnabled":true}"""))
        assertEquals(OverlayPreferences.HapticMode.ON, IslandBackupConfig().hapticMode)
        for (mode in OverlayPreferences.HapticMode.entries) {
            val json = IslandConfigurationBackup.toJson(IslandBackupConfig(hapticMode = mode))
            assertEquals(mode, restore(json))
        }
    }

    @Test fun globalTextSizeSurvivesBackupAndDefaultsToSystemScale() {
        val scaled = IslandBackupConfig(textSizePercent = 85f)
        assertEquals(scaled, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(scaled)))
        val olderBackup = requireNotNull(IslandConfigurationBackup.fromJson("""{"islandSpacingDp": 4}"""))
        assertEquals(100f, olderBackup.textSizePercent, 0f)
    }

    @Test fun legacyExpandedPlayerLayoutsImportAsIndividualOptions() {
        val expressive = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"expandedPlayerLayout":"MATERIAL_3_EXPRESSIVE"}"""),
        )
        assertEquals(0f, expressive.expandedPlayerWidthFraction, 0f)
        assertEquals(OverlayPreferences.ExpandedArtworkPosition.ABOVE, expressive.expandedArtworkPosition)
        assertEquals(OverlayPreferences.ExpandedAppActionsPosition.BELOW, expressive.expandedAppActionsPosition)
        assertEquals(OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW, expressive.expandedPlayPausePosition)
        assertEquals(OverlayPreferences.ExpandedSkipPosition.PLAYBACK_ROW, expressive.expandedSkipPosition)
        assertEquals(OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST, expressive.expandedBpmPosition)

        val iphone = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"expandedPlayerLayout":"IPHONE"}"""),
        )
        assertEquals(1f, iphone.expandedPlayerWidthFraction, 0f)
        assertEquals(OverlayPreferences.ExpandedArtworkPosition.BESIDE, iphone.expandedArtworkPosition)
        assertEquals(OverlayPreferences.ExpandedAppActionsPosition.BESIDE, iphone.expandedAppActionsPosition)

        val custom = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"expandedPlayerLayout":"CUSTOM","expandedPlayerWidth":"COMPACT","expandedArtworkPosition":"ABOVE","expandedAppActionsPosition":"BELOW"}""",
        ))
        assertEquals(expressive, custom)

        val android = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"expandedPlayerLayout":"ANDROID_MEDIA_CONTROLS","expandedPlayerWidth":"COMPACT","expandedArtworkPosition":"ABOVE","expandedAppActionsPosition":"BELOW"}""",
        ))
        assertEquals(IslandBackupConfig(), android)
        val previous = requireNotNull(IslandConfigurationBackup.fromJson("""{"expandedPlayerWidth":"COMPACT"}"""))
        assertEquals(0f, previous.expandedPlayerWidthFraction, 0f)
        val slider = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"expandedPlayerWidth":"COMPACT","expandedPlayerWidthFraction":0.43}""",
        ))
        assertEquals(0.43f, slider.expandedPlayerWidthFraction, 0f)
        assertFalse(IslandConfigurationBackup.toJson(custom).contains("expandedPlayerLayout"))
    }

    @Test fun legacyMusicAccentSettingsImportAsSolidOrWhite() {
        val backup = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"progressBarAccentColor":true,"playbackPlayPauseAccent":false,"trackInfoTitleAccent":true}""",
        ))
        assertEquals(OverlayPreferences.MusicColorMode.SOLID, backup.progressBarColorMode)
        assertEquals(OverlayPreferences.MusicColorMode.WHITE, backup.playPauseColorMode)
        assertEquals(OverlayPreferences.MusicColorMode.SOLID, backup.trackTitleColorMode)
        assertEquals(OverlayPreferences.MusicColorMode.GRADIENT, backup.visualizerColorMode)
    }

    @Test fun legacyFlashlightLayoutBackupsImportAsBeamStyleAndOrientation() {
        val slider = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"flashlightExpandedStyle":"SLIDER"}"""),
        )
        assertEquals(OverlayPreferences.FlashlightBeamStyle.SLIDER, slider.flashlightBeamStyle)
        assertEquals(OverlayPreferences.FlashlightOrientation.HORIZONTAL, slider.flashlightOrientation)

        val blurredBeam = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"flashlightExpandedStyle":"BEAM","flashlightBeamBlur":true}"""),
        )
        assertEquals(OverlayPreferences.FlashlightBeamStyle.BLURRED, blurredBeam.flashlightBeamStyle)
        assertEquals(OverlayPreferences.FlashlightOrientation.VERTICAL, blurredBeam.flashlightOrientation)

        val regularBeam = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"flashlightExpandedStyle":"BEAM","flashlightBeamBlur":false}"""),
        )
        assertEquals(OverlayPreferences.FlashlightBeamStyle.REGULAR, regularBeam.flashlightBeamStyle)
        assertEquals(OverlayPreferences.FlashlightOrientation.VERTICAL, regularBeam.flashlightOrientation)

        val json = IslandConfigurationBackup.toJson(blurredBeam)
        assertFalse(json.contains("flashlightExpandedStyle"))
        assertFalse(json.contains("flashlightBeamBlur"))
        assertFalse(json.contains("flashlightBeamAccentColor"))
    }

    @Test fun backdropBlurModeMigratesTheLegacyToggle() {
        val legacyEnabled = requireNotNull(IslandConfigurationBackup.fromJson("""{"backdropBlurEnabled":true}"""))
        val legacyDisabled = requireNotNull(IslandConfigurationBackup.fromJson("""{"backdropBlurEnabled":false}"""))
        val full = requireNotNull(
            IslandConfigurationBackup.fromJson("""{"backdropBlurMode":"FULL","backdropBlurEnabled":false}"""),
        )

        assertEquals(OverlayPreferences.BackdropBlurMode.LITE, legacyEnabled.backdropBlurMode)
        assertEquals(OverlayPreferences.BackdropBlurMode.OFF, legacyDisabled.backdropBlurMode)
        assertEquals(OverlayPreferences.BackdropBlurMode.FULL, full.backdropBlurMode)
    }

    @Test fun musicBackgroundKeepsLegacySolidColorsAndUsesBlackUnderArtwork() {
        val solid = requireNotNull(IslandConfigurationBackup.fromJson(
            """{"expandedAlbumArtStyle":"NONE","musicExpandedBackgroundColor":"custom:2878a9","albumArtGlowEnabled":true}""",
        ))
        val customColor = OverlayPreferences.IslandBackgroundColorSetting(
            mode = OverlayPreferences.IslandBackgroundColorMode.CUSTOM,
            rgb = 0x2878a9,
        )
        assertEquals(customColor, solid.musicExpandedBackground.baseColor)
        val json = IslandConfigurationBackup.toJson(solid)
        assertFalse(json.contains("albumArtGlowEnabled"))
        assertEquals(solid, IslandConfigurationBackup.fromJson(json))

        val default = OverlayPreferences.MusicExpandedBackground.fromSaved(null, null)
        assertEquals(OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND, default.artworkStyle)
        for (style in OverlayPreferences.ExpandedBackgroundStyle.entries) {
            if (style == OverlayPreferences.ExpandedBackgroundStyle.NONE) continue
            val artwork = solid.musicExpandedBackground.copy(artworkStyle = style)
            assertEquals(OverlayPreferences.IslandBackgroundColorMode.BLACK, artwork.baseColor.mode)
        }
    }

    @Test fun visualizerFallbacksAreIndependentAndOldModesUseAutomaticDefaults() {
        for (mode in listOf("SIMULATED", "BPM", "DEVICE_AUDIO", "AUDIO_PREVIEW")) {
            val old = IslandConfigurationBackup.fromJson("""{"visualizerMode":"$mode","previewAudioSource":"DEVICE"}""")!!
            assertTrue(old.visualizerPreviewFallback)
            assertTrue(old.visualizerBpmFallback)
            assertEquals(OverlayPreferences.PreviewAudioSource.AUTO, old.previewAudioSource)
        }
        val config = IslandBackupConfig(visualizerPreviewFallback = true, visualizerBpmFallback = false)
        val json = IslandConfigurationBackup.toJson(config)
        assertFalse(json.contains("visualizerMode"))
        assertEquals(config, IslandConfigurationBackup.fromJson(json))
    }

    @Test fun themePresetsRoundTripThroughJson() {
        val original = IslandBackupConfig(
            islandOutlineMode = OverlayPreferences.IslandOutlineMode.DYNAMIC,
            tintIslandOutline = true,
            expandedPlayerWidthFraction = 0.43f,
            expandedArtworkPosition = OverlayPreferences.ExpandedArtworkPosition.ABOVE,
            expandedAppActionsPosition = OverlayPreferences.ExpandedAppActionsPosition.BELOW,
            expandedArtworkSize = OverlayPreferences.ExpandedArtworkSize.REGULAR,
            expandedPlayPausePosition = OverlayPreferences.ExpandedPlayPausePosition.PLAYBACK_ROW,
            expandedSkipPosition = OverlayPreferences.ExpandedSkipPosition.PLAYBACK_ROW,
            expandedBpmPosition = OverlayPreferences.ExpandedBpmPosition.TOP_LEFT,
            expandedAudioOutputPosition = OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_APP_ACTIONS,
            audioOutputBackground = false,
            bpmChipBackground = false,
            expandedTrackTextSize = OverlayPreferences.ExpandedTrackTextSize.REGULAR,
            expandedVisualizerStyle = OverlayPreferences.ExpandedVisualizerStyle.SLIM,
            expandedVisualizerPosition = OverlayPreferences.ExpandedVisualizerPosition.BESIDE_PLAYBACK,
            compactCornerRadius = 54f,
            dodgeStatusBarIcons = false,
            smallerBubblesMode = OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE,
            islandSpacingDp = 12f,
            minimizedMaxWidthPercent = 84f,
            islandCornerRadius = 42f,
            islandSquircleEnabled = false,
            islandBackgroundColorRgb = 0x1A2233,
            islandBackgroundColorMaterialYou = true,
            expandedBackgroundOpacity = 0.6f,
            backdropBlurMode = OverlayPreferences.BackdropBlurMode.FULL,
            backdropBlurRadius = 36f,
            cameraCoverStyle = OverlayPreferences.CameraCoverStyle.ELLIPTICAL,
            cameraCoverGradientEnd = 0.45f,
            cameraCoverSoftness = 0.8f,
            minimizedAlbumArtShape = OverlayPreferences.NestedAlbumArtShape.PENTAGON,
            minimizedAlbumArtRotation = 45f,
            showExpandedAlbumArt = false,
            expandedAlbumArtShape = OverlayPreferences.NestedAlbumArtShape.DIAMOND,
            expandedAlbumArtRotation = 15f,
            showProgressSquiggles = false,
            progressBarColorMode = OverlayPreferences.MusicColorMode.GRADIENT,
            playbackPlayPauseBg = false,
            playbackSkipBg = true,
            playbackCornerRadiusDp = 14f,
            playbackM3ButtonGroup = true,
            audioOutputStyle = OverlayPreferences.AudioOutputStyle.BUTTON,
            playPauseColorMode = OverlayPreferences.MusicColorMode.GRADIENT,
            trackInfoShowTitle = true,
            trackInfoShowArtist = false,
            trackInfoShowAlbum = true,
            trackInfoAlbumBesideArtist = true,
            trackTitleColorMode = OverlayPreferences.MusicColorMode.SOLID,
            trackDetailsColorMode = OverlayPreferences.MusicColorMode.GRADIENT,
            visualizerColorMode = OverlayPreferences.MusicColorMode.WHITE,
            expandedGlowLeft = false,
            expandedGlowRight = true,
            expandedGlowTop = true,
            expandedGlowBottom = false,
            minimizedBpmPulseEnabled = false,
            expandedBpmPulseEnabled = true,
            pulseAmount = 1.75f,
            waveformBandCount = 12,
            waveformBarWidth = 3.5f,
            waveformBarSpacing = 2.0f,
            flashlightBeamStyle = OverlayPreferences.FlashlightBeamStyle.SLIDER,
            flashlightOrientation = OverlayPreferences.FlashlightOrientation.HORIZONTAL,
            musicPauseTimeoutSeconds = 30,
            musicQuickSeekSeconds = 15,
            musicSecondaryBubbleSwipeControl = true,
            musicAlwaysShowSecondaryInfo = true,
            musicCollapseRightWing = true,
            flashlightAlwaysShowSecondaryInfo = true,
            flashlightCollapseRightWing = true,
            tapToExpand = true,
            hapticMode = OverlayPreferences.HapticMode.PLAYFUL,
            expandedAutoCollapseSeconds = 15,
            holdToExpandDurationMs = 550,
            wideIdleSwipe = true,
            swipeDownSensitivity = ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity.EASY,
            animationSpeed = OverlayPreferences.AnimationSpeed.SNAPPY,
            hideWhenScreenOff = false,
            hideOnLockScreen = true,
            hideInFullscreen = true,
            hideInLandscape = true,
            hideInDnd = true,
            hideInRelatedApp = false,
            breadcrumbsEnabled = false,
            breadcrumbOffsetXDp = 18f,
            breadcrumbOffsetYDp = 6f,
            rightSwipeFullShadeEnabled = true,
            wakeOnProximityBlackout = true,
            songChangeAlertMode = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            expandedShowTrackInfo = false,
            expandedShowProgress = false,
            expandedShowMainControls = true,
            expandedShowAppActions = false,
            expandedShowVisualizer = false,
            expandedShowBpm = false,
            visualizerPreviewFallback = false,
            previewAudioSource = OverlayPreferences.PreviewAudioSource.ITUNES,
            activitiesEnabled = true,
            activityProgress = false,
            activityNavigation = true,
            activityCalls = true,
            activityTimers = false,
            activityBatteryCharging = true,
            activityBatteryLow = false,
            activitySoundMode = true,
            activityDnd = false,
            activityBluetooth = true,
            activityAudioOutput = false,
            activityChargeLimitAlert = true,
            activityChargeLimitPercent = 85,
            activityLowBatteryThresholdPercent = 25,
            activityPermanentCharging = true,
            activityPermanentLowBattery = false,
            activityPermanentSoundMode = true,
            activityPermanentDnd = true,
            activityPermanentBluetooth = true,
            activityPermanentAudioOutput = false,
            activityAutoExpandLiveUpdates = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandLiveUpdatesOnChange = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandProgress = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandNavigation = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandCalls = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandTimers = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandCharging = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandLowBattery = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandChargeLimit = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandSoundMode = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandDnd = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityAutoExpandBluetooth = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
            activityAutoExpandAudioOutput = ca.saboor.larpdot.notification.AutoAlertMode.EXPAND,
            activityProgressOutline = false,
            activityMinimizeStatusBarLiveUpdates = true,
            activityMinimizeStatusBarLiveUpdatesOnlyWhenUnlocked = true,
            activityButtonBackground = false,
            activityButtonCornerRadius = 12f,
            activityButtonM3Group = true,
            activityButtonColorMode = OverlayPreferences.ButtonColorMode.MATERIAL_YOU,
            activityAlwaysShowSecondaryInfoIds = setOf("timers", "navigation", "charge_limit"),
            activityCollapseRightWingIds = setOf("timers", "bluetooth"),
            islandPriorityOrder = listOf(
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.NAVIGATION,
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.MEDIA,
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.SHORT_TERM_ALERTS,
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.LIVE_ACTIVITIES,
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.PINNED_SHORT_TERM,
                ca.saboor.larpdot.ui.overlay.IslandPriorityItem.FLASHLIGHT,
            ),
            cutoutManualEnabled = true,
            cutoutOffsetX = -4f,
            cutoutOffsetY = 6f,
            cutoutDiameterDp = 26f,
        )
        val json = IslandConfigurationBackup.toJson(original)
        val decoded = IslandConfigurationBackup.fromJson(json)
        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertNull(IslandConfigurationBackup.fromJson("not json"))
        assertNull(IslandConfigurationBackup.fromJson("""{"foo": "bar", "baz": 123}"""))

        // Verify bar spacing full 0..8dp range and charge limit 70..100% round-trip cleanly.
        val edgeSpacing = IslandBackupConfig(waveformBarSpacing = 0f, activityChargeLimitPercent = 70)
        assertEquals(edgeSpacing, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(edgeSpacing)))
        val wideSpacing = IslandBackupConfig(waveformBarSpacing = 7.5f, activityChargeLimitPercent = 100)
        assertEquals(wideSpacing, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(wideSpacing)))

        // Symmetric minimized music and flashlight side configs round-trip cleanly.
        val swappedSides = IslandBackupConfig(
            minimizedMusicLeftSide = OverlayPreferences.MinimizedMusicSideContent.VISUALIZER,
            minimizedMusicRightSide = OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART,
            minimizedFlashlightLeftSide = OverlayPreferences.MinimizedFlashlightSideContent.PERCENTAGE,
            minimizedFlashlightRightSide = OverlayPreferences.MinimizedFlashlightSideContent.ICON,
        )
        assertEquals(swappedSides, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(swappedSides)))

        val notch = IslandBackupConfig(
            islandCutoutMode = ca.saboor.larpdot.cutout.IslandCutoutMode.NOTCH,
            attachSecondaryBubbles = true,
            compactCornerRadius = 9f,
            notchUpperCornerRadius = 7f,
            notchLowerCornerRadius = 40f,
        )
        assertEquals(notch, IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(notch)))
        val olderNotchBackup = IslandConfigurationBackup.fromJson("""{"islandCutoutMode":"TEARDROP"}""")
        assertEquals(false, requireNotNull(olderNotchBackup).attachSecondaryBubbles)
        assertEquals(ca.saboor.larpdot.cutout.IslandCutoutMode.AUTO, olderNotchBackup.islandCutoutMode)

        // Animation speed scaling clamps cleanly
        assertEquals(259, ca.saboor.larpdot.ui.theme.LarpMotion.scaleIslandDuration(360, OverlayPreferences.AnimationSpeed.SNAPPY.durationMultiplier))
        assertEquals(360, ca.saboor.larpdot.ui.theme.LarpMotion.scaleIslandDuration(360, OverlayPreferences.AnimationSpeed.DEFAULT.durationMultiplier))
        assertEquals(475, ca.saboor.larpdot.ui.theme.LarpMotion.scaleIslandDuration(360, OverlayPreferences.AnimationSpeed.SMOOTH.durationMultiplier))
        assertEquals(60, ca.saboor.larpdot.ui.theme.LarpMotion.scaleIslandDuration(50, 0.5f))
    }

    @Test
    fun automaticAnimationSpeedFollowsHoldDurationWithinMotionLimits() {
        val automatic = OverlayPreferences.AnimationSpeed.AUTOMATIC
        assertEquals(automatic, OverlayPreferences.AnimationSpeed.fromKey(null))
        assertEquals(automatic, requireNotNull(IslandConfigurationBackup.fromJson("""{"holdToExpandDurationMs":450}""")).animationSpeed)
        assertEquals(0.5f, automatic.durationMultiplierFor(100), 0f)
        assertEquals(1f, automatic.durationMultiplierFor(300), 0f)
        assertEquals(1.5f, automatic.durationMultiplierFor(450), 0f)
        assertEquals(2f, automatic.durationMultiplierFor(1000), 0f)
        val balanced = OverlayPreferences.AnimationSpeed.fromKey("default")
        assertEquals(1f, balanced.durationMultiplierFor(450), 0f)
    }

    @Test
    fun configurationBackupValidatesTheFullJsonDocument() {
        assertNull(IslandConfigurationBackup.fromJson("""{"waveformBarSpacing": 3 bad}"""))
        assertNull(IslandConfigurationBackup.fromJson("""{"waveformBarSpacing": 3} {}"""))
        assertNull(IslandConfigurationBackup.fromJson("""{"unknown": {"waveformBarSpacing": 3}}"""))

        val config = IslandConfigurationBackup.fromJson(
            """{"waveformBarSpacing": 3e0, "cutoutOffsetX": 1e100, "cutoutOffsetY": "NaN", "unknown": [1, 2]}""",
        )
        assertNotNull(config)
        assertEquals(3f, config?.waveformBarSpacing)
        assertNull(config?.cutoutOffsetX)
        assertNull(config?.cutoutOffsetY)
    }

    @Test fun fullscreenAccessibilityThrottleCoalescesRapidBursts() {
        assertEquals(0L, DotAccessibilityService.fullscreenCheckDelayMs(nowMs = 1_000L, lastRunMs = 0L))
        assertEquals(0L, DotAccessibilityService.fullscreenCheckDelayMs(nowMs = 1_120L, lastRunMs = 1_000L))
        assertEquals(80L, DotAccessibilityService.fullscreenCheckDelayMs(nowMs = 1_040L, lastRunMs = 1_000L))
        assertEquals(120L, DotAccessibilityService.fullscreenCheckDelayMs(nowMs = 1_000L, lastRunMs = 1_000L))
    }

    @Test fun musicPauseGraceDelayResolvesTimeoutAndKeepForever() {
        assertEquals(5_000L, ca.saboor.larpdot.media.MediaPlaybackState.resolvePauseGraceDelayMs(5))
        assertEquals(30_000L, ca.saboor.larpdot.media.MediaPlaybackState.resolvePauseGraceDelayMs(30))
        assertEquals(60_000L, ca.saboor.larpdot.media.MediaPlaybackState.resolvePauseGraceDelayMs(60))
        assertNull(ca.saboor.larpdot.media.MediaPlaybackState.resolvePauseGraceDelayMs(0))
        assertNull(ca.saboor.larpdot.media.MediaPlaybackState.resolvePauseGraceDelayMs(-5))

        assertNull(resolveExpandedAutoCollapseDelayMs(0))
        assertNull(resolveExpandedAutoCollapseDelayMs(-10))
        assertEquals(10_000L, resolveExpandedAutoCollapseDelayMs(10))
    }

    @Test fun playPauseIconTintAdaptsToAccentLuminance() {
        assertEquals(
            androidx.compose.ui.graphics.Color.White,
            ca.saboor.larpdot.ui.overlay.playPauseIconTint(
                hasBackground = true,
                useAccentColor = true,
                accentColor = androidx.compose.ui.graphics.Color(0xFF1A1025),
            ),
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF1B1A1E),
            ca.saboor.larpdot.ui.overlay.playPauseIconTint(
                hasBackground = true,
                useAccentColor = true,
                accentColor = androidx.compose.ui.graphics.Color(0xFFFFE082),
            ),
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF4CAF50),
            ca.saboor.larpdot.ui.overlay.playPauseIconTint(
                hasBackground = false,
                useAccentColor = true,
                accentColor = androidx.compose.ui.graphics.Color(0xFF4CAF50),
            ),
        )
    }

    @Test fun bluetoothFilterHidesFindHubTrackersPhonesAndUnbondedPeers() {
        // Real accessories are shown: earbuds (even with Find Hub FMDN UUID), watches, controllers, BLE HID, LE Audio.
        assertTrue(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
                uuids = listOf(
                    "0000110b-0000-1000-8000-00805f9b34fb",
                    "0000feaa-0000-1000-8000-00805f9b34fb",
                ),
                displayName = "Pixel Buds Pro 2",
            ),
        )
        assertTrue(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.WEARABLE,
                uuids = emptyList(),
                displayName = "Saboor's Pixel Watch 5",
            ),
        )
        assertTrue(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.PERIPHERAL,
                uuids = emptyList(),
                displayName = "DualSense Wireless Controller",
            ),
        )
        assertTrue(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.UNCATEGORIZED,
                uuids = listOf("00001812-0000-1000-8000-00805f9b34fb"),
                displayName = "MX Master 3S",
            ),
        )
        assertTrue(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = null,
                uuids = listOf("0000184e-0000-1000-8000-00805f9b34fb"),
                displayName = "LE Audio Buds",
            ),
        )

        // Find Hub items (both unbonded BLE check-ins and bonded GATT-only trackers) are hidden.
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_NONE,
                majorDeviceClass = BluetoothClass.Device.Major.UNCATEGORIZED,
                uuids = listOf("0000feaa-0000-1000-8000-00805f9b34fb"),
                displayName = "Keys",
            ),
        )
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.UNCATEGORIZED,
                uuids = listOf(
                    "0000fe2c-0000-1000-8000-00805f9b34fb",
                    "0000feaa-0000-1000-8000-00805f9b34fb",
                    "15190001-12f4-c226-88ed-2ac5579f2a85",
                ),
                displayName = "Moto Tag",
            ),
        )
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.PERIPHERAL,
                uuids = listOf("15190001-12f4-c226-88ed-2ac5579f2a85"),
                displayName = "Pebblebee Clip",
            ),
        )

        // Phones, Phone Hub laptops, and unnamed / raw-MAC BLE devices are hidden.
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.PHONE,
                uuids = listOf("0000110a-0000-1000-8000-00805f9b34fb"),
                displayName = "Pixel 9 Pro",
            ),
        )
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.PHONE,
                uuids = emptyList(),
                displayName = "Pixel 9 Pro",
                isProfileAudioEvent = true,
            ),
        )
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.COMPUTER,
                uuids = emptyList(),
                displayName = "Chromebook",
            ),
        )
        assertFalse(
            shouldSurfaceBluetoothDevice(
                bondState = BluetoothDevice.BOND_BONDED,
                majorDeviceClass = BluetoothClass.Device.Major.AUDIO_VIDEO,
                uuids = emptyList(),
                displayName = "AA:BB:CC:DD:EE:FF",
            ),
        )
    }

    @Test fun dndFilterAndVolumePercentHelpersClassifyStatesCleanly() {
        val off = classifyDndFilter(NotificationManager.INTERRUPTION_FILTER_ALL)!!
        assertFalse(off.isActive)
        assertEquals("Do Not Disturb Off", off.title)

        val priority = classifyDndFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)!!
        assertTrue(priority.isActive)
        assertEquals("Do Not Disturb", priority.title)
        assertEquals("Priority interruptions only", priority.subtitle)

        val alarms = classifyDndFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)!!
        assertTrue(alarms.isActive)
        assertEquals("Alarms only", alarms.subtitle)

        val silence = classifyDndFilter(NotificationManager.INTERRUPTION_FILTER_NONE)!!
        assertTrue(silence.isActive)
        assertEquals("Total Silence", silence.title)

        assertNull(classifyDndFilter(NotificationManager.INTERRUPTION_FILTER_UNKNOWN))
    }

    @Test fun lowBatteryThresholdTriggersAndResetsWithHysteresis() {
        assertTrue(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = false, percent = 20, thresholdPercent = 20, alreadyNotified = false))
        assertTrue(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = false, percent = 14, thresholdPercent = 20, alreadyNotified = false))
        assertFalse(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = true, percent = 15, thresholdPercent = 20, alreadyNotified = false))
        assertFalse(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = false, percent = 21, thresholdPercent = 20, alreadyNotified = false))
        assertFalse(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = false, percent = 15, thresholdPercent = 20, alreadyNotified = true))
        assertFalse(BatteryStatusFormatter.shouldTriggerLowBattery(isCharging = false, percent = 0, thresholdPercent = 20, alreadyNotified = false))

        assertTrue(BatteryStatusFormatter.shouldResetLowBatteryAlert(isCharging = true, percent = 10, thresholdPercent = 20))
        assertTrue(BatteryStatusFormatter.shouldResetLowBatteryAlert(isCharging = false, percent = 23, thresholdPercent = 20))
        assertFalse(BatteryStatusFormatter.shouldResetLowBatteryAlert(isCharging = false, percent = 22, thresholdPercent = 20))
    }

    @Test fun islandTileAndSystemHealthSummariesClassifyAllStates() {
        assertEquals("Permission needed", formatIslandTileSubtitle(hasPermission = false, enabled = true, pausedByDnd = false))
        assertEquals("Hidden", formatIslandTileSubtitle(hasPermission = true, enabled = false, pausedByDnd = false))
        assertEquals("Paused (DND)", formatIslandTileSubtitle(hasPermission = true, enabled = true, pausedByDnd = true))
        assertEquals("Active", formatIslandTileSubtitle(hasPermission = true, enabled = true, pausedByDnd = false))

        val ready = ca.saboor.larpdot.ui.components.buildSystemHealthSummary(
            overlayEnabled = true,
            accessibilityConnected = true,
            overlayServiceRunning = false,
            accessibilityGranted = true,
            overlayGranted = true,
            notificationAccessGranted = true,
            listenerConnected = true,
            optionalGrants = listOf(true, false, true),
        )
        assertTrue(ready.isCoreReady)
        assertEquals("Accessibility (Shade & Lock)", ready.overlayEngineLabel)
        assertEquals("Connected", ready.listenerLabel)
        assertEquals(5, ready.grantedCount)
        assertEquals(6, ready.totalCount)

        val missing = ca.saboor.larpdot.ui.components.buildSystemHealthSummary(
            overlayEnabled = true,
            accessibilityConnected = false,
            overlayServiceRunning = false,
            accessibilityGranted = false,
            overlayGranted = false,
            notificationAccessGranted = false,
            listenerConnected = false,
            optionalGrants = listOf(false, false),
        )
        assertFalse(missing.isCoreReady)
        assertEquals("Permission needed", missing.overlayEngineLabel)
        assertEquals("Not granted", missing.listenerLabel)
        assertEquals(0, missing.grantedCount)
        assertEquals(5, missing.totalCount)
    }

    @Test fun notificationTextDeduplicationSkipsTitleCopiesAndBlanks() {
        assertEquals(
            "45% complete",
            ca.saboor.larpdot.notification.NotificationActivityState.deduplicateNotificationText(
                "Downloading",
                "Downloading",
                "  downloading  ",
                "45% complete",
            ),
        )
        assertNull(
            ca.saboor.larpdot.notification.NotificationActivityState.deduplicateNotificationText(
                "Timer",
                "Timer",
                "   ",
                null,
            ),
        )
        assertEquals(
            "Turn right on Oak St",
            ca.saboor.larpdot.notification.NotificationActivityState.deduplicateNotificationText(
                "5 min • 1.2 mi",
                null,
                "Turn right on Oak St",
            ),
        )
    }

    @Test fun soundModeClassificationAndTitleParsingRoundTrip() {
        val ring = classifySoundMode(android.media.AudioManager.RINGER_MODE_NORMAL)
        val vibrate = classifySoundMode(android.media.AudioManager.RINGER_MODE_VIBRATE)
        val silent = classifySoundMode(android.media.AudioManager.RINGER_MODE_SILENT)
        assertEquals("Ring Mode", ring.first)
        assertEquals("Vibrate Mode", vibrate.first)
        assertEquals("Silent Mode", silent.first)
        assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, ca.saboor.larpdot.ui.overlay.parseSoundModeFromTitle(ring.first))
        assertEquals(android.media.AudioManager.RINGER_MODE_VIBRATE, ca.saboor.larpdot.ui.overlay.parseSoundModeFromTitle(vibrate.first))
        assertEquals(android.media.AudioManager.RINGER_MODE_SILENT, ca.saboor.larpdot.ui.overlay.parseSoundModeFromTitle(silent.first))
    }

    @Test fun dndSuppressesConcurrentSoundModeAlertsAndResolvesSpecificModes() {
        assertTrue(
            shouldSuppressSoundModeForDnd(
                dndAlertsEnabled = true,
                nowElapsedMs = 10_500L,
                lastDndTransitionElapsedMs = 10_000L,
            ),
        )
        assertFalse(
            shouldSuppressSoundModeForDnd(
                dndAlertsEnabled = false,
                nowElapsedMs = 10_500L,
                lastDndTransitionElapsedMs = 10_000L,
            ),
        )
        assertFalse(
            shouldSuppressSoundModeForDnd(
                dndAlertsEnabled = true,
                nowElapsedMs = 15_000L,
                lastDndTransitionElapsedMs = 10_000L,
            ),
        )

        val dump = """
            Zen Mode:
              mZenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS
              mConfig=ZenModeConfig[user=0,manualRule=ZenRule[id=MANUAL_RULE,enabled=false,snoozing=false,name=Do Not Disturb,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=null],automaticRules={BEDTIME=ZenRule[id=EVERY_NIGHT_DEFAULT_RULE,enabled=true,snoozing=false,name=Bedtime,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_TRUE,id=condition://android/bedtime],type=TYPE_BEDTIME]}]
                manual=ZenRule[id=MANUAL_RULE,enabled=false,snoozing=false,name=Do Not Disturb,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=null]
                automatic=ZenRule[id=EVERY_NIGHT_DEFAULT_RULE,enabled=true,snoozing=false,name=Bedtime,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_TRUE,id=condition://android/bedtime],type=TYPE_BEDTIME]
                automatic=ZenRule[id=DRIVING,enabled=true,snoozing=false,name=Driving,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_FALSE,id=condition://android/driving],type=TYPE_DRIVING]
                automatic=ZenRule[id=SNOOZED,enabled=true,snoozing=true,name=Work,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_TRUE,id=condition://android/work]]
              mDefaultConfig=ZenModeConfig[user=0,automaticRules={FAKE=ZenRule[id=DEFAULT_ONLY,enabled=true,snoozing=false,name=Ignored,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_TRUE]]}]
        """.trimIndent()
        val parsed = parseActiveModeFromZenDump(dump)
        assertEquals(ActiveDndMode(name = "Bedtime", category = DndModeCategory.BEDTIME, extraActiveModeCount = 0), parsed)

        val activeStatus = resolveDndStatus(NotificationManager.INTERRUPTION_FILTER_PRIORITY, parsed)!!
        assertEquals("Bedtime", activeStatus.title)
        assertEquals("Do Not Disturb • Priority only", activeStatus.subtitle)

        val offStatus = resolveDndStatus(NotificationManager.INTERRUPTION_FILTER_ALL, activeMode = null, previousModeName = "Bedtime")!!
        assertFalse(offStatus.isActive)
        assertEquals("Bedtime Off", offStatus.title)
        assertEquals("Notifications resumed", offStatus.subtitle)

        assertTrue(isDndOffTitle("Do Not Disturb Off"))
        assertTrue(isDndOffTitle("Bedtime Off"))
        assertFalse(isDndOffTitle("Office"))
        assertFalse(isDndOffTitle("Offline"))

        val notifMode = extractActiveModeFromNotification(
            packageName = "com.google.android.apps.wellbeing",
            title = "Bedtime mode is on",
            text = "Screen is grayscale and notifications are silenced",
        )
        assertEquals("Bedtime mode", notifMode?.name)
        assertEquals(DndModeCategory.BEDTIME, notifMode?.category)
        assertNull(
            extractActiveModeFromNotification(
                packageName = "com.google.android.apps.wellbeing",
                title = "App timer",
                text = "5 minutes left for YouTube",
            ),
        )
    }

    @Test fun bluetoothDisconnectAndConnectDeduplicateAudioOutputAlerts() {
        val recentConnect = listOf(true to 5_000L)
        val recentDisconnect = listOf(false to 5_000L)
        assertTrue(
            shouldSuppressAudioOutputForBluetooth(
                bluetoothAlertsEnabled = true,
                previousKind = AudioOutputKind.PHONE_SPEAKER,
                currentKind = AudioOutputKind.BLUETOOTH_AUDIO,
                recentBluetoothEvents = recentConnect,
                nowElapsedMs = 5_400L,
            ),
        )
        assertTrue(
            shouldSuppressAudioOutputForBluetooth(
                bluetoothAlertsEnabled = true,
                previousKind = AudioOutputKind.BLUETOOTH_AUDIO,
                currentKind = AudioOutputKind.PHONE_SPEAKER,
                recentBluetoothEvents = recentDisconnect,
                nowElapsedMs = 5_400L,
            ),
        )
        assertTrue(
            shouldSuppressAudioOutputForBluetooth(
                bluetoothAlertsEnabled = true,
                previousKind = AudioOutputKind.CAR_AUDIO,
                currentKind = AudioOutputKind.PHONE_SPEAKER,
                recentBluetoothEvents = recentDisconnect,
                nowElapsedMs = 5_400L,
            ),
        )
        // Wired / USB output switches should never be suppressed by Bluetooth events.
        assertFalse(
            shouldSuppressAudioOutputForBluetooth(
                bluetoothAlertsEnabled = true,
                previousKind = AudioOutputKind.PHONE_SPEAKER,
                currentKind = AudioOutputKind.USB_AUDIO,
                recentBluetoothEvents = recentConnect,
                nowElapsedMs = 5_400L,
            ),
        )
        // Disabling Bluetooth alerts lets Audio Output alerts through.
        assertFalse(
            shouldSuppressAudioOutputForBluetooth(
                bluetoothAlertsEnabled = false,
                previousKind = AudioOutputKind.BLUETOOTH_AUDIO,
                currentKind = AudioOutputKind.PHONE_SPEAKER,
                recentBluetoothEvents = recentDisconnect,
                nowElapsedMs = 5_400L,
            ),
        )
    }

    @Test fun chargingSourceStateLowBatterySaverAndCastOutputFormatSpecifics() {
        assertEquals(
            BatteryStatusFormatter.ChargingSource.WIRELESS,
            BatteryStatusFormatter.classifyChargingSource(android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS),
        )
        assertEquals(
            BatteryStatusFormatter.ChargingSource.USB,
            BatteryStatusFormatter.classifyChargingSource(android.os.BatteryManager.BATTERY_PLUGGED_USB),
        )
        assertEquals(
            BatteryStatusFormatter.ChargingState.PAUSED,
            BatteryStatusFormatter.classifyChargingState(
                status = android.os.BatteryManager.BATTERY_STATUS_NOT_CHARGING,
                plugged = android.os.BatteryManager.BATTERY_PLUGGED_AC,
                percent = 80,
            ),
        )
        assertEquals(
            BatteryStatusFormatter.ChargingState.FULL,
            BatteryStatusFormatter.classifyChargingState(
                status = android.os.BatteryManager.BATTERY_STATUS_FULL,
                plugged = android.os.BatteryManager.BATTERY_PLUGGED_AC,
                percent = 100,
            ),
        )
        assertEquals(
            "Wireless Charging",
            BatteryStatusFormatter.classifyChargingTitle(7.5f, BatteryStatusFormatter.ChargingSource.WIRELESS),
        )
        assertEquals(
            "Fast Wireless Charging",
            BatteryStatusFormatter.classifyChargingTitle(15f, BatteryStatusFormatter.ChargingSource.WIRELESS),
        )
        assertEquals(
            "USB Charging",
            BatteryStatusFormatter.classifyChargingTitle(4.5f, BatteryStatusFormatter.ChargingSource.USB),
        )
        assertEquals(
            "Charging Paused",
            BatteryStatusFormatter.classifyChargingTitle(
                watts = null,
                source = BatteryStatusFormatter.ChargingSource.AC,
                state = BatteryStatusFormatter.ChargingState.PAUSED,
            ),
        )
        assertEquals(
            "80% • Holding charge",
            BatteryStatusFormatter.buildChargingSubtitle(
                percent = 80,
                watts = null,
                timeRemainingMs = -1L,
                state = BatteryStatusFormatter.ChargingState.PAUSED,
            ),
        )
        assertEquals(
            "15% remaining • Battery Saver on",
            BatteryStatusFormatter.buildLowBatterySubtitle(percent = 15, isPowerSaveMode = true),
        )
        assertEquals(
            "15% remaining • Connect charger",
            BatteryStatusFormatter.buildLowBatterySubtitle(percent = 15, isPowerSaveMode = false),
        )

        assertTrue(isCarAudioName("Honda HFT"))
        assertTrue(isCarAudioName("Uconnect"))
        assertTrue(isCarAudioName("SYNC"))
        assertFalse(isCarAudioName("Pixel Buds Pro"))

        val speaker = AudioOutputDevice("builtin_speaker", "This phone", AudioOutputKind.PHONE_SPEAKER, false)
        val cast = ca.saboor.larpdot.ui.components.resolveDisplayedAudioOutput(
            localOutput = speaker,
            isRemotePlayback = true,
            remoteOutputName = "Living Room TV",
        )
        assertEquals(AudioOutputKind.REMOTE_CAST, cast.kind)
        assertEquals("Living Room TV", cast.name)
        assertEquals(
            speaker,
            ca.saboor.larpdot.ui.components.resolveDisplayedAudioOutput(speaker, false, "Living Room TV"),
        )
    }

    @Test fun dndEndTimeParsingAndProgressSubTextEtaHelpersWork() {
        val scheduledDump = """
            Zen Mode:
              mConfig=ZenModeConfig[user=0]
                automatic=ZenRule[id=BED,enabled=true,snoozing=false,name=Bedtime,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,conditionId=condition://android/schedule?days=1.2.3&start=22.0&end=7.0&exitAtAlarm=true,condition=Condition[state=STATE_TRUE,id=condition://android/schedule?days=1.2.3&start=22.0&end=7.0&exitAtAlarm=true,summary=null],type=TYPE_BEDTIME]
              mDefaultConfig=ZenModeConfig[user=0]
        """.trimIndent()
        val scheduledMode = parseActiveModeFromZenDump(scheduledDump)!!
        assertEquals("Bedtime", scheduledMode.name)
        assertEquals("Until 7:00 AM", scheduledMode.triggerSummary)
        val scheduledStatus = resolveDndStatus(NotificationManager.INTERRUPTION_FILTER_PRIORITY, scheduledMode)!!
        assertEquals("Bedtime", scheduledStatus.title)
        assertEquals("Until 7:00 AM • Priority only", scheduledStatus.subtitle)

        val manualCountdownDump = """
            Zen Mode:
              mConfig=ZenModeConfig[user=0]
                manual=ZenRule[id=MANUAL_RULE,enabled=true,snoozing=false,name=Do Not Disturb,zenMode=ZEN_MODE_IMPORTANT_INTERRUPTIONS,condition=Condition[state=STATE_TRUE,summary=Until 3:30 PM]]
              mDefaultConfig=ZenModeConfig[user=0]
        """.trimIndent()
        val manualMode = parseActiveModeFromZenDump(manualCountdownDump)!!
        val manualStatus = resolveDndStatus(NotificationManager.INTERRUPTION_FILTER_PRIORITY, manualMode)!!
        assertEquals("Do Not Disturb", manualStatus.title)
        assertEquals("Until 3:30 PM • Priority only", manualStatus.subtitle)

        assertEquals(
            "45% • 14.2 MB/s",
            ca.saboor.larpdot.notification.NotificationActivityState.appendDistinctSubText("45%", "Downloading file", "14.2 MB/s"),
        )
        assertEquals(
            "45% • 14.2 MB/s",
            ca.saboor.larpdot.notification.NotificationActivityState.appendDistinctSubText("45% • 14.2 MB/s", "Downloading file", "14.2 MB/s"),
        )

        val remainingMs = ca.saboor.larpdot.notification.NotificationActivityState.estimateProgressRemainingMs(
            startProgress = 10,
            startElapsedMs = 0L,
            currentProgress = 35,
            currentElapsedMs = 5_000L,
            progressMax = 100,
        )!!
        assertEquals(13_000L, remainingMs)
        assertEquals(
            "~13s left",
            ca.saboor.larpdot.notification.NotificationActivityState.formatEstimatedProgressRemaining(remainingMs),
        )
        assertTrue(ca.saboor.larpdot.notification.NotificationActivityState.containsTimeOrEta("2 mins left"))
        assertFalse(ca.saboor.larpdot.notification.NotificationActivityState.containsTimeOrEta("42 MB / 100 MB"))
    }

    @Test fun musicSpeedCycleAndUpNextExtractionWork() {
        assertEquals(1.25f, ca.saboor.larpdot.media.MediaPlaybackState.nextPlaybackSpeed(1.0f), 0.001f)
        assertEquals(1.5f, ca.saboor.larpdot.media.MediaPlaybackState.nextPlaybackSpeed(1.25f), 0.001f)
        assertEquals(0.75f, ca.saboor.larpdot.media.MediaPlaybackState.nextPlaybackSpeed(2.0f), 0.001f)
        assertEquals(1.0f, ca.saboor.larpdot.media.MediaPlaybackState.nextPlaybackSpeed(0.75f), 0.001f)

        assertEquals("1x", ca.saboor.larpdot.media.MediaPlaybackState.formatPlaybackSpeedLabel(1.0f))
        assertEquals("1.5x", ca.saboor.larpdot.media.MediaPlaybackState.formatPlaybackSpeedLabel(1.5f))
        assertEquals("1.25x", ca.saboor.larpdot.media.MediaPlaybackState.formatPlaybackSpeedLabel(1.25f))
        assertEquals("2x", ca.saboor.larpdot.media.MediaPlaybackState.formatPlaybackSpeedLabel(2.0f))

        val queue = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(10L, "First", "Artist A"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(11L, "Second Track", "Artist B"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(12L, "Third", subtitle = null, descriptionText = "Artist C"),
        )
        val second = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(queue, 10L)!!
        assertEquals(11L, second.queueId)
        assertEquals("Second Track", second.title)
        assertEquals("Artist B", second.artist)

        val third = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(queue, 11L)!!
        assertEquals(12L, third.queueId)
        assertEquals("Third", third.title)
        assertEquals("Artist C", third.artist)

        assertNull(ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(queue, 12L))
        assertNull(ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(queue, -1L))

        // Metadata updated to track 11 before PlaybackState.activeQueueItemId advanced from 10:
        // must advance to track 12 instead of showing track 11 as Up Next.
        val racedForward = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = queue,
            activeQueueItemId = 10L,
            currentTitle = "Second Track",
            currentArtist = "Artist B",
        )!!
        assertEquals(12L, racedForward.queueId)
        assertEquals("Third", racedForward.title)

        // Metadata updated to the last track (12) while activeQueueItemId lags at 11: must return null.
        assertNull(
            ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
                items = queue,
                activeQueueItemId = 11L,
                currentTitle = "Third",
                currentArtist = "Artist C",
            ),
        )

        // Rewind / PlaybackState-first race: current track is First (10) while activeQueueItemId is 11.
        val racedBackward = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = queue,
            activeQueueItemId = 11L,
            currentTitle = "First",
            currentArtist = "Artist A",
        )!!
        assertEquals(11L, racedBackward.queueId)

        // Unknown activeQueueItemId still resolves next track when current track is in the queue.
        val unknownIdResolved = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = queue,
            activeQueueItemId = -1L,
            currentTitle = "Second Track",
            currentArtist = "Artist B",
        )!!
        assertEquals(12L, unknownIdResolved.queueId)

        // Artist formatting mismatch after full metadata arrives (e.g. featured artist / composite subtitle)
        // with lagging activeQueueItemId must keep showing Third instead of reverting to Second Track.
        val featuredArtistMismatch = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = queue,
            activeQueueItemId = 10L,
            currentTitle = "Second Track",
            currentArtist = "Artist B, Featured Guest",
        )!!
        assertEquals(12L, featuredArtistMismatch.queueId)
        assertEquals("Third", featuredArtistMismatch.title)

        // YouTube Music "- Topic" suffix and composite "Artist • Album" subtitles still match.
        val ytmQueue = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(10L, "First", "Artist A • Album 1"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(11L, "Second Track", "Artist B • 3:42"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(12L, "Third", "Artist C • 4:01"),
        )
        val ytmResolved = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = ytmQueue,
            activeQueueItemId = 10L,
            currentTitle = "Second Track",
            currentArtist = "Artist B - Topic",
        )!!
        assertEquals(12L, ytmResolved.queueId)

        // Queue item whose subtitle is album name (or unrelated label) still matches by album / title
        // so Up Next never reverts to the currently playing track.
        val albumSubtitleQueue = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(10L, "First", "Track 1"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(11L, "Second Track", "Midnight Album"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(12L, "Third", "Track 3"),
        )
        val albumResolved = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = albumSubtitleQueue,
            activeQueueItemId = 10L,
            currentTitle = "Second Track",
            currentArtist = "Artist B",
            currentAlbum = "Midnight Album",
        )!!
        assertEquals(12L, albumResolved.queueId)

        // mediaId matches even when player title decoration differs between metadata and queue item.
        val mediaIdQueue = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(10L, "First", "Artist A", mediaId = "m1"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(11L, "Second Track", "Artist B", mediaId = "m2"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(12L, "Third", "Artist C", mediaId = "m3"),
        )
        val mediaIdResolved = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = mediaIdQueue,
            activeQueueItemId = 10L,
            currentTitle = "Second Track (Remastered)",
            currentArtist = "Artist B",
            currentMediaId = "m2",
        )!!
        assertEquals(12L, mediaIdResolved.queueId)

        // Non-unique queueIds (e.g. all 0L) must resolve by current track identity instead of sticking to index 0.
        val nonUniqueIds = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(0L, "First", "Artist A"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(0L, "Second Track", "Artist B"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(0L, "Third", "Artist C"),
        )
        val nonUniqueResolved = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = nonUniqueIds,
            activeQueueItemId = 0L,
            currentTitle = "Second Track",
            currentArtist = "Artist B",
        )!!
        assertEquals("Third", nonUniqueResolved.title)

        // Apple Music / Media3 duplicate head entry: [id=0: Current, id=1: Current, id=2: Actual Up Next]
        // must skip the duplicate id=1 and surface id=2 even when activeQueueItemId == 0.
        val duplicatedHeadQueue = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(0L, "Set U Free", "Rue Jay & Nicole Powell", mediaId = "6783016047"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(1L, "Set U Free", "Rue Jay & Nicole Powell", mediaId = "6783016047"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(2L, "Massive", "Drake", mediaId = "1630230657"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(3L, "No Tomorrow", "Douvelle19", mediaId = "6820691390"),
        )
        val deduplicatedUpNext = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = duplicatedHeadQueue,
            activeQueueItemId = 0L,
            currentTitle = "Set U Free",
            currentArtist = "Rue Jay & Nicole Powell",
            currentMediaId = "6783016047",
        )!!
        assertEquals(2L, deduplicatedUpNext.queueId)
        assertEquals("Massive", deduplicatedUpNext.title)

        // Duplicate head right before metadata catches up (onQueueChanged arrives before onMetadataChanged):
        val duplicatedHeadBeforeMetadata = listOf(
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(0L, "Massive", "Drake", mediaId = "1630230657"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(1L, "Massive", "Drake", mediaId = "1630230657"),
            ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem(2L, "No Tomorrow", "Douvelle19", mediaId = "6820691390"),
        )
        val deduplicatedBeforeMeta = ca.saboor.larpdot.media.MediaPlaybackState.extractUpNextQueueItem(
            items = duplicatedHeadBeforeMetadata,
            activeQueueItemId = 0L,
            currentTitle = "Set U Free",
            currentArtist = "Rue Jay & Nicole Powell",
            currentMediaId = "6783016047",
        )!!
        assertEquals(2L, deduplicatedBeforeMeta.queueId)
        assertEquals("No Tomorrow", deduplicatedBeforeMeta.title)
    }

    @Test fun customIslandConversationSmartRepliesAndSystemPlaceholdersWork() {
        val messages = listOf(
            CustomChatMessage(sender = "Alex", text = "Hey"),
            CustomChatMessage(sender = "Sam", text = "On my way"),
            CustomChatMessage(sender = "Alex", text = "See you in 5"),
            CustomChatMessage(sender = "Sam", text = "Sounds good!"),
        )
        assertEquals("Sam", latestConversationSender(messages))
        assertEquals(
            "Sam: On my way\nAlex: See you in 5\nSam: Sounds good!",
            formatConversationHistory(messages, maxMessages = 3),
        )
        assertEquals(
            listOf("On my way", "Sounds good", "Thanks"),
            mergeQuickReplyChoices(
                smartReplies = listOf("On my way", "Sounds good"),
                remoteInputChoices = listOf("sounds good", "Thanks", "  "),
                maxCount = 4,
            ),
        )

        val resolved = ca.saboor.larpdot.ui.overlay.resolveSystemPlaceholderValues(
            snapshot = ca.saboor.larpdot.ui.overlay.SystemPlaceholderSnapshot(
                batteryPercent = 82,
                chargingWatts = 27,
                bluetoothDevice = "Pixel Buds Pro",
                audioOutput = "Pixel Buds Pro",
                dndMode = "Bedtime",
                timeText = "10:45 PM",
                dateText = "Fri, Dec 5",
            ),
            preview = false,
        )
        assertEquals("82%", resolved["battery"])
        assertEquals("27W", resolved["watts"])
        assertEquals("Pixel Buds Pro", resolved["bt_device"])
        assertEquals("Pixel Buds Pro", resolved["audio_output"])
        assertEquals("Bedtime", resolved["dnd_mode"])
        assertEquals("10:45 PM", resolved["time"])
        assertEquals("Fri, Dec 5", resolved["date"])
    }

    @Test fun systemStatusClassifiersAndBackupRoundTripWork() {
        assertEquals(true, classifyHotspotState(13))
        assertEquals(false, classifyHotspotState(11))
        assertNull(classifyHotspotState(12))

        assertEquals(
            "USB File Transfer" to "MTP connected",
            classifyUsbTransferMode(connected = true, mtp = true, ptp = false, rndis = false, midi = false, accessory = false),
        )
        assertEquals(
            "USB Tethering" to "Sharing mobile data",
            classifyUsbTransferMode(connected = true, mtp = false, ptp = false, rndis = true, midi = false, accessory = false),
        )
        assertNull(
            classifyUsbTransferMode(connected = true, mtp = false, ptp = false, rndis = false, midi = false, accessory = false),
        )
        assertNull(
            classifyUsbTransferMode(connected = false, mtp = true, ptp = false, rndis = false, midi = false, accessory = false),
        )

        assertNull(classifyThermalWarning(2))
        assertEquals("Device Warm", classifyThermalWarning(3)?.first)
        assertEquals("Device Overheating", classifyThermalWarning(4)?.first)
        assertEquals("Thermal Emergency", classifyThermalWarning(5)?.first)

        assertFalse(isExternalOrMirrorDisplay(android.view.Display.DEFAULT_DISPLAY, android.view.Display.FLAG_PRESENTATION, android.view.Display.STATE_ON))
        assertTrue(isExternalOrMirrorDisplay(2, android.view.Display.FLAG_PRESENTATION, android.view.Display.STATE_ON))
        assertFalse(isExternalOrMirrorDisplay(2, android.view.Display.FLAG_PRIVATE, android.view.Display.STATE_ON))
        assertFalse(isExternalOrMirrorDisplay(2, android.view.Display.FLAG_PRESENTATION, android.view.Display.STATE_OFF))

        assertTrue(isSystemStatusInactiveTitle("VPN Disconnected"))
        assertTrue(isSystemStatusInactiveTitle("Hotspot Off"))
        assertTrue(isSystemStatusInactiveTitle("USB Drive Removed"))
        assertFalse(isSystemStatusInactiveTitle("VPN Connected"))

        val backup = IslandBackupConfig(
            activitySystemStatus = false,
            activityPermanentSystemStatus = true,
            activityAutoExpandSystemStatus = ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE,
        )
        val parsed = IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(backup))!!
        assertFalse(parsed.activitySystemStatus)
        assertTrue(parsed.activityPermanentSystemStatus)
        assertEquals(ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE, parsed.activityAutoExpandSystemStatus)
    }

    @Test fun findOpaquePixelBoundsTrimsTransparentPaddingAroundWideAndTallIcons() {
        // 10x10 square canvas containing a wide 6x2 horizontal glyph centered vertically (rows 4..5, cols 2..7)
        val wide = IntArray(10 * 10)
        // Faint anti-aliasing noise <= alphaThreshold should be ignored
        wide[0] = 0x08FFFFFF
        for (y in 4..5) {
            for (x in 2..7) {
                wide[y * 10 + x] = 0xFFFFFFFF.toInt()
            }
        }
        val wideBounds = findOpaquePixelBounds(wide, 10, 10)!!
        assertEquals(PixelBounds(left = 2, top = 4, right = 7, bottom = 5), wideBounds)
        assertEquals(6, wideBounds.width)
        assertEquals(2, wideBounds.height)

        // Fully transparent canvas returns null so caller keeps original safely
        assertNull(findOpaquePixelBounds(IntArray(16), 4, 4))

        // Already-tight bitmap returns full bounds
        val full = IntArray(4 * 3) { 0xFFFFFFFF.toInt() }
        assertEquals(PixelBounds(left = 0, top = 0, right = 3, bottom = 2), findOpaquePixelBounds(full, 4, 3))
    }

    @Test fun expandedMusicVisibilityFlagsAndUnderTrackInfoLabelsRoundTrip() {
        val original = IslandBackupConfig(
            expandedShowSkipPrevious = false,
            expandedShowPlayPause = false,
            expandedShowSkipNext = false,
            expandedShowPlaybackSpeed = false,
            expandedShowSessionSwitcher = false,
            expandedShowUpNext = false,
            expandedAudioOutputPosition = OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST,
            expandedBpmPosition = OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST,
            expandedLyricsPosition = OverlayPreferences.ExpandedLyricsPosition.TOP_RIGHT,
        )
        val parsed = IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(original))!!
        assertFalse(parsed.expandedShowSkipPrevious)
        assertFalse(parsed.expandedShowPlayPause)
        assertFalse(parsed.expandedShowSkipNext)
        assertFalse(parsed.expandedShowPlaybackSpeed)
        assertFalse(parsed.expandedShowSessionSwitcher)
        assertFalse(parsed.expandedShowUpNext)
        assertEquals(OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST, parsed.expandedAudioOutputPosition)
        assertEquals(OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST, parsed.expandedBpmPosition)
        assertEquals("Under track info", OverlayPreferences.ExpandedAudioOutputPosition.BESIDE_ARTIST.label)
        assertEquals("Under track info", OverlayPreferences.ExpandedBpmPosition.BESIDE_ARTIST.label)
        assertEquals(OverlayPreferences.ExpandedLyricsPosition.TOP_RIGHT, parsed.expandedLyricsPosition)

        val legacyParsed = IslandConfigurationBackup.fromJson("""{"expandedShowMainControls":true}""")!!
        assertTrue(legacyParsed.expandedShowSkipPrevious)
        assertTrue(legacyParsed.expandedShowPlayPause)
        assertTrue(legacyParsed.expandedShowSkipNext)
        assertTrue(legacyParsed.expandedShowPlaybackSpeed)
        assertTrue(legacyParsed.expandedShowSessionSwitcher)
        assertTrue(legacyParsed.expandedShowUpNext)
        assertEquals(OverlayPreferences.ExpandedLyricsPosition.BELOW_PLAYER, legacyParsed.expandedLyricsPosition)
    }

    @Test fun computeSessionPeekLayoutReservesThinSideIslandsWithinTotalWidth() {
        val single = ca.saboor.larpdot.ui.overlay.computeSessionPeekLayout(
            totalWidthDp = 360f,
            hasLeftPeek = false,
            hasRightPeek = false,
        )
        assertEquals(360f, single.mainWidthDp, 0.01f)
        assertEquals(0f, single.mainCenterShiftDp, 0.01f)
        assertFalse(single.hasLeftPeek)
        assertFalse(single.hasRightPeek)

        val rightOnly = ca.saboor.larpdot.ui.overlay.computeSessionPeekLayout(
            totalWidthDp = 360f,
            hasLeftPeek = false,
            hasRightPeek = true,
            peekSlotDp = 44f,
        )
        assertEquals(316f, rightOnly.mainWidthDp, 0.01f)
        assertEquals(-22f, rightOnly.mainCenterShiftDp, 0.01f)
        assertFalse(rightOnly.hasLeftPeek)
        assertTrue(rightOnly.hasRightPeek)

        val leftOnly = ca.saboor.larpdot.ui.overlay.computeSessionPeekLayout(
            totalWidthDp = 360f,
            hasLeftPeek = true,
            hasRightPeek = false,
            peekSlotDp = 44f,
        )
        assertEquals(316f, leftOnly.mainWidthDp, 0.01f)
        assertEquals(22f, leftOnly.mainCenterShiftDp, 0.01f)
        assertTrue(leftOnly.hasLeftPeek)
        assertFalse(leftOnly.hasRightPeek)

        val bothSides = ca.saboor.larpdot.ui.overlay.computeSessionPeekLayout(
            totalWidthDp = 360f,
            hasLeftPeek = true,
            hasRightPeek = true,
            peekSlotDp = 44f,
        )
        assertEquals(272f, bothSides.mainWidthDp, 0.01f)
        assertEquals(0f, bothSides.mainCenterShiftDp, 0.01f)
        assertTrue(bothSides.hasLeftPeek)
        assertTrue(bothSides.hasRightPeek)

        val shortPeek = ca.saboor.larpdot.ui.overlay.computeSessionPeekHeightDp(
            mainHeightDp = 180f,
            mainCornerRadiusDp = 42f,
        )
        assertTrue(shortPeek < 180f)
        assertEquals(133.8f, shortPeek, 0.05f)
    }

    @Test fun switchingToPausedSessionKeepsMusicIslandActive() {
        // Switching to a paused session while another session is still playing keeps music active immediately.
        assertEquals(
            ca.saboor.larpdot.media.MediaPlaybackState.MusicActiveAction.ACTIVATE,
            ca.saboor.larpdot.media.MediaPlaybackState.resolveMusicActiveAction(
                isPlayingOrBuffering = false,
                anyOtherSessionPlaying = true,
                wasPlaying = false,
                userSwitched = true,
                title = "From Here",
                graceDelayMs = 30_000L,
                lastPauseTimeMs = 0L,
                nowMs = 1_000L,
            ),
        )
        // Switching to a paused session when nothing is playing starts a fresh pause grace period instead of hiding.
        assertEquals(
            ca.saboor.larpdot.media.MediaPlaybackState.MusicActiveAction.START_PAUSE_GRACE,
            ca.saboor.larpdot.media.MediaPlaybackState.resolveMusicActiveAction(
                isPlayingOrBuffering = false,
                anyOtherSessionPlaying = false,
                wasPlaying = false,
                userSwitched = true,
                title = "From Here",
                graceDelayMs = 30_000L,
                lastPauseTimeMs = 0L,
                nowMs = 1_000L,
            ),
        )
        // Follow-up metadata updates within the grace period keep the paused session visible.
        assertEquals(
            ca.saboor.larpdot.media.MediaPlaybackState.MusicActiveAction.KEEP_EXISTING_GRACE,
            ca.saboor.larpdot.media.MediaPlaybackState.resolveMusicActiveAction(
                isPlayingOrBuffering = false,
                anyOtherSessionPlaying = false,
                wasPlaying = false,
                userSwitched = false,
                title = "From Here",
                graceDelayMs = 30_000L,
                lastPauseTimeMs = 1_000L,
                nowMs = 5_000L,
            ),
        )
    }

    @Test fun bespokeActivityLayoutsAndFlashlightGlowHelpersWorkCorrectly() {
        // Semantic action roles for calls, navigation, and timers
        assertEquals(
            ca.saboor.larpdot.ui.overlay.ActivitySemanticActionRole.POSITIVE,
            ca.saboor.larpdot.ui.overlay.classifyActivityActionRole(
                ca.saboor.larpdot.notification.NotificationActivityKind.CALL,
                "Answer",
            ),
        )
        assertEquals(
            ca.saboor.larpdot.ui.overlay.ActivitySemanticActionRole.DESTRUCTIVE,
            ca.saboor.larpdot.ui.overlay.classifyActivityActionRole(
                ca.saboor.larpdot.notification.NotificationActivityKind.CALL,
                "Hang up",
            ),
        )
        assertEquals(
            ca.saboor.larpdot.ui.overlay.ActivitySemanticActionRole.DESTRUCTIVE,
            ca.saboor.larpdot.ui.overlay.classifyActivityActionRole(
                ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
                "End trip",
            ),
        )
        assertEquals(
            ca.saboor.larpdot.ui.overlay.ActivitySemanticActionRole.POSITIVE,
            ca.saboor.larpdot.ui.overlay.classifyActivityActionRole(
                ca.saboor.larpdot.notification.NotificationActivityKind.TIMER,
                "Pause",
            ),
        )

        // Navigation trip metrics splitting
        val nav = ca.saboor.larpdot.ui.overlay.parseNavigationTripMetrics(
            title = "Turn right on Main St",
            text = "15 min • 4.2 mi • 10:45 AM",
            primaryEta = "15 min",
        )
        assertEquals("15 min", nav.remainingTime)
        assertEquals("4.2 mi", nav.distance)
        assertEquals("10:45 AM", nav.arrivalTime)

        // Battery stat pills
        val charging = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "system_battery_charging",
            packageName = "android",
            appName = "System",
            title = "Fast Charging",
            text = "76%",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
            progress = 76,
            progressMax = 100,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
            batteryWatts = 27.4f,
            batteryTempC = 43.2f,
            batteryTimeRemainingMs = 75 * 60_000L,
            batteryChargeLimitPercent = 80,
        )
        val pills = ca.saboor.larpdot.ui.overlay.buildBatteryStatPills(charging)
        assertEquals(listOf("27W", "1h 15m left", "43°C", "Limit 80%"), pills.map { it.text })
        assertTrue(pills.first { it.text == "43°C" }.isWarning)

        // Chronometer formatting
        assertEquals("04:32", ca.saboor.larpdot.ui.overlay.formatChronometerDuration(4 * 60_000L + 32_000L))
        assertEquals("1:05:09", ca.saboor.larpdot.ui.overlay.formatChronometerDuration(3_909_000L))

        // Flashlight dynamic brightness glow & step ticks
        val offGlow = ca.saboor.larpdot.ui.overlay.computeFlashlightGlowSpec(false, 5, 5, 5)
        assertEquals(0f, offGlow.alpha, 0.001f)
        assertFalse(offGlow.isBoosted)
        val normalGlow = ca.saboor.larpdot.ui.overlay.computeFlashlightGlowSpec(true, 3, 5, 10)
        val boostedGlow = ca.saboor.larpdot.ui.overlay.computeFlashlightGlowSpec(true, 8, 5, 10)
        assertFalse(normalGlow.isBoosted)
        assertTrue(boostedGlow.isBoosted)
        assertTrue(boostedGlow.alpha > normalGlow.alpha)
        assertEquals(3, ca.saboor.larpdot.ui.overlay.computeFlashlightSliderSteps(5))
        assertEquals(7, ca.saboor.larpdot.ui.overlay.computeFlashlightSliderSteps(45))

        // Ambient glow and flashlight step dots backup round-trip
        val backup = IslandBackupConfig(
            activityAmbientGlow = false,
            showFlashlightStepDots = false,
            expandedVisualizerPosition = OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS,
        )
        val parsed = IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(backup))!!
        assertFalse(parsed.activityAmbientGlow)
        assertFalse(parsed.showFlashlightStepDots)
        assertEquals(OverlayPreferences.ExpandedVisualizerPosition.BESIDE_APP_ACTIONS, parsed.expandedVisualizerPosition)
        val legacyParsed = IslandConfigurationBackup.fromJson("""{"tapToExpand":false}""")!!
        assertTrue(legacyParsed.showFlashlightStepDots)
        assertEquals(OverlayPreferences.ExpandedVisualizerPosition.HEADER, legacyParsed.expandedVisualizerPosition)
    }
}
