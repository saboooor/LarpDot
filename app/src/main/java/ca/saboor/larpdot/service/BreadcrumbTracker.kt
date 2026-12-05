package ca.saboor.larpdot.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Represents the previous app that redirected into the current foreground app. */
data class BreadcrumbEntry(
    val packageName: String,
    val appLabel: String,
)

/**
 * Pure state machine tracking direct app-to-app redirects while ignoring home/launcher switches,
 * lock screen transitions, brief redirect trampolines, and reverse loops when returning.
 */
internal class BreadcrumbStateMachine(
    private val maxStackDepth: Int = MAX_STACK_DEPTH,
    private val trampolineThresholdMs: Long = TRAMPOLINE_THRESHOLD_MS,
    private val returnGraceWindowMs: Long = RETURN_GRACE_WINDOW_MS,
) {
    private val stack = ArrayDeque<BreadcrumbEntry>()
    private var currentPackage: String? = null
    private var currentLabel: String? = null
    private var currentLaunchable: Boolean = false
    private var currentEnteredAtMs: Long = 0L
    private var pendingReturnPackage: String? = null
    private var pendingReturnUntilMs: Long = 0L

    val currentBreadcrumb: BreadcrumbEntry?
        get() = stack.lastOrNull()

    fun onForegroundApp(
        packageName: String?,
        appLabel: String?,
        isLauncher: Boolean,
        isLaunchable: Boolean,
        timestampMs: Long,
    ): BreadcrumbEntry? {
        if (packageName.isNullOrBlank() || isLauncher) {
            clear()
            return null
        }

        if (pendingReturnPackage != null && timestampMs > pendingReturnUntilMs) {
            pendingReturnPackage = null
            pendingReturnUntilMs = 0L
        }

        if (packageName == currentPackage) {
            if (!appLabel.isNullOrBlank()) currentLabel = appLabel
            currentLaunchable = isLaunchable
            return currentBreadcrumb
        }

        // Returning to the app we just clicked on the breadcrumb for: do not push a reverse breadcrumb.
        if (pendingReturnPackage != null) {
            if (packageName == pendingReturnPackage) {
                pendingReturnPackage = null
                pendingReturnUntilMs = 0L
                setCurrent(packageName, appLabel, isLaunchable, timestampMs)
                return currentBreadcrumb
            }
            // User landed somewhere unexpected during the return transition; clear stale pending return.
            pendingReturnPackage = null
            pendingReturnUntilMs = 0L
        }

        val previousPkg = currentPackage
        val previousLabel = currentLabel
        val previousLaunchable = currentLaunchable
        val elapsedInPrevious = (timestampMs - currentEnteredAtMs).coerceAtLeast(0L)

        // If the user navigated naturally (e.g. system Back) to the app already at the top of the stack,
        // pop it rather than pushing a reverse breadcrumb back to the app they just left.
        if (stack.lastOrNull()?.packageName == packageName) {
            stack.removeLast()
            setCurrent(packageName, appLabel, isLaunchable, timestampMs)
            return currentBreadcrumb
        }

        if (previousPkg != null && previousLaunchable && !previousLabel.isNullOrBlank()) {
            // Skip short-lived redirect trampolines (e.g. Discord -> Chrome 400ms -> YouTube)
            // when we already have an upstream origin app on the stack.
            val isTrampoline = stack.isNotEmpty() && elapsedInPrevious < trampolineThresholdMs
            if (!isTrampoline) {
                // Avoid duplicate entries for the same package deeper in the stack.
                stack.removeAll { it.packageName == previousPkg }
                stack.addLast(BreadcrumbEntry(packageName = previousPkg, appLabel = previousLabel))
                while (stack.size > maxStackDepth) {
                    stack.removeFirst()
                }
            }
        }

        // Never leave the current foreground app itself on top of the stack.
        stack.removeAll { it.packageName == packageName }
        setCurrent(packageName, appLabel, isLaunchable, timestampMs)
        return currentBreadcrumb
    }

    /** Pops the top breadcrumb to navigate back to it, arming a short grace window against reverse loops. */
    fun consumeTopForReturn(nowMs: Long): BreadcrumbEntry? {
        val target = stack.removeLastOrNull() ?: return null
        pendingReturnPackage = target.packageName
        pendingReturnUntilMs = nowMs + returnGraceWindowMs
        return target
    }

    /** Dismisses the currently visible breadcrumb without switching apps. */
    fun dismissTop(): BreadcrumbEntry? {
        stack.removeLastOrNull()
        return currentBreadcrumb
    }

    fun clear() {
        stack.clear()
        currentPackage = null
        currentLabel = null
        currentLaunchable = false
        currentEnteredAtMs = 0L
        pendingReturnPackage = null
        pendingReturnUntilMs = 0L
    }

    private fun setCurrent(
        packageName: String,
        appLabel: String?,
        isLaunchable: Boolean,
        timestampMs: Long,
    ) {
        currentPackage = packageName
        currentLabel = appLabel
        currentLaunchable = isLaunchable
        currentEnteredAtMs = timestampMs
    }

    companion object {
        const val MAX_STACK_DEPTH = 5
        const val TRAMPOLINE_THRESHOLD_MS = 1_500L
        const val RETURN_GRACE_WINDOW_MS = 3_000L
    }
}

object BreadcrumbTracker {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val lock = Any()
    private val stateMachine = BreadcrumbStateMachine()

    private val _currentBreadcrumb = MutableStateFlow<BreadcrumbEntry?>(null)
    val currentBreadcrumb: StateFlow<BreadcrumbEntry?> = _currentBreadcrumb.asStateFlow()

    private val _positionPreviewActive = MutableStateFlow(false)
    val positionPreviewActive: StateFlow<Boolean> = _positionPreviewActive.asStateFlow()

    fun setPositionPreviewActive(active: Boolean) {
        _positionPreviewActive.value = active
    }

    @Volatile private var appContext: Context? = null
    @Volatile private var initialized = false
    @Volatile private var launcherPackages: Set<String> = emptySet()
    @Volatile private var launcherCacheTimeMs: Long = 0L
    private val labelCache = mutableMapOf<String, String>()
    private val launchableCache = mutableMapOf<String, Boolean>()

    fun init(context: Context) {
        appContext = context.applicationContext
        if (initialized) return
        initialized = true
        scope.launch {
            combine(
                ScreenStateTracker.isScreenOn,
                ScreenStateTracker.isDeviceLocked,
                OverlayPreferences.breadcrumbsEnabledFlow,
            ) { screenOn, locked, enabled -> screenOn && !locked && enabled }
                .collect { active ->
                    if (!active) {
                        clear()
                    }
                }
        }
    }

    fun onForegroundEvent(packageName: String?, timestampMs: Long = System.currentTimeMillis()) {
        if (!OverlayPreferences.breadcrumbsEnabledFlow.value ||
            !ScreenStateTracker.isScreenOn.value ||
            ScreenStateTracker.isDeviceLocked.value
        ) {
            clear()
            return
        }
        val context = appContext
        val isLauncher = packageName != null && context != null && isLauncherPackage(context, packageName)
        val launchable = !isLauncher && packageName != null && context != null && isLaunchablePackage(context, packageName)
        val label = if (launchable) {
            resolveAppLabel(context, packageName)
        } else null

        val next = synchronized(lock) {
            stateMachine.onForegroundApp(
                packageName = packageName,
                appLabel = label,
                isLauncher = isLauncher,
                isLaunchable = launchable,
                timestampMs = timestampMs,
            )
        }
        _currentBreadcrumb.value = next
    }

    fun onKeyguardOrScreenOff() {
        clear()
    }

    fun navigateBack(context: Context): Boolean {
        val target = synchronized(lock) {
            val popped = stateMachine.consumeTopForReturn(System.currentTimeMillis())
            _currentBreadcrumb.value = stateMachine.currentBreadcrumb
            popped
        } ?: return false

        val intent = runCatching {
            context.packageManager.getLaunchIntentForPackage(target.packageName)
        }.getOrNull() ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun dismiss() {
        val next = synchronized(lock) { stateMachine.dismissTop() }
        _currentBreadcrumb.value = next
    }

    fun clear() {
        synchronized(lock) { stateMachine.clear() }
        _currentBreadcrumb.value = null
        _positionPreviewActive.value = false
    }

    private fun isLauncherPackage(context: Context, packageName: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (launcherCacheTimeMs == 0L || now - launcherCacheTimeMs > LAUNCHER_CACHE_TTL_MS) {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = runCatching {
                context.packageManager.queryIntentActivitiesCompat(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                    .mapNotNull { it.activityInfo?.packageName }
                    .toSet()
            }.getOrDefault(emptySet())
            launcherPackages = resolved
            launcherCacheTimeMs = now
        }
        return packageName in launcherPackages
    }

    private fun isLaunchablePackage(context: Context, packageName: String): Boolean {
        synchronized(launchableCache) {
            launchableCache[packageName]?.let { return it }
        }
        val launchable = runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        }.getOrDefault(false)
        synchronized(launchableCache) {
            if (launchableCache.size > 128) launchableCache.clear()
            launchableCache[packageName] = launchable
        }
        return launchable
    }

    private fun resolveAppLabel(context: Context, packageName: String): String? {
        synchronized(labelCache) {
            labelCache[packageName]?.let { return it }
        }
        val label = runCatching {
            val appInfo = context.packageManager.getApplicationInfoCompat(packageName)
            context.packageManager.getApplicationLabel(appInfo).toString().trim()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        synchronized(labelCache) {
            if (labelCache.size > 128) labelCache.clear()
            labelCache[packageName] = label
        }
        return label
    }

    private const val LAUNCHER_CACHE_TTL_MS = 60_000L
}
