package ca.saboor.larpdot.ui

import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandPreset
import ca.saboor.larpdot.service.CustomIslandPresetCodec
import ca.saboor.larpdot.ui.screens.ShareBundleDialog
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundleSelectionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sharingAfterChangingSelectionUsesTheNewCode() {
        val presets = List(2) { CustomIslandPreset(name = "Route $it", island = CustomIsland(id = "route-$it")) }
        val launches = CopyOnWriteArrayList<Intent>()
        compose.setContent {
            val base = LocalContext.current
            val context = remember(base) {
                object : ContextWrapper(base) {
                    override fun startActivity(intent: Intent) { launches.add(intent) }
                }
            }
            CompositionLocalProvider(LocalContext provides context) {
                MaterialTheme { ShareBundleDialog(null, "Routes", presets, onDismiss = {}) }
            }
        }
        fun share(): List<String> {
            val index = launches.size
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Share") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Share").performScrollTo().performClick()
            compose.waitUntil(5_000) { launches.size > index }
            val intent = checkNotNull(IntentCompat.getParcelableExtra(launches[index], Intent.EXTRA_INTENT, Intent::class.java))
            val text = checkNotNull(intent.getStringExtra(Intent.EXTRA_TEXT))
            return checkNotNull(CustomIslandPresetCodec.fromAnyShareInput(text)).presets.map { it.name }
        }
        assertEquals(listOf("Route 0", "Route 1"), share())
        compose.onAllNodes(isToggleable())[0].performScrollTo().performClick()
        assertEquals(listOf("Route 1"), share())
    }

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
