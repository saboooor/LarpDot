package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandSettings
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.enforceSingleSwipeDownIsland
import org.junit.Assert.*
import org.junit.Test

class IslandStackTest {
    private val customIsland = CustomIsland("test", "Test island")

    private fun stickySides(
        slots: List<String>,
        previous: SecondarySideSplit<String>,
        leftRoom: Float = 100f,
        rightRoom: Float = 100f,
        extent: (String) -> Float = { 20f },
    ) = keepSecondarySlotsOnTheirSide(
        slots, previous, splitSecondarySlots(slots), leftRoom, rightRoom,
        dotStride = 20f, leftWingCount = 1, rightWingCount = 1, extent = extent,
    )

    @Test fun secondarySlotsKeepTheirSideWhenAnotherBubbleDisappearsOrGrows() {
        val original = SecondarySideSplit(listOf("left"), listOf("right", "outer"))
        val afterRemoval = stickySides(listOf("right", "outer"), original) { if (it == "right") 60f else 20f }
        assertEquals(SecondarySideSplit(emptyList(), listOf("right", "outer")), afterRemoval)
        assertEquals(
            SecondarySideSplit(listOf("new"), afterRemoval.right),
            stickySides(listOf("new", "right", "outer"), afterRemoval),
        )
    }

    @Test fun secondarySlotsMoveOnlyTheOutermostOverflowAndStayThereWhenRoomReturns() {
        val slots = listOf("inner", "outer", "right")
        val original = SecondarySideSplit(listOf("outer", "inner"), listOf("right"))
        val moved = stickySides(slots, original, leftRoom = 20f)
        assertEquals(SecondarySideSplit(listOf("inner"), listOf("outer", "right")), moved)
        assertEquals(moved, stickySides(slots, moved))
    }

    @Test fun customIslandTakesThePrimarySlotWhenBuiltInIslandsAreIdle() {
        val idle = builtInIslandSlots(false, false, null, emptyList(), custom = customIsland)
        assertEquals(listOf(IslandSlot(IslandType.CUSTOM, customIslandId = customIsland.id)), idle.ordered.map { it.content })

        val busy = builtInIslandSlots(true, true, null, emptyList(), custom = customIsland)
        assertEquals(
            listOf(IslandSlot(IslandType.MEDIA), IslandSlot(IslandType.FLASHLIGHT)),
            busy.ordered.map { it.content },
        )
    }

    @Test fun alwaysShowsCustomIslandAlongsideBuiltInActivities() {
        val always = customIsland.copy(visibility = CustomIslandVisibility.ALWAYS)
        val stack = builtInIslandSlots(true, true, null, emptyList(), custom = always)
        assertEquals(
            listOf(IslandSlot(IslandType.CUSTOM, customIslandId = always.id), IslandSlot(IslandType.MEDIA), IslandSlot(IslandType.FLASHLIGHT)),
            stack.ordered.map { it.content },
        )
    }

    @Test fun customPriorityCanPlaceTheActiveIslandInASecondarySlot() {
        val always = customIsland.copy(visibility = CustomIslandVisibility.ALWAYS)
        val custom = IslandPriorityItem.Custom(always.id)
        val stack = builtInIslandSlots(
            music = true,
            flashlight = true,
            activity = null,
            shortTerms = emptyList(),
            priorityOrder = listOf(IslandPriorityItem.MEDIA, custom, IslandPriorityItem.FLASHLIGHT),
            custom = always,
        )
        assertEquals(
            listOf(IslandSlot(IslandType.MEDIA), IslandSlot(IslandType.CUSTOM, customIslandId = always.id), IslandSlot(IslandType.FLASHLIGHT)),
            stack.ordered.map { it.content },
        )
    }

    @Test fun customPriorityUsesStableIdsAndIgnoresDeletedIslands() {
        val existing = IslandPriorityItem.Custom(customIsland.id)
        val added = customIsland.copy(id = "another", name = "Another")
        val order = islandPriorityOrderWithCustom(
            listOf(IslandPriorityItem.MEDIA, IslandPriorityItem.Custom("deleted"), existing),
            listOf(customIsland.copy(name = "Renamed"), added),
        )
        assertEquals(listOf(IslandPriorityItem.Custom(added.id), IslandPriorityItem.MEDIA, existing), order.take(3))
        assertEquals(existing, IslandPriorityItem.fromName(existing.name))
        assertEquals(IslandPriorityItem.MEDIA, IslandPriorityItem.fromName("MEDIA"))
    }

    @Test fun conditionalIslandOnlyAppearsWhenItsSelectedActivityIsVisible() {
        val conditional = customIsland.copy(
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.FLASHLIGHT,
        )
        val noMatch = builtInIslandSlots(true, false, null, emptyList(), custom = conditional)
        assertEquals(listOf(IslandSlot(IslandType.MEDIA)), noMatch.ordered.map { it.content })
        val match = builtInIslandSlots(false, true, null, emptyList(), custom = conditional)
        assertEquals(
            listOf(IslandSlot(IslandType.CUSTOM, customIslandId = conditional.id), IslandSlot(IslandType.FLASHLIGHT)),
            match.ordered.map { it.content },
        )
    }

    @Test fun ongoingLiveUpdatesShareTheStackAndKeepTheirPositionsOnRefresh() {
        val first = NotificationActivityInfo(
            key = "first", packageName = "example.delivery", appName = "Delivery", title = "On the way", text = "Soon",
            kind = NotificationActivityKind.LIVE_UPDATE,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null, chronometerCountsDown = false,
            postedAtMillis = 1L, contentIntent = null, actions = emptyList(),
        )
        val second = first.copy(key = "second", postedAtMillis = 2L, startedAtMillis = 2L)
        val refreshedFirst = first.copy(text = "Arriving", postedAtMillis = 3L)
        val eligible = listOf(refreshedFirst, second)
        val primary = NotificationActivityState.selectBestActivity(eligible)
        assertEquals(second, primary)

        val stack = builtInIslandSlots(false, false, primary, emptyList(), eligibleActivities = eligible)
        assertEquals(listOf("second", "first"), stack.ordered.map { it.content.activityKey })

        val afterDismissal = builtInIslandSlots(false, false, null, emptyList(), eligibleActivities = listOf(first))
        assertEquals("first", afterDismissal.primary?.content?.activityKey)
    }

    @Test fun simultaneousStatusesUseDistinctSecondarySlotsAlongsideOtherProviders() {
        fun status(key: String) = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = key, packageName = "android", appName = "System", title = "Charging", text = null,
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null, chronometerCountsDown = false,
            postedAtMillis = 1L, contentIntent = null, actions = emptyList(),
        )
        val charging = status("charging")
        val bluetooth = status("bluetooth")
        val sound = status("sound")
        val stack = builtInIslandSlots(true, true, charging, listOf(charging, bluetooth, sound))
        assertEquals(5, stack.ordered.size)
        assertEquals(5, stack.ordered.map { it.content }.distinct().size)
        assertEquals(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "charging"), stack.primary?.content)
        assertTrue(stack.secondary.any { it.content == IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "bluetooth") })
        assertTrue(stack.secondary.any { it.content == IslandSlot(IslandType.MEDIA) })
        val after = builtInIslandSlots(true, true, bluetooth, listOf(bluetooth, sound))
        assertFalse(after.ordered.any { it.content.activityKey == "charging" })
    }

    @Test fun everyBuiltInCombinationKeepsEachActiveProviderExactlyOnce() {
        for (mask in 0..7) {
            val music = mask and 1 != 0
            val flashlight = mask and 2 != 0
            val activity = mask and 4 != 0
            val expected = buildList {
                if (activity) add(IslandType.NOTIFICATION_ACTIVITY)
                if (music) add(IslandType.MEDIA)
                if (flashlight) add(IslandType.FLASHLIGHT)
            }
            val stack = builtInIslandStack(music, flashlight, activity)
            assertEquals(expected, stack.ordered.map { it.content })
            assertEquals(expected.firstOrNull(), stack.primary?.content)
            assertEquals(expected.drop(1), stack.secondary.map { it.content })
        }
    }

    @Test fun endingPrimaryPromotesMusicAndKeepsFlashlightInADot() {
        val before = builtInIslandStack(true, true, true)
        val after = builtInIslandStack(true, true, false)
        assertEquals(before.secondary, after.ordered)
    }

    @Test fun navigationIsLowerPriorityThanMusicEvenWithRightWingEta() {
        val stack = builtInIslandStack(
            music = true,
            flashlight = false,
            activity = true,
            activityHasRightWing = true,
            activityKind = ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
        )
        // Music (priority 200) wins over Navigation (priority 150)
        assertEquals(IslandType.MEDIA, stack.primary?.content)
        assertEquals(listOf(IslandType.NOTIFICATION_ACTIVITY), stack.secondary.map { it.content })
    }

    @Test fun activityWithoutRightWingIsDemotedToDotSoMusicTakesOver() {
        // When activity has no right wing content (no progress percentage, ETA, or chronometer),
        // it is demoted to a dot (priority 150) so two-sided music (priority 200) takes over the primary island.
        val stack = builtInIslandStack(
            music = true,
            flashlight = true,
            activity = true,
            activityHasRightWing = false,
        )
        assertEquals(IslandType.MEDIA, stack.primary?.content)
        assertEquals(
            listOf(IslandType.NOTIFICATION_ACTIVITY, IslandType.FLASHLIGHT),
            stack.secondary.map { it.content },
        )
    }

    @Test fun activityWithRightWingWinsPrimaryOverMusic() {
        // When activity has right-wing status (e.g. progress percentage 75%, timer countdown, or ETA),
        // it keeps top priority (300) over music (200).
        val stack = builtInIslandStack(
            music = true,
            flashlight = true,
            activity = true,
            activityHasRightWing = true,
        )
        assertEquals(IslandType.NOTIFICATION_ACTIVITY, stack.primary?.content)
        assertEquals(
            listOf(IslandType.MEDIA, IslandType.FLASHLIGHT),
            stack.secondary.map { it.content },
        )
    }

    @Test fun activityWithoutRightWingWinsOverFlashlightWhenMusicInactive() {
        // If music is not active, single-sided activity (150) still beats flashlight (100)
        val stack = builtInIslandStack(
            music = false,
            flashlight = true,
            activity = true,
            activityHasRightWing = false,
        )
        assertEquals(IslandType.NOTIFICATION_ACTIVITY, stack.primary?.content)
        assertEquals(listOf(IslandType.FLASHLIGHT), stack.secondary.map { it.content })
    }

    @Test fun futureProvidersParticipateWithoutChangingTheResolver() {
        val entries = listOf(
            IslandCandidate("download:1", 100, "Download"),
            IslandCandidate("call:1", 400, "Call"),
            IslandCandidate("navigation", 300, "Navigation"),
            IslandCandidate("download:2", 100, "Another download"),
        )
        val stack = resolveIslandStack(entries)
        assertEquals("Call", stack.primary?.content)
        assertEquals(listOf("navigation", "download:1", "download:2"), stack.secondary.map { it.id })
        assertEquals(stack, resolveIslandStack(entries.reversed()))
    }

    @Test fun twoDotsFitOnANarrowDisplayWithoutMovingTheCameraAnchor() {
        val width = stackedPillWidth(234f, 28f, 2, 360f)
        assertEquals(234f, width, 0.001f)
        val dotExtent = 28f + 8f
        // Left dot fits within screen bounds
        assertTrue(180f - width / 2f - dotExtent >= 0f)
        // Right dot fits within screen bounds
        assertTrue(180f + width / 2f + dotExtent <= 360f)

        // When requested width exceeds available symmetrically constrained space (360 - 2*36 = 288):
        val constrainedWidth = stackedPillWidth(300f, 28f, 2, 360f)
        assertEquals(288f, constrainedWidth, 0.001f)
        assertTrue(180f - constrainedWidth / 2f - dotExtent >= 0f)
        assertTrue(180f + constrainedWidth / 2f + dotExtent <= 360f)

        assertEquals(234f, stackedPillWidth(234f, 28f, 0, 360f), 0.001f)
    }

    @Test fun twoSecondaryCandidatesAreIdentifiedForLeftAndRightDots() {
        val stack = builtInIslandStack(music = true, flashlight = true, activity = true, activityHasRightWing = true)
        assertEquals(2, stack.secondary.size)
        // In this 3-item configuration:
        // Primary: NOTIFICATION_ACTIVITY (main pill)
        // Secondary[0]: MEDIA (left dot)
        // Secondary[1]: FLASHLIGHT (right dot)
        assertEquals(IslandType.NOTIFICATION_ACTIVITY, stack.primary?.content)
        assertEquals(IslandType.MEDIA, stack.secondary[0].content)
        assertEquals(IslandType.FLASHLIGHT, stack.secondary[1].content)
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicateIdentitiesAreRejected() {
        resolveIslandStack(listOf(IslandCandidate("same", 1, 1), IslandCandidate("same", 2, 2)))
    }

    @Test fun secondaryItemWidthReturnsThicknessWhenMiniPillDisabled() {
        val thickness = 28f
        assertEquals(thickness, secondaryItemWidthDp(IslandType.MEDIA, thickness, false, "100%", "5m", musicRightInfoExtentDp = 16f), 0.001f)
        assertEquals(thickness, secondaryItemWidthDp(IslandType.FLASHLIGHT, thickness, false, "100%", "5m"), 0.001f)
        assertEquals(thickness, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, thickness, false, "100%", "5m"), 0.001f)
    }

    @Test fun secondaryItemWidthExpandsToMiniPillWhenEnabledAndContentPresent() {
        val thickness = 28f
        // The music mini pill adds its trailing content width and inset
        assertEquals(thickness + 28f, secondaryItemWidthDp(IslandType.MEDIA, thickness, true, "", null, musicRightInfoExtentDp = 16f), 0.001f)
        // Media without right-side info stays a dot
        assertEquals(thickness, secondaryItemWidthDp(IslandType.MEDIA, thickness, true, "", null), 0.001f)

        // Flashlight with status expands by 24dp
        assertEquals(thickness + 24f, secondaryItemWidthDp(IslandType.FLASHLIGHT, thickness, true, "100%", null), 0.001f)
        // Flashlight without status stays a dot
        assertEquals(thickness, secondaryItemWidthDp(IslandType.FLASHLIGHT, thickness, true, "", null), 0.001f)

        // Notification activity with short status (e.g. "5m") expands by 24dp
        assertEquals(thickness + 24f, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, thickness, true, "", "5m"), 0.001f)
        // Notification activity with longer status (e.g. "12:30") expands by 34dp
        assertEquals(thickness + 34f, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, thickness, true, "", "12:30"), 0.001f)
        // Notification activity with empty/null status stays a dot
        assertEquals(thickness, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, thickness, true, "", null), 0.001f)
        assertEquals(thickness, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, thickness, true, "", ""), 0.001f)
    }

    @Test fun earbudMiniPillFitsBothRingsAndTheGap() {
        assertEquals(44f, secondaryItemWidthDp(
            IslandType.NOTIFICATION_ACTIVITY, 24f, true, "", null,
            smaller = true, hasEarbudBatteryLevels = true,
        ), 0.001f)
        assertEquals(24f, secondaryItemWidthDp(
            IslandType.NOTIFICATION_ACTIVITY, 24f, false, "", null,
            hasEarbudBatteryLevels = true,
        ), 0.001f)
    }

    @Test fun smallerSecondaryMiniPillsReduceExtraSpaceWhileFittingTheirContents() {
        assertEquals(48f, secondaryItemWidthDp(IslandType.MEDIA, 24f, true, "", null, smaller = true, musicRightInfoExtentDp = 12f), 0.001f)
        assertEquals(44f, secondaryItemWidthDp(IslandType.FLASHLIGHT, 24f, true, "100%", null, smaller = true), 0.001f)
        assertEquals(51f, secondaryItemWidthDp(IslandType.FLASHLIGHT, 28f, true, "100%", null, smaller = true), 0.001f)
        assertEquals(54f, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, 24f, true, "", "12:30", smaller = true), 0.001f)
        assertEquals(24f, secondaryItemWidthDp(IslandType.NOTIFICATION_ACTIVITY, 24f, true, "", null, smaller = true), 0.001f)
    }

    @Test fun stackedPillWidthWithExtentsConstrainsCorrectlyForAsymmetricExtents() {
        val thickness = 28f
        val leftExtent = 56f + 8f // Mini pill on left
        val rightExtent = 28f + 8f // Dot on right
        val availableWidth = 360f

        val pillWidth = stackedPillWidthWithExtents(
            requested = 250f,
            thickness = thickness,
            leftExtent = leftExtent,
            rightExtent = rightExtent,
            availableWidth = availableWidth,
        )
        // maxExtent is 64f. Symmetrical space is 360 - 2 * 64 = 232f.
        assertEquals(232f, pillWidth, 0.001f)
        // Anchored at screen center (180):
        val halfPill = pillWidth / 2f
        assertTrue(180f - halfPill - leftExtent >= 0f)
        assertTrue(180f + halfPill + rightExtent <= availableWidth)
    }

    @Test fun compactMediaUsesTheWiderWingForBothSides() {
        assertEquals(CompactMediaWings(60f, 60f), compactMediaWings(120f, 19f))
        assertEquals(CompactMediaWings(78f, 78f), compactMediaWings(120f, 70f))
    }

    @Test fun customPriorityOrderControlsMainIslandWinner() {
        val musicFirst = listOf(
            IslandPriorityItem.MEDIA,
            IslandPriorityItem.SHORT_TERM_ALERTS,
            IslandPriorityItem.LIVE_ACTIVITIES,
            IslandPriorityItem.NAVIGATION,
            IslandPriorityItem.FLASHLIGHT,
        )
        val stack = builtInIslandStack(
            music = true,
            flashlight = true,
            activity = true,
            activityHasRightWing = true,
            activityKind = ca.saboor.larpdot.notification.NotificationActivityKind.BATTERY_CHARGING,
            priorityOrder = musicFirst,
        )
        assertEquals(IslandType.MEDIA, stack.primary?.content)
        assertEquals(listOf(IslandType.NOTIFICATION_ACTIVITY, IslandType.FLASHLIGHT), stack.secondary.map { it.content })

        val navOverMusic = listOf(
            IslandPriorityItem.NAVIGATION,
            IslandPriorityItem.MEDIA,
            IslandPriorityItem.SHORT_TERM_ALERTS,
            IslandPriorityItem.LIVE_ACTIVITIES,
            IslandPriorityItem.FLASHLIGHT,
        )
        val navStack = builtInIslandStack(
            music = true,
            flashlight = false,
            activity = true,
            activityHasRightWing = true,
            activityKind = ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
            priorityOrder = navOverMusic,
        )
        assertEquals(IslandType.NOTIFICATION_ACTIVITY, navStack.primary?.content)
        assertEquals(listOf(IslandType.MEDIA), navStack.secondary.map { it.content })
    }

    @Test fun pinnedShortTermAlertYieldsToMusicWhileAutoDismissAlertWinsMain() {
        val pinnedBt = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "system_bluetooth_watch", packageName = "android", appName = "System",
            title = "Saboor's Pixel Watch 5", text = "Watch • Connected",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BLUETOOTH,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null, chronometerCountsDown = false,
            postedAtMillis = 1L, contentIntent = null, actions = emptyList(),
            bluetoothBatteryPercent = 85, isPinnedShortTerm = true,
        )
        val autoDismissSound = pinnedBt.copy(
            key = "system_sound_mode", title = "Silent Mode", text = "Calls and alerts muted",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.SOUND_MODE,
            bluetoothBatteryPercent = null, isPinnedShortTerm = false, postedAtMillis = 2L,
        )

        // Default order: Music beats Pinned Bluetooth, putting Pinned Bluetooth in a side dot
        val withPinnedOnly = builtInIslandSlots(
            music = true,
            flashlight = false,
            activity = pinnedBt,
            shortTerms = listOf(pinnedBt),
        )
        assertEquals(IslandSlot(IslandType.MEDIA), withPinnedOnly.primary?.content)
        assertEquals(listOf(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "system_bluetooth_watch")), withPinnedOnly.secondary.map { it.content })

        // Auto-dismiss alert beats both Music and Pinned Bluetooth
        val withAutoDismiss = builtInIslandSlots(
            music = true,
            flashlight = false,
            activity = autoDismissSound,
            shortTerms = listOf(autoDismissSound, pinnedBt),
        )
        assertEquals(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "system_sound_mode"), withAutoDismiss.primary?.content)
        assertEquals(
            listOf(
                IslandSlot(IslandType.MEDIA),
                IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "system_bluetooth_watch"),
            ),
            withAutoDismiss.secondary.map { it.content },
        )
    }

    @Test fun normalizeIslandPriorityOrderDeduplicatesAndAppendsMissingEntries() {
        val normalized = normalizeIslandPriorityOrder(
            listOf(IslandPriorityItem.FLASHLIGHT, IslandPriorityItem.FLASHLIGHT, IslandPriorityItem.MEDIA),
        )
        assertEquals(
            listOf(
                IslandPriorityItem.FLASHLIGHT,
                IslandPriorityItem.MEDIA,
                IslandPriorityItem.SHORT_TERM_ALERTS,
                IslandPriorityItem.LIVE_ACTIVITIES,
                IslandPriorityItem.PINNED_SHORT_TERM,
                IslandPriorityItem.NAVIGATION,
            ),
            normalized,
        )
    }

    @Test fun bluetoothAndNavigationResolveToDistinctPrimaryAndSecondaryActivities() {
        val nav = ca.saboor.larpdot.notification.NotificationActivityInfo(
            key = "maps_nav", packageName = "com.google.android.apps.maps", appName = "Maps",
            title = "15 min", text = "Turn right on Main St",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.NAVIGATION,
            progress = null, progressMax = null, progressIndeterminate = false,
            chronometerBaseElapsedRealtime = null, chronometerCountsDown = false,
            postedAtMillis = 1L, contentIntent = null, actions = emptyList(),
        )
        val pinnedBt = nav.copy(
            key = "system_bluetooth_buds", packageName = "android", appName = "System",
            title = "Pixel Buds Pro", text = "Earbuds • Connected",
            kind = ca.saboor.larpdot.notification.NotificationActivityKind.BLUETOOTH,
            bluetoothBatteryPercent = 80, isPinnedShortTerm = true, postedAtMillis = 2L,
        )

        val stack = builtInIslandSlots(
            music = false,
            flashlight = false,
            activity = nav,
            shortTerms = listOf(pinnedBt),
        )
        assertEquals(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "system_bluetooth_buds"), stack.primary?.content)
        assertEquals(listOf(IslandSlot(IslandType.NOTIFICATION_ACTIVITY, "maps_nav")), stack.secondary.map { it.content })
        assertEquals(pinnedBt, resolveIslandSlotActivity(stack.primary?.content, nav, listOf(pinnedBt)))
        assertEquals(nav, resolveIslandSlotActivity(stack.secondary.first().content, nav, listOf(pinnedBt)))
    }

    @Test fun secondaryDotsBalanceEvenlyWhenMainIslandHasBothWings() {
        assertEquals(SecondarySideSplit(emptyList<String>(), emptyList()), splitSecondarySlots(emptyList<String>()))
        assertEquals(SecondarySideSplit(emptyList(), listOf("1")), splitSecondarySlots(listOf("1")))
        assertEquals(SecondarySideSplit(listOf("2"), listOf("1")), splitSecondarySlots(listOf("1", "2")))
        assertEquals(SecondarySideSplit(listOf("2"), listOf("1", "3")), splitSecondarySlots(listOf("1", "2", "3")))
        assertEquals(SecondarySideSplit(listOf("4", "2"), listOf("1", "3")), splitSecondarySlots(listOf("1", "2", "3", "4")))
        assertEquals(
            SecondarySideSplit(listOf("4", "2"), listOf("1", "3", "5")),
            splitSecondarySlots(listOf("1", "2", "3", "4", "5")),
        )
    }

    @Test fun collapsedMainRightWingWithMiniPillBalancesTwoLeftAndTwoRight() {
        data class Bubble(val id: String, val weight: Int)

        val dot = Bubble("dot", 1)
        val miniPill = Bubble("mini", 2)

        // Main island shows only left wing (1) and collapses right wing (0 when a right bubble exists).
        // Old R/L alternation placed dot on right and mini-pill on left -> 3 left vs 1 right.
        // Content-balanced sorting puts dot on left (1 + 1 = 2) and mini-pill on right (0 + 2 = 2).
        val dotFirst = splitSecondarySlots(
            secondary = listOf(dot, miniPill),
            primaryLeftContent = 1,
            primaryRightContentWithRightBubble = 0,
            primaryRightContentWithoutRightBubble = 1,
            contentCount = { it.weight },
        )
        assertEquals(SecondarySideSplit(left = listOf(dot), right = listOf(miniPill)), dotFirst)

        // Regardless of priority order between the dot and mini-pill, total is still 2 left vs 2 right.
        val miniFirst = splitSecondarySlots(
            secondary = listOf(miniPill, dot),
            primaryLeftContent = 1,
            primaryRightContentWithRightBubble = 0,
            primaryRightContentWithoutRightBubble = 1,
            contentCount = { it.weight },
        )
        assertEquals(SecondarySideSplit(left = listOf(dot), right = listOf(miniPill)), miniFirst)
    }

    @Test fun oddOrIndivisibleContentPlacesMoreOnTheRightThanTheLeft() {
        data class Bubble(val id: String, val weight: Int)

        val d1 = Bubble("d1", 1)
        val d2 = Bubble("d2", 1)
        val d3 = Bubble("d3", 1)
        val m1 = Bubble("m1", 2)
        val m2 = Bubble("m2", 2)
        val m3 = Bubble("m3", 2)

        // Main (1 left, 0 collapsed right) + 2 dots = 3 (odd) -> 1 left, 2 right (both dots on right).
        assertEquals(
            SecondarySideSplit(left = emptyList(), right = listOf(d1, d2)),
            splitSecondarySlots(
                secondary = listOf(d1, d2),
                primaryLeftContent = 1,
                primaryRightContentWithRightBubble = 0,
                primaryRightContentWithoutRightBubble = 1,
                contentCount = { it.weight },
            ),
        )

        // Adding a 3rd dot keeps d1 and d2 on the right and places d3 on the left (2 left, 2 right).
        assertEquals(
            SecondarySideSplit(left = listOf(d3), right = listOf(d1, d2)),
            splitSecondarySlots(
                secondary = listOf(d1, d2, d3),
                primaryLeftContent = 1,
                primaryRightContentWithRightBubble = 0,
                primaryRightContentWithoutRightBubble = 1,
                contentCount = { it.weight },
            ),
        )

        // Main (1 left, 1 right) + 1 dot + 1 mini-pill = 5 (odd) -> 2 left (main + dot), 3 right (main + mini).
        assertEquals(
            SecondarySideSplit(left = listOf(d1), right = listOf(m1)),
            splitSecondarySlots(
                secondary = listOf(d1, m1),
                primaryLeftContent = 1,
                primaryRightContentWithRightBubble = 1,
                contentCount = { it.weight },
            ),
        )

        // Main (1 left, 1 right) + 1 mini-pill = 4 (even, but indivisible) -> 1 left, 3 right.
        assertEquals(
            SecondarySideSplit(left = emptyList(), right = listOf(m1)),
            splitSecondarySlots(
                secondary = listOf(m1),
                primaryLeftContent = 1,
                primaryRightContentWithRightBubble = 1,
                contentCount = { it.weight },
            ),
        )

        // Main (1 left, 1 right) + 3 mini-pills = 8 (even, but indivisible) -> 3 left, 5 right.
        assertEquals(
            SecondarySideSplit(left = listOf(m2), right = listOf(m1, m3)),
            splitSecondarySlots(
                secondary = listOf(m1, m2, m3),
                primaryLeftContent = 1,
                primaryRightContentWithRightBubble = 1,
                contentCount = { it.weight },
            ),
        )
    }

    @Test fun rightOnlyMainIslandPlacesFirstBubbleOnTheLeftToBalance() {
        assertEquals(
            SecondarySideSplit(left = listOf("1"), right = emptyList()),
            splitSecondarySlots(
                secondary = listOf("1"),
                primaryLeftContent = 0,
                primaryRightContentWithRightBubble = 1,
                primaryRightContentWithoutRightBubble = 1,
            ),
        )
        // With 2 dots: 0+1=1 left vs 1+1=2 right (odd total 3, more on right, keeps "1" on left).
        assertEquals(
            SecondarySideSplit(left = listOf("1"), right = listOf("2")),
            splitSecondarySlots(
                secondary = listOf("1", "2"),
                primaryLeftContent = 0,
                primaryRightContentWithRightBubble = 1,
                primaryRightContentWithoutRightBubble = 1,
            ),
        )
    }

    @Test fun balancedSplitHandlesManySecondarySlotsEfficiently() {
        val items = (1..24).map { idx -> idx to if (idx % 3 == 0) 2 else 1 }
        val split = splitSecondarySlots(
            secondary = items,
            primaryLeftContent = 1,
            primaryRightContentWithRightBubble = 0,
            primaryRightContentWithoutRightBubble = 1,
            contentCount = { it.second },
        )
        assertEquals(items.size, split.left.size + split.right.size)
        val leftTotal = 1 + split.left.sumOf { it.second }
        val rightTotal = split.right.sumOf { it.second }
        assertTrue("Expected right >= left on odd/even tie, got L=$leftTotal R=$rightTotal", rightTotal >= leftTotal)
        assertTrue("Expected minimal imbalance <= 1, got L=$leftTotal R=$rightTotal", rightTotal - leftTotal <= 1)
    }

    @Test fun swipeDownCustomIslandNeverCreatesAMinimizedSlotAndIsActiveIndependently() {
        val swipeDownNoWidget = customIsland.copy(
            id = "swipe",
            visibility = CustomIslandVisibility.SWIPE_DOWN,
            left = customIsland.left.copy(icon = CustomIslandIcon.STAR),
        )
        assertFalse(swipeDownNoWidget.hasContent)

        val swipeDownWithWidget = swipeDownNoWidget.copy(
            components = listOf(
                ca.saboor.larpdot.service.CustomIslandComponent(
                    id = "w42",
                    kind = ca.saboor.larpdot.service.CustomComponentKind.WIDGET,
                    widgetId = 42,
                ),
            ),
        )
        assertTrue(swipeDownWithWidget.hasContent)

        // Never appears in compact stack, even when idle or busy
        val idle = builtInIslandSlots(false, false, null, emptyList(), custom = swipeDownWithWidget)
        assertTrue(idle.ordered.isEmpty())
        val busy = builtInIslandSlots(true, false, null, emptyList(), custom = swipeDownWithWidget)
        assertEquals(listOf(IslandSlot(IslandType.MEDIA)), busy.ordered.map { it.content })

        // Excluded from compact island priority ordering
        val priority = islandPriorityOrderWithCustom(emptyList(), listOf(customIsland, swipeDownWithWidget))
        assertTrue(priority.contains(IslandPriorityItem.Custom(customIsland.id)))
        assertFalse(priority.contains(IslandPriorityItem.Custom(swipeDownWithWidget.id)))

        // Can stay active alongside multiple regular custom islands
        val regular = customIsland.copy(left = customIsland.left.copy(icon = CustomIslandIcon.HOME))
        val second = customIsland.copy(
            id = "transit",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            left = customIsland.left.copy(icon = CustomIslandIcon.NAVIGATION),
        )
        val settings = CustomIslandSettings(
            islands = listOf(regular, second, swipeDownWithWidget),
            activeIds = setOf(regular.id, second.id),
            swipeDownId = swipeDownWithWidget.id,
        )
        assertEquals(listOf(regular, second), settings.activeIslands)
        assertTrue(settings.isActive(regular.id))
        assertTrue(settings.isActive(second.id))
        assertEquals(regular, settings.activeIsland)
        assertEquals(swipeDownWithWidget, settings.swipeDownIsland)
        assertTrue(settings.canUseSwipeDownVisibility(swipeDownWithWidget.id))
        assertFalse(settings.canUseSwipeDownVisibility(regular.id))

        // Multiple active custom islands stack by priority with distinct IslandSlot IDs
        val alwaysOne = regular.copy(visibility = CustomIslandVisibility.ALWAYS)
        val multiStack = builtInIslandSlots(
            music = true,
            flashlight = false,
            activity = null,
            shortTerms = emptyList(),
            priorityOrder = listOf(
                IslandPriorityItem.Custom(second.id),
                IslandPriorityItem.MEDIA,
                IslandPriorityItem.Custom(alwaysOne.id),
            ),
            customIslands = listOf(alwaysOne, second),
            matchingNotificationIds = setOf(second.id),
        )
        assertEquals(
            listOf(
                IslandSlot(IslandType.CUSTOM, customIslandId = second.id),
                IslandSlot(IslandType.MEDIA),
                IslandSlot(IslandType.CUSTOM, customIslandId = alwaysOne.id),
            ),
            multiStack.ordered.map { it.content },
        )

        val duplicateSwipeDown = customIsland.copy(id = "swipe2", visibility = CustomIslandVisibility.SWIPE_DOWN)
        val normalized = enforceSingleSwipeDownIsland(
            listOf(swipeDownWithWidget, duplicateSwipeDown),
            preferredId = duplicateSwipeDown.id,
        )
        assertEquals(CustomIslandVisibility.IDLE, normalized[0].visibility)
        assertEquals(CustomIslandVisibility.SWIPE_DOWN, normalized[1].visibility)
    }
}
