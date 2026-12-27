package ca.saboor.larpdot.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.ui.screens.copyTextToClipboard
import ca.saboor.larpdot.ui.screens.openWebCatalogSubmit
import ca.saboor.larpdot.ui.screens.readTextFromClipboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardAccessTest {
    private fun unavailableClipboard(denied: Boolean, launches: MutableList<Intent> = mutableListOf()) =
        object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun getSystemService(name: String): Any? {
                if (name != CLIPBOARD_SERVICE) return super.getSystemService(name)
                if (denied) throw SecurityException("Clipboard restricted")
                return null
            }

            override fun startActivity(intent: Intent) {
                launches.add(intent)
            }
        }

    @Test fun missingServiceCannotReportCopySuccess() {
        val context = unavailableClipboard(denied = false)
        assertFalse(copyTextToClipboard(context, "Backup", "{}"))
        assertNull(readTextFromClipboard(context))
    }

    @Test fun deniedClipboardDoesNotCrashCopyOrPaste() {
        val context = unavailableClipboard(denied = true)
        assertFalse(copyTextToClipboard(context, "Code", "example"))
        assertNull(readTextFromClipboard(context))
    }

    @Test fun withoutClipboardOnlyOpenTheCatalogIfTheUrlCarriesTheCode() {
        val launches = mutableListOf<Intent>()
        val context = unavailableClipboard(denied = true, launches = launches)
        val code = "LARPDOT1:example"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            openWebCatalogSubmit(context, "Small", code)
            openWebCatalogSubmit(context, "Large", code + "a".repeat(7000))
        }
        assertEquals(code, launches.single().data?.getQueryParameter("code"))
    }
}
