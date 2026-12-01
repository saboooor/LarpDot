package ca.saboor.larpdot.cutout

import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.DisplayCutout
import android.view.RoundedCorner
import android.view.Surface
import android.view.WindowManager
import ca.saboor.larpdot.service.OverlayPreferences

enum class IslandCutoutMode(val label: String) {
    AUTO("Auto"),
    ISLAND("Island"),
    NOTCH("Notch"),
    TEARDROP("Teardrop");

    val attachesToEdge get() = this == NOTCH || this == TEARDROP
}

enum class CutoutEdge { TOP, BOTTOM, LEFT, RIGHT }

internal fun classifyIslandCutout(
    edgeDistance: Float,
    span: Float,
    depth: Float,
    edgeSpan: Float? = null,
    innerSpan: Float? = null,
): IslandCutoutMode {
    if (edgeDistance > 1f || span <= 0f || depth <= 0f) return IslandCutoutMode.ISLAND
    val aspect = span / depth
    if (edgeSpan == null || innerSpan == null) {
        return if (aspect >= 1.65f) IslandCutoutMode.NOTCH else IslandCutoutMode.ISLAND
    }
    return if (aspect <= 2f && edgeSpan >= span * 0.65f && innerSpan <= edgeSpan * 0.75f) {
        IslandCutoutMode.TEARDROP
    } else IslandCutoutMode.NOTCH
}

data class CutoutInfo(
    val centerX: Float,
    val centerY: Float,
    val radiusPx: Float,
    val isAutoDetected: Boolean,
    val boundingRect: Rect? = null,
    val displayCornerRadiusPx: Float = 0f,
    val manualOffsetX: Float = 0f,
    val manualOffsetY: Float = 0f,
    val manualDiameterDp: Float = 0f,
    val detectedMode: IslandCutoutMode = IslandCutoutMode.ISLAND,
    val edge: CutoutEdge = CutoutEdge.TOP,
    val hardwarePath: Path? = null,
)

object CutoutDetector {
    /**
     * Locates the camera cutout on the device, applying user manual adjustments if enabled.
     */
    fun detect(context: Context): CutoutInfo {
        val hw = detectHardwareCutout(context)
        val config = OverlayPreferences.getCutoutConfig(context)
        val density = context.resources.displayMetrics.density
        return applyManualCutoutConfig(hw, config, density)
    }

    internal fun applyManualCutoutConfig(
        hardware: CutoutInfo,
        config: OverlayPreferences.CutoutConfig,
        density: Float,
    ): CutoutInfo {
        if (!config.isManualEnabled) return hardware
        val safeDensity = density.coerceAtLeast(0.5f)
        val rad = if (config.customDiameterDp > 0f) {
            (config.customDiameterDp * safeDensity) / 2f
        } else {
            hardware.radiusPx
        }
        return hardware.copy(
            centerX = hardware.centerX + (config.offsetX * safeDensity),
            centerY = hardware.centerY + (config.offsetY * safeDensity),
            radiusPx = rad,
            isAutoDetected = false,
            manualOffsetX = config.offsetX,
            manualOffsetY = config.offsetY,
            manualDiameterDp = config.customDiameterDp,
        )
    }

    internal fun computeFallbackCutoutCenter(
        screenWidth: Float,
        screenHeight: Float,
        statusBarHeight: Float,
        rotation: Int,
        density: Float,
    ): Pair<Float, Float> {
        val edgeInset = (statusBarHeight / 2f).coerceAtLeast(24f * density)
        val centerX = when (rotation) {
            Surface.ROTATION_270 -> screenWidth - edgeInset
            Surface.ROTATION_90 -> edgeInset
            else -> screenWidth / 2f
        }
        val centerY = when (rotation) {
            Surface.ROTATION_90, Surface.ROTATION_270 -> screenHeight / 2f
            Surface.ROTATION_180 -> screenHeight - edgeInset
            else -> statusBarHeight / 2f
        }
        return centerX to centerY
    }

    internal fun computeDetectedCutoutGeometry(
        rawCenterX: Float,
        rawCenterY: Float,
        rawWidth: Float,
        rawHeight: Float,
        screenWidth: Float,
        screenHeight: Float,
        rotation: Int,
        isLandscape: Boolean,
        density: Float,
        defaultRadius: Float,
    ): Triple<Float, Float, Float> {
        var cx = rawCenterX
        var cy = rawCenterY
        if (rotation == Surface.ROTATION_270) {
            cx = maxOf(cx, screenWidth - cx)
            if (cy < screenHeight / 4f || cy > screenHeight * 0.75f) {
                cy = screenHeight / 2f
            }
        } else if (rotation == Surface.ROTATION_90 || isLandscape) {
            cx = minOf(cx, screenWidth - cx)
            if (cy < screenHeight / 4f || cy > screenHeight * 0.75f) {
                cy = screenHeight / 2f
            }
        }
        val dimension = if (rawWidth > 0f && rawHeight > 0f) minOf(rawWidth, rawHeight) else maxOf(rawWidth, rawHeight)
        val computedRadius = (dimension / 2f).coerceIn(12f * density, 16f * density)
        val rad = if (computedRadius > 0f) computedRadius else defaultRadius
        return Triple(cx, cy, rad)
    }

    /**
     * Automatically locates the physical camera hole punch cutout from device hardware.
     */
    fun detectHardwareCutout(context: Context): CutoutInfo {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                context.display
            } catch (_: Exception) {
                displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            }
        } else {
            displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        }

        val displayContext = if (display != null) {
            try {
                context.createDisplayContext(display)
            } catch (_: Exception) {
                context
            }
        } else {
            context
        }

        val (screenWidth, screenHeight) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = displayContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val bounds = wm?.currentWindowMetrics?.bounds
            if (bounds != null) {
                Pair(bounds.width().toFloat(), bounds.height().toFloat())
            } else {
                val dm = displayContext.resources.displayMetrics
                Pair(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
            }
        } else {
            val dm = displayContext.resources.displayMetrics
            Pair(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
        }
        val density = displayContext.resources.displayMetrics.density

        val rotation = display?.rotation ?: Surface.ROTATION_0
        val edge = when (rotation) {
            Surface.ROTATION_90 -> CutoutEdge.LEFT
            Surface.ROTATION_180 -> CutoutEdge.BOTTOM
            Surface.ROTATION_270 -> CutoutEdge.RIGHT
            else -> CutoutEdge.TOP
        }
        val isLandscape = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270 || screenWidth > screenHeight

        // Default fallback position: top center of status bar in portrait, or left/right edge in landscape
        val resourceId = displayContext.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarHeight = if (resourceId > 0) {
            displayContext.resources.getDimensionPixelSize(resourceId).toFloat()
        } else {
            24f * density
        }
        val displayCornerRadius = detectDisplayCornerRadius(displayContext)
        val defaultRadius = 16f * density

        val (defaultCenterX, defaultCenterY) = computeFallbackCutoutCenter(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            statusBarHeight = statusBarHeight,
            rotation = rotation,
            density = density,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val cutout: DisplayCutout? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val displayWm = displayContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                    displayWm?.currentWindowMetrics?.windowInsets?.displayCutout
                } catch (_: Exception) {
                    null
                } ?: display?.cutout
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                display?.cutout
            } else {
                null
            }

            if (cutout != null) {
                val targetRect = cutout.boundingRects
                    .filterNot { it.isEmpty }
                    .minByOrNull { it.width().toLong() * it.height() }
                val cutoutPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) cutout.cutoutPath else null
                val exactPath = if (cutoutPath != null && targetRect != null) {
                    val boundsPath = android.graphics.Path().apply {
                        addRect(RectF(targetRect), android.graphics.Path.Direction.CW)
                    }
                    android.graphics.Path(cutoutPath).takeIf {
                        it.op(boundsPath, android.graphics.Path.Op.INTERSECT) && !it.isEmpty
                    }
                } else cutoutPath
                val exactRect = exactPath?.let { path ->
                    RectF().apply { path.computeBounds(this, true) }.takeUnless { it.isEmpty }
                }
                val bounds = exactRect ?: targetRect?.let(::RectF)

                if (bounds != null) {
                    val isHorizontalEdge = edge == CutoutEdge.TOP || edge == CutoutEdge.BOTTOM
                    val span = if (isHorizontalEdge) bounds.width() else bounds.height()
                    val depth = if (isHorizontalEdge) bounds.height() else bounds.width()
                    val distance = when (edge) {
                        CutoutEdge.TOP -> bounds.top
                        CutoutEdge.BOTTOM -> screenHeight - bounds.bottom
                        CutoutEdge.LEFT -> bounds.left
                        CutoutEdge.RIGHT -> screenWidth - bounds.right
                    }
                    fun spanAt(fraction: Float): Float? {
                        val path = exactPath ?: return null
                        val strip = RectF(bounds)
                        when (edge) {
                            CutoutEdge.TOP -> {
                                strip.top = bounds.top + depth * fraction
                                strip.bottom = strip.top + 1f
                            }
                            CutoutEdge.BOTTOM -> {
                                strip.bottom = bounds.bottom - depth * fraction
                                strip.top = strip.bottom - 1f
                            }
                            CutoutEdge.LEFT -> {
                                strip.left = bounds.left + depth * fraction
                                strip.right = strip.left + 1f
                            }
                            CutoutEdge.RIGHT -> {
                                strip.right = bounds.right - depth * fraction
                                strip.left = strip.right - 1f
                            }
                        }
                        val stripPath = android.graphics.Path().apply {
                            addRect(strip, android.graphics.Path.Direction.CW)
                        }
                        if (!stripPath.op(path, android.graphics.Path.Op.INTERSECT) || stripPath.isEmpty) return null
                        stripPath.computeBounds(strip, true)
                        return if (isHorizontalEdge) strip.width() else strip.height()
                    }
                    val mode = classifyIslandCutout(distance, span, depth, spanAt(0.2f), spanAt(0.8f))
                    val (cx, cy, rad) = computeDetectedCutoutGeometry(
                        rawCenterX = bounds.centerX(),
                        rawCenterY = bounds.centerY(),
                        rawWidth = bounds.width(),
                        rawHeight = bounds.height(),
                        screenWidth = screenWidth,
                        screenHeight = screenHeight,
                        rotation = rotation,
                        isLandscape = isLandscape,
                        density = density,
                        defaultRadius = defaultRadius,
                    )

                    return CutoutInfo(
                        centerX = cx,
                        centerY = cy,
                        radiusPx = rad,
                        isAutoDetected = true,
                        boundingRect = Rect().also(bounds::roundOut),
                        displayCornerRadiusPx = displayCornerRadius,
                        detectedMode = mode,
                        edge = edge,
                        hardwarePath = exactPath.takeIf { mode.attachesToEdge },
                    )
                }
            }
        }

        return CutoutInfo(
            centerX = defaultCenterX,
            centerY = defaultCenterY,
            radiusPx = defaultRadius,
            isAutoDetected = false,
            boundingRect = null,
            displayCornerRadiusPx = displayCornerRadius,
            edge = edge,
        )
    }

    /**
     * Detects the physical display's rounded corner radius in pixels.
     */
    fun detectDisplayCornerRadius(context: Context): Float {
        val dm = context.resources.displayMetrics
        val density = dm.density

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                if (wm != null) {
                    val insets = wm.currentWindowMetrics.windowInsets
                    val tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                    val tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)
                    val r = tl?.radius ?: tr?.radius ?: 0
                    if (r > 0) {
                        return r.toFloat()
                    }
                }
            } catch (_: Exception) {}
        }

        // Fallback via internal system dimension "rounded_corner_radius" (standard Android framework dimen)
        try {
            val resId = context.resources.getIdentifier("rounded_corner_radius", "dimen", "android")
            if (resId > 0) {
                val r = context.resources.getDimensionPixelSize(resId)
                if (r > 0) return r.toFloat()
            }
        } catch (_: Exception) {}

        // Fallback via internal system dimension "rounded_corner_radius_top"
        try {
            val resIdTop = context.resources.getIdentifier("rounded_corner_radius_top", "dimen", "android")
            if (resIdTop > 0) {
                val r = context.resources.getDimensionPixelSize(resIdTop)
                if (r > 0) return r.toFloat()
            }
        } catch (_: Exception) {}

        // Fallback default: 34dp (standard curve for modern bezel-less screens)
        return 34f * density
    }
}
