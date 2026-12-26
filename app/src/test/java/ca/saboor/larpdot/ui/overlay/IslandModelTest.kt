package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandPosition
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.OverlayPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandModelTest {
    @Test fun playfulHoldRampsContinuouslyAndFitsTheAvailableHoldTime() {
        for (duration in 40L..OverlayPreferences.MAX_HOLD_TO_EXPAND_DURATION_MS.toLong()) {
            val wave = holdWaveform(duration, amplitudeControl = true)
            assertEquals(duration, wave.timings.sum())
            assertEquals(wave.timings.size, wave.amplitudes.size)
            assertTrue(wave.timings.all { it > 0 })
            assertEquals(18, wave.amplitudes.first())
            assertEquals(96, wave.amplitudes.last())
            assertTrue(wave.amplitudes.first() < wave.amplitudes.last())
            assertTrue((1..wave.amplitudes.lastIndex).all { wave.amplitudes[it] >= wave.amplitudes[it - 1] })
        }
    }

    @Test fun singleStrengthMotorsUseIncreasingPulsesWithGaps() {
        for (duration in 40L..OverlayPreferences.MAX_HOLD_TO_EXPAND_DURATION_MS.toLong()) {
            val wave = holdWaveform(duration, amplitudeControl = false)
            assertEquals(duration, wave.timings.sum())
            assertEquals(wave.timings.size, wave.amplitudes.size)
            assertTrue(wave.timings.all { it > 0 })
            assertEquals(3L, wave.timings.first())
            assertEquals(10L, wave.timings.last())
            assertEquals(-1, wave.amplitudes.last())
            for (i in wave.timings.indices step 2) {
                assertEquals(-1, wave.amplitudes[i])
                if (i < wave.timings.lastIndex) {
                    assertEquals(0, wave.amplitudes[i + 1])
                    assertTrue(wave.timings[i] + wave.timings[i + 1] <= 55L)
                }
                if (i > 0) assertTrue(wave.timings[i] >= wave.timings[i - 2])
            }
        }
    }

    @Test
    fun everyProviderUsesTheSameTapAndHoldPreference() {
        for (type in IslandType.entries) {
            val actions = mutableListOf<String>()
            val model = IslandModel(type, { actions.add("activate") }, { actions.add("hold") })
            model.tap(true) { actions.add("expand") }
            model.hold(true) { actions.add("expand") }
            model.tap(false) { actions.add("expand") }
            model.hold(false) { actions.add("expand") }
            assertEquals(listOf("expand", "hold", "activate", "expand"), actions)
        }
    }

    @Test
    fun pressOutcomeNeverMisfiresTapOnHoldOrNearHoldRelease() {
        // Quick tap fires TAP
        assertEquals(
            IslandPressOutcome.TAP,
            classifyIslandPressOutcome(pressDurationMs = 95L, holdDurationMs = 300L, timedOut = false, cancelled = false),
        )
        // Releasing just before 300ms hold threshold cancels cleanly instead of misfiring TAP
        assertEquals(
            IslandPressOutcome.NONE,
            classifyIslandPressOutcome(pressDurationMs = 260L, holdDurationMs = 300L, timedOut = false, cancelled = false),
        )
        // Reaching hold duration via hardware timestamp right as finger lifts still triggers HOLD
        assertEquals(
            IslandPressOutcome.HOLD,
            classifyIslandPressOutcome(pressDurationMs = 302L, holdDurationMs = 300L, timedOut = false, cancelled = false),
        )
        // Timeout triggers HOLD
        assertEquals(
            IslandPressOutcome.HOLD,
            classifyIslandPressOutcome(pressDurationMs = 300L, holdDurationMs = 300L, timedOut = true, cancelled = false),
        )
        // Cancelled drag never fires tap or hold
        assertEquals(
            IslandPressOutcome.NONE,
            classifyIslandPressOutcome(pressDurationMs = 120L, holdDurationMs = 300L, timedOut = false, cancelled = true),
        )
        // Short custom hold duration (100ms) keeps tap working up to 99ms
        assertEquals(
            IslandPressOutcome.TAP,
            classifyIslandPressOutcome(pressDurationMs = 80L, holdDurationMs = 100L, timedOut = false, cancelled = false),
        )
    }

    @Test
    fun secondaryMiniPillOpensOnSwipeRightAndHidesWhenAlreadyShown() {
        assertEquals(true, nextSecondaryMiniPillState(isMiniPill = false, canShowMiniPill = true, swipeRight = true))
        assertNull(nextSecondaryMiniPillState(isMiniPill = false, canShowMiniPill = true, swipeRight = false))
        assertNull(nextSecondaryMiniPillState(isMiniPill = false, canShowMiniPill = false, swipeRight = true))
        assertEquals(false, nextSecondaryMiniPillState(isMiniPill = true, canShowMiniPill = true, swipeRight = false))
        assertEquals(false, nextSecondaryMiniPillState(isMiniPill = true, canShowMiniPill = true, swipeRight = true))
    }

    @Test
    fun swipeRevealFollowsTravelInEitherDirectionAndStopsAtTheEndpoints() {
        assertEquals(0.25f, islandSwipeReveal(start = 0f, revealTravel = 20f, fullTravel = 80f), 0f)
        assertEquals(0.10f, islandSwipeReveal(start = 0f, revealTravel = 8f, fullTravel = 80f), 0.0001f)
        assertEquals(0f, islandSwipeReveal(start = 0f, revealTravel = -10f, fullTravel = 80f), 0f)
        assertEquals(0.75f, islandSwipeReveal(start = 1f, revealTravel = -20f, fullTravel = 80f), 0f)
        assertEquals(1f, islandSwipeReveal(start = 1f, revealTravel = 10f, fullTravel = 80f), 0f)
        assertEquals(0f, islandSwipeReveal(start = 1f, revealTravel = -100f, fullTravel = 80f), 0f)
    }

    @Test
    fun alwaysShowSecondaryInfoAppliesPerIslandKindAndActivityType() {
        val timer = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "timer_1",
            packageName = "com.clock",
            appName = "Clock",
            title = "Timer",
            text = "2:00",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.TIMER,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = true,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
        )
        val chargeLimit = timer.copy(
            key = "system_battery_charge_limit",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
        )
        val charging = timer.copy(
            key = "system_battery_charging",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
        )
        val settings = ca.saboor.larpdot.notification.NotificationActivitySettings(
            alwaysShowSecondaryInfoIds = setOf("timers", "charge_limit"),
        )
        val customShown = CustomIsland(id = "c1", alwaysShowSecondaryInfo = true)
        val customHidden = CustomIsland(id = "c2", alwaysShowSecondaryInfo = false)

        assertTrue(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.MEDIA), null, null, musicAlwaysShow = true, flashlightAlwaysShow = false, activitySettings = settings))
        assertFalse(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.FLASHLIGHT), null, null, musicAlwaysShow = true, flashlightAlwaysShow = false, activitySettings = settings))
        assertTrue(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.FLASHLIGHT), null, null, musicAlwaysShow = false, flashlightAlwaysShow = true, activitySettings = settings))
        assertTrue(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = timer.key), timer, null, false, false, settings))
        assertTrue(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = chargeLimit.key), chargeLimit, null, false, false, settings))
        assertFalse(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = charging.key), charging, null, false, false, settings))
        assertTrue(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.CUSTOM, customIslandId = "c1"), null, customShown, false, false, settings))
        assertFalse(isSlotAlwaysShowingSecondaryInfo(IslandSlot(IslandType.CUSTOM, customIslandId = "c2"), null, customHidden, false, false, settings))
    }

    @Test
    fun collapseRightWingAppliesPerIslandKindAndActivityType() {
        val timer = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "timer-1",
            packageName = "com.android.deskclock",
            appName = "Clock",
            title = "Timer",
            text = "2:00",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.TIMER,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = true,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
        )
        val chargeLimit = timer.copy(
            key = "system_battery_charge_limit",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
        )
        val charging = timer.copy(
            key = "system_battery_charging",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
        )
        val settings = ca.saboor.larpdot.notification.NotificationActivitySettings(
            collapseRightWingIds = setOf("timers", "charge_limit"),
        )
        val customCollapsible = CustomIsland(id = "c1", collapseRightWing = true)
        val customPinned = CustomIsland(id = "c2", collapseRightWing = false)

        assertTrue(isIslandRightWingCollapsible(IslandType.MEDIA, null, null, musicCollapseRightWing = true, flashlightCollapseRightWing = false, activitySettings = settings))
        assertFalse(isIslandRightWingCollapsible(IslandType.FLASHLIGHT, null, null, musicCollapseRightWing = true, flashlightCollapseRightWing = false, activitySettings = settings))
        assertTrue(isIslandRightWingCollapsible(IslandType.FLASHLIGHT, null, null, musicCollapseRightWing = false, flashlightCollapseRightWing = true, activitySettings = settings))
        assertTrue(isIslandRightWingCollapsible(IslandType.NOTIFICATION_ACTIVITY, timer, null, false, false, settings))
        assertTrue(isIslandRightWingCollapsible(IslandType.NOTIFICATION_ACTIVITY, chargeLimit, null, false, false, settings))
        assertFalse(isIslandRightWingCollapsible(IslandType.NOTIFICATION_ACTIVITY, charging, null, false, false, settings))
        assertTrue(isIslandRightWingCollapsible(IslandType.CUSTOM, null, customCollapsible, false, false, settings))
        assertFalse(isIslandRightWingCollapsible(IslandType.CUSTOM, null, customPinned, false, false, settings))

        val emptySlot = CustomIslandSlot(width = 64, height = 24)
        assertEquals(0f, customSlotWingWidth(emptySlot, androidx.compose.ui.unit.Dp(32f)).value, 0.01f)
        val iconSlot = CustomIslandSlot(icon = CustomIslandIcon.STAR, width = 64, height = 24)
        assertTrue(customSlotWingWidth(iconSlot, androidx.compose.ui.unit.Dp(32f)).value > 0f)
    }

    @Test
    fun secondaryDetailsUseMeasuredIconAndTextWidthsInEitherOrder() {
        val icon = CustomIslandSlot(image = CustomIslandImage.NOTIFICATION_ICON, width = 24, height = 24)
        val label = CustomIslandSlot(text = "Pick up in", width = 120, height = 24)
        val island = CustomIsland(id = "ride", left = icon, right = label)
        val wings = secondaryCustomWings(island, 28.dp, rightTextWidth = 80.dp, notificationIconWidth = 46.dp)
        assertEquals(CompactMediaWings(46f, 80f), wings)
        assertEquals(
            CompactMediaWings(80f, 46f),
            secondaryCustomWings(island.copy(left = label, right = icon), 28.dp,
                leftTextWidth = 80.dp, notificationIconWidth = 46.dp),
        )
        for (type in listOf(IslandType.CUSTOM, IslandType.NOTIFICATION_ACTIVITY)) {
            assertEquals(142f, secondaryItemWidthDp(type, 28f, true, measuredWings = wings), 0.01f)
            assertEquals(28f, secondaryItemWidthDp(type, 28f, false, measuredWings = wings), 0.01f)
        }
    }

    @Test
    fun circularCustomImagesKeepTheirDiameterAsTheOtherWingOpens() {
        val mic = CustomIslandSlot(icon = CustomIslandIcon.MIC, width = 24, height = 24)
        for (image in listOf(CustomIslandImage.ALBUM_ART, CustomIslandImage.NOTIFICATION_IMAGE, CustomIslandImage.APP_ICON)) {
            val photo = CustomIslandSlot(image = image, width = 24, height = 24)
            val island = CustomIsland(id = "photo", left = photo, right = mic)
            assertEquals(25.dp, customSlotWingWidth(photo, 28.dp))
            assertEquals(22.dp, customSlotWingWidth(mic, 28.dp))
            val insets = island.compactInsets(28.dp)
            assertEquals(CompactInsets(3.dp, 6.dp), insets)
            val wings = requireNotNull(secondaryCustomWings(island, 28.dp))
            val width = secondaryItemWidthDp(IslandType.CUSTOM, 28f, true, measuredWings = wings, insets = insets)
            assertEquals(51f, width, 0.001f)
            for (step in 33..51) assertEquals(22.dp, wings.secondaryLeadingWidth(step.dp, 28.dp, insets))
            val reversed = island.copy(left = mic, right = photo)
            assertEquals(CompactInsets(6.dp, 3.dp), reversed.compactInsets(28.dp))
            assertEquals(CompactMediaWings(16f, 22f), secondaryCustomWings(reversed, 28.dp))
        }
    }

    @Test
    fun secondaryDetailsMatchSideInsetsToTheSpaceAboveAndBelowTheIcon() {
        for (thickness in listOf(18.dp, 24.dp, 28.dp, 32.dp, 40.dp)) {
            val height = compactContentSize(thickness)
            val wings = CompactMediaWings(height.value * 2.5f, 52f)
            val width = secondaryItemWidthDp(
                IslandType.NOTIFICATION_ACTIVITY, thickness.value, true, measuredWings = wings,
            )
            val horizontalInset = (width - wings.widthDp - compactContentGap.value) / 2f
            assertEquals((thickness - height).value / 2f, horizontalInset, 0.01f)
        }
    }

    @Test
    fun narrowSecondaryPillSharesSpaceAndKeepsTheIconVisibleDuringReveal() {
        val wings = CompactMediaWings(46f, 80f)
        assertEquals(46f, wings.secondaryLeadingWidth(142.dp, 28.dp).value, 0.01f)
        assertEquals(23f, wings.secondaryLeadingWidth(79.dp, 28.dp).value, 0.01f)
        assertEquals(18f, wings.secondaryLeadingWidth(38.dp, 28.dp).value, 0.01f)
    }

    @Test
    fun customSecondaryMiniPillExpandsWhenBothWingsHaveContent() {
        val withBothWings = CustomIsland(
            id = "custom-both",
            left = CustomIslandSlot(
                icon = CustomIslandIcon.MUSIC,
                width = CustomIslandPosition.LEFT.defaultWidth,
                height = CustomIslandPosition.LEFT.defaultHeight,
            ),
            right = CustomIslandSlot(
                text = "3:24",
                width = 48,
                height = CustomIslandPosition.RIGHT.defaultHeight,
            ),
        )
        val wings = secondaryCustomWings(withBothWings, 32.dp, rightTextWidth = 28.dp)
        assertEquals(CompactMediaWings(18f, 28f), wings)
        val miniPillWidth = secondaryItemWidthDp(
            type = IslandType.CUSTOM,
            thicknessDp = 32f,
            isMiniPill = true,
            measuredWings = wings,
        )
        assertEquals(64f, miniPillWidth, 0.01f)

        val leftOnly = withBothWings.copy(
            right = CustomIslandSlot(
                width = CustomIslandPosition.RIGHT.defaultWidth,
                height = CustomIslandPosition.RIGHT.defaultHeight,
            ),
        )
        val leftOnlyWings = secondaryCustomWings(leftOnly, 32.dp)
        assertNull(leftOnlyWings)
        assertEquals(
            32f,
            secondaryItemWidthDp(
                type = IslandType.CUSTOM,
                thicknessDp = 32f,
                isMiniPill = true,
                measuredWings = leftOnlyWings,
            ),
            0.01f,
        )
    }

    @Test
    fun smallerBubblesModeHandlesOffAlwaysAndDynamic() {
        assertEquals("Dynamic", OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.label)
        assertTrue(OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.shouldShrink(2, crowded = true))
        assertFalse(OverlayPreferences.SmallerBubblesMode.OFF.shouldShrink(2, crowded = true))
        assertTrue(OverlayPreferences.SmallerBubblesMode.ALWAYS.shouldShrink(2, crowded = true))

        assertFalse(OverlayPreferences.SmallerBubblesMode.OFF.shouldShrink(0))
        assertFalse(OverlayPreferences.SmallerBubblesMode.OFF.shouldShrink(5))

        assertTrue(OverlayPreferences.SmallerBubblesMode.ALWAYS.shouldShrink(1))
        assertTrue(OverlayPreferences.SmallerBubblesMode.ALWAYS.shouldShrink(4))

        assertFalse(OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.shouldShrink(2))
        assertFalse(OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.shouldShrink(3))
        assertTrue(OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.shouldShrink(4))
        assertTrue(OverlayPreferences.SmallerBubblesMode.MORE_THAN_THREE.shouldShrink(6))
    }

    @Test
    fun activityIconTintUsesAppColorWhenEnabledAndFallsBackToMaterialYou() {
        val materialYou = Color(0xFFD0BCFF)
        val wazeBlue = Color(0xFF33CCFF)
        val mapsGreenInt = 0xFF34A853.toInt()

        val mapsNav = NotificationActivityInfo(
            key = "nav-maps",
            packageName = "com.google.android.apps.maps",
            appName = "Maps",
            title = "Turn right",
            text = "5 min",
            kind = NotificationActivityKind.NAVIGATION,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
            notificationColor = mapsGreenInt,
        )
        // Toggle off -> Material You primary color
        assertEquals(
            materialYou,
            resolveActivityIconTint(mapsNav, useAppColor = false, appDominantColor = wazeBlue, primaryColor = materialYou),
        )
        // Toggle on -> prefers notification color when available
        assertEquals(
            Color(ca.saboor.larpdot.media.DominantColorExtractor.ensureColorVisible(mapsGreenInt)),
            resolveActivityIconTint(mapsNav, useAppColor = true, appDominantColor = wazeBlue, primaryColor = materialYou),
        )
        // Toggle on without notification color -> falls back to app icon dominant color (e.g. Waze blue)
        assertEquals(
            wazeBlue,
            resolveActivityIconTint(mapsNav.copy(notificationColor = null), useAppColor = true, appDominantColor = wazeBlue, primaryColor = materialYou),
        )
        // Toggle on with neither notification color nor dominant color -> falls back to Material You
        assertEquals(
            materialYou,
            resolveActivityIconTint(mapsNav.copy(notificationColor = null), useAppColor = true, appDominantColor = null, primaryColor = materialYou),
        )
        // System activities keep standard tint even when toggle is enabled
        val systemBluetooth = mapsNav.copy(
            packageName = "system",
            kind = NotificationActivityKind.BLUETOOTH,
            notificationColor = mapsGreenInt,
        )
        assertEquals(
            materialYou,
            resolveActivityIconTint(systemBluetooth, useAppColor = true, appDominantColor = wazeBlue, primaryColor = materialYou),
        )
    }

    @Test
    fun activityAccentColorMatchesIconAndButtonContrastForApps() {
        val materialYou = Color(0xFFD0BCFF)
        val appOrange = Color(0xFFFF6D00)
        val mapsGreenInt = 0xFF34A853.toInt()
        val mapsGreenVisible = Color(ca.saboor.larpdot.media.DominantColorExtractor.ensureColorVisible(mapsGreenInt))

        val mapsNav = NotificationActivityInfo(
            key = "nav-maps",
            packageName = "com.google.android.apps.maps",
            appName = "Maps",
            title = "Turn right",
            text = "5 min",
            kind = NotificationActivityKind.NAVIGATION,
            progress = null,
            progressMax = null,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
            notificationColor = mapsGreenInt,
        )
        // App navigation with app icon color enabled -> buttons/styling match the icon color
        assertEquals(
            mapsGreenVisible,
            resolveActivityAccentColor(mapsNav, useAppColor = true, appDominantColor = appOrange, primaryColor = materialYou),
        )
        // Call without app icon color enabled -> buttons/styling match the green call icon
        val phoneCall = mapsNav.copy(kind = NotificationActivityKind.CALL, notificationColor = null)
        assertEquals(
            Color(0xFF4CAF50),
            resolveActivityAccentColor(phoneCall, useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
        // High-contrast button content color adapts to bright vs dark accents
        assertEquals(Color(0xFF141416), activityButtonContentColor(Color(0xFF80FFD4)))
        assertEquals(Color.White, activityButtonContentColor(Color(0xFF1E40AF)))

        // Live Update and generic Progress activities always use the notification icon + app color
        // (preferring notificationColor, then appDominantColor) instead of the raw launcher app icon.
        val uberLive = mapsNav.copy(
            key = "live-uber",
            packageName = "com.ubercab",
            appName = "Uber",
            title = "Driver arriving",
            kind = NotificationActivityKind.LIVE_UPDATE,
            notificationColor = 0xFF276EF1.toInt(),
        )
        val expectedUberBlue = Color(ca.saboor.larpdot.media.DominantColorExtractor.ensureColorVisible(0xFF276EF1.toInt()))
        assertTrue(usesAppNotificationStyle(uberLive))
        assertEquals(
            expectedUberBlue,
            resolveActivityIconTint(uberLive, useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
        assertEquals(
            appOrange,
            resolveActivityIconTint(uberLive.copy(notificationColor = null), useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
        assertEquals(
            expectedUberBlue,
            resolveActivityAccentColor(uberLive, useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
        val genericProgress = uberLive.copy(
            key = "prog-upload",
            title = "Uploading video",
            text = "45%",
            kind = NotificationActivityKind.PROGRESS,
            notificationColor = null,
        )
        assertTrue(usesAppNotificationStyle(genericProgress))
        assertEquals(
            appOrange,
            resolveActivityIconTint(genericProgress, useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
        val downloadProgress = genericProgress.copy(
            title = "Downloading update",
        )
        assertFalse(usesAppNotificationStyle(downloadProgress))
        assertEquals(
            materialYou,
            resolveActivityIconTint(downloadProgress, useAppColor = false, appDominantColor = appOrange, primaryColor = materialYou),
        )
    }

    @Test
    fun exitingBubblesStayInPlaceUntilPruned() {
        fun displayed(previous: List<IslandSlot>, active: List<IslandSlot>) =
            reconcileSecondaryShells(previous.map { SecondaryShell(it) }, active).map { it.slot }
        val media = IslandSlot(IslandType.MEDIA)
        val flashlight = IslandSlot(IslandType.FLASHLIGHT)
        val custom = IslandSlot(IslandType.CUSTOM, customIslandId = "custom-1")

        // Adding a second bubble preserves order
        assertEquals(
            listOf(media, flashlight),
            displayed(previous = listOf(media), active = listOf(media, flashlight)),
        )
        // Removing a middle bubble retains it at its relative position while animating out
        assertEquals(
            listOf(media, flashlight, custom),
            displayed(
                previous = listOf(media, flashlight, custom),
                active = listOf(media, custom),
            ),
        )
        // Removing the first bubble retains it at index 0 while the second remains active
        assertEquals(
            listOf(media, flashlight),
            displayed(previous = listOf(media, flashlight), active = listOf(flashlight)),
        )
        // Removing the last bubble retains it while exiting
        assertEquals(
            listOf(flashlight),
            displayed(previous = listOf(flashlight), active = emptyList()),
        )
    }

    @Test
    fun secondaryReplacementsOnlyGrowTheExtraShell() {
        val music = IslandSlot(IslandType.MEDIA)
        val light = IslandSlot(IslandType.FLASHLIGHT)
        val ride = IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = "ride")
        val flight = IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = "flight")
        val initial = listOf(SecondaryShell(music), SecondaryShell(light))
        val next = reconcileSecondaryShells(initial, listOf(ride, light, flight))
        assertEquals(listOf(ride, light, flight), next.map { it.slot })
        assertEquals(initial.map { it.identity }, next.take(2).map { it.identity })
        assertEquals(3, next.map { it.identity }.distinct().size)
        val left = reconcileSecondaryShells(initial.asReversed(), listOf(flight, light, ride), leading = true)
        assertEquals(listOf(flight, light, ride), left.map { it.slot })
        assertEquals(initial.asReversed().map { it.identity }, left.takeLast(2).map { it.identity })
    }

    @Test
    fun replacingANeighborDuringAMergeKeepsTheSameShellClosing() {
        val music = IslandSlot(IslandType.MEDIA)
        val light = IslandSlot(IslandType.FLASHLIGHT)
        val ride = IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = "ride")
        val initial = listOf(SecondaryShell(music), SecondaryShell(light))
        val merging = reconcileSecondaryShells(initial, listOf(light))
        val replaced = reconcileSecondaryShells(merging, listOf(ride))
        assertEquals(listOf(music, ride), replaced.map { it.slot })
        assertEquals(listOf(false, true), replaced.map { it.active })
        assertEquals(initial.map { it.identity }, replaced.map { it.identity })
        val reversed = reconcileSecondaryShells(replaced, listOf(music, ride))
        assertEquals(initial.map { it.identity }, reversed.map { it.identity })
        assertTrue(reversed.all { it.active })
    }

    @Test
    fun liveUpdateActivityShowsShortCriticalTextAndRespectsToggle() {
        val liveUpdate = NotificationActivityInfo(
            key = "live-uber",
            packageName = "com.ubercab",
            appName = "Uber",
            title = "Driver arriving",
            text = "White Camry • ABC 123",
            kind = NotificationActivityKind.LIVE_UPDATE,
            progress = 75,
            progressMax = 100,
            progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null,
            chronometerCountsDown = false,
            postedAtMillis = 1L,
            contentIntent = null,
            actions = emptyList(),
            shortCriticalText = "3 min",
        )
        assertEquals("3 min", compactStatusFallback(liveUpdate))
        assertTrue(hasCompactStatusContent(liveUpdate))
        assertEquals("75%", compactStatusFallback(liveUpdate.copy(shortCriticalText = null)))

        val enabledSettings = ca.saboor.larpdot.notification.NotificationActivitySettings(liveUpdates = true)
        val disabledSettings = ca.saboor.larpdot.notification.NotificationActivitySettings(liveUpdates = false)
        assertTrue(enabledSettings.allows(NotificationActivityKind.LIVE_UPDATE))
        assertFalse(disabledSettings.allows(NotificationActivityKind.LIVE_UPDATE))
    }
}
