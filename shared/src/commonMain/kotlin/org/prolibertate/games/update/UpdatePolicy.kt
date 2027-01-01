package org.prolibertate.games.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

/**
 * Which line of builds an install belongs to.
 *
 * This is a property of the build, never a preference. The two channels are
 * published by different workflows and have entirely separate version
 * sequences — a dev build's versionCode is its CI run number, a production
 * build's is its release run number, and the two are unrelated. There is no
 * meaning to be had from comparing across them, so nothing does.
 *
 * They also carry different applicationIds — a dev build installs as
 * `…games.dev` — so both can sit on one device, each updating itself down its
 * own line and leaving the other alone.
 */
enum class UpdateChannel(
    private val labelRes: StringKey,
    private val blurbRes: StringKey,
) {
    PRODUCTION(Str.update_channel_production, Str.update_channel_production_blurb),
    DEV(Str.update_channel_dev, Str.update_channel_dev_blurb);

    /** Shown to the user, in the selected language. */
    val label: String get() = AppText.get(labelRes)
    val blurb: String get() = AppText.get(blurbRes)
}

/** Marks a tag or a version name as belonging to the dev channel. */
const val DEV_SUFFIX = "-dev"

/** One published build, as read off a channel's `latest.json`. */
data class Release(
    val tag: String,
    val versionCode: Int,
    val apkUrl: String,
    val apkName: String,
    val channel: UpdateChannel,
    val sha256: String? = null,
)

@Serializable
data class LatestAsset(
    val name: String,
    val url: String,
    val permalink: String? = null,
    val sha256: String? = null,
)

@Serializable
data class LatestDesktopAssets(
    val linux: LatestAsset? = null,
    val windows: LatestAsset? = null,
)

@Serializable
data class LatestManifest(
    val tag: String,
    val apkName: String = "",
    val apkUrl: String = "",
    val channel: String? = null,
    val desktop: LatestDesktopAssets? = null,
)

enum class DesktopPlatform { LINUX, WINDOWS }

data class UpdateInstallOutcome(
    val message: String,
    val isError: Boolean = false,
)

interface AppUpdater {
    /** Whether this platform can check for and install a build itself; iOS cannot. */
    val supportsInAppUpdate: Boolean get() = true
    suspend fun check(): UpdateVerdict
    fun installedChannel(): UpdateChannel
    fun installedVersionCode(): Int
    fun installedVersionName(): String
    fun needsInstallPermission(): Boolean = false
    fun requestInstallPermission() = Unit
    suspend fun downloadAndInstall(release: Release): UpdateInstallOutcome
}

private val manifestJson = Json { ignoreUnknownKeys = true }

fun parseLatestManifest(rawJson: String): LatestManifest? =
    runCatching { manifestJson.decodeFromString<LatestManifest>(rawJson) }.getOrNull()

fun releaseForPlatform(manifest: LatestManifest, platform: DesktopPlatform?): Release? {
    val tag = manifest.tag.ifBlank { return null }
    val versionCode = versionCodeOfTag(tag) ?: return null
    val channel = channelOfTag(tag, prerelease = false)
    return when (platform) {
        null -> {
            val apkUrl = manifest.apkUrl.ifBlank { return null }
            Release(
                tag = tag,
                versionCode = versionCode,
                apkUrl = apkUrl,
                apkName = manifest.apkName,
                channel = channel,
            )
        }
        DesktopPlatform.LINUX -> {
            val asset = manifest.desktop?.linux ?: return null
            val url = asset.url.ifBlank { return null }
            Release(
                tag = tag,
                versionCode = versionCode,
                apkUrl = url,
                apkName = asset.name,
                channel = channel,
                sha256 = asset.sha256,
            )
        }
        DesktopPlatform.WINDOWS -> {
            val asset = manifest.desktop?.windows ?: return null
            val url = asset.url.ifBlank { return null }
            Release(
                tag = tag,
                versionCode = versionCode,
                apkUrl = url,
                apkName = asset.name,
                channel = channel,
                sha256 = asset.sha256,
            )
        }
    }
}

sealed interface UpdateVerdict {
    data class Install(val release: Release) : UpdateVerdict
    data object UpToDate : UpdateVerdict
    data class Refused(val reason: String) : UpdateVerdict
}

/**
 * The channel an installed build belongs to, read from its own version name.
 *
 * The build says what it is, so this cannot disagree with what is actually
 * running — which is the whole point of not storing it anywhere.
 */
fun channelOfVersionName(versionName: String): UpdateChannel =
    if (versionName.endsWith(DEV_SUFFIX)) UpdateChannel.DEV else UpdateChannel.PRODUCTION

/**
 * The channel a release belongs to.
 *
 * Two independent marks, and either is enough: the `-dev` suffix the workflow
 * puts on the tag, and GitHub's own prerelease flag. A release would have to
 * lose both to be mistaken for the other channel.
 */
fun channelOfTag(tag: String, prerelease: Boolean): UpdateChannel =
    if (tag.endsWith(DEV_SUFFIX) || prerelease) UpdateChannel.DEV else UpdateChannel.PRODUCTION

/**
 * The run number out of a `v<series>.<n>` tag, which is what a build's
 * versionCode is.
 *
 * Only the trailing number is read. The series is a name for people, and
 * bumping it must never make an older build look newer.
 */
fun versionCodeOfTag(tag: String): Int? =
    tag.substringAfterLast('.').removeSuffix(DEV_SUFFIX).toIntOrNull()

/**
 * The build a check on launch should interrupt somebody for, or null to say
 * nothing at all.
 *
 * Only an actual update is worth a word. Opening the app is not asking a
 * question, so a check that finds nothing — or that cannot reach the update server at all
 * — stays quiet; a device on a train would otherwise be told off for it every
 * single launch. The button in Settings *is* asking a question, and reports
 * every answer including those two.
 */
fun launchOffer(verdict: UpdateVerdict): Release? =
    (verdict as? UpdateVerdict.Install)?.release

/**
 * Whether [latest] should be offered to a build of [installedChannel] at
 * [installedVersionCode].
 *
 * **A build only ever updates within its own channel.** A dev install is
 * offered dev builds and a production install production ones; there is no
 * setting for this and no way to cross over, because crossing over is not an
 * upgrade — it is a different app with an unrelated version sequence, and
 * offering it as though it were newer is how a device ends up being handed a
 * build nobody meant it to have.
 *
 * The channel is checked here rather than trusted from the fetch, so a release
 * that does not belong to this build is refused whatever the endpoint returned.
 */
fun verdictFor(
    latest: Release?,
    installedChannel: UpdateChannel,
    installedVersionCode: Int,
): UpdateVerdict = when {
    latest == null ->
        UpdateVerdict.Refused(
            AppText.get(Str.update_refused_none_published, installedChannel.label.lowercase())
        )

    latest.channel != installedChannel ->
        UpdateVerdict.Refused(
            AppText.get(
                Str.update_refused_other_channel,
                latest.tag,
                latest.channel.label.lowercase(),
                installedChannel.label.lowercase(),
            )
        )

    latest.versionCode > installedVersionCode -> UpdateVerdict.Install(latest)

    else -> UpdateVerdict.UpToDate
}
