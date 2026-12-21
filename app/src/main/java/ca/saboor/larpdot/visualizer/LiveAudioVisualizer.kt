package ca.saboor.larpdot.visualizer

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.IShizukuAudioCapture
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.ShizukuAccessState
import ca.saboor.larpdot.service.ShizukuAudioCapture
import ca.saboor.larpdot.service.ShizukuCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

internal object LiveAudioVisualizer {
    enum class Status(val description: String) {
        IDLE("Play a song to check Phone Audio"),
        AUDIO_PERMISSION("Allow audio access to start Phone Audio"),
        STARTING("Checking device audio…"),
        ANDROID("Using Android’s visualizer"),
        SHIZUKU_PERMISSION("Android’s visualizer couldn’t read this output. Allow Shizuku to capture music."),
        SHIZUKU_STOPPED("Android’s visualizer couldn’t read this output. Start Shizuku and try again."),
        SHIZUKU("Using Shizuku"),
        UNAVAILABLE("Phone Audio is unavailable for this output");

        val capturing get() = this == ANDROID || this == SHIZUKU
        val useFallbacks get() = this == AUDIO_PERMISSION || this == SHIZUKU_PERMISSION ||
            this == SHIZUKU_STOPPED || this == UNAVAILABLE
    }

    private const val TAG = "LiveAudioVisualizer"
    private const val REQUEST_SHIZUKU_AUDIO = 8312
    private val demoVisible = MutableStateFlow(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val retry = MutableStateFlow(0)
    private val _liveAmplitudes = MutableStateFlow<FloatArray?>(null)
    val liveAmplitudes = _liveAmplitudes.asStateFlow()
    private val _status = MutableStateFlow(Status.IDLE)
    val status = _status.asStateFlow()

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        Shizuku.addRequestPermissionResultListener { request, _ ->
            if (request == REQUEST_SHIZUKU_AUDIO) retryCapture()
        }
        Shizuku.addBinderReceivedListenerSticky {
            if (status.value == Status.SHIZUKU_STOPPED) retryCapture()
        }

        scope.launch {
            // Keep the editor usable without the overlay, and release capture when music pauses.
            val visible = combine(
                OverlayPreferences.minimizedMusicLeftSideFlow,
                OverlayPreferences.minimizedMusicRightSideFlow,
                OverlayPreferences.expandedElementVisibilityFlow,
            ) { left, right, expanded ->
                expanded.visualizer || left == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
                    right == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
            }.distinctUntilChanged()
            val requested = combine(
                OverlayPreferences.isEnabledFlow,
                OverlayPreferences.showMusicIslandFlow,
                visible,
                MediaPlaybackState.currentTrack,
                demoVisible,
            ) { enabled, musicEnabled, visualizerVisible, track, demo ->
                demo || (enabled && musicEnabled && visualizerVisible && track.isPlaying)
            }.distinctUntilChanged()
            combine(
                requested,
                OverlayPreferences.waveformBandCountFlow,
                ScreenStateTracker.isScreenOn,
                AudioOutputTracker.activeOutput,
                retry,
            ) { active, bandCount, screenOn, output, attempt ->
                Triple(bandCount.takeIf { active && screenOn && it > 0 }, output, attempt)
            }.distinctUntilChanged().collectLatest { (bandCount) ->
                _liveAmplitudes.value = null
                _status.value = Status.IDLE
                if (bandCount == null) return@collectLatest
                if (appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    _status.value = Status.AUDIO_PERMISSION
                    return@collectLatest
                }
                while (currentCoroutineContext().isActive) {
                    // A working capture spans tracks. A silent or restricted track shouldn't
                    // force all subsequent songs onto fallbacks during gapless playback.
                    runSession(appContext, bandCount)
                    MediaPlaybackState.currentTrack.map { track ->
                        if (track.isPlaying) Triple(track.playerPackageName, track.title, track.artist) else null
                    }.distinctUntilChanged().drop(1).first { it != null }
                }
            }
        }
    }

    fun setDemoVisible(visible: Boolean) {
        demoVisible.value = visible
    }

    fun retryCapture() {
        retry.update { it + 1 }
    }

    fun requestShizukuPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_SHIZUKU_AUDIO) }
            .onFailure { retryCapture() }
    }

    private suspend fun runSession(context: Context, bandCount: Int) {
        _status.value = Status.STARTING
        val audioManager = context.getSystemService(AudioManager::class.java)
        try {
            captureWithAndroid(bandCount, audioManager)
        } catch (error: CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            Log.d(TAG, "Android visualizer unavailable", error)
        }
        if (!currentCoroutineContext().isActive) return
        _liveAmplitudes.value = null
        if (Build.VERSION.SDK_INT < 33) {
            _status.value = Status.UNAVAILABLE
            return
        }

        _status.value = when (ShizukuCompat.checkState(listOf("android.permission.MODIFY_AUDIO_ROUTING"))) {
            ShizukuAccessState.READY -> Status.STARTING
            ShizukuAccessState.NEEDS_PERMISSION -> Status.SHIZUKU_PERMISSION
            ShizukuAccessState.NOT_RUNNING -> Status.SHIZUKU_STOPPED
            else -> Status.UNAVAILABLE
        }
        if (_status.value != Status.STARTING) return
        try {
            captureWithShizuku(context, bandCount, audioManager)
            _liveAmplitudes.value = null
            _status.value = Status.UNAVAILABLE
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Shizuku playback capture unavailable", error)
            _liveAmplitudes.value = null
            _status.value = if (ShizukuCompat.checkState() == ShizukuAccessState.NOT_RUNNING) {
                Status.SHIZUKU_STOPPED
            } else {
                Status.UNAVAILABLE
            }
        }
    }

    private class CaptureSignal(private val audioManager: AudioManager?, private val source: Status) {
        private val silence = VisualizerSilenceTimeout()
        private var nextPlaybackCheck = 0L
        private var playbackActive = false
        var playing = false
            private set

        fun accept(bands: FloatArray?): Boolean {
            val now = SystemClock.elapsedRealtime()
            if (now >= nextPlaybackCheck) {
                playbackActive = MediaPlaybackState.currentTrack.value.isPlaying || audioManager?.isMusicActive == true
                nextPlaybackCheck = now + 250L
            }
            val hasSignal = bands?.any { it > 0f } == true
            playing = playbackActive || hasSignal
            if (silence.expired(now, playbackActive, hasSignal)) return false
            if (bands != null) _liveAmplitudes.value = bands
            // A successful bind alone doesn't mean the output carries any audio.
            if (hasSignal) _status.value = source
            else if (!playing) _status.value = Status.IDLE
            else if (_status.value == Status.IDLE) _status.value = Status.STARTING
            return true
        }
    }

    @Suppress("DEPRECATION") // Session zero is the output mix in the public Visualizer API.
    private suspend fun captureWithAndroid(bandCount: Int, audioManager: AudioManager?) {
        val visualizer = Visualizer(0)
        try {
            val captureSize = Visualizer.getCaptureSizeRange()[1]
            check(visualizer.setCaptureSize(captureSize) == Visualizer.SUCCESS)
            check(visualizer.setEnabled(true) == Visualizer.SUCCESS)
            val fft = ByteArray(captureSize)
            val bands = VisualizerSpectrum(bandCount, captureSize, visualizer.samplingRate / 1000f)
            val signal = CaptureSignal(audioManager, Status.ANDROID)
            while (currentCoroutineContext().isActive) {
                check(visualizer.getFft(fft) == Visualizer.SUCCESS)
                if (!signal.accept(bands.amplitudes(fft))) break
                delay(if (signal.playing) 32 else 125)
            }
        } finally {
            visualizer.release()
        }
    }

    @androidx.annotation.RequiresApi(33)
    private suspend fun captureWithShizuku(context: Context, bandCount: Int, audioManager: AudioManager?) {
        val bound = CompletableDeferred<IShizukuAudioCapture>()
        val args = Shizuku.UserServiceArgs(ComponentName(context, ShizukuAudioCapture::class.java))
            .processNameSuffix("audio_visualizer").daemon(false).version(1)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                bound.complete(IShizukuAudioCapture.Stub.asInterface(service))
            }

            override fun onServiceDisconnected(name: ComponentName) {
                bound.completeExceptionally(IllegalStateException("Shizuku disconnected"))
            }
        }
        try {
            withContext(Dispatchers.Main) { Shizuku.bindUserService(args, connection) }
            val service = withTimeoutOrNull(5000) { bound.await() } ?: error("Shizuku service did not connect")
            check(service.start(bandCount)) { "Shizuku could not start playback capture" }
            val signal = CaptureSignal(audioManager, Status.SHIZUKU)
            while (currentCoroutineContext().isActive) {
                if (!signal.accept(service.readBands())) break
                delay(if (signal.playing) 22 else 125)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main) {
                runCatching { Shizuku.unbindUserService(args, connection, true) }
            }
        }
    }
}
