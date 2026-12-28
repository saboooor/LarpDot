package ca.saboor.larpdot.service

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPickerTest {
    private val pm = InstrumentationRegistry.getInstrumentation().targetContext.packageManager

    private fun entry(pkg: String, label: () -> String) = object : ResolveInfo() {
        init {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                applicationInfo = ApplicationInfo().apply { flags = ApplicationInfo.FLAG_SYSTEM }
            }
        }

        override fun loadLabel(pm: PackageManager): CharSequence = label()
    }

    @Test fun missingActivitiesAndUnavailableLabelsDoNotDiscardOtherApps() {
        val apps = pm.appPickerEntries {
            listOf(
                entry("example.ok") { "Alpha" },
                ResolveInfo(),
                entry("example.removed") { throw SecurityException("Package unavailable") },
                entry("example.blank") { "  " },
            )
        }
        assertEquals(listOf("Alpha", "example.blank", "example.removed"), apps.map { it.label })
        assertTrue(apps.first().isSystemApp)
    }

    @Test fun readsOneLabelPerVisiblePackageBeforeSorting() {
        var reads = 0
        fun counted(pkg: String, name: String) = entry(pkg) {
            reads++
            name
        }
        val apps = pm.appPickerEntries {
            listOf(counted("one", "Zebra"), counted("one", "Alias"), counted("two", "ant"))
        }
        assertEquals(listOf("two", "one"), apps.map { it.packageName })
        assertEquals(2, reads)
    }

    @Test fun blacklistSkipsOwnActivityAndRetainsSavedPackagesWithoutLaunchers() {
        val apps = pm.appPickerEntries(listOf("own", "example.missing", "example.present"), excludePackage = "own") {
            listOf(entry("own") { "Self" }, entry("example.present") { "Alpha" })
        }
        assertEquals(listOf("example.present", "example.missing"), apps.map { it.packageName })
    }

    @Test fun blockedOrSelectedPackagesStayAvailableWhenLauncherQueryFails() {
        val missing = "example.uninstalled"
        val apps = pm.appPickerEntries(listOf("own", missing, "", missing), excludePackage = "own") {
            throw SecurityException("Launcher access denied")
        }
        assertEquals(listOf(AppPickerEntry(missing, missing, false)), apps)
    }
}
