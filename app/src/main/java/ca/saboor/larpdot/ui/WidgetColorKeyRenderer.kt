package ca.saboor.larpdot.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.annotation.RequiresApi
import ca.saboor.larpdot.service.WidgetColorKey

internal class WidgetColorKeyRenderer(private val view: View) {
    private var appliedKey: WidgetColorKey? = null
    private var shader: ColorKeyShader? = null

    private var crop: WidgetColorKeyCrop? = null
    private var sample: Bitmap? = null
    private var row = IntArray(0)
    private var pending = false
    private var lastScan = 0L
    private val scan = Runnable {
        pending = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@Runnable
        val target = crop ?: return@Runnable
        val key = appliedKey ?: return@Runnable
        val width = view.width
        val height = view.height
        if (width <= 0 || height <= 0 || !view.isAttachedToWindow) return@Runnable
        lastScan = SystemClock.uptimeMillis()
        val bitmap = sample?.takeIf { it.width == width && it.height == height } ?: run {
            sample?.recycle()
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { sample = it }
        }
        if (row.size < width) row = IntArray(width)
        bitmap.eraseColor(0)
        val bounds = runCatching {
            // Drawing the view directly samples its source before Android composites the root RenderEffect.
            view.draw(Canvas(bitmap))
            keyedWidgetBounds(bitmap, key, row)
        }.recoverCatching {
            // RemoteViews can contain hardware bitmaps, which cannot draw into a software canvas.
            val picture = Picture()
            val canvas = picture.beginRecording(width, height)
            try { view.draw(canvas) } finally { picture.endRecording() }
            val snapshot = Bitmap.createBitmap(picture, width, height, Bitmap.Config.ARGB_8888)
            try { keyedWidgetBounds(snapshot, key, row) } finally { snapshot.recycle() }
        }.getOrNull()
        target.update(width, height, bounds)
    }

    private val layoutListener = View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
        if (r - l != oldR - oldL || b - t != oldB - oldT) contentChanged()
    }

    fun contentChanged() {
        if (crop == null || pending) return
        pending = true
        view.postDelayed(scan, (lastScan + 160L - SystemClock.uptimeMillis()).coerceAtLeast(0L))
    }

    fun update(key: WidgetColorKey?, target: WidgetColorKeyCrop? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (appliedKey == key && crop === target) return
        view.setRenderEffect(key?.let {
            val colorShader = shader ?: ColorKeyShader().also { shader = it }
            colorShader.effect(it)
        })
        if (crop == null && target != null) view.addOnLayoutChangeListener(layoutListener)
        if (crop != null && target == null) view.removeOnLayoutChangeListener(layoutListener)
        appliedKey = key
        crop = target
        if (target == null) {
            view.removeCallbacks(scan)
            pending = false
            sample?.recycle()
            sample = null
            row = IntArray(0)
        } else {
            contentChanged()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ColorKeyShader {
    private val shader = RuntimeShader(
        """
        uniform shader widget;
        layout(color) uniform float4 keyColor;
        uniform float tolerance;

        half4 main(float2 position) {
            half4 pixel = widget.eval(position);
            float3 rgb = float3(pixel.rgb) / max(float(pixel.a), 0.0001);
            float3 delta = abs(rgb - keyColor.rgb);
            float difference = max(delta.r, max(delta.g, delta.b));
            float keep = smoothstep(tolerance, tolerance + 0.06, difference);
            return pixel * half(keep);
        }
        """.trimIndent(),
    )

    fun effect(key: WidgetColorKey): RenderEffect {
        shader.setColorUniform("keyColor", key.rgb or 0xFF000000.toInt())
        shader.setFloatUniform("tolerance", key.tolerancePercent / 100f)
        return RenderEffect.createRuntimeShaderEffect(shader, "widget")
    }
}
