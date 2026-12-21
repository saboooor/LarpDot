package ca.saboor.larpdot.service

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import ca.saboor.larpdot.visualizer.CrossoverFilterBank
import kotlin.math.max
import kotlin.system.exitProcess

/** A Shizuku UserService that returns frequency bands from media playback. */
@Keep
@RequiresApi(33)
class ShizukuAudioCapture(private val context: Context) : IShizukuAudioCapture.Stub() {
    private var policy: Any? = null
    private var recorder: AudioRecord? = null
    private var filterBank: CrossoverFilterBank? = null
    private val samples = ShortArray(1024)
    private var peaks = FloatArray(0)

    @Synchronized
    override fun start(bandCount: Int): Boolean {
        close()
        return try {
            val record = createPlaybackRecord()
            recorder = record
            check(record.state == AudioRecord.STATE_INITIALIZED)
            val bands = CrossoverFilterBank(bandCount, record.sampleRate)
            filterBank = bands
            peaks = FloatArray(bands.bandCount) { 0.08f }
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            true
        } catch (error: Exception) {
            Log.w(TAG, "Could not start Shizuku playback capture", error)
            close()
            false
        }
    }

    @Synchronized
    override fun readBands(): FloatArray? {
        val record = checkNotNull(recorder)
        val bands = checkNotNull(filterBank)
        val read = record.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
        check(read >= 0) { "Playback capture read failed ($read)" }
        if (read == 0) return null

        bands.resetAccumulators()
        for (i in 0 until read) bands.processSample(samples[i] / 32768.0)
        return FloatArray(bands.bandCount) { band ->
            val rms = bands.bandRms(band, read)
            peaks[band] = max(peaks[band] * 0.99f, max(rms, 0.015f))
            (rms / peaks[band]).coerceIn(0f, 1f)
        }
    }

    // Let start() release the registered policy and fall back if recording is denied.
    @Throws(SecurityException::class)
    @SuppressLint("SoonBlockedPrivateApi")
    private fun createPlaybackRecord(): AudioRecord {
        val ruleType = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleBuilderType = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val ruleBuilder = ruleBuilderType.getConstructor().newInstance()
        val matchUsage = ruleType.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null)
        ruleBuilderType.getMethod("addRule", AudioAttributes::class.java, Int::class.javaPrimitiveType)
            .invoke(ruleBuilder, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(), matchUsage)
        val rule = ruleBuilderType.getMethod("build").invoke(ruleBuilder)

        val mixType = Class.forName("android.media.audiopolicy.AudioMix")
        val mixBuilderType = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mixBuilder = mixBuilderType.getConstructor(ruleType).newInstance(rule)
        val format = AudioFormat.Builder()
            .setSampleRate(44100)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        mixBuilderType.getMethod("setFormat", AudioFormat::class.java).invoke(mixBuilder, format)
        val routeFlags = mixType.getField("ROUTE_FLAG_LOOP_BACK_RENDER").getInt(null)
        mixBuilderType.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mixBuilder, routeFlags)
        val mix = mixBuilderType.getMethod("build").invoke(mixBuilder)

        val policyType = Class.forName("android.media.audiopolicy.AudioPolicy")
        val policyBuilderType = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
        val shellContext = ShellAudioContext(context)
        val policyBuilder = policyBuilderType.getConstructor(Context::class.java)
            .newInstance(shellContext)
        policyBuilderType.getMethod("addMix", mixType).invoke(policyBuilder, mix)
        val playbackPolicy = checkNotNull(policyBuilderType.getMethod("build").invoke(policyBuilder))
        val result = AudioManager::class.java.getDeclaredMethod("registerAudioPolicyStatic", policyType)
            .apply { isAccessible = true }.invoke(null, playbackPolicy)
        check(result == 0) { "Audio policy registration failed ($result)" }
        policy = playbackPolicy

        // Supply the shell attribution explicitly for the record tied to this policy mix.
        val registration = mixType.getMethod("getRegistration").invoke(mix) as String
        check(registration.isNotBlank())
        val remoteSubmix = MediaRecorder.AudioSource::class.java.getField("REMOTE_SUBMIX").getInt(null)
        val attributes = AudioAttributes.Builder().apply {
            AudioAttributes.Builder::class.java.getMethod("setInternalCapturePreset", Int::class.javaPrimitiveType)
                .invoke(this, remoteSubmix)
            AudioAttributes.Builder::class.java.getMethod("addTag", String::class.java)
                .invoke(this, "addr=$registration")
        }.build()
        val recordBuilder = AudioRecord.Builder()
            .setContext(shellContext)
            .setAudioFormat(AudioFormat.Builder(format).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
        AudioRecord.Builder::class.java.getMethod("setAudioAttributes", AudioAttributes::class.java)
            .invoke(recordBuilder, attributes)
        return recordBuilder.build()
    }

    @Synchronized
    override fun destroy() {
        close()
        exitProcess(0)
    }

    private fun close() {
        recorder?.release()
        recorder = null
        filterBank = null
        policy?.let { registeredPolicy ->
            policy = null
            runCatching {
                AudioManager::class.java.getDeclaredMethod(
                    "unregisterAudioPolicyAsyncStatic", registeredPolicy.javaClass,
                ).apply { isAccessible = true }.invoke(null, registeredPolicy)
            }.onFailure { Log.w(TAG, "Could not unregister Shizuku audio policy", it) }
        }
    }

    // The capture policy needs attribution for the process that owns the audio record.
    private class ShellAudioContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = "com.android.shell"
        override fun getOpPackageName() = packageName
        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(Process.myUid()).setPackageName(packageName).build()
        override fun getApplicationContext(): Context = this
        override fun getDeviceId() = 0
    }

    private companion object {
        const val TAG = "ShizukuAudioCapture"
    }
}
