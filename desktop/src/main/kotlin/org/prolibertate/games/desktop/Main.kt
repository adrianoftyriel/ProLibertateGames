package org.prolibertate.games.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.prolibertate.games.PlgBuildInfo
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.LocalizedApp
import org.prolibertate.games.i18n.BundledStrings
import org.prolibertate.games.net.DesktopLanTransport
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.online.OnlineClient
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.settings.AppLanguage
import org.prolibertate.games.settings.SettingsRepository
import org.prolibertate.games.settings.YahtzeeStatsRepository
import org.prolibertate.games.ui.AppEnv
import org.prolibertate.games.ui.AppRoot
import org.prolibertate.games.ui.DesktopBackDispatcher
import org.prolibertate.games.ui.DesktopLifecycleCallbacks
import org.prolibertate.games.ui.LocalDesktopBackDispatcher
import org.prolibertate.games.ui.LocalDesktopLifecycleCallbacks
import org.prolibertate.games.ui.audio.DesktopSoundPlayer
import org.prolibertate.games.ui.audio.NoOpSoundPlayer
import org.prolibertate.games.ui.theme.ProLibertateTheme
import org.prolibertate.games.update.DesktopUpdater
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.nio.file.Files
import java.util.UUID

fun main(args: Array<String>) {
    if ("--smoke-test" in args) {
        runSmokeTest()
        return
    }

    val dataDir = resolveDataDir()
    val peerId = loadOrCreatePeerId(dataDir)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val env = buildAppEnv(dataDir, peerId, scope, withAudio = true)
    args.firstOrNull { env.offerInvite(it) }

    application {
        val backDispatcher = remember { DesktopBackDispatcher() }
        val lifecycleCallbacks = remember { DesktopLifecycleCallbacks() }
        val windowIcon = remember { DesktopIconRenderer.createWindowIconPainter(PlgBuildInfo.DEV_BUILD) }

        val closeApp = {
            lifecycleCallbacks.notifyStop()
            env.lobby.stop()
            env.scoreSession.stop()
            env.soundPlayer.release()
            scope.cancel()
            exitApplication()
        }

        Window(
            onCloseRequest = closeApp,
            title = PlgBuildInfo.APP_NAME,
            icon = windowIcon,
            state = rememberWindowState(width = 1200.dp, height = 820.dp),
            onPreviewKeyEvent = { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                    backDispatcher.dispatch()
                } else {
                    false
                }
            },
        ) {
            remember(window) {
                val listener = object : WindowAdapter() {
                    override fun windowActivated(e: WindowEvent?) {
                        lifecycleCallbacks.notifyStart()
                    }
                }
                window.addWindowListener(listener)
                listener
            }

            val settings by env.settingsRepository.settings.collectAsState(initial = null)
            settings?.let { loaded ->
                CompositionLocalProvider(
                    LocalDesktopBackDispatcher provides backDispatcher,
                    LocalDesktopLifecycleCallbacks provides lifecycleCallbacks,
                ) {
                    LocalizedApp(loaded.language) {
                        ProLibertateTheme {
                            AppRoot(env)
                        }
                    }
                }
            }
        }
    }
}

private fun runSmokeTest() {
    val tempDir = Files.createTempDirectory("plg-smoke").toFile()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
        val shipped = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }
        shipped.forEach { lang -> BundledStrings.forLanguage(lang) }
        AppText.install(BundledStrings.forLanguage(AppLanguage.ENGLISH))

        val env = buildAppEnv(
            dataDir = tempDir,
            peerId = "smoke-test-peer",
            scope = scope,
            withAudio = false,
        )
        val channel = env.updater.installedChannel()
        val version = env.updater.installedVersionName()
        println("PLG smoke-test OK: ${PlgBuildInfo.APP_NAME} v$version ($channel), languages=${shipped.size}")

        env.lobby.stop()
        env.scoreSession.stop()
        env.soundPlayer.release()
    } finally {
        scope.cancel()
        tempDir.deleteRecursively()
    }
}

private fun buildAppEnv(
    dataDir: File,
    peerId: String,
    scope: CoroutineScope,
    withAudio: Boolean,
): AppEnv {
    val dsDir = File(dataDir, "datastore").apply { mkdirs() }
    val settingsDs = createDataStore(File(dsDir, "settings.preferences_pb"), scope)
    val scorekeeperDs = createDataStore(File(dsDir, "scorekeeper.preferences_pb"), scope)
    val yahtzeeStatsDs = createDataStore(File(dsDir, "yahtzee_stats.preferences_pb"), scope)
    val scoreLan = DesktopLanTransport()
    val settingsRepo = SettingsRepository(settingsDs)
    val saves = SavedGameStore(File(dataDir, "saved-games"))
    val mcpServer = if (withAudio) DesktopMcpServer(saves) else null
    var cachedServerUrl = ""
    var cachedAuthToken = ""
    scope.launch {
        settingsRepo.settings.collect { s ->
            cachedServerUrl = s.onlineServerUrl
            cachedAuthToken = s.onlineAuthToken
            mcpServer?.configure(
                enabled = s.mcpServerEnabled,
                port = s.mcpServerPort,
                token = s.mcpAuthToken,
            )
        }
    }
    if (mcpServer != null) {
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { mcpServer.stop() } })
    }
    val onlineClient = OnlineClient(
        baseUrlProvider = { cachedServerUrl },
        tokenProvider = { cachedAuthToken },
    )

    return AppEnv(
        settingsRepository = settingsRepo,
        updater = DesktopUpdater(),
        lobby = LobbyController(DesktopLanTransport(), scope),
        scorekeeper = ScorekeeperRepository(scorekeeperDs),
        scoreSession = ScorekeeperSession(
            transport = scoreLan,
            endpoint = scoreLan.endpoint,
            scope = scope,
            deviceId = peerId,
        ),
        peerId = peerId,
        saves = saves,
        yahtzeeStats = YahtzeeStatsRepository(yahtzeeStatsDs),
        soundPlayer = if (withAudio) DesktopSoundPlayer() else NoOpSoundPlayer,
        onlineClient = onlineClient,
        supportsLocalMcp = mcpServer != null,
        mcpTokenGenerator = { DesktopMcpServer.generateToken() },
        mcpServerStatus = mcpServer?.status ?: kotlinx.coroutines.flow.MutableStateFlow("Stopped"),
    )
}

private fun createDataStore(file: File, scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { file },
    )

private fun resolveDataDir(): File {
    val folderName = if (PlgBuildInfo.DEV_BUILD) "ProLibertateGames-dev" else "ProLibertateGames"
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val base = if (os.contains("win")) {
        System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), "AppData/Roaming")
    } else {
        System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".local/share")
    }
    return File(base, folderName).apply { mkdirs() }
}

private fun loadOrCreatePeerId(dataDir: File): String {
    val file = File(dataDir, "peer-id.txt")
    val existing = runCatching { if (file.isFile) file.readText().trim() else "" }.getOrDefault("")
    if (existing.isNotEmpty()) return existing
    val created = UUID.randomUUID().toString()
    runCatching { file.writeText(created) }
    return created
}
