package org.prolibertate.games

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okio.Path
import okio.Path.Companion.toPath
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.i18n.LocalizedApp
import org.prolibertate.games.net.IosLanTransport
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.online.OnlineClient
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.settings.SettingsRepository
import org.prolibertate.games.settings.YahtzeeStatsRepository
import org.prolibertate.games.ui.AppEnv
import org.prolibertate.games.ui.AppRoot
import org.prolibertate.games.ui.IosShareHandler
import org.prolibertate.games.ui.iosShareHandler
import org.prolibertate.games.ui.audio.IosSoundPlayer
import org.prolibertate.games.ui.theme.ProLibertateTheme
import org.prolibertate.games.update.IosUpdater
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController

/**
 * The whole app as a UIKit view controller, for the SwiftUI shell in `iosApp/`
 * to show. Swift calls it as `MainViewControllerKt.MainViewController()`.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    val env = IosApp.env
    val settings by env.settingsRepository.settings.collectAsState(initial = null)
    settings?.let { loaded ->
        LocalizedApp(loaded.language) {
            ProLibertateTheme {
                AppRoot(env)
            }
        }
    }
}

/** Hands an incoming invite URL (`plg://join?...` or `plg-dev://join?...`) to the app. */
fun handleIncomingUrl(url: String): Boolean = IosApp.env.offerInvite(url)

/** Lets the Swift shell wire up `UIActivityViewController` for native iOS sharing. */
fun registerShareHandler(handler: IosShareHandler) {
    iosShareHandler = handler
}

/**
 * One environment for the life of the process. DataStore allows a single
 * instance per file, so a second view controller must not build its own.
 */
private object IosApp {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val env: AppEnv by lazy { buildAppEnv() }

    private fun buildAppEnv(): AppEnv {
        val dataDir = applicationSupportDirectory()
        val dsDir = dataDir / "datastore"
        val peerId = loadOrCreatePeerId()
        val scoreLan = IosLanTransport()
        val settingsRepo = SettingsRepository(createDataStore(dsDir / "settings.preferences_pb"))
        var cachedServerUrl = ""
        var cachedAuthToken = ""
        scope.launch {
            settingsRepo.settings.collect { s ->
                cachedServerUrl = s.onlineServerUrl
                cachedAuthToken = s.onlineAuthToken
            }
        }
        val onlineClient = OnlineClient(
            baseUrlProvider = { cachedServerUrl },
            tokenProvider = { cachedAuthToken },
        )
        return AppEnv(
            settingsRepository = settingsRepo,
            updater = IosUpdater(),
            lobby = LobbyController(IosLanTransport(), scope),
            scorekeeper = ScorekeeperRepository(createDataStore(dsDir / "scorekeeper.preferences_pb")),
            scoreSession = ScorekeeperSession(
                transport = scoreLan,
                endpoint = scoreLan.endpoint,
                scope = scope,
                deviceId = peerId,
            ),
            peerId = peerId,
            saves = SavedGameStore(dataDir / "saved-games"),
            yahtzeeStats = YahtzeeStatsRepository(createDataStore(dsDir / "yahtzee_stats.preferences_pb")),
            soundPlayer = IosSoundPlayer(),
            onlineClient = onlineClient,
        )
    }

    private fun createDataStore(file: Path): DataStore<Preferences> =
        PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { file })

    /** `Library/Application Support`, which iOS backs up and never clears. */
    private fun applicationSupportDirectory(): Path {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = NSApplicationSupportDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return (url?.path ?: NSTemporaryDirectory()).toPath()
    }

    private fun loadOrCreatePeerId(): String {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.stringForKey(PEER_ID_KEY)?.takeIf { it.isNotBlank() }?.let { return it }
        val created = NSUUID().UUIDString
        defaults.setObject(created, forKey = PEER_ID_KEY)
        return created
    }

    private const val PEER_ID_KEY = "peerId"
}
