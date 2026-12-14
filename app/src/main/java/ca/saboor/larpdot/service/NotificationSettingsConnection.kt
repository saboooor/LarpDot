package ca.saboor.larpdot.service

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.annotation.WorkerThread
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import rikka.shizuku.Shizuku

internal class NotificationSettingsConnection(context: Context) : ServiceConnection {
    private val args = Shizuku.UserServiceArgs(ComponentName(context, NotificationSettingsService::class.java))
        .processNameSuffix("notification_settings").daemon(false).version(1)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var service: INotificationSettings? = null
    private var pending: CompletableFuture<INotificationSettings>? = null

    @WorkerThread
    fun get(): INotificationSettings {
        check(Looper.myLooper() != Looper.getMainLooper())
        service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        val result = CompletableFuture<INotificationSettings>()
        // Shizuku delivers callbacks on main and keeps its connection list there.
        main.post {
            val current = service
            if (current != null && current.asBinder().isBinderAlive) {
                result.complete(current)
            } else if (!result.isDone) {
                // Suppression runs on one serial worker, so only one bind can be pending.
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
        service = INotificationSettings.Stub.asInterface(binder).also { pending?.complete(it) }
        pending = null
    }

    override fun onServiceDisconnected(name: ComponentName) {
        service = null
        pending?.completeExceptionally(IllegalStateException("Notification settings service disconnected"))
        pending = null
    }
}
