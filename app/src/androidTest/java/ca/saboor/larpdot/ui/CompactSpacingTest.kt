package ca.saboor.larpdot.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as Pixel
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.overlay.CompactIslandContent
import ca.saboor.larpdot.ui.overlay.CompactIslandOverlay
import ca.saboor.larpdot.ui.overlay.IslandCandidate
import ca.saboor.larpdot.ui.overlay.IslandElementAnchor
import ca.saboor.larpdot.ui.overlay.IslandSlot
import ca.saboor.larpdot.ui.overlay.IslandStack
import ca.saboor.larpdot.ui.overlay.IslandType
import ca.saboor.larpdot.ui.overlay.LocalLockedIslandSources
import ca.saboor.larpdot.ui.overlay.elementMotionContainer
import ca.saboor.larpdot.ui.overlay.rememberIslandElementMotion
import ca.saboor.larpdot.ui.overlay.rememberIslandPresentations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CompactSpacingTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val d = context.resources.displayMetrics.density
    private val camera = CutoutInfo(context.resources.displayMetrics.widthPixels / 2f, 24f * d, 14f * d, true)

    @Test fun microphoneAndWideNotificationMarkStayInsideRoundedEdges() {
        val bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawText("T3", 9f, 120f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                isFakeBoldText = true
                textSize = 104f
                textScaleX = 1.15f
                color = Pixel.WHITE
            })
        }
        val notification = CustomNotification(
            "logo", context.packageName, "updates", "", "", 1L, emptyList(), smallIcon = Icon.createWithBitmap(bitmap),
        )
        val sources = CustomIslandSources(MediaTrackInfo(), null, notification, null, notification.packageName)
        val mic = NotificationActivityInfo(
            "mic", context.packageName, "Recorder", "Voice recording", "", NotificationActivityKind.TIMER,
            null, null, false, null, false, 1L, null, emptyList(),
        )
        val logo = CustomIsland("logo", left = CustomIslandSlot(image = CustomIslandImage.NOTIFICATION_ICON, width = 24, height = 24))
        val recorder = IslandCandidate(mic.key, 2, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = mic.key))
        val notice = IslandCandidate(logo.id, 1, IslandSlot(IslandType.CUSTOM, customIslandId = logo.id))
        var reversed by mutableStateOf(false)
        lateinit var main: Rect
        lateinit var dot: Rect
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val stack = IslandStack(if (reversed) listOf(notice, recorder) else listOf(recorder, notice))
            MaterialTheme {
                CompositionLocalProvider(LocalLockedIslandSources provides sources) {
                    Box(Modifier.fillMaxWidth().height(60.dp).background(Color(0xFF958765))) {
                        key(reversed) {
                            CompactIslandOverlay(
                                cutoutInfo = camera, mediaInfo = sources.media, visibleStack = stack,
                                eligibleActivities = listOf(mic), notificationActivity = mic, customIslands = listOf(logo),
                                onExpand = { _, _, _ -> }, onExitStateChanged = {}, preview = true,
                                onCompactFrameChanged = { main = it.bounds },
                                onSecondaryFrameChanged = { _, frame -> dot = frame.bounds },
                            )
                        }
                    }
                }
            }
        }
        for (swap in listOf(false, true)) {
            compose.runOnIdle { reversed = swap }
            compose.mainClock.advanceTimeBy(1300)
            val micBounds = compose.onNodeWithContentDescription(mic.appName, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val logoBounds = compose.onNodeWithContentDescription(CustomIslandImage.NOTIFICATION_ICON.label, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            val primary = if (swap) logoBounds else micBounds
            val secondary = if (swap) micBounds else logoBounds
            assertEquals(6f * d, primary.left - main.left, 1f)
            assertEquals(6f * d, primary.top - main.top, 1f)
            assertEquals(dot.center.x, secondary.center.x, 1f)
            assertTrue(secondary.left - dot.left >= 4.5f * d)
            assertTrue(logoBounds.width > logoBounds.height)
        }
    }

    @Test fun circularImagesMatchEachOtherAndKeepTheAdjacentSquareIconSmaller() {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.GREEN) }
        val caller = NotificationActivityInfo(
            "call", context.packageName, "Dialer", "Caller", "", NotificationActivityKind.CALL,
            null, null, false, null, false, 1L, null, emptyList(), callerAvatar = bitmap,
        )
        val cover = CustomIsland(
            id = "cover", left = CustomIslandSlot(image = CustomIslandImage.ALBUM_ART, width = 24, height = 24),
            right = CustomIslandSlot(icon = CustomIslandIcon.MIC, width = 24, height = 24),
        )
        val sources = CustomIslandSources(MediaTrackInfo(title = "Track", albumArt = bitmap), null, null, null, null)
        val call = IslandCandidate("call", 2, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = caller.key))
        val custom = IslandCandidate("cover", 1, IslandSlot(IslandType.CUSTOM, customIslandId = cover.id))
        var primary by mutableStateOf(true)
        lateinit var main: Rect
        lateinit var dot: Rect
        val old = OverlayPreferences.getSmallerBubblesMode(context)
        compose.mainClock.autoAdvance = false
        try {
            OverlayPreferences.setSmallerBubblesMode(context, OverlayPreferences.SmallerBubblesMode.ALWAYS)
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalLockedIslandSources provides sources) {
                        key(primary) {
                            CompactIslandOverlay(
                                cutoutInfo = camera, mediaInfo = sources.media, notificationActivity = caller,
                                eligibleActivities = listOf(caller), customIslands = listOf(cover),
                                visibleStack = IslandStack(if (primary) listOf(call, custom) else listOf(custom, call)),
                                onExpand = { _, _, _ -> }, onExitStateChanged = {},
                                onCompactFrameChanged = { main = it.bounds },
                                onSecondaryFrameChanged = { _, frame -> dot = frame.bounds },
                            )
                        }
                    }
                }
            }
            fun image(label: String) = compose.onNodeWithContentDescription(label, useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            for (callFirst in listOf(true, false)) {
                compose.runOnIdle { primary = callFirst }
                compose.mainClock.advanceTimeBy(1300)
                val photo = image(caller.title)
                val art = image(CustomIslandImage.ALBUM_ART.label)
                val large = if (callFirst) photo else art
                val small = if (callFirst) art else photo
                assertEquals(22f * d, large.width, 1f)
                assertEquals(3f * d, large.left - main.left, 1f)
                assertEquals(3f * d, large.top - main.top, 1f)
                assertEquals(18f * d, small.width, 1f)
                assertEquals(18f * d, small.height, 1f)
                assertEquals(dot.center.x, small.center.x, 1f)
                assertEquals(dot.center.y, small.center.y, 1f)
                if (callFirst) {
                    compose.onRoot().performTouchInput {
                        swipe(dot.center, dot.center + Offset(90f * d, 0f), durationMillis = 280)
                    }
                    compose.mainClock.advanceTimeBy(1300)
                    val revealed = image(CustomIslandImage.ALBUM_ART.label)
                    val mic = image(CustomIslandIcon.MIC.label)
                    assertEquals(18f * d, revealed.width, 1f)
                    assertEquals(2.2f * d, revealed.left - dot.left, 1f)
                    assertEquals(4f * d, mic.left - revealed.right, 1f)
                    assertEquals(4.6f * d, dot.right - mic.right, 1f)
                }
            }
        } finally {
            OverlayPreferences.setSmallerBubblesMode(context, old)
        }
    }

    @Test fun progressRingKeepsAlbumArtClearanceInMainDotAndRevealedPill() {
        val charging = NotificationActivityInfo(
            "battery", context.packageName, "Battery", "Charging", "", NotificationActivityKind.BATTERY_CHARGING,
            100, 100, false, null, false, 1L, null, emptyList(),
        )
        val battery = IslandCandidate("battery", 1, IslandSlot(IslandType.NOTIFICATION_ACTIVITY, activityKey = charging.key))
        val torch = IslandCandidate("light", 2, IslandSlot(IslandType.FLASHLIGHT))
        var primary by mutableStateOf(true)
        lateinit var bounds: Rect
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxWidth().height(60.dp).background(Color.Black)) {
                    key(primary) {
                        CompactIslandOverlay(
                            cutoutInfo = camera, mediaInfo = MediaTrackInfo(), notificationActivity = charging,
                            eligibleActivities = listOf(charging),
                            visibleStack = IslandStack(if (primary) listOf(battery) else listOf(torch, battery)),
                            onExpand = { _, _, _ -> }, onExitStateChanged = {},
                            onCompactFrameChanged = { if (primary) bounds = it.bounds },
                            onSecondaryFrameChanged = { _, frame -> if (!primary) bounds = frame.bounds },
                        )
                    }
                }
            }
        }
        fun checkRing(expectedWidth: Float) {
            compose.mainClock.advanceTimeBy(1400)
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            assertEquals(expectedWidth * d, bounds.width, 1f)
            val x = (bounds.right - bounds.height / 2).toInt()
            val y = bounds.center.y.toInt()
            fun ringAt(px: Int, py: Int): Boolean {
                val pixel = image.getPixel(px, py)
                return Pixel.green(pixel) - Pixel.red(pixel) > 40
            }
            val top = ((bounds.top + d).toInt()..y).first { ringAt(x, it) }
            val bottom = ((bounds.bottom - d).toInt() downTo y).first { ringAt(x, it) }
            val right = ((bounds.right - d).toInt() downTo x).first { ringAt(it, y) }
            val left = ((x - 13 * d).toInt()..x).first { ringAt(it, y) }
            assertEquals(3f * d, top - bounds.top, 1.5f)
            assertEquals(3f * d, bounds.bottom - bottom - 1, 1.5f)
            assertEquals(3f * d, bounds.right - right - 1, 1.5f)
            assertEquals(22f * d, (right - left + 1).toFloat(), 1.5f)
        }
        checkRing(78f)
        compose.runOnIdle { primary = false }
        checkRing(28f)
        compose.onRoot().performTouchInput {
            swipe(bounds.center, bounds.center + Offset(90f * d, 0f), durationMillis = 280)
        }
        checkRing(51f) // 6 + 16 dp icon, 4 dp gap, 22 + 3 dp gauge
    }

    @Test fun smallLandscapeIslandKeepsFullBarHeightAndEndPadding() {
        val landscape = Configuration(context.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }
        val track = MediaTrackInfo(title = "Track", durationMs = 120000)
        lateinit var bars: IslandElementAnchor
        var halfHeight = 0f
        compose.setContent {
            CompositionLocalProvider(LocalConfiguration provides landscape) {
                val music = rememberIslandPresentations(
                    track, null, null, "", 16.dp, 16.dp, announcing = false,
                ).getValue(IslandType.MEDIA)
                val height = music.height(16.dp, 16.dp, landscape = true)
                halfHeight = height.value * d / 2
                bars = rememberIslandElementMotion { 0f }.compact
                Box(Modifier.size(16.dp, height).elementMotionContainer(listOf(bars))) {
                    CompactIslandContent(track, 16.dp, visualizerAnchor = bars)
                }
            }
        }
        val bounds = compose.runOnIdle { requireNotNull(bars.bounds) }
        assertEquals(13.5f * d, bounds.height, 1f)
        assertEquals(4f * d, halfHeight - bounds.bottom, 1f)
    }

    @Test fun musicVisualizerHasTheSameEndInsetInBothPositions() {
        val prefs = OverlayPreferences
        val oldStyle = prefs.getMinimizedAlbumArtStyle(context)
        val oldGlow = prefs.isShowMinimizedDominantColorGlowEnabled(context)
        val oldRing = prefs.isShowMinimizedProgressOutlineEnabled(context)
        val oldShow = prefs.isMusicAlwaysShowSecondaryInfoEnabled(context)
        val oldLeft = prefs.getMinimizedMusicLeftSide(context)
        val oldRight = prefs.getMinimizedMusicRightSide(context)
        val art = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888).apply { eraseColor(Pixel.RED) }
        val track = MediaTrackInfo(
            title = "Track", albumArt = art, durationMs = 120000,
            artworkColors = MediaTrackInfo().artworkColors.copy(primary = Color.Green),
        )
        val music = IslandCandidate("music", 1, IslandSlot(IslandType.MEDIA))
        val torch = IslandCandidate("light", 2, IslandSlot(IslandType.FLASHLIGHT))
        var primary by mutableStateOf(true)
        var visibleTrack by mutableStateOf(track)
        lateinit var bounds: Rect
        compose.mainClock.autoAdvance = false
        try {
            prefs.setMinimizedMusicLeftSide(context, OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART)
            prefs.setMinimizedMusicRightSide(context, OverlayPreferences.MinimizedMusicSideContent.VISUALIZER)
            prefs.setMusicAlwaysShowSecondaryInfoEnabled(context, true)
            prefs.setShowMinimizedDominantColorGlowEnabled(context, false)
            prefs.setMinimizedAlbumArtStyle(context, OverlayPreferences.AlbumArtStyle.NESTED)
            prefs.setShowMinimizedProgressOutlineEnabled(context, false)
            compose.setContent {
                MaterialTheme {
                    Box(Modifier.fillMaxWidth().height(60.dp).background(Color(0xFF958765))) {
                        key(primary) {
                            CompactIslandOverlay(
                                cutoutInfo = camera, mediaInfo = visibleTrack, eligibleActivities = emptyList(),
                                visibleStack = IslandStack(if (primary) listOf(music) else listOf(torch, music)),
                                onExpand = { _, _, _ -> }, onExitStateChanged = {}, preview = true,
                                onCompactFrameChanged = { if (primary) bounds = it.bounds },
                                onSecondaryFrameChanged = { _, frame -> if (!primary) bounds = frame.bounds },
                            )
                        }
                    }
                }
            }
            fun endInset(main: Boolean): Float {
                compose.runOnIdle { primary = main }
                compose.mainClock.advanceTimeBy(1400)
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                val y = bounds.center.y.toInt()
                // Ignore the red cover and the shell outline. Additional padding must not shrink the bars.
                val bars = (bounds.center.x.toInt()..(bounds.right - d).toInt())
                    .filter { x -> Pixel.green(image.getPixel(x, y)) > 75 }
                val last = bars.last()
                assertEquals(19f * d, (last - bars.first() + 1).toFloat(), 2f)
                return bounds.right - last - 1f
            }
            for (style in OverlayPreferences.AlbumArtStyle.entries) {
                for (ring in listOf(false, true)) {
                    compose.runOnIdle {
                        prefs.setMinimizedAlbumArtStyle(context, style)
                        prefs.setShowMinimizedProgressOutlineEnabled(context, ring)
                    }
                    val main = endInset(true)
                    val side = endInset(false)
                    assertEquals("$style ring=$ring", 7f * d, main, 2f)
                    assertEquals("$style ring=$ring", main, side, 2f)
                }
            }
            // With no bitmap yet, even a full-background style has an inset progress ring.
            compose.runOnIdle {
                visibleTrack = track.copy(albumArt = null)
                prefs.setMinimizedAlbumArtStyle(context, OverlayPreferences.AlbumArtStyle.FULL_BACKGROUND)
            }
            for (main in listOf(true, false)) {
                compose.runOnIdle { primary = main }
                compose.mainClock.advanceTimeBy(1400)
                val placeholder = compose.onNodeWithContentDescription("Music artwork placeholder", useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                assertEquals(bounds.left + bounds.height / 2, placeholder.center.x, 1.5f)
                assertEquals(bounds.center.y, placeholder.center.y, 1.5f)
            }
        } finally {
            prefs.setMinimizedMusicLeftSide(context, oldLeft)
            prefs.setMinimizedMusicRightSide(context, oldRight)
            prefs.setShowMinimizedProgressOutlineEnabled(context, oldRing)
            prefs.setMinimizedAlbumArtStyle(context, oldStyle)
            prefs.setShowMinimizedDominantColorGlowEnabled(context, oldGlow)
            prefs.setMusicAlwaysShowSecondaryInfoEnabled(context, oldShow)
        }
    }
}
