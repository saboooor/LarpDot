package ca.saboor.larpdot.visualizer

import java.security.MessageDigest

internal fun trackCacheId(title: String, artist: String): String {
    val identity = title.trim().lowercase() + "\u0000" + artist.trim().lowercase()
    return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8)).toHexString(0, 8)
}

private val nonSlugChars = Regex("[^a-z0-9_]")

// Keep the existing filenames for previously cached previews and their visualizer data.
internal fun previewTrackKey(title: String, artist: String): String {
    val readable = (title.trim().lowercase() + "_" + artist.trim().lowercase())
        .replace(nonSlugChars, "_")
        .take(64)
    return "${readable}_${trackCacheId(title, artist)}"
}
