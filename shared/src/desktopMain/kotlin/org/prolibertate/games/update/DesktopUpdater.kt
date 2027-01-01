package org.prolibertate.games.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.prolibertate.games.PlgBuildInfo
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str
import java.awt.Desktop
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Desktop over-the-air updater for Linux AppImage and Windows portable ZIP releases.
 *
 * Reads the channel's `latest.json` from [PlgBuildInfo.BASE_URL], selects the asset for the
 * current desktop OS, and either replaces a writable `$APPIMAGE` in place on Linux or downloads
 * the bundle into `~/Downloads`.
 */
class DesktopUpdater(
    private val platform: DesktopPlatform = detectPlatform(),
) : AppUpdater {

    override suspend fun check(): UpdateVerdict = withContext(Dispatchers.IO) {
        try {
            val channel = installedChannel()
            verdictFor(
                latest = fetchLatestRelease(channel),
                installedChannel = channel,
                installedVersionCode = installedVersionCode(),
            )
        } catch (e: Exception) {
            UpdateVerdict.Refused(e.message ?: AppText.get(Str.update_check_failed))
        }
    }

    private fun fetchLatestRelease(channel: UpdateChannel): Release? {
        val path = if (channel == UpdateChannel.DEV) "dev" else "prod"
        val raw = getText("${PlgBuildInfo.BASE_URL}/$path/latest.json") ?: return null
        val manifest = parseLatestManifest(raw) ?: return null
        return releaseForPlatform(manifest, platform)
    }

    private fun getText(url: String): String? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "ProLibertateGames-Updater")
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            if (connection.responseCode != 200) return null
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    override fun installedChannel(): UpdateChannel = channelOfVersionName(installedVersionName())

    override fun installedVersionCode(): Int = PlgBuildInfo.VERSION_CODE

    override fun installedVersionName(): String = PlgBuildInfo.VERSION_NAME

    override suspend fun downloadAndInstall(release: Release): UpdateInstallOutcome = withContext(Dispatchers.IO) {
        try {
            val appImagePath = if (platform == DesktopPlatform.LINUX) System.getenv("APPIMAGE") else null
            val appImageFile = appImagePath?.takeIf { it.isNotBlank() }?.let(::File)
            if (appImageFile != null && appImageFile.isFile && appImageFile.canWrite()) {
                val tmp = File(appImageFile.parentFile, "${appImageFile.name}.tmp")
                try {
                    downloadTo(release.apkUrl, tmp)
                    verifySha256(tmp, release.sha256)
                    tmp.setExecutable(true)
                    try {
                        Files.move(
                            tmp.toPath(),
                            appImageFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE,
                        )
                    } catch (_: Exception) {
                        Files.move(
                            tmp.toPath(),
                            appImageFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING,
                        )
                    }
                    return@withContext UpdateInstallOutcome(
                        "Updated to ${release.tag}. Restart the app to use the new version."
                    )
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }

            val downloadsDir = File(System.getProperty("user.home"), "Downloads").apply { mkdirs() }
            val fallbackName = if (platform == DesktopPlatform.WINDOWS) {
                "ProLibertateGames-${release.tag}-windows-x64.zip"
            } else {
                "ProLibertateGames-${release.tag}-linux-x86_64.AppImage"
            }
            val safeName = sanitizeDownloadName(release.apkName, fallbackName)
            val target = File(downloadsDir, safeName)
            val tmp = File(downloadsDir, "$safeName.part")
            try {
                downloadTo(release.apkUrl, tmp)
                verifySha256(tmp, release.sha256)
                if (platform == DesktopPlatform.LINUX) {
                    tmp.setExecutable(true)
                }
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                if (tmp.exists()) tmp.delete()
            }

            runCatching {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(downloadsDir)
                }
            }
            UpdateInstallOutcome("Downloaded ${target.name} to ${downloadsDir.absolutePath}.")
        } catch (e: Exception) {
            UpdateInstallOutcome(e.message ?: AppText.get(Str.update_download_failed), isError = true)
        }
    }

    private fun downloadTo(url: String, dest: File) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "ProLibertateGames-Updater")
            connectTimeout = 15_000
            readTimeout = 60_000
        }
        try {
            check(connection.responseCode in 200..299) {
                "HTTP ${connection.responseCode} downloading update."
            }
            connection.inputStream.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        fun detectPlatform(): DesktopPlatform {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            return if (os.contains("win")) DesktopPlatform.WINDOWS else DesktopPlatform.LINUX
        }

        internal fun sanitizeDownloadName(rawName: String, fallback: String): String {
            val base = rawName.trim().replace('\\', '/').substringAfterLast('/').trim()
            return if (base.isEmpty() || base == "." || base == "..") File(fallback).name else base
        }

        internal fun verifySha256(file: File, expectedHex: String?) {
            check(file.length() > 0L) { "Downloaded file was empty." }
            val expected = expectedHex?.trim()?.lowercase().orEmpty()
            check(expected.length == 64 && expected.all { it in '0'..'9' || it in 'a'..'f' }) {
                "Update manifest is missing a valid SHA-256 checksum; refusing to install."
            }
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            check(actual == expected) {
                "Downloaded update failed SHA-256 verification (expected $expected, got $actual)."
            }
        }
    }
}
