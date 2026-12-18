package org.prolibertate.games.update

import org.prolibertate.games.PlgBuildInfo

/**
 * iOS builds are unsigned `.ipa`s installed through a sideloading tool
 * (SideStore, AltStore, Sideloadly), which also does the updating; the app
 * only says which build it is.
 */
class IosUpdater : AppUpdater {

    override val supportsInAppUpdate: Boolean get() = false

    override suspend fun check(): UpdateVerdict = UpdateVerdict.UpToDate

    override fun installedChannel(): UpdateChannel = channelOfVersionName(installedVersionName())

    override fun installedVersionCode(): Int = PlgBuildInfo.VERSION_CODE

    override fun installedVersionName(): String = PlgBuildInfo.VERSION_NAME

    override suspend fun downloadAndInstall(release: Release): UpdateInstallOutcome =
        UpdateInstallOutcome(message = "", isError = true)
}
