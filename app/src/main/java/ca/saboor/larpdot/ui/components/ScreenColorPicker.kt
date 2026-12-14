@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import ca.saboor.larpdot.R
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.ui.theme.toOpaqueColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun sampleBitmapPixelRgb(
    bitmap: Bitmap,
    normalizedX: Float,
    normalizedY: Float,
): Int? {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
    val x = (normalizedX.coerceIn(0f, 1f) * (bitmap.width - 1)).roundToInt()
    val y = (normalizedY.coerceIn(0f, 1f) * (bitmap.height - 1)).roundToInt()
    return bitmap[x, y] and 0xFFFFFF
}

internal fun captureScreenBitmap(
    activity: Activity?,
    onCaptured: (Bitmap?) -> Unit,
) {
    val canUseAccessibility = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        DotAccessibilityService.instance != null
    if (canUseAccessibility) {
        DotAccessibilityService.takeScreenshotBitmap { bitmap ->
            if (bitmap != null) {
                onCaptured(bitmap)
            } else {
                captureActivityWindowBitmap(activity, onCaptured)
            }
        }
    } else {
        captureActivityWindowBitmap(activity, onCaptured)
    }
}

private fun captureActivityWindowBitmap(
    activity: Activity?,
    onCaptured: (Bitmap?) -> Unit,
) {
    val window = activity?.window
    val decor = window?.decorView
    if (window == null || decor == null || decor.width <= 0 || decor.height <= 0) {
        onCaptured(null)
        return
    }
    val bitmap = runCatching {
        createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    }.getOrNull()
    if (bitmap == null) {
        onCaptured(null)
        return
    }
    try {
        PixelCopy.request(
            window,
            bitmap,
            { result ->
                if (result == PixelCopy.SUCCESS) {
                    onCaptured(bitmap)
                } else {
                    onCaptured(drawDecorFallback(decor, bitmap))
                }
            },
            mainScreenPickerHandler,
        )
    } catch (_: Throwable) {
        onCaptured(drawDecorFallback(decor, bitmap))
    }
}

private val mainScreenPickerHandler by lazy { Handler(Looper.getMainLooper()) }

private fun drawDecorFallback(decor: View, target: Bitmap): Bitmap? =
    runCatching {
        val canvas = AndroidCanvas(target)
        decor.draw(canvas)
        target
    }.getOrElse {
        target.recycle()
        null
    }

internal fun canPickFromOtherApps(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && DotAccessibilityService.isServiceConnected.value

/**
 * Minimizes LarpDot and floats a small accessibility overlay pill so the user can navigate
 * to another app or the home screen and tap "Pick color" to capture that screen.
 */
internal object ExternalScreenColorSession {
    private var activeOverlayRef: WeakReference<View>? = null

    fun start(
        activity: Activity?,
        onCaptured: (Bitmap?) -> Unit,
    ): Boolean {
        val service = DotAccessibilityService.instance ?: return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        dismiss(service)

        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val density = service.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val container = object : LinearLayout(service) {
            override fun performClick(): Boolean = super.performClick()
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(0xE61C1B1F.toInt())
                setStroke(dp(1), 0x44FFFFFF)
            }
            elevation = dp(8).toFloat()
        }

        val pickButton = TextView(service).apply {
            setText(R.string.screen_color_picker_pick)
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(0xFF4C6EF5.toInt())
            }
        }

        val cancelButton = TextView(service).apply {
            setText(R.string.screen_color_picker_cancel)
            setTextColor(0xCCFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(12), dp(6), dp(6), dp(6))
        }

        container.addView(pickButton)
        container.addView(cancelButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(96)
        }

        var dragStartX = 0
        var dragStartY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var dragged = false
        container.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = params.x
                    dragStartY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    dragged = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).roundToInt()
                    val dy = (event.rawY - touchStartY).roundToInt()
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                        dragged = true
                        params.x = dragStartX + dx
                        params.y = (dragStartY - dy).coerceAtLeast(dp(24))
                        runCatching { wm.updateViewLayout(container, params) }
                    }
                    dragged
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) view.performClick()
                    dragged
                }
                else -> false
            }
        }

        fun returnToApp() {
            val launch = service.packageManager.getLaunchIntentForPackage(service.packageName)?.apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
            if (launch != null) runCatching { service.startActivity(launch) }
        }

        pickButton.setOnClickListener {
            dismiss(service)
            mainScreenPickerHandler.postDelayed({
                DotAccessibilityService.takeScreenshotBitmap { bitmap ->
                    returnToApp()
                    onCaptured(bitmap)
                }
            }, 140L)
        }

        cancelButton.setOnClickListener {
            dismiss(service)
            returnToApp()
            onCaptured(null)
        }

        val added = runCatching {
            wm.addView(container, params)
            activeOverlayRef = WeakReference(container)
            true
        }.getOrDefault(false)
        if (!added) return false

        activity?.moveTaskToBack(true)
        return true
    }

    fun dismiss(context: Context? = DotAccessibilityService.instance) {
        val view = activeOverlayRef?.get()
        activeOverlayRef = null
        if (view == null) return
        val wm = context?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        runCatching { wm.removeViewImmediate(view) }
    }
}

private val ScreenPickerBarShape = RoundedCornerShape(24.dp)

@Composable
internal fun ScreenColorPickerHost(
    initialRgb: () -> Int,
    onColorPicked: (Int) -> Unit,
    content: @Composable (requestScreenPick: () -> Unit) -> Unit,
) {
    val activity = LocalActivity.current
    var captureRequested by remember { mutableStateOf(false) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(captureRequested) {
        if (!captureRequested) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val act = activity
        if (act != null) {
            captureScreenBitmap(act) { bmp ->
                capturedBitmap = bmp
                captureRequested = false
            }
        } else {
            captureRequested = false
        }
    }

    val bitmap = capturedBitmap
    val startExternalPick = remember(activity) {
        if (canPickFromOtherApps()) {
            {
                capturedBitmap = null
                ExternalScreenColorSession.start(activity) { bmp ->
                    capturedBitmap = bmp
                }
                Unit
            }
        } else null
    }

    if (bitmap != null) {
        ScreenColorPickerOverlay(
            bitmap = bitmap,
            initialRgb = initialRgb(),
            onPickFromOtherApp = startExternalPick,
            onConfirm = { pickedRgb ->
                onColorPicked(pickedRgb)
                capturedBitmap = null
            },
            onDismiss = { capturedBitmap = null },
        )
    } else if (!captureRequested) {
        content { captureRequested = true }
    }
}

@Composable
internal fun ScreenColorPickerOverlay(
    bitmap: Bitmap,
    initialRgb: Int,
    onPickFromOtherApp: (() -> Unit)?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val samplePointState = remember(bitmap) { mutableStateOf<Offset?>(null) }
    val sampleNormState = remember(bitmap) { mutableStateOf<Offset?>(null) }
    val sampledRgbState = remember(bitmap, initialRgb) { mutableIntStateOf(initialRgb and 0xFFFFFF) }

    DisposableEffect(bitmap) {
        onDispose {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Screen capture for color picking",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bitmap) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun updateAt(pos: Offset) {
                                if (size.width <= 0 || size.height <= 0) return
                                val clampedX = pos.x.coerceIn(0f, size.width.toFloat())
                                val clampedY = pos.y.coerceIn(0f, size.height.toFloat())
                                val nx = clampedX / size.width
                                val ny = clampedY / size.height
                                samplePointState.value = Offset(clampedX, clampedY)
                                sampleNormState.value = Offset(nx, ny)
                                sampleBitmapPixelRgb(bitmap, nx, ny)?.let { sampledRgbState.intValue = it }
                            }
                            down.consume()
                            updateAt(down.position)
                            do {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                updateAt(change.position)
                                change.consume()
                            } while (change.pressed)
                        }
                    },
            )

            ScreenColorLoupeOverlay(
                bitmap = bitmap,
                samplePointState = samplePointState,
                sampleNormState = sampleNormState,
                sampledRgbState = sampledRgbState,
            )

            // Bottom floating control bar
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                shape = ScreenPickerBarShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScreenColorReadout(sampledRgbState)
                    if (onPickFromOtherApp != null) {
                        OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = onPickFromOtherApp) {
                            Icon(LarpIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Other app")
                        }
                    }
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Button(shapes = ButtonDefaults.shapes(), onClick = { onConfirm(sampledRgbState.intValue) }) {
                        Text("Use")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenColorReadout(sampledRgbState: State<Int>) {
    val sampledRgb = sampledRgbState.value
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(sampledRgb.toOpaqueColor())
            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
    Text(
        text = "#${sampledRgb.toRgbHex()}",
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun ScreenColorLoupeOverlay(
    bitmap: Bitmap,
    samplePointState: State<Offset?>,
    sampleNormState: State<Offset?>,
    sampledRgbState: State<Int>,
) {
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val loupeRadius = 46.dp.toPx()
                val edgePadX = loupeRadius + 12.dp.toPx()
                val topPad = loupeRadius + 24.dp.toPx()
                val bottomPad = loupeRadius + 96.dp.toPx()
                val reticleRadius = 6.dp.toPx()
                val reticleOuterStroke = Stroke(2.5.dp.toPx())
                val reticleInnerStroke = Stroke(1.25.dp.toPx())
                val centerCellStroke = Stroke(1.5.dp.toPx())
                val colorRingStroke = Stroke(6.dp.toPx())
                val whiteRingStroke = Stroke(2.dp.toPx())
                val shadowRingStroke = Stroke(1.dp.toPx())
                val whiteRingRadius = loupeRadius + 3.dp.toPx()
                val shadowRingRadius = loupeRadius + 4.5.dp.toPx()
                val gridHalf = 4
                val gridCount = gridHalf * 2 + 1
                val cellSize = (loupeRadius * 2f) / gridCount
                val cellDrawSize = Size(cellSize + 0.5f, cellSize + 0.5f)
                val centerCellSize = Size(cellSize, cellSize)
                val clipPath = Path()
                val pixelBuf = IntArray(gridCount * gridCount)

                onDrawBehind {
                    val point = samplePointState.value ?: return@onDrawBehind
                    val norm = sampleNormState.value ?: return@onDrawBehind
                    if (bitmap.isRecycled) return@onDrawBehind

                    val offsetY = if (point.y > loupeRadius * 2.5f) -loupeRadius * 1.9f else loupeRadius * 1.9f
                    val center = Offset(
                        x = point.x.coerceIn(edgePadX, (size.width - edgePadX).coerceAtLeast(loupeRadius)),
                        y = (point.y + offsetY).coerceIn(topPad, (size.height - bottomPad).coerceAtLeast(loupeRadius)),
                    )

                    drawCircle(Color.Black, reticleRadius, point, style = reticleOuterStroke)
                    drawCircle(Color.White, reticleRadius, point, style = reticleInnerStroke)

                    val bmpW = bitmap.width
                    val bmpH = bitmap.height
                    val bmpX = (norm.x * (bmpW - 1)).roundToInt()
                    val bmpY = (norm.y * (bmpH - 1)).roundToInt()
                    val srcLeft = (bmpX - gridHalf).coerceIn(0, bmpW - 1)
                    val srcTop = (bmpY - gridHalf).coerceIn(0, bmpH - 1)
                    val srcRight = (bmpX + gridHalf).coerceIn(0, bmpW - 1)
                    val srcBottom = (bmpY + gridHalf).coerceIn(0, bmpH - 1)
                    val readW = srcRight - srcLeft + 1
                    val readH = srcBottom - srcTop + 1
                    bitmap.getPixels(pixelBuf, 0, readW, srcLeft, srcTop, readW, readH)

                    clipPath.rewind()
                    clipPath.addOval(
                        androidx.compose.ui.geometry.Rect(
                            center.x - loupeRadius,
                            center.y - loupeRadius,
                            center.x + loupeRadius,
                            center.y + loupeRadius,
                        ),
                    )
                    clipPath(clipPath) {
                        for (dy in -gridHalf..gridHalf) {
                            val clampedY = (bmpY + dy).coerceIn(srcTop, srcBottom) - srcTop
                            val rowOffset = clampedY * readW
                            val top = center.y + (dy - 0.5f) * cellSize
                            for (dx in -gridHalf..gridHalf) {
                                val clampedX = (bmpX + dx).coerceIn(srcLeft, srcRight) - srcLeft
                                val pixelColor = pixelBuf[rowOffset + clampedX].toOpaqueColor()
                                drawRect(
                                    color = pixelColor,
                                    topLeft = Offset(center.x + (dx - 0.5f) * cellSize, top),
                                    size = cellDrawSize,
                                )
                            }
                        }
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(center.x - cellSize / 2f, center.y - cellSize / 2f),
                            size = centerCellSize,
                            style = centerCellStroke,
                        )
                    }

                    drawCircle(sampledRgbState.value.toOpaqueColor(), loupeRadius, center, style = colorRingStroke)
                    drawCircle(Color.White, whiteRingRadius, center, style = whiteRingStroke)
                    drawCircle(Color.Black.copy(alpha = 0.6f), shadowRingRadius, center, style = shadowRingStroke)
                }
            },
    )
}
