package ca.saboor.larpdot.service

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.annotation.Keep
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

private const val ICON_BLACKLIST_KEY = "icon_blacklist"
private val VALID_BLACKLIST_CSV = Regex("^[a-zA-Z0-9_.,-]+$")

internal fun parseBlacklistRead(exitCode: Int, output: String): String? {
    if (exitCode != 0 || output.isEmpty()) return null
    val value = output.trim()
    // 'settings get' prints a line even for an empty or unset setting.
    if (value.isEmpty() || value == "null") return ""
    return value.takeIf { VALID_BLACKLIST_CSV.matches(it) }
}

/**
 * Started by Shizuku after its permission check. Writes/deletes Android's secure
 * `icon_blacklist` setting via the platform `settings` command, matching the
 * mechanism used by sameerasw/essentials without shelling through `sh -c`.
 */
@Keep
class StatusBarIconBlacklistService : IStatusBarIconBlacklist.Stub() {
    override fun getBlacklist(): String? = runCatching {
        val process = ProcessBuilder("settings", "get", "secure", ICON_BLACKLIST_KEY)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(3, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return@runCatching null
        }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        parseBlacklistRead(process.exitValue(), output)
    }.getOrNull()

    override fun setBlacklist(value: String?): Boolean = runCatching {
        val command = if (value.isNullOrBlank()) {
            listOf("settings", "delete", "secure", ICON_BLACKLIST_KEY)
        } else {
            val cleaned = value.trim()
            if (!VALID_BLACKLIST_CSV.matches(cleaned)) return@runCatching false
            listOf("settings", "put", "secure", ICON_BLACKLIST_KEY, cleaned)
        }
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(3, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return@runCatching false
        }
        process.exitValue() == 0
    }.getOrDefault(false)

    override fun destroy() = exitProcess(0)
}

internal class StatusBarIconBlacklistConnection(context: Context) : ServiceConnection {
    private val args = Shizuku.UserServiceArgs(ComponentName(context, StatusBarIconBlacklistService::class.java))
        .processNameSuffix("status_bar_icon_blacklist").daemon(false).version(2)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var service: IStatusBarIconBlacklist? = null
    private var pending: CompletableFuture<IStatusBarIconBlacklist>? = null

    @WorkerThread
    fun get(): IStatusBarIconBlacklist {
        check(Looper.myLooper() != Looper.getMainLooper())
        service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        val result = CompletableFuture<IStatusBarIconBlacklist>()
        main.post {
            val current = service
            if (current != null && current.asBinder().isBinderAlive) {
                result.complete(current)
            } else if (!result.isDone) {
                pending = result
                runCatching { Shizuku.bindUserService(args, this) }.onFailure {
                    pending = null
                    result.completeExceptionally(it)
                }
            }
        }
        return try {
            result.get(5, TimeUnit.SECONDS)
        } finally {
            result.cancel(false)
        }
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        service = IStatusBarIconBlacklist.Stub.asInterface(binder).also { pending?.complete(it) }
        pending = null
    }

    override fun onServiceDisconnected(name: ComponentName) {
        service = null
        pending?.completeExceptionally(IllegalStateException("Status bar icon service disconnected"))
        pending = null
    }
}

internal interface IconBlacklistBackend {
    fun canWrite(): Boolean
    /** Empty string means no slots are hidden. Null means the read failed. */
    fun readBlacklist(): String?
    fun writeBlacklist(value: String?): Boolean
}

internal fun IconBlacklistBackend.updateBlacklist(
    previousOwned: Set<String>,
    requestedOwned: Set<String>,
): IconBlacklistMerge? {
    val current = readBlacklist() ?: return null
    val merged = mergeIconBlacklist(current, previousOwned, requestedOwned)
    return merged.takeIf { writeBlacklist(it.mergedCsv) }
}

private class AndroidIconBlacklistBackend(private val context: Context) : IconBlacklistBackend {
    private val connection = StatusBarIconBlacklistConnection(context)

    private fun hasDirectPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    override fun canWrite(): Boolean = hasDirectPermission() || ShizukuCompat.isBinderReadyAndPermitted()

    override fun readBlacklist(): String? {
        if (hasDirectPermission()) {
            // getString returns null for both a missing key and a provider failure.
            val direct = runCatching {
                context.contentResolver.query(
                    Settings.Secure.getUriFor(ICON_BLACKLIST_KEY),
                    arrayOf(Settings.NameValueTable.VALUE), null, null, null,
                )?.use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }
            }.getOrNull()
            if (direct != null) return direct
        }
        if (!ShizukuCompat.isBinderReadyAndPermitted()) return null
        return runCatching { connection.get().blacklist }.getOrNull()
    }

    override fun writeBlacklist(value: String?): Boolean {
        if (hasDirectPermission()) {
            val ok = runCatching {
                Settings.Secure.putString(context.contentResolver, ICON_BLACKLIST_KEY, value)
            }.getOrDefault(false)
            if (ok) return true
        }
        if (!ShizukuCompat.isBinderReadyAndPermitted()) return false
        return runCatching { connection.get().setBlacklist(value) }.getOrDefault(false)
    }
}

/**
 * Dynamically hides right-side system status bar icons via `icon_blacklist` when the compact
 * island or right-side secondary bubbles need more room, respecting user priority order and
 * restoring any LarpDot-owned entries when space frees up or on restart.
 */
internal object ShizukuStatusBarIconController {
    private const val TAG = "StatusBarIconCtrl"
    private const val PREFS_NAME = "larpdot_status_bar_icon_blacklist"
    private const val KEY_OWNED_SLOTS = "owned_slots"
    private const val SETTLE_DELAY_MS = 220L
    private const val RELEASE_DEBOUNCE_MS = 300L

    private data class DemandSnapshot(
        val desiredRightDp: Float = 0f,
        val availableRightDp: Float = 0f,
        val active: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workMutex = Mutex()
    private val planner = RightStatusBarIconPlanner()
    private val demand = MutableStateFlow(DemandSnapshot())

    private val _hiddenIcons = MutableStateFlow<List<StatusBarHideableIcon>>(emptyList())
    val hiddenIcons: StateFlow<List<StatusBarHideableIcon>> = _hiddenIcons.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile private var appContext: Context? = null
    @Volatile private var backend: IconBlacklistBackend? = null
    @Volatile private var initialized = false
    private val reconcileTrigger = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private var releaseJob: Job? = null

    fun hasDirectSecureSettingsPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun canControl(context: Context): Boolean =
        hasDirectSecureSettingsPermission(context) || ShizukuCompat.status.value == ShizukuAccessState.READY

    fun initialize(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext ?: context
            appContext = app
            backend = AndroidIconBlacklistBackend(app)
            initialized = true
        }
        observeInputs()
    }

    @MainThread
    fun updateDemand(desiredRightDp: Float, availableRightDp: Float, active: Boolean) {
        val cleanDesired = if (active) desiredRightDp.coerceAtLeast(0f) else 0f
        if (!active || cleanDesired <= 0f) {
            // Only a return to active demand should interrupt the grace period.
            if (!demand.value.active || releaseJob != null) return
            releaseJob = scope.launch(Dispatchers.Main.immediate) {
                delay(RELEASE_DEBOUNCE_MS)
                releaseJob = null
                demand.value = DemandSnapshot()
            }
            return
        }
        releaseJob?.cancel()
        releaseJob = null
        val cleanAvailable = availableRightDp.coerceAtLeast(0f)
        val prev = demand.value
        if (prev.active &&
            kotlin.math.abs(prev.desiredRightDp - cleanDesired) < 0.5f &&
            kotlin.math.abs(prev.availableRightDp - cleanAvailable) < 0.5f
        ) return
        demand.value = DemandSnapshot(cleanDesired, cleanAvailable, active = true)
    }

    @MainThread
    fun clearDemandImmediately() {
        releaseJob?.cancel()
        releaseJob = null
        demand.value = DemandSnapshot()
    }

    private fun observeInputs() {
        scope.launch {
            combine(
                OverlayPreferences.hideRightStatusBarIconsFlow,
                OverlayPreferences.hideRightStatusBarIconOrderFlow,
                OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow,
                ShizukuCompat.status,
                demand,
            ) { enabled, order, allowed, shizuku, snapshot ->
                ReconcileTrigger(enabled, order, allowed, shizuku == ShizukuAccessState.READY, snapshot)
            }.distinctUntilChanged().collect {
                reconcileTrigger.tryEmit(Unit)
            }
        }
        scope.launch {
            reconcileTrigger.collect {
                reconcile()
            }
        }
    }

    private data class ReconcileTrigger(
        val enabled: Boolean,
        val order: List<StatusBarHideableIcon>,
        val allowedIds: Set<String>,
        val shizukuReady: Boolean,
        val demand: DemandSnapshot,
    )

    private fun currentTrigger(): ReconcileTrigger = ReconcileTrigger(
        enabled = OverlayPreferences.hideRightStatusBarIconsFlow.value,
        order = OverlayPreferences.hideRightStatusBarIconOrderFlow.value,
        allowedIds = OverlayPreferences.hideRightStatusBarIconEnabledIdsFlow.value,
        shizukuReady = ShizukuCompat.status.value == ShizukuAccessState.READY,
        demand = demand.value,
    )

    private suspend fun reconcile() {
        workMutex.withLock {
            val context = appContext ?: return
            val writer = backend ?: return
            var trigger = currentTrigger()
            var canWrite = trigger.shizukuReady || writer.canWrite()

            if (!trigger.enabled || !trigger.demand.active || trigger.demand.desiredRightDp <= 0f) {
                planner.reset()
                _hiddenIcons.value = emptyList()
                if (canWrite) restoreOwnedSlots(context, writer)
                return
            }
            if (!canWrite) {
                planner.reset()
                _hiddenIcons.value = emptyList()
                return
            }

            val visibleCandidates = withContext(Dispatchers.Default) { probePotentiallyVisibleIcons(context) }
            var probeReady = false

            // Every pending probe has already changed the system setting. Let the
            // planner confirm or undo it, even when many candidates prove ineffective.
            while (true) {
                trigger = currentTrigger()
                canWrite = trigger.shizukuReady || writer.canWrite()
                val result = planner.step(
                    enabled = trigger.enabled,
                    canControl = canWrite,
                    desiredRightDp = if (trigger.demand.active) trigger.demand.desiredRightDp else 0f,
                    availableRightDp = trigger.demand.availableRightDp,
                    priorityOrder = trigger.order,
                    allowedIds = trigger.allowedIds,
                    potentiallyVisibleIds = visibleCandidates,
                    probeResultReady = probeReady,
                )
                _hiddenIcons.value = planner.hiddenIcons
                if (result.changed) {
                    val requestedSlots = result.desiredHiddenIcons.flatMapTo(linkedSetOf()) { it.slots }
                    val applied = if (canWrite) applyOwnedSlots(context, writer, requestedSlots) else false
                    if (!applied) {
                        planner.reset()
                        _hiddenIcons.value = emptyList()
                        return
                    }
                }
                if (!result.awaitingProbeVerification) break

                val beforeRevision = StatusBarIconBounds.revision.value
                val beforeRoom = trigger.demand.availableRightDp
                delay(SETTLE_DELAY_MS)
                StatusBarIconBounds.refreshNow()
                withTimeoutOrNull(600L) {
                    StatusBarIconBounds.revision.first { it > beforeRevision }
                }
                // Wait briefly for IslandOverlay to recompute availableRightDp from the updated bounds.
                withTimeoutOrNull(180L) {
                    demand.first { !it.active || kotlin.math.abs(it.availableRightDp - beforeRoom) >= 1f }
                }
                probeReady = true
            }
        }
    }

    private fun loadPersistedOwnedSlots(context: Context): Set<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_OWNED_SLOTS, null)
        return parseIconBlacklistSlots(raw)
    }

    private fun savePersistedOwnedSlots(context: Context, slots: Set<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            if (slots.isEmpty()) remove(KEY_OWNED_SLOTS)
            else putString(KEY_OWNED_SLOTS, slots.joinToString(","))
        }
    }

    private fun restoreOwnedSlots(context: Context, writer: IconBlacklistBackend) {
        val previousOwned = loadPersistedOwnedSlots(context)
        if (previousOwned.isEmpty()) return
        applyOwnedSlots(context, writer, emptySet())
    }

    private fun applyOwnedSlots(
        context: Context,
        writer: IconBlacklistBackend,
        requestedOwned: Set<String>,
    ): Boolean {
        val previousOwned = loadPersistedOwnedSlots(context)
        if (previousOwned.isEmpty() && requestedOwned.isEmpty()) return true
        val merged = writer.updateBlacklist(previousOwned, requestedOwned)
        if (merged != null) {
            savePersistedOwnedSlots(context, merged.ownedSlots)
            _lastError.value = null
        } else {
            Log.w(TAG, "Failed to update icon_blacklist")
            _lastError.value = "Could not update status bar icon visibility"
        }
        return merged != null
    }

    /**
     * Locale-independent, zero-extra-permission probe for which right-side system status bar
     * icons could currently be showing. Uncertain icons stay included so the planner can verify
     * them via measured room delta.
     */
    internal fun probePotentiallyVisibleIcons(context: Context): Set<String> {
        val result = linkedSetOf<String>()
        val cr = context.contentResolver
        val audio = context.getSystemService(AudioManager::class.java)
        val alarm = context.getSystemService(AlarmManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val connectivity = context.getSystemService(ConnectivityManager::class.java)

        val caps = runCatching {
            connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        }.getOrNull()
        val allNetworks = runCatching {
            @Suppress("DEPRECATION")
            connectivity?.allNetworks?.mapNotNull { connectivity.getNetworkCapabilities(it) }.orEmpty()
        }.getOrDefault(emptyList())

        val airplaneOn = runCatching {
            Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
        val bluetoothOn = runCatching {
            Settings.Global.getInt(cr, Settings.Global.BLUETOOTH_ON, 0) != 0
        }.getOrDefault(true)
        val autoRotate = runCatching {
            Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 1) != 0
        }.getOrDefault(true)
        val nfcOn = runCatching {
            NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
        }.getOrDefault(false)

        for (icon in StatusBarHideableIcon.entries) {
            val possible = when (icon) {
                StatusBarHideableIcon.VOLUME ->
                    runCatching { audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL }.getOrDefault(true)
                StatusBarHideableIcon.ALARM ->
                    runCatching { alarm?.nextAlarmClock != null }.getOrDefault(true)
                StatusBarHideableIcon.NFC -> nfcOn
                StatusBarHideableIcon.ROTATE -> !autoRotate
                StatusBarHideableIcon.DATA_SAVER ->
                    runCatching {
                        connectivity?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
                    }.getOrDefault(false)
                StatusBarHideableIcon.POWER_SAVER ->
                    runCatching { power?.isPowerSaveMode == true }.getOrDefault(false)
                StatusBarHideableIcon.DND ->
                    runCatching {
                        notifications?.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                    }.getOrDefault(false)
                StatusBarHideableIcon.VPN ->
                    allNetworks.any { it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } ||
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                StatusBarHideableIcon.BLUETOOTH -> bluetoothOn
                StatusBarHideableIcon.AIRPLANE_MODE -> airplaneOn
                StatusBarHideableIcon.ETHERNET ->
                    allNetworks.any { it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) }
                StatusBarHideableIcon.WIFI ->
                    allNetworks.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
                StatusBarHideableIcon.MOBILE_DATA ->
                    !airplaneOn || allNetworks.any { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }
                StatusBarHideableIcon.HEADSET ->
                    runCatching {
                        audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any {
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                                (Build.VERSION.SDK_INT >= 26 && it.type == AudioDeviceInfo.TYPE_USB_HEADSET)
                        } == true
                    }.getOrDefault(false)
                StatusBarHideableIcon.SPEAKERPHONE ->
                    runCatching {
                        if (Build.VERSION.SDK_INT >= 31) {
                            audio?.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        } else {
                            @Suppress("DEPRECATION")
                            audio?.isSpeakerphoneOn == true
                        }
                    }.getOrDefault(false)
                StatusBarHideableIcon.BATTERY -> true
                // Icons without a reliable zero-permission state query remain eligible for probing.
                StatusBarHideableIcon.LOCATION,
                StatusBarHideableIcon.CAST,
                StatusBarHideableIcon.HOTSPOT,
                StatusBarHideableIcon.MANAGED_PROFILE,
                StatusBarHideableIcon.VOLTE,
                -> true
            }
            if (possible) result.add(icon.id)
        }
        return result
    }
}
