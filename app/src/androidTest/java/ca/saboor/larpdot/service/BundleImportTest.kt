package ca.saboor.larpdot.service

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleImportTest {
    @Test fun importsInOrderWithoutPublishingEachPartialSave() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "import").toFile()
        val local = object : ContextWrapper(context) {
            override fun getNoBackupFilesDir() = directory
        }
        try {
            assertTrue(CustomIslandStore.initialize(local))
            val settings = CustomIslandStore.settings
            val starterId = checkNotNull(settings.value.swipeDownId)
            CustomIslandStore.setSwipeDownEnabled(false)
            val plain = CustomIslandPreset(name = "Route", island = CustomIsland("source"))
            val swipe = plain.copy(
                name = "Panel",
                island = plain.island.copy(visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true),
            )
            val widget = plain.copy(island = plain.island.copy(
                left = plain.island.left.copy(widgetProvider = "example.app/.Widget"),
            ))
            val updates = mutableListOf<Int>()
            val observer = launch(Dispatchers.Unconfined) {
                settings.drop(1).collect { updates += it.islands.size }
            }
            val ids = try {
                // No activity can approve the widget. The surrounding layouts still import.
                addSharedIslands(listOf(plain, swipe, widget, swipe, plain), activity = null)
            } finally {
                observer.cancelAndJoin()
            }
            assertEquals(listOf(2, 4), updates)
            assertEquals(4, ids.distinct().size)
            assertEquals(starterId, ids[1])
            assertTrue(CustomIslandStore.initialize(local))
            val saved = settings.value
            assertEquals(ids, saved.islands.map { it.id })
            assertEquals(listOf("Route", "Panel", "Panel", "Route"), saved.islands.map { it.name })
            assertEquals(starterId, saved.islands.single { it.isSwipeDownOnly }.id)
            assertNull(saved.swipeDownId)
        } finally {
            CustomIslandStore.initialize(context)
            directory.deleteRecursively()
        }
    }
}
