package ca.saboor.larpdot.service

import ca.saboor.larpdot.ui.overlay.CompactWingPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RightStatusBarIconPlannerTest {
    @Test fun defaultsKeepEssentialIconsProtectedAndPrioritizeClutterFirst() {
        assertEquals(StatusBarHideableIcon.VOLUME, DEFAULT_STATUS_BAR_ICON_ORDER.first())
        assertTrue(StatusBarHideableIcon.VOLUME.id in DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
        assertTrue(StatusBarHideableIcon.BLUETOOTH.id in DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
        assertFalse(StatusBarHideableIcon.WIFI.id in DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
        assertFalse(StatusBarHideableIcon.MOBILE_DATA.id in DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
        assertFalse(StatusBarHideableIcon.BATTERY.id in DEFAULT_STATUS_BAR_ICON_ENABLED_IDS)
    }

    @Test fun normalizationDeduplicatesAndAppendsMissingIcons() {
        val custom = normalizeStatusBarIconOrder(
            listOf(StatusBarHideableIcon.BLUETOOTH, StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH),
        )
        assertEquals(StatusBarHideableIcon.entries.size, custom.size)
        assertEquals(StatusBarHideableIcon.BLUETOOTH, custom[0])
        assertEquals(StatusBarHideableIcon.VOLUME, custom[1])

        val filtered = normalizeStatusBarIconEnabledIds(setOf("volume", "bluetooth", "unknown_slot"))
        assertEquals(setOf("volume", "bluetooth"), filtered)
    }

    @Test fun mergeIconBlacklistPreservesPreExistingUserSlotsAndRestoresCleanly() {
        // User already hid nfc and rotate manually outside LarpDot.
        val first = mergeIconBlacklist(
            currentRaw = "nfc,rotate",
            previousOwned = emptySet(),
            requestedOwned = setOf("volume", "mute", "nfc", "nfc_on"),
        )
        assertEquals("nfc,rotate,volume,mute,nfc_on", first.mergedCsv)
        // "nfc" stays user-owned; LarpDot only owns the slots it added.
        assertEquals(setOf("volume", "mute", "nfc_on"), first.ownedSlots)

        // When LarpDot releases all its hidden icons, user's "nfc,rotate" remain intact.
        val restored = mergeIconBlacklist(
            currentRaw = first.mergedCsv,
            previousOwned = first.ownedSlots,
            requestedOwned = emptySet(),
        )
        assertEquals("nfc,rotate", restored.mergedCsv)
        assertTrue(restored.ownedSlots.isEmpty())

        // With no user slots, restoring returns null so the secure setting can be deleted.
        val cleared = mergeIconBlacklist(
            currentRaw = "volume,mute",
            previousOwned = setOf("volume", "mute"),
            requestedOwned = emptySet(),
        )
        assertNull(cleared.mergedCsv)
        assertTrue(cleared.ownedSlots.isEmpty())
    }

    @Test fun plannerHidesInUserPriorityOrderAndRestoresInReverseOrderWithHysteresis() {
        val planner = RightStatusBarIconPlanner()
        val order = listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.ALARM, StatusBarHideableIcon.BLUETOOTH)
        val allowed = setOf("volume", "alarm", "bluetooth")
        // Alarm is not active, so planner skips it and only considers volume + bluetooth.
        val visible = setOf("volume", "bluetooth")

        // Crowded: want 75dp, only 40dp free -> probes VOLUME first.
        val step1 = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 75f, availableRightDp = 40f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
        )
        assertTrue(step1.changed)
        assertTrue(step1.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), step1.desiredHiddenIcons)

        // Hiding VOLUME freed 20dp (40 -> 60dp). Still need 75dp -> probes BLUETOOTH next.
        val step2 = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 75f, availableRightDp = 60f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
            probeResultReady = true,
        )
        assertTrue(step2.changed)
        assertTrue(step2.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH), step2.desiredHiddenIcons)

        // Hiding BLUETOOTH freed 20dp (60 -> 80dp). Now 80 >= 75 -> stops hiding!
        val step3 = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 75f, availableRightDp = 80f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
            probeResultReady = true,
        )
        assertFalse(step3.changed)
        assertFalse(step3.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH), planner.hiddenIcons)

        // Demand drops slightly to 59dp (spare = 21dp < 20 + 4 hysteresis) -> no oscillation.
        val hold = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 59f, availableRightDp = 80f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
        )
        assertFalse(hold.changed)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH), hold.desiredHiddenIcons)

        // Demand drops to 50dp (spare = 30dp >= 20 + 4) -> restores BLUETOOTH first (keeps VOLUME hidden).
        val restoreBluetooth = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 50f, availableRightDp = 80f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
        )
        assertTrue(restoreBluetooth.changed)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), restoreBluetooth.desiredHiddenIcons)

        // Idle (desiredRightDp = 0) -> restores everything.
        val restoreAll = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 0f, availableRightDp = 60f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
        )
        assertTrue(restoreAll.changed)
        assertTrue(restoreAll.desiredHiddenIcons.isEmpty())
    }

    @Test fun plannerRevertsIneffectiveSlotAndAdvancesToNextPriorityIcon() {
        val planner = RightStatusBarIconPlanner()
        val order = listOf(StatusBarHideableIcon.BLUETOOTH, StatusBarHideableIcon.VOLUME)
        val allowed = setOf("bluetooth", "volume")
        val visible = setOf("bluetooth", "volume")

        // User put Bluetooth first -> probes BLUETOOTH.
        val probeBt = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 65f, availableRightDp = 40f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
        )
        assertEquals(listOf(StatusBarHideableIcon.BLUETOOTH), probeBt.desiredHiddenIcons)

        // ROM ignored bluetooth slot (room stayed 40dp) -> immediately drops BLUETOOTH and tries VOLUME.
        val fallbackVol = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 65f, availableRightDp = 40f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
            probeResultReady = true,
        )
        assertTrue(fallbackVol.changed)
        assertTrue(fallbackVol.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), fallbackVol.desiredHiddenIcons)

        // VOLUME freed 28dp (40 -> 68dp) -> confirmed and satisfied!
        val confirmed = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 65f, availableRightDp = 68f,
            priorityOrder = order, allowedIds = allowed, potentiallyVisibleIds = visible,
            probeResultReady = true,
        )
        assertFalse(confirmed.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), planner.hiddenIcons)
    }

    @Test fun constantRoomExhaustsEveryCandidateOnceAndReleasesTheLastProbe() {
        val planner = RightStatusBarIconPlanner()
        val order = DEFAULT_STATUS_BAR_ICON_ORDER
        val all = order.mapTo(mutableSetOf()) { it.id }
        fun step(ready: Boolean) = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 80f, availableRightDp = 40f,
            priorityOrder = order, allowedIds = all, potentiallyVisibleIds = all,
            probeResultReady = ready,
        )

        var result = step(ready = false)
        for (icon in order) {
            assertTrue(result.awaitingProbeVerification)
            assertEquals(listOf(icon), result.desiredHiddenIcons)
            result = step(ready = true)
        }
        assertFalse(result.awaitingProbeVerification)
        assertTrue(result.changed)
        assertTrue(result.desiredHiddenIcons.isEmpty())
        assertFalse(step(ready = false).changed)
    }

    @Test fun plannerRestoresIconWhenUserDisablesOrReprioritizesIt() {
        val planner = RightStatusBarIconPlanner()
        val orderBtFirst = listOf(StatusBarHideableIcon.BLUETOOTH, StatusBarHideableIcon.VOLUME)
        val allowed = setOf("bluetooth", "volume")
        val visible = setOf("bluetooth", "volume")

        planner.step(true, true, 60f, 40f, orderBtFirst, allowed, visible)
        planner.step(true, true, 60f, 65f, orderBtFirst, allowed, visible, probeResultReady = true)
        assertEquals(listOf(StatusBarHideableIcon.BLUETOOTH), planner.hiddenIcons)

        // User now prefers to keep Bluetooth visible -> unchecks it -> immediately restored.
        val unprotected = planner.step(
            enabled = true, canControl = true,
            desiredRightDp = 60f, availableRightDp = 65f,
            priorityOrder = orderBtFirst,
            allowedIds = setOf("volume"),
            potentiallyVisibleIds = visible,
        )
        assertTrue(unprotected.changed)
        assertTrue(unprotected.desiredHiddenIcons.isEmpty())
        assertTrue(unprotected.awaitingProbeVerification)
    }

    @Test fun priorityChangeDuringAProbeUsesFreshRoomBeforeHidingTheNewFirstIcon() {
        val planner = RightStatusBarIconPlanner()
        val initial = listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH)
        val ids = setOf("volume", "bluetooth")
        val first = planner.step(true, true, 85f, 60f, initial, ids, ids)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), first.desiredHiddenIcons)

        val updated = initial.reversed()
        val restore = planner.step(true, true, 85f, 86f, updated, ids, ids, probeResultReady = true)
        assertTrue(restore.desiredHiddenIcons.isEmpty())
        assertTrue(restore.awaitingProbeVerification)

        val retry = planner.step(true, true, 85f, 60f, updated, ids, ids, probeResultReady = true)
        assertEquals(listOf(StatusBarHideableIcon.BLUETOOTH), retry.desiredHiddenIcons)
        val result = planner.step(true, true, 85f, 86f, updated, ids, ids, probeResultReady = true)
        assertFalse(result.awaitingProbeVerification)
        assertEquals(listOf(StatusBarHideableIcon.BLUETOOTH), planner.hiddenIcons)
    }

    @Test fun enablingAnEarlierIconReplacesAnAlreadyHiddenLowerPriorityIcon() {
        val planner = RightStatusBarIconPlanner()
        val order = listOf(StatusBarHideableIcon.VOLUME, StatusBarHideableIcon.BLUETOOTH)
        val ids = setOf("volume", "bluetooth")
        val allowed = setOf("bluetooth")
        planner.step(true, true, 60f, 40f, order, allowed, ids)
        planner.step(true, true, 60f, 65f, order, allowed, ids, probeResultReady = true)
        assertEquals(listOf(StatusBarHideableIcon.BLUETOOTH), planner.hiddenIcons)

        val restore = planner.step(true, true, 60f, 65f, order, ids, ids)
        assertTrue(restore.desiredHiddenIcons.isEmpty())
        assertTrue(restore.awaitingProbeVerification)
        val retry = planner.step(true, true, 60f, 40f, order, ids, ids, probeResultReady = true)
        assertEquals(listOf(StatusBarHideableIcon.VOLUME), retry.desiredHiddenIcons)
    }

    @Test fun desiredRightExtentTracksUnshrunkDemandByPlacement() {
        assertEquals(
            70f,
            desiredRightStatusBarExtentDp(
                configuredPlacement = CompactWingPlacement.SPLIT,
                hasPrimarySlot = true,
                unshrunkRightWingDp = 32f,
                unshrunkOneSidedPrimaryDp = 0f,
                rightBubbleReserveDp = 38f,
                allBubbleReserveDp = 76f,
                physicalTrailingDp = 160f,
            ),
            0.01f,
        )
        assertEquals(
            0f,
            desiredRightStatusBarExtentDp(
                configuredPlacement = CompactWingPlacement.LEADING,
                hasPrimarySlot = true,
                unshrunkRightWingDp = 32f,
                unshrunkOneSidedPrimaryDp = 80f,
                rightBubbleReserveDp = 0f,
                allBubbleReserveDp = 38f,
                physicalTrailingDp = 160f,
            ),
            0.01f,
        )
        assertEquals(
            120f,
            desiredRightStatusBarExtentDp(
                configuredPlacement = CompactWingPlacement.TRAILING,
                hasPrimarySlot = true,
                unshrunkRightWingDp = 0f,
                unshrunkOneSidedPrimaryDp = 82f,
                rightBubbleReserveDp = 38f,
                allBubbleReserveDp = 38f,
                physicalTrailingDp = 160f,
            ),
            0.01f,
        )
        assertEquals(
            0f,
            desiredRightStatusBarExtentDp(
                configuredPlacement = CompactWingPlacement.SPLIT,
                hasPrimarySlot = false,
                unshrunkRightWingDp = 32f,
                unshrunkOneSidedPrimaryDp = 0f,
                rightBubbleReserveDp = 0f,
                allBubbleReserveDp = 0f,
                physicalTrailingDp = 160f,
            ),
            0.01f,
        )
    }

    @Test fun backupRoundTripsRightStatusBarIconSettings() {
        val customOrder = normalizeStatusBarIconOrder(
            listOf(StatusBarHideableIcon.BLUETOOTH, StatusBarHideableIcon.ALARM, StatusBarHideableIcon.VOLUME),
        )
        val customEnabled = setOf(StatusBarHideableIcon.BLUETOOTH.id, StatusBarHideableIcon.VOLUME.id)
        val original = IslandBackupConfig(
            hideRightStatusBarIcons = true,
            hideRightStatusBarIconOrder = customOrder,
            hideRightStatusBarIconEnabledIds = customEnabled,
        )
        val decoded = checkNotNull(IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(original)))
        assertTrue(decoded.hideRightStatusBarIcons)
        assertEquals(customOrder, decoded.hideRightStatusBarIconOrder)
        assertEquals(customEnabled, decoded.hideRightStatusBarIconEnabledIds)
    }
}
