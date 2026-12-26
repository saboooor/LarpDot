package ca.saboor.larpdot.service

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ResultReceiver
import android.util.Log
import android.view.Display
import androidx.annotation.Keep
import java.util.function.Consumer
import kotlin.system.exitProcess
import rikka.shizuku.Shizuku

/** Only needed when another system window obscures the keyguard's interactive windows. */
internal class LockVolumeWindow(context: Context, private val changed: () -> Unit) : ServiceConnection {
    private val args = Shizuku.UserServiceArgs(ComponentName(context, LockVolumeWindowService::class.java))
        .processNameSuffix("lock_volume_window").daemon(false).version(1)
    private var bound = false
    var visible = false
        private set

    fun start() {
        if (Build.VERSION.SDK_INT < 33 || !ShizukuCompat.isBinderReadyAndPermitted()) return
        bound = runCatching { Shizuku.bindUserService(args, this) }.isSuccess
    }

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (!bound) return
        val listener = object : ResultReceiver(Handler(Looper.getMainLooper())) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (bound) update(resultCode == 1)
            }
        }
        runCatching { ILockVolumeWindow.Stub.asInterface(service).watch(listener) }
            .onFailure { update(false) }
    }

    override fun onServiceDisconnected(name: ComponentName) = update(false)

    private fun update(showing: Boolean) {
        if (visible == showing) return
        visible = showing
        changed()
    }

    fun close() {
        if (!bound) return
        bound = false
        runCatching { Shizuku.unbindUserService(args, this, true) }
    }
}

internal fun isSystemVolumeWindow(name: String, display: Int, trusted: Boolean, visible: Boolean): Boolean =
    visible && trusted && display == Display.DEFAULT_DISPLAY && when (name.substringAfterLast(' ')) {
        "VolumeDialog", "VolumeDialogImpl", "VolumePanel", "VolumePanelDialog" -> true
        else -> false
    }

/**
 * Runs only in the authorized Shizuku process. The platform listener supplies an initial
 * snapshot followed by changes. Only the visibility bit crosses back into the app.
 */
@Keep
class LockVolumeWindowService : ILockVolumeWindow.Stub() {
    private var unregister: (() -> Unit)? = null

    @SuppressLint("PrivateApi")
    @Synchronized
    override fun watch(result: ResultReceiver) {
        if (unregister != null) return
        runCatching {
            // Newer Android 17 builds consult process-local framework memory when
            // registering with WindowManager. A standalone shell process has no
            // ActivityThread.bindApplication() to initialize it.
            if (Build.VERSION.SDK_INT >= 37) {
                val memory = Class.forName("com.android.internal.os.ApplicationSharedMemory")
                if (memory.getField("sInstance").get(null) == null) {
                    memory.getMethod("setInstance", memory).invoke(null, memory.getMethod("create").invoke(null))
                }
            }
            val type = Class.forName("android.window.WindowInfosListenerForTest")
            val info = Class.forName("android.window.WindowInfosListenerForTest\$WindowInfo")
            val name = info.getField("name")
            val display = info.getField("displayId")
            val trusted = info.getField("isTrustedOverlay")
            val visible = info.getField("isVisible")
            val monitor = type.getConstructor().newInstance()
            val remove = type.getMethod("removeWindowInfosListener", Consumer::class.java)
            var previous = false
            val listener = Consumer<List<*>> { windows ->
                val showing = windows.any { window ->
                    isSystemVolumeWindow(name.get(window) as? String ?: return@any false,
                        display.getInt(window), trusted.getBoolean(window), visible.getBoolean(window))
                }
                if (previous != showing) {
                    previous = showing
                    result.send(if (showing) 1 else 0, null)
                }
            }
            type.getMethod("addWindowInfosListener", Consumer::class.java).invoke(monitor, listener)
            unregister = { remove.invoke(monitor, listener) }
        }.onFailure {
            // The platform may not expose this API. Accessibility remains active.
            Log.w("LockVolumeWindow", "Window listener unavailable", it)
            result.send(0, null)
        }
    }

    @Synchronized
    override fun destroy() {
        runCatching { unregister?.invoke() }
        exitProcess(0)
    }
}
