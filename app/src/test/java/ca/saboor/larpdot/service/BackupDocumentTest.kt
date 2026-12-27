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

    @Test fun damagedReplacementListsCannotClearOrPartiallyReplaceExistingChoices() {
        for (field in listOf("blacklistedPackages", "mutedNotificationChannels")) {
            val valid = if (field == "blacklistedPackages") "com.example" else "com.example|work"
            for (value in listOf(
                "false", "123", "{}", "[null]", """["$valid",{}]""", """["$valid",true]""",
                """["$valid",42]""", """["$valid","  "]""", "\"[broken\"", "\"not a list\"",
            )) {
                val document = """{"tintIslandOutline":false,"$field":$value}"""
                assertNull(document, IslandConfigurationBackup.fromJson(document))
            }
            assertNull(IslandConfigurationBackup.fromJson("""{"$field":["$valid"],"$field":[]}"""))
        }
        for (badKey in listOf("missing", "|work", "app|", "app|  ", "bad package|news")) {
            val document = """{"mutedNotificationChannels":["mail|work","$badKey"]}"""
            assertNull(document, IslandConfigurationBackup.fromJson(document))
        }
    }

    @Test fun repeatedCollectionsAreRejectedEvenIfTheFirstIsNull() {
        for ((key, value) in mapOf(
            "blacklistedPackages" to "[]",
            "mutedNotificationChannels" to "[]",
            "customIslands" to """{"islands":[]}""",
            "cutoutProfiles" to """{"1080x2400":{"x":0}}""",
        )) {
            val document = """{"$key":null,"$key":$value}"""
            assertNull(document, IslandConfigurationBackup.fromJson(document))
        }
        val repeated = """{"customIslands":{"islands":[{"id":"one"}]},"customIslands":{"islands":[]}}"""
        assertNull(IslandConfigurationBackup.fromJson(repeated))
    }

    @Test fun explicitClearsOmissionsAndLegacyReplacementListsStayDistinct() {
        val clear = IslandConfigurationBackup.fromJson(
            """{"blacklistedPackages":[],"mutedNotificationChannels":null}""",
        )!!
        assertEquals(emptySet<String>(), clear.blacklistedPackages)
        assertNull(clear.mutedNotificationChannels)
        val legacy = IslandConfigurationBackup.fromJson(
            """{"blacklistedPackages":"android, com.example","mutedNotificationChannels":"mail|work, chat|family"}""",
        )!!
        assertEquals(setOf("android", "com.example"), legacy.blacklistedPackages)
        assertEquals(setOf("mail|work", "chat|family"), legacy.mutedNotificationChannels)
        val channels = IslandConfigurationBackup.fromJson(
            """{"mutedNotificationChannels":"[\"mail|work,personal|alerts\"]"}""",
        )!!
        assertNull(channels.blacklistedPackages)
        assertEquals(setOf("mail|work,personal|alerts"), channels.mutedNotificationChannels)
    }
}
