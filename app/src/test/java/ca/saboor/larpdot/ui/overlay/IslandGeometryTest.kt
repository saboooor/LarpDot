package ca.saboor.larpdot.ui.overlay

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.CutoutEdge
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandIcon
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomIslandWidgetLabels
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.AlbumArtStyle
import ca.saboor.larpdot.service.OverlayPreferences.BackdropBlurMode
import ca.saboor.larpdot.service.OverlayPreferences.ExpandedBackgroundStyle
import ca.saboor.larpdot.service.customIslandDisplayInfo
import ca.saboor.larpdot.ui.components.sampleOpaqueRgb
import org.junit.Assert.*
import org.junit.Test

class IslandGeometryTest {
    @Test fun playerTextSpaceNeverShrinksAsTheCardWidens() {
        assertEquals(16.2f, musicPlayerInsetDp(360f), .01f)
        assertEquals(10.8f, musicArtworkGapDp(360f), .01f)
        var previous = 0f
        for (width in 200..520) {
            val inset = musicPlayerInsetDp(width.toFloat())
            val gap = musicArtworkGapDp(width.toFloat())
            val track = width - 2 * inset - gap - 56f
            assertTrue(inset in 16f..18f && gap in 10f..12f)
            assertTrue("Track space shrank at $width dp", track > previous)
            previous = track
        }
    }

    @Test fun reducingHorizontalInsetsDoesNotEnlargeArtworkUnderTheCamera() {
        val inset = musicPlayerInsetDp(360f)
        val gap = musicArtworkGapDp(360f)
        for (clearance in listOf(0f, 18f, 22f, 32f, 44f)) {
            fun layout(side: Float, top: Float) = expandedHeaderArtworkLayout(
                startPaddingDp = side, topContentInsetDp = clearance, cutoutStartDp = 160f,
                baseArtworkSizeDp = 56f, infoHeightDp = 52f, maxWidthForArtworkDp = 138f,
                topPaddingDp = top,
            )
            val original = layout(22f, 22f)
            val compact = layout(inset, musicArtworkTopPaddingDp(inset, clearance))
            assertEquals(original.artworkSizeDp, compact.artworkSizeDp, .01f)
            assertTrue(compact.infoTopDp >= clearance)
            assertTrue(inset * 2 + gap + compact.artworkSizeDp < 22f * 2 + 14f + original.artworkSizeDp)
        }
    }

    @Test fun compactPressPaddingRoutesToTheClosestIslandBody() {
        val primary = Rect(20f, 10f, 100f, 42f)
        val secondary = Rect(110f, 14f, 134f, 38f)
        val bounds = listOf(primary, secondary)

        assertEquals(Offset(9f, 0f), compactIslandPressOffset(Offset(17f, 26f), bounds, 12f))
        assertEquals(Offset(10f, 0f), compactIslandPressOffset(Offset(106f, 26f), bounds, 12f))
        assertEquals(Offset(0f, -9f), compactIslandPressOffset(Offset(120f, 41f), bounds, 12f))
    }

    @Test fun compactPressPaddingPreservesTouchesInsideAndBeyondTheHitArea() {
        val bounds = listOf(Rect(20f, 10f, 100f, 42f), Rect(140f, 14f, 164f, 38f))

        assertEquals(Offset.Zero, compactIslandPressOffset(Offset(21f, 26f), bounds, 12f))
        assertEquals(Offset.Zero, compactIslandPressOffset(Offset(120f, 26f), bounds, 12f))
    }

    @Test fun compactIslandDoesNotCaptureNewPressesBeyondItsNormalPadding() {
        val bubble = Rect(160f, 0f, 224f, 64f)
        val primary = Rect(240f, 0f, 440f, 64f)
        val bounds = listOf(bubble, primary)

        assertEquals(IslandTouchRegion(148, 0, 304, 76), islandTouchRegion(bounds, paddingPx = 12f))
        assertEquals(Offset.Zero, compactIslandPressOffset(Offset(192f, 84f), bounds, paddingPx = 12f))
        assertEquals(Offset.Zero, compactIslandPressOffset(Offset(340f, 84f), bounds, paddingPx = 12f))
        assertEquals(Offset(0f, -14f), compactIslandPressOffset(Offset(192f, 72f), bounds, paddingPx = 12f))
    }

    @Test fun compactFrameHandoffInterpolatesAttachedShouldersAndRadius() {
        val source = CompactIslandFrame(
            bounds = Rect(20f, 8f, 100f, 32f),
            attachedBounds = Rect(12f, 0f, 110f, 32f),
            cornerRadiusDp = 12f,
            upperCornerRadiusDp = 10f,
        )
        val target = CompactIslandFrame(
            bounds = Rect(32f, 12f, 80f, 36f),
            attachedBounds = Rect(30f, 0f, 84f, 36f),
            cornerRadiusDp = 24f,
            upperCornerRadiusDp = 4f,
        )
        val halfway = source.toward(target, 0.5f)
        assertEquals(Rect(26f, 10f, 90f, 34f), halfway.bounds)
        assertEquals(5f to 7f, halfway.attachedShoulderWidths(CutoutEdge.TOP))
        assertEquals(18f, requireNotNull(halfway.cornerRadiusDp), 0f)
        assertEquals(7f, requireNotNull(halfway.upperCornerRadiusDp), 0f)
        assertEquals(target, source.toward(target, 1f))
    }

    @Test fun attachedNotchCanUseFullBodyDepthForCornerRadius() {
        assertEquals(16f, islandBodyCornerLimit(80f, 32f, attached = false), 0f)
        assertEquals(32f, islandBodyCornerLimit(80f, 32f, attached = true), 0f)
        assertEquals(20f, islandBodyCornerLimit(40f, 32f, attached = true), 0f)
    }

    @Test fun albumArtStylesFallBackToEffectsAvailableOnTheDevice() {
        assertEquals(AlbumArtStyle.NESTED, supportedMinimizedArtworkStyle(AlbumArtStyle.BLENDED, sdk = 32))
        assertEquals(AlbumArtStyle.BLENDED, supportedMinimizedArtworkStyle(AlbumArtStyle.BLENDED, sdk = 33))
        assertEquals(ExpandedBackgroundStyle.BASIC_FADED, supportedExpandedArtworkStyle(ExpandedBackgroundStyle.BLENDED, sdk = 32))
        assertEquals(ExpandedBackgroundStyle.BLENDED, supportedExpandedArtworkStyle(ExpandedBackgroundStyle.BLENDED, sdk = 33))
        assertEquals(ExpandedBackgroundStyle.FULL_BACKGROUND, supportedExpandedArtworkStyle(ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND, sdk = 30))
        assertEquals(ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND, supportedExpandedArtworkStyle(ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND, sdk = 31))
    }

    @Test fun automaticExpandedRadiusSubtractsTheDefaultTopInset() {
        val automatic = OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS
        assertEquals(24f, expandedIslandCornerRadius(automatic, 38f), 0f)
        assertEquals(0f, expandedIslandCornerRadius(automatic, 12f), 0f)
        assertEquals(42f, expandedIslandCornerRadius(42f, 38f), 0f)
    }

    @Test fun automaticSquircleMatchesTheInsetCircularCornerAt45Degrees() {
        val automatic = OverlayPreferences.AUTO_ISLAND_CORNER_RADIUS
        for (offset in listOf(-20f, 0f, 6f, 30f)) {
            val placement = islandPanelPlacement(
                400f, 800f, 200f, 20f, 12f, 300f, 200f, false, manualOffsetY = offset,
            )
            val radius = expandedIslandCornerRadius(automatic, 38f, squircle = false, topInset = placement.top)
            assertEquals((38f - placement.top).coerceAtLeast(0f), radius, 0f)
            val squircle = expandedIslandCornerRadius(automatic, 38f, squircle = true, topInset = placement.top)
            // Evaluate one coordinate of the cubic at t = 1/2 using its four control points.
            val midpoint = (squircle + 3f * (squircle - squircle * EXPANDED_SQUIRCLE_CURVATURE)) / 8f
            assertEquals(radius - radius / kotlin.math.sqrt(2f), midpoint, 0.001f)
        }
        assertEquals(42f, expandedIslandCornerRadius(42f, 38f, squircle = true, topInset = 20f), 0f)
        assertEquals(0f, expandedIslandCornerRadius(automatic, 0f, squircle = true), 0f)
    }

    @Test fun attachedExpandedPanelsUseTheDisplayEdgeAndClearAnUpsideDownCutout() {
        val top = islandPanelPlacement(
            400f, 800f, 200f, 20f, 12f, 300f, 200f, false,
            ca.saboor.larpdot.cutout.CutoutEdge.TOP,
        )
        val bottom = islandPanelPlacement(
            400f, 800f, 200f, 780f, 12f, 300f, 200f, false,
            ca.saboor.larpdot.cutout.CutoutEdge.BOTTOM,
        )
        assertEquals(IslandPanelPlacement(0f, 0f), top)
        assertEquals(IslandPanelPlacement(0f, 568f), bottom)
    }

    @Test fun expandedPanelUsesTheManualVerticalOffsetOnce() {
        assertEquals(
            44f, islandPanelPlacement(400f, 800f, 200f, 58f, 14f, 240f, 200f, false, manualOffsetY = 30f).top, 0f,
        )
        assertEquals(
            30f, islandPanelPlacement(
                400f, 800f, 200f, 58f, 14f, 240f, 200f, false, CutoutEdge.TOP, manualOffsetY = 30f,
            ).top, 0f,
        )
        assertEquals(
            0f, islandPanelPlacement(400f, 800f, 200f, 8f, 14f, 240f, 200f, false, manualOffsetY = -20f).top, 0f,
        )
        assertEquals(
            588f, islandPanelPlacement(
                400f, 800f, 200f, 800f, 12f, 240f, 200f, false, CutoutEdge.BOTTOM, manualOffsetY = 20f,
            ).top, 0f,
        )
        assertEquals(
            120f, islandPanelPlacement(1000f, 400f, 20f, 220f, 12f, 300f, 200f, true, manualOffsetY = 20f).top, 0f,
        )
    }

    @Test fun fittedCustomCardIncludesItsContentWingsAndPadding() {
        assertEquals(76.dp, fitCustomExpandedWidths(60.dp, 0.dp, 0.dp, 8.dp, 28.dp, 330.dp).card)
        val withWings = fitCustomExpandedWidths(100.dp, 32.dp, 48.dp, 8.dp, 28.dp, 330.dp)
        assertEquals(CustomExpandedWidths(220.dp, 32.dp, 48.dp), withWings)
        val constrained = fitCustomExpandedWidths(400.dp, 140.dp, 140.dp, 8.dp, 28.dp, 250.dp)
        assertEquals(250.dp, constrained.card)
        assertEquals(154f, (constrained.leftWing + constrained.rightWing).value, 0.01f)
    }

    @Test fun customButtonContentMovesBelowWingsOnlyWhenItWouldWrapBetweenThem() {
        val sideBySide = fitCustomExpandedWidths(160.dp, 48.dp, 48.dp, 8.dp, 28.dp, 296.dp, buttonsWidth = 160.dp)
        assertFalse(sideBySide.contentBelowWings)

        val stacked = fitCustomExpandedWidths(160.dp, 48.dp, 48.dp, 8.dp, 28.dp, 260.dp, buttonsWidth = 160.dp)
        assertTrue(stacked.contentBelowWings)
        assertEquals(48.dp, stacked.leftWing)
        assertEquals(48.dp, stacked.rightWing)

        val fixed = fitCustomExpandedWidths(
            160.dp, 0.dp, 48.dp, 8.dp, 28.dp, 330.dp, buttonsWidth = 160.dp, fixedWidth = 208.dp,
        )
        assertTrue(fixed.contentBelowWings)
        assertEquals(208.dp, fixed.card)

        val noWings = fitCustomExpandedWidths(160.dp, 0.dp, 0.dp, 8.dp, 28.dp, 140.dp, buttonsWidth = 160.dp)
        assertFalse(noWings.contentBelowWings)
    }

    @Test fun customButtonRowsKeepEveryActionInOrderIncludingOversizeLabels() {
        assertEquals(listOf(0..2), customButtonRows(listOf(48, 60, 48), maxWidth = 168, spacing = 6))
        assertEquals(listOf(0..1, 2..2), customButtonRows(listOf(48, 60, 48), maxWidth = 167, spacing = 6))
        assertEquals(
            listOf(0..0, 1..1, 2..3),
            customButtonRows(listOf(48, 250, 72, 48), maxWidth = 126, spacing = 6),
        )
    }

    @Test fun customCompactWidthUsesTheLongestWingAndItsOuterInset() {
        val island = CustomIsland("test", "Test island")
        val icons = island.copy(left = island.left.copy(icon = CustomIslandIcon.STAR))
        assertEquals(50.dp, customIslandCompactExtra(icons, 32.dp))

        val widget = icons.copy(right = icons.right.copy(widgetId = 1, width = 72))
        assertEquals(158.dp, customIslandCompactExtra(widget, 32.dp))

        val shortText = icons.copy(right = icons.right.copy(text = "Hi", width = 72))
        assertEquals(54.dp, customIslandCompactExtra(shortText, 32.dp, rightTextWidth = 16.dp))
        assertEquals(182.dp, customIslandCompactExtra(shortText, 32.dp, rightTextWidth = 80.dp))
    }

    @Test fun blankResolvedWingTextReservesNoSpace() {
        val island = CustomIsland("test", "Test island")
        val text = island.right.copy(text = "{description}", width = 80)
        val empty = text.withoutBlankWingText(mapOf("description" to "  "))
        assertFalse(empty.hasContent)
        assertEquals(0.dp, customSlotWingWidth(empty, 32.dp))
        assertNull(
            secondaryCustomWings(
                island.copy(left = island.left.copy(icon = CustomIslandIcon.STAR), right = empty),
                32.dp,
            ),
        )

        val iconFallback = text.copy(icon = CustomIslandIcon.STAR)
            .withoutBlankWingText(mapOf("description" to ""))
        assertEquals(CustomIslandIcon.STAR, iconFallback.icon)
        assertNull(iconFallback.text)
        assertEquals(text, text.withoutBlankWingText(mapOf("description" to "Available")))
        assertFalse(text.copy(text = "").withoutBlankWingText(emptyMap()).hasContent)
    }

    @Test fun expandedCustomPaddingCountsCameraClearanceTowardYPadding() {
        val beneathCamera = customIslandExpandedPadding(10.dp, y = 20.dp)
        assertEquals(20.dp, beneathCamera.calculateTopPadding())
        assertEquals(20.dp, beneathCamera.calculateBottomPadding())
        assertEquals(28.dp, customIslandExpandedPadding(28.dp).calculateTopPadding())
        assertEquals(8.dp, customIslandExpandedPadding(0.dp).calculateTopPadding())

        val fullSpan = customIslandExpandedPadding(28.dp, spanFullIsland = true, x = 5.dp, y = 12.dp)
        assertEquals(12.dp, fullSpan.calculateTopPadding())
        assertEquals(12.dp, fullSpan.calculateBottomPadding())
        assertEquals(5.dp, fullSpan.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr))
    }

    @Test fun portraitElementMovesDownAtCompactSizeBeforeGrowing() {
        val start = Rect(44f, 18f, 64f, 38f)
        val end = Rect(62f, 52f, 126f, 116f)
        val camera = Offset(80f, 27f)
        val clearing = cameraClearingElementBounds(start, end, camera, 16f, isLandscape = false, progress = 0.2f)
        assertEquals(start.left, clearing.left, 0f)
        assertEquals(start.size, clearing.size)
        assertTrue(clearing.top > start.top)

        val growing = cameraClearingElementBounds(start, end, camera, 16f, isLandscape = false, progress = 0.6f)
        assertTrue(growing.top >= 43f)
        assertTrue(growing.width > start.width)
        assertEquals(end, cameraClearingElementBounds(start, end, camera, 16f, isLandscape = false, progress = 1f))
    }

    @Test fun landscapeElementClearsTheCameraTowardThePlayer() {
        val start = Rect(88f, 24f, 108f, 44f)
        val end = Rect(12f, 18f, 68f, 74f)
        val camera = Offset(100f, 62f)
        val cleared = cameraClearingElementBounds(start, end, camera, 14f, isLandscape = true, progress = 0.32f)
        assertEquals(start.top, cleared.top, 0f)
        assertEquals(start.size, cleared.size)
        assertEquals(86f, cleared.right, 0f)
    }

    @Test fun elementCrossesBelowTheCameraBeforeRisingToItsExpandedSlot() {
        val start = Rect(225f, 18f, 245f, 38f)
        val end = Rect(110f, 22f, 154f, 66f)
        val camera = Offset(200f, 27f)
        val clearance = 16f
        val clearanceBottom = camera.y + clearance
        for (step in 32..100) {
            val bounds = cameraClearingElementBounds(start, end, camera, clearance, isLandscape = false, progress = step / 100f)
            val besideCamera = bounds.right <= camera.x - clearance || bounds.left >= camera.x + clearance
            assertTrue("Element crosses the camera at step $step", besideCamera || bounds.top >= clearanceBottom - 0.01f)
        }
        assertEquals(end, cameraClearingElementBounds(start, end, camera, clearance, isLandscape = false, progress = 1f))
    }

    @Test fun flashlightControlStaysInsideTheShellThroughoutTheMorph() {
        val path = IslandElementPath(
            Offset(200f, 24f), Offset(200f, 157f), Offset(200f, 24f), 8f, 10f, isLandscape = false,
        )
        for (step in 0..100) {
            val t = step / 100f
            val center = Offset(56f + 54f * t, 14f + 131f * t)
            val bounds = path.frameInShell(Rect(22f, -9f, 40f, 9f), Rect(-20f, 90f, 20f, 130f), center, t).bounds
            assertTrue("Clipped at $step%", bounds.top >= 0f && bounds.bottom <= center.y * 2f)
        }
    }

    @Test fun crossingFromSecondaryBubbleKeepsArtworkInsideBothMovingEdges() {
        for (side in listOf(-1f, 1f)) {
            val path = IslandElementPath(
                Offset(200f + side * 99f, 24f), Offset(200f, 104f), Offset(200f, 24f),
                8f, 10f, isLandscape = false, fromSecondaryBubble = true,
            )
            val start = Rect(-10f, -10f, 10f, 10f)
            val end = Rect(-35f, -55f, 35f, 15f).translate(Offset(-side * 120f, 0f))
            for (step in 0..100) {
                val t = step / 100f
                val center = Offset(14f + 170f * t, 14f + 78f * t)
                val bounds = path.frameInShell(start, end, center, t).bounds
                assertTrue("Clipped at $step%", bounds.left >= 0f && bounds.right <= center.x * 2f)
                assertTrue("Clipped at $step%", bounds.top >= 0f && bounds.bottom <= center.y * 2f)
            }
        }
    }

    @Test fun topAlignedArtworkStartsCollapseAtItsExpandedLayoutPosition() {
        val path = IslandElementPath(
            compactShellCenter = Offset(140f, 25f),
            expandedShellCenter = Offset(160f, 130f),
            cameraCenter = Offset(20f, 20f),
            cameraRadius = 12f,
            cameraClearance = 14f,
            isLandscape = false,
            expandedContentOriginOffsetY = -100f,
        )
        val artworkInExpandedContent = Rect(-60f, 16f, 0f, 76f)
        val frame = path.frameInShell(
            start = Rect(-20f, -10f, 0f, 10f),
            end = artworkInExpandedContent,
            canvasCenter = Offset(80f, 100f),
            progress = 1f,
        )
        assertEquals(Rect(20f, 16f, 80f, 76f), frame.bounds)
    }

    @Test fun cameraClearanceStaysFixedWhileTheShellMoves() {
        val compactCenter = Offset(234f, 28f)
        val expandedCenter = Offset(180f, 80f)
        val camera = Offset(200f, 28f)
        val path = IslandElementPath(compactCenter, expandedCenter, camera, 14f, 16f, isLandscape = false)
        val start = Rect(-10f, -10f, 10f, 10f)
        val end = Rect(-54f, 0f, 10f, 32f)
        val canvasCenter = Offset(55f, 32f)
        val progress = 0.32f
        val shellCenter = compactCenter + (expandedCenter - compactCenter) * progress
        val frame = path.frameInShell(start, end, canvasCenter, progress)
        val bounds = frame.bounds.translate(shellCenter - canvasCenter)
        assertEquals(start.translate(compactCenter).left, bounds.left, 0.001f)
        assertEquals(camera.y + 16f, bounds.top, 0.001f)
        assertEquals(start.width, bounds.width, 0.001f)
        assertEquals(0f, frame.morphFraction, 0f)
    }

    @Test fun sameSideElementsMorphImmediatelyFromTheMainIslandAndSecondaryBubbles() {
        val camera = Offset(200f, 28f)
        val icon = Rect(-10f, -10f, 10f, 10f)
        for (direction in listOf(-1f, 1f)) {
            val target = Rect(40f * direction - 18f, -18f, 40f * direction + 18f, 18f)
            for (compactCenter in listOf(camera, Offset(camera.x + 68f * direction, camera.y))) {
                val source = if (compactCenter == camera) icon.translate(Offset(24f * direction, 0f)) else icon
                val path = IslandElementPath(compactCenter, camera, camera, 12f, 14f, isLandscape = false)
                val frame = path.frameInShell(source, target, compactCenter, progress = 0.2f)
                assertTrue(frame.morphFraction > 0f)
                assertTrue(frame.bounds.width > source.width)
            }
        }
    }

    @Test fun diagonalPathThatMissesTheRoundCameraCanMorphImmediately() {
        val camera = Offset(200f, 28f)
        val path = IslandElementPath(Offset.Zero, Offset.Zero, camera, 12f, 14f, isLandscape = false)
        val start = Rect(178f, 34f, 184f, 40f)
        val end = Rect(216f, 60f, 222f, 66f)
        val frame = path.frameInShell(start, end, Offset.Zero, progress = 0.2f)
        assertTrue(frame.morphFraction > 0f)
        assertTrue(frame.bounds.left > start.left)
    }

    @Test fun secondaryElementClearsTheCameraWithoutStoppingAtTheHandoff() {
        val camera = Offset(200f, 27f)
        val path = IslandElementPath(
            Offset.Zero, Offset.Zero, camera, 14f, 16f,
            isLandscape = false, fromSecondaryBubble = true,
        )
        for (direction in listOf(-1f, 1f)) {
            val sourceX = camera.x + 80f * direction
            val targetX = camera.x - 70f * direction
            val start = Rect(sourceX - 10f, 18f, sourceX + 10f, 38f)
            val end = Rect(targetX - 20f, 22f, targetX + 20f, 62f)
            val cleared = path.frameInShell(start, end, Offset.Zero, progress = 0.32f)
            val crossing = path.frameInShell(start, end, Offset.Zero, progress = 0.55f)

            assertEquals(camera.x + 26f * direction, cleared.bounds.center.x, 0.001f)
            assertEquals(camera.y + 16f, cleared.bounds.top, 0.001f)
            assertEquals(start.size, cleared.bounds.size)
            for (progress in listOf(0.08f, 0.16f, 0.24f)) {
                val approaching = path.frameInShell(start, end, Offset.Zero, progress)
                val sideways = (approaching.bounds.center.x - sourceX) / (cleared.bounds.center.x - sourceX)
                val downward = (approaching.bounds.top - start.top) / (cleared.bounds.top - start.top)
                assertTrue(sideways > 0f && sideways < 1f)
                assertTrue(downward > 0f && downward < 1f)
                assertEquals(0f, approaching.morphFraction, 0f)
            }
            val beforeHandoff = path.frameInShell(start, end, Offset.Zero, progress = 0.319f).bounds.center.x
            val afterHandoff = path.frameInShell(start, end, Offset.Zero, progress = 0.321f).bounds.center.x
            val incomingVelocity = (cleared.bounds.center.x - beforeHandoff) / 0.001f
            val outgoingVelocity = (afterHandoff - cleared.bounds.center.x) / 0.001f
            assertTrue(incomingVelocity * direction < -100f)
            assertEquals(incomingVelocity, outgoingVelocity, 3f)
            assertTrue(crossing.morphFraction > 0f)
            assertTrue(crossing.bounds.top >= cleared.bounds.top)
        }
    }

    @Test fun compactIconsKeepClearOfTheRoundedEndsAtEveryCameraSize() {
        for ((height, content) in listOf(16 to 10, 24 to 14, 28 to 16, 32 to 18, 36 to 20)) {
            val padding = compactOuterInset(height.dp)
            assertEquals(content.dp, compactContentSize(height.dp))
            assertEquals(height.dp, padding * 2 + content.dp)
            assertEquals((content.dp + padding) * 2, compactGraphicExtra(height.dp))
            // Even a fully painted square must have space at its corners.
            assertTrue(content * kotlin.math.sqrt(2f) < height)
        }
    }

    @Test fun musicKeepsArtworkSizeAndMatchesTheOppositeInset() {
        assertEquals(16.dp, compactNestedArtworkSize(28.dp))
        assertEquals(22.dp, compactCircleDiameter(28.dp))
        assertEquals(6.dp, compactMusicInfoInset(28.dp, fullBleed = false, hasRing = false))
        assertEquals(3.dp, compactMusicInfoInset(28.dp, fullBleed = false, hasRing = true))
        assertEquals(4.dp, compactMusicInfoInset(28.dp, fullBleed = true, hasRing = false))
    }

    @Test fun visualizerSpacingLeavesTheFullBarWidthInEitherPosition() {
        val bars = compactVisualizerWidthDp(true, 5, 2.2f, 2f)
        assertEquals(19f, bars, 0.001f)
        for (height in listOf(20.dp, 24.dp, 28.dp, 32.dp, 36.dp)) {
            val inset = compactVisualizerInset(height)
            assertEquals(compactOuterInset(height) + 1.dp, inset)
            val main = compactMediaWings(0f, bars, inset)
            assertEquals(bars, main.trailingDp - inset.value, 0.001f)
            for (bleed in listOf(false, true)) for (ring in listOf(false, true)) {
                val insets = secondaryMusicInsets(height, bleed, ring, visualizer = true)
                val width = secondaryItemWidthDp(
                    IslandType.MEDIA, height.value, true, musicRightInfoExtentDp = bars, insets = insets,
                )
                val art = height - insets.leading * 2
                assertEquals(inset, insets.trailing)
                assertEquals(bars, width - (art + insets.total + compactContentGap).value, 0.001f)
                assertEquals(compactMusicInfoInset(height, bleed, ring),
                    secondaryMusicInsets(height, bleed, ring, visualizer = false).trailing)
            }
        }
    }

    @Test fun circularGaugesMatchMusicAndKeepTheOtherIconAtItsOwnSize() {
        for (height in listOf(16.dp, 22.4.dp, 24.dp, 28.dp, 32.dp, 36.dp)) {
            val circle = compactCircleDiameter(height)
            val inset = compactMusicInfoInset(height, fullBleed = false, hasRing = true)
            val icon = compactContentSize(height)
            val insets = compactStatusInsets(height, icon, gauge = true)
            assertEquals(inset, insets.trailing)
            assertEquals(compactOuterInset(height), insets.leading)
            assertTrue(inset < insets.leading)
            assertEquals(height, circle + inset * 2)
            assertEquals((circle + inset) * 2, compactGraphicExtra(height, circular = true))
            val width = secondaryItemWidthDp(
                IslandType.NOTIFICATION_ACTIVITY, height.value, true,
                measuredWings = CompactMediaWings(icon.value, circle.value), insets = insets,
            )
            assertEquals((icon + insets.leading + compactContentGap + circle + inset).value, width, 0.001f)
        }
    }

    @Test fun shortTitleDoesNotExpandToTheMaximum() {
        val natural = compactTextMediaWings(60f, 24f, 0f, false, 6f)
        val atHalf = fitCompactMediaWings(natural, 24f, 400f, 200f, 50f, symmetric = true)
        val atFull = fitCompactMediaWings(natural, 24f, 400f, 200f, 100f, symmetric = true)
        assertEquals(30f, atFull.leadingDp, 0.001f)
        assertEquals(30f, atFull.trailingDp, 0.001f)
        assertEquals(atHalf, atFull)
    }

    @Test fun longTitleStopsAtTheConfiguredLimit() {
        val natural = compactTextMediaWings(60f, 600f, 0f, false, 6f)
        assertEquals(CompactMediaWings(94f, 94f), fitCompactMediaWings(natural, 24f, 400f, 200f, 50f, symmetric = true))
        assertEquals(CompactMediaWings(188f, 188f), fitCompactMediaWings(natural, 24f, 400f, 200f, 100f, symmetric = true))
    }

    @Test fun announcementFitsEachTextWingAndNestedArtwork() {
        val natural = compactTextMediaWings(60f, 30f, 50f, true, 6f, 21f)
        assertEquals(CompactMediaWings(51f, 56f), natural)
        val fitted = fitCompactMediaWings(natural, 24f, 400f, 200f, 100f)
        assertEquals(natural.leadingDp, fitted.leadingDp, 0.001f)
        assertEquals(natural.trailingDp, fitted.trailingDp, 0.001f)
    }

    @Test fun longAnnouncementRequestsSmallerSecondaryBubbles() {
        // Short announcement fits alongside secondary bubbles -> keep bubbles visible.
        val shortAnnouncement = compactTextMediaWings(60f, 35f, 40f, true, 6f, 21f)
        assertFalse(
            announcementCrowdsSecondaryBubbles(
                requested = shortAnnouncement,
                diameter = 24f,
                screenWidth = 400f,
                cameraX = 200f,
                maxWidthPercent = 80f,
                leftBubbleExtentDp = 34f,
                rightBubbleExtentDp = 34f,
            ),
        )
        // Long announcement gets squeezed by secondary bubbles -> shrink bubbles.
        val longAnnouncement = compactTextMediaWings(60f, 120f, 95f, true, 6f, 21f)
        assertTrue(
            announcementCrowdsSecondaryBubbles(
                requested = longAnnouncement,
                diameter = 24f,
                screenWidth = 400f,
                cameraX = 200f,
                maxWidthPercent = 80f,
                leftBubbleExtentDp = 34f,
                rightBubbleExtentDp = 34f,
            ),
        )
        // No bubbles present -> false.
        assertFalse(
            announcementCrowdsSecondaryBubbles(
                requested = longAnnouncement,
                diameter = 24f,
                screenWidth = 400f,
                cameraX = 200f,
                maxWidthPercent = 80f,
                leftBubbleExtentDp = 0f,
                rightBubbleExtentDp = 0f,
            ),
        )
    }

    @Test fun compactWidthCanFillTheStatusBar() {
        val wings = fitCompactMediaWings(CompactMediaWings(188f, 188f), 24f, 400f, 200f, 100f)
        assertEquals(400f, wings.widthDp + 24f, 0.001f)
        assertEquals(188f, wings.leadingDp, 0.001f)
    }

    @Test fun compactWidthRespectsTheConfiguredMaximum() {
        val wings = fitCompactMediaWings(CompactMediaWings(188f, 188f), 24f, 400f, 200f, 50f)
        assertEquals(212f, wings.widthDp + 24f, 0.001f)
    }

    @Test fun secondaryAnnouncementRespectsMaxWidthPercent() {
        // Side room 188dp, gap 6dp -> at 50% max width, cap is 188*0.5 - 6 = 88dp; at 100%, cap is 182dp.
        assertEquals(
            88f,
            secondaryAnnouncementExtentDp(
                normalExtentDp = 30f,
                wingExtentDp = 44f,
                textExtentDp = 120f,
                sideRoomDp = 188f,
                bubbleGapDp = 6f,
                maxWidthPercent = 50f,
            ),
            0.001f,
        )
        assertEquals(
            164f,
            secondaryAnnouncementExtentDp(
                normalExtentDp = 30f,
                wingExtentDp = 44f,
                textExtentDp = 120f,
                sideRoomDp = 188f,
                bubbleGapDp = 6f,
                maxWidthPercent = 100f,
            ),
            0.001f,
        )
        // Falls back to normal extent if max width leaves less than 16dp for text.
        assertEquals(
            30f,
            secondaryAnnouncementExtentDp(
                normalExtentDp = 30f,
                wingExtentDp = 64f,
                textExtentDp = 90f,
                sideRoomDp = 188f,
                bubbleGapDp = 6f,
                maxWidthPercent = 40f,
            ),
            0.001f,
        )
    }

    @Test fun fullWidthKeepsAnOffCenterCameraAnchored() {
        val wings = fitCompactMediaWings(CompactMediaWings(188f, 188f), 24f, 400f, 40f, 100f)
        assertEquals(28f, wings.leadingDp, 0.001f)
        assertEquals(188f, wings.trailingDp, 0.001f)
        assertEquals(0f, 40f - 12f - wings.leadingDp, 0.001f)
    }

    @Test fun compactWidthLeavesRoomForSecondaryBubbles() {
        val wings = fitCompactMediaWings(CompactMediaWings(188f, 188f), 24f, 400f, 200f, 100f, 40f, 60f)
        assertEquals(148f, wings.leadingDp, 0.001f)
        assertEquals(128f, wings.trailingDp, 0.001f)
        assertEquals(300f, wings.widthDp + 24f, 0.001f)
        val symmetric = fitCompactMediaWings(CompactMediaWings(188f, 188f), 24f, 400f, 200f, 100f, 40f, 60f, symmetric = true)
        assertEquals(CompactMediaWings(128f, 128f), symmetric)
    }

    @Test fun emptyRightWingCollapsesWhenRightSecondaryBubbleIsPresent() {
        val base = CompactMediaWings(40f, 40f)
        // Without a secondary bubble on the right, keep the pill symmetric
        assertEquals(base, collapseEmptyTrailingWing(base, hasRightWingContent = false, hasRightBubble = false))
        // When the right wing has content, keep it even with a secondary bubble
        assertEquals(base, collapseEmptyTrailingWing(base, hasRightWingContent = true, hasRightBubble = true))
        // When the right wing is empty and a right secondary bubble exists, minimize right wing to 0
        val collapsed = collapseEmptyTrailingWing(base, hasRightWingContent = false, hasRightBubble = true)
        assertEquals(CompactMediaWings(40f, 0f), collapsed)
        assertEquals(0f, collapsed.trailingFraction, 0f)

        val fitted = fitCompactMediaWings(
            requested = collapsed,
            diameter = 24f,
            screenWidth = 400f,
            cameraX = 200f,
            maxWidthPercent = 50f,
            beforeExtent = 0f,
            afterExtent = 60f,
            symmetric = false,
        )
        assertEquals(CompactMediaWings(40f, 0f), fitted)
    }

    @Test fun compactBackgroundStaysOpaqueWithTransparentExpandedSetting() {
        assertEquals(1f, islandBackgroundAlpha(0f, 0f), 0f)
        assertEquals(1f, islandBackgroundAlpha(0.4f, -0.1f), 0f)
    }

    @Test fun translucencyRequiresBlurOnTheSpecificCardUnlessBlurIsOff() {
        val off = BackdropBlurMode.OFF
        for (opacity in listOf(0f, 0.4f, 1f)) {
            for (powerSaver in listOf(true, false)) {
                assertEquals(opacity, expandedBackdrop(opacity, off, powerSaver, off).opacityFor(), 0f)
            }
            for (mode in listOf(BackdropBlurMode.LITE, BackdropBlurMode.FULL)) {
                val first = BackdropBlurRegion("first")
                val second = BackdropBlurRegion("second")
                val backdrop = expandedBackdrop(opacity, mode, false, mode)
                assertEquals(1f, backdrop.opacityFor(), 0f)
                assertEquals(1f, backdrop.opacityFor(first), 0f)
                first.applied = true
                assertEquals(opacity, backdrop.opacityFor(first), 0f)
                assertEquals(1f, backdrop.opacityFor(second), 0f)
                assertEquals(1f, expandedBackdrop(opacity, mode, true, mode).opacityFor(first), 0f)
                assertEquals(1f, expandedBackdrop(opacity, mode, false, off).opacityFor(first), 0f)
                first.applied = false
                assertEquals(1f, backdrop.opacityFor(first), 0f)
            }
        }
    }

    @Test fun expandedBackgroundInterpolatesAndClampsSpringOvershoot() {
        assertEquals(0.4f, islandBackgroundAlpha(0.4f, 1f), 0.0001f)
        assertEquals(0.7f, islandBackgroundAlpha(0.4f, 0.5f), 0.0001f)
        assertEquals(0f, islandBackgroundAlpha(0f, 1.2f), 0f)
        assertEquals(1f, islandBackgroundAlpha(2f, 1f), 0f)
    }

    @Test fun touchRegionTracksAsymmetricAnimatedContent() {
        val region = islandTouchRegion(listOf(Rect(100.2f, 10f, 150.8f, 40f), Rect(160f, 15f, 210.5f, 35f)), 6f)
        assertEquals(IslandTouchRegion(94, 4, 123, 42), region)
    }

    @Test fun landscapeRightSideUsesMeasuredCoordinates() {
        assertEquals(IslandTouchRegion(950, 90, 60, 220),
            islandTouchRegion(listOf(Rect(960f, 100f, 1000f, 300f)), 10f))
    }

    @Test fun noContentDoesNotCreateATouchWindow() {
        assertNull(islandTouchRegion(emptyList(), 6f))
        assertNull(islandTouchRegion(listOf(Rect(0f, 0f, 0f, 0f)), 6f))
    }

    @Test fun paddingClampsAtScreenTopAndRoundsOutward() {
        assertEquals(IslandTouchRegion(4, 0, 32, 27),
            islandTouchRegion(listOf(Rect(10.5f, 2f, 30f, 20.5f)), 6f))
    }

    @Test fun cameraSizesUseDensityAndClampHardwareOutliers() {
        assertEquals(IslandCameraGeometry(24f, 24f, 12f), islandCameraGeometry(36f, 3f))
        assertEquals(36f, islandCameraGeometry(100f, 1f).diameter)
        assertEquals(16f, islandCameraGeometry(1f, 1f).diameter)
        assertEquals(24f, islandCameraGeometry(0f, 3f).diameter)
    }
    @Test fun expandedPanelMirrorsWithCameraSide() {
        val left = islandPanelPlacement(1000f, 400f, 20f, 200f, 12f, 300f, 200f, true)
        val right = islandPanelPlacement(1000f, 400f, 980f, 200f, 12f, 300f, 200f, true)
        assertEquals(IslandPanelPlacement(-310f, 100f), left)
        assertEquals(IslandPanelPlacement(310f, 100f), right)
    }

    @Test fun expandedPortraitPanelKeepsCornerCamerasWithinTheCard() {
        val left = islandPanelPlacement(400f, 800f, 20f, 28f, 14f, 240f, 200f, false)
        val right = islandPanelPlacement(400f, 800f, 380f, 28f, 14f, 240f, 200f, false)
        val notch = islandPanelPlacement(
            400f, 800f, 20f, 28f, 14f, 240f, 200f, false,
            ca.saboor.larpdot.cutout.CutoutEdge.TOP,
        )
        assertEquals(IslandPanelPlacement(-74f, 14f), left)
        assertEquals(IslandPanelPlacement(74f, 14f), right)
        assertEquals(IslandPanelPlacement(-74f, 0f), notch)
        assertEquals(
            60f,
            islandPanelPlacement(400f, 800f, 260f, 28f, 14f, 240f, 200f, false).offsetX,
            0.001f,
        )
    }

    @Test fun expandedNotchPanelSitsFlushOnTheEdgeTouchedByTheCutout() {
        val left = expandedCutoutFlushSide(400f, 0, 90)
        val right = expandedCutoutFlushSide(400f, 310, 400)
        assertEquals(CutoutEdge.LEFT, left)
        assertEquals(CutoutEdge.RIGHT, right)
        assertNull(expandedCutoutFlushSide(400f, 2, 92))
        assertNull(expandedCutoutFlushSide(400f, 0, 400))
        assertNull(expandedCutoutFlushSide(400f, 0, 90, horizontalOffsetPx = 40f))
        assertEquals(CutoutEdge.RIGHT, expandedCutoutFlushSide(400f, 0, 90, horizontalOffsetPx = 310f))

        assertEquals(
            IslandPanelPlacement(-80f, 0f),
            islandPanelPlacement(400f, 800f, 45f, 20f, 14f, 240f, 200f, false, CutoutEdge.TOP, left),
        )
        assertEquals(
            IslandPanelPlacement(80f, 0f),
            islandPanelPlacement(400f, 800f, 355f, 20f, 14f, 240f, 200f, false, CutoutEdge.TOP, right),
        )
        assertEquals(
            IslandPanelPlacement(350f, 100f),
            islandPanelPlacement(1000f, 400f, 980f, 200f, 12f, 300f, 200f, true, CutoutEdge.RIGHT, right),
        )
    }

    @Test fun compactWingsMoveTogetherWhenOneSideCannotFit() {
        assertEquals(CompactWingPlacement.TRAILING, compactWingPlacement(4f, 300f, 32f))
        assertEquals(CompactWingPlacement.LEADING, compactWingPlacement(300f, 4f, 32f))
        assertEquals(CompactWingPlacement.SPLIT, compactWingPlacement(100f, 100f, 32f))
        assertEquals(CompactWingPlacement.LEADING, compactWingPlacement(80f, 100f, 32f, CompactContentAlignment.LEFT))
        assertEquals(CompactWingPlacement.TRAILING, compactWingPlacement(100f, 80f, 32f, CompactContentAlignment.RIGHT))
        assertEquals(CompactMediaWings(20f, 40f), fitWingsOnOneSide(CompactMediaWings(40f, 80f), 60f))
    }

    @Test fun splitWingsUseTheirOwnPaddedWidthsAndAvoidUnnecessaryShrinking() {
        fun place(left: Float, right: Float) =
            compactPairPlacement(left, right, CompactMediaWings(25f, 20f), minimum = 14f, halfPixel = .15f)
        assertEquals(CompactWingPlacement.SPLIT, place(25f, 20f))
        assertEquals(CompactWingPlacement.SPLIT, place(24.9f, 90f))
        assertEquals(CompactWingPlacement.SPLIT, place(90f, 20f))
        // With 40 dp for a 45 dp pair, keeping a 23 dp left wing preserves more of both items.
        assertEquals(CompactWingPlacement.SPLIT, place(23f, 40f))
        assertEquals(CompactWingPlacement.SPLIT, place(40f, 18f))
        assertEquals(CompactWingPlacement.TRAILING, place(23f, 60f))
        assertEquals(CompactWingPlacement.LEADING, place(60f, 18f))
        assertEquals(CompactWingPlacement.TRAILING, place(0f, 40f))
        assertEquals(CompactWingPlacement.LEADING, place(40f, 0f))
        assertEquals(CompactWingPlacement.SPLIT, place(0f, 0f))
    }

    private fun balancedSplitWings(
        left: Float, right: Float, content: CompactMediaWings, leftReserve: Float, rightReserve: Float,
    ): CompactMediaWings {
        val extraLeft = leftReserve - rightReserve
        val fitted = fitSplitWings(left, right, content, extraLeft)
        val spans = Offset(fitted.leadingDp, fitted.trailingDp)
        val result = balanceBubbleSpans(spans, content.sparePadding(spans), extraLeft)
        return CompactMediaWings(result.x, result.y)
    }

    @Test fun bubblesReplaceOnlyTheSpareSpaceOnTheirSideOfTheCamera() {
        val iconFirst = CompactMediaWings(22f, 49f)
        val iconLast = CompactMediaWings(49f, 22f)
        // One bubble plus its gap exceeds the padding available beside the icon.
        assertEquals(iconFirst, balancedSplitWings(49f, 49f, iconFirst, 34f, 0f))
        assertEquals(iconLast, balancedSplitWings(49f, 49f, iconLast, 0f, 34f))
        // Equal bubbles cancel out. A revealed bubble contributes only the difference.
        assertEquals(CompactMediaWings(49f, 49f), balancedSplitWings(49f, 49f, iconFirst, 34f, 34f))
        assertEquals(CompactMediaWings(35f, 49f), balancedSplitWings(49f, 49f, iconFirst, 48f, 34f))
        assertEquals(CompactMediaWings(49f, 35f), balancedSplitWings(49f, 49f, iconLast, 34f, 48f))
    }

    @Test fun groupBalanceAccountsForWidthAlreadyTakenByStatusIcons() {
        val content = CompactMediaWings(22f, 75f)
        // The left wing has already lost 27 dp. Only another 7 dp needs to go.
        assertEquals(CompactMediaWings(41f, 75f), balancedSplitWings(48f, 75f, content, 34f, 0f))
        assertEquals(CompactMediaWings(18f, 75f), balancedSplitWings(18f, 75f, content, 34f, 0f))
        // Even a cramped opposite side can't make the icon smaller or stretch the label.
        assertEquals(CompactMediaWings(22f, 46f), balancedSplitWings(75f, 46f, content, 34f, 0f))
        assertEquals(CompactMediaWings(46f, 46f), balancedSplitWings(75f, 46f, content, 0f, 0f))
        assertEquals(CompactMediaWings(75f, 46f), balancedSplitWings(75f, 46f, content, 0f, 34f))
        // A large label's readable minimum can exceed the regular width cap.
        assertEquals(CompactMediaWings(82f, 48f), balancedSplitWings(82f, 65f, CompactMediaWings(83f, 22f), 0f, 34f))
        assertEquals(CompactMediaWings(48f, 82f), balancedSplitWings(65f, 82f, CompactMediaWings(22f, 83f), 34f, 0f))
        // A just-promoted bubble may leave both items on one side for a frame.
        val grouped = Offset(66f, 0f)
        assertEquals(grouped, balanceBubbleSpans(grouped, Offset(24f, 0f), 0f))
        assertEquals(Offset(63f, 0f), balanceBubbleSpans(grouped, Offset(24f, 0f), 3f))
    }

    @Test fun compactLabelSizeRespectsShellHeightAndKeepsCounterTransitionsStable() {
        val base = TextStyle(fontSize = 14.sp, lineHeight = 16.sp)
        fun size(text: String, height: Int = 28, scale: Float = 1f) =
            base.forCompactLabel(text, height.dp, Density(3f, scale)).fontSize
        assertEquals(19.sp, size("OK"))
        assertEquals(size("9%"), size("100%"))
        assertEquals(size("9:59"), size("10:00"))
        assertEquals(17.5.sp, size("-10:00"))
        assertEquals(14.sp, size("Pickup"))
        assertEquals(14.sp, size("Longer text"))
        assertEquals(14.sp, size("7", height = 16))
        assertEquals(14.sp, size("7", scale = 1.5f))
        val custom = base.copy(fontSize = 22.sp)
        assertEquals(custom, custom.forCompactLabel("42", 32.dp, Density(3f)))
    }

    @Test fun compactTextFitsSmallPillsAtLargeSystemFontSizes() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 16.sp)
        for (height in listOf(16.dp, 22.dp, 28.dp)) {
            for (scale in listOf(1f, 1.45f, 2f)) {
                val density = Density(2.75f, scale)
                for (label in listOf("7", "10:00", "6.0 GB", "5.0 MB/s", "Your stop is approaching")) {
                    val style = base.forCompactLabel(label, height, density)
                    with(density) {
                        assertTrue(style.fontSize.toDp().value <= height.value * .875f + .01f)
                        assertTrue(style.lineHeight.toDp().value <= height.value + .01f)
                    }
                }
            }
        }
        assertEquals(base, base.forCompactLabel("5.0 MB/s", 28.dp, Density(3f, 1.5f)))
        assertEquals(base, base.forCompactLabel("5.0 MB/s", 0.dp, Density(3f)))
    }

    @Test fun minimumTextSamplesCountCharactersWithoutSplittingEmojiOrAccents() {
        assertEquals("OK", compactTextSample("OK"))
        assertEquals("Pickup", compactTextSample("Pickup in 3 minutes"))
        assertEquals("Start📍", compactTextSample("Start📍 here"))
        assertEquals("Cafe\u0301 2", compactTextSample("Cafe\u0301 24h"))
    }

    @Test fun readableLabelsPreferRoomBeforeOverlappingStatusIcons() {
        val needs = CompactMediaWings(20f, 52f)
        fun place(left: Float, right: Float) = readableWingPlacement(left, right, needs, .1f)
        assertEquals(CompactWingPlacement.SPLIT, place(20f, 52f))
        assertEquals(CompactWingPlacement.LEADING, place(80f, 6f))
        assertEquals(CompactWingPlacement.TRAILING, place(2f, 62f))
        assertEquals(CompactWingPlacement.SPLIT, place(20f, 30f))
        assertEquals(CompactWingPlacement.SPLIT, place(0f, 0f))
        assertEquals(CompactWingPlacement.TRAILING,
            readableWingPlacement(4f, 40f, CompactMediaWings(52f, 0f), .1f))
    }

    @Test fun bubbleFootprintCanMakeSplittingTheLabelCheaperThanStackingEverything() {
        val split = CompactWingPlacement.SPLIT
        val needs = CompactMediaWings(28f, 48f)
        val mirrored = CompactMediaWings(48f, 28f)
        // The pair fits on the clock side alone. Adding even a closed bubble
        // would cover more of the clock than the label covers on the other side.
        assertEquals(CompactWingPlacement.LEADING, readableWingPlacement(88f, 37f, needs, .1f))
        assertEquals(CompactWingPlacement.TRAILING, readableWingPlacement(37f, 88f, mirrored, .1f))
        assertEquals(split, compactStackPlacement(split, 88f, 37f, 14f))
        assertEquals(split, compactStackPlacement(split, 37f, 88f, 14f))
        for (reserve in listOf(31f, 42f, 62f)) {
            assertEquals(split, readableWingPlacement(88f - reserve, 37f, needs, .1f))
            assertEquals(split, readableWingPlacement(37f, 88f - reserve, mirrored, .1f))
        }
        assertEquals(CompactWingPlacement.LEADING, readableWingPlacement(130f - 42f, 37f, needs, .1f))
    }

    @Test fun wideLogoCountsAtItsMeasuredWidthBesideReadableText() {
        val measured = CompactMediaWings(34f, 55f)
        val minimum = CompactMediaWings(0f, 48f)
        val needs = compactSplitRequest(measured, minimum, 28f)
        assertEquals(CompactMediaWings(34f, 48f), needs)
        assertEquals(CompactWingPlacement.SPLIT, readableWingPlacement(69f, 37f, needs, .1f))
        assertEquals(CompactMediaWings(48f, 34f),
            compactSplitRequest(CompactMediaWings(55f, 34f), CompactMediaWings(48f, 0f), 28f))
        assertEquals(CompactMediaWings(28f, 28f), compactSplitRequest(measured, null, 28f))
    }

    @Test fun wideLogoCanUseTheMinimumWingOnEitherSideOfAReadableLabel() {
        val minimumWing = 14f
        fun place(left: Float, right: Float) = readableWingPlacement(
            left, right, CompactMediaWings(34f, 48f), .1f, CompactMediaWings(0f, 6f), iconMinimum = minimumWing,
        )
        assertEquals(CompactWingPlacement.SPLIT, place(23f, 88f))
        assertEquals(CompactWingPlacement.SPLIT, place(15f, 88f))
        assertEquals(CompactWingPlacement.SPLIT, place(14f, 42f))
        assertEquals(CompactWingPlacement.TRAILING, place(13f, 88f))
        assertEquals(CompactWingPlacement.LEADING, place(88f, 41f))
        // When the label itself is crowded, grouping still needs the full logo.
        assertEquals(CompactWingPlacement.SPLIT, place(69f, 37f))
        assertEquals(CompactWingPlacement.SPLIT, readableWingPlacement(
            88f, 15f, CompactMediaWings(48f, 34f), .1f, CompactMediaWings(6f, 0f), iconMinimum = minimumWing,
        ))
    }

    @Test fun bubbleStackStillRespectsFixedSidesAndUnusableGaps() {
        val left = CompactWingPlacement.LEADING
        val right = CompactWingPlacement.TRAILING
        val split = CompactWingPlacement.SPLIT
        assertEquals(left, compactStackPlacement(left, 5f, 90f, 14f))
        assertEquals(right, compactStackPlacement(right, 90f, 5f, 14f))
        assertEquals(left, compactStackPlacement(split, 90f, 5f, 14f))
        assertEquals(right, compactStackPlacement(split, 5f, 90f, 14f))
        assertEquals(split, compactStackPlacement(split, 5f, 5f, 14f))
    }

    @Test fun onlyLabelPaddingMayOverlapBeforeMovingThePair() {
        val needs = CompactMediaWings(28f, 48f)
        val insets = CompactMediaWings(0f, 5f)
        assertEquals(CompactWingPlacement.SPLIT, readableWingPlacement(100f, 43f, needs, .1f, insets))
        assertEquals(CompactWingPlacement.LEADING, readableWingPlacement(100f, 42f, needs, .1f, insets))
        assertEquals(CompactWingPlacement.TRAILING, readableWingPlacement(25f, 100f, needs, .1f, insets))
        assertEquals(CompactWingPlacement.SPLIT, readableWingPlacement(
            43f, 100f, CompactMediaWings(48f, 28f), .1f, CompactMediaWings(5f, 0f),
        ))
    }

    @Test fun oneSidedMarqueeShrinksBeforeTheIconAndStopsAtItsReadableWidth() {
        val requested = CompactMediaWings(20f, 200f)
        val floor = CompactMediaWings(0f, 52f)
        assertEquals(CompactMediaWings(20f, 60f), fitWingsOnOneSide(requested, 80f, floor))
        assertEquals(CompactMediaWings(20f, 52f), fitWingsOnOneSide(requested, 3f, floor))
        assertEquals(36f, fitWingsOnOneSide(requested, 3f, floor, 36f).widthDp, .01f)
        val pair = CompactMediaWings(55f, 52f)
        assertEquals(pair, fitWingsOnOneSide(CompactMediaWings(120f, 210f), 4f, pair))
    }

    @Test fun allSecondaryBubblesStayOnTheAvailableSideInPriorityOrder() {
        val bubbles = listOf("first", "second", "third")
        assertEquals(SecondarySideSplit(emptyList(), bubbles), splitSecondarySlots(bubbles, wingPlacement = CompactWingPlacement.TRAILING))
        assertEquals(SecondarySideSplit(bubbles.reversed(), emptyList()), splitSecondarySlots(bubbles, wingPlacement = CompactWingPlacement.LEADING))
        assertArrayEquals(floatArrayOf(30f, 50f, 30f), fitSecondaryExtentsOnOneSide(listOf(30f, 90f, 30f), 30f, 110f).toFloatArray(), 0.001f)
        assertArrayEquals(floatArrayOf(30f, 30f, 30f), fitSecondaryExtentsOnOneSide(listOf(30f, 90f, 30f), 30f, 60f).toFloatArray(), 0.001f)
        assertEquals(listOf(30f, 30f), fitSecondaryExtentsOnOneSide(listOf(30f, 90f), 30f, 0f))
    }

    @Test fun expandedPanelStaysInsideVerticalEdges() {
        assertEquals(14f, islandPanelPlacement(1000f, 400f, 20f, 10f, 12f, 300f, 200f, true).top)
        assertEquals(186f, islandPanelPlacement(1000f, 400f, 20f, 390f, 12f, 300f, 200f, true).top)
        assertEquals(IslandPanelPlacement(0f, 14f),
            islandPanelPlacement(400f, 1000f, 200f, 20f, 12f, 300f, 200f, false))
    }

    @Test fun activeTouchBoundsFitOnlyExpandedCardWhenExpandedAndClearWhenEmpty() {
        val compact = Rect(120f, 14f, 280f, 46f)
        val secondary = Rect(290f, 14f, 322f, 46f)
        val expanded = Rect(40f, 14f, 360f, 120f)

        // Expanded mode covers only the expanded card itself (not the full 460dp draw window)
        assertEquals(
            listOf(expanded),
            activeIslandTouchBounds(isExpanded = true, expandedBounds = expanded, compactBounds = compact, secondaryBounds = listOf(secondary)),
        )
        // Before expanded bounds measure on frame 0, falls back to compact bounds
        assertEquals(
            listOf(compact),
            activeIslandTouchBounds(isExpanded = true, expandedBounds = null, compactBounds = compact, secondaryBounds = listOf(secondary)),
        )
        // Collapsed / dismissing uses compact + secondary bounds only
        assertEquals(
            listOf(compact, secondary),
            activeIslandTouchBounds(isExpanded = false, expandedBounds = expanded, compactBounds = compact, secondaryBounds = listOf(secondary)),
        )
        // No compact bounds after collapse returns empty so the touch window is removed
        assertTrue(
            activeIslandTouchBounds(isExpanded = false, expandedBounds = expanded, compactBounds = null, secondaryBounds = emptyList()).isEmpty(),
        )
    }

    @Test fun widgetEyedropperIgnoresTransparentPixelsAndExtractsRgb() {
        assertNull(sampleOpaqueRgb(0x00123456))
        assertNull(sampleOpaqueRgb(0x0FABCDEF))
        assertEquals(0x123456, sampleOpaqueRgb(0xFF123456.toInt()))
        assertEquals(0xABCDEF, sampleOpaqueRgb(0x80ABCDEF.toInt()))
    }

    @Test fun cameraDotSwipeDownMatchesVerticalDragThreshold() {
        assertTrue(isCameraDotSwipeDown(dx = 0f, dy = 20f, density = 3f))
        assertTrue(isCameraDotSwipeDown(dx = 25f, dy = 20f, density = 3f))
        assertFalse(isCameraDotSwipeDown(dx = 0f, dy = 15f, density = 3f))
        assertFalse(isCameraDotSwipeDown(dx = 40f, dy = 20f, density = 3f))
        assertFalse(isCameraDotSwipeDown(dx = 0f, dy = -20f, density = 3f))
    }

    @Test fun islandSwipeAxisAllowsDownwardDriftOnSidewaysSwipes() {
        assertNull(islandSwipeAxis(dx = 6f, dy = 8f, slop = 16f))
        assertEquals(IslandSwipeAxis.HORIZONTAL, islandSwipeAxis(dx = -24f, dy = 23f, slop = 16f))
        assertEquals(IslandSwipeAxis.HORIZONTAL, islandSwipeAxis(dx = 15f, dy = 17f, slop = 16f))
        assertEquals(IslandSwipeAxis.VERTICAL, islandSwipeAxis(dx = 8f, dy = 22f, slop = 16f))
        assertEquals(IslandSwipeAxis.VERTICAL, islandSwipeAxis(dx = -7f, dy = -24f, slop = 16f))
    }

    @Test fun compactSwipesWaitForSidewaysMovementAfterAnEarlyDownwardDip() {
        val slop = 16f
        assertNull(compactIslandSwipeAxis(dx = -7f, dy = 22f, slop, canSwipeDown = true))
        assertEquals(
            IslandSwipeAxis.HORIZONTAL,
            compactIslandSwipeAxis(dx = -42f, dy = 29f, slop, canSwipeDown = true),
        )
        assertEquals(
            IslandSwipeAxis.HORIZONTAL,
            compactIslandSwipeAxis(dx = 25f, dy = 40f, slop, canSwipeDown = true),
        )
        assertEquals(
            IslandSwipeAxis.VERTICAL,
            compactIslandSwipeAxis(dx = 7f, dy = 42f, slop, canSwipeDown = true),
        )
        assertEquals(
            IslandSwipeAxis.VERTICAL,
            compactIslandSwipeAxis(dx = 3f, dy = -24f, slop, canSwipeDown = false),
        )

        assertNull(compactIslandSwipeAxis(dx = 6f, dy = 36f, slop, canSwipeDown = false))
        assertEquals(
            IslandSwipeAxis.HORIZONTAL,
            compactIslandSwipeAxis(dx = 19f, dy = 48f, slop, canSwipeDown = false),
        )
    }

    @Test fun compactWingsFollowTheirOwnShellEdges() {
        assertEquals(-18f, compactSwipeWingOffset(100f, -1f, 0.18f, rightEdge = false), 0.001f)
        assertEquals(0f, compactSwipeWingOffset(100f, -1f, 0.18f, rightEdge = true), 0.001f)
        assertEquals(0f, compactSwipeWingOffset(100f, 1f, 0.18f, rightEdge = false), 0.001f)
        assertEquals(18f, compactSwipeWingOffset(100f, 1f, 0.18f, rightEdge = true), 0.001f)
    }

    @Test fun wideIdleSwipeOnlyEnlargesTheTopTargetHorizontally() {
        for (sensitivity in SwipeDownSensitivity.entries) {
            fun zone(wide: Boolean, x: Float = 540f, landscape: Boolean = false) = cameraDotSwipeBounds(
                cameraCenterX = x, cameraCenterY = 66f, cameraRadiusPx = 36f,
                screenWidthPx = 1080f, density = 3f, isLandscape = landscape,
                sensitivity = sensitivity, statusBarBottomPx = 132f, wideIdleSwipe = wide,
            )
            val normal = zone(false)
            val wide = zone(true)
            assertEquals(Rect(normal.left - 144f, 0f, normal.right + 144f, normal.bottom), wide)
            assertEquals(0f, zone(true, x = 40f).left, 0f)
            assertEquals(1080f, zone(true, x = 1040f).right, 0f)
            assertEquals(zone(false, 66f, landscape = true), zone(true, 66f, landscape = true))
        }
    }

    @Test fun cameraDotSwipeBoundsAnchorFlushToEdgeWithGenerousWidth() {
        val portrait = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
        )
        assertEquals(0f, portrait.top, 0f)
        assertEquals(372f, portrait.left, 0f)
        assertEquals(708f, portrait.right, 0f)
        assertEquals(150f, portrait.bottom, 0f)

        val landscapeLeft = cameraDotSwipeBounds(
            cameraCenterX = 66f,
            cameraCenterY = 540f,
            cameraRadiusPx = 36f,
            screenWidthPx = 2400f,
            density = 3f,
            isLandscape = true,
            statusBarBottomPx = 132f,
        )
        assertEquals(0f, landscapeLeft.left, 0f)
        assertEquals(150f, landscapeLeft.right, 0f)
        assertEquals(372f, landscapeLeft.top, 0f)
        assertEquals(708f, landscapeLeft.bottom, 0f)

        // With a 44dp (132px) portrait status bar, the swipe zone extends past it per sensitivity
        val tightBelowStatus = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.TIGHT,
            statusBarBottomPx = 132f,
        )
        val balancedBelowStatus = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.BALANCED,
            statusBarBottomPx = 132f,
        )
        val easyBelowStatus = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.EASY,
            statusBarBottomPx = 132f,
        )
        assertEquals(132f + 12f * 3f, tightBelowStatus.bottom, 0f)
        assertEquals(132f + 20f * 3f, balancedBelowStatus.bottom, 0f)
        assertEquals(132f + 28f * 3f, easyBelowStatus.bottom, 0f)
    }

    @Test fun interactivePullTracksFingerLinearlyWithSoftOverscrollAndVelocityCommit() {
        assertEquals(0f, interactivePullProgress(-20f, 300f), 0f)
        assertEquals(0.5f, interactivePullProgress(150f, 300f), 0.0001f)
        assertEquals(1f, interactivePullProgress(300f, 300f), 0.0001f)
        val overscroll = interactivePullProgress(600f, 300f)
        assertTrue(overscroll > 1f && overscroll < 1.14f)

        // Commit on sufficient pull or fast downward flick; cancel on upward flick
        assertTrue(shouldCommitSwipeDownPull(progress = 0.25f, velocityYPxPerSec = 0f, density = 3f))
        assertFalse(shouldCommitSwipeDownPull(progress = 0.15f, velocityYPxPerSec = 0f, density = 3f))
        assertTrue(shouldCommitSwipeDownPull(progress = 0.08f, velocityYPxPerSec = 700f, density = 3f))
        assertFalse(shouldCommitSwipeDownPull(progress = 0.8f, velocityYPxPerSec = -1200f, density = 3f))
    }

    @Test fun topEdgeCompetitionIncludesTheCutoutMarginAndLargerReportedInsets() {
        assertEquals(48f, topPullGestureLimitPx(insetPx = 0f, cutoutHeightPx = 0, density = 2f), 0f)
        assertEquals(98f, topPullGestureLimitPx(insetPx = 80f, cutoutHeightPx = 74, density = 2f), 0f)
        assertEquals(112f, topPullGestureLimitPx(insetPx = 112f, cutoutHeightPx = 74, density = 2f), 0f)
    }

    @Test fun swipeDownUsesMeasuredTravelWithoutChangingTheReleaseDistanceOnTallCards() {
        val pull = SwipeDownPull(initialDyPx = 36f, triggerRangePx = 120f)
        pull.measureTravel(360f)
        assertEquals(.1f, pull.progress, .0001f)
        assertEquals(.3f, pull.commitProgress, .0001f)
        pull.dragTo(180f)
        assertEquals(.5f, pull.progress, .0001f)
        pull.measureTravel(400f)
        assertEquals(.45f, pull.progress, .0001f)
        assertEquals(2f, pull.releaseVelocity(800f), .0001f)
        pull.dragTo(24f)
        pull.measureTravel(80f)
        assertEquals(.3f, pull.progress, .0001f)
        assertEquals(.2f, pull.commitProgress, .0001f)
    }

    @Test fun overshootingDoesNotLeaveADeadZoneWhenTheFingerReverses() {
        val pull = SwipeDownPull(initialDyPx = 20f, triggerRangePx = 125f)
        pull.measureTravel(200f)
        pull.dragTo(350f)
        val stretched = pull.progress
        assertTrue(stretched in 1.04f..1.09f)
        pull.dragTo(349f)
        assertEquals(stretched - .005f, pull.progress, .0001f)
        pull.dragTo(330f)
        assertEquals(stretched - .1f, pull.progress, .0001f)
        pull.dragTo(60f)
        assertEquals(0f, pull.progress, 0f)
        pull.dragTo(70f)
        assertEquals(.05f, pull.progress, .0001f)
    }

    @Test fun overscrollSurvivesTheFirstLayoutAndStaysBounded() {
        val pull = SwipeDownPull(initialDyPx = 380f, triggerRangePx = 140f)
        pull.measureTravel(240f)
        assertEquals(interactivePullProgress(380f, 240f), pull.progress, .0001f)
        pull.dragTo(6000f)
        assertTrue(pull.progress in 1.05f..1.09f)
        val before = pull.progress
        pull.dragTo(5996f)
        assertEquals(before - 4f / 240f, pull.progress, .0001f)
        pull.dragTo(5800f)
        assertEquals(before - 200f / 240f, pull.progress, .0001f)
    }

    @Test fun resumingAtANewOriginKeepsTheHeldDistance() {
        val pull = SwipeDownPull(initialDyPx = 50f, triggerRangePx = 100f)
        pull.reanchor()
        pull.dragTo(10f)
        pull.measureTravel(200f)
        assertEquals(.3f, pull.progress, .0001f)
        pull.reanchor()
        pull.dragTo(-25f)
        assertEquals(.175f, pull.progress, .0001f)
    }

    @Test fun customIslandDisplayInfoDescribesWidgetsAndSlotsWithoutRequiringName() {
        val empty = CustomIsland("a")
        val emptyInfo = customIslandDisplayInfo(empty) { null }
        assertEquals("Empty island", emptyInfo.title)
        assertEquals("Idle • Tap to add widget", emptyInfo.subtitle)

        val swipeDown = CustomIsland(
            id = "b",
            main = empty.main.copy(width = 320, height = 160, spanFullIsland = true, autoWidth = false),
            components = listOf(
                ca.saboor.larpdot.service.CustomIslandComponent(
                    id = "w10",
                    kind = ca.saboor.larpdot.service.CustomComponentKind.WIDGET,
                    widgetId = 10,
                    height = 160,
                ),
            ),
            visibility = CustomIslandVisibility.SWIPE_DOWN,
        )
        val swipeInfo = customIslandDisplayInfo(swipeDown) {
            CustomIslandWidgetLabels(label = "Weather", appName = "Pixel Weather")
        }
        assertEquals("Weather", swipeInfo.title)
        assertEquals("Swipe down • Pixel Weather • 320×160 dp • Full island", swipeInfo.subtitle)

        val winged = CustomIsland(
            id = "c",
            left = empty.left.copy(icon = CustomIslandIcon.STAR),
            main = empty.main.copy(width = 280, height = 140, autoWidth = false),
            components = listOf(
                ca.saboor.larpdot.service.CustomIslandComponent(
                    id = "w20",
                    kind = ca.saboor.larpdot.service.CustomComponentKind.WIDGET,
                    widgetId = 20,
                    height = 140,
                ),
            ),
            visibility = CustomIslandVisibility.ALWAYS,
        )
        val wingedInfo = customIslandDisplayInfo(winged) {
            CustomIslandWidgetLabels(label = "Clock", appName = "Clock")
        }
        assertEquals("Clock", wingedInfo.title)
        assertEquals("Always • 280×140 dp • Left: Star", wingedInfo.subtitle)
    }

    @Test fun swipeDownSensitivityScalesTouchZoneTriggerAndCommitThresholds() {
        val tightBounds = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.TIGHT,
        )
        val balancedBounds = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.BALANCED,
        )
        val easyBounds = cameraDotSwipeBounds(
            cameraCenterX = 540f,
            cameraCenterY = 66f,
            cameraRadiusPx = 36f,
            screenWidthPx = 1080f,
            density = 3f,
            isLandscape = false,
            sensitivity = SwipeDownSensitivity.EASY,
        )
        assertTrue(tightBounds.width < balancedBounds.width)
        assertTrue(balancedBounds.width < easyBounds.width)
        assertTrue(tightBounds.bottom < balancedBounds.bottom)
        assertTrue(balancedBounds.bottom < easyBounds.bottom)

        // Small 15px downward drag at density=3 (5dp): triggers Easy, not Balanced or Tight
        assertTrue(isCameraDotSwipeDown(dx = 0f, dy = 15f, density = 3f, sensitivity = SwipeDownSensitivity.EASY))
        assertFalse(isCameraDotSwipeDown(dx = 0f, dy = 15f, density = 3f, sensitivity = SwipeDownSensitivity.BALANCED))
        assertFalse(isCameraDotSwipeDown(dx = 0f, dy = 15f, density = 3f, sensitivity = SwipeDownSensitivity.TIGHT))

        // Shallow pull progress 0.16 with zero velocity: commits on Easy, snaps back on Balanced & Tight
        assertTrue(shouldCommitSwipeDownPull(progress = 0.16f, velocityYPxPerSec = 0f, density = 3f, sensitivity = SwipeDownSensitivity.EASY))
        assertFalse(shouldCommitSwipeDownPull(progress = 0.16f, velocityYPxPerSec = 0f, density = 3f, sensitivity = SwipeDownSensitivity.BALANCED))
        assertFalse(shouldCommitSwipeDownPull(progress = 0.25f, velocityYPxPerSec = 0f, density = 3f, sensitivity = SwipeDownSensitivity.TIGHT))
        assertTrue(shouldCommitSwipeDownPull(progress = 0.32f, velocityYPxPerSec = 0f, density = 3f, sensitivity = SwipeDownSensitivity.TIGHT))

        assertEquals(SwipeDownSensitivity.EASY, SwipeDownSensitivity.fromKey("easy"))
        assertEquals(SwipeDownSensitivity.TIGHT, SwipeDownSensitivity.fromKey("TIGHT"))
        assertEquals(SwipeDownSensitivity.BALANCED, SwipeDownSensitivity.fromKey("unknown"))
    }

    @Test fun expandedHeaderArtworkMatchesStartPaddingAndCentersSongInfo() {
        // When camera cutout sits above startPadding (or landscape), top padding == left padding and size matches info height
        val flush = expandedHeaderArtworkLayout(
            startPaddingDp = 24f,
            topContentInsetDp = 20f,
            cutoutStartDp = 178f,
            baseArtworkSizeDp = 56f,
            infoHeightDp = 86f,
            maxWidthForArtworkDp = 140f,
        )
        assertEquals(24f, flush.artworkTopDp, 0.001f)
        assertEquals(86f, flush.artworkSizeDp, 0.001f)
        assertEquals(24f, flush.infoTopDp, 0.001f)

        // When camera cutout pushes song info down past startPadding (e.g. 30dp vs 22dp on iPhone),
        // artwork expands by 2x the gap so song info remains centered vertically against the artwork
        val iphoneWithCutout = expandedHeaderArtworkLayout(
            startPaddingDp = 22f,
            topContentInsetDp = 30f,
            cutoutStartDp = 178f,
            baseArtworkSizeDp = 64f,
            infoHeightDp = 76f,
            maxWidthForArtworkDp = 160f,
        )
        assertEquals(22f, iphoneWithCutout.artworkTopDp, 0.001f)
        assertEquals(92f, iphoneWithCutout.artworkSizeDp, 0.001f)
        assertEquals(30f, iphoneWithCutout.infoTopDp, 0.001f)
        assertEquals(
            iphoneWithCutout.artworkTopDp + iphoneWithCutout.artworkSizeDp / 2f,
            iphoneWithCutout.infoTopDp + 76f / 2f,
            0.001f,
        )

        // Short song info still stays centered within base artwork size (or grown size when camera clears)
        val shortInfo = expandedHeaderArtworkLayout(
            startPaddingDp = 24f,
            topContentInsetDp = 0f,
            cutoutStartDp = 178f,
            baseArtworkSizeDp = 56f,
            infoHeightDp = 32f,
            maxWidthForArtworkDp = 140f,
        )
        assertEquals(24f, shortInfo.artworkTopDp, 0.001f)
        assertEquals(56f, shortInfo.artworkSizeDp, 0.001f)
        assertEquals(36f, shortInfo.infoTopDp, 0.001f)

        // Below a dedicated top-chip row (e.g., top-left chip), header adds no extra top padding above artwork
        val belowTopRow = expandedHeaderArtworkLayout(
            startPaddingDp = 22f,
            topContentInsetDp = 0f,
            cutoutStartDp = 178f,
            baseArtworkSizeDp = 64f,
            infoHeightDp = 44f,
            maxWidthForArtworkDp = 140f,
            topPaddingDp = 0f,
        )
        assertEquals(0f, belowTopRow.artworkTopDp, 0.001f)
        assertEquals(64f, belowTopRow.artworkSizeDp, 0.001f)
        assertEquals(10f, belowTopRow.infoTopDp, 0.001f)
    }

    @Test fun symmetricMinimizedMusicSideHelpersResolveSecondaryAndInfo() {
        assertEquals(
            OverlayPreferences.MinimizedMusicSideContent.VISUALIZER,
            secondaryMusicTrailingSide(
                leftSide = OverlayPreferences.MinimizedMusicSideContent.VISUALIZER,
                rightSide = OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART,
            ),
        )
        assertEquals(
            OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
            secondaryMusicTrailingSide(
                leftSide = OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART,
                rightSide = OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
            ),
        )
        assertEquals(
            OverlayPreferences.MinimizedMusicTimestamp.REMAINING,
            timestampForMusicSide(OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT),
        )
        assertEquals(
            OverlayPreferences.MinimizedMusicTimestamp.ELAPSED,
            timestampForMusicSide(OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED),
        )
        assertEquals(
            OverlayPreferences.MinimizedMusicTimestamp.NONE,
            timestampForMusicSide(OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART),
        )
        assertEquals(
            CompactMusicRightInfo.TITLE,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE, hasTitle = true),
        )
        assertEquals(
            CompactMusicRightInfo.NONE,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE, hasTitle = false),
        )
        assertEquals(
            CompactMusicRightInfo.TIMESTAMP,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT, hasTitle = true),
        )
        assertEquals(
            CompactMusicRightInfo.TIMESTAMP,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED, hasTitle = true),
        )
        assertEquals(
            CompactMusicRightInfo.VISUALIZER,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.VISUALIZER, hasTitle = true),
        )
        assertEquals(
            CompactMusicRightInfo.NONE,
            compactMusicRightInfoForSide(OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART, hasTitle = true),
        )
    }

    @Test fun expandedTopChipSlotsDodgeCenterAndCornerCutouts() {
        // Center punch-hole: even when only top-right chip is present, it stays strictly right of the camera.
        val topRightOnly = computeExpandedTopChipSlots(
            cardWidthDp = 360f,
            horizontalPaddingDp = 22f,
            topContentInsetDp = 36f,
            cutoutStartDp = 167f,
            cutoutSpanDp = 26f,
            hasTopLeft = false,
            hasTopRight = true,
        )
        assertFalse(topRightOnly.belowCamera)
        assertEquals(137f, topRightOnly.leftSlotWidthDp, 0.001f)
        assertEquals(42f, topRightOnly.centerGapDp, 0.001f)
        assertEquals(137f, topRightOnly.rightSlotWidthDp, 0.001f)

        // Wide pill cutout shrinks both top slots so neither touches the camera pill.
        val widePill = computeExpandedTopChipSlots(
            cardWidthDp = 360f,
            horizontalPaddingDp = 22f,
            topContentInsetDp = 36f,
            cutoutStartDp = 135f,
            cutoutSpanDp = 90f,
            hasTopLeft = true,
            hasTopRight = true,
        )
        assertFalse(widePill.belowCamera)
        assertEquals(105f, widePill.leftSlotWidthDp, 0.001f)
        assertEquals(106f, widePill.centerGapDp, 0.001f)
        assertEquals(105f, widePill.rightSlotWidthDp, 0.001f)

        // Left-corner cutout colliding with a requested top-left chip drops the chip row cleanly below the camera.
        val cornerCutout = computeExpandedTopChipSlots(
            cardWidthDp = 360f,
            horizontalPaddingDp = 22f,
            topContentInsetDp = 36f,
            cutoutStartDp = 20f,
            cutoutSpanDp = 26f,
            hasTopLeft = true,
            hasTopRight = false,
        )
        assertTrue(cornerCutout.belowCamera)
        assertEquals(316f, cornerCutout.leftSlotWidthDp, 0.001f)
        assertEquals(0f, cornerCutout.centerGapDp, 0.001f)

        // No camera overlap at top (e.g., landscape): full width available without a center gap.
        val noCutout = computeExpandedTopChipSlots(
            cardWidthDp = 360f,
            horizontalPaddingDp = 22f,
            topContentInsetDp = 0f,
            cutoutStartDp = 167f,
            cutoutSpanDp = 26f,
            hasTopLeft = false,
            hasTopRight = true,
        )
        assertFalse(noCutout.belowCamera)
        assertEquals(0f, noCutout.leftSlotWidthDp, 0.001f)
        assertEquals(316f, noCutout.rightSlotWidthDp, 0.001f)

        // Detached Up Next island tucks cleanly inside the main card's rounded corners
        assertEquals(298.4f, computeUpNextWidthDp(mainWidthDp = 340f, mainCornerRadiusDp = 32f), 0.01f)
        assertEquals(160f, computeUpNextWidthDp(mainWidthDp = 180f, mainCornerRadiusDp = 28f), 0.01f)
    }
}
