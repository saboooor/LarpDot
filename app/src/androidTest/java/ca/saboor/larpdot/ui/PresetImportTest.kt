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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.ui.screens.ImportPresetDialog
import java.io.File
import org.junit.Rule
import org.junit.Test

class PresetImportTest {
    @get:Rule val compose = createComposeRule()

    @Test fun oversizedReplacementCannotAddThePreviousLayout() {
        val preset = CustomIslandPreset(name = "First", island = CustomIsland("one", "First"))
        compose.setContent {
            MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}) }
        }
        val input = compose.onNode(hasSetTextAction())
        val add = compose.onNodeWithText("Add Island")
        input.performTextReplacement(CustomIslandPresetCodec.toShareCode(preset))
        add.assertIsEnabled()

        input.performTextReplacement("x".repeat(CustomIslandPresetCodec.MAX_SHARE_INPUT_CHARS + 1))
        add.assertIsNotEnabled()
        compose.onNodeWithText("First").assertDoesNotExist()
        compose.onNodeWithText("Preset or bundle is too large").assertExists()

        input.performTextReplacement(CustomIslandPresetCodec.toShareCode(preset.copy(name = "Next")))
        compose.onNodeWithText("Next").assertExists()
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
            file.writeText(CustomIslandPresetCodec.toShareJson(preset))
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    MaterialTheme { ImportPresetDialog(onDismiss = {}, onImportAndAddIslands = {}) }
                }
            }
            val open = compose.onNodeWithText("Open .json")
            val add = compose.onNodeWithText("Add Island")
            open.performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("First").fetchSemanticsNodes().isNotEmpty() }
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
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Second").fetchSemanticsNodes().isNotEmpty() }
            add.assertIsEnabled()
        } finally {
            file.delete()
        }
    }
}
