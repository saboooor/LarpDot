package ca.saboor.larpdot.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BpmDetectorTest {

    @Test
    fun distinctUnicodeTitlesDoNotShareTempoOrFailureEntries() {
        val keys = (0x4e00 until 0x5200).map { BpmDetector.cacheKey(it.toChar().toString(), "Demo") }
        assertEquals(keys.size, keys.toSet().size)
        assertNotEquals(BpmDetector.cacheKey("Sun", "東京"), BpmDetector.cacheKey("Sun", "大阪"))
    }

    @Test
    fun trackKeysKeepPunctuationBoundariesAndTheEndOfLongTitles() {
        assertNotEquals(BpmDetector.cacheKey("Song!", "Artist"), BpmDetector.cacheKey("Song?", "Artist"))
        assertNotEquals(BpmDetector.cacheKey("Side A", "Blue"), BpmDetector.cacheKey("Side", "A Blue"))
        val prefix = "Evening ".repeat(10)
        assertNotEquals(BpmDetector.cacheKey(prefix + "I", "Duo"), BpmDetector.cacheKey(prefix + "II", "Duo"))
        assertNotEquals(BpmDetector.cacheKey(prefix, "One"), BpmDetector.cacheKey(prefix, "Two"))
    }

    @Test
    fun tempoStillFollowsTheCleanedLookup() {
        assertEquals(
            BpmDetector.cacheKey("Song", "Artist"),
            BpmDetector.cacheKey("  SONG (feat. Guest) ", "ARTIST, Guest"),
        )
    }

    @Test
    fun previewFilenamesStayCompatibleWhileTempoKeysCannotMatchOldSlugs() {
        assertEquals("city_lights_duo_076f029263d978de", previewTrackKey("  City Lights  ", "Duo"))
        assertEquals("_______71cb3c58b625410a", previewTrackKey("夜明け", "東京"))
        assertEquals("bpm:076f029263d978de", BpmDetector.cacheKey("City Lights", "Duo"))
    }

    @Test
    fun cleanTitle_removesParentheticalFeaturesAndVersions() {
        assertEquals("Starboy", BpmDetector.cleanTitle("Starboy (feat. Daft Punk)"))
        assertEquals("bad guy", BpmDetector.cleanTitle("bad guy (with Justin Bieber)"))
        assertEquals("Cruel Summer", BpmDetector.cleanTitle("Cruel Summer - Remastered 2024"))
        assertEquals("Not Like Us", BpmDetector.cleanTitle("Not Like Us [Official Audio]"))
        assertEquals("Espresso", BpmDetector.cleanTitle("Espresso - Single Version"))
        assertEquals("Levitating", BpmDetector.cleanTitle("Levitating (feat. DaBaby) - Bonus Track"))
        assertEquals("Good Luck, Babe!", BpmDetector.cleanTitle("Good Luck, Babe!"))
    }

    @Test
    fun cleanArtist_extractsPrimaryArtist() {
        assertEquals("The Weeknd", BpmDetector.cleanArtist("The Weeknd, Daft Punk"))
        assertEquals("Dua Lipa", BpmDetector.cleanArtist("Dua Lipa & DaBaby"))
        assertEquals("Lady Gaga", BpmDetector.cleanArtist("Lady Gaga, Bruno Mars"))
        assertEquals("Kendrick Lamar", BpmDetector.cleanArtist("Kendrick Lamar feat. Future"))
        assertEquals("Sabrina Carpenter", BpmDetector.cleanArtist("Sabrina Carpenter"))
    }
}
