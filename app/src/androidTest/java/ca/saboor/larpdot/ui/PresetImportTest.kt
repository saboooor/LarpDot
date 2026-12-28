package ca.saboor.larpdot.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetBundle
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.ui.screens.CatalogImport
import ca.saboor.larpdot.ui.screens.ImportPresetDialog
import ca.saboor.larpdot.ui.screens.loadPresetPreview
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PresetImportTest {
    @get:Rule val compose = createComposeRule()

    private fun awaitInput() {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes(atLeastOneRootRequired = false).size == 1
        }
    }

    private fun awaitPreview(name: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(name).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    @Test fun pastedBundlesResetSelectionOnReplacementAndOnlyAddCheckedIslandsInOrder() {
        val presets = List(3) { CustomIslandPreset(name = "Route $it", island = CustomIsland("route-$it")) }
        val bundle = CustomIslandPresetBundle(name = "Routes", presets = presets)
        var added = emptyList<CustomIslandPreset>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = { added = it }) }
        }
        awaitInput()
        val input = compose.onNode(hasSetTextAction())
        input.performTextReplacement(CustomIslandPresetCodec.toBundleShareCode(bundle))
        awaitPreview("3 of 3 selected")
        val add = compose.onNodeWithText("Add Islands")
        compose.onNodeWithText("Clear").performScrollTo().performClick()
        add.assertIsNotEnabled()
        compose.onNodeWithText("Select all").performClick()
        add.assertIsEnabled()
        compose.onNodeWithText("Route 0").performScrollTo().performClick()

        input.performTextReplacement(CustomIslandPresetCodec.toBundleShareJson(bundle.copy(name = "Revised")))
        awaitPreview("Revised")
        compose.onNodeWithText("3 of 3 selected").assertExists()
        compose.onNodeWithText("Route 1").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        awaitPreview("2 of 3 selected")
        compose.onNodeWithText("Route 1").assertIsOff()
        add.performClick()
        compose.runOnIdle { assertEquals(listOf("Route 0", "Route 2"), added.map { it.name }) }
    }

    @Test fun catalogChoicesSurviveRecreationWithRepeatedNamesAndMissingWidgets() {
        val route = CustomIslandPreset(name = "Route", island = CustomIsland("route"))
        val missing = CustomIslandPreset(name = "Widget", island = CustomIsland(
            "widget", left = CustomIslandSlot(widgetProvider = "com.example.missing/.Weather", width = 80, height = 24),
        ))
        val code = CustomIslandPresetCodec.toBundleShareCode(CustomIslandPresetBundle(
            name = "Routes", presets = listOf(route, missing, route.copy(description = "Second")),
        ))
        val restoration = StateRestorationTester(compose)
        var added = emptyList<CustomIslandPreset>()
        restoration.setContent {
            MaterialTheme { CatalogImport(code, onAdd = { added = it }, onDismiss = {}) }
        }
        awaitPreview("2 of 3 selected")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Missing widget").assertIsNotEnabled().assertIsOff()
        compose.onNodeWithText("Second", substring = true).assertIsOn()
        val rows = compose.onAllNodes(isToggleable())
        rows[0].performClick()
        restoration.emulateSavedInstanceStateRestore()
        awaitPreview("1 of 3 selected")
        rows[0].assertIsOff()
        rows[2].assertIsOn()
        compose.runOnIdle { assertEquals(0, added.size) }
        compose.onNodeWithText("Add Islands").performClick()
        compose.runOnIdle { assertEquals("Second", added.single().description) }
    }

    @Test fun largeCatalogBundleCanImportJustItsLastIsland() {
        val presets = List(48) { CustomIslandPreset(name = "Route $it", island = CustomIsland("route-$it")) }
        val code = CustomIslandPresetCodec.toBundleShareCode(CustomIslandPresetBundle(name = "Routes", presets = presets))
        var added = emptyList<CustomIslandPreset>()
        compose.setContent {
            MaterialTheme { CatalogImport(code, onAdd = { added = it }, onDismiss = {}) }
        }
        awaitPreview("48 of 48 selected")
        compose.onNodeWithText("Clear").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(47)
        compose.onNodeWithText("Route 47").assertIsOff().performClick()
        compose.onNodeWithText("Add Islands").performClick()
        compose.runOnIdle { assertEquals("Route 47", added.single().name) }
    }

    @Test fun singleCatalogIslandStillAddsImmediately() {
        val code = CustomIslandPresetCodec.toShareCode(CustomIslandPreset(name = "Route", island = CustomIsland("route")))
        val added = AtomicReference<String>()
        compose.setContent {
            MaterialTheme { CatalogImport(code, onAdd = { added.set(it.single().name) }, onDismiss = {}) }
        }
        compose.waitUntil(5_000) { added.get() != null }
        assertEquals("Route", added.get())
        compose.onNodeWithText("Choose islands").assertDoesNotExist()
    }

    @Test fun slowPreviewCannotEnableAnOldLayoutOrOverwriteANewerOne() {
        val first = CustomIslandPreset(name = "First", island = CustomIsland("one", "First"))
        val slow = CustomIslandPresetCodec.toShareCode(first.copy(name = "Slow"))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        compose.setContent {
            MaterialTheme {
                ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}, loadPreview = { text ->
                    if (text != slow) loadPresetPreview(text)
                    else withContext(NonCancellable) {
                        started.complete(Unit)
                        release.await()
                        loadPresetPreview(text).also { finished.complete(Unit) }
                    }
                })
            }
        }
        awaitInput()
        val input = compose.onNode(hasSetTextAction())
        val add = compose.onNodeWithText("Add Island")
        input.performTextReplacement(CustomIslandPresetCodec.toShareCode(first))
        awaitPreview("First")
        try {
            input.performTextReplacement(slow)
            compose.waitUntil(5_000) { started.isCompleted }
            add.assertIsNotEnabled()
            compose.onNodeWithText("First").assertDoesNotExist()
            input.performTextReplacement(CustomIslandPresetCodec.toShareCode(first.copy(name = "Latest")))
            awaitPreview("Latest")
        } finally {
            release.complete(Unit)
        }
        compose.waitUntil(5_000) { finished.isCompleted }
        compose.onNodeWithText("Slow").assertDoesNotExist()
        compose.onNodeWithText("Latest").assertExists()
        add.assertIsEnabled()
    }

    @Test fun largeTextStaysEditableAndClearingItWithdrawsThePreview() {
        val preset = CustomIslandPreset(name = "Long", island = CustomIsland("one", "Long"))
        val text = CustomIslandPresetCodec.toShareJson(preset) + " ".repeat(16_384)
        compose.setContent {
            MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}) }
        }
        awaitInput()
        val input = compose.onNode(hasSetTextAction())
        input.performTextReplacement(text)
        awaitPreview("Long")
        input.assertDoesNotExist()
        compose.onNodeWithText("Edit text").performClick()
        compose.onNodeWithText(text).assertExists()
        input.performTextReplacement("")
        input.performTextReplacement(text)
        awaitPreview("Long")
        compose.onNodeWithContentDescription("Clear input").performClick()
        compose.onNodeWithText("Long").assertDoesNotExist()
        compose.onNodeWithText("Add Island").assertIsNotEnabled()
    }

    @Test fun oversizedReplacementCannotAddThePreviousLayout() {
        val preset = CustomIslandPreset(name = "First", island = CustomIsland("one", "First"))
        compose.setContent {
            MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}) }
        }
        awaitInput()
        val input = compose.onNode(hasSetTextAction())
        val add = compose.onNodeWithText("Add Island")
        input.performTextReplacement(CustomIslandPresetCodec.toShareCode(preset))
        awaitPreview("First")
        add.assertIsEnabled()

        input.performTextReplacement("x".repeat(CustomIslandPresetCodec.MAX_SHARE_INPUT_CHARS + 1))
        add.assertIsNotEnabled()
        compose.onNodeWithText("First").assertDoesNotExist()
        compose.onNodeWithText("Preset or bundle is too large").assertExists()

        input.performTextReplacement(CustomIslandPresetCodec.toShareCode(preset.copy(name = "Next")))
        awaitPreview("Next")
        add.assertIsEnabled()
    }

    @Test fun onlySelectingAnotherFileInvalidatesThePreviousPreview() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("layout", ".json", context.cacheDir)
        var selection: Uri? = Uri.fromFile(file)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) {
                    if (selection == null) dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
                    else dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(selection))
                }
            }
        }
        try {
            val preset = CustomIslandPreset(name = "First", island = CustomIsland("one", "First"))
            file.writeText(CustomIslandPresetCodec.toShareJson(preset) + " ".repeat(16_384))
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}) }
                }
            }
            awaitInput()
            val open = compose.onNodeWithText("Open .json")
            val add = compose.onNodeWithText("Add Island")
            open.performClick()
            awaitPreview("First")
            compose.onNodeWithText("Edit text").assertExists()
            add.assertIsEnabled()

            selection = null
            open.performClick()
            add.assertIsEnabled()

            selection = Uri.fromFile(File(file, "missing.json"))
            open.performClick()
            add.assertIsNotEnabled()
            compose.onNodeWithText("First").assertDoesNotExist()

            file.writeText(CustomIslandPresetCodec.toShareJson(preset.copy(name = "Second")))
            selection = Uri.fromFile(file)
            open.performClick()
            awaitPreview("Second")
            add.assertIsEnabled()
        } finally {
            file.delete()
        }
    }
}
