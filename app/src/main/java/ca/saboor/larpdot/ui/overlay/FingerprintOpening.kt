package ca.saboor.larpdot.ui.overlay

import android.graphics.Region
import android.os.Build
import android.view.Surface
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.toRect
import ca.saboor.larpdot.service.OverlayPreferences

@Composable
internal fun Modifier.fingerprintOpening(host: IslandBackdropBlurHost?): Modifier {
    if (Build.VERSION.SDK_INT < 33) return this
    val opening by OverlayPreferences.fingerprintOpeningFlow.collectAsState()
    if (!opening.enabled) return this
    val view = LocalView.current
    val screen = remember(view, LocalConfiguration.current) { expandedListScreenSize(view.context) }
    val sensor = opening.bounds(screen, view.display?.rotation ?: Surface.ROTATION_0)
    DisposableEffect(host, sensor) {
        host?.fingerprintBounds = sensor
        onDispose { host?.fingerprintBounds = null }
    }
    return excludeFingerprint(sensor)
}

@RequiresApi(33)
@Composable
internal fun Modifier.excludeFingerprint(sensor: IntRect): Modifier {
    val view = LocalView.current
    var opening by remember(view) { mutableStateOf<Path?>(null) }
    DisposableEffect(view, sensor) {
        val root = view.rootView
        val stop = root.watchScreenBounds { window ->
            if (window.overlaps(sensor)) {
                val path = Path().apply { addOval(sensor.translate(-window.topLeft).toRect()) }
                val touchable = Region(0, 0, window.width, window.height)
                val excluded = Region().apply { setPath(path.asAndroidPath(), touchable) }
                touchable.op(excluded, Region.Op.DIFFERENCE)
                root.rootSurfaceControl?.setTouchableRegion(touchable)
                val offset = IntArray(2)
                view.getLocationInWindow(offset)
                path.translate(Offset(-offset[0].toFloat(), -offset[1].toFloat()))
                opening = path
            } else {
                root.rootSurfaceControl?.setTouchableRegion(null)
                opening = null
            }
        }
        onDispose {
            stop()
            root.rootSurfaceControl?.setTouchableRegion(null)
            opening = null
        }
    }
    return drawWithContent {
        val path = opening
        if (path == null) drawContent()
        else clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }
}

// WindowManager can move a bottom-anchored window without moving any Compose nodes.
private fun View.watchScreenBounds(onChange: (IntRect) -> Unit): () -> Unit {
    val position = IntArray(2)
    val previous = android.graphics.Rect()
    fun update() {
        if (width <= 0 || height <= 0 || !isAttachedToWindow) return
        getLocationOnScreen(position)
        if (previous.left == position[0] && previous.top == position[1] &&
            previous.width() == width && previous.height() == height
        ) return
        previous.set(position[0], position[1], position[0] + width, position[1] + height)
        onChange(IntRect(previous.left, previous.top, previous.right, previous.bottom))
    }
    val listener = ViewTreeObserver.OnPreDrawListener { update(); true }
    val tree = viewTreeObserver
    tree.addOnPreDrawListener(listener)
    update()
    return { if (tree.isAlive) tree.removeOnPreDrawListener(listener) }
}
