package ca.saboor.larpdot.service

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.Log
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.activity.result.ActivityResultLauncher
import ca.saboor.larpdot.ui.WidgetColorKeyCrop
import ca.saboor.larpdot.ui.WidgetColorKeyRenderer
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal object CustomIslandWidgets {
    private const val HOST_ID = 1141
    private const val REQUEST_RECONFIGURE = 0x2000
    private const val REQUEST_BIND = 0x4000
    private const val REQUEST_CONFIGURE = 0x6000
    private const val WIDGET_REQUEST_ID_MASK = 0x1fff
    private lateinit var host: IslandWidgetHost
    private var manager: AppWidgetManager? = null
    private var activeViews = 0
    private var bindLauncherOwner: WeakReference<Activity>? = null
    private var bindLauncher: ActivityResultLauncher<Intent>? = null
    private var presetBinding: PresetBinding? = null
    private val mountedViews = mutableMapOf<Int, MutableList<CustomIslandWidgetView>>()

    private class PresetBinding(val id: Int, val complete: (Int?) -> Unit)

    fun registerBindLauncher(activity: Activity, launcher: ActivityResultLauncher<Intent>) {
        bindLauncherOwner = WeakReference(activity)
        bindLauncher = launcher
    }

    fun unregisterBindLauncher(activity: Activity) {
        if (bindLauncherOwner?.get() === activity) {
            bindLauncherOwner = null
            bindLauncher = null
        }
    }
    private val widgetInfoCache = java.util.concurrent.ConcurrentHashMap<Int, AppWidgetProviderInfo>()
    private val missingWidgetIds = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()

    fun initialize(context: Context, settingsLoaded: Boolean) {
        widgetInfoCache.clear()
        missingWidgetIds.clear()
        manager = AppWidgetManager.getInstance(context.applicationContext)
        host = IslandWidgetHost(context.applicationContext)
        if (!settingsLoaded) return
        val settings = CustomIslandStore.settings.value
        val referenced = buildSet {
            settings.islands.forEach { island ->
                addAll(island.widgetIds)
            }
            settings.pending?.widgetId?.let(::add)
        }
        runCatching { host.appWidgetIds.filterNot { it in referenced }.forEach(::delete) }
    }

    fun providers(): List<AppWidgetProviderInfo> = runCatching {
        manager?.getInstalledProvidersForProfile(Process.myUserHandle()).orEmpty()
    }.getOrDefault(emptyList())

    fun providerName(widgetId: Int): String? = runCatching {
        manager?.getAppWidgetInfo(widgetId)?.provider?.flattenToShortString()
    }.getOrNull()

    /** Bind a fresh host widget without publishing a partially configured island. */
    suspend fun bindPresetWidget(activity: Activity, provider: AppWidgetProviderInfo, width: Int, height: Int): Int? =
        suspendCancellableCoroutine { continuation ->
            val manager = manager
            if (manager == null || presetBinding != null || CustomIslandStore.settings.value.pending != null) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            val id = runCatching { host.allocateAppWidgetId() }.getOrNull()
            if (id == null) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            val binding = PresetBinding(id) { result ->
                continuation.resume(result) { _, widgetId, _ ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post { delete(widgetId) }
                }
            }
            presetBinding = binding
            continuation.invokeOnCancellation {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (presetBinding === binding) {
                        presetBinding = null
                        delete(id)
                    }
                }
            }
            try {
                val options = sizeOptions(width, height)
                if (manager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, options)) {
                    configurePresetWidget(activity, binding)
                } else {
                    val launcher = bindLauncher?.takeIf { bindLauncherOwner?.get() === activity }
                    if (launcher == null) finishPresetBinding(binding, false)
                    else launcher.launch(widgetBindIntent(id, provider, options))
                }
            } catch (exception: Exception) {
                Log.w("CustomIslands", "Could not bind preset widget", exception)
                finishPresetBinding(binding, false)
            }
        }

    private fun widgetBindIntent(id: Int, provider: AppWidgetProviderInfo, options: Bundle) =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)

    private fun configurePresetWidget(activity: Activity, binding: PresetBinding) {
        invalidateInfo(binding.id)
        val provider = info(binding.id)
        if (provider?.configure == null) {
            finishPresetBinding(binding, provider != null)
            return
        }
        runCatching {
            host.startAppWidgetConfigureActivityForResult(
                activity, binding.id, 0, widgetRequestCode(REQUEST_CONFIGURE, binding.id), null,
            )
        }.onFailure { exception ->
            Log.w("CustomIslands", "Could not configure preset widget", exception)
            finishPresetBinding(binding, Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                provider.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0)
        }
    }

    private fun finishPresetBinding(binding: PresetBinding, success: Boolean) {
        if (presetBinding !== binding) return
        presetBinding = null
        if (!success) delete(binding.id)
        binding.complete(binding.id.takeIf { success })
    }

    fun info(widgetId: Int): AppWidgetProviderInfo? {
        widgetInfoCache[widgetId]?.let { return it }
        if (widgetId in missingWidgetIds) return null
        val loaded = runCatching { manager?.getAppWidgetInfo(widgetId) }.getOrNull()
        if (loaded != null) {
            widgetInfoCache[widgetId] = loaded
        } else if (manager != null) {
            missingWidgetIds.add(widgetId)
        }
        return loaded
    }

    private fun invalidateInfo(widgetId: Int) {
        widgetInfoCache.remove(widgetId)
        missingWidgetIds.remove(widgetId)
    }

    fun widgetLabels(context: Context, widgetId: Int): CustomIslandWidgetLabels? {
        val provider = info(widgetId) ?: return null
        val packages = context.packageManager
        val packageName = provider.provider.packageName
        val appName = ca.saboor.larpdot.notification.NotificationActivityState
            .getOrLoadAppLabel(context, packageName)
            .takeIf { it.isNotBlank() }
        val label = provider.loadLabel(packages)?.takeIf { it.isNotBlank() } ?: appName ?: "Widget"
        return CustomIslandWidgetLabels(label = label, appName = appName)
    }

    fun bind(activity: Activity, islandId: String, position: CustomIslandPosition, provider: AppWidgetProviderInfo, pageId: String = "") {
        if (presetBinding != null) return showSetupError(activity)
        val manager = manager ?: return showSetupError(activity)
        val settings = CustomIslandStore.settings.value
        val slot = settings.islands.firstOrNull { it.id == islandId }?.slot(position) ?: return
        val previousPending = settings.pending
        var newId: Int? = null
        try {
            val widgetId = host.allocateAppWidgetId().also { newId = it }
            val pending = PendingIslandWidget(islandId, position, widgetId, pageId)
            if (!CustomIslandStore.setPending(pending)) {
                delete(widgetId)
                return showSetupError(activity)
            }
            delete(previousPending?.widgetId)
            val options = sizeOptions(slot.width, slot.height)
            if (manager.bindAppWidgetIdIfAllowed(widgetId, provider.profile, provider.provider, options)) {
                invalidateInfo(widgetId)
                configureOrSave(activity, pending)
            } else {
                val intent = widgetBindIntent(widgetId, provider, options)
                val launcher = bindLauncher?.takeIf { bindLauncherOwner?.get() === activity }
                if (launcher != null) {
                    launcher.launch(intent)
                } else {
                    cancel(pending)
                    showSetupError(activity)
                }
            }
        } catch (exception: Exception) {
            Log.w("CustomIslands", "Could not bind widget", exception)
            val pending = CustomIslandStore.settings.value.pending
            if (pending?.widgetId == newId && pending != null) cancel(pending)
            else delete(newId)
            showSetupError(activity)
        }
    }

    fun onBindResult(activity: Activity, resultCode: Int, data: Intent?) {
        presetBinding?.let { binding ->
            val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, binding.id) ?: binding.id
            if (returnedId > 0 && returnedId != binding.id) return
            if (resultCode == Activity.RESULT_OK) configurePresetWidget(activity, binding)
            else finishPresetBinding(binding, false)
            return
        }
        val pending = CustomIslandStore.settings.value.pending ?: return
        val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending.widgetId) ?: pending.widgetId
        if (returnedId > 0 && returnedId != pending.widgetId) return
        if (resultCode != Activity.RESULT_OK) {
            cancel(pending)
            return
        }
        invalidateInfo(pending.widgetId)
        configureOrSave(activity, pending)
    }

    fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode !in REQUEST_RECONFIGURE..0x7fff) return false
        val request = requestCode and WIDGET_REQUEST_ID_MASK.inv()
        if (request == REQUEST_RECONFIGURE) return true
        presetBinding?.let { binding ->
            if (requestCode != widgetRequestCode(REQUEST_CONFIGURE, binding.id)) return true
            val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, binding.id) ?: binding.id
            if (returnedId > 0 && returnedId != binding.id) return true
            finishPresetBinding(binding, resultCode == Activity.RESULT_OK && providerName(binding.id) != null)
            return true
        }
        val pending = CustomIslandStore.settings.value.pending ?: return true
        if (widgetRequestCode(request, pending.widgetId) != requestCode) return true
        val returnedId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending.widgetId) ?: pending.widgetId
        if (returnedId > 0 && returnedId != pending.widgetId) return true
        if (resultCode != Activity.RESULT_OK) {
            cancel(pending)
            return true
        }
        invalidateInfo(pending.widgetId)
        if (request == REQUEST_BIND) configureOrSave(activity, pending)
        else saveWidget(activity, pending)
        return true
    }

    fun reconfigure(activity: Activity, widgetId: Int) {
        if (info(widgetId)?.configure == null) return
        runCatching {
            host.startAppWidgetConfigureActivityForResult(
                activity, widgetId, 0, widgetRequestCode(REQUEST_RECONFIGURE, widgetId), null,
            )
        }.onFailure {
            Log.w("CustomIslands", "Could not reopen widget configuration", it)
            Toast.makeText(activity, "Couldn’t open widget settings", Toast.LENGTH_SHORT).show()
        }
    }

    // AndroidX allocates activity-result codes above the 16-bit range used by the widget host.
    private fun widgetRequestCode(request: Int, widgetId: Int) = request or (widgetId and WIDGET_REQUEST_ID_MASK)

    private fun configureOrSave(activity: Activity, pending: PendingIslandWidget) {
        val provider = info(pending.widgetId)
        if (provider == null) {
            cancel(pending)
            return showSetupError(activity)
        }
        if (provider.configure == null) {
            saveWidget(activity, pending)
        } else {
            try {
                host.startAppWidgetConfigureActivityForResult(
                    activity, pending.widgetId, 0, widgetRequestCode(REQUEST_CONFIGURE, pending.widgetId), null,
                )
            } catch (exception: Exception) {
                Log.w("CustomIslands", "Could not open widget configuration", exception)
                // Some providers mark initial configuration as optional.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    provider.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
                ) saveWidget(activity, pending)
                else {
                    cancel(pending)
                    showSetupError(activity)
                }
            }
        }
    }

    private fun saveWidget(activity: Activity, pending: PendingIslandWidget) {
        if (info(pending.widgetId) == null || !CustomIslandStore.finishPending(pending)) {
            cancel(pending)
            showSetupError(activity)
        }
    }

    private fun cancel(pending: PendingIslandWidget) {
        if (CustomIslandStore.settings.value.pending == pending && !CustomIslandStore.setPending(null)) return
        delete(pending.widgetId)
    }

    private fun showSetupError(activity: Activity) {
        Toast.makeText(activity, "Couldn’t add that widget", Toast.LENGTH_SHORT).show()
    }

    fun delete(widgetId: Int?) {
        if (widgetId != null) {
            invalidateInfo(widgetId)
            runCatching { host.deleteAppWidgetId(widgetId) }
                .onFailure { Log.w("CustomIslands", "Could not release widget", it) }
        }
    }

    fun createView(context: Context, widgetId: Int, info: AppWidgetProviderInfo): CustomIslandWidgetView {
        val view = host.createView(context, widgetId, info) as CustomIslandWidgetView
        view.setPadding(0, 0, 0, 0)
        view.bindId(widgetId)
        mountedViews.getOrPut(widgetId) { mutableListOf() }.add(view)
        return view
    }

    fun releaseView(widgetId: Int, view: CustomIslandWidgetView) {
        val list = mountedViews[widgetId] ?: return
        list.remove(view)
        if (list.isEmpty()) mountedViews.remove(widgetId)
    }

    private fun forwardRemoteViews(widgetId: Int, source: CustomIslandWidgetView, remoteViews: RemoteViews?) {
        mountedViews[widgetId]?.forEach { target ->
            if (target !== source) target.applyForwardedRemoteViews(remoteViews)
        }
    }

    fun startShowing() {
        if (activeViews++ == 0) runCatching { host.startListening() }
    }

    fun stopShowing() {
        activeViews = (activeViews - 1).coerceAtLeast(0)
        if (activeViews == 0) {
            mountedViews.clear()
            host.releaseViews()
        }
    }

    fun updateSize(widgetId: Int, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        runCatching { manager?.updateAppWidgetOptions(widgetId, sizeOptions(width.roundToInt(), height.roundToInt())) }
    }

    private fun sizeOptions(width: Int, height: Int) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(width.toFloat(), height.toFloat())))
        }
    }

    private class IslandWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
        override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo) {
            invalidateInfo(appWidgetId)
            super.onProviderChanged(appWidgetId, appWidget)
        }

        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo): AppWidgetHostView =
            CustomIslandWidgetView(context) { id, source, remoteViews ->
                forwardRemoteViews(id, source, remoteViews)
            }

        fun releaseViews() {
            runCatching { stopListening() }
            clearViews()
        }
    }
}

@android.annotation.SuppressLint("ViewConstructor")
internal class CustomIslandWidgetView(
    context: Context,
    private val onRemoteViewsUpdate: ((Int, CustomIslandWidgetView, RemoteViews?) -> Unit)? = null,
) : AppWidgetHostView(context) {
    var interactive = false
    private var boundWidgetId: Int = -1
    private var applyingForwarded = false
    private val colorKeyRenderer = WidgetColorKeyRenderer(this)

    fun bindId(widgetId: Int) {
        boundWidgetId = widgetId
    }

    fun setColorKey(key: WidgetColorKey?, crop: WidgetColorKeyCrop?) = colorKeyRenderer.update(key, crop)

    override fun onDescendantInvalidated(child: View, target: View) {
        super.onDescendantInvalidated(child, target)
        colorKeyRenderer.contentChanged()
    }

    fun applyForwardedRemoteViews(remoteViews: RemoteViews?) {
        applyingForwarded = true
        try {
            super.updateAppWidget(remoteViews)
            colorKeyRenderer.contentChanged()
        } finally {
            applyingForwarded = false
        }
    }

    override fun updateAppWidget(remoteViews: RemoteViews?) {
        super.updateAppWidget(remoteViews)
        colorKeyRenderer.contentChanged()
        if (!applyingForwarded && boundWidgetId > 0) {
            onRemoteViewsUpdate?.invoke(boundWidgetId, this, remoteViews)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        interactive && super.dispatchTouchEvent(event)
}
