package ca.saboor.larpdot.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomUpdateField
import ca.saboor.larpdot.service.CustomUpdateFilter
import ca.saboor.larpdot.service.formatNetworkSpeed
import ca.saboor.larpdot.service.IslandGlances
import ca.saboor.larpdot.service.IslandProviders
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.LiveActivitiesPreview
import ca.saboor.larpdot.ui.components.LiveActivityPreviewSample
import ca.saboor.larpdot.ui.screens.AppearanceScreen
import ca.saboor.larpdot.ui.screens.CalendarSourceSelection
import ca.saboor.larpdot.ui.screens.CustomTapAppPicker
import ca.saboor.larpdot.ui.screens.IslandsScreen
import ca.saboor.larpdot.ui.screens.LiveActivitiesScreen
import ca.saboor.larpdot.ui.screens.SetupScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveActivitiesSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chooseAnAppByPackageWhenTwoLabelsMatch() {
        val apps = listOf("example.local" to "Transit", "example.express" to "Transit")
        var opened: String? = null
        compose.setContent {
            MaterialTheme { CustomTapAppPicker(apps, onDismiss = {}) { opened = it } }
        }
        compose.onAllNodesWithText("Transit").assertCountEquals(2)
        compose.onNodeWithText("example.local").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextReplacement("EXPRESS")
        compose.onAllNodesWithText("Transit").assertCountEquals(1)
        compose.onNodeWithText("example.express").performClick()
        compose.runOnIdle { assertEquals("example.express", opened) }
    }

    @Test fun calendarFilterWaitsForSourcesAndCanRecoverWhenTheyDisappear() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = IslandGlances.calendarIds(context)
        val sources = mutableStateOf<List<Pair<String, String>>?>(null)
        try {
            IslandGlances.selectCalendars(context, null)
            compose.setContent {
                MaterialTheme { Column { CalendarSourceSelection(sources.value) } }
            }
            val all = compose.onAllNodes(isToggleable())[0]
            all.assertIsOn().assertIsNotEnabled()
            compose.runOnIdle { sources.value = listOf("1" to "Home", "2" to "Travel") }
            all.assertIsEnabled().performClick()
            compose.runOnIdle { assertEquals(setOf("1", "2"), IslandGlances.calendarIds(context)) }
            compose.onAllNodes(isToggleable())[1].assertIsOn().performClick()
            compose.runOnIdle {
                assertEquals(setOf("2"), IslandGlances.calendarIds(context))
                sources.value = emptyList()
            }
            all.assertIsOff().assertIsEnabled().performClick()
            compose.runOnIdle { assertEquals(null, IslandGlances.calendarIds(context)) }
            all.assertIsOn().assertIsNotEnabled()
        } finally {
            IslandGlances.selectCalendars(context, original)
        }
    }

    @Test
    @androidx.test.filters.SdkSuppress(minSdkVersion = 36)
    fun shizukuSetupSharesOptionsAndReturnsToPermissions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val oldSettings = OverlayPreferences.notificationActivitySettingsFlow.value
        val oldWake = OverlayPreferences.wakeOnProximityBlackoutFlow.value
        val id = checkNotNull(CustomIslandStore.create("Test trip"))
        try {
            OverlayPreferences.setWakeOnProximityBlackoutEnabled(context, false)
            OverlayPreferences.setNotificationActivitySettings(context, oldSettings.copy(
                minimizeStatusBarLiveUpdates = false, minimizeStatusBarLiveUpdatesOnlyWhenUnlocked = false,
            ))
            compose.setContent {
                MaterialTheme { SetupScreen(CutoutInfo(180f, 24f, 12f, true), {}, {}) }
            }
            fun toggle(title: String) = compose.onNode(
                isToggleable() and hasText(title),
            ).performScrollTo()
            compose.onNodeWithText("Shizuku settings").performScrollTo().performClick()
            compose.onNodeWithText("Shizuku access").assertIsDisplayed()
            toggle("Wake screen during calls").assertIsOff().performClick()
            toggle("Silence Live Updates").assertIsOff().performClick()
            toggle("Only When Unlocked").assertIsOff().performClick()
            toggle("Silence Test trip").assertIsOff().performClick()
            compose.runOnIdle {
                assertTrue(OverlayPreferences.wakeOnProximityBlackoutFlow.value)
                val settings = OverlayPreferences.notificationActivitySettingsFlow.value
                assertTrue(settings.minimizeStatusBarLiveUpdates)
                assertTrue(settings.minimizeStatusBarLiveUpdatesOnlyWhenUnlocked)
                assertTrue(CustomIslandStore.settings.value.islands.single { it.id == id }.notificationRule.minimizeNotification)
            }
            compose.onNodeWithText("Live Update icons").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Hotspot").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Done").performClick()
            compose.onNodeWithText("Shizuku settings").assertIsDisplayed().performClick()
            toggle("Silence Live Updates").assertIsOn()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Next").performClick()
            compose.onNodeWithText("Take a tour").assertIsDisplayed()
        } finally {
            CustomIslandStore.remove(id)
            OverlayPreferences.setNotificationActivitySettings(context, oldSettings)
            OverlayPreferences.setWakeOnProximityBlackoutEnabled(context, oldWake)
        }
    }

    @Test fun networkSpeedControlsKeepTheTransferFilterWhenDisabled() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val original = OverlayPreferences.getNotificationActivitySettings(c)
        try {
            OverlayPreferences.setNotificationActivitySettings(c, original.copy(networkSpeed = false, speedTransfersOnly = true))
            compose.setContent { MaterialTheme { LiveActivitiesScreen(CutoutInfo(180f, 24f, 12f, true)) } }
            fun toggle(title: String) {
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(title))
                compose.onNodeWithText(title).performClick()
            }
            toggle("Network speed")
            toggle("Only during transfers")
            toggle("Network speed")
            compose.onAllNodesWithText("Only during transfers").assertCountEquals(0)
            toggle("Network speed")
            compose.runOnIdle {
                val settings = OverlayPreferences.notificationActivitySettingsFlow.value
                assertTrue(settings.networkSpeed && !settings.speedTransfersOnly)
            }
        } finally {
            OverlayPreferences.setNotificationActivitySettings(c, original)
        }
    }

    @Test fun speedPreviewShowsBothDirectionsAndTheFasterRateInThePill() {
        compose.setContent {
            MaterialTheme {
                LiveActivitiesPreview(CutoutInfo(180f, 24f, 12f, true), LiveActivityPreviewSample.SPEED)
            }
        }
        compose.onAllNodesWithText(formatNetworkSpeed(5_000_000)).assertCountEquals(2)
        compose.onNodeWithText(formatNetworkSpeed(2_800_000)).assertIsDisplayed()
        compose.onNodeWithText("Upload").assertIsDisplayed()
        compose.onNodeWithText("Network settings").assertIsDisplayed()
    }

    @Test fun weakSignalPreviewShowsReceptionAndConnectionDetails() {
        compose.setContent {
            MaterialTheme {
                LiveActivitiesPreview(CutoutInfo(180f, 24f, 12f, true), LiveActivityPreviewSample.SIGNAL)
            }
        }
        compose.onNodeWithText("Weak Wi-Fi signal").assertIsDisplayed()
        compose.onNodeWithText("Wi-Fi").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Wi-Fi, 1 of 4 signal bars").assertCountEquals(2)
        compose.onNodeWithText("1 of 4 bars · -84 dBm").assertIsDisplayed()
        compose.onNodeWithText("Internet available").assertIsDisplayed()
        compose.onNodeWithText("Wi-Fi link speed · 12 Mbps").assertIsDisplayed()
        compose.onNodeWithText("Network settings").assertIsDisplayed()
    }

    @Test fun approveProviderOnMainIslandsList() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val provider = IslandProviders.discover(context).single { it.component.packageName == instrumentation.context.packageName }
        val original = IslandProviders.approved(context, provider)
        try {
            compose.setContent {
                MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) }
            }
            compose.onNode(hasScrollToIndexAction()).performScrollToKey("island_providers")
            val serviceName = provider.component.flattenToShortString()
            compose.waitUntil(5_000) { compose.onAllNodes(hasText(serviceName)).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(serviceName))
            compose.onNodeWithText(serviceName).assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(!original, IslandProviders.approved(context, provider)) }
        } finally {
            IslandProviders.approve(context, provider, original)
        }
    }

    @Test fun editNewNotificationIslandBehaviorFromTheGrid() {
        val before = CustomIslandStore.settings.value.islands.map { it.id }.toSet()
        compose.setContent { MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) } }
        try {
            compose.onNodeWithText("New Island").performClick()
            compose.runOnIdle {
                val created = CustomIslandStore.settings.value.islands.single { it.id !in before }
                assertEquals(CustomIslandVisibility.CONDITIONAL, created.visibility)
                assertEquals(CustomIslandCondition.NOTIFICATION, created.condition)
            }
            compose.onNodeWithText("Hide preview").performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Behavior"))
            compose.onNodeWithText("Behavior").performClick()
            compose.onNodeWithText("On show").assertExists()
            compose.onNodeWithText("On update").assertExists()
            fun island() = CustomIslandStore.settings.value.islands.single { it.id !in before }
            fun choose(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()
            compose.runOnIdle {
                val created = island()
                CustomIslandStore.setNotificationRule(created.id, created.notificationRule.copy(titleContains = "/(?<eta>[0-9]+)/"))
            }
            choose("Title")
            compose.runOnIdle { assertEquals(setOf(CustomUpdateField.TITLE), island().updateFilter.fields) }
            compose.onAllNodesWithText("Off")[1].performScrollTo().performClick()
            compose.onNodeWithText("Any update").assertDoesNotExist()
            compose.onAllNodesWithText("Announce")[1].performScrollTo().performClick()
            compose.onNodeWithText("Only when the notification title changes.").assertExists()
            choose("Content")
            choose("Title")
            choose("{eta}")
            compose.runOnIdle {
                assertEquals(CustomUpdateFilter(setOf(CustomUpdateField.CONTENT), setOf("eta")), island().updateFilter)
            }
            choose("Any update")
            compose.runOnIdle { assertTrue(island().updateFilter.anyUpdate) }
            compose.onNodeWithContentDescription("Close Behavior settings").performScrollTo().performClick()
            compose.onNodeWithText("Condition").assertExists()
        } finally {
            compose.runOnIdle {
                CustomIslandStore.settings.value.islands.filter { it.id !in before }.forEach { CustomIslandStore.remove(it.id) }
            }
        }
    }

    @Test fun createAndRemoveCustomIslandPageWithComponents() {
        val before = CustomIslandStore.settings.value.islands.map { it.id }.toSet()
        compose.setContent { MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) } }
        try {
            compose.onNodeWithText("New Island").performClick()
            compose.onNodeWithText("Hide preview").performClick()
            compose.onNodeWithText("Add page").performClick()
            compose.onNodeWithContentDescription("Page 2 of 2").assertIsSelected()
            compose.onNodeWithText("Add component").performClick()
            compose.onNodeWithText("Text").performClick()
            val created = compose.runOnIdle { CustomIslandStore.settings.value.islands.single { it.id !in before } }
            assertEquals(created.extraPages.single(), created.components.single().pageId)
            compose.onNodeWithContentDescription("Close Text settings").performClick()
            compose.onNodeWithContentDescription("Remove page").performClick()
            compose.runOnIdle {
                val updated = CustomIslandStore.settings.value.islands.single { it.id == created.id }
                assertTrue(updated.extraPages.isEmpty())
                assertEquals(created.components.single().id, updated.componentsOnPage("").single().id)
            }
        } finally {
            compose.runOnIdle {
                CustomIslandStore.settings.value.islands.filter { it.id !in before }.forEach { CustomIslandStore.remove(it.id) }
            }
        }
    }

    @Test fun campfireStartsOnAndCanBeTurnedOffAndBackOn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initial = CustomIslandStore.settings.value
        val slot = requireNotNull(initial.swipeDownIsland)
        assertTrue(slot.usesCampfire)
        compose.setContent { MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) } }
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("swipe_down_island")
        val toggle = compose.onNodeWithContentDescription("Enable Campfire")
        try {
            toggle.assertIsOn().performClick()
            compose.runOnIdle {
                assertTrue(CustomIslandStore.initialize(context))
                assertEquals(null, CustomIslandStore.settings.value.swipeDownIsland)
                assertEquals(slot, CustomIslandStore.settings.value.existingSwipeDownIsland)
                CustomIslandStore.setCampfire(slot.id, false)
                CustomIslandStore.setCampfire(slot.id, true)
                assertEquals(null, CustomIslandStore.settings.value.swipeDownIsland)
            }
            toggle.assertIsOff().performClick()
            toggle.assertIsOn()
            compose.runOnIdle {
                assertTrue(CustomIslandStore.initialize(context))
                assertEquals(slot, CustomIslandStore.settings.value.swipeDownIsland)
                CustomIslandStore.setCampfire(slot.id, false)
                assertTrue(CustomIslandStore.initialize(context))
                assertEquals(false, CustomIslandStore.settings.value.existingSwipeDownIsland?.showCampfire)
                assertEquals(null, CustomIslandStore.settings.value.swipeDownIsland)
                CustomIslandStore.setCampfire(slot.id, true)
                assertEquals(slot, CustomIslandStore.settings.value.swipeDownIsland)
                CustomIslandStore.setCampfire(slot.id, false)
            }
            toggle.assertIsOff().performClick()
            toggle.assertIsOn()
            compose.runOnIdle { assertEquals(slot, CustomIslandStore.settings.value.swipeDownIsland) }
        } finally {
            compose.runOnIdle {
                CustomIslandStore.setCampfire(slot.id, true)
                CustomIslandStore.setSwipeDownEnabled(true)
            }
        }
    }

    @Test fun campfireHasItsOwnEditor() {
        compose.setContent { MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) } }
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("swipe_down_island")
        compose.onNodeWithText("Campfire").performClick()
        compose.onNodeWithText("Hide preview").performClick()
        compose.onNodeWithText("Visibility").assertDoesNotExist()
        compose.onNodeWithText("Condition").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Behavior"))
        compose.onNodeWithText("Behavior").performClick()
        compose.onNodeWithText("Swipe-Down Sensitivity").assertExists()
        compose.runOnIdle {
            val slot = requireNotNull(CustomIslandStore.settings.value.existingSwipeDownIsland)
            assertEquals(slot.id, CustomIslandStore.openSwipeDownEditor())
        }
    }

    @Test fun minimizedAppearancePersistsStatusBarIconDodging() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val previous = OverlayPreferences.dodgeStatusBarIconsFlow.value
        try {
            OverlayPreferences.setDodgeStatusBarIcons(context, true)
            compose.setContent { MaterialTheme { AppearanceScreen() } }
            val label = hasText("Dodge status bar icons")
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(label)
            val toggle = compose.onNode(isToggleable() and label)
            toggle.assertIsOn().performClick()
            compose.runOnIdle { OverlayPreferences.loadIslandAppearance(context) }
            toggle.assertIsOff().performClick()
            toggle.assertIsOn()
        } finally {
            OverlayPreferences.setDodgeStatusBarIcons(context, previous)
        }
    }

    @Test fun compactIdleMotionIsInMinimizedAppearance() {
        compose.setContent { MaterialTheme { AppearanceScreen() } }
        compose.onNodeWithText("Hide preview").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Still when idle"))
        compose.onNodeWithText("Still when idle").assertIsDisplayed()
    }

    @Test fun editNavigationFromTheActivityListAndReturnFromAppearance() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = OverlayPreferences.getNotificationActivitySettings(context)
        try {
            OverlayPreferences.setNotificationActivitySettings(context, original.copy(navigation = true, turnDistanceMeters = 0))
            compose.setContent {
                MaterialTheme { IslandsScreen(CutoutInfo(180f, 24f, 12f, true)) }
            }
            fun reveal(label: String) = compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
            reveal("Live Activities")
            compose.onNodeWithText("Live Activities").performClick()
            compose.onNodeWithText("Show preview").assertIsDisplayed()
            reveal("Navigation")
            compose.onNodeWithText("Navigation").performClick()
            reveal("200 m")
            compose.onNodeWithText("200 m").performClick()
            compose.runOnIdle { assertEquals(200, OverlayPreferences.notificationActivitySettingsFlow.value.turnDistanceMeters) }
            compose.onNodeWithText("Appearance").performClick()
            compose.onNodeWithText("Hide preview").assertIsDisplayed().performClick()
            reveal("Radial Progress")
            compose.onNodeWithText("Radial Progress").assertIsDisplayed()
            compose.onNodeWithText("Activities").performClick()
            reveal("Expand near a turn")
            compose.onNodeWithText("Expand near a turn").assertIsDisplayed()
            reveal("Navigation")
            compose.onNodeWithContentDescription("Show Navigation").performClick()
            compose.runOnIdle { assertEquals(false, OverlayPreferences.notificationActivitySettingsFlow.value.navigation) }
            compose.onNodeWithText("Navigation").performClick()
            compose.onNodeWithText("Expand near a turn").assertDoesNotExist()
        } finally {
            compose.runOnIdle { OverlayPreferences.setNotificationActivitySettings(context, original) }
        }
    }
}
