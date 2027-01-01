package org.prolibertate.games

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.lifecycleScope
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.i18n.LocalizedApp
import kotlinx.coroutines.launch
import org.prolibertate.games.net.LanTransport
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.online.OnlineClient
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.settings.SettingsRepository
import org.prolibertate.games.settings.YahtzeeStatsRepository
import org.prolibertate.games.ui.AppEnv
import org.prolibertate.games.ui.AppRoot
import org.prolibertate.games.ui.audio.AndroidSoundPlayer
import org.prolibertate.games.ui.theme.ProLibertateTheme
import org.prolibertate.games.update.Updater
import java.io.File
import java.util.UUID

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
private val Context.scorekeeperDataStore: DataStore<Preferences> by preferencesDataStore(name = "scorekeeper")
private val Context.yahtzeeStatsDataStore: DataStore<Preferences> by preferencesDataStore(name = "yahtzee_stats")

class MainActivity : ComponentActivity() {

    private lateinit var env: AppEnv

    @Volatile
    private var cachedServerUrl = ""

    @Volatile
    private var cachedAuthToken = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val peerId = stablePeerId()
        // Its own transport rather than the lobby's: both listen on the same
        // port, and a screen at a time is only ever using one of them.
        val scoreLan = LanTransport(applicationContext)

        val settingsRepo = SettingsRepository(applicationContext.settingsDataStore)
        lifecycleScope.launch {
            settingsRepo.settings.collect { s ->
                cachedServerUrl = s.onlineServerUrl
                cachedAuthToken = s.onlineAuthToken
            }
        }
        val onlineClient = OnlineClient(
            baseUrlProvider = { cachedServerUrl },
            tokenProvider = { cachedAuthToken },
        )

        env = AppEnv(
            settingsRepository = settingsRepo,
            updater = Updater(this),
            lobby = LobbyController(LanTransport(applicationContext), lifecycleScope),
            scorekeeper = ScorekeeperRepository(applicationContext.scorekeeperDataStore),
            scoreSession = ScorekeeperSession(
                transport = scoreLan,
                endpoint = scoreLan.endpoint,
                scope = lifecycleScope,
                deviceId = peerId,
            ),
            peerId = peerId,
            saves = SavedGameStore(File(filesDir, "saved-games")),
            yahtzeeStats = YahtzeeStatsRepository(applicationContext.yahtzeeStatsDataStore),
            soundPlayer = AndroidSoundPlayer(applicationContext),
            onlineClient = onlineClient,
        )

        handleInviteIntent(intent)

        setContent {
            // Nothing is drawn until the stored language is known, so the app
            // never flashes the wrong one; the window background (the splash
            // colour) shows for that instant.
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

    /**
     * Identifies this device to a host for the length of an install. ANDROID_ID
     * is per-app-signing-key and survives restarts, which is all a lobby needs
     * to tell two phones apart.
     */
    private fun stablePeerId(): String {
        val androidId = runCatching {
            AndroidSettings.Secure.getString(contentResolver, AndroidSettings.Secure.ANDROID_ID)
        }.getOrNull()
        return androidId ?: UUID.randomUUID().toString()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleInviteIntent(intent)
    }

    private fun handleInviteIntent(intent: Intent?) {
        val raw = intent?.dataString ?: return
        if (::env.isInitialized) {
            env.offerInvite(raw)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::env.isInitialized) {
            env.lobby.stop()
            env.scoreSession.stop()
            env.soundPlayer.release()
        }
    }
}
