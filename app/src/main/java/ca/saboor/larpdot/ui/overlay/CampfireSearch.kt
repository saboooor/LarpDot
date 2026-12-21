package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.ui.theme.LarpMotion
import ca.saboor.larpdot.ui.theme.LocalIslandReducedMotion
import ca.saboor.larpdot.ui.theme.islandAnimationDurationMultiplier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Match ignoreCase one code point at a time. Lowercasing a whole string can
// add a combining dot to İ or turn the same Greek sigma into two different keys.
private fun String.searchKey(): String = buildString(length) {
    var index = 0
    while (index < this@searchKey.length) {
        val point = this@searchKey.codePointAt(index)
        appendCodePoint(Character.toLowerCase(Character.toUpperCase(point)))
        index += Character.charCount(point)
    }
}

/** Sort once per open overview. Each rank then retains alphabetical and profile order. */
internal class CampfireSearchIndex<T>(items: List<T>, name: (T) -> String) {
    private class Entry<T>(val item: T, name: String) {
        val sortKey = name.lowercase()
        val label = name.searchKey()
        val words = label.split(' ', '-', '_').drop(1)
    }

    private val entries = items.map { Entry(it, name(it)) }.sortedBy { it.sortKey }

    fun matches(query: String): List<T> {
        val needle = query.trim().searchKey()
        if (needle.isEmpty()) return emptyList()
        val starts = ArrayList<T>()
        val words = ArrayList<T>()
        val contains = ArrayList<T>()
        for (entry in entries) {
            when {
                entry.label.startsWith(needle) -> starts.add(entry.item)
                entry.words.any { it.startsWith(needle) } -> words.add(entry.item)
                needle in entry.label -> contains.add(entry.item)
            }
        }
        starts.addAll(words)
        starts.addAll(contains)
        return starts
    }
}

internal class CampfireApp(
    val activity: LauncherActivityInfo,
    val name: String,
    val label: String,
    val detail: String,
)

internal class CampfireAppSearch(
    val query: String,
    val update: (String) -> Unit,
    val matches: List<CampfireApp>?,
    val launch: (CampfireApp) -> Unit,
    val progress: State<Float>,
) {
    val searching get() = query.isNotBlank()
}

@Composable
internal fun rememberCampfireSearchProgress(searching: Boolean): State<Float> {
    val target = if (searching) 1f else 0f
    if (LocalIslandReducedMotion.current) return rememberUpdatedState(target)
    // One reversible spring drives the header, page controls, artwork and result reveal.
    return animateFloatAsState(
        target, LarpMotion.islandSpring(1f, 625f, islandAnimationDurationMultiplier(), 0.002f),
        label = "Campfire search",
    )
}

private suspend fun loadCampfireApps(context: Context, launcher: LauncherApps?) = withContext(Dispatchers.IO) {
    val entries = buildList {
        if (launcher == null) return@buildList
        val personal = Process.myUserHandle()
        val users = runCatching { launcher.profiles }.getOrDefault(emptyList())
        for (user in users) {
            ensureActive()
            val activities = runCatching { launcher.getActivityList(null, user) }.getOrDefault(emptyList())
            for (app in activities) {
                ensureActive()
                // A profile can disappear or lock while the launcher is resolving labels.
                val name = runCatching { app.label.toString() }.getOrNull() ?: continue
                val label = if (user == personal) name else runCatching {
                    context.packageManager.getUserBadgedLabel(name, user).toString()
                }.getOrDefault(name)
                val detail = if (user != personal && label == name) "Work profile" else ""
                add(CampfireApp(app, name, label, detail))
            }
        }
    }
    CampfireSearchIndex(entries) { it.name }
}

@Composable
internal fun rememberCampfireAppSearch(onLaunch: () -> Unit): CampfireAppSearch {
    val context = LocalContext.current
    val launcher = remember(context) { context.getSystemService(LauncherApps::class.java) }
    var query by remember { mutableStateOf("") }
    // Owned by the unlocked first page. Clearing a query reuses the index, leaving disposes it.
    val apps by produceState<CampfireSearchIndex<CampfireApp>?>(null, launcher, LocalConfiguration.current.locales) {
        value = loadCampfireApps(context, launcher)
    }
    val matches = remember(apps, query) { if (query.isBlank()) null else apps?.matches(query) }
    val progress = rememberCampfireSearchProgress(query.isNotBlank())
    val latestLaunch by rememberUpdatedState(onLaunch)
    fun launch(app: CampfireApp) {
        NotificationActionUnlock.run(context) {
            if (launcher != null && runCatching {
                launcher.startMainActivity(app.activity.componentName, app.activity.user, null, null)
            }.isSuccess) latestLaunch()
        }
    }
    return remember(query, matches, launcher, progress) {
        CampfireAppSearch(query, { query = it }, matches, ::launch, progress)
    }
}
