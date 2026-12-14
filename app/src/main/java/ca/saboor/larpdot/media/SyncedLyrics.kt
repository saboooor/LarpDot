package ca.saboor.larpdot.media

import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class LyricLine(val timeMs: Long, val text: String)

private val timestamp = Regex("""\[(\d{1,3}):([0-5]\d)(?:\.(\d{1,3}))?]""")
private val offsetTag = Regex("""^\[offset:\s*([+-]?\d{1,9})\s*]$""", RegexOption.IGNORE_CASE)

internal fun parseTimedLyrics(lrc: String): List<LyricLine> {
    val lines = mutableListOf<LyricLine>()
    var offset = 0L
    for (raw in lrc.lineSequence()) {
        val line = raw.trim()
        val offsetValue = offsetTag.matchEntire(line)?.groupValues?.get(1)
        if (offsetValue != null) {
            offset = offsetValue.toLong()
            continue
        }
        var end = 0
        val times = mutableListOf<Long>()
        while (true) {
            val stamp = timestamp.matchAt(line, end) ?: break
            val (_, minutes, seconds, fraction) = stamp.groupValues
            times.add(minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong())
            end = stamp.range.last + 1
        }
        val words = line.substring(end).trim()
        times.forEach { lines.add(LyricLine(it, words)) }
    }
    return lines.sortedBy { it.timeMs }.map { it.copy(timeMs = it.timeMs - offset) }
}

internal fun List<LyricLine>.lineAt(positionMs: Long): String? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].timeMs <= positionMs) low = mid + 1 else high = mid
    }
    return getOrNull(low - 1)?.text?.takeIf(String::isNotBlank)
}

internal data class LyricsTrack(val title: String, val artist: String, val album: String, val seconds: Long)

internal object SyncedLyrics {
    // Reopening the current song should not repeat the lookup. Nothing is written to disk.
    @Volatile private var last: Pair<LyricsTrack, List<LyricLine>>? = null
    @Volatile private var retryAfterMs = 0L

    suspend fun load(track: LyricsTrack): List<LyricLine> = withContext(Dispatchers.IO) {
        last?.takeIf { it.first == track }?.let { return@withContext it.second }
        if (SystemClock.elapsedRealtime() < retryAfterMs) return@withContext emptyList()
        val uri = Uri.parse("https://lrclib.net/api/get").buildUpon()
            .appendQueryParameter("track_name", track.title)
            .appendQueryParameter("artist_name", track.artist)
        if (track.album.isNotBlank()) uri.appendQueryParameter("album_name", track.album)
        if (track.seconds in 1..3600) uri.appendQueryParameter("duration", track.seconds.toString())
        val connection = URL(uri.toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 6000
            connection.setRequestProperty("User-Agent", "LarpDot/1.0 (https://larpdot.luminescent.dev)")
            val lines = when (connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { reader ->
                    parseTimedLyrics(JSONObject(reader.readText()).optString("syncedLyrics"))
                }
                404 -> emptyList()
                429 -> {
                    val seconds = connection.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L
                    retryAfterMs = SystemClock.elapsedRealtime() + seconds.coerceIn(1, Int.MAX_VALUE.toLong()) * 1000 + 1000
                    return@withContext emptyList()
                }
                else -> return@withContext emptyList()
            }
            last = track to lines
            lines
        } catch (_: IOException) {
            emptyList()
        } catch (_: JSONException) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }
}
