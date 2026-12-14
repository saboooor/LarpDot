package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.AutoAlertMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIslandStoreTest {

    @Test
    fun legacyNotificationModeAppliesToBothEventsUntilEdited() {
        val island = CustomIsland("n", visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION, alertMode = AutoAlertMode.EXPAND)
        val legacy = CustomIslandJsonCodec.encodeIsland(island, includeWidgets = true, includeIds = true)
        val restored = CustomIslandJsonCodec.decodeIsland(legacy, includeWidgets = true, freshIds = false)
        assertEquals(AutoAlertMode.EXPAND, restored.effectiveUpdateAlertMode)
        legacy.addProperty("updateAlertMode", "OFF")
        val edited = CustomIslandJsonCodec.decodeIsland(legacy, includeWidgets = true, freshIds = false)
        assertEquals(AutoAlertMode.EXPAND, edited.effectiveAlertMode)
        assertEquals(AutoAlertMode.OFF, edited.effectiveUpdateAlertMode)
        assertEquals("OFF", CustomIslandJsonCodec.encodeIsland(edited, true, true)["updateAlertMode"].asString)
    }

    @Test
    fun onlyNewPostsAndUpdatesTriggerTheirRespectiveAlerts() {
        val island = CustomIsland("n", alertMode = AutoAlertMode.EXPAND, updateAlertMode = AutoAlertMode.ANNOUNCE)
        val post = CustomNotification("key", "app", "channel", "Title", "Text", 100, emptyList())
        val signature = customNotificationAnnouncementSignature(post)
        assertEquals(AutoAlertMode.EXPAND, island.notificationAlertMode(post, null, null))
        assertEquals(AutoAlertMode.OFF, island.notificationAlertMode(post, post.key, signature))
        val update = post.copy(postedAt = 200)
        assertEquals(AutoAlertMode.ANNOUNCE, island.notificationAlertMode(update, post.key, signature))
        assertEquals(AutoAlertMode.EXPAND, island.notificationAlertMode(update, null, signature))
    }

    private fun island(
        id: String,
        visibility: CustomIslandVisibility = CustomIslandVisibility.IDLE,
        mainWidgetId: Int? = null,
        leftIcon: CustomIslandIcon? = null,
        rightIcon: CustomIslandIcon? = null,
        spanFullIsland: Boolean = false,
    ): CustomIsland = CustomIsland(
        id = id,
        visibility = visibility,
        left = CustomIslandSlot(icon = leftIcon, width = 64, height = 24),
        right = CustomIslandSlot(icon = rightIcon, width = 64, height = 24),
        main = CustomIslandSlot(width = 300, height = 150, spanFullIsland = spanFullIsland),
        components = listOfNotNull(
            mainWidgetId?.let {
                CustomIslandComponent(
                    id = "w-$it",
                    kind = CustomComponentKind.WIDGET,
                    widgetId = it,
                    height = 150,
                )
            },
        ),
    )

    @Test
    fun contentWidthDefaultsToFitAndPreservesSavedFixedWidths() {
        val defaultIsland = island("default")
        fun encode(island: CustomIsland) =
            CustomIslandJsonCodec.encodeIsland(island, includeWidgets = true, includeIds = true)
        fun decode(json: com.google.gson.JsonObject) =
            CustomIslandJsonCodec.decodeIsland(json, includeWidgets = true, freshIds = false).main

        assertTrue(defaultIsland.main.autoWidth)
        val legacy = encode(defaultIsland)
        val main = legacy.getAsJsonObject("MAIN")
        main.remove("autoWidth")
        assertTrue(decode(legacy).autoWidth)

        main.addProperty("width", 250)
        assertFalse(decode(legacy).autoWidth)
        assertEquals(250, decode(legacy).width)

        val explicitlyFixed = defaultIsland.copy(main = defaultIsland.main.copy(autoWidth = false))
        assertFalse(decode(encode(explicitlyFixed)).autoWidth)
        val fitWithRememberedWidth = defaultIsland.copy(main = defaultIsland.main.copy(width = 250))
        assertEquals(fitWithRememberedWidth.main, decode(encode(fitWithRememberedWidth)))
    }

    @Test
    fun reorderCustomIslandsMovesWithinBounds() {
        val list = listOf(island("a"), island("b"), island("c"))
        assertEquals(listOf("b", "a", "c"), reorderCustomIslands(list, "b", -1).map { it.id })
        assertEquals(listOf("a", "c", "b"), reorderCustomIslands(list, "b", 1).map { it.id })
        // Clamps at list edges without changing order
        assertEquals(list, reorderCustomIslands(list, "a", -1))
        assertEquals(list, reorderCustomIslands(list, "c", 1))
        // Unknown id or zero delta returns original list
        assertEquals(list, reorderCustomIslands(list, "missing", 1))
        assertEquals(list, reorderCustomIslands(list, "b", 0))
    }

    @Test
    fun enforceSingleSwipeDownIslandKeepsPreferredAndDemotesOthers() {
        val list = listOf(
            island("a", CustomIslandVisibility.SWIPE_DOWN, mainWidgetId = 1),
            island("b", CustomIslandVisibility.SWIPE_DOWN, mainWidgetId = 2),
            island("c", CustomIslandVisibility.ALWAYS, leftIcon = CustomIslandIcon.MUSIC),
        )
        val normalized = enforceSingleSwipeDownIsland(list, preferredId = "b")
        assertEquals(CustomIslandVisibility.IDLE, normalized[0].visibility)
        assertEquals(CustomIslandVisibility.SWIPE_DOWN, normalized[1].visibility)
        assertEquals(CustomIslandVisibility.ALWAYS, normalized[2].visibility)

        val settings = CustomIslandSettings(islands = normalized, swipeDownId = "b")
        assertTrue(settings.canUseSwipeDownVisibility("b"))
        assertFalse(settings.canUseSwipeDownVisibility("a"))
        assertEquals("b", settings.swipeDownIsland?.id)
    }

    @Test
    fun customIslandDisplayInfoDescribesWidgetsAndSlotsWithoutRequiringNames() {
        val widgetIsland = island(
            id = "w1",
            visibility = CustomIslandVisibility.SWIPE_DOWN,
            mainWidgetId = 42,
            spanFullIsland = true,
        )
        val info = customIslandDisplayInfo(widgetIsland) { widgetId ->
            if (widgetId == 42) CustomIslandWidgetLabels("Weather Forecast", "Weather") else null
        }
        assertEquals("Weather Forecast", info.title)
        assertTrue(info.subtitle.contains("Swipe down"))
        assertTrue(info.subtitle.contains("Weather"))
        assertTrue(info.subtitle.contains("Fit content"))
        assertTrue(info.subtitle.contains("Full island"))

        val iconIsland = island(
            id = "i1",
            visibility = CustomIslandVisibility.ALWAYS,
            leftIcon = CustomIslandIcon.TIMER,
            rightIcon = CustomIslandIcon.MUSIC,
        )
        val iconInfo = customIslandDisplayInfo(iconIsland) { null }
        assertEquals("Timer • Music", iconInfo.title)
        assertTrue(iconInfo.subtitle.contains("Left & Right icons"))
    }

    @Test
    fun expandedWingSlotsIntegrateWithSlotAccessorsAndExpandedContent() {
        assertTrue(CustomIslandPosition.EXPANDED_LEFT.isExpandedWing)
        assertTrue(CustomIslandPosition.EXPANDED_RIGHT.isExpandedWing)
        assertFalse(CustomIslandPosition.LEFT.isExpandedWing)
        assertFalse(CustomIslandPosition.RIGHT.isExpandedWing)
        assertFalse(CustomIslandPosition.MAIN.isExpandedWing)

        val empty = CustomIsland(id = "wings")
        assertFalse(empty.hasExpandedContent)
        assertFalse(empty.hasContent)

        val withLeftWing = empty.withSlot(
            CustomIslandPosition.EXPANDED_LEFT,
            CustomIslandSlot(icon = CustomIslandIcon.STAR, width = 48, height = 48),
        )
        assertEquals(CustomIslandIcon.STAR, withLeftWing.slot(CustomIslandPosition.EXPANDED_LEFT).icon)
        assertTrue(withLeftWing.hasExpandedContent)
        assertTrue(withLeftWing.hasContent)

        val withBothWings = withLeftWing.withSlot(
            CustomIslandPosition.EXPANDED_RIGHT,
            CustomIslandSlot(image = CustomIslandImage.ALBUM_ART, width = 48, height = 48),
        )
        assertEquals(CustomIslandImage.ALBUM_ART, withBothWings.slot(CustomIslandPosition.EXPANDED_RIGHT).image)
        assertTrue(withBothWings.hasExpandedContent)
    }

    @Test
    fun customIslandDisplayInfoDifferentiatesNamedAndAppSpecificIslands() {
        val discordDm = CustomIsland(
            id = "n1",
            name = "Custom island", // legacy fallback name should be ignored
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.NOTIFICATION,
            notificationRule = CustomNotificationRule(
                packageName = "com.discord",
                conditions = listOf(
                    CustomNotificationCondition(
                        field = CustomNotificationField.TITLE,
                        operator = CustomNotificationOperator.CONTAINS,
                        pattern = "DM",
                    ),
                ),
            ),
            left = CustomIslandSlot(image = CustomIslandImage.APP_ICON, width = 24, height = 24),
            right = CustomIslandSlot(text = "{title}", width = 48, height = 24),
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.NOTIFICATION_CONTENT)),
        )
        val dmInfo = customIslandDisplayInfo(
            island = discordDm,
            resolveAppName = { if (it == "com.discord") "Discord" else null },
        ) { null }
        assertEquals("Discord", dmInfo.title)
        assertTrue(dmInfo.subtitle.contains("Notification"))
        assertTrue(dmInfo.subtitle.contains("Title: \"DM\""))
        assertTrue(dmInfo.subtitle.contains("L: App Icon, R: {title}"))

        val namedSlack = discordDm.copy(
            id = "n2",
            name = "Urgent Alerts",
            notificationRule = CustomNotificationRule(
                packageName = "com.slack",
                matchChannel = true,
                channelId = "alerts",
            ),
        )
        val slackInfo = customIslandDisplayInfo(
            island = namedSlack,
            resolveAppName = { if (it == "com.slack") "Slack" else null },
        ) { null }
        assertEquals("Urgent Alerts", slackInfo.title)
        assertEquals("Slack", slackInfo.fallbackTitle)
        assertTrue(slackInfo.subtitle.contains("Slack"))
        assertTrue(slackInfo.subtitle.contains("Channel: alerts"))

        val liveTimer = CustomIsland(
            id = "la1",
            visibility = CustomIslandVisibility.CONDITIONAL,
            condition = CustomIslandCondition.LIVE_ACTIVITY,
            activityKind = ca.saboor.larpdot.notification.NotificationActivityKind.TIMER,
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "{remaining}")),
        )
        val timerInfo = customIslandDisplayInfo(liveTimer) { null }
        assertEquals("Timer", timerInfo.title)
        assertTrue(timerInfo.subtitle.contains("Live activity • Timer"))
    }

}
