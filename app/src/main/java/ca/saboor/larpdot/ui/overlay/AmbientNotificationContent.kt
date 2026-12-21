package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap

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
    view.hideNotificationActions()
    val fixedHeight = view.layoutParams?.height?.takeIf { it > 0 }
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(
            minOf(fixedHeight ?: heightLimit, heightLimit),
            if (fixedHeight != null) View.MeasureSpec.EXACTLY else View.MeasureSpec.AT_MOST,
        ),
    )
    val height = view.measuredHeight
    require(view.visibility == View.VISIBLE && height > 0)
    view.layout(0, 0, width, height)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return view.drawToBitmap()
    // Picture also handles hardware-backed images supplied by the posting app.
    val picture = Picture()
    val canvas = picture.beginRecording(width, height)
    try { view.draw(canvas) } finally { picture.endRecording() }
    return Bitmap.createBitmap(picture)
}

private val actionContainers = setOf("actions", "actions_container", "remote_input", "smart_reply_container")

private fun View.hideNotificationActions() {
    if (visibility != View.VISIBLE) return
    val entry = if (id == View.NO_ID) null else runCatching { resources.getResourceEntryName(id) }.getOrNull()
    // The whole notification may be a tap target. Keep its layout, but omit individual actions.
    if (this is Button || this is ImageButton || this is EditText || this is SeekBar ||
        entry in actionContainers || (parent != null && this !is ViewGroup && hasOnClickListeners())
    ) {
        visibility = View.GONE
    } else if (this is ViewGroup) {
        for (i in 0 until childCount) getChildAt(i).hideNotificationActions()
    }
}
