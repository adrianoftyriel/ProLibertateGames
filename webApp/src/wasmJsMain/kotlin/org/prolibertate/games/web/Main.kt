package org.prolibertate.games.web

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.prolibertate.games.game.engine.LocalStorageSavedGameBackend
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.i18n.LocalizedApp
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.WebUnavailableLanTransport
import org.prolibertate.games.net.online.OnlineClient
import org.prolibertate.games.net.online.parseOnlineRoomInput
import org.prolibertate.games.platform.LocalStorageKeyValueStore
import org.prolibertate.games.platform.currentTimeMillis
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.settings.SettingsRepository
import org.prolibertate.games.settings.YahtzeeStatsRepository
import org.prolibertate.games.ui.AppEnv
import org.prolibertate.games.ui.AppRoot
import org.prolibertate.games.ui.audio.WebSoundPlayer
import org.prolibertate.games.ui.theme.ProLibertateTheme
import org.prolibertate.games.update.WebUpdater

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val peerId = loadOrCreatePeerId()
    val lanStub = WebUnavailableLanTransport()

    val settingsRepo = SettingsRepository(LocalStorageKeyValueStore("settings"))
    // Web uses same-origin endpoints and HttpOnly session cookies automatically.
    val onlineClient = OnlineClient(
        baseUrlProvider = { "" },
        tokenProvider = { "" },
    )
    val initialRoom = parseOnlineRoomInput(window.location.href)

    val env = AppEnv(
        settingsRepository = settingsRepo,
        updater = WebUpdater(),
        lobby = LobbyController(lanStub, scope),
        scorekeeper = ScorekeeperRepository(LocalStorageKeyValueStore("scorekeeper")),
        scoreSession = ScorekeeperSession(
            transport = lanStub,
            endpoint = lanStub.endpoint,
            scope = scope,
            deviceId = peerId,
        ),
        peerId = peerId,
        saves = SavedGameStore(LocalStorageSavedGameBackend()),
        yahtzeeStats = YahtzeeStatsRepository(LocalStorageKeyValueStore("yahtzee_stats")),
        soundPlayer = WebSoundPlayer("/audio"),
        onlineClient = onlineClient,
        isWeb = true,
        initialOnlineRoom = initialRoom,
    )

    document.getElementById("loading")?.remove()

    ComposeViewport(document.body!!) {
        val settings by env.settingsRepository.settings.collectAsState(initial = null)
        settings?.let { loaded ->
            LocalizedApp(loaded.language) {
                ProLibertateTheme {
                    AppRoot(env)
                }
            }
        }
    }
}

private fun loadOrCreatePeerId(): String {
    val key = "plg:peer-id"
    val existing = runCatching { window.localStorage.getItem(key) }.getOrNull()?.takeIf { it.isNotBlank() }
    if (existing != null) return existing
    val created = "web-${currentTimeMillis()}-${(0..999999).random()}"
    runCatching { window.localStorage.setItem(key, created) }
    return created
}
