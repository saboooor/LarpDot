package ca.saboor.larpdot.service

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@SdkSuppress(minSdkVersion = 30)
class IslandBackdropLuminanceTest {
    @Test fun readsOnlyTheRequestedPerimeterPixelsFromAHardwareBitmap() {
        val bounds = Rect(22f, 14f, 107f, 44f)
        val points = computePerimeterSamplePoints(bounds, emptyList(), 130, 64) + listOf(0 to 0, 129 to 63)
        val expected = IntArray(points.size) { i -> Color.rgb(i * 5, i, 255 - i) }
        val pixels = Bitmap.createBitmap(130, 64, Bitmap.Config.ARGB_8888)
        points.forEachIndexed { i, (x, y) -> pixels.setPixel(x, y, expected[i]) }
        val source = checkNotNull(pixels.copy(Bitmap.Config.HARDWARE, false))
        pixels.recycle()
        try {
            assertArrayEquals(expected, readOutlinePixels(source, points))
            assertTrue(readOutlinePixels(source, emptyList()).isEmpty())
        } finally {
            source.recycle()
        }
    }
}
