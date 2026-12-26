package ca.saboor.larpdot.media

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpNextArtworkTest {
    private fun artwork(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.CYAN)
        val bytes = ByteArrayOutputStream()
        check(bitmap.compress(format, 95, bytes))
        bitmap.recycle()
        return bytes.toByteArray()
    }

    @Test fun samplesLargeCoversFromANonSeekableStream() {
        val data = artwork(4096, 2048, Bitmap.CompressFormat.JPEG)
        val source = object : FilterInputStream(ByteArrayInputStream(data)) {
            override fun markSupported() = false
            override fun reset(): Unit = error("The source cannot rewind")
        }
        val result = checkNotNull(source.use(MediaPlaybackState::decodeUpNextThumbnail))
        assertEquals(160, result.width)
        assertEquals(80, result.height)
    }

    @Test fun keepsOriginalProportionsWhenSamplingRoundsToWholePixels() {
        val data = artwork(39, 1025, Bitmap.CompressFormat.PNG)
        val result = checkNotNull(MediaPlaybackState.decodeUpNextThumbnail(data.inputStream()))
        assertEquals(6, result.width)
        assertEquals(160, result.height)
        assertEquals(Color.CYAN, result.getPixel(3, 80))
    }

    @Test fun leavesSmallArtworkAloneAndRejectsInvalidImages() {
        val data = artwork(121, 57, Bitmap.CompressFormat.PNG)
        val result = checkNotNull(MediaPlaybackState.decodeUpNextThumbnail(data.inputStream()))
        assertEquals(121, result.width)
        assertEquals(57, result.height)
        assertEquals(Color.CYAN, result.getPixel(0, 0))
        assertNull(MediaPlaybackState.decodeUpNextThumbnail(byteArrayOf(1, 2, 3).inputStream()))
    }

    @Test fun excessiveMetadataDoesNotCrashWhenTheHeaderCannotRewind() {
        val jpeg = artwork(12, 8, Bitmap.CompressFormat.JPEG)
        val bytes = ByteArrayOutputStream()
        bytes.write(jpeg, 0, 2)
        // JPEG comment segments ahead of the dimensions.
        val comment = ByteArray(65_533)
        repeat(17) {
            bytes.write(byteArrayOf(-1, -2, -1, -1))
            bytes.write(comment)
        }
        bytes.write(jpeg, 2, jpeg.size - 2)
        assertNull(MediaPlaybackState.decodeUpNextThumbnail(bytes.toByteArray().inputStream()))
    }
}
