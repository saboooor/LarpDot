package ca.saboor.larpdot.ui

import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.ui.screens.CustomIslandScreen
import java.nio.file.Files
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BundleExportTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pendingBundleKeepsItsSelectionAfterRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "bundle").toFile()
        try {
            assertTrue(CustomIslandStore.initialize(object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = directory
            }))
            checkNotNull(CustomIslandStore.create("Work"))
            checkNotNull(CustomIslandStore.create("Personal"))
            val restoration = StateRestorationTester(compose)
            restoration.setContent {
                MaterialTheme { CustomIslandScreen(CutoutInfo(180f, 24f, 12f, true), builtInItems = {}) }
            }
            compose.onNodeWithText("Share bundle").performScrollTo().performClick()
            val choices = compose.onAllNodes(isToggleable() and hasAnyAncestor(isDialog()))
            choices[1].assertIsOn().performClick()
            choices[1].assertIsOff()

            restoration.emulateSavedInstanceStateRestore()

            choices[0].assertIsOn()
            choices[1].assertIsOff()

            compose.runOnIdle { checkNotNull(CustomIslandStore.create("Added later")) }
            choices[1].assertIsOff()
            choices[2].assertIsOff()
        } finally {
            CustomIslandStore.initialize(context)
            directory.deleteRecursively()
        }
    }
}
