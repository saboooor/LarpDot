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
        tour.activate(AppTourStep.TAP_TO_EXPAND)

        tour.next { opened.add(it) }
        assertEquals(listOf(Destination.Appearance), opened)
        assertEquals(AppTourStep.SHAPE, tour.step)
    }

    @Test fun skippingAnActionDoesNotWaitForAControlItWouldHaveCreated() {
        val tour = AppTourState()
        tour.start()
        AppTourStep.entries.takeWhile { it != AppTourStep.MUSIC_PREVIEW }.forEach(tour::activate)
        tour.next { error("Skip preview should stay on the current tab") }
        assertEquals(AppTourStep.CUSTOM, tour.step)

        tour.activate(AppTourStep.CUSTOM)
        tour.next { error("Finishing should stay on the current tab") }
        assertNull(tour.step)
    }
}
