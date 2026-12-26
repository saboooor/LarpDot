package ca.saboor.larpdot.ui.screens

import java.io.Reader
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DocumentImportTest {
    @Test fun readsACompleteFileAtTheLimitEvenAcrossBufferBoundaries() {
        val text = "☀".repeat(9_000) + "🛰"
        assertEquals(text, StringReader(text).readImportText(text.length))
        assertEquals("", StringReader("").readImportText(1))
    }

    @Test fun neverAcceptsAValidPrefixOfAnOversizedDocument() {
        val json = """{"version":2,"islandHeight":35}"""
        assertThrows(ImportTooLarge::class.java) {
            StringReader(json + " ").readImportText(json.length)
        }
    }

    @Test fun stopsAfterOneExtraCharacterWithoutTrustingFileSizeMetadata() {
        val limit = 20_000
        var read = 0
        val source = object : Reader() {
            override fun read(buffer: CharArray, offset: Int, count: Int): Int {
                if (read > limit) error("Reading past overflow")
                val n = minOf(37, count)
                buffer.fill('a', offset, offset + n)
                read += n
                return n
            }
            override fun close() = Unit
        }
        assertThrows(ImportTooLarge::class.java) { source.readImportText(limit) }
        assertEquals(limit + 1, read)
    }
}
