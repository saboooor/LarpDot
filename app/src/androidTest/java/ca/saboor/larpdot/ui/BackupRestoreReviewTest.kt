package ca.saboor.larpdot.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Looper
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.service.BackupRestorePlan
import ca.saboor.larpdot.service.CustomIslandStore
import ca.saboor.larpdot.service.IslandBackupConfig
import ca.saboor.larpdot.service.IslandConfigurationBackup
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.screens.BackupRestoreDialog
import ca.saboor.larpdot.ui.screens.BackupSettingsCard
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupRestoreReviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedIslandClearIsReportedEvenWhenTheBackupHasNoIslands() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = checkNotNull(IslandConfigurationBackup.fromJson(
            IslandConfigurationBackup.exportFromPreferences(context, includeCustomIslands = false,
                includeBlacklist = false, includeCutout = false),
        ))
        val plan = BackupRestorePlan(
            original.copy(customIslandsJson = """{"islands":[]}"""),
            includeCutout = false, includeCustomIslands = true, includeBlacklist = false,
        )
        // The private test directory is a regular file, so AtomicFile cannot create a child.
        val blocked = File.createTempFile("blocked", ".tmp", context.cacheDir)
        try {
            CustomIslandStore.initialize(object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = blocked
            })
            val result = IslandConfigurationBackup.applyToPreferences(context, plan)
            assertTrue(result.islandsFailed)
            assertEquals(0, result.summary.restoredCustomIslands)
        } finally {
            CustomIslandStore.initialize(context)
            blocked.delete()
        }
    }

    @Test fun copyReadsSettingsOffMainAndHandsTheResultBackToTheUi() {
        val copying = AtomicBoolean()
        val readsOnMain = AtomicReference<Boolean>()
        val clipboardOnMain = AtomicReference<Boolean>()
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                if (copying.get()) readsOnMain.compareAndSet(null, Looper.getMainLooper().isCurrentThread)
                return super.getSharedPreferences(name, mode)
            }

            override fun getSystemService(name: String): Any? {
                if (name != CLIPBOARD_SERVICE) return super.getSystemService(name)
                if (copying.get()) clipboardOnMain.set(Looper.getMainLooper().isCurrentThread)
                return null // Do not touch the device clipboard.
            }
        }
        compose.setContent {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides checkNotNull(LocalActivityResultRegistryOwner.current),
                LocalContext provides context,
            ) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) { BackupSettingsCard() }
                }
            }
        }
        val copy = compose.onNodeWithText("Copy").performScrollTo()
        copying.set(true)
        copy.performClick()
        compose.waitUntil(5_000) { clipboardOnMain.get() != null }
        assertEquals(false, readsOnMain.get())
        assertEquals(true, clipboardOnMain.get())
    }

    @Test fun excludedBackupSectionsStayOffAfterStateRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { BackupSettingsCard() }
            }
        }
        val switches = compose.onAllNodes(isToggleable())
        switches.assertCountEquals(3)
        repeat(3) { switches[it].assertIsOn().performScrollTo().performClick() }

        restoration.emulateSavedInstanceStateRestore()

        repeat(3) { switches[it].assertIsOff() }
    }

    @Test fun exportReplacesALongerFileAndRespectsExcludedSections() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("replace", ".json", context.cacheDir)
        try {
            file.writeText("stale".repeat(50_000))
            showBackupCard { requestCode ->
                dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            }
            val switches = compose.onAllNodes(isToggleable())
            repeat(3) { switches[it].assertIsOn().performScrollTo().performClick() }
            compose.onNodeWithText("Export").performScrollTo().performClick()
            compose.waitUntil(5000) { file.readText().endsWith("\n}") }
            val saved = checkNotNull(IslandConfigurationBackup.fromJson(file.readText()))
            assertNull(saved.customIslandsJson)
            assertNull(saved.blacklistedPackages)
            assertNull(saved.mutedNotificationChannels)
            assertNull(saved.cutoutProfiles)
            assertNull(saved.cutoutManualEnabled)
        } finally {
            file.delete()
        }
    }

    @Test fun fileImportWaitsForConfirmationAndAppliesOnlyTheReviewedDocument() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = checkNotNull(IslandConfigurationBackup.fromJson(
            IslandConfigurationBackup.exportFromPreferences(context, includeCustomIslands = false,
                includeBlacklist = false, includeCutout = false),
        ))
        val file = File.createTempFile("review", ".json", context.cacheDir)
        try {
            val changed = original.copy(dodgeStatusBarIcons = !original.dodgeStatusBarIcons)
            file.writeText(IslandConfigurationBackup.toJson(changed))
            showBackupCard { requestCode ->
                dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
            }
            fun selectBackup() {
                compose.onNodeWithText("Import").performScrollTo().performClick()
                compose.waitUntil(5000) {
                    compose.onAllNodesWithText("Restore backup?").fetchSemanticsNodes().isNotEmpty()
                }
            }
            selectBackup()
            assertEquals(original.dodgeStatusBarIcons, OverlayPreferences.dodgeStatusBarIconsFlow.value)
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithText("Restore backup?").assertDoesNotExist()
            assertEquals(original.dodgeStatusBarIcons, OverlayPreferences.dodgeStatusBarIconsFlow.value)
            selectBackup()
            file.writeText(IslandConfigurationBackup.toJson(original))
            compose.onNodeWithText("Restore").performClick()
            compose.onNodeWithText("Restore backup?").assertDoesNotExist()
            assertEquals(changed.dodgeStatusBarIcons, OverlayPreferences.dodgeStatusBarIconsFlow.value)
        } finally {
            file.delete()
            OverlayPreferences.setDodgeStatusBarIcons(context, original.dodgeStatusBarIcons)
        }
    }

    @Test fun missingOrBlockedFilePickersAllowRetry() {
        var launches = 0
        showBackupCard { requestCode ->
            when (++launches) {
                1 -> throw ActivityNotFoundException()
                2 -> throw SecurityException()
                else -> dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
            }
        }
        repeat(2) {
            compose.onNodeWithText("Import").performScrollTo().performClick()
            compose.onNodeWithText("Export").performScrollTo().performClick()
        }
        compose.onNodeWithText("Restore backup?").assertDoesNotExist()
        assertEquals(4, launches)
    }

    private fun showBackupCard(pick: ActivityResultRegistry.(Int) -> Unit) {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) = pick(requestCode)
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) { BackupSettingsCard() }
                }
            }
        }
    }

    @Test fun reviewWarnsAboutClearedListsAndWidgetsAndOmitsExcludedProfiles() {
        val config = IslandBackupConfig(
            automationIntentsEnabled = true,
            customIslandsJson = """{"islands":[]}""",
            blacklistedPackages = emptySet(),
            mutedNotificationChannels = setOf("app|messages", "app|alerts"),
            cutoutManualEnabled = true,
        )
        val plan = BackupRestorePlan(config, includeCutout = false, includeCustomIslands = true, includeBlacklist = true)
        compose.setContent {
            MaterialTheme { BackupRestoreDialog(plan, onRestore = {}, onDismiss = {}) }
        }
        for (message in listOf("Automation intents will be enabled.", "Clear current custom islands.",
            "removes their device widgets", "Clear the hidden apps list.", "Replace muted channels with 2")) {
            compose.onNodeWithText(message, substring = true).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("cutout alignment", substring = true).assertDoesNotExist()
    }
}
