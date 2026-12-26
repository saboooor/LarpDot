package ca.saboor.larpdot.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupDocumentTest {
    @Test fun sharedIslandsAndBundlesCannotResetAppSettings() {
        val preset = CustomIslandPreset(name = "Example", island = CustomIsland("one", "Example"))
        val bundle = CustomIslandPresetBundle(name = "Examples", presets = listOf(preset))
        for (document in listOf(
            CustomIslandPresetCodec.toShareJson(preset),
            CustomIslandPresetCodec.toBundleShareJson(bundle),
            """{"version":2}""",
            """{"version":1,"settings":{"waveformBarSpacing":3}}""",
        )) {
            assertNull(IslandConfigurationBackup.fromJson(document))
        }
    }

    @Test fun malformedOrAmbiguousIslandSectionsCannotPartiallyReplaceACollection() {
        for (section in listOf(
            """{"islands":[{"id":"one","components":[{"kind":"TEXT"},{"kind":"UNKNOWN"}]}]}""",
            """{"islands":[{"id":"one","components":{}}]}""",
            """{"islands":[{"id":false}]}""",
            """{}""",
            """{"islands":[{"id":"one"},{}]}""",
            """{"islands":[{"id":"same"},{"id":"same"}]}""",
        )) {
            assertNull(IslandConfigurationBackup.fromJson(
                """{"version":2,"tintIslandOutline":false,"customIslands":$section}""",
            ))
        }
        assertNotNull(IslandConfigurationBackup.fromJson("""{"customIslands":{"islands":[]}}"""))
        assertNotNull(IslandConfigurationBackup.fromJson(
            """{"customIslands":{"islands":[{"id":"old"},{"id":"two","components":[{"kind":"TEXT"}]}]}}""",
        ))
    }

    @Test fun partialLegacyDocumentsStillRecognizeRealSettings() {
        for (prefix in listOf("", "\"version\":1,", "\"version\":2,", "\"version\":4,")) {
            assertEquals(false, IslandConfigurationBackup.fromJson(
                """{${prefix}"tintIslandOutline":false}""",
            )?.tintIslandOutline)
        }
    }
}
