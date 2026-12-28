package ca.saboor.larpdot.service

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build

internal fun PackageManager.queryIntentActivitiesCompat(intent: Intent, flags: Int = 0): List<ResolveInfo> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
    } else {
        @Suppress("DEPRECATION")
        queryIntentActivities(intent, flags)
    }

internal fun PackageManager.getApplicationInfoCompat(packageName: String, flags: Int = 0): ApplicationInfo =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(flags.toLong()))
    } else {
        @Suppress("DEPRECATION")
        getApplicationInfo(packageName, flags)
    }

internal fun PackageManager.queryBroadcastReceiversCompat(intent: Intent, flags: Int = 0): List<ResolveInfo> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
    } else {
        @Suppress("DEPRECATION")
        queryBroadcastReceivers(intent, flags)
    }

internal data class AppPickerEntry(val packageName: String, val label: String, val isSystemApp: Boolean)

/** A package can have multiple launcher aliases or disappear while its label is being loaded. */
internal fun PackageManager.appPickerEntries(
    extraPackages: Collection<String> = emptyList(),
    excludePackage: String? = null,
    query: () -> List<ResolveInfo> = {
        queryIntentActivitiesCompat(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
    },
): List<AppPickerEntry> {
    val seen = mutableSetOf<String>()
    fun include(pkg: String) = pkg.isNotBlank() && pkg != excludePackage && seen.add(pkg)
    val entries = mutableListOf<AppPickerEntry>()
    fun addApp(pkg: String, info: ApplicationInfo?, loadLabel: () -> CharSequence?) {
        val label = runCatching { loadLabel()?.toString() }.getOrNull()?.takeIf(String::isNotBlank) ?: pkg
        val system = ((info?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM) != 0
        entries.add(AppPickerEntry(pkg, label, system))
    }

    for (activity in runCatching(query).getOrNull().orEmpty()) {
        val pkg = activity.activityInfo?.packageName ?: continue
        if (include(pkg)) addApp(pkg, activity.activityInfo.applicationInfo) { activity.loadLabel(this) }
    }
    // Saved packages may have no launcher activity. Keep them available for removal.
    for (pkg in extraPackages) {
        if (!include(pkg)) continue
        val info = runCatching { getApplicationInfoCompat(pkg) }.getOrNull()
        addApp(pkg, info) { info?.let { getApplicationLabel(it) } }
    }
    return entries.sortedBy { it.label.lowercase() }
}
