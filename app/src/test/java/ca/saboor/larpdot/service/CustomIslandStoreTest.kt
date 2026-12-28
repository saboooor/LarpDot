package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.AutoAlertMode
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIslandStoreTest {

    private fun reload(settings: CustomIslandSettings): CustomIslandSettings =
        CustomIslandJsonCodec.decodeSettings(CustomIslandJsonCodec.encodeSettings(settings)).withDefaultCampfire()

    @Test fun diskWritesMatchTheCodecAcrossEditsReorderingAndPendingWidgets() {
        fun verify(settings: CustomIslandSettings) {
            val stream = ByteArrayOutputStream()
            CustomIslandJsonCodec.writeSettings(settings, stream)
            val encoded = stream.toString("UTF-8")
            val expected = CustomIslandJsonCodec.encodeSettings(settings)
            assertEquals(expected, JsonParser.parseString(encoded))
            assertEquals(CustomIslandJsonCodec.decodeSettings(expected), CustomIslandJsonCodec.decodeSettings(encoded))
        }

        val a = CustomIsland("a", name = "Été 🌙", left = CustomIslandSlot(widgetId = 17, width = 28, height = 28))
        val b = CustomIsland("b", name = "second", visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true)
        val original = CustomIslandSettings(
            islands = listOf(a, b), activeIds = setOf(a.id), swipeDownId = b.id,
            pending = PendingIslandWidget(a.id, CustomIslandPosition.MAIN, 31, "page"),
        )
        verify(CustomIslandSettings())
        verify(original)
        val edited = a.copy(name = "quote \" and line\nbreak", left = a.left.copy(widgetId = 20))
        verify(original.copy(islands = listOf(b, edited), pending = null))
        verify(original.copy(islands = listOf(edited), activeIds = emptySet(), swipeDownId = null))
        verify(original)
    }

    @Test fun campfireIsEnabledByDefaultWithoutAddingACompactIsland() {
        val defaults = CustomIslandSettings().withDefaultCampfire()
        val campfire = requireNotNull(defaults.swipeDownIsland)
        assertTrue(campfire.usesCampfire)
        assertEquals("Campfire", customIslandDisplayInfo(campfire) { null }.title)
        assertTrue(defaults.activeIslands.isEmpty())
        assertEquals(defaults, reload(defaults))
        assertEquals(defaults, CustomIslandSettings().withDefaultCampfire())
    }

    @Test fun olderSettingsWithoutASwipeSlotGainOneWithoutChangingTheOtherIslands() {
        val other = island("campfire", leftIcon = CustomIslandIcon.MUSIC)
        val old = CustomIslandSettings(islands = listOf(other), activeIds = setOf(other.id))
        val upgraded = old.withDefaultCampfire()
        assertEquals(listOf(other), upgraded.activeIslands)
        assertTrue(requireNotNull(upgraded.swipeDownIsland).usesCampfire)
        assertEquals(2, upgraded.islands.map { it.id }.distinct().size)
        assertEquals(upgraded, reload(upgraded))
    }

    @Test fun switchingOffSurvivesReloadAndReenablingUsesTheSameSlot() {
        val defaults = CustomIslandSettings().withDefaultCampfire()
        val off = reload(defaults.withSwipeDownEnabled(false))
        assertEquals(null, off.swipeDownIsland)
        assertEquals(defaults.existingSwipeDownIsland, off.existingSwipeDownIsland)
        assertEquals(defaults, reload(off.withSwipeDownEnabled(true)))
    }

    @Test fun existingWidgetOnlyLayoutsKeepTheOverviewOff() {
        val custom = CustomIsland(
            "widgets", visibility = CustomIslandVisibility.SWIPE_DOWN,
            components = listOf(CustomIslandComponent(kind = CustomComponentKind.WIDGET, widgetId = 42, textStyle = null)),
        )
        val configured = CustomIslandSettings(islands = listOf(custom), swipeDownId = custom.id)
        assertFalse(requireNotNull(reload(configured).swipeDownIsland).usesCampfire)
        val off = reload(configured.withSwipeDownEnabled(false))
        assertEquals(null, off.swipeDownIsland)
        assertEquals(custom, off.withSwipeDownEnabled(true).swipeDownIsland)
    }

    @Test fun anEmptyDisabledSlotStaysOffUntilTheUserEnablesIt() {
        val empty = CustomIsland("empty", visibility = CustomIslandVisibility.SWIPE_DOWN)
        val saved = reload(CustomIslandSettings(islands = listOf(empty)))
        assertEquals(null, saved.swipeDownIsland)
        assertEquals(empty, saved.existingSwipeDownIsland)
        val enabled = saved.withSwipeDownEnabled(true)
        assertEquals(empty.copy(showCampfire = true), enabled.swipeDownIsland)
        assertEquals(1, enabled.islands.size)
    }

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
        assertEquals(AutoAlertMode.EXPAND, island.notificationAlertMode(post, null, null))
        assertEquals(AutoAlertMode.OFF, island.notificationAlertMode(post, post.key, post))
        val update = post.copy(postedAt = 200)
        assertEquals(AutoAlertMode.ANNOUNCE, island.notificationAlertMode(update, post.key, post))
        assertEquals(AutoAlertMode.EXPAND, island.notificationAlertMode(update, null, post))
    }

    @Test
    fun updateFiltersArePerIslandAndIgnoreUnselectedChangesAndReposts() {
        val post = CustomNotification("key", "app", "channel", "Title", "Text", 100, emptyList())
        val titleOnly = CustomIsland("title", alertMode = AutoAlertMode.EXPAND, updateAlertMode = AutoAlertMode.ANNOUNCE,
            updateFilter = CustomUpdateFilter(fields = setOf(CustomUpdateField.TITLE)))
        val contentOnly = titleOnly.copy(id = "content", updateFilter = CustomUpdateFilter(setOf(CustomUpdateField.CONTENT)))
        val repost = post.copy(postedAt = 200, title = " Title ", text = "Text\n")
        val titleChange = repost.copy(title = "New title")
        val textChange = repost.copy(text = "New text")
        assertEquals(AutoAlertMode.EXPAND, titleOnly.notificationAlertMode(post, null, null))
        assertEquals(AutoAlertMode.OFF, titleOnly.notificationAlertMode(repost, post.key, post))
        assertEquals(AutoAlertMode.OFF, contentOnly.notificationAlertMode(repost, post.key, post))
        assertEquals(AutoAlertMode.ANNOUNCE, titleOnly.notificationAlertMode(titleChange, post.key, post))
        assertEquals(AutoAlertMode.OFF, contentOnly.notificationAlertMode(titleChange, post.key, post))
        assertEquals(AutoAlertMode.ANNOUNCE, contentOnly.notificationAlertMode(textChange, post.key, post))
        assertEquals(AutoAlertMode.OFF, titleOnly.notificationAlertMode(textChange, post.key, post))
        assertEquals(AutoAlertMode.EXPAND, titleOnly.notificationAlertMode(textChange, null, post))
        assertEquals(AutoAlertMode.OFF, titleOnly.copy(updateAlertMode = AutoAlertMode.OFF)
            .notificationAlertMode(titleChange, post.key, post))
    }

    @Test
    fun selectedFieldsTriggerIndependentlyEvenIfThePostTimeDoesNotChange() {
        val post = CustomNotification("key", "app", "channel", "Title", "Text", 100, emptyList(),
            messages = listOf(CustomChatMessage("Sam", "Hi")))
        val updates = mapOf(
            CustomUpdateField.PROGRESS to post.copy(progress = CustomNotificationProgress(1, 10, false)),
            CustomUpdateField.ACTIONS to post.copy(actionLabels = listOf("Reply")),
            CustomUpdateField.CHANNEL to post.copy(channelId = "other"),
            CustomUpdateField.MESSAGES to post.copy(messages = listOf(CustomChatMessage("Sam", "Hello"))),
            CustomUpdateField.SENDER to post.copy(messages = listOf(CustomChatMessage("Alex", "Hi"))),
        )
        updates.forEach { (field, update) ->
            val island = CustomIsland("n", updateAlertMode = AutoAlertMode.EXPAND,
                updateFilter = CustomUpdateFilter(setOf(field, CustomUpdateField.TITLE)))
            assertEquals(field.name, AutoAlertMode.EXPAND, island.notificationAlertMode(update, post.key, post))
            assertEquals(AutoAlertMode.EXPAND, island.notificationAlertMode(post.copy(title = "Changed"), post.key, post))
            assertEquals(AutoAlertMode.OFF, island.notificationAlertMode(post.copy(text = "Changed"), post.key, post))
        }
    }

    @Test
    fun selectedCapturesIgnoreChangesAroundTheValue() {
        val rule = CustomNotificationRule(packageName = "app", titleContains = "/Go in (?<eta>[0-9]+) min/")
        val post = CustomNotification("key", "app", "channel", "Go in 10 min", "Stop 1", 100, emptyList())
        val moved = post.copy(title = "Next bus · Go in 10 min", text = "Stop 2", postedAt = 200)
        for (name in listOf("eta", "1")) {
            val island = CustomIsland("n", notificationRule = rule, updateAlertMode = AutoAlertMode.ANNOUNCE,
                updateFilter = CustomUpdateFilter(captures = setOf(name)))
            assertEquals(AutoAlertMode.OFF, island.notificationAlertMode(moved, post.key, post))
            assertEquals(AutoAlertMode.ANNOUNCE, island.notificationAlertMode(moved.copy(title = "Go in 9 min"), post.key, moved))
        }
    }

    @Test
    fun filtersSurviveStorageAndSharingWhileOldIslandsDefaultToAnyUpdate() {
        val island = CustomIsland("n", name = "Bus", left = CustomIslandSlot(text = "{eta}", width = 60, height = 24),
            notificationRule = CustomNotificationRule(packageName = "app", titleContains = "/(?<eta>[0-9]+)/"),
            updateFilter = CustomUpdateFilter(setOf(CustomUpdateField.CONTENT, CustomUpdateField.PROGRESS), setOf("eta")))
        val json = CustomIslandJsonCodec.encodeIsland(island, true, true)
        assertEquals(island.updateFilter, CustomIslandJsonCodec.decodeIsland(json, true, false).updateFilter)
        val share = CustomIslandPresetCodec.toShareCode(CustomIslandPreset(name = "Bus", island = island))
        assertEquals(island.updateFilter, CustomIslandPresetCodec.fromShareInput(share)?.preset?.island?.updateFilter)
        json.remove("updateAlertCaptures")
        json.remove("updateAlertFields")
        assertTrue(CustomIslandJsonCodec.decodeIsland(json, true, false).updateFilter.anyUpdate)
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
        assertTrue(info.subtitle.contains("Full width"))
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
