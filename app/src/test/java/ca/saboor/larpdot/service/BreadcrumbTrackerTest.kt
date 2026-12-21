package ca.saboor.larpdot.service

import ca.saboor.larpdot.MainActivity
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.ui.overlay.calculateBreadcrumbLayoutSpec
import ca.saboor.larpdot.ui.overlay.shouldTriggerBreadcrumbShadeSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BreadcrumbTrackerTest {

    @Test
    fun overlayWindowsDoNotCreateAnAppSwitch() {
        val ownPackage = "ca.saboor.larpdot"
        for (window in listOf("android.view.View", "androidx.compose.ui.platform.ComposeView", "android.app.Dialog", null)) {
            assertFalse(isForegroundAppWindow(ownPackage, window, ownPackage))
        }
        assertTrue(isForegroundAppWindow(ownPackage, MainActivity::class.java.name, ownPackage))
        assertTrue(isForegroundAppWindow("com.example.other", "android.view.View", ownPackage))
    }

    @Test
    fun directRedirectShowsPreviousAppBreadcrumb() {
        val sm = BreadcrumbStateMachine()

        assertNull(
            sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L),
        )
        val breadcrumb = sm.onForegroundApp(
            "com.google.android.youtube",
            "YouTube",
            isLauncher = false,
            isLaunchable = true,
            timestampMs = 5_000L,
        )

        assertEquals(BreadcrumbEntry("com.discord", "Discord"), breadcrumb)
    }

    @Test
    fun switchingThroughLauncherClearsBreadcrumbAndDoesNotShowLauncher() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 4_000L)

        // Going Home clears the stack.
        assertNull(
            sm.onForegroundApp("com.google.android.apps.nexuslauncher", "Pixel Launcher", isLauncher = true, isLaunchable = true, timestampMs = 8_000L),
        )
        // Opening another app from Home does not show a breadcrumb.
        assertNull(
            sm.onForegroundApp("com.spotify.music", "Spotify", isLauncher = false, isLaunchable = true, timestampMs = 9_000L),
        )
    }

    @Test
    fun clickingBreadcrumbNavigatesBackWithoutCreatingReverseLoop() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 4_000L)

        val target = sm.consumeTopForReturn(nowMs = 6_000L)
        assertEquals(BreadcrumbEntry("com.discord", "Discord"), target)
        assertNull(sm.currentBreadcrumb)

        // Returning to Discord within the grace window does NOT push YouTube back onto the stack.
        assertNull(
            sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 6_400L),
        )
    }

    @Test
    fun systemBackToPreviousAppPopsBreadcrumbInsteadOfReversing() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 4_000L)

        // System Back brings Discord back to the foreground.
        assertNull(
            sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 8_000L),
        )
    }

    @Test
    fun shortTrampolineRedirectPreservesOriginalApp() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        // Discord opens Chrome briefly to resolve a link...
        assertEquals(
            BreadcrumbEntry("com.discord", "Discord"),
            sm.onForegroundApp("com.android.chrome", "Chrome", isLauncher = false, isLaunchable = true, timestampMs = 4_000L),
        )
        // ...and Chrome immediately redirects into YouTube 400ms later.
        assertEquals(
            BreadcrumbEntry("com.discord", "Discord"),
            sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 4_400L),
        )
    }

    @Test
    fun chainedRedirectsStackAndPopInOrder() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        sm.onForegroundApp("com.android.chrome", "Chrome", isLauncher = false, isLaunchable = true, timestampMs = 5_000L)
        // User spends >1.5s in Chrome, then opens YouTube.
        assertEquals(
            BreadcrumbEntry("com.android.chrome", "Chrome"),
            sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 10_000L),
        )

        // Click back to Chrome: Discord remains underneath.
        assertEquals(BreadcrumbEntry("com.android.chrome", "Chrome"), sm.consumeTopForReturn(12_000L))
        assertEquals(
            BreadcrumbEntry("com.discord", "Discord"),
            sm.onForegroundApp("com.android.chrome", "Chrome", isLauncher = false, isLaunchable = true, timestampMs = 12_300L),
        )
    }

    @Test
    fun dismissTopRemovesCurrentBreadcrumbOnly() {
        val sm = BreadcrumbStateMachine()

        sm.onForegroundApp("com.discord", "Discord", isLauncher = false, isLaunchable = true, timestampMs = 1_000L)
        sm.onForegroundApp("com.android.chrome", "Chrome", isLauncher = false, isLaunchable = true, timestampMs = 5_000L)
        sm.onForegroundApp("com.google.android.youtube", "YouTube", isLauncher = false, isLaunchable = true, timestampMs = 10_000L)

        assertEquals(BreadcrumbEntry("com.discord", "Discord"), sm.dismissTop())
        assertNull(sm.dismissTop())
    }

    @Test
    fun layoutSpecPositionsAboveClockOnCenterAndLeftCutouts() {
        val density = 3f
        val centerCutout = CutoutInfo(
            centerX = 540f,
            centerY = 72f, // 24dp
            radiusPx = 39f, // 13dp
            isAutoDetected = true,
            displayCornerRadiusPx = 108f, // 36dp
        )
        val centerSpec = calculateBreadcrumbLayoutSpec(
            cutout = centerCutout,
            screenWidthPx = 1080,
            density = density,
            isLandscape = false,
        )
        // Sits near the very top (above the clock) and clears the top-left rounded corner.
        assertTrue(centerSpec.yPx in 3..15)
        assertTrue(centerSpec.xPx >= (12 * density).toInt())
        assertTrue(centerSpec.xPx + (centerSpec.maxWidthDp * density) < centerCutout.centerX - centerCutout.radiusPx)

        val leftCutout = CutoutInfo(
            centerX = 72f, // 24dp
            centerY = 72f,
            radiusPx = 39f, // 13dp -> right edge 37dp
            isAutoDetected = true,
            displayCornerRadiusPx = 96f,
        )
        val leftSpec = calculateBreadcrumbLayoutSpec(
            cutout = leftCutout,
            screenWidthPx = 1080,
            density = density,
            isLandscape = false,
        )
        // Shifts to the right of a top-left punch-hole camera cutout.
        assertTrue(leftSpec.xPx > (leftCutout.centerX + leftCutout.radiusPx).toInt())

        // User positioning offsets shift x and y cleanly and clamp non-negative.
        val shiftedSpec = calculateBreadcrumbLayoutSpec(
            cutout = centerCutout,
            screenWidthPx = 1080,
            density = density,
            isLandscape = false,
            offsetXDp = 20f,
            offsetYDp = 12f,
        )
        assertEquals(centerSpec.xPx + (20f * density).toInt(), shiftedSpec.xPx)
        assertEquals(centerSpec.yPx + (12f * density).toInt(), shiftedSpec.yPx)

        val clampedSpec = calculateBreadcrumbLayoutSpec(
            cutout = centerCutout,
            screenWidthPx = 1080,
            density = density,
            isLandscape = false,
            offsetXDp = -100f,
            offsetYDp = -50f,
        )
        assertEquals(0, clampedSpec.xPx)
        assertEquals(0, clampedSpec.yPx)
    }

    @Test
    fun breadcrumbUsesFullSpaceUpToThePhysicalCamera() {
        val cutout = CutoutInfo(centerX = 180f, centerY = 24f, radiusPx = 12f, isAutoDetected = true)
        val spec = calculateBreadcrumbLayoutSpec(cutout, 360, 1f, false)

        assertEquals(12, spec.xPx)
        assertEquals(152f, spec.maxWidthDp, 0.01f)
        assertEquals(34f, spec.touchHeightDp, 0.01f)
    }

    @Test
    fun syntheticIslandAnchorDoesNotConstrainBreadcrumbs() {
        val cutout = CutoutInfo(centerX = 180f, centerY = 12f, radiusPx = 16f, isAutoDetected = false)
        val spec = calculateBreadcrumbLayoutSpec(cutout, 360, 1f, false)

        assertEquals(12, spec.xPx)
        assertEquals(340f, spec.maxWidthDp, 0.01f)
    }

    @Test
    fun breadcrumbCanUseFullWidthAboveTheCamera() {
        val cutout = CutoutInfo(centerX = 180f, centerY = 32f, radiusPx = 12f, isAutoDetected = true)
        val spec = calculateBreadcrumbLayoutSpec(cutout, 360, 1f, false)
        val taller = calculateBreadcrumbLayoutSpec(cutout, 360, 1f, false, labelHeightDp = 24f)

        assertEquals(340f, spec.maxWidthDp, 0.01f)
        assertEquals(152f, taller.maxWidthDp, 0.01f)
        assertEquals(38f, taller.touchHeightDp, 0.01f)
    }

    @Test
    fun notchBreadcrumbShiftsLeftOnlyAsFarAsNeededAndStillClearsTheCorner() {
        val cutout = CutoutInfo(
            130f, 10f, 18f, true, displayCornerRadiusPx = 36f, detectedMode = IslandCutoutMode.NOTCH,
        )
        val fitsAfterShift = calculateBreadcrumbLayoutSpec(
            cutout, 360, 1f, false, desiredWidthDp = 94f,
        )
        val needsEllipsis = calculateBreadcrumbLayoutSpec(
            cutout, 360, 1f, false, desiredWidthDp = 120f,
        )

        assertEquals(14, fitsAfterShift.xPx)
        assertEquals(94f, fitsAfterShift.maxWidthDp, 0.01f)
        assertEquals(11, needsEllipsis.xPx)
        assertEquals(97.2f, needsEllipsis.maxWidthDp, 0.01f)
    }

    @Test
    fun breadcrumbHidesWhenNoGapCanFitTheArrowAndLabel() {
        val cutout = CutoutInfo(centerX = 60f, centerY = 24f, radiusPx = 24f, isAutoDetected = true)
        val spec = calculateBreadcrumbLayoutSpec(cutout, 120, 1f, false)

        assertEquals(0f, spec.maxWidthDp, 0.01f)
    }

    @Test
    fun breadcrumbDownwardSwipeOpensShadeWithoutTriggeringOnTapsOrHorizontalDrags() {
        val density = 3f
        assertTrue(shouldTriggerBreadcrumbShadeSwipe(dxPx = 4f, dyPx = 30f, density = density))
        assertTrue(
            shouldTriggerBreadcrumbShadeSwipe(
                dxPx = 2f,
                dyPx = 15f,
                density = density,
                velocityYPxPerSec = 900f,
            ),
        )
        assertFalse(shouldTriggerBreadcrumbShadeSwipe(dxPx = 2f, dyPx = 6f, density = density))
        assertFalse(shouldTriggerBreadcrumbShadeSwipe(dxPx = 40f, dyPx = 10f, density = density))
        assertFalse(shouldTriggerBreadcrumbShadeSwipe(dxPx = 0f, dyPx = -24f, density = density))
    }
}
