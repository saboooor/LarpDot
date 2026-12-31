package ca.saboor.larpdot.ui.screens

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.CharacterCodingException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonDocumentExportTest {
    @Test fun aShorterReplacementAtTheCharacterLimitStillImportsExactly() {
        val document = """{"name":"霧 🌅"}"""
        val file = ByteArrayOutputStream()
        file.write("previous data".repeat(100).toByteArray())
        writeJsonDocument(document, document.length) { mode ->
            if (mode == "wt") file.reset()
            file
        }
        assertEquals(document, file.toByteArray().inputStream().readImportText(document.length))
    }

    @Test fun invalidAndOversizedDocumentsNeverOpenTheDestination() {
        assertThrows(ExportTooLarge::class.java) {
            writeJsonDocument("[] ", 2) { error("Should not open the destination") }
        }
        assertThrows(CharacterCodingException::class.java) {
            writeJsonDocument("\uD800", 1) { error("Should not open the destination") }
        }
    }

    @Test fun missingStreamsAndFailedClosesAreNotReportedAsSuccessfulWrites() {
        assertThrows(IOException::class.java) { writeJsonDocument("{}", 2) { null } }
        val failing = object : ByteArrayOutputStream() {
            override fun close() = throw IOException("Commit failed")
        }
        assertThrows(IOException::class.java) { writeJsonDocument("{}", 2) { failing } }
    }
}
