package ca.saboor.larpdot.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IconBlacklistBackendTest {
    private class Backend(var read: String?, val writable: Boolean = true) : IconBlacklistBackend {
        val writes = mutableListOf<String?>()
        override fun canWrite() = writable
        override fun readBlacklist() = read
        override fun writeBlacklist(value: String?): Boolean {
            writes.add(value)
            return writable
        }
    }

    @Test fun failedReadsCannotOverwriteOrDeleteManuallyHiddenIcons() {
        val backend = Backend(null)
        val owned = setOf("volume")
        assertNull(backend.updateBlacklist(owned, setOf("alarm")))
        assertNull(backend.updateBlacklist(owned, emptySet()))
        assertEquals(emptyList<String?>(), backend.writes)

        backend.read = "nfc,rotate,volume"
        assertEquals(emptySet<String>(), backend.updateBlacklist(owned, emptySet())?.ownedSlots)
        assertEquals(listOf("nfc,rotate"), backend.writes)
    }

    @Test fun successfulReadOfUnsetSettingAllowsFirstHideAndLastRelease() {
        val backend = Backend("")
        val owned = setOf("alarm")
        assertEquals(owned, backend.updateBlacklist(emptySet(), owned)?.ownedSlots)
        backend.read = "alarm"
        assertEquals(emptySet<String>(), backend.updateBlacklist(owned, emptySet())?.ownedSlots)
        assertEquals(listOf("alarm", null), backend.writes)
    }

    @Test fun failedWriteDoesNotReportAnOwnershipChange() {
        val backend = Backend("nfc,volume", writable = false)
        assertNull(backend.updateBlacklist(setOf("volume"), emptySet()))
    }

    @Test fun settingsCommandSeparatesUnsetValuesFromFailureAndDiagnostics() {
        assertEquals("nfc,rotate", parseBlacklistRead(0, "nfc,rotate\n"))
        assertEquals("", parseBlacklistRead(0, "null\n"))
        assertEquals("", parseBlacklistRead(0, "\n"))
        assertNull(parseBlacklistRead(1, "null\n"))
        assertNull(parseBlacklistRead(0, ""))
        assertNull(parseBlacklistRead(0, "Permission denied\n"))
    }
}
