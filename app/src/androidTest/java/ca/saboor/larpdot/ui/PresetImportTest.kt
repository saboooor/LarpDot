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
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.ui.screens.ImportPresetDialog
import ca.saboor.larpdot.ui.screens.loadPresetPreview
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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
        compose.waitUntil(5_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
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
