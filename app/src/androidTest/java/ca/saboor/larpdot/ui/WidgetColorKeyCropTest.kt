package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.filters.SdkSuppress
import ca.saboor.larpdot.service.CustomIslandWidgetView
import ca.saboor.larpdot.service.WidgetColorKey
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 33)
class WidgetColorKeyCropTest {
    @get:Rule val compose = createComposeRule()

    @Test fun boundsDiscardKeyedMarginsAndPreserveTranslucentContent() {
        val bitmap = Bitmap.createBitmap(7, 5, Bitmap.Config.ARGB_8888)
        try {
            val key = WidgetColorKey(0x112233, 10)
            bitmap.eraseColor(0xff112233.toInt())
            val row = IntArray(bitmap.width)
            bitmap.setPixel(0, 0, Color.TRANSPARENT)
            bitmap.setPixel(6, 4, 0xff202233.toInt())
            assertEquals(IntRect.Zero, keyedWidgetBounds(bitmap, key, row))
            bitmap.setPixel(1, 3, 0x08ffffff)
            bitmap.setPixel(4, 1, Color.WHITE)
            assertEquals(IntRect(1, 1, 5, 4), keyedWidgetBounds(bitmap, key, row))
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun croppedWidgetRetainsProviderSizeAndClickTargetAndRespondsToUpdates() {
        val key = WidgetColorKey(0, 0)
        lateinit var host: CustomIslandWidgetView
        lateinit var button: View
        var clicked = false
        compose.setContent {
            val crop = requireNotNull(rememberWidgetCrop(key))
            Box(Modifier.testTag("viewport")) {
                AndroidView(factory = { context ->
                    CustomIslandWidgetView(context).apply {
                        host = this
                        interactive = true
                        setPadding(0, 0, 0, 0)
                        setBackgroundColor(Color.BLACK)
                        button = View(context).apply {
                            setBackgroundColor(Color.WHITE)
                            setOnClickListener { clicked = true }
                        }
                        addView(button, FrameLayout.LayoutParams(44, 32).apply { leftMargin = 23; topMargin = 18 })
                    }
                }, modifier = crop.viewport(Modifier.size(120.dp, 80.dp)),
                    update = { it.setColorKey(key, crop) },
                    onRelease = { it.setColorKey(null, null) })
            }
        }
        val viewport = compose.onNodeWithTag("viewport")
        fun width() = viewport.fetchSemanticsNode().size.width
        compose.waitUntil(5_000) { width() == 44 }
        assertEquals(32, viewport.fetchSemanticsNode().size.height)
        viewport.performTouchInput { click(center) }
        compose.runOnIdle {
            assertTrue(clicked)
            assertTrue(host.width > 44 && host.height > 32)
            button.layoutParams = (button.layoutParams as FrameLayout.LayoutParams).apply { width = 51 }
            button.setBackgroundColor(Color.YELLOW)
        }
        compose.waitUntil(5_000) { width() == 51 }
        compose.runOnIdle { button.setBackgroundColor(Color.BLACK) }
        compose.waitUntil(5_000) { width() == 0 }
        compose.runOnIdle { button.setBackgroundColor(Color.WHITE) }
        compose.waitUntil(5_000) { width() == 51 }
    }
}
