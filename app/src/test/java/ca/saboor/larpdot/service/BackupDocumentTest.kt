package ca.saboor.larpdot.service

import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupDocumentTest {
    @Test fun duplicateSettingsNeverSilentlyChooseAValue() {
        for (fields in listOf(
            """"tintIslandOutline":true,"tintIslandOutline":false""",
            """"cutoutOffsetX":0,"cutoutOffsetX":null""",
            """"appBlacklistEnabled":null,"appBlacklistEnabled":true""",
            """"islandOutlineMode":"OFF","islandOutlineMode":"ALWAYS"""",
        )) {
            val document = """{"waveformBarSpacing":3,$fields}"""
            assertNull(document, IslandConfigurationBackup.fromJson(document))
        }
    }

    @Test fun aContainerCannotMasqueradeAsAScalarSetting() {
        for (key in listOf("tintIslandOutline", "musicPauseTimeoutSeconds", "hapticMode")) {
            for (value in listOf("{}", "[false]")) {
                val document = """{"$key":$value}"""
                assertNull(document, IslandConfigurationBackup.fromJson(document))
                val partial = """{"waveformBarSpacing":3,"$key":$value}"""
                assertNull(partial, IslandConfigurationBackup.fromJson(partial))
            }
        }
        val extended = """{"tintIslandOutline":"false","future":{"tintIslandOutline":true,"values":[3]}}"""
        assertEquals(false, IslandConfigurationBackup.fromJson(extended)?.tintIslandOutline)
    }

    @Test fun escapedControlCharactersStayValidJsonAcrossExports() {
        val ids = setOf("line\nbreak", "left\tright", "slash\\and\"quote", "a\u0001b")
        val json = IslandConfigurationBackup.toJson(IslandBackupConfig(activityCollapseRightWingIds = ids))
        assertEquals(ids, IslandConfigurationBackup.fromJson(json)?.activityCollapseRightWingIds)
    }

    @Test fun duplicateIslandFieldsCannotReplaceSavedLayoutsWithAnEmptyList() {
        for (section in listOf(
            """{"islands":[{"id":"one"}],"islands":[]}""",
            """{"islands":[{"id":"one","components":[{"kind":"TEXT"}],"components":[]}]}""",
            """{"islands":[{"id":"one","components":[{"kind":"TEXT","id":"x","id":"y"}]}]}""",
        )) {
            for (value in listOf(section, JsonPrimitive(section).toString())) {
                val document = """{"customIslands":$value}"""
                assertNull(document, IslandConfigurationBackup.fromJson(document))
            }
        }
    }

    @Test fun restorePreservesComponentAndPageIdentity() {
        fun layout(fields: String) = IslandConfigurationBackup.fromJson(
            """{"customIslands":{"islands":[{"id":"one",$fields}]}}""",
        )
        for (bad in listOf(
            """"pages":["two","two"]""",
            """"pages":[false]""",
            """"pages":["two"],"components":[{"kind":"TEXT","page":"missing"}]""",
            """"components":[{"kind":"TEXT","id":1}]""",
            """"components":[{"kind":"TEXT","id":"x"},{"kind":"TEXT","id":"x"}]""",
        )) {
            assertNull(bad, layout(bad))
        }
        // Older backups can lack component IDs. The local decoder generates them on import.
        assertNotNull(layout(""""pages":["two"],"components":[{"kind":"TEXT"},{"kind":"TEXT","page":"two"}]"""))
    }

    @Test fun restoreCannotSilentlyDropTheActiveIslandSelection() {
        for (bad in listOf(
            """"activeIds":"one"""",
            """"activeIds":["one",false]""",
            """"activeIds":["missing"]""",
            """"swipeDown":"missing"""",
        )) {
            val document = """{"customIslands":{"islands":[{"id":"one"}],$bad}}"""
            assertNull(document, IslandConfigurationBackup.fromJson(document))
        }
    }

    @Test fun pagedLayoutsAndCampfireRoundTripInBothBackupFormats() {
        val component = CustomIslandComponent(kind = CustomComponentKind.TEXT, text = "Next stop", pageId = "detail")
        val island = CustomIsland("one", extraPages = listOf("detail"), components = listOf(component))
        val settings = CustomIslandSettings(listOf(island), activeIds = setOf("one")).withDefaultCampfire()
        val json = CustomIslandJsonCodec.encodeSettings(settings).toString()
        for (document in listOf(
            IslandConfigurationBackup.toJson(IslandBackupConfig(customIslandsJson = json)),
            """{"customIslands":${JsonPrimitive(json)}}""",
        )) {
            val restored = checkNotNull(IslandConfigurationBackup.fromJson(document)?.customIslandsJson)
            assertEquals(settings, CustomIslandJsonCodec.decodeSettings(restored))
        }
    }

    @Test fun damagedDisplayProfilesCannotReplaceAllSavedPositions() {
        val valid = """{"enabled":true,"x":12,"y":-2,"d":25}"""
        for (bad in listOf(
            "null", "[]", "false", "{}", """{"x":"bad"}""", """{"y":1e100}""",
            """{"enabled":[],"d":24}""", """{"d":null}""", """{"x":1,"x":3}""",
            """{"contentAlignment":"UNKNOWN"}""",
        )) {
            val document = """{"cutoutProfiles":{"1080x2400":$valid,"2208x1840":$bad}}"""
            assertNull(document, IslandConfigurationBackup.fromJson(document))
        }
        for (profiles in listOf(
            """{"1080x2400":$valid,"1080x2400":{"x":3}}""",
            """{"1080x2400":$valid," ":$valid}""",
            "[]", "true", "\"not-json\"", JsonPrimitive("""{"1080x2400":$valid} {}""").toString(),
        )) {
            assertNull(IslandConfigurationBackup.fromJson("""{"cutoutProfiles":$profiles}"""))
        }
    }

    @Test fun partialAndLegacyDisplayProfilesAreStillReadable() {
        val profiles = """{"1080x2400":{"enabled":true,"x":-2},"2208x1840":{"d":24,"futureSetting":true}}"""
        val expected = mapOf(
            "1080x2400" to OverlayPreferences.CutoutConfig(isManualEnabled = true, offsetX = -2f),
            "2208x1840" to OverlayPreferences.CutoutConfig(customDiameterDp = 24f),
        )
        for (value in listOf(profiles, JsonPrimitive(profiles).toString())) {
            assertEquals(expected, IslandConfigurationBackup.fromJson("""{"cutoutProfiles":$value}""")?.cutoutProfiles)
        }
        for (empty in listOf("{}", "null")) {
            val document = """{"cutoutProfiles":$empty,"cutoutManualEnabled":true}"""
            val config = checkNotNull(IslandConfigurationBackup.fromJson(document))
            assertNull(config.cutoutProfiles)
            assertEquals(true, config.cutoutManualEnabled)
        }
    }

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
