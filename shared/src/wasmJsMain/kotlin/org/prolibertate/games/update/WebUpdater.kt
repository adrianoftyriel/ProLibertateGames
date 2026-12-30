package org.prolibertate.games.update

import org.prolibertate.games.PlgBuildInfo

/** The web app is always served fresh from the server, so in-app updates do not apply. */
class WebUpdater : AppUpdater {
    override val supportsInAppUpdate: Boolean = false

    override suspend fun check(): UpdateVerdict = UpdateVerdict.UpToDate

    override fun installedChannel(): UpdateChannel = channelOfVersionName(installedVersionName())

    override fun installedVersionCode(): Int = PlgBuildInfo.VERSION_CODE

    override fun installedVersionName(): String = PlgBuildInfo.VERSION_NAME

    override suspend fun downloadAndInstall(release: Release): UpdateInstallOutcome =
        UpdateInstallOutcome("Reload the page to get the latest web version.")
}
