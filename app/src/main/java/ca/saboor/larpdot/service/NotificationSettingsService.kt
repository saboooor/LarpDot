package ca.saboor.larpdot.service

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.content.Context
import android.os.IBinder
import android.os.Parcel
import androidx.annotation.Keep
import java.lang.reflect.Method
import kotlin.system.exitProcess
import rikka.shizuku.SystemServiceHelper

/** Started by Shizuku after its permission check. This is not an exported Android service. */
@Keep
class NotificationSettingsService : INotificationSettings.Stub() {
    private val api = ShizukuPromotedApi
    private fun notifications() = checkNotNull(api.notificationService())
    private fun appOps() = checkNotNull(api.appOpsService())
    private fun promotionOp() = checkNotNull(api.promotedNotificationsOpCode())

    override fun canPromote(pkg: String, uid: Int) = checkNotNull(api.canBePromoted(notifications(), pkg, uid))
    override fun setPromotion(pkg: String, uid: Int, promote: Boolean) =
        api.setCanBePromoted(notifications(), pkg, uid, promote)
    override fun promotionMode(pkg: String, uid: Int) =
        checkNotNull(api.checkOperation(appOps(), promotionOp(), uid, pkg))
    override fun setPromotionMode(pkg: String, uid: Int, mode: Int) =
        api.setAppOpMode(appOps(), promotionOp(), uid, pkg, mode)
    override fun getChannel(pkg: String, uid: Int, channelId: String) =
        api.getNotificationChannel(notifications(), pkg, uid, channelId)
    override fun setImportance(pkg: String, uid: Int, channel: NotificationChannel, importance: Int, lock: Boolean): NotificationChannel {
        channel.importance = importance
        if (lock) api.lockImportanceField(channel) else api.unlockImportanceField(channel)
        check(api.updateNotificationChannel(notifications(), pkg, uid, channel))
        return channel
    }
    // Binder marshals runtime exceptions. Framework calls through Method.invoke can throw checked ones.
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean = try {
        super.onTransact(code, data, reply, flags)
    } catch (error: ReflectiveOperationException) {
        val cause = error.cause ?: error
        throw IllegalStateException(cause.message ?: "Notification settings unavailable", cause)
    }

    override fun destroy() = exitProcess(0)
}

// This implementation runs only inside the Shizuku UserService process.
@SuppressLint("SoonBlockedPrivateApi")
private object ShizukuPromotedApi {
    private const val USER_LOCKED_IMPORTANCE = 0x00000004
    private const val PERMISSION_POST_PROMOTED_NOTIFICATIONS =
        "android.permission.POST_PROMOTED_NOTIFICATIONS"

    private val notificationStubAsInterface: Method? by lazy {
        runCatching {
            Class.forName("android.app.INotificationManager\$Stub").getDeclaredMethod(
                "asInterface",
                IBinder::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val canBePromotedMethod: Method? by lazy {
        runCatching {
            val methods = Class.forName("android.app.INotificationManager").declaredMethods
            val preferredNames = listOf("appCanBePromoted", "canBePromoted", "canPostPromotedNotifications")
            preferredNames.firstNotNullOfOrNull { name ->
                methods.firstOrNull {
                    it.name == name &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == Int::class.javaPrimitiveType
                }
            }?.apply { isAccessible = true }
        }.getOrNull()
    }

    private val setCanBePromotedMethod: Method? by lazy {
        runCatching {
            val methods = Class.forName("android.app.INotificationManager").declaredMethods
            val preferredNames = listOf("setCanBePromoted", "setCanPostPromotedNotifications")
            preferredNames.firstNotNullOfOrNull { name ->
                methods
                    .filter {
                        it.name == name &&
                            it.parameterCount in 3..4 &&
                            it.parameterTypes[0] == String::class.java &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                            (it.parameterCount == 3 || it.parameterTypes[3] == Boolean::class.javaPrimitiveType)
                    }
                    .maxByOrNull { it.parameterCount }
            }?.apply { isAccessible = true }
        }.getOrNull()
    }

    private val getChannelForPackageMethod: Method? by lazy {
        runCatching {
            val methods = Class.forName("android.app.INotificationManager").declaredMethods
            methods
                .filter {
                    it.name == "getNotificationChannelForPackage" &&
                        it.parameterCount in 4..5 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                        it.parameterTypes[2] == String::class.java
                }
                .maxByOrNull { it.parameterCount }
                ?.apply { isAccessible = true }
        }.getOrNull()
    }

    private val updateChannelForPackageMethod: Method? by lazy {
        runCatching {
            Class.forName("android.app.INotificationManager").getDeclaredMethod(
                "updateNotificationChannelForPackage",
                String::class.java,
                Int::class.javaPrimitiveType,
                NotificationChannel::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val lockChannelFieldsMethod: Method? by lazy {
        runCatching {
            NotificationChannel::class.java.getDeclaredMethod(
                "lockFields",
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val unlockChannelFieldsMethod: Method? by lazy {
        runCatching {
            NotificationChannel::class.java.getDeclaredMethod(
                "unlockFields",
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val appOpsStubAsInterface: Method? by lazy {
        runCatching {
            Class.forName("com.android.internal.app.IAppOpsService\$Stub").getDeclaredMethod(
                "asInterface",
                IBinder::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val appOpsCheckOperationMethod: Method? by lazy {
        runCatching {
            Class.forName("com.android.internal.app.IAppOpsService").getDeclaredMethod(
                "checkOperation",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val appOpsSetModeMethod: Method? by lazy {
        runCatching {
            Class.forName("com.android.internal.app.IAppOpsService").getDeclaredMethod(
                "setMode",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val appOpsSetUidModeMethod: Method? by lazy {
        runCatching {
            Class.forName("com.android.internal.app.IAppOpsService").getDeclaredMethod(
                "setUidMode",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val strOpToOpMethod: Method? by lazy {
        runCatching {
            AppOpsManager::class.java.getDeclaredMethod(
                "strOpToOp",
                String::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val permissionToOpCodeMethod: Method? by lazy {
        runCatching {
            AppOpsManager::class.java.getDeclaredMethod(
                "permissionToOpCode",
                String::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    fun notificationService(): Any? {
        val binder = SystemServiceHelper.getSystemService(Context.NOTIFICATION_SERVICE) ?: return null
        return notificationStubAsInterface?.invoke(null, binder)
    }

    fun appOpsService(): Any? {
        val binder = SystemServiceHelper.getSystemService(Context.APP_OPS_SERVICE) ?: return null
        return appOpsStubAsInterface?.invoke(null, binder)
    }

    fun canBePromoted(service: Any, packageName: String, uid: Int): Boolean? =
        runCatching { canBePromotedMethod?.invoke(service, packageName, uid) as? Boolean }.getOrNull()

    fun setCanBePromoted(service: Any, packageName: String, uid: Int, promote: Boolean): Boolean {
        val method = setCanBePromotedMethod ?: return false
        if (method.parameterCount == 4) {
            // Pass fromUser = true to match Android Settings (NotificationBackend / setCanPostPromotedNotifications)
            // so user-visible Live Updates toggles and active promoted notifications update immediately.
            method.invoke(service, packageName, uid, promote, true)
        } else {
            method.invoke(service, packageName, uid, promote)
        }
        return true
    }

    fun getNotificationChannel(
        service: Any,
        packageName: String,
        uid: Int,
        channelId: String,
    ): NotificationChannel? {
        val method = getChannelForPackageMethod ?: error("Channel query unavailable")
        val result = if (method.parameterCount == 5) {
            method.invoke(service, packageName, uid, channelId, null, false)
        } else {
            method.invoke(service, packageName, uid, channelId, false)
        }
        return result as? NotificationChannel
    }

    fun updateNotificationChannel(
        service: Any,
        packageName: String,
        uid: Int,
        channel: NotificationChannel,
    ): Boolean {
        val method = updateChannelForPackageMethod ?: return false
        method.invoke(service, packageName, uid, channel)
        return true
    }

    fun lockImportanceField(channel: NotificationChannel) {
        requireNotNull(lockChannelFieldsMethod).invoke(channel, USER_LOCKED_IMPORTANCE)
    }

    fun unlockImportanceField(channel: NotificationChannel) {
        requireNotNull(unlockChannelFieldsMethod).invoke(channel, USER_LOCKED_IMPORTANCE)
    }

    fun promotedNotificationsOpCode(): Int? {
        val direct = runCatching {
            permissionToOpCodeMethod?.invoke(null, PERMISSION_POST_PROMOTED_NOTIFICATIONS) as? Int
        }.getOrNull()?.takeIf { it >= 0 }
        if (direct != null) return direct

        val opStr = AppOpsManager.permissionToOp(PERMISSION_POST_PROMOTED_NOTIFICATIONS)
            ?: "android:post_promoted_notifications"
        return runCatching {
            strOpToOpMethod?.invoke(null, opStr) as? Int
        }.getOrNull()?.takeIf { it >= 0 }
    }

    fun checkOperation(service: Any, opCode: Int, uid: Int, packageName: String): Int? =
        appOpsCheckOperationMethod?.invoke(service, opCode, uid, packageName) as? Int

    fun setAppOpMode(service: Any, opCode: Int, uid: Int, packageName: String, mode: Int): Boolean {
        var applied = false
        appOpsSetUidModeMethod?.let { method ->
            runCatching {
                method.invoke(service, opCode, uid, mode)
                applied = true
            }
        }
        appOpsSetModeMethod?.let { method ->
            runCatching {
                method.invoke(service, opCode, uid, packageName, mode)
                applied = true
            }
        }
        return applied
    }
}
