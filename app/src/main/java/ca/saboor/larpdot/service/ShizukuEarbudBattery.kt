package ca.saboor.larpdot.service

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecType
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.AttributionSource
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.IInterface
import android.util.Log
import androidx.annotation.RequiresApi
import ca.saboor.larpdot.notification.EarbudBatteryLevels
import java.lang.reflect.Method
import java.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper

internal enum class ShizukuBatteryStatus {
    NOT_RUNNING, NEEDS_PERMISSION, PERMISSION_DENIED, UNSUPPORTED, READY,
}

internal object ShizukuEarbudBattery {
    private const val PERMISSION_REQUEST = 110
    private const val LEFT_BATTERY = 10
    private const val RIGHT_BATTERY = 11
    private const val CASE_BATTERY = 12
    private const val LEFT_CHARGING = 13
    private const val RIGHT_CHARGING = 14
    private const val CASE_CHARGING = 15
    private const val BLUETOOTH_PRIVILEGED = "android.permission.BLUETOOTH_PRIVILEGED"
    private const val SHELL_UID = 2000

    private val _status = MutableStateFlow(ShizukuBatteryStatus.NOT_RUNNING)
    val status = _status.asStateFlow()

    fun initialize() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        Shizuku.addBinderReceivedListenerSticky(::refreshStatus)
        Shizuku.addBinderDeadListener { _status.value = ShizukuBatteryStatus.NOT_RUNNING }
        Shizuku.addRequestPermissionResultListener { requestCode, _ ->
            if (requestCode == PERMISSION_REQUEST) refreshStatus()
        }
    }

    fun refreshStatus() {
        _status.value = runCatching {
            when {
                !Shizuku.pingBinder() -> ShizukuBatteryStatus.NOT_RUNNING
                Shizuku.isPreV11() -> ShizukuBatteryStatus.UNSUPPORTED
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                    if (Shizuku.shouldShowRequestPermissionRationale()) ShizukuBatteryStatus.PERMISSION_DENIED
                    else ShizukuBatteryStatus.NEEDS_PERMISSION
                Shizuku.checkRemotePermission(BLUETOOTH_PRIVILEGED) != PackageManager.PERMISSION_GRANTED ||
                    Shizuku.checkRemotePermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ->
                    ShizukuBatteryStatus.UNSUPPORTED
                else -> ShizukuBatteryStatus.READY
            }
        }.getOrDefault(ShizukuBatteryStatus.NOT_RUNNING)
    }

    fun requestPermission() {
        refreshStatus()
        if (_status.value == ShizukuBatteryStatus.NEEDS_PERMISSION) {
            runCatching { Shizuku.requestPermission(PERMISSION_REQUEST) }.onFailure { refreshStatus() }
        }
    }

    fun managerLaunchIntent(context: Context): Intent? {
        val packages = listOf("af.shizuku.plus.api", "moe.shizuku.privileged.api")
        return packages.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
    }

    suspend fun readMissingLevels(
        context: Context,
        device: BluetoothDevice,
        standardLevels: EarbudBatteryLevels? = null,
    ): EarbudBatteryLevels? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || status.value != ShizukuBatteryStatus.READY ||
            (standardLevels?.left != null && standardLevels.right != null && standardLevels.case != null)
        ) return standardLevels

        return withContext(Dispatchers.IO) {
            runCatching {
                if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    return@runCatching standardLevels
                }
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                    ?: return@runCatching standardLevels
                readMetadata(adapter, device, standardLevels)
            }.onFailure {
                if (it is CancellationException) throw it
                Log.d("ShizukuEarbudBattery", "Earbud metadata unavailable", it)
            }.getOrDefault(standardLevels)
        }
    }

    /**
     * Reads the active A2DP audio codec (e.g. LDAC, aptX HD, AAC, SBC, LC3) for a connected audio device.
     * Uses `BluetoothA2dp.getCodecStatus` via HiddenApiBypass; fails silently when unsupported.
     */
    suspend fun readActiveAudioCodec(context: Context, device: BluetoothDevice): String? = withContext(Dispatchers.IO) {
        if (!SystemEventManager.hasBluetoothPermission(context)) return@withContext null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return@withContext null
        val deferred = CompletableDeferred<BluetoothA2dp?>()
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                if (profile == BluetoothProfile.A2DP) {
                    deferred.complete(proxy as? BluetoothA2dp)
                }
            }

            override fun onServiceDisconnected(profile: Int) {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }
        val requested = runCatching {
            adapter.getProfileProxy(context.applicationContext, listener, BluetoothProfile.A2DP)
        }.getOrDefault(false)
        if (!requested) return@withContext null

        val a2dp = withTimeoutOrNull(800L) { deferred.await() } ?: return@withContext null
        try {
            val getCodecStatus = runCatching {
                HiddenApiBypass.getDeclaredMethod(
                    BluetoothA2dp::class.java,
                    "getCodecStatus",
                    BluetoothDevice::class.java,
                ).apply { isAccessible = true }
            }.getOrNull() ?: return@withContext null
            val codecStatus = runCatching { getCodecStatus.invoke(a2dp, device) }.getOrNull() ?: return@withContext null
            val codecConfig = runCatching {
                val m = HiddenApiBypass.getDeclaredMethod(codecStatus.javaClass, "getCodecConfig")
                    .apply { isAccessible = true }
                m.invoke(codecStatus) as? BluetoothCodecConfig
            }.getOrNull() ?: return@withContext null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                val extended = runCatching { codecConfig.extendedCodecType }.getOrNull()
                if (extended != null) {
                    return@withContext formatBluetoothCodecIdLabel(extended.codecId, extended.codecName)
                }
            }
            val codecType = readLegacyCodecType(codecConfig)
            val codecName = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val m = HiddenApiBypass.getDeclaredMethod(BluetoothCodecConfig::class.java, "getCodecName")
                        .apply { isAccessible = true }
                    m.invoke(codecConfig) as? String
                } else null
            }.getOrNull()
            formatBluetoothCodecLabel(codecType, codecName)
        } finally {
            runCatching { adapter.closeProfileProxy(BluetoothProfile.A2DP, a2dp) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun readMetadata(
        adapter: BluetoothAdapter,
        device: BluetoothDevice,
        standardLevels: EarbudBatteryLevels?,
    ): EarbudBatteryLevels? {
        val service = ShizukuBluetoothApi.serviceMethod.let { method ->
            if (method.parameterCount == 0) method.invoke(adapter) else method.invoke(adapter, null)
        } as? IInterface ?: return standardLevels
        val proxy = ShizukuBluetoothApi.asInterface.invoke(null, ShizukuBinderWrapper(service.asBinder())) ?: return standardLevels
        // Shizuku forwards the call with shell or root identity. Shell owns the attribution package.
        val source = AttributionSource.Builder(SHELL_UID).setPackageName("com.android.shell").build()
        val left = standardLevels?.left ?: readPercent(proxy, device, LEFT_BATTERY, source)
        val right = standardLevels?.right ?: readPercent(proxy, device, RIGHT_BATTERY, source)
        val case = standardLevels?.case ?: readPercent(proxy, device, CASE_BATTERY, source)
        val leftCharging = standardLevels?.leftCharging == true || readBoolean(proxy, device, LEFT_CHARGING, source)
        val rightCharging = standardLevels?.rightCharging == true || readBoolean(proxy, device, RIGHT_CHARGING, source)
        val caseCharging = standardLevels?.caseCharging == true || readBoolean(proxy, device, CASE_CHARGING, source)
        return if (left != null || right != null || case != null) {
            EarbudBatteryLevels(
                left = left,
                right = right,
                case = case,
                leftCharging = leftCharging,
                rightCharging = rightCharging,
                caseCharging = caseCharging,
            )
        } else null
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun readRawMetadata(proxy: Any, device: BluetoothDevice, key: Int, source: AttributionSource): ByteArray? {
        val method = ShizukuBluetoothApi.metadataMethod
        val value = if (method.parameterCount == 3) {
            method.invoke(proxy, device, key, source)
        } else {
            val receiverClass = method.parameterTypes[3]
            val receiver = ShizukuBluetoothApi.hiddenMethod(receiverClass, "get").invoke(null)
            method.invoke(proxy, device, key, source, receiver)
            val result = ShizukuBluetoothApi.hiddenMethod(receiverClass, "awaitResultNoInterrupt", Duration::class.java)
                .invoke(receiver, Duration.ofMillis(400)) ?: return null
            ShizukuBluetoothApi.hiddenMethod(result.javaClass, "getValue", Any::class.java).invoke(result, null)
        }
        return value as? ByteArray
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun readPercent(proxy: Any, device: BluetoothDevice, key: Int, source: AttributionSource): Int? =
        readRawMetadata(proxy, device, key, source)
            ?.let { String(it, Charsets.UTF_8).trim().toIntOrNull() }
            ?.takeIf { it in 0..100 }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun readBoolean(proxy: Any, device: BluetoothDevice, key: Int, source: AttributionSource): Boolean =
        readRawMetadata(proxy, device, key, source)
            ?.let { String(it, Charsets.UTF_8).trim().equals("true", ignoreCase = true) }
            ?: false

    @RequiresApi(Build.VERSION_CODES.S)
    private object ShizukuBluetoothApi {
        val serviceMethod: Method by lazy {
            HiddenApiBypass.getDeclaredMethods(BluetoothAdapter::class.java).filterIsInstance<Method>()
                .filter { it.name == "getBluetoothService" && it.parameterCount <= 1 }
                .minBy { it.parameterCount }
                .apply { isAccessible = true }
        }
        val asInterface: Method by lazy {
            hiddenMethod(Class.forName("android.bluetooth.IBluetooth\$Stub"), "asInterface", IBinder::class.java)
        }
        val metadataMethod: Method by lazy {
            HiddenApiBypass.getDeclaredMethods(Class.forName("android.bluetooth.IBluetooth")).filterIsInstance<Method>()
                .filter { it.name == "getMetadata" && it.parameterCount in 3..4 }
                .minBy { it.parameterCount }
                .apply { isAccessible = true }
        }

        fun hiddenMethod(owner: Class<*>, name: String, vararg parameters: Class<*>): Method =
            HiddenApiBypass.getDeclaredMethod(owner, name, *parameters).apply { isAccessible = true }
    }
}

internal const val LEGACY_CODEC_ID_LDAC = -1_442_763_265L
internal const val LEGACY_CODEC_TYPE_SBC = 0
internal const val LEGACY_CODEC_TYPE_AAC = 1
internal const val LEGACY_CODEC_TYPE_APTX = 2
internal const val LEGACY_CODEC_TYPE_APTX_HD = 3
internal const val LEGACY_CODEC_TYPE_LDAC = 4
internal const val LEGACY_CODEC_TYPE_LC3 = 5
internal const val LEGACY_CODEC_TYPE_OPUS = 6
internal const val LEGACY_CODEC_TYPE_INVALID = 1_000_000

private fun readLegacyCodecType(codecConfig: BluetoothCodecConfig): Int = runCatching {
    @Suppress("DEPRECATION")
    codecConfig.codecType
}.getOrDefault(LEGACY_CODEC_TYPE_INVALID)

private fun cleanBluetoothCodecName(rawCodecName: String?): String? =
    rawCodecName?.trim()?.takeIf {
        it.isNotEmpty() && !it.equals("INVALID CODEC", ignoreCase = true) && !it.equals("UNKNOWN", ignoreCase = true)
    }

internal fun formatBluetoothCodecIdLabel(codecId: Long, rawCodecName: String? = null): String? {
    val mapped = when (codecId) {
        BluetoothCodecType.CODEC_ID_SBC -> "SBC"
        BluetoothCodecType.CODEC_ID_AAC -> "AAC"
        BluetoothCodecType.CODEC_ID_APTX -> "aptX"
        BluetoothCodecType.CODEC_ID_APTX_HD -> "aptX HD"
        BluetoothCodecType.CODEC_ID_SONY_LDAC,
        LEGACY_CODEC_ID_LDAC -> "LDAC"
        BluetoothCodecType.CODEC_ID_LHDCV5 -> "LHDC V5"
        BluetoothCodecType.CODEC_ID_OPUS -> "Opus"
        else -> null
    }
    return mapped ?: cleanBluetoothCodecName(rawCodecName)
}

internal fun formatBluetoothCodecLabel(codecType: Int, rawCodecName: String? = null): String? {
    val mapped = when (codecType) {
        LEGACY_CODEC_TYPE_SBC -> "SBC"
        LEGACY_CODEC_TYPE_AAC -> "AAC"
        LEGACY_CODEC_TYPE_APTX -> "aptX"
        LEGACY_CODEC_TYPE_APTX_HD -> "aptX HD"
        LEGACY_CODEC_TYPE_LDAC -> "LDAC"
        LEGACY_CODEC_TYPE_LC3 -> "LC3"
        LEGACY_CODEC_TYPE_OPUS -> "Opus"
        else -> null
    }
    return mapped ?: cleanBluetoothCodecName(rawCodecName)
}
