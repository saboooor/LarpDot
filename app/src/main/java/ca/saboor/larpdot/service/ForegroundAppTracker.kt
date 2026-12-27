package ca.saboor.larpdot.service

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageEventsQuery
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.core.net.toUri
import ca.saboor.larpdot.MainActivity
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Android also reports our overlay views and backdrop dialogs as window state changes.
// Only opening the main activity is a switch to LarpDot.
internal fun isForegroundAppWindow(packageName: String?, className: String?, ownPackage: String?): Boolean =
    packageName != ownPackage || className == MainActivity::class.java.name

// Let Android filter the 24-hour backfill and subsequent polls before sending events to the app.
internal fun UsageStatsManager.queryForegroundEvents(start: Long, end: Long): UsageEvents {
    if (Build.VERSION.SDK_INT >= 35) {
        val query = UsageEventsQuery.Builder(start, end)
            .setEventTypes(UsageEvents.Event.ACTIVITY_RESUMED, UsageEvents.Event.KEYGUARD_SHOWN)
            .build()
        queryEvents(query)?.let { return it }
    }
    @Suppress("DEPRECATION")
    return queryEvents(start, end)
}

object ForegroundAppTracker {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val _foregroundPackage = MutableStateFlow<String?>(null)
    val foregroundPackage = _foregroundPackage.asStateFlow()
    private val _hasUsageAccess = MutableStateFlow(false)
    val hasUsageAccess = _hasUsageAccess.asStateFlow()
    private val pollWakeup = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var appContext: Context? = null
    private var appOpsManager: AppOpsManager? = null
    private var initialized = false
    @Volatile private var keyboardPackages: Set<String> = emptySet()
    @Volatile private var keyboardCacheTime = 0L
    private val ignored = setOf(
        "com.android.systemui",
        "android",
        "com.android.intentresolver",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
    )

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        appContext = app
        refreshUsageAccess(app)
        scope.launch {
            val usage = app.getSystemService(UsageStatsManager::class.java)
            val islandSignals = combine(
                OverlayPreferences.hideInRelatedAppFlow,
                MediaPlaybackState.isMusicActive,
                NotificationActivityState.eligibleActivities,
                CustomIslandStore.settings,
            ) { hideEnabled, musicActive, activities, customSettings ->
                val hasAppBoundActivity = activities.any { it.packageName.isNotBlank() && it.packageName != "android" }
                val hasAnyTrackableIsland = musicActive || hasAppBoundActivity || customSettings.activeIslands.isNotEmpty()
                hideEnabled && hasAnyTrackableIsland
            }
            combine(
                ScreenStateTracker.isScreenOn,
                islandSignals,
                OverlayPreferences.breadcrumbsEnabledFlow,
            ) { screenOn, trackForIslands, breadcrumbsEnabled ->
                screenOn to (screenOn && (trackForIslands || breadcrumbsEnabled))
            }.distinctUntilChanged().collectLatest { (screenOn, trackingNeeded) ->
                if (!screenOn) {
                    _foregroundPackage.value = null
                    BreadcrumbTracker.onKeyguardOrScreenOff()
                    return@collectLatest
                }
                if (!trackingNeeded || usage == null) {
                    refreshUsageAccess(app)
                    return@collectLatest
                }
                var cursor = 0L
                var lastBreadcrumbEventTimeMs = 0L
                var previouslyGranted = false
                var lastAccessCheckElapsedMs = 0L
                val event = UsageEvents.Event()
                while (isActive) {
                    val elapsedMs = SystemClock.elapsedRealtime()
                    val granted = if (!previouslyGranted || lastAccessCheckElapsedMs == 0L || elapsedMs - lastAccessCheckElapsedMs >= 5_000L) {
                        lastAccessCheckElapsedMs = elapsedMs
                        refreshUsageAccess(app)
                    } else {
                        _hasUsageAccess.value
                    }
                    if (previouslyGranted && !granted) {
                        _foregroundPackage.value = null
                        BreadcrumbTracker.clear()
                    }
                    previouslyGranted = granted
                    if (granted) {
                        val now = System.currentTimeMillis()
                        val initialPoll = cursor == 0L || cursor > now
                        val start = if (initialPoll) now - 24 * 60 * 60 * 1000L else cursor
                        try {
                            val events = usage.queryForegroundEvents(start, now)
                            var foreground = _foregroundPackage.value
                            var latestEventTimestamp = lastBreadcrumbEventTimeMs
                            while (events.hasNextEvent()) {
                                events.getNextEvent(event)
                                val isResumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && accepted(event.packageName)
                                val isKeyguard = event.eventType == UsageEvents.Event.KEYGUARD_SHOWN
                                if (isResumed) {
                                    foreground = event.packageName
                                } else if (isKeyguard) {
                                    foreground = null
                                }
                                // Only feed incremental post-startup transitions to BreadcrumbTracker so a 24h backfill
                                // never fabricates historical breadcrumbs, while still seeing fast A -> Home -> B chains.
                                if (!initialPoll && (isResumed || isKeyguard) && event.timeStamp > lastBreadcrumbEventTimeMs) {
                                    if (isResumed) {
                                        BreadcrumbTracker.onForegroundEvent(event.packageName, event.timeStamp)
                                    } else {
                                        BreadcrumbTracker.onKeyguardOrScreenOff()
                                    }
                                    if (event.timeStamp > latestEventTimestamp) {
                                        latestEventTimestamp = event.timeStamp
                                    }
                                }
                            }
                            if (initialPoll) {
                                lastBreadcrumbEventTimeMs = now
                                if (foreground != null) {
                                    BreadcrumbTracker.onForegroundEvent(foreground, now)
                                }
                            } else {
                                lastBreadcrumbEventTimeMs = latestEventTimestamp
                            }
                            if (_hasUsageAccess.value) _foregroundPackage.value = foreground
                            // Usage events can arrive late. Re-read the tail without publishing intermediate events.
                            cursor = now - 5_000L
                        } catch (_: Exception) {
                            cursor = 0L
                            lastBreadcrumbEventTimeMs = 0L
                            _foregroundPackage.value = null
                        }
                    } else {
                        cursor = 0L
                        lastBreadcrumbEventTimeMs = 0L
                    }
                    val pollDelayMs = if (granted) 500L else 2_000L
                    withTimeoutOrNull(pollDelayMs) {
                        pollWakeup.first()
                    }
                }
            }
        }
    }

    fun refreshUsageAccess(context: Context): Boolean {
        val granted = runCatching {
            val ops = appOpsManager ?: context.applicationContext.getSystemService(AppOpsManager::class.java)
                .also { appOpsManager = it }
            val mode = when {
                Build.VERSION.SDK_INT >= 36 -> ops.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                    context.attributionTag,
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    @Suppress("DEPRECATION")
                    ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
                }
                else -> {
                    @Suppress("DEPRECATION")
                    ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
                }
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        _hasUsageAccess.value = granted
        return granted
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:${context.packageName}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    fun updateFromAccessibility(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return
        if (_hasUsageAccess.value) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                pollWakeup.tryEmit(Unit)
            }
            return
        }
        val pkg = event.packageName?.toString()
        if (isForegroundAppWindow(pkg, event.className?.toString(), appContext?.packageName)) {
            setForegroundPackage(pkg)
        }
    }

    fun setForegroundPackage(pkg: String?) {
        if (!_hasUsageAccess.value && accepted(pkg)) {
            _foregroundPackage.value = pkg
            BreadcrumbTracker.onForegroundEvent(pkg, System.currentTimeMillis())
        }
    }

    private fun accepted(pkg: String?): Boolean {
        if (pkg.isNullOrBlank() || pkg in ignored) return false
        val app = appContext ?: return true
        val now = SystemClock.elapsedRealtime()
        if (keyboardCacheTime == 0L || now - keyboardCacheTime > 30_000L) {
            keyboardPackages = runCatching {
                app.getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
            }.getOrDefault(emptySet())
            keyboardCacheTime = now
        }
        return pkg !in keyboardPackages
    }
}
