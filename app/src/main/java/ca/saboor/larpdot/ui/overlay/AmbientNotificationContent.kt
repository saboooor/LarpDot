package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.RemoteViews
import android.widget.SeekBar
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.view.drawToBitmap
import kotlin.math.roundToInt

// A RemoteViews layout may carry its own buttons. Use a detached, non-interactive
// view for the move so we can shrink those too, without reinflating at every width.
@Composable
internal fun MovingNotificationContent(
    remoteViews: RemoteViews, fallback: String, modifier: Modifier, motion: ListMotion,
) {
    val context = LocalContext.current
    val content = remember(context, remoteViews) {
        runCatching {
            val themed = darkNotificationViewContext(context)
            MovingNotification(remoteViews.apply(themed, FrameLayout(themed)))
        }.getOrNull()
    }
    if (content == null) {
        if (motion.ambient) AmbientNotificationContent(null, fallback, modifier)
        return
    }
    val limit = with(LocalDensity.current) { 260.dp.roundToPx() }
    Layout(
        content = {},
        modifier = modifier.clipToBounds().clearAndSetSemantics {
            contentDescription = "Notification content"
        }.drawBehind {
            val fraction = motion.progress(false)
            drawIntoCanvas { canvas ->
                // App-provided layouts can fail to measure or draw on this device.
                runCatching { content.draw(canvas.nativeCanvas, size.width.roundToInt(), limit, fraction) }
            }
        },
    ) { _, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val height = runCatching {
            content.measure(width, limit, motion.progress(isLookingAhead))
        }.getOrDefault(0)
        layout(width, constraints.constrainHeight(height)) {}
    }
}

private class MovingNotification(private val root: View) {
    private class Part(val view: View, val control: Boolean) {
        private val x = view.translationX
        private val y = view.translationY
        private val scaleX = view.scaleX
        private val scaleY = view.scaleY
        private var endX = 0
        private var endY = 0

        fun capture() {
            // For controls the parent bounds tell us which axis releases space.
            val target = if (control) (view.parent as? View ?: view) else view
            endX = if (control) target.width else target.left
            endY = if (control) target.height else target.top
        }

        fun place(p: Float) {
            if (control) {
                val parent = view.parent as? View
                val closeX = parent != null && parent.width > endX
                val closeY = parent != null && parent.height > endY
                view.translationX = x + if (closeX) (minOf(view.left, endX) - view.left - view.width / 2f) * p else 0f
                view.translationY = y + if (closeY) (minOf(view.top, endY) - view.top - view.height / 2f) * p else 0f
                view.scaleX = scaleX * (1f - p)
                view.scaleY = scaleY * (1f - p)
            } else {
                view.translationX = x + (endX - view.left) * p
                view.translationY = y + (endY - view.top) * p
            }
        }
    }

    private val parts = mutableListOf<Part>()
    private var measuredWidth = -1
    private var lockHeight = 0
    private var ambientHeight = 0

    init {
        root.visitNotificationParts { view, control -> parts.add(Part(view, control)) }
        if (parts.none { it.control }) parts.clear()
    }

    fun measure(width: Int, limit: Int, progress: Float): Int {
        if (width <= 0) return 0
        if (measuredWidth != width) {
            // Measure both arrangements once per width. Draw the full tree with
            // each surviving child translated toward its read-only position.
            for (part in parts) if (part.control) part.view.visibility = View.GONE
            ambientHeight = root.measureNotification(width, limit)
            for (part in parts) part.capture()
            for (part in parts) if (part.control) part.view.visibility = View.VISIBLE
            lockHeight = root.measureNotification(width, null)
            measuredWidth = width
        }
        return lerp(lockHeight, ambientHeight, progress)
    }

    fun draw(canvas: Canvas, width: Int, limit: Int, progress: Float) {
        if (measure(width, limit, progress) <= 0) return
        for (part in parts) part.place(progress)
        val save = canvas.save()
        try { root.draw(canvas) } finally { canvas.restoreToCount(save) }
    }
}

/** Render the privacy-filtered notification once per update, without attaching its views to AOD. */
@Composable
internal fun AmbientNotificationContent(remoteViews: RemoteViews?, fallback: String, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val context = LocalContext.current
        val width = constraints.maxWidth.takeIf { constraints.hasBoundedWidth && it > 0 }
        val heightLimit = with(LocalDensity.current) { 260.dp.roundToPx() }
        val image = remember(context, remoteViews, width, heightLimit) {
            if (remoteViews == null || width == null) null
            else runCatching { remoteViews.ambientSnapshot(context, width, heightLimit).asImageBitmap() }.getOrNull()
        }
        if (image != null) {
            Image(image, contentDescription = "Notification content", modifier = Modifier.fillMaxWidth())
        } else if (fallback.isNotBlank()) {
            Text(fallback, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun RemoteViews.ambientSnapshot(context: Context, width: Int, heightLimit: Int): Bitmap {
    val themed = darkNotificationViewContext(context)
    val view = apply(themed, FrameLayout(themed))
    view.visitNotificationParts { part, control -> if (control) part.visibility = View.GONE }
    val height = view.measureNotification(width, heightLimit)
    require(height > 0)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return view.drawToBitmap()
    // Picture also handles hardware-backed images supplied by the posting app.
    val picture = Picture()
    val canvas = picture.beginRecording(width, height)
    try { view.draw(canvas) } finally { picture.endRecording() }
    return Bitmap.createBitmap(picture)
}

private fun View.measureNotification(width: Int, limit: Int?): Int {
    if (visibility != View.VISIBLE) return 0
    val fixed = layoutParams?.height?.takeIf { it > 0 }
    val mode = when {
        fixed != null -> View.MeasureSpec.EXACTLY
        limit != null -> View.MeasureSpec.AT_MOST
        else -> View.MeasureSpec.UNSPECIFIED
    }
    val height = if (limit == null) fixed ?: 0 else minOf(fixed ?: limit, limit)
    measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, mode))
    layout(0, 0, width, measuredHeight)
    return measuredHeight
}

private val actionContainers = setOf("actions", "actions_container", "remote_input", "smart_reply_container")

private fun View.visitNotificationParts(visit: (View, Boolean) -> Unit) {
    if (visibility != View.VISIBLE) return
    val entry = if (id == View.NO_ID) null else runCatching { resources.getResourceEntryName(id) }.getOrNull()
    // The whole notification may be a tap target. Keep its layout, but omit individual actions.
    val control = this is Button || this is ImageButton || this is EditText || this is SeekBar ||
        entry in actionContainers || (parent != null && this !is ViewGroup && hasOnClickListeners())
    visit(this, control)
    if (!control && this is ViewGroup) {
        for (i in 0 until childCount) getChildAt(i).visitNotificationParts(visit)
    }
}
