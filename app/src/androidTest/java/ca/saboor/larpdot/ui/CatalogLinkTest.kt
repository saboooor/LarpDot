package ca.saboor.larpdot.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import ca.saboor.larpdot.service.CustomIslandCatalogClient
import ca.saboor.larpdot.ui.screens.CatalogEntryCard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogLinkTest {
    @get:Rule val compose = createComposeRule()

    private fun showEntry(bundle: Boolean, onAdd: () -> Unit, launch: (Intent) -> Unit) {
        val entry = checkNotNull(CustomIslandCatalogClient.parseCatalogPage("""
            {"items":[{"slug":"city-rides","name":"City rides","shareCode":"LARPDOT1:demo","isBundle":$bundle}]}
        """)).items.single()
        compose.setContent {
            val base = LocalContext.current
            val context = remember(base) {
                object : ContextWrapper(base) {
                    override fun startActivity(intent: Intent) = launch(intent)
                }
            }
            CompositionLocalProvider(LocalContext provides context) {
                MaterialTheme { CatalogEntryCard(entry, onAdd) }
            }
        }
    }

    @Test fun shareOpensTheChooserWithJustThePublicLinkAndLeavesAddIndependent() {
        var additions = 0
        val launches = mutableListOf<Intent>()
        showEntry(bundle = false, onAdd = { additions++ }) { launches.add(it) }
        compose.onNodeWithContentDescription("Share link to City rides").assertIsDisplayed().performClick()
        compose.runOnIdle {
            val chooser = launches.single()
            assertEquals(Intent.ACTION_CHOOSER, chooser.action)
            val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("text/plain", send.type)
            assertEquals("City rides", send.getStringExtra(Intent.EXTRA_SUBJECT))
            assertEquals("https://larpdot.luminescent.dev/presets/city-rides", send.getStringExtra(Intent.EXTRA_TEXT))
            assertEquals(0, additions)
        }
        compose.onNodeWithText("Add Island").performClick()
        compose.runOnIdle {
            assertEquals(1, additions)
            assertEquals(1, launches.size)
        }
    }

    @Test fun missingChooserLeavesTheBundleAvailableToAdd() {
        var additions = 0
        var attempts = 0
        showEntry(bundle = true, onAdd = { additions++ }) {
            attempts++
            throw ActivityNotFoundException()
        }
        compose.onNodeWithContentDescription("Share link to City rides").performClick()
        compose.onNodeWithText("Add Islands").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, attempts)
            assertEquals(1, additions)
        }
    }
}
