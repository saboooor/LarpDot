package ca.saboor.larpdot.visualizer

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.PowerManager
import android.util.Log
import android.util.LruCache
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.service.OverlayPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Extraction status reporting for UI feedback and preview audio playback.
 */
sealed class ExtractionState {
    object Idle : ExtractionState()

    data class Processing(
        val trackTitle: String,
        val artist: String,
        val bandCount: Int,
        val sourceName: String = "iTunes",
    ) : ExtractionState()

    data class Success(
        val trackTitle: String,
        val artist: String,
        val previewUrl: String?,
        val audioFilePath: String?,
        val amplitudes: FloatArray,
        val fps: Int,
        val bandCount: Int,
        val sourceName: String = "iTunes",
    ) : ExtractionState()

    data class Failed(
        val trackTitle: String,
        val reason: String,
    ) : ExtractionState()
}

/**
 * Decodes Deezer or iTunes previews into normalized frequency bands when live audio
 * is unavailable. The waveform and settings share one result for the current song.
 */
object AudioPreviewExtractor {

    private const val TAG = "AudioPreviewExtractor"

    // Binary cache format header for MultiBand v3 ('MBA3')
    private const val CACHE_MAGIC = 0x4D424133

    private const val MAX_DISK_CACHE_BYTES = 25L * 1024L * 1024L
    private const val MAX_DISK_CACHE_FILES = 40
    private const val FAILURE_RETRY_MS = 30L * 60L * 1000L
    private val memoryCache = object : LruCache<String, FloatArray>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: FloatArray): Int = value.size * Float.SIZE_BYTES
    }
    private val failedCache = ConcurrentHashMap<String, Pair<String, Long>>()

    private fun cachedFailure(key: String): String? {
        val entry = failedCache[key] ?: return null
        if (System.currentTimeMillis() - entry.second < FAILURE_RETRY_MS) return entry.first
        failedCache.remove(key, entry)
        return null
    }

    private fun rememberFailure(key: String, reason: String) {
        if (failedCache.size >= 128) failedCache.clear()
        failedCache[key] = reason to System.currentTimeMillis()
    }

    private val _extractionState = MutableStateFlow<ExtractionState>(ExtractionState.Idle)
    val extractionState: StateFlow<ExtractionState> = _extractionState.asStateFlow()

    private val extractorScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val targetFps: Int
        get() = if (Runtime.getRuntime().availableProcessors() <= 4) 30 else 60

    fun initialize(context: Context) {
        val appContext = context.applicationContext

        val currentSong = MediaPlaybackState.currentTrack.map { track ->
            if (track.hasMedia) track.title to track.artist else null
        }.distinctUntilChanged()
        extractorScope.launch {
            var activeJob: Job? = null
            combine(
                currentSong,
                LiveAudioVisualizer.status,
                OverlayPreferences.visualizerPreviewFallbackFlow,
                OverlayPreferences.waveformBandCountFlow,
                OverlayPreferences.previewAudioSourceFlow,
            ) { song, capture, previewEnabled, bands, source ->
                if (capture.useFallbacks && previewEnabled && bands > 0 && song != null && song.first.isNotBlank()) {
                    PreviewRequest(song.first, song.second, bands.coerceAtMost(32), source)
                } else null
            }.distinctUntilChanged().collect { request ->
                activeJob?.cancel()
                activeJob = null
                if (request == null) {
                    _extractionState.value = ExtractionState.Idle
                    return@collect
                }
                val (title, artist, bands, source) = request
                val processing = ExtractionState.Processing(title, artist, bands, source.title)
                _extractionState.value = processing
                activeJob = launch {
                    val result = loadOrExtract(appContext, request)
                    // A late response must not replace a new song or re-enable a disabled fallback.
                    if (isActive) _extractionState.compareAndSet(processing, result)
                }
            }
        }
    }

    private data class PreviewRequest(
        val title: String,
        val artist: String,
        val bandCount: Int,
        val source: OverlayPreferences.PreviewAudioSource,
    )

    private suspend fun loadOrExtract(context: Context, request: PreviewRequest): ExtractionState {
        val (title, artist, bandCount, source) = request
        val powerManager = context.getSystemService(PowerManager::class.java)
        if (powerManager?.isPowerSaveMode == true) {
            return ExtractionState.Failed(title, "Battery Saver is active")
        }

        val trackKey = sanitizeKey(title, artist)
        val cacheKey = "${trackKey}_${source.key}_${bandCount}b"
        val cacheFolder = File(context.cacheDir, "visualizer_cache")
        val audioFile = File(cacheFolder, "audio_${trackKey}_${source.key}.m4a")
        val cacheFile = File(cacheFolder, "mb3_${bandCount}b_${source.key}_${trackKey}.bin")

        fun success(amplitudes: FloatArray, preview: PreviewFetchResult? = null) = ExtractionState.Success(
            trackTitle = title,
            artist = artist,
            previewUrl = preview?.url,
            audioFilePath = audioFile.absolutePath.takeIf { audioFile.length() > 0 },
            amplitudes = amplitudes,
            fps = targetFps,
            bandCount = bandCount,
            sourceName = preview?.sourceName ?: source.title,
        )

        suspend fun failure(reason: String): ExtractionState.Failed {
            currentCoroutineContext().ensureActive()
            rememberFailure(cacheKey, reason)
            return ExtractionState.Failed(title, reason)
        }

        try {
            memoryCache.get(cacheKey)?.let { return success(it) }
            cachedFailure(cacheKey)?.let { return ExtractionState.Failed(title, it) }
            cacheFolder.mkdirs()
            if (cacheFile.length() > 0) {
                val cachedData = readDiskCache(cacheFile, bandCount)
                if (cachedData != null && cachedData.isUsablePreview(bandCount)) {
                    val now = System.currentTimeMillis()
                    cacheFile.setLastModified(now)
                    if (audioFile.exists()) audioFile.setLastModified(now)
                    memoryCache.put(cacheKey, cachedData)
                    return success(cachedData)
                }
            }

            val preview = if (audioFile.length() > 0) null else {
                val result = fetchPreview(title, artist, source)
                    ?: return failure("No 30-second preview found on ${source.title}")
                currentCoroutineContext().ensureActive()
                VisualizerHttp.downloadToFile(result.url, audioFile)
                result
            }
            if (audioFile.length() == 0L) return failure("Audio preview unavailable")

            val extracted = withContext(Dispatchers.Default) {
                decodeAudioToDynamicBandsRms(audioFile, targetFps, bandCount, currentCoroutineContext()[Job])
            }
            if (extracted == null || !extracted.isUsablePreview(bandCount)) {
                return failure("Failed to decode audio track")
            }
            writeDiskCache(cacheFile, extracted, bandCount)
            memoryCache.put(cacheKey, extracted)
            trimDiskCache(cacheFolder, setOf(audioFile, cacheFile))
            failedCache.remove(cacheKey)
            return success(extracted, preview)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract audio preview: ${e.message}")
            return failure(e.message ?: "Processing error")
        }
    }

    private data class PreviewFetchResult(
        val url: String,
        val sourceName: String,
    )

    private fun fetchPreviewUrlFromJson(
        urlString: String,
        arrayKey: String,
        fieldKey: String,
        sourceLabel: String,
    ): String? = try {
        val responseText = VisualizerHttp.fetchText(
            urlString = urlString,
            connectTimeoutMs = 5_000,
            readTimeoutMs = 5_000,
        )
        val items = JSONObject(responseText).optJSONArray(arrayKey)
        if (items != null && items.length() > 0) {
            items.optJSONObject(0)?.optString(fieldKey)?.takeIf { it.isNotBlank() }
        } else {
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "$sourceLabel search API error: ${e.message}")
        null
    }

    private fun fetchDeezerPreviewUrl(title: String, artist: String): String? {
        val query = URLEncoder.encode("$title $artist", "UTF-8")
        return fetchPreviewUrlFromJson("https://api.deezer.com/search?q=$query&limit=1", "data", "preview", "Deezer")
    }

    private fun fetchItunesPreviewUrl(title: String, artist: String): String? {
        val query = URLEncoder.encode("$title $artist", "UTF-8")
        return fetchPreviewUrlFromJson("https://itunes.apple.com/search?term=$query&entity=song&limit=1", "results", "previewUrl", "iTunes")
    }

    private suspend fun fetchPreview(
        title: String,
        artist: String,
        source: OverlayPreferences.PreviewAudioSource = OverlayPreferences.PreviewAudioSource.AUTO,
    ): PreviewFetchResult? {
        return when (source) {
            OverlayPreferences.PreviewAudioSource.AUTO -> {
                fetchDeezerPreviewUrl(title, artist)?.let { return PreviewFetchResult(it, "Deezer") }
                currentCoroutineContext().ensureActive()
                fetchItunesPreviewUrl(title, artist)?.let { PreviewFetchResult(it, "iTunes") }
            }
            OverlayPreferences.PreviewAudioSource.DEEZER -> {
                fetchDeezerPreviewUrl(title, artist)?.let { PreviewFetchResult(it, "Deezer") }
            }
            OverlayPreferences.PreviewAudioSource.ITUNES -> {
                fetchItunesPreviewUrl(title, artist)?.let { PreviewFetchResult(it, "iTunes") }
            }
        }
    }

    /**
     * Decodes 16-bit PCM audio and separates exactly [numBands] frequency bands
     * using a 2nd-order cascaded IIR crossover filterbank.
     */
    private fun decodeAudioToDynamicBandsRms(audioFile: File, fps: Int, numBands: Int, job: Job?): FloatArray? {
        val safeBands = numBands.coerceIn(1, 32)

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var result = FloatArray(1800 * safeBands)
        var resultCount = 0
        fun appendBandRms(filterBank: CrossoverFilterBank, sampleCount: Int) {
            if (resultCount + safeBands > result.size) {
                result = result.copyOf(maxOf(result.size * 2, resultCount + safeBands))
            }
            for (k in 0 until safeBands) {
                result[resultCount++] = filterBank.bandRms(k, sampleCount)
            }
        }

        try {
            extractor.setDataSource(audioFile.absolutePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }

            if (audioTrackIndex < 0 || format == null) {
                return null
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var isExtractorEOS = false
            var isCodecEOS = false

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100

            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2

            val filterBank = CrossoverFilterBank(safeBands, sampleRate)
            var samplesPerFrame = (sampleRate / fps).takeIf { it > 0 } ?: (44100 / fps)

            var currentCount = 0
            val timeoutUs = 8000L

            while (!isCodecEOS) {
                job?.ensureActive()
                if (!isExtractorEOS) {
                    val inputIndex = codec.dequeueInputBuffer(timeoutUs)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                isExtractorEOS = true
                            } else {
                                codec.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    sampleSize,
                                    extractor.sampleTime,
                                    0
                                )
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                if (outputIndex >= 0) {
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        isCodecEOS = true
                    }

                    val outputBuffer = codec.getOutputBuffer(outputIndex)
                    if (outputBuffer != null && bufferInfo.size > 0) {
                        outputBuffer.position(bufferInfo.offset)
                        outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuffer = outputBuffer.asShortBuffer()

                        while (shortBuffer.hasRemaining()) {
                            val sampleL = shortBuffer.get().toInt()
                            val sampleR = if (channelCount >= 2 && shortBuffer.hasRemaining()) {
                                shortBuffer.get().toInt()
                            } else {
                                sampleL
                            }
                            // Average stereo channels into clean mono signal
                            val monoSample = (sampleL + sampleR) / 2
                            filterBank.processSample(monoSample.toDouble() / Short.MAX_VALUE.toDouble())
                            currentCount++

                            if (currentCount >= samplesPerFrame) {
                                appendBandRms(filterBank, currentCount)
                                filterBank.resetAccumulators()
                                currentCount = 0
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val newFormat = codec.outputFormat
                    if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        filterBank.updateSampleRate(sampleRate)
                    }
                    if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    samplesPerFrame = (sampleRate / fps).takeIf { it > 0 } ?: (44100 / fps)
                }
            }

            if (currentCount > 0) {
                appendBandRms(filterBank, currentCount)
            }

            if (resultCount == 0) return null

            // Per-band Dynamic Range Normalization (AGC) across the safeBands
            val maxPerBand = FloatArray(safeBands) { 0.001f }
            var offset = 0
            while (offset < resultCount) {
                for (b in 0 until safeBands) {
                    val v = result[offset + b]
                    if (v > maxPerBand[b]) maxPerBand[b] = v
                }
                offset += safeBands
            }

            val scalePerBand = FloatArray(safeBands) { b ->
                0.95f / (maxPerBand[b] * 0.85f).coerceAtLeast(0.001f)
            }
            offset = 0
            while (offset < resultCount) {
                for (b in 0 until safeBands) {
                    result[offset + b] = (result[offset + b] * scalePerBand[b]).coerceIn(0.0f, 1.0f)
                }
                offset += safeBands
            }

            return if (resultCount == result.size) result else result.copyOf(resultCount)

        } catch (e: CancellationException) {
            throw e
        } catch (oom: OutOfMemoryError) {
            Log.e(TAG, "OutOfMemoryError during audio decode: ${oom.message}")
            return null
        } catch (ce: MediaCodec.CodecException) {
            Log.e(TAG, "MediaCodec.CodecException during audio decode: ${ce.message}")
            return null
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error decoding audio preview: ${e.message}")
            return null
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {}
            try {
                codec?.release()
            } catch (_: Throwable) {}
            try {
                extractor.release()
            } catch (_: Throwable) {}
        }
    }

    private fun readDiskCache(file: File, expectedBands: Int): FloatArray? {
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { dis ->
                val magic = dis.readInt()
                if (magic != CACHE_MAGIC) return null
                val bands = dis.readInt()
                if (bands != expectedBands) return null
                val size = dis.readInt()
                if (size <= 0 || size > 200000) return null
                val array = FloatArray(size)
                for (i in 0 until size) {
                    array[i] = dis.readFloat()
                }
                array
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading cache file: ${e.message}")
            null
        }
    }

    private fun writeDiskCache(file: File, amplitudes: FloatArray, bandCount: Int) {
        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { dos ->
                dos.writeInt(CACHE_MAGIC)
                dos.writeInt(bandCount)
                dos.writeInt(amplitudes.size)
                for (value in amplitudes) {
                    dos.writeFloat(value)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing cache file: ${e.message}")
        }
    }

    private fun trimDiskCache(folder: File, protectedFiles: Set<File>) {
        val files = folder.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        var remainingCount = files.size
        for (file in files) {
            if (total <= MAX_DISK_CACHE_BYTES && remainingCount <= MAX_DISK_CACHE_FILES) break
            if (file in protectedFiles) continue
            val length = file.length()
            if (file.delete()) {
                total -= length
                remainingCount--
            }
        }
    }

    private val hexChars = "0123456789abcdef".toCharArray()

    private fun sanitizeKey(title: String, artist: String): String {
        val identity = title.trim().lowercase() + "\u0000" + artist.trim().lowercase()
        val digestBytes = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8))
        val hex = CharArray(16)
        for (i in 0 until 8) {
            val v = digestBytes[i].toInt() and 0xFF
            hex[i * 2] = hexChars[v ushr 4]
            hex[i * 2 + 1] = hexChars[v and 0x0F]
        }
        val readable = sanitizeTrackSlug(title, artist)
        return "${readable}_${String(hex)}"
    }
}
