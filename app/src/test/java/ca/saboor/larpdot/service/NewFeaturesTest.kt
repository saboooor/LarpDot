package ca.saboor.larpdot.service

import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.ui.overlay.ActivitySemanticActionRole
import ca.saboor.larpdot.ui.overlay.classifyActivityActionRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NewFeaturesTest {

    @Before
    fun setUp() {
        ActivityMuteStore.resetForTest()
    }

    @Test
    fun fullBackupRoundTripsCustomIslandsBlacklistMutedChannelsAndCutoutProfiles() {
        val sampleCustom = CustomIslandSettings(
            islands = listOf(
                CustomIsland(
                    id = "custom_1",
                    name = "Battery Widget",
                    visibility = CustomIslandVisibility.ALWAYS,
                ),
            ),
            activeIds = setOf("custom_1"),
        )
        val encodedCustom = CustomIslandJsonCodec.encodeSettings(sampleCustom).toString()
        val profiles = mapOf(
            "1080x2400" to OverlayPreferences.CutoutConfig(true, 2.5f, -1.5f, 24f),
            "2076x2152" to OverlayPreferences.CutoutConfig(true, -4f, 0f, 22f),
        )
        val original = IslandBackupConfig(
            activityScreenRecording = false,
            activityMessages = true,
            activityAutoExpandScreenRecording = AutoAlertMode.ANNOUNCE,
            activityAutoExpandMessages = AutoAlertMode.EXPAND,
            cutoutProfiles = profiles,
            appBlacklistEnabled = true,
            blacklistedPackages = setOf("com.example.noisy", "com.example.game"),
            mutedNotificationChannels = setOf("com.example.chat|promo", "com.example.news|breaking"),
            customIslandsJson = encodedCustom,
            automationIntentsEnabled = true,
        )

        val json = IslandConfigurationBackup.toJson(original)
        val parsed = IslandConfigurationBackup.fromJson(json)
        assertNotNull(parsed)
        assertEquals(false, parsed!!.activityScreenRecording)
        assertEquals(true, parsed.activityMessages)
        assertEquals(AutoAlertMode.ANNOUNCE, parsed.activityAutoExpandScreenRecording)
        assertEquals(AutoAlertMode.EXPAND, parsed.activityAutoExpandMessages)
        assertEquals(profiles, parsed.cutoutProfiles)
        assertEquals(true, parsed.appBlacklistEnabled)
        assertEquals(setOf("com.example.noisy", "com.example.game"), parsed.blacklistedPackages)
        assertEquals(setOf("com.example.chat|promo", "com.example.news|breaking"), parsed.mutedNotificationChannels)
        assertEquals(true, parsed.automationIntentsEnabled)
        assertNotNull(parsed.customIslandsJson)
        val decodedCustom = CustomIslandJsonCodec.decodeSettings(parsed.customIslandsJson!!)
        assertEquals(1, decodedCustom.islands.size)
        assertEquals("Battery Widget", decodedCustom.islands.first().name)
        assertEquals(setOf("custom_1"), decodedCustom.activeIds)
    }

    @Test
    fun cutoutProfileCodecAndFormattingHandleFoldablesAndInvalidValues() {
        assertEquals("1080x2400", OverlayPreferences.resolveDisplayProfileKey(1080, 2400))
        assertEquals("1080×2400 (Portrait)", OverlayPreferences.formatDisplayProfileLabel("1080x2400"))
        assertEquals("2400×1080 (Landscape)", OverlayPreferences.formatDisplayProfileLabel("2400x1080"))
        assertEquals("2000×2000 (Square)", OverlayPreferences.formatDisplayProfileLabel("2000x2000"))

        val map = mapOf(
            "1080x2400" to OverlayPreferences.CutoutConfig(true, 165f, -2f, 26f, CompactContentAlignment.RIGHT),
            "2208x1840" to OverlayPreferences.CutoutConfig(false, 0f, 0f, 0f),
        )
        val encoded = OverlayPreferences.encodeCutoutProfilesJson(map)
        val decoded = OverlayPreferences.decodeCutoutProfilesJson(encoded)
        assertEquals(map, decoded)
        assertEquals(
            map,
            IslandConfigurationBackup.fromJson(IslandConfigurationBackup.toJson(IslandBackupConfig(cutoutProfiles = map)))
                ?.cutoutProfiles,
        )
        assertEquals(emptyMap<String, OverlayPreferences.CutoutConfig>(), OverlayPreferences.decodeCutoutProfilesJson("not-json"))
        val partiallyInvalid = OverlayPreferences.decodeCutoutProfilesJson(
            """{"1080x2400":{"enabled":true,"x":"bad","y":-2,"d":26},"2208x1840":{"x":3}}""",
        )
        assertEquals(OverlayPreferences.CutoutConfig(true, 0f, -2f, 26f), partiallyInvalid["1080x2400"])
        assertEquals(OverlayPreferences.CutoutConfig(false, 3f, 0f, 0f), partiallyInvalid["2208x1840"])
    }

    @Test
    fun activityMuteStoreHandlesTimedSnoozeUntilDismissedAndChannelKeys() {
        val start = 10_000L
        ActivityMuteStore.snoozeActivity("notif_1", durationMs = 5_000L, nowElapsedMs = start)
        assertTrue(ActivityMuteStore.isSnoozed("notif_1", nowElapsedMs = start + 4_999L))
        assertFalse(ActivityMuteStore.isSnoozed("notif_1", nowElapsedMs = start + 5_000L))

        ActivityMuteStore.snoozeActivity("notif_2", durationMs = ActivityMuteStore.UNTIL_DISMISSED_EXPIRY, nowElapsedMs = start)
        assertTrue(ActivityMuteStore.isSnoozed("notif_2", nowElapsedMs = start + 999_999L))
        ActivityMuteStore.pruneRemovedKeys(activeKeys = setOf("other_key"), nowElapsedMs = start + 1_000L)
        assertFalse(ActivityMuteStore.isSnoozed("notif_2", nowElapsedMs = start + 1_000L))

        val key = ActivityMuteStore.channelKey("com.discord", "mentions")
        assertEquals("com.discord|mentions", key)
        assertEquals("com.discord" to "mentions", ActivityMuteStore.parseChannelKey(key))
        assertNull(ActivityMuteStore.parseChannelKey("invalid"))
    }

    @Test
    fun screenRecordingDetectionAndActionRoles() {
        assertTrue(
            NotificationActivityState.isScreenRecordingNotification(
                title = "Recording screen",
                text = "Tap to stop",
                channelId = "screen_record",
                actionTitles = listOf("Stop"),
            ),
        )
        assertTrue(
            NotificationActivityState.isScreenRecordingNotification(
                title = "Casting screen to Living Room TV",
                text = "Connected",
                channelId = "cast_status",
                actionTitles = listOf("Disconnect"),
            ),
        )
        assertFalse(
            NotificationActivityState.isScreenRecordingNotification(
                title = "Downloading file",
                text = "50% complete",
                channelId = "downloads",
                actionTitles = listOf("Cancel"),
            ),
        )
        assertEquals(
            ActivitySemanticActionRole.DESTRUCTIVE,
            classifyActivityActionRole(NotificationActivityKind.SCREEN_RECORDING, "Stop"),
        )
        assertEquals(
            ActivitySemanticActionRole.POSITIVE,
            classifyActivityActionRole(NotificationActivityKind.SCREEN_RECORDING, "Pause"),
        )
    }

    @Test
    fun automationPayloadParsingSanitizesAndValidatesFields() {
        assertNull(
            AutomationBroadcastReceiver.parseShowFields(
                id = "x",
                title = "   ",
                subtitle = null,
                badge = null,
                progress = null,
                progressMax = null,
                accentHex = null,
                accentInt = null,
                durationMs = 0L,
            ),
        )

        val payload = AutomationBroadcastReceiver.parseShowFields(
            id = "home assistant/door!",
            title = "Front Door Open",
            subtitle = "Hallway sensor",
            badge = "OPEN",
            progress = 120,
            progressMax = 100,
            accentHex = "#FF5252",
            accentInt = null,
            durationMs = 15_000L,
        )
        assertNotNull(payload)
        assertEquals("home_assistant_door_", payload!!.id)
        assertEquals("Front Door Open", payload.title)
        assertEquals("OPEN", payload.badge)
        assertEquals(100, payload.progress)
        assertEquals(100, payload.progressMax)
        assertEquals(0xFFFF5252.toInt(), payload.accentColor)
        assertEquals(15_000L, payload.durationMs)
    }

    @Test
    fun coalescingTriggerCollapsesBurstIntoSingleRun() {
        val scheduled = mutableListOf<Runnable>()
        var runCount = 0
        val trigger = CoalescingTrigger(
            schedule = { scheduled.add(it) },
            cancel = { scheduled.remove(it) },
            action = { runCount++ },
        )

        trigger.request()
        trigger.request()
        trigger.request()
        assertEquals(1, scheduled.size)
        assertTrue(trigger.isPending)

        scheduled.removeFirst().run()
        assertEquals(1, runCount)
        assertFalse(trigger.isPending)

        trigger.request()
        trigger.cancelPending()
        assertFalse(trigger.isPending)
        assertTrue(scheduled.isEmpty())
    }
}
