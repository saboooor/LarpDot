package ca.saboor.larpdot.media

import android.app.PendingIntent
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadata
import android.media.MediaRouter
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.scale
import ca.saboor.larpdot.notification.NotificationActivityState
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class MediaSessionAction(
    val id: String,
    val label: String,
    val active: Boolean = false,
    val iconName: String? = null,
    val iconResourceId: Int = 0,
    val iconPackageName: String? = null,
    val pendingIntent: PendingIntent? = null,
    val sessionToken: MediaSession.Token? = null,
)

data class UpNextTrackInfo(
    val queueId: Long = MediaSession.QueueItem.UNKNOWN_ID.toLong(),
    val title: String,
    val artist: String = "",
    val albumArt: Bitmap? = null,
    val artworkUri: Uri? = null,
)

data class AdjacentMediaSession(
    val sessionIndex: Int,
    val title: String = "",
    val artist: String = "",
    val albumArt: Bitmap? = null,
    val dominantColor: Color = DominantColorExtractor.defaultColors.primary,
    val packageName: String? = null,
    val appName: String? = null,
)

internal data class MusicSeekTarget(
    val token: MediaSession.Token,
    val mediaId: String?,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

data class MediaTrackInfo(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArt: Bitmap? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val canSetPlaybackSpeed: Boolean = false,
    val upNext: UpNextTrackInfo? = null,
    val activeSessionIndex: Int = 0,
    val sessionCount: Int = 1,
    val previousSession: AdjacentMediaSession? = null,
    val nextSession: AdjacentMediaSession? = null,
    val sessionSwitchDirection: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val artworkColors: ArtworkColors = DominantColorExtractor.defaultColors,
    val controller: MediaController? = null,
    val playerPackageName: String? = null,
    val appName: String? = null,
    val contentIntent: PendingIntent? = null,
    val sessionActions: List<MediaSessionAction> = emptyList(),
    val isRemotePlayback: Boolean = false,
    val remoteOutputName: String? = null,
    val mediaId: String? = null,
) {
    val dominantColor: Color get() = artworkColors.primary
    val hasMedia: Boolean get() = title.isNotBlank() || isPlaying || isBuffering
    internal val seekTarget: MusicSeekTarget?
        get() = if (controller != null && durationMs > 0L) {
            MusicSeekTarget(controller.sessionToken, mediaId, title, artist, durationMs)
        } else null
}

object MediaPlaybackState {
    private val INACTIVE_ICON_TOKENS = listOf("_off", "outline", "unselected")
    private val ACTIVE_ICON_TOKENS = listOf("_on", "favorited", "filled", "selected")
    private val INACTIVE_LABEL_TOKENS = listOf("add to", "turn on", "enable", "not favorite", "not favourite")
    private val ACTIVE_LABEL_TOKENS = listOf("remove from", "unlike", "turn off", "disable", "enabled", "active")

    private var applicationContext: Context? = null
    private var cachedPlayerResourcesPackage: String? = null
    private var cachedPlayerResources: Resources? = null
    private var isBlacklistObserverStarted = false

    fun isPackageBlacklisted(packageName: String?): Boolean =
        OverlayPreferences.isPackageBlacklisted(packageName)

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
        // Hydrate blacklist and pause-timeout flows once so callbacks stay lock/IO-free.
        OverlayPreferences.isAppBlacklistEnabled(applicationContext!!)
        OverlayPreferences.getMusicPauseTimeoutSeconds(applicationContext!!)
        if (!isBlacklistObserverStarted) {
            isBlacklistObserverStarted = true
            playbackScope.launch {
                combine(
                    OverlayPreferences.appBlacklistEnabledFlow,
                    OverlayPreferences.blacklistedPackagesFlow,
                ) { enabled, blacklisted ->
                    if (enabled) blacklisted else emptySet()
                }.collectLatest { blocked ->
                    if (blocked.isEmpty()) return@collectLatest
                    notificationControls.values.removeAll { it.packageName in blocked }
                    if (_currentTrack.value.playerPackageName in blocked ||
                        availableControllers.any { it.packageName in blocked }
                    ) {
                        // Rebuild the switcher and keep any other eligible player attached.
                        updateFromControllers(availableControllers)
                    }
                }
            }
        }
    }

    private fun inferActionActive(label: String, id: String = "", iconName: String? = null): Boolean {
        val icon = iconName.orEmpty().lowercase()
        if (INACTIVE_ICON_TOKENS.any { it in icon }) return false
        if (ACTIVE_ICON_TOKENS.any { it in icon }) return true

        val value = "$label $id".lowercase()
        return when {
            INACTIVE_LABEL_TOKENS.any { it in value } -> false
            ACTIVE_LABEL_TOKENS.any { it in value } -> true
            ("repeat one" in value || "repeat all" in value) -> true
            else -> false
        }
    }

    private val _currentTrack = MutableStateFlow(MediaTrackInfo())
    val currentTrack: StateFlow<MediaTrackInfo> = _currentTrack.asStateFlow()

    /** High-frequency playback position stream, decoupled from [currentTrack] to avoid recomposing the whole overlay 10x/sec. */
    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _isMusicActive = MutableStateFlow(false)
    val isMusicActive: StateFlow<Boolean> = _isMusicActive.asStateFlow()

    private val _isSongAnnouncementActive = MutableStateFlow(false)
    val isSongAnnouncementActive: StateFlow<Boolean> = _isSongAnnouncementActive.asStateFlow()
    private val songTimer = ca.saboor.larpdot.service.AnnouncementTimer()
    internal val songReading = songTimer.reading
    private var lastAnnouncedTrackKey: String = ""

    fun triggerSongAnnouncement(durationMs: Long = 3600L) {
        _isSongAnnouncementActive.value = true
        songTimer.start(playbackScope, durationMs) {
            _isSongAnnouncementActive.value = false
        }
    }

    fun dismissSongAnnouncement() {
        songTimer.cancel()
        _isSongAnnouncementActive.value = false
    }

    var lastPauseTime: Long = 0L
        private set

    private var musicGraceJob: Job? = null
    private var availableControllers: List<MediaController> = emptyList()
    private var switchableControllers: List<MediaController> = emptyList()
    private val previewCallbacks = mutableMapOf<MediaSession.Token, PreviewCallback>()
    private var preferredSessionToken: MediaSession.Token? = null
    private var lastManualSessionSwitchMs: Long = 0L
    private var lastSessionSwitchDirection: Int = 0
    private val sessionPreviewCache = HashMap<MediaSession.Token, Pair<Bitmap?, Color>>()
    private data class NotificationControls(
        val packageName: String,
        val sessionToken: MediaSession.Token?,
        val contentIntent: PendingIntent?,
        val actions: List<MediaSessionAction>,
    )

    // Android identifies replacements and removals by notification key, even when
    // a replacement changes its session or no longer contains media controls.
    private val notificationControls = linkedMapOf<String, NotificationControls>()
    private var activeController: MediaController? = null
    private var controllerCallback: MediaController.Callback? = null
    private var sessionMetadata: MediaMetadata? = null
    private var sessionPlaybackState: PlaybackState? = null
    private var hadActivePlayback = false
    private var sessionPlaybackInfo: MediaController.PlaybackInfo? = null
    private var sessionArtwork: Bitmap? = null

    internal val PLAYBACK_SPEED_STEPS = floatArrayOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    internal fun nextPlaybackSpeed(current: Float): Float {
        if (!current.isFinite() || current <= 0f) return 1.0f
        return PLAYBACK_SPEED_STEPS.firstOrNull { it > current + 0.01f } ?: PLAYBACK_SPEED_STEPS.first()
    }

    internal fun formatPlaybackSpeedLabel(speed: Float): String {
        val safe = if (speed.isFinite() && speed > 0f) speed else 1.0f
        val rounded = kotlin.math.round(safe * 100f) / 100f
        val text = when {
            kotlin.math.abs(rounded - kotlin.math.round(rounded)) < 0.005f -> kotlin.math.round(rounded).toInt().toString()
            kotlin.math.abs(rounded * 10f - kotlin.math.round(rounded * 10f)) < 0.05f ->
                String.format(java.util.Locale.US, "%.1f", rounded)
            else -> String.format(java.util.Locale.US, "%.2f", rounded)
        }
        return "${text}x"
    }

    internal data class RawQueueItem(
        val queueId: Long,
        val title: String?,
        val subtitle: String? = null,
        val descriptionText: String? = null,
        val mediaId: String? = null,
    )

    private val TRACK_WHITESPACE_REGEX = Regex("""\s+""")
    private val ARTIST_SEPARATOR_REGEX = Regex(
        """\s*(?:,|&|;|/|•|·|\||—|–|\s+-\s+|\s+(?:feat\.?|ft\.?|featuring|x)\s+)\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val YOUTUBE_TOPIC_SUFFIX_REGEX = Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE)

    private fun normalizeTrackField(raw: String?): String = raw
        ?.trim()
        ?.replace('’', '\'')
        ?.replace('‘', '\'')
        ?.replace('“', '"')
        ?.replace('”', '"')
        ?.replace('–', '-')
        ?.replace('—', '-')
        ?.replace(TRACK_WHITESPACE_REGEX, " ")
        ?.lowercase()
        .orEmpty()

    private fun normalizeArtistForMatch(raw: String?): String =
        normalizeTrackField(raw).replace(YOUTUBE_TOPIC_SUFFIX_REGEX, "").trim()

    private fun artistsLooselyMatch(artistA: String?, artistB: String?): Boolean {
        val normA = normalizeArtistForMatch(artistA)
        val normB = normalizeArtistForMatch(artistB)
        if (normA.isEmpty() || normB.isEmpty()) return true
        if (normA == normB) return true
        val tokensA = normA.split(ARTIST_SEPARATOR_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        val tokensB = normB.split(ARTIST_SEPARATOR_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        if (tokensA.isEmpty() || tokensB.isEmpty()) return true
        return tokensA.first() == tokensB.first() || tokensA.any { it in tokensB }
    }

    internal fun isSameTrackIdentity(
        titleA: String?,
        artistA: String?,
        titleB: String?,
        artistB: String?,
        mediaIdA: String? = null,
        mediaIdB: String? = null,
        albumB: String? = null,
        extraTextA: String? = null,
    ): Boolean {
        val cleanIdA = mediaIdA?.trim()?.takeIf { it.isNotEmpty() }
        val cleanIdB = mediaIdB?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanIdA != null && cleanIdB != null && cleanIdA == cleanIdB) return true

        val normTitleA = normalizeTrackField(titleA).takeIf { it.isNotEmpty() } ?: return false
        val normTitleB = normalizeTrackField(titleB).takeIf { it.isNotEmpty() } ?: return false
        if (normTitleA != normTitleB) return false
        if (artistsLooselyMatch(artistA, artistB)) return true
        if (!extraTextA.isNullOrBlank() && artistsLooselyMatch(extraTextA, artistB)) return true
        val normAlbumB = normalizeTrackField(albumB)
        if (normAlbumB.isNotEmpty()) {
            val normA = normalizeTrackField(artistA)
            val normExtraA = normalizeTrackField(extraTextA)
            if (normA == normAlbumB || normExtraA == normAlbumB) return true
        }
        return false
    }

    private val RawQueueItem.artist: String
        get() = subtitle?.trim()?.takeIf(String::isNotEmpty) ?: descriptionText?.trim().orEmpty()

    private fun hasDistinctMediaIds(items: List<RawQueueItem>): Boolean {
        var first: String? = null
        for (item in items) {
            val id = item.mediaId?.trim()?.takeIf(String::isNotEmpty) ?: continue
            if (first == null) first = id else if (first != id) return true
        }
        return false
    }

    private fun uniqueQueueIndex(items: List<RawQueueItem>, activeId: Long): Int {
        if (activeId == MediaSession.QueueItem.UNKNOWN_ID.toLong()) return -1
        var found = -1
        for ((index, item) in items.withIndex()) {
            if (item.queueId != activeId) continue
            if (found >= 0) return -1
            found = index
        }
        return found
    }

    internal fun resolveUpNextIndex(
        items: List<RawQueueItem>,
        activeQueueItemId: Long,
        currentTitle: String? = null,
        currentArtist: String? = null,
        currentMediaId: String? = null,
        currentAlbum: String? = null,
    ): Int? {
        if (items.isEmpty()) return null
        val normCurrentTitle = normalizeTrackField(currentTitle)
        val hasCurrentTitle = normCurrentTitle.isNotEmpty() && normCurrentTitle != "playing track"
        val trustMediaIds = hasDistinctMediaIds(items)
        val cleanCurrentMediaId = if (trustMediaIds) {
            currentMediaId?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val hasCurrentIdentity = hasCurrentTitle || cleanCurrentMediaId != null

        fun matchesCurrentStrict(index: Int): Boolean {
            val item = items.getOrNull(index) ?: return false
            return isSameTrackIdentity(
                titleA = item.title,
                artistA = item.artist,
                titleB = currentTitle,
                artistB = currentArtist,
                mediaIdA = if (trustMediaIds) item.mediaId else null,
                mediaIdB = cleanCurrentMediaId,
                albumB = currentAlbum,
                extraTextA = item.descriptionText,
            )
        }

        fun matchesCurrentTitleOnly(index: Int): Boolean {
            if (!hasCurrentTitle) return false
            val item = items.getOrNull(index) ?: return false
            return normalizeTrackField(item.title) == normCurrentTitle
        }

        fun matchesCurrentLoose(index: Int): Boolean =
            matchesCurrentStrict(index) || matchesCurrentTitleOnly(index)

        fun isSameQueueEntry(indexA: Int, indexB: Int): Boolean {
            val a = items.getOrNull(indexA) ?: return false
            val b = items.getOrNull(indexB) ?: return false
            return isSameTrackIdentity(
                titleA = a.title,
                artistA = a.artist,
                titleB = b.title,
                artistB = b.artist,
                mediaIdA = if (trustMediaIds) a.mediaId else null,
                mediaIdB = if (trustMediaIds) b.mediaId else null,
                extraTextA = a.descriptionText,
            )
        }

        val idIndex = uniqueQueueIndex(items, activeQueueItemId)

        // Metadata and playback state can arrive in either order. Walk out from the reported
        // slot, preferring the later entry on ties. Without a unique ID, search from the head.
        fun findClosestMatch(predicate: (Int) -> Boolean): Int? {
            val anchor = idIndex.coerceAtLeast(0)
            if (predicate(anchor)) return anchor
            for (distance in 1..maxOf(anchor, items.lastIndex - anchor)) {
                val after = anchor + distance
                if (after <= items.lastIndex && predicate(after)) return after
                val before = anchor - distance
                if (before >= 0 && predicate(before)) return before
            }
            return null
        }

        val resolvedActiveIndex = if (hasCurrentIdentity) {
            findClosestMatch(::matchesCurrentStrict)
                ?: (if (hasCurrentTitle) findClosestMatch(::matchesCurrentTitleOnly) else null)
                ?: idIndex
        } else idIndex
        if (resolvedActiveIndex < 0) return null

        // Advance past consecutive duplicates of the active slot or currently playing track
        // (e.g. Apple Music/Media3 transiently emitting [id=0: Current, id=1: Current, id=2: UpNext]).
        var nextIndex = resolvedActiveIndex + 1
        while (nextIndex in items.indices &&
            (isSameQueueEntry(resolvedActiveIndex, nextIndex) || (hasCurrentIdentity && matchesCurrentLoose(nextIndex)))
        ) {
            nextIndex++
        }
        return nextIndex.takeIf { it in items.indices }
    }

    internal fun extractUpNextQueueItem(
        items: List<RawQueueItem>,
        activeQueueItemId: Long,
        currentTitle: String? = null,
        currentArtist: String? = null,
        currentMediaId: String? = null,
        currentAlbum: String? = null,
    ): UpNextTrackInfo? {
        val nextIndex = resolveUpNextIndex(
            items = items,
            activeQueueItemId = activeQueueItemId,
            currentTitle = currentTitle,
            currentArtist = currentArtist,
            currentMediaId = currentMediaId,
            currentAlbum = currentAlbum,
        ) ?: return null
        val next = items.getOrNull(nextIndex) ?: return null
        val title = next.title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return UpNextTrackInfo(queueId = next.queueId, title = title, artist = next.artist)
    }

    private data class QueuePosition(
        val id: Long,
        val title: String?,
        val artist: String?,
        val mediaId: String?,
        val album: String?,
    )

    // A queue callback replaces the entire snapshot. Playback callbacks can reuse
    // the descriptions and the last lookup, including a missing next track.
    private class SessionQueue(queue: List<MediaSession.QueueItem>) {
        val items = queue.toList()
        val tracks = items.map { item ->
            val description = item.description
            RawQueueItem(
                queueId = item.queueId,
                title = description?.title?.toString(),
                subtitle = description?.subtitle?.toString(),
                descriptionText = description?.description?.toString(),
                mediaId = description?.mediaId,
            )
        }
        private var position: QueuePosition? = null
        private var nextIndex: Int? = null

        fun next(current: QueuePosition): Int? {
            if (position != current) {
                nextIndex = resolveUpNextIndex(
                    tracks, current.id, current.title, current.artist, current.mediaId, current.album,
                )
                position = current
            }
            return nextIndex
        }
    }

    private fun extractUpNext(
        controller: MediaController,
        activeQueueItemId: Long,
        previous: UpNextTrackInfo?,
        currentTitle: String?,
        currentArtist: String?,
        currentMediaId: String? = null,
        currentAlbum: String? = null,
        queueOverride: SessionQueue? = null,
        refreshQueue: Boolean = false,
    ): UpNextTrackInfo? {
        val cachedQueue = sessionQueue
        val shouldFetchLiveQueue = queueOverride == null && (
            refreshQueue ||
                cachedQueue?.items.isNullOrEmpty() ||
                (activeQueueItemId != MediaSession.QueueItem.UNKNOWN_ID.toLong() &&
                    cachedQueue.items.none { it.queueId == activeQueueItemId })
            )
        val queue = when {
            queueOverride != null -> queueOverride
            shouldFetchLiveQueue -> runCatching { controller.queue }.getOrNull()
                ?.let(::SessionQueue)?.also { sessionQueue = it }
                ?: cachedQueue
            else -> cachedQueue
        } ?: return null
        val nextIndex = queue.next(
            QueuePosition(activeQueueItemId, currentTitle, currentArtist, currentMediaId, currentAlbum),
        ) ?: return null
        val next = queue.tracks[nextIndex]
        val title = next.title?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val desc = queue.items[nextIndex].description ?: return null
        val uri = desc.iconUri
        val uriKey = uri?.toString()
        val cachedArt = uriKey?.let { key ->
            synchronized(upNextArtworkCache) { upNextArtworkCache.get(key)?.takeUnless(Bitmap::isRecycled) }
        }
        val matchingPrevious = previous?.takeIf {
            it.queueId == next.queueId && it.title == title && it.artworkUri == uri
        }
        val reusedArt = matchingPrevious?.albumArt?.takeUnless(Bitmap::isRecycled)
        val directArt = desc.iconBitmap?.takeUnless(Bitmap::isRecycled)
        val resolvedArt = directArt ?: cachedArt ?: reusedArt
        return UpNextTrackInfo(
            queueId = next.queueId,
            title = title,
            artist = next.artist,
            albumArt = resolvedArt,
            artworkUri = uri,
        )
    }

    private val upNextArtworkCache = LruCache<String, Bitmap>(16)
    private var upNextArtworkJob: Job? = null
    private var upNextArtworkRequest: UpNextTrackInfo? = null
    private var sessionQueue: SessionQueue? = null
    private var lastAdjacentPrevToken: MediaSession.Token? = null
    private var lastAdjacentNextToken: MediaSession.Token? = null

    private fun cancelUpNextArtworkLoad() {
        upNextArtworkJob?.cancel()
        upNextArtworkJob = null
        upNextArtworkRequest = null
    }

    private fun scheduleUpNextArtworkLoad(upNext: UpNextTrackInfo?) {
        val uri = upNext?.artworkUri
        val existingArt = upNext?.albumArt?.takeUnless(Bitmap::isRecycled)
        if (upNext == null || existingArt != null || uri == null) {
            cancelUpNextArtworkLoad()
            return
        }
        if (upNextArtworkRequest == upNext && upNextArtworkJob?.isActive == true) return
        val context = applicationContext ?: return
        val uriKey = uri.toString()
        val expectedQueueId = upNext.queueId
        val expectedTitle = upNext.title
        upNextArtworkJob?.cancel()
        upNextArtworkRequest = upNext
        upNextArtworkJob = playbackScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                loadUpNextArtworkBitmap(context, uri)
            } ?: return@launch
            synchronized(upNextArtworkCache) {
                upNextArtworkCache.put(uriKey, loaded)
            }
            val current = _currentTrack.value
            val currentUpNext = current.upNext
            if (currentUpNext != null &&
                currentUpNext.queueId == expectedQueueId &&
                currentUpNext.title == expectedTitle &&
                currentUpNext.artworkUri == uri &&
                currentUpNext.albumArt?.isRecycled != false
            ) {
                _currentTrack.value = current.copy(
                    upNext = currentUpNext.copy(albumArt = loaded),
                )
            }
        }
    }

    private const val UP_NEXT_ART_SIZE = 160
    private const val ARTWORK_HEADER_LIMIT = 1024 * 1024

    private fun loadUpNextArtworkBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        when (uri.scheme?.lowercase()) {
            "content", "file", "android.resource" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val size = upNextThumbnailSize(info.size.width, info.size.height)
                        decoder.setTargetSize(size.width, size.height)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    context.contentResolver.openInputStream(uri)?.use(::decodeUpNextThumbnail)
                }
            }
            "http", "https" -> {
                val connection = (URL(uri.toString()).openConnection() as? HttpURLConnection) ?: return@runCatching null
                connection.connectTimeout = 2_500
                connection.readTimeout = 2_500
                connection.instanceFollowRedirects = true
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    connection.inputStream.use(::decodeUpNextThumbnail)
                } finally {
                    connection.disconnect()
                }
            }
            else -> null
        }
    }.getOrNull()

    private fun upNextThumbnailSize(width: Int, height: Int): Size {
        val longest = maxOf(width, height).coerceAtLeast(UP_NEXT_ART_SIZE)
        fun side(pixels: Int) = (pixels.toLong() * UP_NEXT_ART_SIZE / longest).toInt().coerceAtLeast(1)
        return Size(side(width), side(height))
    }

    internal fun decodeUpNextThumbnail(input: InputStream): Bitmap? {
        // HTTP and content providers can be one-shot streams. Rewind the
        // header for the second pass without keeping the whole file in memory.
        val stream = input.buffered()
        stream.mark(ARTWORK_HEADER_LIMIT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(stream, null, options)
        val width = options.outWidth
        val height = options.outHeight
        if (width <= 0 || height <= 0) return null
        try {
            stream.reset()
        } catch (_: IOException) {
            // A header beyond the rewind limit cannot be safely replayed.
            return null
        }

        // Decode near the target size, then use the original aspect ratio
        // so rounding during sampling does not stretch narrow covers.
        val longest = maxOf(width, height)
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit(longest / UP_NEXT_ART_SIZE).coerceAtLeast(1)
        val bitmap = BitmapFactory.decodeStream(stream, null, options) ?: return null
        val size = upNextThumbnailSize(width, height)
        if (bitmap.width == size.width && bitmap.height == size.height) return bitmap
        return bitmap.scale(size.width, size.height)
    }

    private const val PENDING_ARTWORK_CLEAR_MS = 1_500L

    private val playbackScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressTickerJob: Job? = null
    private var artworkUpdateJob: Job? = null
    private var pendingArtworkClearJob: Job? = null
    private var lastArtworkCandidate: Bitmap? = null

    private fun resetArtworkUpdate() {
        artworkUpdateJob?.cancel()
        artworkUpdateJob = null
        pendingArtworkClearJob?.cancel()
        pendingArtworkClearJob = null
        lastArtworkCandidate = null
    }

    private fun schedulePendingArtworkClear(
        expectedTitle: String,
        expectedArtist: String,
        expectedPackage: String?,
    ) {
        pendingArtworkClearJob?.cancel()
        pendingArtworkClearJob = playbackScope.launch {
            delay(PENDING_ARTWORK_CLEAR_MS)
            val current = _currentTrack.value
            if (current.title == expectedTitle &&
                current.artist == expectedArtist &&
                current.playerPackageName == expectedPackage &&
                lastArtworkCandidate == null
            ) {
                _currentTrack.value = current.copy(
                    albumArt = null,
                    artworkColors = DominantColorExtractor.defaultColors,
                )
            }
        }
    }

    private fun updateArtwork(candidate: Bitmap?, forceColorUpdate: Boolean = false) {
        if (candidate == null || candidate.isRecycled) return
        pendingArtworkClearJob?.cancel()
        pendingArtworkClearJob = null
        if (!forceColorUpdate && candidate === lastArtworkCandidate) return
        lastArtworkCandidate = candidate
        artworkUpdateJob?.cancel()
        val displayedArtwork = _currentTrack.value.albumArt
        if (!forceColorUpdate && candidate === displayedArtwork) return

        artworkUpdateJob = playbackScope.launch {
            val colors = withContext(Dispatchers.Default) {
                // Media apps can send a fresh Bitmap containing the same cover on each update.
                if (!forceColorUpdate && displayedArtwork != null && !displayedArtwork.isRecycled && displayedArtwork.sameAs(candidate)) null
                else DominantColorExtractor.extractArtworkColors(candidate)
            } ?: return@launch
            activeController?.sessionToken?.let { token ->
                synchronized(sessionPreviewCache) {
                    sessionPreviewCache[token] = candidate to colors.primary
                }
            }
            _currentTrack.value = _currentTrack.value.copy(albumArt = candidate, artworkColors = colors)
        }
    }

    private fun buildAdjacentSession(controller: MediaController?, index: Int): AdjacentMediaSession? {
        controller ?: return null
        val metadata = runCatching { controller.metadata }.getOrNull()
        val fields = extractMetadataFields(metadata)
        val title = fields.title ?: return null
        val directArt = (
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.description?.iconBitmap
            )?.takeUnless(Bitmap::isRecycled)
        val cached = synchronized(sessionPreviewCache) { sessionPreviewCache[controller.sessionToken] }
        val artwork = directArt ?: cached?.first?.takeUnless(Bitmap::isRecycled)
        val color = cached?.second ?: DominantColorExtractor.defaultColors.primary
        return AdjacentMediaSession(
            sessionIndex = index,
            title = title,
            artist = fields.artist.orEmpty(),
            albumArt = artwork,
            dominantColor = color,
            packageName = controller.packageName,
            appName = resolveAppName(controller.packageName),
        )
    }

    // Android can replace metadata or destroy a paused session without changing
    // the list of active sessions. Watch even untitled players until they leave.
    private class PreviewCallback(val controller: MediaController) : MediaController.Callback() {
        private val token = controller.sessionToken
        var hasTrack = false
        var playingOrBuffering = false

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (previewCallbacks[token] !== this) return
            val active = state.isActivelyPlayingOrBuffering()
            if (active == playingOrBuffering) return
            playingOrBuffering = active
            if (!sessionPlaybackState.isActivelyPlayingOrBuffering()) {
                handlePlaybackChange(sessionPlaybackState)
            }
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (previewCallbacks[token] !== this) return
            hasTrack = metadata.trackTitle() != null
            synchronized(sessionPreviewCache) { sessionPreviewCache.remove(token) }
            if (lastAdjacentPrevToken == token) lastAdjacentPrevToken = null
            if (lastAdjacentNextToken == token) lastAdjacentNextToken = null
            // Changing a neighbor must not restart the selected player's pause timer.
            val active = activeController ?: return
            val current = _currentTrack.value
            val (index, previous, next) = resolveAdjacentSessions(active, current)
            _currentTrack.value = current.copy(
                activeSessionIndex = index, sessionCount = switchableControllers.size,
                previousSession = previous, nextSession = next,
            )
        }

        override fun onSessionDestroyed() {
            if (previewCallbacks[token] !== this) return
            removeSession(token)
        }
    }

    private fun removeSession(token: MediaSession.Token) {
        updateFromControllers(availableControllers.filterNot { it.sessionToken == token })
    }

    private fun syncPreviewCallbacks() {
        if (previewCallbacks.isEmpty() && availableControllers.size <= 1) return
        val selected = activeController?.sessionToken
        previewCallbacks.entries.removeAll { (token, callback) ->
            val remove = token == selected || availableControllers.none { it.sessionToken == token }
            if (remove) callback.controller.unregisterCallback(callback)
            remove
        }
        for (controller in availableControllers) {
            val token = controller.sessionToken
            if (token == selected || token in previewCallbacks) continue
            val callback = PreviewCallback(controller)
            previewCallbacks[token] = callback
            controller.registerCallback(callback)
            callback.hasTrack = controller.hasTrackForSwitching()
            callback.playingOrBuffering = controller.playbackState.isActivelyPlayingOrBuffering()
        }
    }

    private fun resolveAdjacentSessions(
        controller: MediaController, current: MediaTrackInfo,
    ): Triple<Int, AdjacentMediaSession?, AdjacentMediaSession?> {
        switchableControllers = availableControllers.filter {
            it.sessionToken == controller.sessionToken ||
                (previewCallbacks[it.sessionToken]?.hasTrack == true && !isPackageBlacklisted(it.packageName))
        }
        val activeSessionIndex = switchableControllers.indexOfFirst { it.sessionToken == controller.sessionToken }
            .coerceAtLeast(0)
        val prevController = switchableControllers.getOrNull(activeSessionIndex - 1)
        val prevToken = prevController?.sessionToken
        val previousSession = if (
            prevToken != null &&
            prevToken == lastAdjacentPrevToken &&
            current.previousSession?.sessionIndex == activeSessionIndex - 1
        ) {
            current.previousSession
        } else {
            lastAdjacentPrevToken = prevToken
            buildAdjacentSession(prevController, activeSessionIndex - 1)
        }

        val nextController = switchableControllers.getOrNull(activeSessionIndex + 1)
        val nextToken = nextController?.sessionToken
        val nextSession = if (
            nextToken != null &&
            nextToken == lastAdjacentNextToken &&
            current.nextSession?.sessionIndex == activeSessionIndex + 1
        ) {
            current.nextSession
        } else {
            lastAdjacentNextToken = nextToken
            buildAdjacentSession(nextController, activeSessionIndex + 1)
        }
        return Triple(activeSessionIndex, previousSession, nextSession)
    }

    private fun buildSessionActions(
        controller: MediaController,
        state: PlaybackState?,
        notificationActions: List<MediaSessionAction>,
    ): List<MediaSessionAction> {
        val customActions = state?.customActions.orEmpty()
        val playerResources = if (customActions.isNotEmpty()) getPlayerResources(controller.packageName) else null
        return buildList {
            customActions.forEach { action ->
                val label = action.name?.toString()?.takeIf { it.isNotBlank() } ?: action.action
                val iconName = runCatching {
                    action.icon.takeIf { it != 0 }?.let { icon ->
                        playerResources?.getResourceEntryName(icon)
                    }
                }.getOrNull()
                // Prefer the displayed label. Only use whole command names as a
                // fallback for opaque Media3 IDs, so "like" never matches "dislike".
                val notificationMatch = notificationActions.firstOrNull { it.label.equals(label, ignoreCase = true) }
                    ?: notificationActions.singleOrNull {
                        val id = action.action
                        val index = id.indexOf(it.label, ignoreCase = true)
                        index >= 0 && id.getOrNull(index - 1)?.isLetterOrDigit() != true &&
                            id.getOrNull(index + it.label.length)?.isLetterOrDigit() != true
                    }
                val displayLabel = notificationMatch?.label ?: label
                add(
                    MediaSessionAction(
                        id = action.action,
                        // Notification labels are intended for display and remain meaningful
                        // after Media3 replaces them with opaque legacy command identifiers.
                        label = displayLabel,
                        active = inferActionActive(displayLabel, action.action, iconName),
                        iconName = iconName,
                        iconResourceId = action.icon,
                        iconPackageName = controller.packageName,
                        pendingIntent = notificationMatch?.pendingIntent,
                        sessionToken = controller.sessionToken,
                    )
                )
            }
            notificationActions.forEach { notificationAction ->
                if (none { it.label.equals(notificationAction.label, ignoreCase = true) }) {
                    add(notificationAction)
                }
            }
        }.sortedByDescending { it.pendingIntent != null }
    }

    private fun PlaybackState?.isActivelyPlayingOrBuffering(): Boolean {
        val code = this?.state ?: return false
        return code == PlaybackState.STATE_PLAYING ||
            code == PlaybackState.STATE_BUFFERING ||
            code == PlaybackState.STATE_CONNECTING
    }

    private fun recentlySelected(token: MediaSession.Token): Boolean =
        preferredSessionToken == token && SystemClock.uptimeMillis() - lastManualSessionSwitchMs < 15_000L

    // A player can start or stop without a notification or a change to Android's session list.
    private fun handlePlaybackChange(state: PlaybackState?) {
        val selected = activeController ?: return
        if (!state.isActivelyPlayingOrBuffering() && !recentlySelected(selected.sessionToken)) {
            val playing = availableControllers.firstOrNull { previewCallbacks[it.sessionToken]?.playingOrBuffering == true }
            if (playing != null) {
                attachController(playing)
                return
            }
        }
        refreshFromController(state)
    }

    fun updateFromControllers(controllers: List<MediaController>?) {
        val filtered = controllers
            ?.filter { !isPackageBlacklisted(it.packageName) }
            ?.distinctBy { it.sessionToken }
            .orEmpty()
        availableControllers = filtered
        // Invalidate cached adjacent previews when the session list updates.
        lastAdjacentPrevToken = null
        lastAdjacentNextToken = null
        val validTokens = filtered.mapTo(HashSet()) { it.sessionToken }
        synchronized(sessionPreviewCache) {
            sessionPreviewCache.keys.retainAll(validTokens)
        }

        val preferred = preferredSessionToken?.let { token ->
            filtered.firstOrNull { it.sessionToken == token }
        }
        if (preferred == null) {
            preferredSessionToken = null
        }
        val anyPlaying = filtered.firstOrNull { it.playbackState.isActivelyPlayingOrBuffering() }
        val chosenController = when {
            preferred != null && (recentlySelected(preferred.sessionToken) ||
                preferred.playbackState.isActivelyPlayingOrBuffering() || anyPlaying == null) -> preferred
            anyPlaying != null -> anyPlaying
            preferred != null -> preferred
            else -> filtered.firstOrNull()
        }

        if (chosenController != null) {
            attachController(chosenController)
        } else {
            // A notification can remain posted while its player temporarily leaves the list.
            clearPlayers()
        }
    }

    fun switchToSession(targetIndex: Int) {
        val sessions = switchableControllers
        val target = sessions.getOrNull(targetIndex) ?: return
        val currentIndex = sessions.indexOfFirst { it.sessionToken == activeController?.sessionToken }
        if (currentIndex < 0 || targetIndex == currentIndex) return
        if (!target.hasTrackForSwitching()) {
            previewCallbacks[target.sessionToken]?.hasTrack = false
            refreshFromController()
            return
        }
        activeController?.sessionToken?.let { token ->
            val currentTrack = _currentTrack.value
            synchronized(sessionPreviewCache) {
                sessionPreviewCache[token] = currentTrack.albumArt?.takeUnless(Bitmap::isRecycled) to currentTrack.dominantColor
            }
        }
        lastSessionSwitchDirection = if (targetIndex > currentIndex) 1 else -1
        lastManualSessionSwitchMs = SystemClock.uptimeMillis()
        preferredSessionToken = target.sessionToken
        attachController(target, userSwitched = true)
    }

    fun switchSession(delta: Int = 1) {
        val sessions = switchableControllers
        if (sessions.size <= 1) return
        val currentIndex = sessions.indexOfFirst { it.sessionToken == activeController?.sessionToken }
            .takeIf { it >= 0 } ?: 0
        val nextIndex = (currentIndex + delta).mod(sessions.size)
        switchToSession(nextIndex)
    }

    fun attachDirectController(controller: MediaController): Boolean {
        if (isPackageBlacklisted(controller.packageName)) return false
        val added = availableControllers.none { it.sessionToken == controller.sessionToken }
        if (added) {
            availableControllers = availableControllers + controller
        }
        val active = activeController
        if (active != null && active.sessionToken != controller.sessionToken &&
            (recentlySelected(active.sessionToken) || sessionPlaybackState.isActivelyPlayingOrBuffering() ||
                !controller.playbackState.isActivelyPlayingOrBuffering())
        ) {
            if (added) syncPreviewCallbacks()
            refreshFromController()
            return false
        }
        attachController(controller)
        return true
    }

    private fun attachController(controller: MediaController, userSwitched: Boolean = false) {
        if (isPackageBlacklisted(controller.packageName)) {
            return
        }
        if (availableControllers.none { it.sessionToken == controller.sessionToken }) {
            availableControllers = availableControllers + controller
        }
        if (activeController?.sessionToken != controller.sessionToken) {
            controllerCallback?.let { activeController?.unregisterCallback(it) }
            cancelUpNextArtworkLoad()
            resetArtworkUpdate()
            activeController = controller
            sessionPlaybackInfo = null
            sessionQueue = null
            sessionArtwork = null
            lastAdjacentPrevToken = null
            lastAdjacentNextToken = null

            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    if (controllerCallback !== this) return
                    sessionMetadata = metadata
                    refreshFromController()
                }

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (controllerCallback !== this) return
                    handlePlaybackChange(state)
                }

                override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
                    if (controllerCallback !== this) return
                    sessionPlaybackInfo = info
                    refreshFromController()
                }

                override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
                    if (controllerCallback !== this) return
                    val snapshot = queue?.let(::SessionQueue)
                    sessionQueue = snapshot
                    refreshFromController(queueOverride = snapshot)
                }

                override fun onSessionDestroyed() {
                    if (controllerCallback !== this) return
                    removeSession(controller.sessionToken)
                }

            }
            controllerCallback = callback
            controller.registerCallback(callback)
            // Subscribe before the initial reads so a change during handoff isn't lost.
            sessionMetadata = controller.metadata
        }
        syncPreviewCallbacks()
        refreshFromController(userSwitched = userSwitched)
    }

    private data class MetadataFields(
        val title: String?,
        val artist: String?,
        val album: String?,
        val mediaId: String? = null,
    )

    private fun MediaMetadata?.trackTitle(): String? =
        this?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: this?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }

    private fun MediaController.hasTrackForSwitching(): Boolean =
        !isPackageBlacklisted(packageName) && runCatching { metadata.trackTitle() != null }.getOrDefault(false)

    private fun extractMetadataFields(metadata: MediaMetadata?): MetadataFields = MetadataFields(
        title = metadata.trackTitle(),
        artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() },
        album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
        mediaId = metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.takeIf { it.isNotBlank() },
    )

    private fun getPlayerResources(packageName: String): Resources? {
        if (cachedPlayerResourcesPackage == packageName) return cachedPlayerResources
        val res = runCatching { applicationContext?.packageManager?.getResourcesForApplication(packageName) }.getOrNull()
        cachedPlayerResourcesPackage = packageName
        cachedPlayerResources = res
        return res
    }

    private fun resolveArtworkTransition(
        previous: MediaTrackInfo,
        candidate: Bitmap?,
        sameTrack: Boolean,
        samePlayer: Boolean,
    ): Triple<Bitmap?, Bitmap?, ArtworkColors> {
        val immediate = candidate?.takeUnless(Bitmap::isRecycled)
        val retained = previous.albumArt?.takeIf { !it.isRecycled && (sameTrack || samePlayer) }
        val nextArtwork = if (sameTrack) retained ?: immediate else immediate ?: retained
        val nextColors = if (sameTrack || (samePlayer && nextArtwork != null)) {
            previous.artworkColors
        } else {
            DominantColorExtractor.defaultColors
        }
        return Triple(immediate, nextArtwork, nextColors)
    }

    private fun applyArtworkTransition(
        immediateArtwork: Bitmap?,
        nextArtwork: Bitmap?,
        sameTrack: Boolean,
        title: String,
        artist: String,
        packageName: String?,
    ) {
        if (immediateArtwork != null) {
            updateArtwork(immediateArtwork, forceColorUpdate = !sameTrack)
        } else if (!sameTrack && nextArtwork != null) {
            schedulePendingArtworkClear(title, artist, packageName)
        }
    }

    private fun refreshFromController(
        state: PlaybackState? = activeController?.playbackState,
        userSwitched: Boolean = false,
        queueOverride: SessionQueue? = null,
    ) {
        val controller = activeController ?: return
        if (isPackageBlacklisted(controller.packageName)) {
            updateFromControllers(availableControllers)
            return
        }
        val metadata = sessionMetadata
        sessionPlaybackState = state

        val current = _currentTrack.value
        val fields = extractMetadataFields(metadata)
        val rawArtwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.description?.iconBitmap
        val samePlayer = controller.packageName == current.playerPackageName
        val canReuseMetadata = samePlayer && (current.controller == null || current.controller === controller)

        // Players may publish partial metadata. A new ID or title ends the previous
        // item's fallbacks, even when the same controller stays attached.
        val sameId = fields.mediaId != null && fields.mediaId == current.mediaId
        val sameItem = canReuseMetadata && (fields.mediaId == null || current.mediaId == null || sameId)
        val title = fields.title ?: current.title.takeIf { sameItem && it.isNotBlank() } ?: "Playing Track"
        val sameTitle = sameItem && title == current.title
        val artist = fields.artist ?: current.artist.takeIf { sameTitle && it.isNotBlank() } ?: "Media Player"
        val sameTrack = sameTitle && (sameId || artist == current.artist)
        val album = fields.album ?: current.album.takeIf { sameTrack }.orEmpty()
        val mediaId = fields.mediaId ?: current.mediaId.takeIf { sameTrack }
        if (!sameTrack) resetArtworkUpdate()
        if (rawArtwork != null || !sameTrack) sessionArtwork = rawArtwork
        val duration = metadata?.takeIf { it.containsKey(MediaMetadata.METADATA_KEY_DURATION) }
            ?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L)
            ?: current.durationMs.takeIf { sameTrack } ?: 0L
        val playbackStateCode = state?.state ?: PlaybackState.STATE_NONE
        val isPlaying = playbackStateCode == PlaybackState.STATE_PLAYING
        val isBuffering = playbackStateCode == PlaybackState.STATE_BUFFERING ||
            playbackStateCode == PlaybackState.STATE_CONNECTING
        val rawSpeed = state?.playbackSpeed ?: 1.0f
        val playbackSpeed = if (rawSpeed.isFinite() && rawSpeed > 0f) rawSpeed else 1.0f
        val canSetPlaybackSpeed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ((state?.actions ?: 0L) and PlaybackState.ACTION_SET_PLAYBACK_SPEED) != 0L
        val upNext = extractUpNext(
            controller = controller,
            activeQueueItemId = state?.activeQueueItemId ?: MediaSession.QueueItem.UNKNOWN_ID.toLong(),
            previous = current.upNext.takeIf { canReuseMetadata },
            currentTitle = title,
            currentArtist = artist,
            currentMediaId = mediaId,
            currentAlbum = album,
            queueOverride = queueOverride,
            refreshQueue = !sameTrack,
        )
        val (activeSessionIndex, previousSession, nextSession) = resolveAdjacentSessions(controller, current)
        val sessionCount = switchableControllers.size
        val controls = controlsFor(controller)
        val sessionActions = buildSessionActions(controller, state, controls?.actions.orEmpty())

        val calculatedPosition = state?.positionAt(SystemClock.elapsedRealtime(), duration) ?: 0L

        val resolvedAppName = if (samePlayer && !current.appName.isNullOrBlank()) {
            current.appName
        } else {
            resolveAppName(controller.packageName)
        }

        val trackKey = "${title}_${artist}".trim()
        val wasMusicActive = _isMusicActive.value
        val isNewTrack = trackKey != lastAnnouncedTrackKey || !wasMusicActive || !canReuseMetadata

        // The selected card may already be paused while a neighbor keeps the island active.
        // Start its timeout exactly once, when playback across all sessions stops.
        val wasPlaying = canReuseMetadata && hadActivePlayback
        if (!canReuseMetadata) {
            musicGraceJob?.cancel()
            musicGraceJob = null
            lastPauseTime = 0L
        }
        val anyOtherSessionPlaying = !isPlaying && !isBuffering && previewCallbacks.values.any { it.playingOrBuffering }
        hadActivePlayback = isPlaying || isBuffering || anyOtherSessionPlaying
        val graceDelayMs = resolvePauseGraceDelayMs(OverlayPreferences.musicPauseTimeoutSecondsFlow.value)
        val now = SystemClock.elapsedRealtime()
        when (
            resolveMusicActiveAction(
                isPlayingOrBuffering = isPlaying || isBuffering,
                anyOtherSessionPlaying = anyOtherSessionPlaying,
                wasPlaying = wasPlaying,
                userSwitched = userSwitched,
                title = title,
                graceDelayMs = graceDelayMs,
                lastPauseTimeMs = lastPauseTime,
                nowMs = now,
            )
        ) {
            MusicActiveAction.ACTIVATE -> {
                musicGraceJob?.cancel()
                musicGraceJob = null
                lastPauseTime = 0L
                _isMusicActive.value = true
                if (isPlaying && isNewTrack) {
                    lastAnnouncedTrackKey = trackKey
                    triggerSongAnnouncement()
                }
            }
            MusicActiveAction.START_PAUSE_GRACE -> {
                lastPauseTime = now
                _isMusicActive.value = true
                schedulePauseGrace(now)
            }
            MusicActiveAction.KEEP_ACTIVE -> {
                // A session can already be paused when attached with Always selected.
                if (musicGraceJob?.isActive != true) {
                    if (lastPauseTime == 0L) lastPauseTime = now
                    schedulePauseGrace(lastPauseTime)
                }
                _isMusicActive.value = true
            }
            MusicActiveAction.DEACTIVATE -> {
                musicGraceJob?.cancel()
                musicGraceJob = null
                _isMusicActive.value = false
            }
            MusicActiveAction.KEEP_EXISTING_GRACE -> Unit
        }

        // Retry unavailable info, then follow onAudioInfoChanged until switching players.
        if (sessionPlaybackInfo == null) {
            sessionPlaybackInfo = runCatching { controller.playbackInfo }.getOrNull()
        }
        val isRemotePlayback = sessionPlaybackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        val remoteOutputName = if (isRemotePlayback) resolveRemoteOutputName(applicationContext) else null
        val contentIntent = controls?.contentIntent

        val isIdenticalTrack = title == current.title &&
            mediaId == current.mediaId &&
            artist == current.artist &&
            album == current.album &&
            isPlaying == current.isPlaying &&
            isBuffering == current.isBuffering &&
            kotlin.math.abs(playbackSpeed - current.playbackSpeed) < 0.005f &&
            canSetPlaybackSpeed == current.canSetPlaybackSpeed &&
            upNext == current.upNext &&
            activeSessionIndex == current.activeSessionIndex &&
            sessionCount == current.sessionCount &&
            previousSession == current.previousSession &&
            nextSession == current.nextSession &&
            contentIntent == current.contentIntent &&
            duration == current.durationMs &&
            current.controller === controller &&
            sessionActions == current.sessionActions &&
            isRemotePlayback == current.isRemotePlayback &&
            remoteOutputName == current.remoteOutputName

        if (isIdenticalTrack && kotlin.math.abs(calculatedPosition - _positionMs.value) < 1000L) {
            _positionMs.value = calculatedPosition
            updateArtwork(sessionArtwork)
            checkTickerState(isPlaying && duration > 0L)
            return
        }

        val (immediateArtwork, nextArtwork, nextColors) = resolveArtworkTransition(
            previous = current,
            candidate = sessionArtwork,
            sameTrack = sameTrack,
            samePlayer = canReuseMetadata,
        )

        _positionMs.value = calculatedPosition
        _currentTrack.value = MediaTrackInfo(
            title = title,
            mediaId = mediaId,
            artist = artist,
            album = album,
            albumArt = nextArtwork,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            playbackSpeed = playbackSpeed,
            canSetPlaybackSpeed = canSetPlaybackSpeed,
            upNext = upNext,
            activeSessionIndex = activeSessionIndex,
            sessionCount = sessionCount,
            previousSession = previousSession,
            nextSession = nextSession,
            sessionSwitchDirection = lastSessionSwitchDirection,
            positionMs = calculatedPosition,
            durationMs = duration,
            artworkColors = nextColors,
            controller = controller,
            playerPackageName = controller.packageName,
            appName = resolvedAppName,
            contentIntent = contentIntent,
            sessionActions = sessionActions,
            isRemotePlayback = isRemotePlayback,
            remoteOutputName = remoteOutputName,
        )

        applyArtworkTransition(immediateArtwork, nextArtwork, sameTrack, title, artist, controller.packageName)
        scheduleUpNextArtworkLoad(upNext)
        checkTickerState(isPlaying && duration > 0L)
    }

    private fun resolveRemoteOutputName(context: Context?): String {
        val router = context?.getSystemService(Context.MEDIA_ROUTER_SERVICE) as? MediaRouter
        val routeName = runCatching {
            val selected = router?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)
            val defaultRoute = router?.defaultRoute
            if (selected != null && selected != defaultRoute) {
                selected.name?.toString()?.trim()?.takeIf {
                    it.isNotEmpty() &&
                        !it.equals("Phone", ignoreCase = true) &&
                        !it.equals("This phone", ignoreCase = true) &&
                        !it.equals(Build.MODEL, ignoreCase = true)
                }
            } else {
                null
            }
        }.getOrNull()
        return routeName ?: "Cast device"
    }

    fun updateNotificationMetadata(
        title: String?,
        artist: String?,
        artwork: Bitmap?,
        packageName: String? = null,
        appName: String? = null,
        sessionToken: MediaSession.Token? = null,
    ) {
        val current = _currentTrack.value
        val controllerPackage = activeController?.packageName
        if (controllerPackage != null && packageName != null && packageName != controllerPackage) return
        val newPackage = packageName ?: current.playerPackageName
        if (isPackageBlacklisted(newPackage)) return
        if (sessionToken != null && sessionToken != activeController?.sessionToken) return
        if (sessionToken == null && availableControllers.count { it.packageName == newPackage } > 1) return

        val fields = extractMetadataFields(sessionMetadata)
        // Prefer controller metadata, then the latest notification for this player.
        val samePlayer = newPackage == current.playerPackageName
        val previous = current.takeIf { samePlayer } ?: MediaTrackInfo()
        val newTitle = fields.title ?: title?.takeIf { it.isNotBlank() } ?: previous.title
        val newArtist = fields.artist ?: artist?.takeIf { it.isNotBlank() }
            ?: previous.artist.takeIf { newTitle == previous.title }.orEmpty()
        val resolvedAppName = appName ?: previous.appName
        val sameTrack = samePlayer && newTitle == current.title && newArtist == current.artist
        val newAlbum = fields.album ?: previous.album.takeIf { sameTrack }.orEmpty()
        val candidate = sessionArtwork ?: artwork
        if (newTitle == current.title &&
            newArtist == current.artist &&
            newAlbum == current.album &&
            samePlayer &&
            resolvedAppName == current.appName
        ) {
            updateArtwork(candidate)
            return
        }

        if (!sameTrack) resetArtworkUpdate()
        if (!samePlayer) _positionMs.value = 0L
        val (immediateCandidate, nextArtwork, nextColors) = resolveArtworkTransition(
            previous = previous,
            candidate = candidate,
            sameTrack = sameTrack,
            samePlayer = samePlayer,
        )
        val nextUpNext = if (!sameTrack) {
            val controller = activeController
            if (controller != null && controller.packageName == newPackage) {
                extractUpNext(
                    controller = controller,
                    activeQueueItemId = controller.playbackState?.activeQueueItemId
                        ?: MediaSession.QueueItem.UNKNOWN_ID.toLong(),
                    previous = previous.upNext,
                    currentTitle = newTitle,
                    currentArtist = newArtist,
                    currentMediaId = fields.mediaId,
                    currentAlbum = newAlbum,
                    refreshQueue = true,
                )
            } else {
                previous.upNext?.takeUnless { up ->
                    isSameTrackIdentity(up.title, up.artist, newTitle, newArtist)
                }
            }
        } else {
            previous.upNext
        }
        _currentTrack.value = previous.copy(
            title = newTitle,
            artist = newArtist,
            album = newAlbum,
            albumArt = nextArtwork,
            artworkColors = nextColors,
            upNext = nextUpNext,
            playerPackageName = newPackage,
            appName = resolvedAppName,
        )
        if (nextUpNext != previous.upNext) {
            scheduleUpNextArtworkLoad(nextUpNext)
        }
        applyArtworkTransition(immediateCandidate, nextArtwork, sameTrack, newTitle, newArtist, newPackage)

        val notifTrackKey = "${newTitle}_${newArtist}".trim()
        if (previous.isPlaying && notifTrackKey.isNotBlank() && notifTrackKey != lastAnnouncedTrackKey) {
            lastAnnouncedTrackKey = notifTrackKey
            triggerSongAnnouncement()
        }
    }

    private fun resolveAppName(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        val ctx = applicationContext ?: return null
        return NotificationActivityState.getOrLoadAppLabel(ctx, packageName).takeIf { it.isNotBlank() }
    }

    internal enum class MusicActiveAction {
        ACTIVATE,
        START_PAUSE_GRACE,
        KEEP_ACTIVE,
        KEEP_EXISTING_GRACE,
        DEACTIVATE,
    }

    internal fun resolveMusicActiveAction(
        isPlayingOrBuffering: Boolean,
        anyOtherSessionPlaying: Boolean,
        wasPlaying: Boolean,
        userSwitched: Boolean,
        title: String,
        graceDelayMs: Long?,
        lastPauseTimeMs: Long,
        nowMs: Long,
    ): MusicActiveAction = when {
        isPlayingOrBuffering || anyOtherSessionPlaying -> MusicActiveAction.ACTIVATE
        wasPlaying || userSwitched -> MusicActiveAction.START_PAUSE_GRACE
        graceDelayMs == null && title.isNotBlank() && title != "Playing Track" -> MusicActiveAction.KEEP_ACTIVE
        graceDelayMs != null && (lastPauseTimeMs == 0L || nowMs - lastPauseTimeMs >= graceDelayMs) -> MusicActiveAction.DEACTIVATE
        else -> MusicActiveAction.KEEP_EXISTING_GRACE
    }

    /** Returns the grace delay in ms after pausing, or null when set to keep visible until dismissed. */
    internal fun resolvePauseGraceDelayMs(timeoutSeconds: Int): Long? =
        if (timeoutSeconds <= 0) null else timeoutSeconds.toLong() * 1000L

    internal suspend fun awaitPauseTimeout(
        pausedAt: Long,
        timeoutSeconds: StateFlow<Int>,
        screenOn: StateFlow<Boolean>,
        elapsedRealtime: () -> Long,
    ) {
        while (true) {
            val seconds = timeoutSeconds.value
            val grace = resolvePauseGraceDelayMs(seconds)
            if (grace == null) {
                timeoutSeconds.first { it > 0 }
                continue
            }
            val wasOn = screenOn.value
            val remaining = grace - (elapsedRealtime() - pausedAt)
            if (remaining <= 0L) return
            // Coroutine timers pause in deep sleep. Recheck the original deadline on wake or edit.
            withTimeoutOrNull(remaining) {
                combine(timeoutSeconds, screenOn) { next, on -> next != seconds || on != wasOn }
                    .first { it }
            }
        }
    }

    private fun schedulePauseGrace(pausedAt: Long) {
        musicGraceJob?.cancel()
        musicGraceJob = playbackScope.launch {
            awaitPauseTimeout(
                pausedAt,
                OverlayPreferences.musicPauseTimeoutSecondsFlow,
                ScreenStateTracker.isScreenOn,
                SystemClock::elapsedRealtime,
            )
            val anyPlaying = _currentTrack.value.isPlaying ||
                availableControllers.any { it.playbackState.isActivelyPlayingOrBuffering() }
            if (!anyPlaying) {
                _isMusicActive.value = false
            }
        }
    }

    fun pause() {
        runCatching { activeController?.transportControls?.pause() }
    }

    fun togglePlayPause() {
        sendPlayPause()
    }

    /** Observe the same media session that received the command. Null means the player changed. */
    internal suspend fun togglePlayPauseAndAwait(): Boolean? {
        val (controller, play) = sendPlayPause() ?: return false
        repeat(20) {
            if (activeController?.sessionToken != controller.sessionToken) return null
            val state = runCatching { controller.playbackState?.state }.getOrNull()
            if (state == PlaybackState.STATE_PLAYING && play) return true
            if (!play && (state == PlaybackState.STATE_PAUSED || state == PlaybackState.STATE_STOPPED)) return true
            delay(100)
        }
        return false
    }

    private fun sendPlayPause(): Pair<MediaController, Boolean>? {
        val controller = activeController ?: return null
        return runCatching {
            val play = controller.playbackState?.state != PlaybackState.STATE_PLAYING
            if (play) controller.transportControls.play() else controller.transportControls.pause()
            controller to play
        }.getOrNull()
    }

    fun skipNext() {
        runCatching { activeController?.transportControls?.skipToNext() }
    }

    fun playUpNext() {
        val controller = activeController ?: return
        val targetQueueId = _currentTrack.value.upNext?.queueId
        val actions = controller.playbackState?.actions ?: 0L
        if (targetQueueId != null &&
            targetQueueId != MediaSession.QueueItem.UNKNOWN_ID.toLong() &&
            (actions and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0L
        ) {
            val jumped = runCatching { controller.transportControls.skipToQueueItem(targetQueueId) }
            if (jumped.isSuccess) return
        }
        skipNext()
    }

    fun skipPrevious() {
        runCatching { activeController?.transportControls?.skipToPrevious() }
    }

    internal fun computeSeekTarget(currentMs: Long, deltaMs: Long, durationMs: Long): Long {
        val safeCurrent = currentMs.coerceAtLeast(0L)
        val rawTarget = safeCurrent + deltaMs.coerceAtMost(Long.MAX_VALUE - safeCurrent)
        return if (durationMs > 0L) rawTarget.coerceIn(0L, durationMs) else rawTarget.coerceAtLeast(0L)
    }

    internal fun seekBy(target: MusicSeekTarget, deltaMs: Long) {
        seekTo(target, computeSeekTarget(_positionMs.value, deltaMs, target.durationMs))
    }

    internal fun seekTo(target: MusicSeekTarget, positionMs: Long) {
        // The player can change after touch-down, even before Compose sees the new track.
        val controller = activeController ?: return
        if (target != _currentTrack.value.seekTarget || target.token != controller.sessionToken) return
        val clamped = computeSeekTarget(positionMs, 0L, target.durationMs)
        if (runCatching { controller.transportControls.seekTo(clamped) }.isSuccess) {
            _positionMs.value = clamped
        }
    }

    fun cyclePlaybackSpeed() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val controller = activeController ?: return
        val current = _currentTrack.value
        if (!current.canSetPlaybackSpeed) return
        val nextSpeed = nextPlaybackSpeed(current.playbackSpeed)
        val sent = runCatching {
            controller.transportControls.setPlaybackSpeed(nextSpeed)
        }
        if (sent.isSuccess) {
            _currentTrack.value = current.copy(playbackSpeed = nextSpeed)
        }
    }

    fun performSessionAction(requestedAction: MediaSessionAction) {
        val current = _currentTrack.value
        val action = current.sessionActions.firstOrNull { it.copy(active = requestedAction.active) == requestedAction }
            ?: return
        // Only show feedback for a delivered command. A newer player update wins.
        fun showFeedback() {
            if (_currentTrack.value !== current) return
            _currentTrack.value = current.copy(
                sessionActions = current.sessionActions.map {
                    if (it == action) it.copy(active = !it.active) else it
                },
            )
        }

        action.pendingIntent?.let { intent ->
            try {
                intent.send()
                showFeedback()
                return
            } catch (_: PendingIntent.CanceledException) {
                // The notification may have just been replaced; try the live session below.
            }
        }
        val controller = activeController ?: return
        // Some players put required command arguments in the CustomAction itself. Sending only
        // the action string (with null extras) makes those buttons appear valid but do nothing.
        val publishedAction = controller.playbackState?.customActions
            ?.firstOrNull { it.action == action.id }
            ?: return
        // Use the object overload so Media3/compat sessions receive the complete platform action,
        // including the metadata used to reconstruct a session command.
        val sent = runCatching {
            controller.transportControls.sendCustomAction(publishedAction, publishedAction.extras)
        }
        if (sent.isFailure) return
        showFeedback()

        // Most sessions emit a playback-state callback after handling the command. Refresh as a
        // fallback as well so toggled labels/icons (Favorite -> Remove favorite, etc.) update.
        playbackScope.launch {
            delay(150L)
            if (activeController?.sessionToken == controller.sessionToken) refreshFromController()
        }
    }

    private fun controlsFor(controller: MediaController): NotificationControls? {
        val pkg = controller.packageName
        val posted = notificationControls.values
        posted.lastOrNull { it.packageName == pkg && it.sessionToken == controller.sessionToken }?.let { return it }
        val fallback = posted.lastOrNull { it.packageName == pkg && it.sessionToken == null } ?: return null
        return fallback.takeIf { availableControllers.count { it.packageName == pkg } == 1 }
    }

    internal fun updateNotificationControls(
        key: String,
        packageName: String,
        sessionToken: MediaSession.Token?,
        contentIntent: PendingIntent?,
        actions: List<Pair<String, PendingIntent>>,
    ) {
        if (isPackageBlacklisted(packageName)) return removeNotificationControls(key)
        val notificationActions = actions.mapIndexed { index, (label, intent) ->
            MediaSessionAction(
                id = "notification:$packageName:$index:$label",
                label = label,
                active = inferActionActive(label),
                pendingIntent = intent,
                sessionToken = sessionToken,
            )
        }
        changeNotificationControls {
            notificationControls.remove(key)
            notificationControls[key] = NotificationControls(packageName, sessionToken, contentIntent, notificationActions)
        }
    }

    internal fun removeNotificationControls(key: String) {
        if (key in notificationControls) changeNotificationControls { notificationControls.remove(key) }
    }

    private inline fun changeNotificationControls(change: () -> Unit) {
        val controller = activeController
        val previous = controller?.let(::controlsFor)
        change()
        if (controller == null) return
        val controls = controlsFor(controller)
        if (previous == controls) return
        val current = _currentTrack.value
        _currentTrack.value = current.copy(
            contentIntent = controls?.contentIntent,
            sessionActions = buildSessionActions(controller, sessionPlaybackState, controls?.actions.orEmpty()),
        )
    }

    private fun checkTickerState(shouldRun: Boolean) {
        if (shouldRun) {
            startProgressTicker()
        } else {
            progressTickerJob?.cancel()
            progressTickerJob = null
        }
    }

    private fun startProgressTicker() {
        if (progressTickerJob?.isActive == true) return
        progressTickerJob = playbackScope.launch {
            while (isActive) {
                // Suspend with zero wakeups while the display is off; snap position on wake.
                if (!ScreenStateTracker.isScreenOn.value) {
                    ScreenStateTracker.isScreenOn.first { it }
                }
                delay(100L)
                val current = _currentTrack.value
                if (!current.isPlaying || current.durationMs <= 0L) break

                val state = sessionPlaybackState ?: continue
                if (state.state == PlaybackState.STATE_PLAYING) {
                    _positionMs.value = state.positionAt(SystemClock.elapsedRealtime(), current.durationMs)
                }
            }
        }
    }

    private fun PlaybackState.positionAt(now: Long, durationMs: Long): Long {
        val elapsedMs = if (state == PlaybackState.STATE_PLAYING && lastPositionUpdateTime in 1..now) {
            now - lastPositionUpdateTime
        } else 0L
        return computePlaybackPosition(position, elapsedMs, playbackSpeed, durationMs)
    }

    internal fun computePlaybackPosition(positionMs: Long, elapsedMs: Long, speed: Float, durationMs: Long): Long {
        val end = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val position = positionMs.coerceIn(0L, end)
        val rate = speed.takeIf { it.isFinite() && it > 0f } ?: 1f
        val advance = (elapsedMs.coerceAtLeast(0L) * rate.toDouble()).toLong()
        return position + minOf(advance, end - position)
    }

    fun clear() {
        notificationControls.clear()
        clearPlayers()
    }

    private fun clearPlayers() {
        resetArtworkUpdate()
        dismissSongAnnouncement()
        lastAnnouncedTrackKey = ""
        musicGraceJob?.cancel()
        musicGraceJob = null
        _isMusicActive.value = false
        lastPauseTime = 0L
        progressTickerJob?.cancel()
        progressTickerJob = null
        cancelUpNextArtworkLoad()
        controllerCallback?.let { activeController?.unregisterCallback(it) }
        controllerCallback = null
        activeController = null
        availableControllers = emptyList()
        syncPreviewCallbacks()
        switchableControllers = emptyList()
        preferredSessionToken = null
        lastManualSessionSwitchMs = 0L
        lastSessionSwitchDirection = 0
        synchronized(sessionPreviewCache) { sessionPreviewCache.clear() }
        sessionMetadata = null
        sessionPlaybackState = null
        hadActivePlayback = false
        sessionPlaybackInfo = null
        sessionQueue = null
        sessionArtwork = null
        lastAdjacentPrevToken = null
        lastAdjacentNextToken = null
        _positionMs.value = 0L
        _currentTrack.value = MediaTrackInfo()
    }
}
