package ca.saboor.larpdot.service

import java.io.IOException
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomIslandCatalogClientTest {
    @Test
    fun readPagesAcrossChunkBoundariesAndRejectAnIncompleteDocument() {
        val code = "LARPDOT1:" + "aBc-".repeat(4096)
        val json = """{"items":[{"name":"Café","slug":"cafe","shareCode":"$code"}]}"""
        val chunks = object : StringReader(json) {
            override fun read(buffer: CharArray, offset: Int, length: Int) =
                super.read(buffer, offset, minOf(7, length))
        }
        val item = checkNotNull(CustomIslandCatalogClient.parseCatalogPage(chunks)).items.single()
        assertEquals("Café", item.name)
        assertEquals(code, item.shareCode)
        assertNull(CustomIslandCatalogClient.parseCatalogPage(json.dropLast(1).reader()))
        assertNull(CustomIslandCatalogClient.parseCatalogPage((json + "{}").reader()))
    }

    @Test
    fun transportErrorsAreNotReportedAsMalformedPages() {
        val reader = object : StringReader("") {
            override fun read(buffer: CharArray, offset: Int, length: Int): Int = throw IOException("offline")
        }
        val error = assertThrows(IOException::class.java) { CustomIslandCatalogClient.parseCatalogPage(reader) }
        assertEquals("offline", error.message)
    }

    @Test
    fun publicLinkKeepsTheSlugInOnePathSegment() {
        assertEquals(
            "https://larpdot.luminescent.dev/presets/Caf%C3%A9%20%2F%20A%2BB%3Fx%23y",
            CustomIslandCatalogClient.buildPresetWebUrl("Café / A+B?x#y"),
        )
    }

    @Test
    fun parsesCatalogPageAndSkipsIncompleteEntries() {
        val json = """
            {
              "page": 1,
              "perPage": 12,
              "total": 25,
              "items": [
                {
                  "id": 1,
                  "slug": "spotify-pill-a1b2c3",
                  "name": "Spotify Pill",
                  "author": "sab",
                  "description": "Compact album art and waveform",
                  "isBundle": false,
                  "appPackage": "com.spotify.music",
                  "appName": "Spotify",
                  "islandCount": 1,
                  "visibility": "CONDITIONAL",
                  "condition": "NOTIFICATION",
                  "shareCode": "LARPDOT1:abc123",
                  "copies": 42
                },
                {
                  "id": 2,
                  "slug": "transit-bundle-d4e5f6",
                  "name": "Transit Pack",
                  "author": "",
                  "description": "Walk & bus stop pills",
                  "isBundle": true,
                  "appPackage": "com.thetransitapp.droid",
                  "appName": "Transit",
                  "islandCount": 3,
                  "visibility": "MIXED",
                  "condition": null,
                  "shareCode": "LARPDOT1:xyz789",
                  "copies": 9
                },
                {
                  "id": 3,
                  "slug": "",
                  "name": "Broken",
                  "shareCode": ""
                }
              ]
            }
        """.trimIndent()

        val page = CustomIslandCatalogClient.parseCatalogPage(json)
        assertNotNull(page)
        assertEquals(1, page!!.page)
        assertEquals(12, page.perPage)
        assertEquals(25, page.total)
        assertTrue(page.hasMore)
        assertFalse(page.copy(page = Int.MAX_VALUE).hasMore)
        assertEquals(2, page.items.size)

        val first = page.items[0]
        assertEquals("Spotify Pill", first.name)
        assertEquals("sab", first.author)
        assertFalse(first.isBundle)
        assertEquals(42, first.copies)

        val second = page.items[1]
        assertEquals("Community", second.author)
        assertTrue(second.isBundle)
        assertEquals(3, second.islandCount)
        assertNull(second.condition)
    }

    @Test
    fun keepsOneUsableCardPerSlugAndUsesServerPaginationAfterFiltering() {
        val page = CustomIslandCatalogClient.parseCatalogPage("""
            {"page":1,"perPage":3,"total":4,"items":[
                {"slug":"city","name":"Incomplete"},
                {"slug":"city","name":"First","shareCode":"one"},
                {"slug":" city ","name":"Duplicate","shareCode":"two"}
            ]}
        """)!!
        assertEquals(listOf("First"), page.items.map { it.name })
        assertTrue(page.hasMore)

        val empty = CustomIslandCatalogClient.parseCatalogPage(
            """{"page":1,"perPage":1,"total":2,"items":[{}]}""",
        )!!
        assertTrue(empty.items.isEmpty())
        assertTrue(empty.hasMore)
    }

    @Test
    fun compactAndFullCatalogResponsesProvideTheSameImport() {
        val fields = """
            "slug":"maps","name":"Maps","shareCode":"LARPDOT1:maps"
        """
        val compact = CustomIslandCatalogClient.parseCatalogPage("""{"items":[{$fields}]}""")
        val full = CustomIslandCatalogClient.parseCatalogPage(
            """{"items":[{$fields,"payload":{"name":"Maps"}}]}""",
        )
        assertEquals("LARPDOT1:maps", compact?.items?.single()?.shareCode)
        assertEquals(compact, full)
    }

    @Test
    fun generalLayoutsCanBeFilteredBeforePagination() {
        val url = CustomIslandCatalogClient.buildCatalogApiUrl(
            search = "rain & sun",
            kind = CatalogFilterKind.SINGLE,
            sort = CatalogSortOption.NAME,
            page = 2,
            generalOnly = true,
        )
        assertEquals(
            "search=rain%20%26%20sun&kind=single&app=__general__&sortBy=name&sortOrder=asc&page=2&perPage=20&compact=1",
            url.substringAfter('?'),
        )
        assertFalse(CustomIslandCatalogClient.buildCatalogApiUrl().contains("app="))
    }

    @Test
    fun buildsApiAndSubmitUrlsSafely() {
        val apiUrl = CustomIslandCatalogClient.buildCatalogApiUrl(
            search = "google maps",
            kind = CatalogFilterKind.BUNDLE,
            sort = CatalogSortOption.NEWEST,
            page = 2,
            perPage = 24,
        )
        assertEquals(
            "https://larpdot.luminescent.dev/api/presets?search=google%20maps&kind=bundle&sortBy=createdAt&sortOrder=desc&page=2&perPage=24&compact=1",
            apiUrl,
        )

        val submitUrl = CustomIslandCatalogClient.buildWebSubmitUrl("LARPDOT1:abc_123")
        assertEquals(
            "https://larpdot.luminescent.dev/presets/submit?code=LARPDOT1%3Aabc_123",
            submitUrl,
        )

        val hugeCode = "LARPDOT1:" + "a".repeat(7000)
        assertEquals(
            "https://larpdot.luminescent.dev/presets/submit",
            CustomIslandCatalogClient.buildWebSubmitUrl(hugeCode),
        )
    }
}
