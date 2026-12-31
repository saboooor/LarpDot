package ca.saboor.larpdot.ui.screens

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Full backups can hold many islands. Count decoded characters, including for providers
// that do not report a document size or supply the content through a pipe.
internal const val MAX_BACKUP_FILE_CHARS = 8 * 1024 * 1024

internal class ImportTooLarge : IOException()

// The default bufferedReader replaces malformed bytes, which could silently
// change a label or identifier in an otherwise valid document.
internal fun InputStream.readImportText(maxChars: Int): String =
    InputStreamReader(this, Charsets.UTF_8.newDecoder()).buffered().readImportText(maxChars)

internal fun Reader.readImportText(maxChars: Int): String {
    val chunk = CharArray(DEFAULT_BUFFER_SIZE)
    val text = StringBuilder()
    while (text.length < maxChars) {
        val count = read(chunk, 0, minOf(chunk.size, maxChars - text.length))
        if (count < 0) return text.toString()
        text.append(chunk, 0, count)
    }
    // A truncated prefix might itself be valid JSON.
    if (read() != -1) throw ImportTooLarge()
    return text.toString()
}

internal suspend fun <T> readImportDocument(
    context: Context,
    uri: Uri,
    maxChars: Int,
    decode: (String) -> T,
): Result<T?> = withContext(Dispatchers.IO) {
    runCatching {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readImportText(maxChars) }
        text?.let(decode)
    }
}
