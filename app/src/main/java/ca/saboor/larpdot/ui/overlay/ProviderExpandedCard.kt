package ca.saboor.larpdot.ui.overlay

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.*
import android.view.SurfaceControlViewHost.SurfacePackage
import android.view.SurfaceView
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.IslandProviders
import ca.saboor.larpdot.service.OverlayPreferences

/** Each attachment gets a fresh reply binder. A delayed reply cannot attach to a later card. */
@RequiresApi(30)
private class SurfaceRequest(
    val context: Context, val key: String, val endpoint: IslandProviders.SurfaceEndpoint,
    val view: SurfaceView, val onSnapshot: (Bitmap) -> Unit, val onReady: () -> Unit,
) {
    var active = true
    private fun authorized() = active && IslandProviders.surfaceConnections.value[key] == endpoint &&
        IslandProviders.approved(context, endpoint.provider) && !OverlayPreferences.isPackageBlacklisted(endpoint.provider.component.packageName) &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private val reply = Messenger(object : Handler(Looper.getMainLooper()) {
        @Suppress("DEPRECATION")
        override fun handleMessage(msg: Message) {
            if (msg.what != 5 || msg.sendingUid != endpoint.provider.uid) return
            runCatching {
                val surface = msg.data.getParcelable("surface") as? SurfacePackage
                if (!authorized() || !view.isAttachedToWindow) {
                    surface?.release()
                    return
                }
                surface?.let {
                    view.setChildSurfacePackage(it)
                    onReady()
                }
                val bitmap = msg.data.getParcelable("snapshot") as? Bitmap
                if (bitmap != null && bitmap.width in 1..1536 && bitmap.height in 1..1536 && bitmap.byteCount <= 4_194_304)
                    onSnapshot(bitmap)
            }
        }
    })
    private fun send(type: Int, data: Bundle) {
        runCatching { endpoint.remote.send(Message.obtain(null, type).also { it.replyTo = reply; it.data = data }) }
    }
    fun request() {
        if (!authorized()) return
        val token = view.hostToken ?: return
        send(4, Bundle().apply {
            endpoint.cardId?.let { putString("cardId", it) }
            putBinder("hostToken", token)
            putInt("displayId", view.display.displayId)
            putInt("widthPx", view.width)
            putInt("heightPx", view.height)
        })
    }
    fun tap(x: Float, y: Float) {
        if (authorized() && x >= 0 && y >= 0 && x < view.width && y < view.height)
            send(7, Bundle().apply { putFloat("x", x); putFloat("y", y) })
    }
    fun release() {
        if (active) { active = false; send(6, Bundle.EMPTY) }
    }
}

@RequiresApi(30)
@Composable
internal fun ProviderExpandedCard(
    endpoint: IslandProviders.SurfaceEndpoint, info: NotificationActivityInfo, live: Boolean, modifier: Modifier,
) {
    val context = LocalContext.current
    key(endpoint, info.key) {
        var snapshot by remember { mutableStateOf<Bitmap?>(null) }
        var ready by remember(live) { mutableStateOf(false) }
        var request by remember { mutableStateOf<SurfaceRequest?>(null) }
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (snapshot != null) Image(snapshot!!.asImageBitmap(), info.title, Modifier.fillMaxSize().islandSpread(), contentScale = ContentScale.FillBounds)
            else if (!ready) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(info.title, Modifier.islandSpread(), color = Color.White)
                info.text?.let { Text(it, Modifier.islandSpread(), color = Color.LightGray) }
                if (info.contentIntent != null) TextButton(modifier = Modifier.islandSpread(), onClick = {
                    NotificationActionUnlock.run(context) {
                        NotificationActivityState.eligibleActivities.value.firstOrNull { it.key == info.key }?.let { NotificationActivityState.open(context, it) }
                    }
                }) { Text("Open") }
                val controls = LocalIslandControlFeedback.current
                info.actions.forEach { action -> TextButton(modifier = Modifier.islandSpread(), onClick = { controls.performNotificationAction(context, info.key, action) }) { Text(action.title) } }
            }
            if (live) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c -> SurfaceView(c).apply {
                        setZOrderOnTop(true)
                        holder.setFormat(PixelFormat.TRANSLUCENT)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        fun attach() {
                            if (!isAttachedToWindow || width <= 0 || height <= 0) return
                            request?.release()
                            ready = false
                            request = SurfaceRequest(c, info.key, endpoint, this, { snapshot = it }, { ready = true }).also { it.request() }
                        }
                        addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
                            if (r-l != or-ol || b-t != ob-ot || request == null) attach()
                        }
                        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: View) { post { if (request == null) attach() } }
                            override fun onViewDetachedFromWindow(v: View) { request?.release(); request = null }
                        })
                    } },
                )
                if (ready || snapshot != null) Box(Modifier.fillMaxSize().pointerInput(request) { detectTapGestures { request?.tap(it.x, it.y) } })
            }
        }
    }
}
