package org.prolibertate.games.update

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.prolibertate.games.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Over-the-air updates from the repository's releases.
 *
 * The channel is the Gitea instance this app ships from
 * (`git.wallacenet.ca`), not GitHub. Gitea's release API answers with the
 * same shape the updater reads — `tag_name`, `prerelease`, `draft`, and
 * assets carrying `browser_download_url` — so this is the same code the
 * upstream ran, pointed at `/api/v1/repos/...` routes instead of
 * `api.github.com`, with `limit` where GitHub says `per_page`.
 *
 * Release tags are v<series>.<n>, where **n is the stamped build number the
 * APK's versionCode was built from** (the CI run number plus the fixed
 * `plgVersionRunOffset` — see docs/CI.md), so comparing the two is enough to
 * tell whether a newer build exists.
 *
 * The repository and its releases are public: no token is embedded in the
 * app, and every download is anonymous by design. If the repo were ever made
 * private, every check would simply start failing rather than leaking
 * anything.
 *
 * `BuildConfig.OTA_ENABLED` is a kill switch, not a channel decision — it is
 * true in this build; setting it false makes every check report that and
 * fetch nothing.
 *
 * There is nothing to choose here. The channel comes from the running APK, so
 * a dev install looks only at dev builds and a production install only at
 * production ones — see [verdictFor], where that rule lives and is tested.
 */
class Updater(private val activity: Activity) {

    /**
     * Looks for a newer build of whatever is installed.
     *
     * Takes no channel: asking for one would be asking which line of builds
     * this phone is on, and the phone already knows.
     */
    suspend fun check(): UpdateVerdict = withContext(Dispatchers.IO) {
        if (!BuildConfig.OTA_ENABLED) {
            return@withContext UpdateVerdict.Refused(
                "In-app updates are not enabled for this build yet."
            )
        }
        try {
            val channel = installedChannel()
            verdictFor(
                latest = fetchLatestRelease(channel),
                installedChannel = channel,
                installedVersionCode = installedVersionCode(),
            )
        } catch (e: Exception) {
            UpdateVerdict.Refused(e.message ?: "Update check failed.")
        }
    }

    /**
     * Production reads the "latest release", which by definition skips
     * prereleases — Gitea implements it as the most recent non-prerelease,
     * non-draft release, so the rule holds on this instance too.
     *
     * Dev walks the release list for the newest prerelease, which is what the
     * CI pipeline publishes from the dev branch. The list is taken as the
     * highest versionCode among the dev releases rather than the first one
     * returned, so the answer does not depend on how the server chose to
     * order the page.
     */
    private fun fetchLatestRelease(channel: UpdateChannel): Release? = when (channel) {
        UpdateChannel.PRODUCTION ->
            getJsonObject("$API/releases/latest")
                ?.let { toRelease(it) }

        UpdateChannel.DEV ->
            getJsonArray("$API/releases?limit=30")
                ?.let { releases ->
                    (0 until releases.length())
                        .mapNotNull { toRelease(releases.getJSONObject(it)) }
                        .filter { it.channel == UpdateChannel.DEV }
                        .maxByOrNull { it.versionCode }
                }
    }

    private fun toRelease(json: JSONObject): Release? {
        val tag = json.optString("tag_name").ifBlank { return null }
        val versionCode = versionCodeOfTag(tag) ?: return null
        val channel = channelOfTag(tag, json.optBoolean("prerelease"))

        val assets = json.optJSONArray("assets") ?: return null
        val apks = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .filter { it.optString("name").endsWith(".apk") }

        // A production release may carry the same build twice: once named for
        // its version, and once under a fixed name so a permanent download link
        // exists. Pick the versioned one explicitly rather than whichever was
        // uploaded first, so what gets installed is traceable to its tag.
        val chosen = apks.firstOrNull { it.optString("name").contains(tag) }
            ?: apks.firstOrNull()
            ?: return null

        return Release(
            tag = tag,
            versionCode = versionCode,
            apkUrl = onReportedHost(chosen.getString("browser_download_url"), SERVER_HOST),
            apkName = chosen.optString("name"),
            channel = channel,
        )
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ProLibertateGames-Updater")
            connectTimeout = 15_000
            readTimeout = 15_000
        }

    private fun getJsonObject(url: String): JSONObject? {
        val connection = openConnection(url)
        try {
            if (connection.responseCode != 200) return null
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun getJsonArray(url: String): JSONArray? {
        val connection = openConnection(url)
        try {
            if (connection.responseCode != 200) return null
            return JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Read back from the installed APK's own version name. */
    fun installedChannel(): UpdateChannel = channelOfVersionName(installedVersionName())

    /** Downloads the APK and hands it to the system installer. */
    suspend fun downloadAndInstall(release: Release): String? = withContext(Dispatchers.IO) {
        try {
            val target = File(activity.cacheDir, "update.apk")
            URL(release.apkUrl).openStream().use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
            withContext(Dispatchers.Main) { launchInstaller(target) }
            null
        } catch (e: Exception) {
            e.message ?: "Download failed."
        }
    }

    /** API 26+ requires the user to allow installs from this app first. */
    fun needsInstallPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission() {
        runCatching {
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}"),
                )
            )
        }
    }

    private fun launchInstaller(apk: File) {
        if (activity.isFinishing) return
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activity.startActivity(intent) }
    }

    @Suppress("DEPRECATION")
    fun installedVersionCode(): Int =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionCode

    fun installedVersionName(): String =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "unknown"

    private companion object {
        /** The Gitea instance that publishes this app's releases. */
        const val SERVER = "https://git.wallacenet.ca"
        const val SERVER_HOST = "git.wallacenet.ca"
        const val OWNER = "devadmin"
        const val REPO = "ProLibertateGames"

        /** Release routes, Gitea's `/api/v1` spelling of GitHub's API. */
        const val API = "$SERVER/api/v1/repos/$OWNER/$REPO"
    }
}
