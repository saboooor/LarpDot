package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.core.content.edit
import androidx.core.content.ContextCompat
import ca.saboor.larpdot.notification.NotificationActivityAction
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import java.security.MessageDigest

/** Version-one Android Messenger contract, also usable from a provider written in Java. */
internal object IslandProviders {
    const val ACTION = "ca.saboor.larpdot.action.ISLAND_PROVIDER"
    data class Provider(val component: ComponentName, val label: String, val grant: String, val uid: Int)
    data class Attachment(val owner: String, val track: String, val artist: String, val text: String, val action: PendingIntent?) {
        fun matches(media: ca.saboor.larpdot.media.MediaTrackInfo): Boolean = media.hasMedia &&
            track.equals(media.title, true) && (artist.isBlank() || artist.equals(media.artist, true))
    }
    data class SurfaceEndpoint(val provider: Provider, val remote: Messenger)
    val surfaceConnections = MutableStateFlow<Map<String, SurfaceEndpoint>>(emptyMap())
    val attachments = MutableStateFlow<Map<String, Attachment>>(emptyMap())
    val revision = MutableStateFlow(0)
    private fun prefs(c: Context) = c.getSharedPreferences("island_provider_grants", Context.MODE_PRIVATE)
    fun approved(c: Context, p: Provider) = prefs(c).getBoolean(p.grant, false)
    fun approve(c: Context, p: Provider, allow: Boolean) {
        prefs(c).edit { if (allow) putBoolean(p.grant, true) else remove(p.grant) }
        revision.update { it + 1 }
    }

    @Suppress("DEPRECATION")
    fun discover(c: Context): List<Provider> {
        val pm = c.packageManager
        return pm.queryIntentServices(Intent(ACTION), 0).mapNotNull { result ->
            val service = result.serviceInfo ?: return@mapNotNull null
            if (!service.exported || !service.enabled) return@mapNotNull null
            runCatching {
                val pkg = service.packageName
                val component = ComponentName(pkg, service.name)
                val info = pm.getPackageInfo(pkg, if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
                val signers = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
                if (signers.isNullOrEmpty()) return@mapNotNull null
                val certs = signers.map { signer ->
                    MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).joinToString("") { "%02x".format(it) }
                }.sorted().joinToString(".")
                Provider(component, service.loadLabel(pm).toString(),
                    "${component.flattenToString()}:${info.firstInstallTime}:$certs", service.applicationInfo.uid)
            }.getOrNull()
        }.distinctBy { it.component }.sortedBy { it.label }
    }

    fun packageChanges(c: Context): Flow<Unit> = callbackFlow {
        val app = c.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(Unit)
        awaitClose { app.unregisterReceiver(receiver) }
    }.conflate()

    suspend fun observe(c: Context) {
        combine(packageChanges(c), revision, OverlayPreferences.appBlacklistEnabledFlow,
            OverlayPreferences.blacklistedPackagesFlow) { _, _, _, _ -> Unit }.collectLatest {
            if (prefs(c).all.isEmpty()) return@collectLatest
            val providers = withContext(Dispatchers.IO) { discover(c) }.filter { approved(c, it) && !OverlayPreferences.isPackageBlacklisted(it.component.packageName) }
            coroutineScope { for (provider in providers) launch { connect(c, provider) } }
        }
    }

    private suspend fun connect(c: Context, p: Provider) {
        val key = "glance:provider:" + p.component.flattenToString()
        val pkg = p.component.packageName
        fun clear() {
            surfaceConnections.update { it - key }
            publishGlance(key, null)
            attachments.update { it - key }
        }
        while (currentCoroutineContext().isActive) {
            val disconnected = CompletableDeferred<Unit>()
            var remote: Messenger? = null
            var active = true
            val host = Messenger(object : Handler(Looper.getMainLooper()) {
                override fun handleMessage(msg: Message) {
                    if (!active || disconnected.isCompleted || msg.what != 3 || msg.sendingUid != p.uid ||
                        !approved(c, p) || OverlayPreferences.isPackageBlacklisted(pkg)) return
                    runCatching {
                        val b = msg.data
                        fun text(field: String, limit: Int) = b.getString(field).orEmpty().trim().take(limit)
                        @Suppress("DEPRECATION")
                        fun action(field: String) = (b.getParcelable<PendingIntent>(field))?.takeIf { it.creatorPackage == pkg }
                        val title = text("title", 100)
                        val label = text("actionLabel", 40)
                        val button = action("action")
                        val surfaceHeight = if (title.isNotEmpty() && b.getBoolean("expandedSurface") && Build.VERSION.SDK_INT >= 30)
                            b.getInt("heightDp", 168).coerceIn(64, 320) else 0
                        val endpoint = remote?.takeIf { surfaceHeight > 0 }?.let { SurfaceEndpoint(p, it) }
                        surfaceConnections.update { if (endpoint == null) it - key else it + (key to endpoint) }
                        val item = if (title.isEmpty()) null else glance(key, p.label, title, text("detail", 600),
                            text("compact", 32), 0L, action("open"), pkg).copy(
                            providerHeightDp = surfaceHeight,
                            actions = if (button != null && label.isNotBlank()) listOf(NotificationActivityAction(label, button)) else emptyList())
                        val track = text("track", 256)
                        val lyric = text("attachment", 400)
                        attachments.update {
                            if (track.isBlank() || lyric.isBlank()) it - key else it + (key to Attachment(pkg, track, text("artist", 256), lyric, button))
                        }
                        publishGlance(key, item)
                    }.onFailure { clear() }
                }
            })
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    if (!active) return
                    remote = Messenger(binder)
                    runCatching { remote.send(Message.obtain(null, 1).apply { replyTo = host; arg1 = 1 }) }.onFailure { disconnected.complete(Unit) }
                }
                override fun onServiceDisconnected(name: ComponentName) { if (active) { clear(); disconnected.complete(Unit) } }
                override fun onBindingDied(name: ComponentName) { if (active) { clear(); disconnected.complete(Unit) } }
                override fun onNullBinding(name: ComponentName) { disconnected.complete(Unit) }
            }
            // Recheck the installed signer on every retry, including after process death.
            if (withContext(Dispatchers.IO) { discover(c).none { it.grant == p.grant } } || !approved(c, p)) return
            val bound = runCatching { c.bindService(Intent(ACTION).setComponent(p.component), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
            try { if (bound) disconnected.await() } finally {
                active = false
                runCatching { remote?.send(Message.obtain(null, 2).apply { replyTo = host }) }
                if (bound) c.unbindService(connection)
                clear()
            }
            delay(5_000)
        }
    }
}
