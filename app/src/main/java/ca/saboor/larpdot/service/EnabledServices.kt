package ca.saboor.larpdot.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

internal fun Context.isServiceListed(setting: String, service: ComponentName): Boolean {
    val enabled = runCatching { Settings.Secure.getString(contentResolver, setting) }.getOrNull()
    return containsServiceComponent(enabled, service)
}

// Android settings can use either package/.Service or package/package.Service in the same list.
internal fun containsServiceComponent(enabled: String?, service: ComponentName): Boolean =
    enabled?.splitToSequence(':')?.any { ComponentName.unflattenFromString(it) == service } == true
