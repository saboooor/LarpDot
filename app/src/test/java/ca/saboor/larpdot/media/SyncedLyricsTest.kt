package ca.saboor.larpdot.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncedLyricsTest {
    @Test fun followsPlaybackAcrossBoundariesAndBackwardSeeks() {
        val lines = parseTimedLyrics("[00:01.2][00:08.345]First\n[00:03.45]Second\n[00:05]\n[offset:+200]")
        assertNull(lines.lineAt(999))
        assertEquals("First", lines.lineAt(1000))
        assertEquals("Second", lines.lineAt(3250))
        assertNull(lines.lineAt(4800))
        assertEquals("First", lines.lineAt(8145))
        assertEquals("Second", lines.lineAt(4000))
    }

    @Test fun ignoresMetadataAndMalformedTimestamps() {
        val lines = parseTimedLyrics("[ar:Artist]\n[00:63]Invalid\n[00:02]Second\n[00:01]First")
        assertEquals(listOf(LyricLine(1000, "First"), LyricLine(2000, "Second")), lines)
        assertNull(parseTimedLyrics("plain lyrics only").lineAt(0))
    }
}
