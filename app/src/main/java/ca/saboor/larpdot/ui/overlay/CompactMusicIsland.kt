package ca.saboor.larpdot.ui.overlay

import ca.saboor.larpdot.ui.theme.LarpIcons
import androidx.compose.ui.text.style.TextAlign
import ca.saboor.larpdot.ui.components.MarqueeText
import ca.saboor.larpdot.ui.components.RollingMarqueeText
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.visualizer.BpmDetector
import ca.saboor.larpdot.visualizer.rememberBpmPulse
import kotlin.math.roundToInt
import ca.saboor.larpdot.ui.theme.LarpMotion

@Composable
internal fun compactMusicWingTextStyle(): androidx.compose.ui.text.TextStyle {
    return MaterialTheme.typography.labelMedium.copy(
        fontSize = 14.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun AnnouncementTrackText(
    title: String,
    artist: String,
    accentColor: Color,
    titleFontSize: Float,
    artistFontSize: Float,
    fadeWidth: Dp,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
) {
    val wingWeight = FontWeight.Bold
    val resolvedFamily = fontFamily ?: androidx.compose.ui.text.font.FontFamily.Default
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MarqueeText(
            text = title.ifBlank { "Playing Track" },
            modifier = Modifier.morphingIslandText(SharedIslandText.TRACK_TITLE.takeIf { title.isNotBlank() }),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = wingWeight,
                fontSize = titleFontSize.sp,
                fontFamily = resolvedFamily,
            ),
            textAlign = TextAlign.Center,
            fadeWidth = fadeWidth,
            initialDelayMillis = 600,
            repeatDelayMillis = 1000,
            velocity = 35.dp,
            minFontSize = 10.sp,
        )
        MarqueeText(
            text = artist.ifBlank { "Media Player" },
            modifier = Modifier.morphingIslandText(SharedIslandText.TRACK_ARTIST.takeIf { artist.isNotBlank() }),
            color = accentColor.copy(alpha = 0.95f),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = artistFontSize.sp,
                fontWeight = wingWeight,
                fontFamily = resolvedFamily,
            ),
            textAlign = TextAlign.Center,
            fadeWidth = fadeWidth,
            initialDelayMillis = 600,
            repeatDelayMillis = 1000,
            velocity = 35.dp,
            minFontSize = 9.5.sp,
        )
    }
}

@Composable
private fun CompactMusicNestedArtwork(
    bitmap: Bitmap,
    size: Dp,
    shape: Shape,
    artworkAnchor: ArtworkAnchor?,
    modifier: Modifier = Modifier,
    queuedArtwork: Bitmap? = null,
    artworkSwipe: TrackArtworkSwipe? = null,
) {
    SwipeableTrackArtwork(
        artwork = bitmap,
        queuedArtwork = queuedArtwork,
        swipe = artworkSwipe,
        modifier = modifier
            .size(size)
            .clip(shape)
            .artworkTile(
                artworkAnchor,
                ArtworkStyle(shape = shape),
            ),
    ) { artwork, tileModifier, _ ->
        Image(remember(artwork) { artwork.asImageBitmap() }, null, tileModifier, contentScale = ContentScale.Crop)
    }
}

private val BasicFadedLeadingStops = arrayOf(0.00f to Color.White, 1.00f to Color.Transparent)
private val BasicFadedTrailingStops = arrayOf(0.00f to Color.Transparent, 1.00f to Color.White)

@Composable
private fun CompactMusicBasicFadedArtwork(
    bitmap: Bitmap,
    isLandscape: Boolean,
    artworkAnchor: ArtworkAnchor?,
    modifier: Modifier = Modifier,
    isTrailing: Boolean = false,
    queuedArtwork: Bitmap? = null,
    artworkSwipe: TrackArtworkSwipe? = null,
) {
    val stops = if (isTrailing) BasicFadedTrailingStops else BasicFadedLeadingStops
    SwipeableTrackArtwork(
        artwork = bitmap,
        queuedArtwork = queuedArtwork,
        swipe = artworkSwipe,
        modifier = modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val fadeBrush = if (isLandscape) {
                    Brush.verticalGradient(colorStops = stops)
                } else {
                    Brush.horizontalGradient(colorStops = stops)
                }
                onDrawWithContent {
                    drawContent()
                    drawRect(
                        brush = fadeBrush,
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
            .artworkTile(
                artworkAnchor,
                ArtworkStyle(fadeVertically = isLandscape),
            ),
    ) { artwork, tileModifier, _ ->
        Image(remember(artwork) { artwork.asImageBitmap() }, null, tileModifier, contentScale = ContentScale.Crop)
    }
}

@Composable
private fun CompactMusicBlendedArtwork(
    bitmap: Bitmap,
    isLandscape: Boolean,
    dotRadiusPx: Float,
    artworkAnchor: ArtworkAnchor?,
    modifier: Modifier = Modifier,
    extraBleedDp: Dp = 6.dp,
    isTrailing: Boolean = false,
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val side = minOf(imageBitmap.width, imageBitmap.height)
    val cropX = (imageBitmap.width - side) / 2
    val cropY = (imageBitmap.height - side) / 2
    val eighth = (side / 8).coerceAtLeast(1)
    val blurDirection = when {
        isLandscape && isTrailing -> 5
        isLandscape -> 1
        isTrailing -> 4
        else -> 0
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (extraBleedDp > 0.dp) {
                    Modifier.layout { measurable, constraints ->
                        val extraPx = extraBleedDp.roundToPx()
                        if (isLandscape) {
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minHeight = (constraints.maxHeight + extraPx).coerceAtLeast(0),
                                    maxHeight = (constraints.maxHeight + extraPx).coerceAtLeast(0),
                                ),
                            )
                            layout(placeable.width.coerceAtLeast(0), constraints.maxHeight.coerceAtLeast(0)) {
                                placeable.place(0, if (isTrailing) -extraPx else 0)
                            }
                        } else {
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minWidth = (constraints.maxWidth + extraPx).coerceAtLeast(0),
                                    maxWidth = (constraints.maxWidth + extraPx).coerceAtLeast(0),
                                ),
                            )
                            layout(constraints.maxWidth.coerceAtLeast(0), placeable.height.coerceAtLeast(0)) {
                                placeable.place(if (isTrailing) -extraPx else 0, 0)
                            }
                        }
                    }
                } else Modifier
            )
            .progressiveBlur(
                direction = blurDirection,
                startFraction = 0.65f,
                maxBlurDp = 24.dp,
                dotRadiusPx = dotRadiusPx,
            )
            .artworkTile(artworkAnchor, firstSquare = !isTrailing),
    ) {
        val artSize = if (isLandscape) size.width else size.height
        val wingLength = if (isLandscape) size.height else size.width
        val reflection = (wingLength - artSize).coerceAtLeast(0f)
        if (reflection > 0.5f) {
            val reflectionStart = if (isTrailing) 0f else artSize
            val sourceInset = if (isTrailing) 0 else side - eighth
            val pivot = reflectionStart + reflection / 2f
            if (isLandscape) {
                scale(scaleX = 1f, scaleY = -1f, pivot = Offset(artSize / 2f, pivot)) {
                    drawImage(
                        imageBitmap,
                        srcOffset = IntOffset(cropX, cropY + sourceInset),
                        srcSize = IntSize(side, eighth),
                        dstOffset = IntOffset(0, reflectionStart.roundToInt()),
                        dstSize = IntSize(artSize.roundToInt(), reflection.roundToInt()),
                    )
                }
            } else {
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(pivot, artSize / 2f)) {
                    drawImage(
                        imageBitmap,
                        srcOffset = IntOffset(cropX + sourceInset, cropY),
                        srcSize = IntSize(eighth, side),
                        dstOffset = IntOffset(reflectionStart.roundToInt(), 0),
                        dstSize = IntSize(reflection.roundToInt(), artSize.roundToInt()),
                    )
                }
            }
        }
        if (artworkAnchor?.isMoving() != true) {
            val artStart = if (isTrailing) reflection.roundToInt() else 0
            drawImage(
                imageBitmap,
                srcOffset = IntOffset(cropX, cropY),
                srcSize = IntSize(side, side),
                dstOffset = if (isLandscape) IntOffset(0, artStart) else IntOffset(artStart, 0),
                dstSize = IntSize(artSize.roundToInt(), artSize.roundToInt()),
            )
        }
    }
}

internal val compactVisualizerHeight = 13.5.dp
internal val secondaryVisualizerHeight = 11.5.dp

// The outer bar needs its own clearance, independent of the artwork and its progress ring.
internal fun compactVisualizerInset(thickness: Dp): Dp = compactOuterInset(thickness) + 1.dp

internal fun compactMusicInfoInset(thickness: Dp, fullBleed: Boolean, hasRing: Boolean): Dp {
    val size = when {
        fullBleed -> (thickness - 8.dp).coerceIn(12.dp, 20.dp)
        hasRing -> compactCircleDiameter(thickness)
        else -> compactNestedArtworkSize(thickness, minimum = 14.dp)
    }
    return compactEndInset(thickness, size)
}

internal fun secondaryMusicInsets(
    thickness: Dp,
    fullBleed: Boolean,
    hasRing: Boolean,
    visualizer: Boolean,
): CompactInsets {
    val info = compactMusicInfoInset(thickness, fullBleed, hasRing)
    return CompactInsets(
        leading = if (fullBleed) 0.dp else info,
        trailing = if (visualizer) compactVisualizerInset(thickness) else info,
    )
}

@Composable
private fun CompactMusicArtworkPlaceholder(
    albumArtStyle: OverlayPreferences.AlbumArtStyle,
    nestedShape: OverlayPreferences.NestedAlbumArtShape,
    nestedRotation: Float,
    placeholderSize: Dp,
    modifier: Modifier = Modifier,
) {
    val materialYouPrimary = MaterialTheme.colorScheme.primary
    val placeholderShape = if (albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED) {
        nestedAlbumArtShape(nestedShape, nestedRotation)
    } else {
        RoundedCornerShape(6.dp)
    }
    Box(
        modifier = modifier
            .size(placeholderSize)
            .clip(placeholderShape)
            .background(materialYouPrimary.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = LarpIcons.MusicNote,
            contentDescription = "Music artwork placeholder",
            tint = materialYouPrimary,
            modifier = Modifier.size(placeholderSize * 0.58f),
        )
    }
}

@Composable
internal fun SecondaryMusicDotContent(
    mediaInfo: MediaTrackInfo,
    bubbleWidth: Dp,
    bubbleHeight: Dp,
    bubbleThickness: Dp,
    isMiniPill: Boolean,
    isLandscape: Boolean,
    artworkAnchor: ArtworkAnchor? = null,
    artworkSwipe: TrackArtworkSwipe? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    albumArtStyle: OverlayPreferences.AlbumArtStyle = rememberMinimizedArtworkStyle(),
    nestedShape: OverlayPreferences.NestedAlbumArtShape = OverlayPreferences.minimizedAlbumArtShapeFlow.collectAsState().value,
    nestedRotation: Float = OverlayPreferences.minimizedAlbumArtRotationFlow.collectAsState().value,
    showProgressRing: Boolean = OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState().value,
    announcement: CompactAnnouncementText? = null,
    announcementTrailingExtent: Dp = 0.dp,
) {
    val artworkShape = nestedAlbumArtShape(nestedShape, nestedRotation)
    val density = LocalDensity.current
    val dotRadiusPx = with(density) { (bubbleThickness / 2f).toPx() }
    val extraSpan = if (isLandscape) (bubbleHeight - bubbleWidth).coerceAtLeast(0.dp) else (bubbleWidth - bubbleHeight).coerceAtLeast(0.dp)
    val isPillShaped = (isMiniPill || announcement != null) && extraSpan > 4.dp
    val ringDiameter = compactCircleDiameter(bubbleThickness)
    val hasMusicProgressRing = showProgressRing && mediaInfo.hasMedia && mediaInfo.durationMs > 0L
    val iconScale = (minOf(bubbleWidth, bubbleHeight) / bubbleThickness).coerceIn(0f, 1f)
    val nestedArtSize = compactNestedArtworkSize(bubbleThickness, minimum = 14.dp)
    val leadingSize = if (hasMusicProgressRing) ringDiameter else nestedArtSize
    val accentColor = if (mediaInfo.albumArt == null) MaterialTheme.colorScheme.primary else mediaInfo.dominantColor
    val livePositionMs = rememberLiveMediaPositionMs(mediaInfo)
    val musicProgressProvider: () -> Float = {
        if (mediaInfo.durationMs > 0L) (livePositionMs.value.toFloat() / mediaInfo.durationMs).coerceIn(0f, 1f) else 0f
    }

    val leftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val bandCount by OverlayPreferences.waveformBandCountFlow.collectAsState()
    val barWidth by OverlayPreferences.waveformBarWidthFlow.collectAsState()
    val barSpacing by OverlayPreferences.waveformBarSpacingFlow.collectAsState()
    val trailingSide = secondaryMusicTrailingSide(leftSide, rightSide)
    val trailingInfo = compactMusicRightInfoForSide(trailingSide, mediaInfo.title.isNotBlank())
    val trailingTimestamp = timestampForMusicSide(trailingSide)
    val trailingContent = @Composable {
        CompactMusicRightInfoContent(
            trailingInfo, mediaInfo, livePositionMs, trailingTimestamp, isLandscape, bandCount, barWidth, barSpacing,
            visualizerAnchor, thickness = bubbleThickness, maxHeightDp = secondaryVisualizerHeight.value,
        )
    }

    val albumArt = mediaInfo.albumArt
    val queuedArtwork = mediaInfo.upNext?.albumArt
    val isEdgeToEdgeArtwork = albumArt != null && albumArtStyle != OverlayPreferences.AlbumArtStyle.NESTED
    val insets = secondaryMusicInsets(
        bubbleThickness, isEdgeToEdgeArtwork, hasMusicProgressRing, trailingInfo == CompactMusicRightInfo.VISUALIZER,
    )
    val leadingSwipe = if (isPillShaped) Modifier.swipeAnchoredWing(trailing = false)
        else Modifier.swipeAnchoredBubbleCenter()

    if (isEdgeToEdgeArtwork) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (albumArtStyle) {
                OverlayPreferences.AlbumArtStyle.BASIC_FADED -> {
                    CompactMusicBasicFadedArtwork(
                        bitmap = albumArt,
                        queuedArtwork = queuedArtwork,
                        artworkSwipe = artworkSwipe,
                        isLandscape = isLandscape,
                        artworkAnchor = artworkAnchor,
                        modifier = if (isLandscape) {
                            Modifier
                                .align(if (isPillShaped) Alignment.TopCenter else Alignment.Center)
                                .fillMaxWidth()
                                .aspectRatio(1f, matchHeightConstraintsFirst = false)
                        } else {
                            Modifier
                                .align(if (isPillShaped) Alignment.CenterStart else Alignment.Center)
                                .fillMaxHeight()
                                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .then(leadingSwipe)
                        },
                    )
                }
                OverlayPreferences.AlbumArtStyle.FULL_BACKGROUND,
                OverlayPreferences.AlbumArtStyle.BLENDED -> {
                    SwipeableTrackArtwork(
                        albumArt, queuedArtwork, artworkSwipe, Modifier.fillMaxSize().then(leadingSwipe),
                    ) { bitmap, slide, current ->
                        val anchor = artworkAnchor.takeIf { current }
                        if (isPillShaped) {
                            CompactMusicBlendedArtwork(
                                bitmap = bitmap,
                                isLandscape = isLandscape,
                                dotRadiusPx = dotRadiusPx,
                                artworkAnchor = anchor,
                                extraBleedDp = 0.dp,
                                modifier = slide,
                            )
                        } else {
                            Image(
                                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                                contentDescription = if (current) "Music Artwork" else null,
                                modifier = slide.artworkTile(anchor, ArtworkStyle(shape = CircleShape)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
                OverlayPreferences.AlbumArtStyle.NESTED -> Unit
            }
            if (hasMusicProgressRing) {
                Box(
                    modifier = Modifier
                        .align(
                            when {
                                !isPillShaped -> Alignment.Center
                                isLandscape -> Alignment.TopCenter
                                else -> Alignment.CenterStart
                            }
                        )
                        .size(bubbleThickness)
                        .then(leadingSwipe),
                    contentAlignment = Alignment.Center,
                ) {
                    CompactMusicProgressRing(
                        progressProvider = musicProgressProvider,
                        accentColor = accentColor,
                        shape = CircleShape,
                        artworkAnchor = artworkAnchor,
                        modifier = Modifier.size(ringDiameter),
                    )
                }
            }
            if (announcement != null) {
                SecondaryAnnouncementWings(
                    announcement, accentColor, isLandscape, bubbleThickness, announcementTrailingExtent,
                    trailingInset = insets.trailing,
                    leading = {},
                    trailing = trailingContent,
                    scrim = albumArtStyle != OverlayPreferences.AlbumArtStyle.BASIC_FADED,
                )
            } else if (isPillShaped) {
                val artExtent = bubbleThickness + compactContentGap
                Box(
                    modifier = Modifier
                        .align(if (isLandscape) Alignment.BottomCenter else Alignment.CenterEnd)
                        .swipeAnchoredWing(trailing = true)
                        .padding(
                            top = if (isLandscape) artExtent else 0.dp,
                            start = if (!isLandscape) artExtent else 0.dp,
                            bottom = if (isLandscape) insets.trailing else 0.dp,
                            end = if (!isLandscape) insets.trailing else 0.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    trailingContent()
                }
            }
        }
        return
    }

    val leadingContent = @Composable {
        val innerArtSize = if (hasMusicProgressRing) leadingSize - 5.dp else nestedArtSize
        val leadingShape = if (albumArt != null || albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED) {
            artworkShape
        } else {
            RoundedCornerShape(6.dp)
        }
        val artworkNode = @Composable {
            if (albumArt != null) {
                CompactMusicNestedArtwork(
                    bitmap = albumArt,
                    queuedArtwork = queuedArtwork,
                    artworkSwipe = artworkSwipe,
                    size = innerArtSize,
                    shape = artworkShape,
                    artworkAnchor = artworkAnchor,
                )
            } else {
                CompactMusicArtworkPlaceholder(
                    albumArtStyle = albumArtStyle,
                    nestedShape = nestedShape,
                    nestedRotation = nestedRotation,
                    placeholderSize = innerArtSize,
                )
            }
        }
        if (hasMusicProgressRing) {
            Box(
                modifier = Modifier.size(leadingSize),
                contentAlignment = Alignment.Center,
            ) {
                artworkNode()
                CompactMusicProgressRing(
                    progressProvider = musicProgressProvider,
                    accentColor = accentColor,
                    shape = leadingShape,
                    artworkAnchor = artworkAnchor,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            artworkNode()
        }
    }

    if (announcement != null) {
        SecondaryAnnouncementWings(
            announcement, accentColor, isLandscape, bubbleThickness, announcementTrailingExtent,
            trailingInset = insets.trailing,
            leading = leadingContent,
            trailing = trailingContent,
        )
        return
    }

    if (isLandscape) {
        Column(
            modifier = Modifier.fillMaxSize().padding(
                top = if (isPillShaped) insets.leading else 0.dp,
                bottom = if (isPillShaped) insets.trailing else 0.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (isPillShaped) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.islandSpread().scale(iconScale),
                contentAlignment = Alignment.Center,
            ) {
                leadingContent()
            }
            if (isPillShaped) {
                Box(Modifier.islandSpread().padding(top = compactContentGap), contentAlignment = Alignment.Center) {
                    trailingContent()
                }
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxSize().padding(
                start = if (isPillShaped) insets.leading else 0.dp,
                end = if (isPillShaped) insets.trailing else 0.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isPillShaped) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Box(
                modifier = leadingSwipe.scale(iconScale),
                contentAlignment = Alignment.Center,
            ) {
                leadingContent()
            }
            if (isPillShaped) {
                Box(Modifier.swipeAnchoredWing(trailing = true).padding(start = compactContentGap), contentAlignment = Alignment.Center) {
                    trailingContent()
                }
            }
        }
    }
}

@Composable
internal fun CompactIslandContent(
    mediaInfo: MediaTrackInfo,
    cutoutDiameterDp: Dp,
    modifier: Modifier = Modifier,
    albumArtStyle: OverlayPreferences.AlbumArtStyle = rememberMinimizedArtworkStyle(),
    nestedShape: OverlayPreferences.NestedAlbumArtShape = OverlayPreferences.minimizedAlbumArtShapeFlow.collectAsState().value,
    nestedRotation: Float = OverlayPreferences.minimizedAlbumArtRotationFlow.collectAsState().value,
    showDominantGlow: Boolean = OverlayPreferences.showMinimizedDominantColorGlowFlow.collectAsState().value,
    waveformBandCount: Int = OverlayPreferences.waveformBandCountFlow.collectAsState().value,
    waveformBarWidth: Float = OverlayPreferences.waveformBarWidthFlow.collectAsState().value,
    waveformBarSpacing: Float = OverlayPreferences.waveformBarSpacingFlow.collectAsState().value,
    bpmPulseEnabled: Boolean = OverlayPreferences.minimizedBpmPulseEnabledFlow.collectAsState().value,
    pulseAmount: Float = OverlayPreferences.pulseAmountFlow.collectAsState().value,
    isSongAnnouncement: Boolean = false,
    trailingWingFraction: Float = 0.5f,
    artworkAnchor: ArtworkAnchor? = null,
    artworkSwipe: TrackArtworkSwipe? = null,
    visualizerAnchor: IslandElementAnchor? = null,
    showProgressRing: Boolean = OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState().value,
    progressProvider: (() -> Float)? = null,
    onAlbumArtClick: (() -> Unit)? = null,
    onRightWingClick: (() -> Unit)? = null,
    onBackgroundClick: (() -> Unit)? = null,
    highlightAlbumArt: Boolean = false,
    highlightRightWing: Boolean = false,
    cutoutSpan: Dp = cutoutDiameterDp,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
    wingGap: Dp = 0.dp,
) {
    val artworkShape = nestedAlbumArtShape(nestedShape, nestedRotation)
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val materialYouPrimary = MaterialTheme.colorScheme.primary
    val accentColor = if (mediaInfo.albumArt == null) materialYouPrimary else mediaInfo.dominantColor
    val dotRadiusPx = with(density) { (cutoutDiameterDp / 2f).toPx() }
    val announcementAlpha by animateFloatAsState(
        targetValue = if (isSongAnnouncement) 1f else 0f,
        animationSpec = LarpMotion.fade(if (isSongAnnouncement) 160 else 180),
        label = "announcement_text_alpha",
    )
    val showAnnouncementText = isSongAnnouncement || announcementAlpha > 0.01f

    val liveMediaPositionMs = rememberLiveMediaPositionMs(mediaInfo, useLiveStream = progressProvider == null)
    val musicProgressProvider: () -> Float = progressProvider ?: {
        if (mediaInfo.durationMs > 0L) (liveMediaPositionMs.value.toFloat() / mediaInfo.durationMs).coerceIn(0f, 1f) else 0f
    }
    val hasMusicProgressRing = showProgressRing && mediaInfo.hasMedia && mediaInfo.durationMs > 0L
    val compactRingDiameter = compactCircleDiameter(cutoutDiameterDp)
    val infoInset = compactMusicInfoInset(
        cutoutDiameterDp, mediaInfo.albumArt != null && albumArtStyle != OverlayPreferences.AlbumArtStyle.NESTED,
        hasMusicProgressRing,
    )
    val glowAlphaProvider = rememberCompactGlowAlpha(mediaInfo, liveMediaPositionMs, bpmPulseEnabled, pulseAmount)

    val leftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val leftHasArt = leftSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART
    val rightHasArt = rightSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART
    val leftHasViz = leftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val rightHasViz = rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val leftArtworkAnchor = if (leftHasArt) artworkAnchor else null
    val rightArtworkAnchor = if (rightHasArt && !leftHasArt) artworkAnchor else null
    val rightVisualizerAnchor = if (rightHasViz) visualizerAnchor else null
    val leftVisualizerAnchor = if (leftHasViz && !rightHasViz) visualizerAnchor else null

    val containerModifier = modifier
        .fillMaxSize()
        .then(if (onBackgroundClick != null) Modifier.clickable(onClick = onBackgroundClick) else Modifier)

    val leftWingInteraction = Modifier
        .then(if (onAlbumArtClick != null) Modifier.clickable(onClick = onAlbumArtClick) else Modifier)
        .then(
            if (highlightAlbumArt) Modifier.border(
                1.5.dp,
                materialYouPrimary,
                if (isLandscape) {
                    RoundedCornerShape(topStart = cutoutDiameterDp / 2f, topEnd = cutoutDiameterDp / 2f)
                } else {
                    RoundedCornerShape(topStart = cutoutDiameterDp / 2f, bottomStart = cutoutDiameterDp / 2f)
                },
            ) else Modifier
        )

    val rightWingInteraction = Modifier
        .then(if (onRightWingClick != null) Modifier.clickable(onClick = onRightWingClick) else Modifier)
        .then(
            if (highlightRightWing) Modifier.border(
                1.5.dp,
                materialYouPrimary,
                if (isLandscape) {
                    RoundedCornerShape(bottomStart = cutoutDiameterDp / 2f, bottomEnd = cutoutDiameterDp / 2f)
                } else {
                    RoundedCornerShape(topEnd = cutoutDiameterDp / 2f, bottomEnd = cutoutDiameterDp / 2f)
                },
            ) else Modifier
        )

    @Composable
    fun RenderMusicWing(
        sideContent: OverlayPreferences.MinimizedMusicSideContent,
        isTrailing: Boolean,
        wingModifier: Modifier,
        wingArtworkAnchor: ArtworkAnchor?,
        wingVisualizerAnchor: IslandElementAnchor?,
    ) {
        val cutoutFacesOuterEdge = if (isTrailing) wingPlacement == CompactWingPlacement.LEADING
            else wingPlacement == CompactWingPlacement.TRAILING
        val hasArtwork = sideContent == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART
        val glowOnThisWing = when (wingPlacement) {
            CompactWingPlacement.SPLIT -> !hasArtwork
            CompactWingPlacement.LEADING -> !isTrailing
            CompactWingPlacement.TRAILING -> isTrailing
        }
        val decoratedWing = wingModifier.compactDominantGlow(
            enabled = showDominantGlow && glowOnThisWing,
            vertical = isLandscape,
            reverse = !isTrailing,
            accentColor = accentColor,
            alphaProvider = glowAlphaProvider,
        )
        if (hasArtwork) {
            CompactMusicArtworkWing(
                mediaInfo = mediaInfo,
                isLandscape = isLandscape,
                isTrailing = isTrailing,
                wingsTogether = wingPlacement != CompactWingPlacement.SPLIT,
                padOuterEdge = !cutoutFacesOuterEdge,
                albumArtStyle = albumArtStyle,
                nestedShape = nestedShape,
                nestedRotation = nestedRotation,
                artworkShape = artworkShape,
                artworkAnchor = wingArtworkAnchor,
                artworkSwipe = artworkSwipe,
                cutoutDiameterDp = cutoutDiameterDp,
                dotRadiusPx = dotRadiusPx,
                compactRingDiameter = compactRingDiameter,
                hasProgressRing = hasMusicProgressRing,
                progressProvider = musicProgressProvider,
                accentColor = accentColor,
                showAnnouncementText = !isLandscape && showAnnouncementText && !isTrailing,
                announcementAlpha = if (!isLandscape && !isTrailing) announcementAlpha else 0f,
                modifier = decoratedWing,
            )
        } else {
            CompactMusicSideInfoWing(
                thickness = cutoutDiameterDp,
                sideContent = sideContent,
                isLeading = !isTrailing,
                wingsTogether = wingPlacement != CompactWingPlacement.SPLIT,
                padOuterEdge = !cutoutFacesOuterEdge,
                mediaInfo = mediaInfo,
                isLandscape = isLandscape,
                infoInset = if (sideContent == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER) {
                    compactVisualizerInset(cutoutDiameterDp)
                } else infoInset,
                accentColor = accentColor,
                showAnnouncementText = showAnnouncementText,
                announcementAlpha = announcementAlpha,
                livePositionMs = liveMediaPositionMs,
                waveformBandCount = waveformBandCount,
                waveformBarWidth = waveformBarWidth,
                waveformBarSpacing = waveformBarSpacing,
                visualizerAnchor = wingVisualizerAnchor,
                modifier = decoratedWing,
            )
        }
    }

    if (isLandscape) {
        Column(
            modifier = containerModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.height(cutoutSpan))
            RenderMusicWing(
                sideContent = leftSide,
                isTrailing = false,
                wingModifier = Modifier.weight((1f - trailingWingFraction).coerceAtLeast(0.001f)).fillMaxWidth().islandSpread().then(leftWingInteraction),
                wingArtworkAnchor = leftArtworkAnchor,
                wingVisualizerAnchor = leftVisualizerAnchor,
            )
            Spacer(Modifier.height(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            RenderMusicWing(
                sideContent = rightSide,
                isTrailing = true,
                wingModifier = Modifier.weight(trailingWingFraction.coerceAtLeast(0.001f)).fillMaxWidth().islandSpread().then(rightWingInteraction),
                wingArtworkAnchor = rightArtworkAnchor,
                wingVisualizerAnchor = rightVisualizerAnchor,
            )
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.height(cutoutSpan))
        }
    } else {
        val leadingWingFraction = (1f - trailingWingFraction).coerceIn(0f, 1f)
        val trailingFraction = trailingWingFraction.coerceIn(0f, 1f)
        Row(
            modifier = containerModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (wingPlacement == CompactWingPlacement.TRAILING) Spacer(modifier = Modifier.width(cutoutSpan))
            if (leadingWingFraction > 0.001f) {
                RenderMusicWing(
                    sideContent = leftSide,
                    isTrailing = false,
                    wingModifier = Modifier
                        .weight(leadingWingFraction)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = false)
                        .then(leftWingInteraction),
                    wingArtworkAnchor = leftArtworkAnchor,
                    wingVisualizerAnchor = leftVisualizerAnchor,
                )
            }
            Spacer(Modifier.width(if (wingPlacement == CompactWingPlacement.SPLIT) cutoutSpan else wingGap))
            if (trailingFraction > 0.001f) {
                RenderMusicWing(
                    sideContent = rightSide,
                    isTrailing = true,
                    wingModifier = Modifier
                        .weight(trailingFraction)
                        .fillMaxHeight()
                        .swipeAnchoredWing(wingPlacement, trailing = true)
                        .then(rightWingInteraction),
                    wingArtworkAnchor = rightArtworkAnchor,
                    wingVisualizerAnchor = rightVisualizerAnchor,
                )
            }
            if (wingPlacement == CompactWingPlacement.LEADING) Spacer(modifier = Modifier.width(cutoutSpan))
        }
    }
}

@Composable
private fun CompactMusicArtworkWing(
    mediaInfo: MediaTrackInfo,
    isLandscape: Boolean,
    isTrailing: Boolean,
    wingsTogether: Boolean,
    padOuterEdge: Boolean,
    albumArtStyle: OverlayPreferences.AlbumArtStyle,
    nestedShape: OverlayPreferences.NestedAlbumArtShape,
    nestedRotation: Float,
    artworkShape: Shape,
    artworkAnchor: ArtworkAnchor?,
    artworkSwipe: TrackArtworkSwipe?,
    cutoutDiameterDp: Dp,
    dotRadiusPx: Float,
    compactRingDiameter: Dp,
    hasProgressRing: Boolean,
    progressProvider: () -> Float,
    accentColor: Color,
    showAnnouncementText: Boolean,
    announcementAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val isBlendedStyle = albumArtStyle == OverlayPreferences.AlbumArtStyle.BLENDED ||
        albumArtStyle == OverlayPreferences.AlbumArtStyle.FULL_BACKGROUND
    val joinAlignment = if (isLandscape) {
        if (isTrailing) Alignment.TopCenter else Alignment.BottomCenter
    } else {
        if (isTrailing) Alignment.CenterStart else Alignment.CenterEnd
    }
    val titleInset = if (padOuterEdge) 6.dp else 0.dp
    val albumArt = mediaInfo.albumArt
    val queuedArtwork = mediaInfo.upNext?.albumArt
    if (albumArt == null) {
        val insetArtwork = hasProgressRing || albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED
        val renderedSize = when {
            hasProgressRing -> compactRingDiameter
            insetArtwork -> compactNestedArtworkSize(cutoutDiameterDp)
            else -> cutoutDiameterDp.coerceIn(16.dp, 32.dp)
        }
        val artInset = if (padOuterEdge && insetArtwork) compactEndInset(cutoutDiameterDp, renderedSize) else 0.dp
        val alignment = when {
            wingsTogether -> joinAlignment
            isLandscape && insetArtwork -> if (isTrailing) Alignment.BottomCenter else Alignment.TopCenter
            insetArtwork && !showAnnouncementText -> if (isTrailing) Alignment.CenterEnd else Alignment.CenterStart
            isLandscape -> when {
                isBlendedStyle -> Alignment.Center
                isTrailing -> Alignment.TopCenter
                else -> Alignment.BottomCenter
            }
            showAnnouncementText || isBlendedStyle -> Alignment.Center
            isTrailing -> Alignment.CenterStart
            else -> Alignment.CenterEnd
        }
        Box(
            modifier = modifier.padding(
                start = if (!isLandscape && !isTrailing && !showAnnouncementText) artInset else 0.dp,
                end = if (!isLandscape && isTrailing && !showAnnouncementText) artInset else 0.dp,
                top = if (isLandscape && !isTrailing) artInset else 0.dp,
                bottom = if (isLandscape && isTrailing) artInset else 0.dp,
            ),
            contentAlignment = alignment,
        ) {
            if (!isLandscape && showAnnouncementText) {
                CompactMusicAnnouncementTitle(
                    title = mediaInfo.title,
                    alpha = announcementAlpha,
                    modifier = Modifier.fillMaxWidth().padding(start = titleInset),
                )
            } else {
                CompactMusicPlaceholderWithRing(
                    albumArtStyle = albumArtStyle,
                    nestedShape = nestedShape,
                    nestedRotation = nestedRotation,
                    artworkShape = artworkShape,
                    renderedSize = renderedSize,
                    hasProgressRing = hasProgressRing,
                    progressProvider = progressProvider,
                    accentColor = accentColor,
                )
            }
        }
        return
    }

    when (albumArtStyle) {
        OverlayPreferences.AlbumArtStyle.NESTED -> {
            val albumArtSize = compactNestedArtworkSize(cutoutDiameterDp)
            val renderedArtSize = if (hasProgressRing) compactRingDiameter else albumArtSize
            val innerArtSize = if (hasProgressRing) (renderedArtSize - 5.dp).coerceAtLeast(11.dp) else albumArtSize
            val artInset = if (padOuterEdge) compactEndInset(cutoutDiameterDp, renderedArtSize) else 0.dp
            @Composable
            fun NestedArtwork() {
                CompactMusicNestedArtworkWithRing(
                    bitmap = albumArt,
                    queuedArtwork = queuedArtwork,
                    artworkSwipe = artworkSwipe,
                    renderedSize = renderedArtSize,
                    innerSize = innerArtSize,
                    shape = artworkShape,
                    artworkAnchor = artworkAnchor,
                    hasProgressRing = hasProgressRing,
                    progressProvider = progressProvider,
                    accentColor = accentColor,
                )
            }
            if (isLandscape) {
                Box(
                    modifier = modifier.padding(
                        top = if (!isTrailing) artInset else 0.dp,
                        bottom = if (isTrailing) artInset else 0.dp,
                    ),
                    contentAlignment = if (wingsTogether) joinAlignment
                        else if (isTrailing) Alignment.BottomCenter else Alignment.TopCenter,
                ) {
                    NestedArtwork()
                }
            } else {
                Row(
                    modifier = modifier.padding(start = if (isTrailing) 0.dp else artInset, end = if (isTrailing) artInset else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, if (wingsTogether != isTrailing) Alignment.End else Alignment.Start),
                ) {
                    NestedArtwork()
                    if (!isTrailing && showAnnouncementText) {
                        CompactMusicAnnouncementTitle(
                            title = mediaInfo.title,
                            alpha = announcementAlpha,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        OverlayPreferences.AlbumArtStyle.BASIC_FADED -> {
            Box(
                modifier = modifier,
                contentAlignment = when {
                    wingsTogether && isLandscape -> joinAlignment
                    isLandscape && isTrailing -> Alignment.BottomCenter
                    isLandscape && hasProgressRing -> Alignment.TopCenter
                    isLandscape -> Alignment.BottomCenter
                    else -> Alignment.Center
                },
            ) {
                val artContainerModifier = if (isLandscape) {
                    Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false)
                } else {
                    Modifier
                        .align(
                            when {
                                wingsTogether && !showAnnouncementText -> joinAlignment
                                isTrailing -> Alignment.CenterEnd
                                showAnnouncementText || hasProgressRing -> Alignment.CenterStart
                                else -> Alignment.CenterEnd
                            }
                        )
                        .fillMaxHeight()
                        .aspectRatio(1f, matchHeightConstraintsFirst = true)
                }
                Box(modifier = artContainerModifier, contentAlignment = Alignment.Center) {
                    CompactMusicBasicFadedArtwork(
                        bitmap = albumArt,
                        queuedArtwork = queuedArtwork,
                        artworkSwipe = artworkSwipe,
                        isLandscape = isLandscape,
                        artworkAnchor = artworkAnchor,
                        modifier = Modifier.fillMaxSize(),
                        isTrailing = isTrailing,
                    )
                    if (hasProgressRing) {
                        CompactMusicProgressRing(
                            progressProvider = progressProvider,
                            accentColor = accentColor,
                            artworkAnchor = artworkAnchor,
                            modifier = Modifier.size(compactRingDiameter),
                        )
                    }
                }
                if (!isLandscape && showAnnouncementText) {
                    CompactMusicAnnouncementScrimAndTitle(mediaInfo.title, announcementAlpha, titleInset)
                }
            }
        }
        OverlayPreferences.AlbumArtStyle.FULL_BACKGROUND,
        OverlayPreferences.AlbumArtStyle.BLENDED -> {
            Box(
                modifier = modifier,
                contentAlignment = when {
                    isLandscape && isTrailing -> Alignment.BottomCenter
                    isLandscape -> Alignment.TopCenter
                    else -> Alignment.Center
                },
            ) {
                SwipeableTrackArtwork(albumArt, queuedArtwork, artworkSwipe, Modifier.fillMaxSize()) { bitmap, slide, current ->
                    CompactMusicBlendedArtwork(
                        bitmap = bitmap,
                        isLandscape = isLandscape,
                        dotRadiusPx = dotRadiusPx,
                        artworkAnchor = artworkAnchor.takeIf { current },
                        modifier = slide,
                        isTrailing = isTrailing,
                    )
                }
                if (hasProgressRing) {
                    Box(
                        modifier = Modifier
                            .align(
                                when {
                                    wingsTogether -> joinAlignment
                                    isLandscape && isTrailing -> Alignment.BottomCenter
                                    isLandscape -> Alignment.TopCenter
                                    isTrailing -> Alignment.CenterEnd
                                    else -> Alignment.CenterStart
                                }
                            )
                            .size(cutoutDiameterDp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CompactMusicProgressRing(
                            progressProvider = progressProvider,
                            accentColor = accentColor,
                            artworkAnchor = artworkAnchor,
                            modifier = Modifier.size(compactRingDiameter),
                        )
                    }
                }
                if (!isLandscape && showAnnouncementText) {
                    CompactMusicAnnouncementScrimAndTitle(mediaInfo.title, announcementAlpha, titleInset)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.CompactMusicAnnouncementScrimAndTitle(
    title: String,
    announcementAlpha: Float,
    titleInset: Dp,
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer { alpha = announcementAlpha }
            .background(Color.Black.copy(alpha = 0.34f)),
    )
    CompactMusicAnnouncementTitle(
        title = title,
        alpha = announcementAlpha,
        modifier = Modifier.fillMaxWidth().padding(start = titleInset),
    )
}

@Composable
private fun CompactMusicSideInfoWing(
    thickness: Dp,
    sideContent: OverlayPreferences.MinimizedMusicSideContent,
    isLeading: Boolean,
    wingsTogether: Boolean,
    padOuterEdge: Boolean,
    mediaInfo: MediaTrackInfo,
    isLandscape: Boolean,
    infoInset: Dp,
    accentColor: Color,
    showAnnouncementText: Boolean,
    announcementAlpha: Float,
    livePositionMs: androidx.compose.runtime.State<Long>,
    waveformBandCount: Int,
    waveformBarWidth: Float,
    waveformBarSpacing: Float,
    visualizerAnchor: IslandElementAnchor?,
    modifier: Modifier = Modifier,
) {
    val info = if (showAnnouncementText && !isLandscape) {
        if (sideContent == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER) CompactMusicRightInfo.VISUALIZER
        else CompactMusicRightInfo.NONE
    } else {
        compactMusicRightInfoForSide(sideContent, !isLandscape && mediaInfo.title.isNotBlank())
    }
    val timestamp = timestampForMusicSide(sideContent)
    val slotContent = @Composable {
        CompactMusicRightInfoContent(
            info, mediaInfo, livePositionMs, timestamp, isLandscape, waveformBandCount,
            waveformBarWidth, waveformBarSpacing, visualizerAnchor, thickness,
            textAlign = if (wingsTogether == isLeading) TextAlign.End else TextAlign.Start,
        )
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (isLandscape) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (showAnnouncementText && !isLeading) {
                            Modifier.padding(horizontal = compactContentGap)
                        } else Modifier
                    )
                    .padding(
                        top = if (padOuterEdge && isLeading) infoInset else 0.dp,
                        bottom = if (padOuterEdge && !isLeading) infoInset else 0.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    4.dp,
                    when {
                        wingsTogether == isLeading -> Alignment.Bottom
                        else -> Alignment.Top
                    },
                ),
            ) {
                if (showAnnouncementText && !isLeading) {
                    Box(modifier = Modifier.graphicsLayer { alpha = announcementAlpha }) {
                        AnnouncementTrackText(
                            title = mediaInfo.title,
                            artist = mediaInfo.artist,
                            accentColor = accentColor,
                            titleFontSize = 13.5f,
                            artistFontSize = 12f,
                            fadeWidth = 6.dp,
                        )
                    }
                }
                slotContent()
            }
        } else {
            val edgeInset = if (padOuterEdge) infoInset else 0.dp
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = if (isLeading) edgeInset else 0.dp,
                        end = if (!isLeading) edgeInset else 0.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = when {
                    showAnnouncementText -> Arrangement.spacedBy(4.dp)
                    isLeading != wingsTogether -> Arrangement.Start
                    else -> Arrangement.End
                },
            ) {
                if (isLeading) {
                    slotContent()
                    if (showAnnouncementText) {
                        CompactMusicAnnouncementTitle(
                            title = mediaInfo.title,
                            alpha = announcementAlpha,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    if (showAnnouncementText) {
                        MarqueeText(
                            text = mediaInfo.artist.ifBlank { "Media Player" },
                            color = accentColor.copy(alpha = 0.95f),
                            style = compactMusicWingTextStyle(),
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = announcementAlpha }
                                .morphingIslandText(SharedIslandText.TRACK_ARTIST.takeIf { mediaInfo.artist.isNotBlank() }),
                            textAlign = TextAlign.Start,
                            fadeWidth = 6.dp,
                            initialDelayMillis = 600,
                            repeatDelayMillis = 1000,
                            velocity = 35.dp,
                            minFontSize = 10.5.sp,
                        )
                    }
                    slotContent()
                }
            }
        }
    }
}

internal enum class CompactMusicRightInfo { TITLE, TIMESTAMP, VISUALIZER, NONE }

internal fun secondaryMusicTrailingSide(
    leftSide: OverlayPreferences.MinimizedMusicSideContent,
    rightSide: OverlayPreferences.MinimizedMusicSideContent,
): OverlayPreferences.MinimizedMusicSideContent = when {
    rightSide != OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> rightSide
    leftSide != OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> leftSide
    else -> OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
}

internal fun timestampForMusicSide(
    side: OverlayPreferences.MinimizedMusicSideContent,
): OverlayPreferences.MinimizedMusicTimestamp = when (side) {
    OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT -> OverlayPreferences.MinimizedMusicTimestamp.REMAINING
    OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED -> OverlayPreferences.MinimizedMusicTimestamp.ELAPSED
    else -> OverlayPreferences.MinimizedMusicTimestamp.NONE
}

internal fun compactMusicRightInfoForSide(
    side: OverlayPreferences.MinimizedMusicSideContent,
    hasTitle: Boolean,
): CompactMusicRightInfo = when (side) {
    OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
    OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
    -> CompactMusicRightInfo.TIMESTAMP
    OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ->
        if (hasTitle) CompactMusicRightInfo.TITLE else CompactMusicRightInfo.NONE
    OverlayPreferences.MinimizedMusicSideContent.VISUALIZER -> CompactMusicRightInfo.VISUALIZER
    OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART -> CompactMusicRightInfo.NONE
}

internal fun compactMusicRightInfo(
    timestamp: OverlayPreferences.MinimizedMusicTimestamp,
    showTitle: Boolean,
    showVisualizer: Boolean,
): CompactMusicRightInfo = when {
    timestamp != OverlayPreferences.MinimizedMusicTimestamp.NONE -> CompactMusicRightInfo.TIMESTAMP
    showTitle -> CompactMusicRightInfo.TITLE
    showVisualizer -> CompactMusicRightInfo.VISUALIZER
    else -> CompactMusicRightInfo.NONE
}

@Composable
private fun CompactMusicRightInfoContent(
    info: CompactMusicRightInfo,
    mediaInfo: MediaTrackInfo,
    position: androidx.compose.runtime.State<Long>,
    timestamp: OverlayPreferences.MinimizedMusicTimestamp,
    isLandscape: Boolean,
    bandCount: Int,
    barWidth: Float,
    barSpacing: Float,
    visualizerAnchor: IslandElementAnchor?,
    thickness: Dp,
    maxHeightDp: Float = compactVisualizerHeight.value,
    textAlign: TextAlign = TextAlign.Start,
) {
    val labelModifier = if (isLandscape) Modifier.verticalActivityLabel() else Modifier
    val sample = when (info) {
        CompactMusicRightInfo.TIMESTAMP -> remember(mediaInfo.durationMs, timestamp) {
            compactTimestampWidthSample(mediaInfo.durationMs, timestamp)
        }
        CompactMusicRightInfo.TITLE -> mediaInfo.title
        else -> ""
    }
    val wingTextStyle = compactMusicWingTextStyle().forCompactLabel(sample, thickness, LocalDensity.current)
    when (info) {
        CompactMusicRightInfo.TITLE -> RollingMarqueeText(
            text = mediaInfo.title,
            color = Color.White,
            style = wingTextStyle,
            modifier = Modifier.morphingIslandText(SharedIslandText.TRACK_TITLE).then(labelModifier),
            fillWidth = LocalIslandTextMotion.current == null,
            textAlign = textAlign,
            fadeWidth = 6.dp,
            minFontSize = 10.5.sp,
        )
        CompactMusicRightInfo.TIMESTAMP -> MediaTimeLabel(
            positionState = position,
            durationMs = mediaInfo.durationMs,
            display = if (timestamp == OverlayPreferences.MinimizedMusicTimestamp.REMAINING) {
                MediaTimeDisplay.REMAINING
            } else MediaTimeDisplay.ELAPSED,
            style = wingTextStyle,
            modifier = Modifier.morphingIslandText(
                if (timestamp == OverlayPreferences.MinimizedMusicTimestamp.REMAINING) SharedIslandText.REMAINING_TIME
                else SharedIslandText.ELAPSED_TIME,
            ).then(labelModifier),
        )
        CompactMusicRightInfo.VISUALIZER -> FittedEqualizerWaveform(
            mediaInfo, maxHeightDp, bandCount, barWidth, barSpacing, visualizerAnchor,
        )
        CompactMusicRightInfo.NONE -> Unit
    }
}

@Composable
private fun rememberCompactGlowAlpha(
    mediaInfo: MediaTrackInfo,
    liveMediaPositionMs: State<Long>,
    bpmPulseEnabled: Boolean,
    pulseAmount: Float,
): () -> Float {
    val glowAlphaState = animateFloatAsState(
        targetValue = if (mediaInfo.isPlaying) 0.28f else 0.08f,
        animationSpec = LarpMotion.fade(360),
        label = "compact_glow_alpha",
    )
    val currentBpm by BpmDetector.currentBpm.collectAsState()
    val pulseEntireIsland by OverlayPreferences.pulseEntireIslandEnabledFlow.collectAsState()
    val needsTempo = bpmPulseEnabled || pulseEntireIsland
    LaunchedEffect(mediaInfo.title, mediaInfo.artist, needsTempo) {
        if (needsTempo && mediaInfo.title.isNotBlank()) {
            BpmDetector.syncTrack(mediaInfo.title, mediaInfo.artist)
        }
    }
    val bpmPulseState = rememberBpmPulse(
        bpm = currentBpm,
        positionMsProvider = { liveMediaPositionMs.value },
        isPlaying = mediaInfo.isPlaying,
        enabled = bpmPulseEnabled,
    )
    return {
        if (bpmPulseEnabled && mediaInfo.isPlaying) {
            0.16f + (0.22f * bpmPulseState.value * pulseAmount)
        } else {
            glowAlphaState.value
        }
    }
}

// Keep this separate from the fixed-size, blurring compact contents. The gradient
// follows the shell even when the artwork is travelling on its own layer.
@Composable
internal fun SecondaryMusicGlow(
    mediaInfo: MediaTrackInfo,
    isLandscape: Boolean,
    modifier: Modifier,
    visibility: Float = 1f,
) {
    val enabled by OverlayPreferences.showMinimizedDominantColorGlowFlow.collectAsState()
    if (!enabled) return
    val pulseEnabled by OverlayPreferences.minimizedBpmPulseEnabledFlow.collectAsState()
    val pulseAmount by OverlayPreferences.pulseAmountFlow.collectAsState()
    val position = rememberLiveMediaPositionMs(mediaInfo, useLiveStream = pulseEnabled)
    val alpha = rememberCompactGlowAlpha(mediaInfo, position, pulseEnabled, pulseAmount)
    val accent = if (mediaInfo.albumArt == null) MaterialTheme.colorScheme.primary else mediaInfo.dominantColor
    Spacer(
        modifier.compactDominantGlow(
            enabled = true,
            vertical = isLandscape,
            accentColor = accent,
            alphaProvider = { alpha() * visibility },
        ),
    )
}

private fun Modifier.compactDominantGlow(
    enabled: Boolean,
    vertical: Boolean,
    reverse: Boolean = false,
    accentColor: Color,
    alphaProvider: () -> Float,
): Modifier = if (!enabled) this else drawWithCache {
    val stops = if (reverse) listOf(accentColor, Color.Transparent) else listOf(Color.Transparent, accentColor)
    val gradient = if (vertical) Brush.verticalGradient(stops) else Brush.horizontalGradient(stops)
    onDrawBehind {
        drawRect(brush = gradient, alpha = alphaProvider())
    }
}

@Composable
private fun CompactMusicProgressRing(
    progressProvider: () -> Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = androidx.compose.foundation.shape.CircleShape,
    artworkAnchor: ArtworkAnchor? = null,
) {
    RadialProgressRing(
        progressProvider = progressProvider,
        color = accentColor,
        trackColor = Color.White.copy(alpha = 0.28f),
        strokeWidth = 2.dp,
        shape = shape,
        modifier = modifier.morphingElement(artworkAnchor?.progressRing),
    )
}

@Composable
private fun CompactMusicNestedArtworkWithRing(
    bitmap: Bitmap,
    queuedArtwork: Bitmap?,
    artworkSwipe: TrackArtworkSwipe?,
    renderedSize: Dp,
    innerSize: Dp,
    shape: Shape,
    artworkAnchor: ArtworkAnchor?,
    hasProgressRing: Boolean,
    progressProvider: () -> Float,
    accentColor: Color,
) {
    Box(
        modifier = Modifier.size(renderedSize),
        contentAlignment = Alignment.Center,
    ) {
        CompactMusicNestedArtwork(
            bitmap = bitmap,
            queuedArtwork = queuedArtwork,
            artworkSwipe = artworkSwipe,
            size = innerSize,
            shape = shape,
            artworkAnchor = artworkAnchor,
        )
        if (hasProgressRing) {
            CompactMusicProgressRing(
                progressProvider = progressProvider,
                accentColor = accentColor,
                shape = shape,
                artworkAnchor = artworkAnchor,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun CompactMusicPlaceholderWithRing(
    albumArtStyle: OverlayPreferences.AlbumArtStyle,
    nestedShape: OverlayPreferences.NestedAlbumArtShape,
    nestedRotation: Float,
    artworkShape: Shape,
    renderedSize: Dp,
    hasProgressRing: Boolean,
    progressProvider: () -> Float,
    accentColor: Color,
) {
    Box(
        modifier = Modifier.size(renderedSize),
        contentAlignment = Alignment.Center,
    ) {
        CompactMusicArtworkPlaceholder(
            albumArtStyle = albumArtStyle,
            nestedShape = nestedShape,
            nestedRotation = nestedRotation,
            placeholderSize = if (hasProgressRing) renderedSize - 5.dp else renderedSize,
        )
        if (hasProgressRing) {
            CompactMusicProgressRing(
                progressProvider = progressProvider,
                accentColor = accentColor,
                shape = if (albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED) artworkShape else RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun CompactMusicAnnouncementTitle(
    title: String,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    MarqueeText(
        text = title.ifBlank { "Playing Track" },
        color = Color.White,
        style = compactMusicWingTextStyle(),
        modifier = modifier.graphicsLayer { this.alpha = alpha }
            .morphingIslandText(SharedIslandText.TRACK_TITLE.takeIf { title.isNotBlank() }),
        textAlign = TextAlign.End,
        fadeWidth = 6.dp,
        initialDelayMillis = 600,
        repeatDelayMillis = 1000,
        velocity = 35.dp,
        minFontSize = 10.5.sp,
    )
}

