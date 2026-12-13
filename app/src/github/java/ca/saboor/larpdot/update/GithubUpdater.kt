package ca.saboor.larpdot.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

private const val REPOSITORY_URL = "https://github.com/saboooor/LarpDot"
private const val LATEST_RELEASE_URL = "https://api.github.com/repos/saboooor/LarpDot/releases/latest"
private const val APK_NAME = "app-release.apk"
private const val METADATA_NAME = "update.json"
private val buildTag = Regex("build-[1-9][0-9]*")
private val sha256Digest = Regex("sha256:[0-9a-f]{64}")

class GithubUpdateFileProvider : FileProvider()

internal data class GithubRelease(
    val versionCode: Int,
    val apkUrl: String,
    val apkSize: Long,
    val apkDigest: String,
)

internal object GithubUpdater {
    suspend fun check(context: Context): GithubRelease? = withContext(Dispatchers.IO) {
        val release = readJson(LATEST_RELEASE_URL)
        val tag = release.getString("tag_name")
        if (!buildTag.matches(tag)) return@withContext null
        val tagVersion = tag.removePrefix("build-").toIntOrNull() ?: return@withContext null
        if (tagVersion <= installedVersion(context)) return@withContext null
        val assets = release.getJSONArray("assets")
        val uploaded = List(assets.length(), assets::getJSONObject)
            .filter { it.optString("state") == "uploaded" }
        val metadata = uploaded.firstOrNull { it.optString("name") == METADATA_NAME }
            ?: return@withContext null // Older GitHub releases predate in-app updates.
        val apk = uploaded.firstOrNull { it.optString("name") == APK_NAME }
            ?: return@withContext null

        val downloadBase = "$REPOSITORY_URL/releases/download/$tag"
        val metadataUrl = "$downloadBase/$METADATA_NAME"
        val apkUrl = "$downloadBase/$APK_NAME"
        check(metadata.getString("browser_download_url") == metadataUrl)
        check(apk.getString("browser_download_url") == apkUrl)

        val versionCode = readJson(metadataUrl).getInt("versionCode")
        check(tagVersion == versionCode)
        val digest = apk.getString("digest")
        val size = apk.getLong("size")
        check(sha256Digest.matches(digest) && size > 0L)
        GithubRelease(versionCode, apkUrl, size, digest.removePrefix("sha256:"))
    }

    suspend fun download(context: Context, release: GithubRelease): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "github-updates").apply { mkdirs() }
        val staged = File.createTempFile("download-", ".apk", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            read(release.apkUrl, "application/octet-stream") { input ->
                staged.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        written += count
                        check(written <= release.apkSize)
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(written == release.apkSize)
            check(digest.digest().joinToString("") { "%02x".format(it) } == release.apkDigest)

            @Suppress("DEPRECATION")
            val archive = context.packageManager.getPackageArchiveInfo(staged.absolutePath, 0)
            check(archive != null && archive.packageName == context.packageName)
            check(PackageInfoCompat.getLongVersionCode(archive) == release.versionCode.toLong())
            check(release.versionCode > installedVersion(context))
            ensureActive()
            File(directory, "update.apk").also { check(staged.renameTo(it)) }
        } finally {
            staged.delete()
        }
    }

    fun installIntent(context: Context, apk: File): Intent {
        check(apk.isFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Suppress("DEPRECATION")
    private fun installedVersion(context: Context): Long = PackageInfoCompat.getLongVersionCode(
        context.packageManager.getPackageInfo(context.packageName, 0),
    )

    private fun readJson(url: String): JSONObject = read(url, "application/vnd.github+json") { input ->
        JSONObject(input.bufferedReader().use { it.readText() })
    }

    private fun <T> read(url: String, accept: String, readBody: (InputStream) -> T): T {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept", accept)
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            return connection.inputStream.buffered().use(readBody)
        } finally {
            connection.disconnect()
        }
    }
}
