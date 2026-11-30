package ca.saboor.larpdot.ui.components

import ca.saboor.larpdot.navigation.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppTourStateTest {
    @Test fun navigationMovesToTheActualSettingsControl() {
        val tour = AppTourState()
        val opened = mutableListOf<Destination>()
        tour.start()
        tour.activate(AppTourStep.MUSIC)
        assertEquals(AppTourStep.SETUP, tour.step)
        tour.activate(AppTourStep.SETUP)
        tour.activate(AppTourStep.ENABLE)
        tour.next { opened.add(it) }
        assertEquals(listOf(Destination.Music), opened)
        assertEquals(AppTourStep.MUSIC_LAYOUT, tour.step)

        tour.activate(AppTourStep.MUSIC_LAYOUT)
        tour.activate(AppTourStep.MUSIC_WING_PREVIEW)
        assertEquals(AppTourStep.MUSIC_WING_SETTINGS, tour.step)
        tour.activate(AppTourStep.MUSIC_WING_SETTINGS)
        tour.activate(AppTourStep.MUSIC_TRACK_PREVIEW)
        assertEquals(AppTourStep.MUSIC_TRACK_SETTINGS, tour.step)
        tour.activate(AppTourStep.MUSIC_TRACK_SETTINGS)
        tour.activate(AppTourStep.MUSIC_PLAYBACK_PREVIEW)
        assertEquals(AppTourStep.MUSIC_PLAYBACK_SETTINGS, tour.step)
    }

    @Test fun skippingAnActionDoesNotWaitForAControlItWouldHaveCreated() {
        val tour = AppTourState()
        tour.start()
        AppTourStep.entries.takeWhile { it != AppTourStep.MUSIC_WING_PREVIEW }.forEach(tour::activate)
        tour.next { error("Skip preview should stay on the current tab") }
        assertEquals(AppTourStep.MUSIC_TRACK_PREVIEW, tour.step)
        tour.next { error("Skip preview should stay on the current tab") }
        assertEquals(AppTourStep.MUSIC_PLAYBACK_PREVIEW, tour.step)
        tour.next { error("Skip preview should stay on the current tab") }
        assertEquals(AppTourStep.CUSTOM, tour.step)

        tour.activate(AppTourStep.CUSTOM)
        tour.next { error("Finishing should stay on the current tab") }
        assertNull(tour.step)
    }
}
