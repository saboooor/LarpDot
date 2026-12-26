package ca.saboor.larpdot.service

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class RecentNotificationsTest {
    private fun post(key: String, time: Long) =
        CustomNotification(key, "app", "channel", "Title", "Text", time, emptyList())

    @Test fun repeatedKeysKeepTheMostRecentFortyInStableTimeOrder() {
        val random = Random(51)
        var actual = emptyList<CustomNotification>()
        var expected = actual
        repeat(2_000) { index ->
            val item = post("key-${random.nextInt(60)}", random.nextLong(16)).copy(text = "Update $index")
            expected = (expected.filterNot { it.key == item.key } + item)
                .sortedByDescending { it.postedAt }.take(40)
            actual = actual.withRecentNotification(item)
            assertEquals(expected, actual)
        }
    }

    @Test fun unchangedAndTooOldPostsReuseTheListWithoutLosingTieOrder() {
        val full = List(40) { post("key-$it", 40L - it) }
        assertSame(full, full.withRecentNotification(full[10]))
        assertSame(full, full.withRecentNotification(post("outside", 1L)))
        val tied = listOf(post("first", 1L), post("second", 1L))
        assertEquals(tied.reversed(), tied.withRecentNotification(tied.first()))
        assertEquals("key-0", full.withRecentNotification(post("key-0", 0)).last().key)
    }

    @Test fun thePickerKeepsLabelsButDropsArtworkAndInteractiveContent() {
        val item = post("key", 1L).copy(
            artwork = CustomNotificationArtwork(null, null, null),
            hasCustomContent = true,
            actionLabels = listOf("Reply"),
        )
        val result = emptyList<CustomNotification>().withRecentNotification(item).single()
        assertNull(result.artwork)
        assertTrue(result.hasCustomContent)
        assertEquals(listOf("Reply"), result.actionLabels)
    }
}
