package ca.saboor.larpdot.service

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.core.content.edit
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityState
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
    data class SurfaceEndpoint(val provider: Provider, val remote: Messenger, val cardId: String? = null)
    data class CampfireCard(val title: String, val summary: String, val detail: String)
    val campfireCards = MutableStateFlow<Map<String, CampfireCard>>(emptyMap())
    val surfaceConnections = MutableStateFlow<Map<String, SurfaceEndpoint>>(emptyMap())
    val attachments = MutableStateFlow<Map<String, Attachment>>(emptyMap())
    data class Option(val id: String, val label: String, val checked: Boolean)
    data class OptionSession(val options: List<Option>, val set: (String, Boolean) -> Unit)
    val optionSessions = MutableStateFlow<Map<String, OptionSession>>(emptyMap())
    private val validId = Regex("[A-Za-z0-9_.-]{1,64}")

    private fun Bundle.text(field: String, limit: Int) = getString(field).orEmpty().trim().take(limit)

    @Suppress("DEPRECATION")
    private fun Bundle.action(field: String, pkg: String) =
        (getParcelable<Parcelable>(field) as? PendingIntent)?.takeIf { it.creatorPackage == pkg }

    @Suppress("DEPRECATION")
    private fun Bundle.entries(field: String): Map<String, Bundle> = buildMap {
        for (value in getParcelableArrayList<Parcelable>(field).orEmpty().take(32)) {
            val entry = value as? Bundle ?: continue
            val id = entry.getString("id") ?: continue
            if (id.matches(validId) && id !in this) put(id, entry)
        }
    }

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

    // Settings must discover new providers, even before the user approves one.
    fun packageChanges(c: Context): Flow<Unit> = packageChanges(c, emptySet())

    private fun packageChanges(c: Context, packages: Set<String>): Flow<Unit> = callbackFlow {
        val app = c.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { trySend(Unit) }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
            packages.forEach { addDataSchemeSpecificPart(it, PatternMatcher.PATTERN_LITERAL) }
        }
        val registered = app.tryRegisterReceiver(receiver, filter)
        // Discovery and approved connections still work without package broadcasts.
        trySend(Unit)
        awaitClose { if (registered) app.releaseReceiver(receiver) }
    }.conflate()

    suspend fun observe(c: Context) {
        val approvals = revision.map {
            // Each grant starts with a flattened package/class. Keep the full key for identity checks.
            prefs(c).all.filterValues { it == true }.keys.associateWith { it.substringBefore('/') }
        }
        combine(approvals, OverlayPreferences.appBlacklistEnabledFlow,
            OverlayPreferences.blacklistedPackagesFlow) { grants, enabled, blocked ->
            if (enabled) grants.filterValues { it !in blocked } else grants
        }.distinctUntilChanged().collectLatest { active ->
            if (active.isEmpty()) return@collectLatest
            packageChanges(c, active.values.toSet()).collectLatest {
                val providers = withContext(Dispatchers.IO) { discover(c) }.filter { it.grant in active }
                coroutineScope { for (provider in providers) launch { connect(c, provider) } }
            }
        }
    }

    private suspend fun connect(c: Context, p: Provider) {
        val key = "glance:provider:" + p.component.flattenToString()
        val pkg = p.component.packageName
        var published = emptySet<String>()
        var standalone = emptySet<String>()
        fun clear() {
            optionSessions.update { it - p.grant }
            campfireCards.update { it - published }
            surfaceConnections.update { it - published }
            NotificationActivityState.replaceProviderCards(standalone, emptyList())
            attachments.update { it - key }
            published = emptySet()
            standalone = emptySet()
        }
        while (currentCoroutineContext().isActive) {
            val disconnected = CompletableDeferred<Unit>()
            var remote: Messenger? = null
            var active = true
            lateinit var host: Messenger
            fun changeOption(id: String, checked: Boolean) {
                if (!active || disconnected.isCompleted || !approved(c, p) || OverlayPreferences.isPackageBlacklisted(pkg) ||
                    !OverlayPreferences.isEnabledFlow.value || !OverlayPreferences.notificationActivitySettingsFlow.value.enabled ||
                    c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked ||
                    optionSessions.value[p.grant]?.options?.any { it.id == id } != true) return
                runCatching { remote?.send(Message.obtain(null, 8).apply {
                    replyTo = host
                    data = Bundle().apply { putString("id", id); putBoolean("checked", checked) }
                }) }.onFailure { disconnected.complete(Unit) }
            }
            host = Messenger(object : Handler(Looper.getMainLooper()) {
                override fun handleMessage(msg: Message) {
                    if (!active || disconnected.isCompleted || msg.what != 3 || msg.sendingUid != p.uid ||
                        !approved(c, p) || OverlayPreferences.isPackageBlacklisted(pkg)) return
                    runCatching {
                        val b = msg.data
                        val cards = mutableListOf<NotificationActivityInfo>()
                        val surfaces = mutableMapOf<String, SurfaceEndpoint>()
                        val campfire = mutableMapOf<String, CampfireCard>()
                        fun readCard(data: Bundle, id: String?) {
                            val cardKey = if (id == null) key else "$key#$id"
                            val title = data.text("title", 100)
                            if (title.isNotEmpty()) {
                                val height = if (Build.VERSION.SDK_INT >= 30 && data.getBoolean("expandedSurface"))
                                    data.getInt("heightDp", 168).coerceIn(64, 320) else 0
                                if (height > 0) remote?.let { surfaces[cardKey] = SurfaceEndpoint(p, it, id) }
                                val label = data.text("actionLabel", 40)
                                val button = data.action("action", pkg)
                                cards += glance(cardKey, p.label, title, data.text("detail", 600),
                                    data.text("compact", 32), 0L, data.action("open", pkg), pkg).copy(
                                    providerHeightDp = height, actions = if (label.isEmpty() || button == null) emptyList()
                                    else listOf(NotificationActivityAction(label, button)))
                            }
                            val campTitle = data.text("campfireTitle", 100)
                            if (campTitle.isNotEmpty()) campfire[cardKey] = CampfireCard(campTitle,
                                data.text("campfireSummary", 200), data.text("campfireDetail", 2000))
                        }
                        readCard(b, null)
                        for ((id, data) in b.entries("cards")) readCard(data, id)
                        val options = b.entries("options").mapNotNull { (id, data) ->
                            val label = data.text("label", 80)
                            if (label.isBlank()) null else Option(id, label, data.getBoolean("checked"))
                        }
                        optionSessions.update { sessions ->
                            if (options.isEmpty()) sessions - p.grant else sessions + (p.grant to OptionSession(options, ::changeOption))
                        }
                        val track = b.text("track", 256)
                        val lyric = b.text("attachment", 400)
                        attachments.update {
                            if (track.isBlank() || lyric.isBlank()) it - key else it + (key to Attachment(pkg, track,
                                b.text("artist", 256), lyric, b.action("action", pkg)))
                        }
                        surfaceConnections.update { it - published + surfaces }
                        campfireCards.update { it - published + campfire }
                        NotificationActivityState.replaceProviderCards(standalone, cards)
                        standalone = cards.mapTo(mutableSetOf()) { it.key }
                        published = standalone + campfire.keys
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
                // Android can register the connection before bindService returns false or throws.
                runCatching { c.unbindService(connection) }
                clear()
            }
            delay(5_000)
        }
    }
}
