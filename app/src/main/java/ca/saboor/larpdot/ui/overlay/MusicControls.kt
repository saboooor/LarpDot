package ca.saboor.larpdot.ui.overlay

import android.app.ActivityOptions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import ca.saboor.larpdot.notification.sendForActivity
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.components.RollingCounterText
import ca.saboor.larpdot.ui.theme.LarpIcons
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.createBitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.media.ArtworkColors
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.MusicColorMode
import ca.saboor.larpdot.ui.theme.LarpMotion

/**
 * Resolves a Material 3 Expressive shape for nested album art presentation.
 */
data class RotatedShape(
    private val baseShape: Shape,
    private val rotationDegrees: Float,
) : Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val normalizedRotation = ((rotationDegrees % 360f) + 360f) % 360f
        if (normalizedRotation == 0f) {
            return baseShape.createOutline(size, layoutDirection, density)
        }
        val baseOutline = baseShape.createOutline(size, layoutDirection, density)
        val composePath = baseOutline.toPath()
        val matrix = android.graphics.Matrix().apply {
            postRotate(normalizedRotation, size.width / 2f, size.height / 2f)
        }
        val rotatedAndroidPath = android.graphics.Path()
        composePath.asAndroidPath().transform(matrix, rotatedAndroidPath)
        return Outline.Generic(rotatedAndroidPath.asComposePath())
    }
}

/**
 * Resolves a Material 3 Expressive shape for nested album art presentation, with optional rotation
 * while keeping album art inside strictly upright and unrotated.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun nestedAlbumArtShape(
    shapeOption: OverlayPreferences.NestedAlbumArtShape,
    rotationDegrees: Float = 0f,
): Shape {
    val baseShape = when (shapeOption) {
        OverlayPreferences.NestedAlbumArtShape.ROUNDED_SQUARE -> MaterialShapes.Square.toShape()
        OverlayPreferences.NestedAlbumArtShape.CIRCLE -> MaterialShapes.Circle.toShape()
        OverlayPreferences.NestedAlbumArtShape.SLANTED -> MaterialShapes.Slanted.toShape()
        OverlayPreferences.NestedAlbumArtShape.ARCH -> MaterialShapes.Arch.toShape()
        OverlayPreferences.NestedAlbumArtShape.FAN -> MaterialShapes.Fan.toShape()
        OverlayPreferences.NestedAlbumArtShape.ARROW -> MaterialShapes.Arrow.toShape()
        OverlayPreferences.NestedAlbumArtShape.SEMI_CIRCLE -> MaterialShapes.SemiCircle.toShape()
        OverlayPreferences.NestedAlbumArtShape.OVAL -> MaterialShapes.Oval.toShape()
        OverlayPreferences.NestedAlbumArtShape.PILL -> MaterialShapes.Pill.toShape()
        OverlayPreferences.NestedAlbumArtShape.TRIANGLE -> MaterialShapes.Triangle.toShape()
        OverlayPreferences.NestedAlbumArtShape.DIAMOND -> MaterialShapes.Diamond.toShape()
        OverlayPreferences.NestedAlbumArtShape.CLAM_SHELL -> MaterialShapes.ClamShell.toShape()
        OverlayPreferences.NestedAlbumArtShape.PENTAGON -> MaterialShapes.Pentagon.toShape()
        OverlayPreferences.NestedAlbumArtShape.GEM -> MaterialShapes.Gem.toShape()
        OverlayPreferences.NestedAlbumArtShape.SUNNY -> MaterialShapes.Sunny.toShape()
        OverlayPreferences.NestedAlbumArtShape.VERY_SUNNY -> MaterialShapes.VerySunny.toShape()
        OverlayPreferences.NestedAlbumArtShape.COOKIE -> MaterialShapes.Cookie4Sided.toShape()
        OverlayPreferences.NestedAlbumArtShape.COOKIE_6 -> MaterialShapes.Cookie6Sided.toShape()
        OverlayPreferences.NestedAlbumArtShape.COOKIE_7 -> MaterialShapes.Cookie7Sided.toShape()
        OverlayPreferences.NestedAlbumArtShape.COOKIE_9 -> MaterialShapes.Cookie9Sided.toShape()
        OverlayPreferences.NestedAlbumArtShape.COOKIE_12 -> MaterialShapes.Cookie12Sided.toShape()
        OverlayPreferences.NestedAlbumArtShape.GHOSTISH -> MaterialShapes.Ghostish.toShape()
        OverlayPreferences.NestedAlbumArtShape.CLOVER -> MaterialShapes.Clover4Leaf.toShape()
        OverlayPreferences.NestedAlbumArtShape.CLOVER_8 -> MaterialShapes.Clover8Leaf.toShape()
        OverlayPreferences.NestedAlbumArtShape.BURST -> MaterialShapes.Burst.toShape()
        OverlayPreferences.NestedAlbumArtShape.SOFT_BURST -> MaterialShapes.SoftBurst.toShape()
        OverlayPreferences.NestedAlbumArtShape.BOOM -> MaterialShapes.Boom.toShape()
        OverlayPreferences.NestedAlbumArtShape.SOFT_BOOM -> MaterialShapes.SoftBoom.toShape()
        OverlayPreferences.NestedAlbumArtShape.FLOWER -> MaterialShapes.Flower.toShape()
        OverlayPreferences.NestedAlbumArtShape.PUFFY -> MaterialShapes.Puffy.toShape()
        OverlayPreferences.NestedAlbumArtShape.PUFFY_DIAMOND -> MaterialShapes.PuffyDiamond.toShape()
        OverlayPreferences.NestedAlbumArtShape.PIXEL_CIRCLE -> MaterialShapes.PixelCircle.toShape()
        OverlayPreferences.NestedAlbumArtShape.PIXEL_TRIANGLE -> MaterialShapes.PixelTriangle.toShape()
        OverlayPreferences.NestedAlbumArtShape.BUN -> MaterialShapes.Bun.toShape()
        OverlayPreferences.NestedAlbumArtShape.HEART -> MaterialShapes.Heart.toShape()
    }
    return androidx.compose.runtime.remember(baseShape, rotationDegrees) {
        if (rotationDegrees % 360f == 0f) baseShape else RotatedShape(baseShape, rotationDegrees)
    }
}


internal fun loadMediaSessionActionIcon(
    context: Context,
    packageName: String?,
    resourceId: Int,
): Bitmap? {
    if (packageName == null || resourceId == 0) return null
    return runCatching {
        val packageContext = context.createPackageContext(packageName, 0)
        val drawable = packageContext.resources.getDrawable(resourceId, packageContext.theme)
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            drawable.bitmap
        } else {
            val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(128) ?: 64
            val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(128) ?: 64
            createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = AndroidCanvas(bitmap)
                drawable.setBounds(0, 0, width, height)
                drawable.draw(canvas)
            }
        }
    }.getOrNull()
}


internal fun openPlayerApp(context: Context, track: MediaTrackInfo, launchOptions: ActivityOptions? = null): Boolean {
    val controller = track.controller

    // Prefer the player's advertised Now Playing / media-controls action (notification contentIntent
    // or MediaSession.sessionActivity) so tapping goes straight to the player controls.
    val candidates = listOfNotNull(
        track.contentIntent,
        runCatching { controller?.sessionActivity }.getOrNull(),
    ).distinct()
    for (pendingIntent in candidates) {
        if (runCatching { pendingIntent.sendForActivity(context, launchOptions) }.isSuccess) return true
    }

    val pkg = track.playerPackageName ?: controller?.packageName ?: return false
    return runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent, launchOptions?.toBundle())
            true
        } else {
            false
        }
    }.getOrDefault(false)
}

internal enum class MediaTimeDisplay { ELAPSED, REMAINING, TOTAL }

@Composable
internal fun rememberMediaTimestamp(
    positionState: androidx.compose.runtime.State<Long>,
    display: MediaTimeDisplay,
    durationMs: Long,
): String {
    if (display == MediaTimeDisplay.TOTAL) return remember(durationMs) { formatTotalDuration(durationMs) }
    // Keep subsecond updates on the scrubber. Subtract before rounding so a
    // fractional duration rolls over at the correct point, including after a seek.
    val seconds by remember(positionState, display, durationMs) {
        derivedStateOf {
            val ms = if (display == MediaTimeDisplay.REMAINING) remainingMillis(positionState.value, durationMs)
                else positionState.value.coerceAtLeast(0L)
            ms / 1000L
        }
    }
    return remember(seconds, display, durationMs) {
        if (display == MediaTimeDisplay.REMAINING) formatRemainingSeconds(seconds, durationMs)
        else formatSeconds(seconds)
    }
}

@Composable
internal fun MediaTimeLabel(
    positionState: androidx.compose.runtime.State<Long>,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    display: MediaTimeDisplay = MediaTimeDisplay.ELAPSED,
    durationMs: Long = 0L,
    onClick: (() -> Unit)? = null,
) {
    RollingCounterText(
        text = rememberMediaTimestamp(positionState, display, durationMs),
        style = style,
        color = Color.White.copy(alpha = 0.55f),
        modifier = modifier.then(if (onClick != null) {
            Modifier.clickable(onClick = onClick)
        } else {
            Modifier
        }),
    )
}

internal fun formatTime(ms: Long) = formatSeconds((ms / 1000L).coerceAtLeast(0L))

private fun formatSeconds(totalSec: Long): String {
    val hours = totalSec / 3600L
    val min = (totalSec % 3600L) / 60L
    val sec = totalSec % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, min, sec)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", min, sec)
    }
}

private fun remainingMillis(positionMs: Long, durationMs: Long) =
    (durationMs.coerceAtLeast(0L) - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)

private fun formatRemainingSeconds(seconds: Long, durationMs: Long) =
    if (durationMs <= 0L) "--:--" else "-${formatSeconds(seconds)}"

internal fun formatRemainingTime(positionMs: Long, durationMs: Long) =
    formatRemainingSeconds(remainingMillis(positionMs, durationMs) / 1000L, durationMs)

internal fun formatTotalDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "--:--"
    return formatTime(durationMs)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PlaybackIcon(
    playing: Boolean,
    tint: Color,
    size: Dp,
    gradient: ArtworkColors? = null,
    buffering: Boolean = false,
) {
    if (buffering) {
        LoadingIndicator(
            modifier = Modifier.size((size * 0.72f).coerceAtLeast(14.dp)),
            color = tint,
        )
        return
    }
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            ContentTransform(
                targetContentEnter = fadeIn(tween(150, easing = FastOutSlowInEasing)) +
                    scaleIn(
                        initialScale = 0.65f,
                        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
                    ),
                initialContentExit = fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.65f, animationSpec = tween(110)),
            )
        },
        label = "play_pause_morph",
    ) { isPlaying ->
        Icon(
            imageVector = if (isPlaying) LarpIcons.Pause else LarpIcons.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = tint,
            modifier = Modifier
                .size(size)
                .musicGradientMask(gradient),
        )
    }
}

private val HiddenPreviewColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0f) },
)

internal fun Modifier.hiddenPreview(hidden: Boolean): Modifier =
    if (!hidden) this
    else drawWithCache {
        val paint = Paint().apply {
            colorFilter = HiddenPreviewColorFilter
            alpha = 0.32f
        }
        onDrawWithContent {
            drawIntoCanvas { canvas ->
                canvas.saveLayer(size.toRect(), paint)
                drawContent()
                canvas.restore()
            }
        }
    }

internal val expandedMusicProgressHeight = 28.dp

// Remember one set per track. A change of owner cancels any in-flight gesture.
internal class MusicScrubCallbacks(
    val onDrag: (Float) -> Unit,
    val onSeek: (Float) -> Unit,
    val onCancel: () -> Unit,
)

private fun scrubFraction(x: Float, width: Int, rtl: Boolean): Float {
    val fraction = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
    return if (rtl) 1f - fraction else fraction
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpandedMusicProgressBar(
    isPlaying: Boolean,
    activeFractionProvider: () -> Float,
    colors: ArtworkColors,
    colorMode: MusicColorMode,
    showSquiggles: Boolean,
    scrub: MusicScrubCallbacks?,
    modifier: Modifier = Modifier,
    onProgressBarClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    hidden: Boolean = false,
) {
    val rawActiveColor = colors.forMusicElement(colorMode).primary
    val activeColor by animateIslandColor(rawActiveColor, label = "progress_active_color")
    val trackColor = activeColor.copy(alpha = if (colorMode == MusicColorMode.WHITE) 0.22f else 0.28f)
    val gradient = colors.takeIf { colorMode == MusicColorMode.GRADIENT }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var isScrubbing by remember(scrub, rtl) { mutableStateOf(false) }
    val reducedMotion = LocalIslandReducedMotion.current
    val list = LocalListMotion.current
    val scrubBloom by animateFloatAsState(
        targetValue = if (isScrubbing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "scrub_bloom",
    )
    Box(
        modifier = modifier
            .height(expandedMusicProgressHeight)
            .then(
                if (highlight) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                else Modifier
            )
            .then(
                when {
                    onProgressBarClick != null -> Modifier.clickable(onClick = onProgressBarClick)
                    scrub == null -> Modifier
                    else -> Modifier
                        .pointerInput(scrub, rtl) {
                            detectTapGestures { offset -> scrub.onSeek(scrubFraction(offset.x, size.width, rtl)) }
                        }
                        .pointerInput(scrub, rtl) {
                            var latestFraction = 0f
                            fun drag(x: Float) {
                                latestFraction = scrubFraction(x, size.width, rtl)
                                isScrubbing = true
                                scrub.onDrag(latestFraction)
                            }
                            fun cancelScrub() {
                                if (!isScrubbing) return
                                isScrubbing = false
                                scrub.onCancel()
                            }
                            try {
                                detectHorizontalDragGestures(
                                    onDragStart = { drag(it.x) },
                                    onDragEnd = {
                                        isScrubbing = false
                                        scrub.onSeek(latestFraction)
                                    },
                                    onDragCancel = ::cancelScrub,
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        drag(change.position.x)
                                    },
                                )
                            } finally {
                                // Replacing the pointer input or removing the bar cancels its coroutine.
                                cancelScrub()
                            }
                        }
                }
            )
            .hiddenPreview(hidden),
        contentAlignment = Alignment.Center,
    ) {
        LinearWavyProgressIndicator(
            progress = activeFractionProvider,
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .musicGradientMask(gradient),
            color = activeColor,
            trackColor = trackColor,
            amplitude = {
                val amplitude = when {
                    reducedMotion || !showSquiggles -> 0f
                    isScrubbing -> 0.72f
                    isPlaying -> 0.5f
                    else -> 0.12f
                }
                amplitude * (1f - (list?.progress(false) ?: 0f))
            },
            wavelength = 24.dp,
            // Zero amplitude alone still runs the indicator's offset animation.
            waveSpeed = if (isAmbientListAtRest) 0.dp else 24.dp,
        )
        if (!reducedMotion && scrubBloom > 0.01f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frac = activeFractionProvider().coerceIn(0f, 1f)
                val x = size.width * if (rtl) 1f - frac else frac
                val cx = x.coerceIn(6.dp.toPx(), (size.width - 6.dp.toPx()).coerceAtLeast(6.dp.toPx()))
                val cy = size.height / 2f
                drawCircle(
                    color = activeColor.copy(alpha = 0.28f * scrubBloom),
                    radius = 11.dp.toPx() * scrubBloom,
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.95f * scrubBloom),
                    radius = 5.dp.toPx() * (0.6f + 0.4f * scrubBloom),
                    center = Offset(cx, cy),
                )
            }
        }
    }
}


internal fun playPauseIconTint(
    hasBackground: Boolean,
    useAccentColor: Boolean,
    accentColor: Color,
): Color = when {
    hasBackground && useAccentColor -> if (accentColor.luminance() > 0.42f) Color(0xFF1B1A1E) else Color.White
    hasBackground -> Color(0xFF1B1A1E)
    useAccentColor -> accentColor
    else -> Color.White
}

internal data class PlaybackButtonVisuals(
    val outerRadius: Dp,
    val prevShape: RoundedCornerShape,
    val playShape: RoundedCornerShape,
    val nextShape: RoundedCornerShape,
    val skipBgColor: Color,
    val playBgColor: Color,
    val playTint: Color,
)

internal data class ActionButtonVisuals(
    val containerColor: Color,
    val contentColor: Color,
    val spacing: Dp,
    val outerRadius: Dp,
    val innerRadius: Dp,
    val isGroup: Boolean,
) {
    fun shapeFor(index: Int, count: Int): RoundedCornerShape = groupedButtonShape(
        isGroup = isGroup && count > 1,
        hasBefore = index > 0,
        hasAfter = index < count - 1,
        outerRadius = outerRadius,
        innerRadius = innerRadius,
    )
}

internal fun groupedButtonShape(
    isGroup: Boolean,
    hasBefore: Boolean,
    hasAfter: Boolean,
    outerRadius: Dp,
    innerRadius: Dp,
): RoundedCornerShape = when {
    !isGroup || (!hasBefore && !hasAfter) -> RoundedCornerShape(outerRadius)
    !hasBefore && hasAfter -> RoundedCornerShape(
        topStart = outerRadius,
        bottomStart = outerRadius,
        topEnd = innerRadius,
        bottomEnd = innerRadius,
    )
    hasBefore && !hasAfter -> RoundedCornerShape(
        topStart = innerRadius,
        bottomStart = innerRadius,
        topEnd = outerRadius,
        bottomEnd = outerRadius,
    )
    else -> RoundedCornerShape(innerRadius)
}

internal fun resolveActionButtonVisuals(
    style: OverlayPreferences.PlaybackControlsStyle,
    materialYouPrimary: Color,
    appColor: Color,
    defaultSpacing: Dp = 8.dp,
): ActionButtonVisuals {
    val outerRadius = style.cornerRadiusDp.dp
    val innerRadius = (style.cornerRadiusDp * 0.35f).coerceIn(3f, 8f).dp
    val isGroup = style.material3ButtonGroup
    val primaryColor = when (style.buttonColorMode) {
        OverlayPreferences.ButtonColorMode.DEFAULT -> null
        OverlayPreferences.ButtonColorMode.MATERIAL_YOU -> materialYouPrimary
        OverlayPreferences.ButtonColorMode.APP_COLOR -> appColor
    }
    val containerColor = when {
        !style.skipBackground -> Color.Transparent
        primaryColor != null -> primaryColor
        else -> Color.White.copy(alpha = 0.14f)
    }
    val contentColor = when {
        !style.skipBackground -> primaryColor ?: Color.White
        primaryColor != null -> activityButtonContentColor(primaryColor)
        else -> Color.White
    }
    return ActionButtonVisuals(
        containerColor = containerColor,
        contentColor = contentColor,
        spacing = if (isGroup) 3.dp else defaultSpacing,
        outerRadius = outerRadius,
        innerRadius = innerRadius,
        isGroup = isGroup,
    )
}

internal fun resolvePlaybackButtonVisuals(
    style: OverlayPreferences.PlaybackControlsStyle,
    accentColor: Color,
): PlaybackButtonVisuals {
    val outerRadius = style.cornerRadiusDp.dp
    val innerRadius = (style.cornerRadiusDp * 0.35f).coerceIn(3f, 8f).dp
    val isGroup = style.material3ButtonGroup
    val prevShape = groupedButtonShape(isGroup, hasBefore = false, hasAfter = true, outerRadius = outerRadius, innerRadius = innerRadius)
    val playShape = groupedButtonShape(isGroup, hasBefore = true, hasAfter = true, outerRadius = outerRadius, innerRadius = innerRadius)
    val nextShape = groupedButtonShape(isGroup, hasBefore = true, hasAfter = false, outerRadius = outerRadius, innerRadius = innerRadius)
    val skipBgColor = if (style.skipBackground) Color.White.copy(alpha = 0.14f) else Color.Transparent
    val playBgColor = if (style.playPauseBackground) {
        if (style.playPauseAccentColor) accentColor else Color.White.copy(alpha = 0.94f)
    } else Color.Transparent
    val playTint = playPauseIconTint(
        hasBackground = style.playPauseBackground,
        useAccentColor = style.playPauseAccentColor,
        accentColor = accentColor,
    )
    return PlaybackButtonVisuals(
        outerRadius = outerRadius,
        prevShape = prevShape,
        playShape = playShape,
        nextShape = nextShape,
        skipBgColor = skipBgColor,
        playBgColor = playBgColor,
        playTint = playTint,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ExpandedPlaybackControlsRow(
    isPlaying: Boolean,
    accentColor: Color,
    style: OverlayPreferences.PlaybackControlsStyle,
    skipWidth: Dp,
    skipHeight: Dp,
    skipIconSize: Dp,
    playWidth: Dp,
    playHeight: Dp,
    playIconSize: Dp,
    defaultSpacing: Dp,
    bpmPulseScale: () -> Float,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onLongPressPrevious: (() -> Unit)? = null,
    onLongPressNext: (() -> Unit)? = null,
    highlight: Boolean = false,
    enabled: Boolean = true,
    hidden: Boolean = false,
    showPlayPause: Boolean = true,
    showSkipButtons: Boolean = true,
    showPrevious: Boolean = showSkipButtons,
    showNext: Boolean = showSkipButtons,
    previousHidden: Boolean = false,
    playPauseHidden: Boolean = false,
    nextHidden: Boolean = false,
    playPauseGradient: ArtworkColors? = null,
    isBuffering: Boolean = false,
) {
    val animatedAccent by animateIslandColor(accentColor, label = "playback_accent")
    val visuals = resolvePlaybackButtonVisuals(style, animatedAccent)
    val isGroup = style.material3ButtonGroup
    val innerRadius = (style.cornerRadiusDp * 0.35f).coerceIn(3f, 8f).dp
    val expressivePlayRadius by animateDpAsState(
        targetValue = resolveExpressivePlayCornerDp(isPlaying, style.cornerRadiusDp, playHeight.value).dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "play_button_corner_morph",
    )
    val prevShape = groupedButtonShape(isGroup, hasBefore = false, hasAfter = showPlayPause || showNext, visuals.outerRadius, innerRadius)
    val playShape = if (isGroup) {
        groupedButtonShape(true, hasBefore = showPrevious, hasAfter = showNext, expressivePlayRadius, innerRadius)
    } else {
        RoundedCornerShape(expressivePlayRadius)
    }
    val nextShape = groupedButtonShape(isGroup, hasBefore = showPrevious || showPlayPause, hasAfter = false, visuals.outerRadius, innerRadius)

    Row(
        modifier = modifier
            .then(
                if (highlight) Modifier
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(visuals.outerRadius + 4.dp))
                    .padding(3.dp)
                else Modifier
            )
            .hiddenPreview(hidden),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isGroup) 3.dp else defaultSpacing),
    ) {
        if (showPrevious) ExpandedSkipButton(
            next = false, visuals = visuals.copy(prevShape = prevShape), width = skipWidth, height = skipHeight,
            iconSize = skipIconSize, enabled = enabled, onClick = onPrevious, onLongClick = onLongPressPrevious,
            modifier = Modifier.hiddenPreview(!hidden && previousHidden),
        )
        if (showPlayPause) Surface(
            onClick = onPlayPause,
            enabled = enabled,
            modifier = Modifier
                .size(width = playWidth, height = playHeight).islandSpread()
                .islandSpringPress(enabled = enabled, pressedScale = 0.91f)
                .hiddenPreview(!hidden && playPauseHidden)
                .graphicsLayer {
                    val scale = bpmPulseScale()
                    scaleX = scale
                    scaleY = scale
                },
            shape = playShape,
            color = if (playPauseGradient != null) Color.Transparent else visuals.playBgColor,
            shadowElevation = if (style.playPauseBackground) 2.dp else 0.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxSize().musicGradientBackground(playPauseGradient.takeIf { style.playPauseBackground }),
                contentAlignment = Alignment.Center,
            ) {
                PlaybackIcon(
                    playing = isPlaying,
                    tint = visuals.playTint,
                    size = playIconSize,
                    gradient = playPauseGradient.takeUnless { style.playPauseBackground },
                    buffering = isBuffering,
                )
            }
        }
        if (showNext) ExpandedSkipButton(
            next = true, visuals = visuals.copy(nextShape = nextShape), width = skipWidth, height = skipHeight,
            iconSize = skipIconSize, enabled = enabled, onClick = onNext, onLongClick = onLongPressNext,
            modifier = Modifier.hiddenPreview(!hidden && nextHidden),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ExpandedSkipButton(
    next: Boolean,
    visuals: PlaybackButtonVisuals,
    width: Dp,
    height: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = if (next) visuals.nextShape else visuals.prevShape
    val density = LocalDensity.current
    val (kickDpState, triggerKick) = rememberDirectionalIconKick(if (next) 1 else -1)
    Surface(
        modifier = modifier
            .size(width, height).islandSpread()
            .islandSpringPress(enabled = enabled, pressedScale = 0.90f)
            .clip(shape)
            .combinedClickable(
                enabled = enabled,
                onClick = {
                    triggerKick()
                    onClick()
                },
                onLongClick = onLongClick?.let { longAction ->
                    {
                        triggerKick()
                        longAction()
                    }
                },
            ),
        shape = shape,
        color = visuals.skipBgColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (next) LarpIcons.SkipNext else LarpIcons.SkipPrevious,
                contentDescription = if (next) "Next track" else "Previous track",
                tint = Color.White,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        translationX = with(density) { kickDpState.value.dp.toPx() }
                    },
            )
        }
    }
}
