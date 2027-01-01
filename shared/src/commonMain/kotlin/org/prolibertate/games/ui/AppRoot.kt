package org.prolibertate.games.ui

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.PlgBuildInfo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.prolibertate.games.i18n.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameMenu
import org.prolibertate.games.game.GameDescriptor
import org.prolibertate.games.game.engine.TableConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.prolibertate.games.net.Connection
import org.prolibertate.games.net.GameInvite
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.OnlineClient
import org.prolibertate.games.net.online.RoomKind
import org.prolibertate.games.net.parseGameInvite
import org.prolibertate.games.score.ScorekeeperRepository
import org.prolibertate.games.settings.Settings
import org.prolibertate.games.settings.SettingsRepository
import org.prolibertate.games.settings.YahtzeeStatsRepository
import org.prolibertate.games.ui.audio.LocalSoundPlayer
import org.prolibertate.games.ui.audio.NoOpSoundPlayer
import org.prolibertate.games.ui.audio.SoundPlayer
import org.prolibertate.games.ui.game.LocalCardSpeed
import org.prolibertate.games.ui.theme.LocalHighlightColor
import org.prolibertate.games.ui.theme.toColor
import org.prolibertate.games.ui.theme.celticFontFamily
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.TartanAccentBar
import org.prolibertate.games.ui.theme.iconRes
import org.prolibertate.games.update.AppUpdater
import org.prolibertate.games.update.UpdateChannel
import kotlinx.coroutines.withContext
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.platform.IoDispatcher

/** Everything the screens need, assembled once by the entry point. */
class AppEnv(
    val settingsRepository: SettingsRepository,
    val updater: AppUpdater,
    val lobby: LobbyController,
    val scorekeeper: ScorekeeperRepository,
    /** The shared score sheet, for the Scorekeeper to host or join. */
    val scoreSession: ScorekeeperSession,
    val peerId: String,
    /** Games in progress, kept between sessions. */
    val saves: SavedGameStore,
    val yahtzeeStats: YahtzeeStatsRepository,
    val soundPlayer: SoundPlayer = NoOpSoundPlayer,
    val onlineClient: OnlineClient = OnlineClient(baseUrlProvider = { "" }, tokenProvider = { "" }),
    val isWeb: Boolean = false,
    val initialOnlineRoom: Pair<RoomKind, String>? = null,
    val supportsLocalMcp: Boolean = false,
    val mcpTokenGenerator: () -> String = { "" },
    val mcpServerStatus: StateFlow<String> = MutableStateFlow(""),
) {
    /** Active WebSocket connection handed off from [OnlineRoomScreen] to [PlayScreen]. */
    var onlineConnection: Connection? = null

    /** Set while playing an online match so exiting a finished game returns to the room. */
    var onlineLastMatchFinished: Boolean = false

    private val _pendingInvite = MutableStateFlow<GameInvite?>(null)

    /** An incoming multiplayer game invite waiting to be opened by [AppRoot]. */
    val pendingInvite: StateFlow<GameInvite?> = _pendingInvite.asStateFlow()

    /** Parses a deep link, web invite URL, or invite message and queues it for [AppRoot]. */
    fun offerInvite(raw: String): Boolean {
        val parsed = parseGameInvite(raw) ?: return false
        _pendingInvite.value = parsed
        return true
    }

    fun consumePendingInvite() {
        _pendingInvite.value = null
    }
}

/**
 * Where the app currently is.
 *
 * A hand-rolled stack rather than the navigation library: there are six
 * destinations, two of which carry a live [TableConfig], and a typed sealed
 * class is both smaller and harder to get wrong than argument encoding.
 */
sealed interface Route {
    data object Menu : Route

    /** One section of the menu: its games, and any sub-section under it. */
    data class Section(val menu: GameMenu) : Route
    data object Settings : Route
    data object Scorekeeper : Route

    /** Every saved game, to carry on from or delete. */
    data object Resume : Route
    data object Online : Route
    data class OnlineRoom(val code: String) : Route
    data class OnlineScore(val code: String) : Route
    data class Setup(val gameId: String) : Route
    data class Lobby(
        val gameId: String,
        val optionsJson: String,
        val hosting: Boolean,
        val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
        val invite: GameInvite? = null,
    ) : Route
    data class Play(
        val gameId: String,
        val config: TableConfig,
        val hosting: Boolean,
        val localSeat: Int,
        /** A saved position to carry on from, as the game's rules encoded it; null deals a new game. */
        val resumeState: String? = null,
        /** Non-null when this match runs over the authoritative online server. */
        val onlineRoomCode: String? = null,
    ) : Route
}

@Composable
fun AppRoot(env: AppEnv) {
    val settings by env.settingsRepository.settings.collectAsState(initial = Settings())
    var stack by remember {
        val initial = env.initialOnlineRoom
        val routes = when (initial?.first) {
            RoomKind.GAME -> listOf(Route.Menu, Route.Online, Route.OnlineRoom(initial.second))
            RoomKind.SCOREKEEPER -> listOf(Route.Menu, Route.Online, Route.OnlineScore(initial.second))
            null -> listOf(Route.Menu)
        }
        mutableStateOf(routes)
    }

    // Read from the installed APK's own version name, so this follows the build
    // rather than the channel the user has selected for future updates.
    val showComingSoon = remember {
        env.updater.installedChannel() == UpdateChannel.DEV
    }

    val push: (Route) -> Unit = { route -> stack = stack + route }

    val pop: () -> Unit = {
        if (stack.size > 1) {
            val leaving = stack.last()
            // Leaving a lobby or a table tears the networking down with it.
            when (leaving) {
                is Route.Lobby -> env.lobby.stop()
                is Route.Play -> {
                    if (leaving.onlineRoomCode != null) {
                        runCatching { env.onlineConnection?.close() }
                        env.onlineConnection = null
                    } else {
                        env.lobby.stop()
                    }
                }
                else -> Unit
            }
            stack = stack.dropLast(1).let { remaining ->
                // Leaving a table must not land back in the lobby that started
                // it. A lobby starts advertising the moment it is drawn, so
                // ending a game would have put the player straight into another
                // one — which is no way to leave a game.
                if (leaving is Route.Play) {
                    if (leaving.onlineRoomCode != null && env.onlineLastMatchFinished) {
                        env.onlineLastMatchFinished = false
                        remaining
                    } else {
                        env.onlineLastMatchFinished = false
                        remaining.dropLastWhile { it is Route.Lobby || it is Route.OnlineRoom }
                    }
                } else {
                    remaining
                }
            }
        }
    }

    PlatformBackHandler(enabled = stack.size > 1) { pop() }

    var splashDone by remember { mutableStateOf(false) }
    var webUser by remember { mutableStateOf<AuthUser?>(null) }
    var webAuthChecking by remember { mutableStateOf(env.isWeb) }
    var webSetupRequired by remember { mutableStateOf(false) }
    var webAuthError by remember { mutableStateOf<String?>(null) }
    var webAuthRetryKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(env.isWeb, webAuthRetryKey) {
        if (!env.isWeb) return@LaunchedEffect
        webAuthChecking = true
        webAuthError = null
        runCatching {
            val st = env.onlineClient.authStatus()
            webSetupRequired = st.setupRequired
            webUser = st.user
        }.onFailure { err ->
            webAuthError = err.message ?: "Could not reach server."
            webUser = null
        }
        webAuthChecking = false
    }

    val pendingInvite by env.pendingInvite.collectAsState()
    var confirmLeaveForInvite by remember { mutableStateOf<GameInvite?>(null) }

    val openInvite: (GameInvite) -> Unit = { invite ->
        when (stack.lastOrNull()) {
            is Route.Lobby, is Route.Play -> env.lobby.stop()
            else -> Unit
        }
        stack = listOf(
            Route.Menu,
            Route.Lobby(
                gameId = invite.gameId.orEmpty(),
                optionsJson = "{}",
                hosting = false,
                invite = invite,
            ),
        )
    }

    LaunchedEffect(pendingInvite) {
        val invite = pendingInvite ?: return@LaunchedEffect
        if (stack.lastOrNull() is Route.Play) {
            confirmLeaveForInvite = invite
        } else {
            env.consumePendingInvite()
            openInvite(invite)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Card motion reads its speed from here rather than from a parameter.
        // Every card screen animates, most of them several layers deep, and the
        // alternative was passing one unchanging number down through all of it.
        val density = LocalDensity.current
        val scaledDensity = remember(density, settings.textScale) {
            Density(density.density, density.fontScale * settings.textScale)
        }
        LaunchedEffect(settings.soundEnabled) {
            env.soundPlayer.enabled = settings.soundEnabled
        }

        CompositionLocalProvider(
            LocalCardSpeed provides settings.animationSpeed,
            LocalDensity provides scaledDensity,
            LocalSoundPlayer provides env.soundPlayer,
            LocalHighlightColor provides settings.highlightColor.toColor(),
        ) {
            if (env.isWeb && webUser == null) {
                WebAuthGateScreen(
                    env = env,
                    loading = webAuthChecking,
                    setupRequired = webSetupRequired,
                    error = webAuthError,
                    onRetry = { webAuthRetryKey++ },
                    onSignedIn = { signedIn ->
                        webUser = signedIn
                        webAuthError = null
                    },
                    onError = { webAuthError = it },
                )
            } else {
                AppContent(
                    env = env,
                    settings = settings,
                    stack = stack,
                    showComingSoon = showComingSoon,
                    push = push,
                    pop = pop,
                    onSignedOut = {
                        if (env.isWeb) {
                            webUser = null
                            stack = listOf(Route.Menu)
                        }
                    },
                )
            }

            confirmLeaveForInvite?.let { invite ->
                val inviteLabel = invite.gameId?.let { GameCatalog.byId(it)?.title }
                    ?: invite.hostName?.takeIf { it.isNotBlank() }
                AlertDialog(
                    onDismissRequest = {
                        confirmLeaveForInvite = null
                        env.consumePendingInvite()
                    },
                    title = { Text(stringResource(Str.lobby_invite_confirm_title)) },
                    text = {
                        Text(
                            if (inviteLabel != null) {
                                stringResource(Str.lobby_invite_confirm_body_named, inviteLabel)
                            } else {
                                stringResource(Str.lobby_invite_confirm_body)
                            },
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmLeaveForInvite = null
                                env.consumePendingInvite()
                                openInvite(invite)
                            },
                        ) {
                            Text(stringResource(Str.lobby_invite_confirm_join))
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                confirmLeaveForInvite = null
                                env.consumePendingInvite()
                            },
                        ) {
                            Text(stringResource(Str.shell_keep_playing))
                        }
                    },
                )
            }
        }

        // Over the top, so the menu behind it is already composed when it fades.
        if (!splashDone) {
            SplashScreen(onFinished = { splashDone = true })
        }

        // Looks while the splash is up and waits until it has gone before
        // saying anything, so the check costs nothing in time and cannot
        // interrupt the opening of the app.
        LaunchUpdateCheck(env = env, visible = splashDone)
    }
}

/** The navigation stack proper, kept separate so the splash can sit over it. */
@Composable
private fun AppContent(
    env: AppEnv,
    settings: Settings,
    stack: List<Route>,
    showComingSoon: Boolean,
    push: (Route) -> Unit,
    pop: () -> Unit,
    onSignedOut: () -> Unit = {},
) {
    val hasSaved = savedGames(env, stack).isNotEmpty()
    AnimatedContent(
        targetState = stack.last(),
        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
        contentKey = { route ->
            when (route) {
                is Route.Menu -> "menu"
                is Route.Section -> "section:${route.menu}"
                is Route.Setup -> "setup:${route.gameId}"
                is Route.Lobby -> "lobby:${route.hosting}:${route.invite?.address.orEmpty()}:${route.invite?.port ?: 0}"
                is Route.Play -> "play:${route.gameId}"
                is Route.Resume -> "resume"
                is Route.Online -> "online"
                is Route.OnlineRoom -> "online-room:${route.code}"
                is Route.OnlineScore -> "online-score:${route.code}"
                is Route.Settings -> "settings"
                is Route.Scorekeeper -> "scorekeeper"
            }
        },
        label = "appRouteTransition",
    ) { route ->
        when (route) {
            is Route.Menu -> MainMenuScreen(
                // Dev builds show the games that are not finished yet; production
                // releases list only what can actually be played.
                showComingSoon = showComingSoon,
                hasSaved = hasSaved,
                onResume = { push(Route.Resume) },
                onPickSection = { push(Route.Section(it)) },
                onJoinGame = { push(Route.Lobby(gameId = "", optionsJson = "{}", hosting = false)) },
                onOnline = { push(Route.Online) },
                showLanJoin = !env.isWeb,
                isWeb = env.isWeb,
                onScorekeeper = { push(Route.Scorekeeper) },
                onSettings = { push(Route.Settings) },
            )

            is Route.Online -> OnlineHubScreen(
                env = env,
                settings = settings,
                onBack = pop,
                onOpenRoom = { code -> push(Route.OnlineRoom(code)) },
                onOpenScore = { code -> push(Route.OnlineScore(code)) },
                onSignedOut = onSignedOut,
            )

            is Route.OnlineRoom -> OnlineRoomScreen(
                env = env,
                settings = settings,
                roomCode = route.code,
                onBack = pop,
                onStartGame = { config, seat, conn, code ->
                    env.onlineConnection = conn
                    push(
                        Route.Play(
                            gameId = config.gameId,
                            config = config,
                            hosting = false,
                            localSeat = seat,
                            onlineRoomCode = code,
                        ),
                    )
                },
            )

            is Route.OnlineScore -> OnlineScoreScreen(
                env = env,
                settings = settings,
                roomCode = route.code,
                onBack = pop,
            )

            is Route.Section -> SectionScreen(
                menu = route.menu,
                showComingSoon = showComingSoon,
                onPickGame = { push(Route.Setup(it.id)) },
                onPickSection = { push(Route.Section(it)) },
                onBack = pop,
            )

            is Route.Resume -> {
                // Bumped when a game is deleted, so the list is read again.
                var deletions by remember(route) { mutableIntStateOf(0) }
                val saved by produceState(emptyList<SavedMatch>(), route, deletions) {
                    value = withContext(IoDispatcher) { env.saves.all() }
                }
                ResumeScreen(
                    saved = saved,
                    onResume = { match ->
                        push(Route.Play(match.gameId, match.config, true, match.localSeat, match.stateJson))
                    },
                    onDelete = { match ->
                        env.saves.clear(match.gameId)
                        deletions++
                    },
                    onBack = pop,
                )
            }

            is Route.Settings -> SettingsScreen(
                env = env,
                settings = settings,
                onBack = { pop() },
            )

            is Route.Scorekeeper -> ScorekeeperScreen(
                repository = env.scorekeeper,
                session = env.scoreSession,
                playerName = settings.displayName,
                keepScreenOn = settings.keepScreenOnInScorekeeper,
                onBack = { pop() },
            )

            is Route.Setup -> {
                // Bumped when the saved game is thrown away, so the banner goes with it.
                var discards by remember(route) { mutableIntStateOf(0) }
                val saved by produceState<SavedMatch?>(null, route, discards) {
                    value = withContext(IoDispatcher) { env.saves.load(route.gameId) }
                }
                GameSetupScreen(
                    descriptor = GameCatalog.byId(route.gameId)!!,
                    playerName = settings.displayName,
                    onBack = { pop() },
                    onPlayOffline = { config, seat -> push(Route.Play(route.gameId, config, true, seat)) },
                    onHostOnline = { optionsJson, aiDifficulty ->
                        push(Route.Lobby(route.gameId, optionsJson, hosting = true, aiDifficulty = aiDifficulty))
                    },
                    saved = saved,
                    onResume = { match ->
                        push(Route.Play(match.gameId, match.config, true, match.localSeat, match.stateJson))
                    },
                    onDiscardSaved = {
                        env.saves.clear(route.gameId)
                        discards++
                    },
                )
            }

            is Route.Lobby -> LobbyScreen(
                env = env,
                route = route,
                playerName = settings.displayName,
                onBack = { pop() },
                onStart = { config, hosting, seat ->
                    push(Route.Play(config.gameId, config, hosting, seat))
                },
            )

            is Route.Play -> PlayScreen(
                env = env,
                route = route,
                settings = settings,
                onExit = { pop() },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Main menu
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainMenuScreen(
    showComingSoon: Boolean,
    hasSaved: Boolean,
    onResume: () -> Unit,
    onPickSection: (GameMenu) -> Unit,
    onJoinGame: () -> Unit,
    onOnline: () -> Unit,
    showLanJoin: Boolean = true,
    isWeb: Boolean = false,
    onScorekeeper: () -> Unit,
    onSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    // The installed name rather than a literal, so a dev build says
                    // so in its own title bar as well as in the app drawer.
                    title = { Text(PlgBuildInfo.APP_NAME) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                    ),
                    actions = {
                        IconButton(onClick = onSettings) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_ui_settings),
                                contentDescription = stringResource(Str.common_settings),
                            )
                        }
                    },
                )
                TartanAccentBar()
            }
        }
    ) { padding ->
        // Only the top of the tree. Trick-taking is reached through Card Games,
        // which is where somebody looking for it would go.
        val sections = GameMenu.entries.filter {
            it.isTopLevel && GameCatalog.hasAnything(it, includeComingSoon = showComingSoon)
        }

        // One column, held in the middle. There are only ever a handful of
        // entries here now that the games themselves live a level down, and a
        // short list spread across a grid reads as a page half empty rather
        // than as a menu. Capped in width so it does not become a row of very
        // wide buttons on a tablet.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    Image(
                        painter = painterResource(Res.drawable.ic_crest_plg),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                    Column {
                        Text(
                            text = "Pro Libertate",
                            fontFamily = celticFontFamily(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(Str.shell_tagline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }

                // Games left half-played, above everything else: coming back to
                // the app is mostly coming back to one.
                if (hasSaved) {
                    PrimaryAction(
                        text = stringResource(Str.shell_resume_game),
                        iconRes = Res.drawable.ic_ui_play,
                        onClick = onResume,
                    )
                }

                sections.forEach { section ->
                    SectionTile(
                        menu = section,
                        count = countIn(section, showComingSoon),
                        onClick = { onPickSection(section) },
                    )
                }

                // Below the games, and full width like them, so the column
                // stays one column all the way down.
                OutlinedButton(
                    onClick = onOnline,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_sync),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Online Multiplayer")
                }
                if (showLanJoin) {
                    OutlinedButton(
                        onClick = onJoinGame,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_ui_wifi),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(Str.shell_join_nearby))
                    }
                }
                // Not a game, and deliberately not in the catalogue: it keeps
                // score for whatever is being played on the actual table.
                OutlinedButton(
                    onClick = onScorekeeper,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_scorepad),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(Str.shell_scorekeeper))
                }
                if (isWeb) {
                    WebAppMenuButtons()
                }
            }
        }
    }
}

/**
 * How many games a section offers, counting whatever is under it as well.
 *
 * A game in both a section and its sub-section is one game, not two, so this
 * counts a set rather than adding the lists together.
 */
private fun countIn(menu: GameMenu, showComingSoon: Boolean): Int =
    (GameCatalog.inMenu(menu, showComingSoon) +
        menu.children.flatMap { GameCatalog.inMenu(it, showComingSoon) })
        .toSet().size

/**
 * One section of the menu.
 *
 * Sub-sections come first and its own games after, so Card Games opens on
 * "Trick-taking" and then everything played with a pack — including the
 * trick-taking games themselves, which belong in both places and are listed in
 * both. A game reachable one way and not the other would just be a game
 * somebody could not find.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionScreen(
    menu: GameMenu,
    showComingSoon: Boolean,
    onPickGame: (GameDescriptor) -> Unit,
    onPickSection: (GameMenu) -> Unit,
    onBack: () -> Unit,
) {
    val children = menu.children.filter {
        GameCatalog.hasAnything(it, includeComingSoon = showComingSoon)
    }
    val games = GameCatalog.inMenu(menu, includeComingSoon = showComingSoon)

    ScreenScaffold(title = menu.label, onBack = onBack) { modifier ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 172.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = menu.blurb,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            items(children) { child ->
                SectionTile(
                    menu = child,
                    count = countIn(child, showComingSoon),
                    onClick = { onPickSection(child) },
                )
            }
            if (games.isNotEmpty() && children.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = stringResource(Str.shell_all_in_menu, menu.label.lowercase()),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
            }
            items(games) { game ->
                GameTile(
                    game = game,
                    playable = game.playableIn(devBuild = showComingSoon),
                    onClick = { onPickGame(game) },
                )
            }
        }
    }
}

/** A way into a section, rather than into a game. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionTile(menu: GameMenu, count: Int, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(
                iconRes = menu.iconRes(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 44.dp,
                iconSize = 24.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = menu.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = menu.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = pluralStringResource(Plr.shell_game_count, count, count),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Icon(
                painter = painterResource(Res.drawable.ic_ui_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameTile(game: GameDescriptor, playable: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = playable,
        colors = CardDefaults.cardColors(
            containerColor = if (playable) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surface
            },
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (playable) 0.7f else 0.35f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconBadge(
                    iconRes = game.iconRes(),
                    containerColor = if (playable) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (playable) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    size = 34.dp,
                    iconSize = 18.dp,
                )
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = game.blurb,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            val players = when {
                // A puzzle for one, rather than "1 players".
                game.maxPlayers == 1 -> stringResource(Str.shell_players_solo)
                game.minPlayers == game.maxPlayers ->
                    pluralStringResource(Plr.shell_players_exact, game.minPlayers, game.minPlayers)
                else -> stringResource(Str.shell_players_range, game.minPlayers, game.maxPlayers)
            }
            val badgeText = when {
                !playable -> stringResource(Str.shell_coming_soon)
                // Playable on this dev build only; production hides it.
                !game.available -> stringResource(Str.shell_preview_badge, players)
                else -> players
            }
            Box(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared chrome
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        // System bars alone leave the display cutout and rounded corners out, so a
        // landscape phone with a notch would cut off the first or last card of a hand.
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(Res.drawable.ic_ui_back),
                                contentDescription = stringResource(Str.common_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                    ),
                    actions = {
                        actions()
                        val snapshotAction = LocalDebugSnapshotAction.current
                        if (snapshotAction != null) {
                            IconButton(onClick = snapshotAction) {
                                Icon(
                                    painter = painterResource(Res.drawable.ic_ui_share),
                                    contentDescription = "Share game snapshot",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                )
                TartanAccentBar()
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopStart,
        ) {
            content(Modifier.fillMaxSize().padding(12.dp))
        }
    }
}

@Composable
fun PrimaryAction(
    text: String,
    enabled: Boolean = true,
    iconRes: DrawableResource? = null,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text)
    }
}

/**
 * The saved games, read off the main thread each time the menu is the screen
 * showing — which is when a game has just been left and its last position
 * written, so the list is not read until that has happened.
 */
@Composable
private fun savedGames(env: AppEnv, stack: List<Route>): List<SavedMatch> {
    val onMenu = stack.last() is Route.Menu
    val saved by produceState(emptyList<SavedMatch>(), onMenu, stack.size) {
        value = if (onMenu) withContext(IoDispatcher) { env.saves.all() } else emptyList()
    }
    return saved
}
