package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.lang.reflect.Method
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.math.roundToInt

internal const val hasFullBackdropBlur = true

/** Resolve only the required blur methods, without process-wide hidden API exemptions.
 * Ordinary reflection can hide these methods even when the system supports backdrop blur.
 */
private object BackdropBlurApi {
    @RequiresApi(Build.VERSION_CODES.P)
    private fun method(owner: Class<*>, name: String, vararg parameters: Class<*>): Method =
        runCatching { owner.getMethod(name, *parameters) }.getOrElse {
            HiddenApiBypass.getDeclaredMethod(owner, name, *parameters)
        }

    val methods: Array<Method>? by lazy {
        if (Build.VERSION.SDK_INT < 31) return@lazy null
        runCatching {
            val root = Class.forName("android.view.ViewRootImpl")
            val drawable = Class.forName("com.android.internal.graphics.drawable.BackgroundBlurDrawable")
            arrayOf(
                method(View::class.java, "getViewRootImpl"),
                method(root, "createBackgroundBlurDrawable"),
                method(drawable, "setBlurRadius", Int::class.javaPrimitiveType!!),
                method(drawable, "setCornerRadius", Float::class.javaPrimitiveType!!),
            )
        }.onFailure {
            Log.w("IslandBackdropBlur", "Backdrop blur method lookup failed; system support does not imply app API access", it)
        }.getOrNull()
    }

    val setIndividualCorners: Method? by lazy {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@lazy null
        val drawable = methods?.get(3)?.declaringClass ?: return@lazy null
        val float = Float::class.javaPrimitiveType!!
        runCatching { method(drawable, "setCornerRadius", float, float, float, float) }.getOrNull()
    }
}

internal fun isFullBackdropBlurAvailable(): Boolean = BackdropBlurApi.methods != null

/** Draws one native blur region with rounded corners. */
private class IslandBlurView(context: Context) : View(context) {
    private var drawable: Drawable? = null
    private var failed = false
    private var radius = 0
    private var corners = backdropBlurCorners(0f, null)
    private var appliedRadius = -1
    var onApplied: (Boolean) -> Unit = {}
    var onUnavailable: () -> Unit = {}
    private var appliedCorners: BackdropBlurCorners? = null

    init { setWillNotDraw(false) }

    fun update(radiusPx: Float, cornerRadii: BackdropBlurCorners) {
        val roundedRadius = radiusPx.roundToInt()
        if (radius == roundedRadius && corners == cornerRadii) return
        radius = roundedRadius
        corners = cornerRadii
        applyBlur()
    }

    private fun applyBlur() {
        val api = BackdropBlurApi.methods ?: return
        if (!isAttachedToWindow || failed) return
        try {
            val d = drawable ?: run {
                val root = checkNotNull(api[0].invoke(this))
                (api[1].invoke(root) as Drawable).also {
                    drawable = it
                    it.callback = this
                }
            }
            if (radius != appliedRadius) {
                api[2].invoke(d, radius)
                appliedRadius = radius
            }
            if (corners != appliedCorners) {
                val (topLeft, topRight, bottomLeft, bottomRight) = corners
                val maximum = maxOf(topLeft, topRight, bottomLeft, bottomRight)
                val individual = BackdropBlurApi.setIndividualCorners
                if (individual != null && corners != backdropBlurCorners(maximum, null)) {
                    individual.invoke(d, topLeft, topRight, bottomLeft, bottomRight)
                } else {
                    api[3].invoke(d, maximum)
                }
                appliedCorners = corners
            }
            d.setBounds(0, 0, width, height)
            onApplied(radius > 0 && width > 0 && height > 0 && isHardwareAccelerated)
            invalidate()
        } catch (error: ReflectiveOperationException) {
            Log.w("IslandBackdropBlur", "Backdrop blur invocation failed", error)
            clearBlur()
            failed = true
            onUnavailable()
        } catch (error: RuntimeException) {
            Log.w("IslandBackdropBlur", "Backdrop blur configuration failed", error)
            clearBlur()
            failed = true
            onUnavailable()
        }
    }

    fun clearBlur() {
        onApplied(false)
        drawable?.let { d ->
            runCatching { BackdropBlurApi.methods?.get(2)?.invoke(d, 0) }
            d.callback = null
        }
        drawable = null
        appliedRadius = -1
        appliedCorners = null
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        failed = false
        applyBlur()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { applyBlur() }
    override fun onDetachedFromWindow() {
        clearBlur()
        super.onDetachedFromWindow()
    }
    override fun onDraw(canvas: Canvas) { drawable?.draw(canvas) }
    override fun verifyDrawable(who: Drawable): Boolean = who === drawable || super.verifyDrawable(who)
}

@Composable
internal fun FullBackdropBlur(
    radiusPx: Float,
    corners: BackdropBlurCorners,
    modifier: Modifier,
    onApplied: (Boolean) -> Unit,
    onUnavailable: () -> Unit,
) {
    AndroidView(
        factory = { IslandBlurView(it) },
        modifier = modifier,
        update = {
            it.onApplied = onApplied
            it.onUnavailable = onUnavailable
            it.update(radiusPx, corners)
        },
        onRelease = { it.clearBlur() },
    )
}
