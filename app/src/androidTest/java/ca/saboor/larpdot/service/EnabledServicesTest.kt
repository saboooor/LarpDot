package ca.saboor.larpdot.service

import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EnabledServicesTest {
    private val listener = ComponentName("ca.saboor.larpdot", "ca.saboor.larpdot.service.NotificationAccessService")
    private val accessibility = ComponentName("ca.saboor.larpdot", "ca.saboor.larpdot.service.DotAccessibilityService")

    @Test fun requiresTheExactPackageAndService() {
        assertFalse(containsServiceComponent(null, listener))
        assertFalse(containsServiceComponent("", listener))
        assertFalse(containsServiceComponent("ca.saboor.larpdot.fixture/.Inert", listener))
        assertFalse(containsServiceComponent("invalid:ca.saboor.larpdot/.Other", listener))
        assertFalse(containsServiceComponent("ca.saboor.larpdot/.service.dotaccessibilityservice", accessibility))
    }

    @Test fun recognizesFullAndShortNamesAmongOtherServices() {
        val entries = "other/.First::${accessibility.flattenToShortString()}:bad:${listener.flattenToString()}"
        assertTrue(containsServiceComponent(entries, accessibility))
        assertTrue(containsServiceComponent(entries, listener))
        assertTrue(containsServiceComponent(accessibility.flattenToString(), accessibility))
        assertTrue(containsServiceComponent(listener.flattenToShortString(), listener))
    }
}
