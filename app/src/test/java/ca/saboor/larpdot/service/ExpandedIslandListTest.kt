package ca.saboor.larpdot.service

import android.app.Notification
import android.view.Display
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import android.view.accessibility.AccessibilityEvent
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.builtInIslandSlots
import org.junit.Assert.*
import org.junit.Test

class ExpandedIslandListTest {
    @Test fun volumeDialogsAreDistinctFromOtherSystemWindowsAndTheUnlockedShade() {
        for (title in listOf("Media volume controls", "Ring volume controls", "VolumeDialog", "Volume panel")) {
            assertTrue(DotAccessibilityService.isVolumeTitle(title))
            assertFalse(DotAccessibilityService.isNotificationShadeWindow(
                android.view.accessibility.AccessibilityWindowInfo.TYPE_SYSTEM, "com.android.systemui",
                title, 0, 0, 1440, 1500, 1440, 2070,
            ))
        }
        for (title in listOf(null, "Notification shade", "Quick settings", "Heads up", "Volume low")) {
            assertFalse(DotAccessibilityService.isVolumeTitle(title))
        }
    }

    @Test fun onlyVisibleTrustedVolumeWindowsOnTheDefaultDisplayCount() {
        fun matches(name: String, display: Int = 0, trusted: Boolean = true, visible: Boolean = true) =
            isSystemVolumeWindow(name, display, trusted, visible)
        assertTrue(matches("a120ef VolumeDialog"))
        assertTrue(matches("VolumePanelDialog"))
        assertFalse(matches("a120ef VolumeDialog", visible = false))
        assertFalse(matches("a120ef VolumeDialog", trusted = false))
        assertFalse(matches("a120ef VolumeDialog", display = 1))
        assertFalse(matches("UdfpsControllerOverlay"))
        assertFalse(matches("NotificationShade"))
        assertFalse(matches("com.example.VolumeDialog"))
    }

    @Test fun volumeWindowFollowsEachOpenAndCloseWithoutOverridingSystemUi() {
        val allowed = SystemUiVisibility.ALLOWED
        val volume = SystemUiVisibility.VOLUME
        assertEquals(listOf(allowed, volume, volume, allowed, volume, allowed),
            listOf(false, true, true, false, true, false).map { allowed.withVolumeWindow(it) })
        for (state in listOf(SystemUiVisibility.SHADE, SystemUiVisibility.BLOCKED, volume)) {
            assertEquals(state, state.withVolumeWindow(true))
            assertEquals(state, state.withVolumeWindow(false))
        }
    }

    @Test fun unlockPanelCanChangeInsideTheSameSystemUiWindow() {
        val systemUi = "com.android.systemui"
        val content = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        val subtree = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(content, systemUi, subtree))
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(content, systemUi, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED))
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(content, systemUi, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED))
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(content, systemUi, 0))
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(AccessibilityEvent.TYPE_WINDOWS_CHANGED, null, 0))
        assertTrue(DotAccessibilityService.isSystemUiLayoutChange(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, systemUi, 0))
        assertFalse(DotAccessibilityService.isSystemUiLayoutChange(content, "ca.saboor.larpdot", subtree))
        assertFalse(DotAccessibilityService.isSystemUiLayoutChange(content, systemUi, AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT))
        assertFalse(DotAccessibilityService.isSystemUiLayoutChange(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, systemUi, 0))
    }

    @Test fun privateUnlockSceneLeavesTheUnderlyingLockScreenMounted() {
        val root = "com.android.systemui:id/scene_window_root"
        val background = setOf("element:lockscreen", "keyguard_indication_area", "device_entry_icon_view")
        val lock = background + setOf("keyguard_header", "notification_stack_scroller")
        assertEquals(SystemUiVisibility.ALLOWED, KeyguardLayout.visibility(root, visible = lock::contains))
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = background::contains))
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = (background + "notification_stack_scroller")::contains))
    }

    @Test fun credentialPanelsBlockLegacyLockScreenEvenDuringTransitions() {
        val root = "com.android.systemui:id/legacy_window_root"
        val lock = setOf("keyguard_header", "notification_stack_scroller")
        assertEquals(SystemUiVisibility.ALLOWED, KeyguardLayout.visibility(root, visible = lock::contains))
        for (panel in listOf("keyguard_pin_view", "pin_container", "keyguard_pattern_view", "keyguard_password_view")) {
            assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = (lock + panel)::contains))
        }
        val duringUnlock = lock + setOf("quick_settings_panel", "keyguard_pin_view")
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = duringUnlock::contains))
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(null) { false })
    }

    @Test fun notificationShadeAndQuickSettingsHideTheListUntilTheLockScreenReturns() {
        for (root in listOf("com.android.systemui:id/scene_window_root", "com.android.systemui:id/legacy_window_root")) {
            val stack = setOf("notification_stack_scroller")
            val lock = stack + "keyguard_header"
            assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = stack::contains))
            for (panel in listOf("quick_qs_panel", "quick_settings_panel")) {
                assertEquals(SystemUiVisibility.SHADE, KeyguardLayout.visibility(root, visible = (stack + panel)::contains))
                assertEquals(SystemUiVisibility.SHADE, KeyguardLayout.visibility(root, visible = (lock + panel)::contains))
                assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = (lock + panel + "keyguard_pin_view")::contains))
                assertEquals(SystemUiVisibility.ALLOWED, KeyguardLayout.visibility(root, visible = lock::contains))
            }
        }
    }

    @Test fun composedQuickSettingsCanOpenBeforeTheKeyguardHeaderLeaves() {
        val root = "com.android.systemui:id/legacy_window_root"
        val background = setOf("quick_settings_container", "notification_stack_scroller")
        val lock = background + "keyguard_header"
        assertEquals(SystemUiVisibility.ALLOWED, KeyguardLayout.visibility(root, visible = lock::contains))
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, visible = background::contains))
        assertEquals(SystemUiVisibility.SHADE, KeyguardLayout.visibility(root, composedPanel = true, visible = lock::contains))
        val pin = lock + "keyguard_security_container"
        assertEquals(SystemUiVisibility.BLOCKED, KeyguardLayout.visibility(root, composedPanel = true, visible = pin::contains))
    }

    @Test fun enteringSecureKeyguardStartsMonitoringForCompactAndListModes() {
        for (mode in ExpandedIslandListMode.entries) {
            fun request(on: Boolean = true, locked: Boolean = true, dozing: Boolean = false, secure: Boolean = true) =
                OverlayVisibilityPolicy.request(
                    true, on, locked, if (dozing) Display.STATE_DOZE else Display.STATE_ON, mode, secure,
                )
            assertTrue(request().checkKeyguard)
            assertTrue(request(secure = false).onLockScreen)
            assertFalse(request(locked = false).onLockScreen)
            assertFalse(request(dozing = true).onLockScreen)
            assertNotEquals(request(locked = false), request())
            assertFalse(request(locked = false).checkKeyguard)
            assertFalse(request(secure = false).checkKeyguard)
            assertFalse(request(on = false).checkKeyguard)
            assertFalse(request(dozing = true).checkKeyguard)
        }
    }

    @Test fun displaysAreIndependentAndOnlyDozingDisplaysGetAmbientCards() {
        for (mode in ExpandedIslandListMode.entries) {
            fun display(on: Boolean, locked: Boolean, dozing: Boolean) = OverlayVisibilityPolicy.request(
                isEnabled = true, isScreenOn = on, isLocked = locked,
                displayState = if (dozing) Display.STATE_DOZE else if (on) Display.STATE_ON else Display.STATE_OFF,
                mode = mode, secure = true, hideOnLockScreen = true,
            ).presentation
            assertEquals(OverlayPresentation.NORMAL, display(true, false, false))
            assertEquals(if (mode.lockScreen) OverlayPresentation.LOCK_LIST else OverlayPresentation.HIDDEN,
                display(true, true, false))
            assertEquals(if (mode.alwaysOn) OverlayPresentation.AMBIENT_LIST else OverlayPresentation.HIDDEN,
                display(false, true, true))
            if (mode.alwaysOn) {
                assertEquals(OverlayPresentation.AMBIENT_LIST, display(true, false, true))
                assertEquals(OverlayPresentation.AMBIENT_LIST, display(true, true, true))
            }
            assertEquals(OverlayPresentation.HIDDEN, display(false, true, false))
        }
    }

    @Test fun powerBroadcastsAndDisplayChangesCanArriveInEitherOrder() {
        fun request(on: Boolean, state: Int) = OverlayVisibilityPolicy.request(
            true, on, true, state, ExpandedIslandListMode.BOTH, secure = true,
        )
        val lock = request(true, Display.STATE_ON)
        val transition = request(false, Display.STATE_ON)
        val blank = request(false, Display.STATE_OFF)
        val aod = request(false, Display.STATE_DOZE)
        assertEquals(OverlayPresentation.LOCK_LIST, lock.presentation)
        assertTrue(lock.checkKeyguard)
        assertEquals(OverlayPresentation.HIDDEN, transition.presentation)
        assertEquals(Display.STATE_ON, transition.pendingDisplayState)
        assertEquals(Display.STATE_OFF, blank.pendingDisplayState)
        assertNull(lock.pendingDisplayState)
        assertNull(aod.pendingDisplayState)
        assertEquals(OverlayPresentation.AMBIENT_LIST, aod.presentation)
        assertEquals(aod, request(true, Display.STATE_DOZE))
        assertEquals(aod, request(false, Display.STATE_DOZE_SUSPEND))
    }

    @Test fun onlyBothModeCanRetainAnExistingListAcrossScreenOff() {
        fun pending(mode: ExpandedIslandListMode = ExpandedIslandListMode.BOTH, enabled: Boolean = true,
                    locked: Boolean = true, dnd: Boolean = false) = OverlayVisibilityPolicy.request(
            enabled, false, locked, Display.STATE_ON, mode, secure = true, isDndActive = dnd, hideInDnd = true,
        ).pendingDisplayState
        assertNull(pending(ExpandedIslandListMode.LOCK_SCREEN))
        assertNull(pending(ExpandedIslandListMode.ALWAYS_ON))
        assertNull(pending(ExpandedIslandListMode.OFF))
        assertNull(pending(enabled = false))
        assertNull(pending(locked = false))
        assertNull(pending(dnd = true))
    }

    @Test fun compactVisibilityRulesKeepAnOpenCardUntilItsClosingAnimationFinishes() {
        fun request(expanded: Boolean, fullscreen: Boolean = false, landscape: Boolean = false,
                    dnd: Boolean = false, enabled: Boolean = true, on: Boolean = true, locked: Boolean = false) =
            OverlayVisibilityPolicy.request(
                enabled, on, locked, if (on) Display.STATE_ON else Display.STATE_OFF,
                ExpandedIslandListMode.BOTH, secure = true,
                isFullscreen = fullscreen, hideInFullscreen = true, isLandscape = landscape, hideInLandscape = true,
                isDndActive = dnd, hideInDnd = true, expandedOrMorphing = expanded,
            )
        assertFalse(request(true).hideCompact)
        for (open in listOf(request(true, fullscreen = true), request(true, landscape = true), request(true, dnd = true))) {
            assertEquals(OverlayPresentation.NORMAL, open.presentation)
            assertTrue(open.hideCompact)
        }
        assertEquals(OverlayPresentation.HIDDEN, request(false, fullscreen = true).presentation)
        assertEquals(OverlayPresentation.HIDDEN, request(true, fullscreen = true, enabled = false).presentation)
        assertEquals(OverlayPresentation.HIDDEN, request(true, fullscreen = true, on = false).presentation)
        assertEquals(OverlayPresentation.HIDDEN, request(true, fullscreen = true, locked = true).presentation)
        assertEquals(OverlayPresentation.LOCK_LIST, request(true, locked = true).presentation)
    }

    @Test fun respectsMasterSwitchAndVisibilityRules() {
        fun display(enabled: Boolean = true, dnd: Boolean = false, landscape: Boolean = false) =
            OverlayVisibilityPolicy.request(
                enabled, true, true, Display.STATE_ON, ExpandedIslandListMode.BOTH, secure = true,
                isDndActive = dnd, hideInDnd = true, isLandscape = landscape, hideInLandscape = true,
            ).presentation
        assertEquals(OverlayPresentation.HIDDEN, display(enabled = false))
        assertEquals(OverlayPresentation.HIDDEN, display(dnd = true))
        assertEquals(OverlayPresentation.HIDDEN, display(landscape = true))
        assertEquals(OverlayPresentation.NORMAL, OverlayVisibilityPolicy.request(
            true, true, true, Display.STATE_ON, ExpandedIslandListMode.OFF, secure = true,
        ).presentation)
        assertEquals(OverlayPresentation.HIDDEN, OverlayVisibilityPolicy.request(
            true, false, true, Display.STATE_OFF, ExpandedIslandListMode.ALWAYS_ON, secure = true, hideWhenScreenOff = false,
        ).presentation)
    }

    @Test fun backupRoundTripAndOldBackupOptOut() {
        for (mode in ExpandedIslandListMode.entries) {
            val lock = ExpandedListLayout(maxCards = 3, topPercent = 43, horizontalPercent = 90, widthPercent = 89)
            val ambient = ExpandedListLayout(maxCards = 1, topPercent = 62, heightPercent = 22,
                anchorBottom = true, bottomPercent = 18, blackWithOutline = true)
            val json = IslandConfigurationBackup.toJson(IslandBackupConfig(
                expandedIslandList = mode, lockListLayout = lock, ambientListLayout = ambient,
            ))
            val restored = IslandConfigurationBackup.fromJson(json)!!
            assertEquals(mode, restored.expandedIslandList)
            assertEquals(lock, restored.lockListLayout)
            assertEquals(ambient, restored.ambientListLayout)
        }
        assertEquals(ExpandedIslandListMode.OFF,
            IslandConfigurationBackup.fromJson("""{"hideOnLockScreen":true}""")?.expandedIslandList)
    }

    @Test fun bottomAnchorPreservesItsEdgeWhenHeightChangesAndRestoresTopPosition() {
        val legacy = IslandConfigurationBackup.fromJson("""{"expandedIslandList":"BOTH","lockListTopPercent":37}""")!!
        assertFalse(legacy.ambientListLayout.blackWithOutline)
        val top = legacy.lockListLayout
        assertFalse(top.anchorBottom)
        assertEquals(370, top.bounds(480, 1000, 1f).edgeOffset)
        val bottom = top.copy(anchorBottom = true).withDistancePercent(16)
        for (height in listOf(15, 49, 80)) {
            val bounds = bottom.copy(heightPercent = height).bounds(480, 1000, 1f)
            assertEquals(160, bounds.edgeOffset)
            assertEquals(840, bounds.top + bounds.height)
        }
        assertEquals(37, bottom.copy(anchorBottom = false).distancePercent)
        val landscape = bottom.withDistancePercent(7).bounds(640, 320, 1f)
        assertEquals(22, landscape.edgeOffset)
        val raised = bottom.withDistancePercent(80).bounds(640, 320, 1f)
        assertTrue(raised.top >= 12)
        assertEquals(84, raised.height)
    }

    @Test fun bottomAnchorsReachTheEdgeAndBackupsKeepTheSensorPosition() {
        val layout = ExpandedListLayout(anchorBottom = true, bottomPercent = 0).normalized()
        val config = IslandBackupConfig(lockListLayout = layout, ambientListLayout = layout.copy(bottomPercent = 3),
            fingerprintOpening = FingerprintOpening(true, 19.5f))
        val restored = IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(config))!!
        assertEquals(0, restored.lockListLayout.bounds(480, 1000, 1f).edgeOffset)
        assertEquals(30, restored.ambientListLayout.bounds(480, 1000, 1f).edgeOffset)
        assertEquals(config.fingerprintOpening, restored.fingerprintOpening)
    }

    @Test fun fingerprintOpeningFollowsPhysicalPanelThroughRotation() {
        val opening = FingerprintOpening(enabled = true)
        val portrait = IntSize(1344, 2992)
        val landscape = IntSize(2992, 1344)
        val sensor = opening.bounds(portrait, Surface.ROTATION_0)
        assertEquals(IntOffset(672, 2225), sensor.center)
        assertTrue(sensor.width > 230)
        assertEquals(IntOffset(2225, 672), opening.bounds(landscape, Surface.ROTATION_90).center)
        assertEquals(IntOffset(672, 767), opening.bounds(portrait, Surface.ROTATION_180).center)
        assertEquals(IntOffset(767, 672), opening.bounds(landscape, Surface.ROTATION_270).center)
    }

    @Test fun positionsStayOnScreenAndLeaveSpaceForUnlockAcrossRotations() {
        val layout = ExpandedListLayout(topPercent = 42, horizontalPercent = 100, widthPercent = 75)
        val bounds = layout.bounds(480, 1000, 1f)
        assertEquals(420, bounds.top)
        assertEquals(315, bounds.width)
        assertEquals(464, bounds.left + bounds.width)
        assertEquals(490, bounds.height)
        assertEquals(16, layout.copy(horizontalPercent = 0).bounds(480, 1000, 1f).left)
        val extreme = ExpandedListLayout(99, 98, -1, 33, 110).normalized()
        assertEquals(ExpandedListLayout(10, 80, 0, 60, 80), extreme)
        for ((width, height) in listOf(320 to 640, 640 to 320, 1440 to 3120, 3120 to 1440)) {
            val density = if (width > 1000) 3f else 1f
            val b = extreme.bounds(width, height, density)
            assertTrue(b.left >= 0 && b.left + b.width <= width)
            assertTrue(b.top >= 0 && b.top + b.height <= height - 40 * density)
            assertTrue(b.height >= 84 * density)
        }
    }

    @Test fun requiresMatchingNotificationVisibilityBeforeShowingContent() {
        val notification = CustomNotification("timer", "app", "clock", "Timer", "", 100, emptyList(),
            visibility = Notification.VISIBILITY_PUBLIC)
        val timer = glance("timer", "Clock", "Timer", "", "", 100, owner = "app")
            .copy(kind = NotificationActivityKind.TIMER)
        val policy = LockScreenNotificationPolicy(showNotifications = true)
        fun visible(item: CustomNotification, rules: LockScreenNotificationPolicy = policy) =
            timer.visibleInExpandedList(mapOf("timer" to item), rules)
        assertTrue(visible(notification))
        assertFalse(timer.visibleInExpandedList(emptyMap(), policy))
        assertFalse(visible(notification.copy(postedAt = 99)))
        assertFalse(visible(notification, LockScreenNotificationPolicy()))
        assertFalse(visible(notification.copy(visibility = Notification.VISIBILITY_PRIVATE)))
        val allowPrivate = policy.copy(allowPrivateNotifications = true)
        assertTrue(visible(notification.copy(visibility = Notification.VISIBILITY_PRIVATE), allowPrivate))
        assertFalse(visible(notification.copy(visibility = Notification.VISIBILITY_SECRET), allowPrivate))
        assertFalse(visible(notification.copy(lockscreenVisibilityOverride = Notification.VISIBILITY_SECRET)))
        val status = glance(IslandGlances.LOCK, "", "", "", "", 0)
        assertTrue(status.visibleInExpandedList(emptyMap(), policy))
        assertFalse(status.copy(key = IslandGlances.CALENDAR).visibleInExpandedList(emptyMap(), policy))
        assertTrue(status.copy(key = "system_charge", kind = NotificationActivityKind.BATTERY_CHARGING)
            .visibleInExpandedList(emptyMap(), policy))
    }

    @Test fun oldBackupsSeedListPriorityAndNewBackupsKeepBothOrders() {
        val old = checkNotNull(IslandConfigurationBackup.fromJson(
            """{"islandPriorityOrder":"FLASHLIGHT,CUSTOM:morning,MEDIA"}"""
        ))
        assertEquals(IslandPriorityItem.FLASHLIGHT, old.islandPriorityOrder.first())
        assertEquals(old.islandPriorityOrder, old.expandedListPriorityOrder)
        val independent = old.copy(expandedListPriorityOrder = old.islandPriorityOrder.reversed())
        val restored = checkNotNull(IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(independent)))
        assertEquals(old.islandPriorityOrder, restored.islandPriorityOrder)
        assertEquals(independent.expandedListPriorityOrder, restored.expandedListPriorityOrder)
    }

    @Test fun expandedLiveCardsRespectPriorityEvenWithoutCompactStatusText() {
        val update = glance("first", "App", "Update", "", "", 100).copy(kind = NotificationActivityKind.LIVE_UPDATE)
        val second = update.copy(key = "second")
        fun slots(expanded: Boolean, first: IslandPriorityItem) = builtInIslandSlots(
            music = true, flashlight = false, activity = update, shortTerms = emptyList(),
            eligibleActivities = listOf(update, second), priorityOrder = listOf(first),
            deviceLocked = true, includeAllActivities = expanded,
        ).ordered.map { it.content.type }
        val live = IslandPriorityItem.LIVE_ACTIVITIES
        assertEquals(listOf(IslandType.NOTIFICATION_ACTIVITY, IslandType.NOTIFICATION_ACTIVITY, IslandType.MEDIA),
            slots(true, live))
        assertEquals(IslandType.MEDIA, slots(true, IslandPriorityItem.MEDIA).first())
        assertEquals(IslandType.MEDIA, slots(false, live).first())
    }

    @Test fun includesSimultaneousActivitiesOnceWithoutChangingCompactStack() {
        val timer = glance("timer", "Clock", "Timer", "", "", 100).copy(kind = NotificationActivityKind.TIMER)
        val route = timer.copy(key = "route", kind = NotificationActivityKind.NAVIGATION)
        val second = timer.copy(key = "second")
        val charge = timer.copy(key = "system_charge", kind = NotificationActivityKind.BATTERY_CHARGING)
        val custom = CustomIsland("card", visibility = CustomIslandVisibility.ALWAYS)
        fun slots(all: Boolean) = builtInIslandSlots(
            music = true, flashlight = true, activity = timer, shortTerms = listOf(charge),
            priorityOrder = listOf(IslandPriorityItem.NAVIGATION, IslandPriorityItem.Custom(custom.id)),
            eligibleActivities = listOf(timer, route, second, second, charge),
            custom = custom, deviceLocked = true, includeAllActivities = all,
        ).ordered.map { it.content }
        val items = slots(true)
        assertEquals("route", items.first().activityKey)
        assertEquals("card", items[1].customIslandId)
        assertEquals(listOf("route", "second", "system_charge", "timer"), items.mapNotNull { it.activityKey }.sorted())
        assertEquals(1, items.count { it.type == IslandType.MEDIA })
        assertEquals(1, items.count { it.type == IslandType.FLASHLIGHT })
        assertEquals(listOf("system_charge", "timer"), slots(false).mapNotNull { it.activityKey })
    }
}
