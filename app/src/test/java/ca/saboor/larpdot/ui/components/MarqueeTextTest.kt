package ca.saboor.larpdot.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MarqueeTextTest {
    @Test fun leadingFadeAppearsOnlyWhileTextIsClipped() {
        assertEquals(0f, marqueeStartFade(0f, 180f, 12f), 0f)
        assertEquals(0.5f, marqueeStartFade(6f, 180f, 12f), 0f)
        assertEquals(1f, marqueeStartFade(20f, 180f, 12f), 0f)
        assertEquals(0f, marqueeStartFade(190f, 180f, 12f), 0f)
    }
}
