package ca.saboor.larpdot.media

import ca.saboor.larpdot.media.MediaPlaybackState.RawQueueItem
import org.junit.Assert.assertEquals
import org.junit.Test

class UpNextLookupTest {
    @Test fun unknownIdStopsAtTheFirstStrictMatchAndItsSuccessor() {
        val queue = object : AbstractList<RawQueueItem>() {
            override val size = 1_000
            override fun get(index: Int): RawQueueItem {
                check(index <= 2) { "Looked past the next item at $index" }
                return RawQueueItem(index.toLong(), "Item $index", mediaId = "id$index")
            }
        }
        assertEquals(2, MediaPlaybackState.resolveUpNextIndex(queue, -1L, "Item 1"))
    }

    @Test fun equalDistancePrefersTheLaterMatchAndStrictIdentityWinsOverTitle() {
        val queue = List(12) { i ->
            when (i) {
                2, 8 -> RawQueueItem(i.toLong(), "Title", "Artist")
                6 -> RawQueueItem(i.toLong(), "Title", "Other")
                else -> RawQueueItem(i.toLong(), "Item $i")
            }
        }
        assertEquals(9, MediaPlaybackState.resolveUpNextIndex(queue, 5L, "Title", "Artist"))
        assertEquals(7, MediaPlaybackState.resolveUpNextIndex(queue, 5L, "Title", "Missing"))
        assertEquals(3, MediaPlaybackState.resolveUpNextIndex(queue, 4L, "Title", "Artist"))
    }

    @Test fun duplicateQueueIdsUseMetadataAndRepeatedMediaIdsAreNotIdentifiers() {
        val queue = List(20) { RawQueueItem(0L, "Item $it", mediaId = "constant") }
        assertEquals(4, MediaPlaybackState.resolveUpNextIndex(queue, 0L, "Item 3", currentMediaId = "constant"))
        assertEquals(null, MediaPlaybackState.resolveUpNextIndex(queue, 0L, null))
    }
}
