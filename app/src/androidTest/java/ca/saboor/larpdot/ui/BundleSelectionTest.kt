package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.ui.screens.ShareBundleDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundleSelectionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun lastIslandInALargeBundleCanBeExcluded() {
        val presets = List(12) { index ->
            CustomIslandPreset(name = "Route $index", island = CustomIsland(id = "route-$index"))
        }
        compose.setContent {
            MaterialTheme { ShareBundleDialog(null, "Routes", presets, onDismiss = {}) }
        }
        val last = compose.onAllNodes(isToggleable())[presets.lastIndex]
        last.performScrollTo().assertIsDisplayed().assertIsOn().performClick()
        last.assertIsOff()
        compose.onNodeWithText("Share").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(isToggleable())[0].performScrollTo().assertIsDisplayed().assertIsOn()
    }
}
