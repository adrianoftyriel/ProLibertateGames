package org.prolibertate.games.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameRegistry
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.net.Bye
import org.prolibertate.games.net.Connection
import org.prolibertate.games.net.LobbyUpdate
import org.prolibertate.games.net.Resync
import org.prolibertate.games.net.SheetEdit
import org.prolibertate.games.net.SheetState
import org.prolibertate.games.net.StartGame
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.RoomKind
import org.prolibertate.games.net.online.RoomStatus
import org.prolibertate.games.net.online.RoomSummary
import org.prolibertate.games.net.online.normalizeRoomCode
import org.prolibertate.games.net.online.parseOnlineRoomInput
import org.prolibertate.games.net.online.platformOriginUrl
import org.prolibertate.games.resources.Res
import org.prolibertate.games.resources.ic_ui_copy
import org.prolibertate.games.resources.ic_ui_delete
import org.prolibertate.games.resources.ic_ui_play
import org.prolibertate.games.resources.ic_ui_share
import org.prolibertate.games.score.AddPlayer
import org.prolibertate.games.score.AddRound
import org.prolibertate.games.score.EditRound
import org.prolibertate.games.score.ScoreSheet
import org.prolibertate.games.score.SheetOp
import org.prolibertate.games.score.SheetReplica
import org.prolibertate.games.settings.Settings

/** Online hub: server URL (native), invite-only sign-in, room creation, join by code, and active rooms. */
@Composable
fun OnlineHubScreen(
    env: AppEnv,
    settings: Settings,
    onBack: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onOpenScore: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var serverInput by remember(settings.onlineServerUrl) { mutableStateOf(settings.onlineServerUrl) }
    var user by remember { mutableStateOf<AuthUser?>(null) }
    var setupRequired by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var rooms by remember { mutableStateOf<List<RoomSummary>>(emptyList()) }

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var joinInput by remember { mutableStateOf("") }

    val playableGames = remember {
        GameCatalog.all.filter { it.available && GameRegistry.byId(it.id) != null && it.maxPlayers >= 2 }
    }
    var selectedGameId by remember { mutableStateOf(playableGames.firstOrNull()?.id ?: GameCatalog.CATAN) }
    var gamePickerOpen by remember { mutableStateOf(false) }
    var selectedDifficulty by remember { mutableStateOf(AiDifficulty.MEDIUM) }

    val refreshAll: () -> Unit = {
        if (env.onlineClient.isConfigured()) {
            scope.launch {
                loading = true
                error = null
                runCatching {
                    val st = env.onlineClient.authStatus()
                    setupRequired = st.setupRequired
                    user = st.user
                    rooms = if (st.user != null) env.onlineClient.listRooms() else emptyList()
                }.onFailure { err ->
                    error = err.message ?: "Could not reach server."
                    user = null
                    rooms = emptyList()
                }
                loading = false
            }
        }
    }

    LaunchedEffect(settings.onlineServerUrl, settings.onlineAuthToken) {
        refreshAll()
    }

    ScreenScaffold(title = "Online Multiplayer", onBack = onBack) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!env.isWeb) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Game Server", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = serverInput,
                            onValueChange = { serverInput = it },
                            label = { Text("Server URL") },
                            placeholder = { Text("https://games.example.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    env.settingsRepository.setOnlineServerUrl(serverInput)
                                    refreshAll()
                                }
                            },
                        ) { Text("Connect") }
                    }
                }
            }

            error?.let { msg ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

            if (env.onlineClient.isConfigured() && user == null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (setupRequired) "Server Setup Required" else "Sign In",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (setupRequired) {
                                "Open /admin in a browser on this server to create the first administrator account."
                            } else {
                                "Accounts are invite-only. Ask the server admin for an account or invite link."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = username.isNotBlank() && password.isNotBlank() && !loading,
                            onClick = {
                                scope.launch {
                                    loading = true
                                    error = null
                                    runCatching {
                                        val res = env.onlineClient.login(username, password)
                                        if (!env.isWeb && !res.token.isNullOrBlank()) {
                                            env.settingsRepository.setOnlineAuthToken(res.token)
                                        }
                                        user = res.user
                                        password = ""
                                        rooms = env.onlineClient.listRooms()
                                    }.onFailure { err ->
                                        error = err.message ?: "Sign-in failed."
                                    }
                                    loading = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Sign In") }
                    }
                }
            }

            user?.let { signedIn ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(signedIn.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("@${signedIn.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = refreshAll) { Text("Refresh") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        env.onlineClient.logout()
                                        if (!env.isWeb) env.settingsRepository.setOnlineAuthToken("")
                                        user = null
                                        rooms = emptyList()
                                    }
                                },
                            ) { Text("Sign out") }
                        }
                    }
                }

                // Join by room code or link
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Join a Room", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = joinInput,
                                onValueChange = { joinInput = it },
                                label = { Text("Room code or invite link") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                enabled = joinInput.isNotBlank(),
                                onClick = {
                                    val parsed = parseOnlineRoomInput(joinInput)
                                    if (parsed == null) {
                                        error = "Enter a valid room code or invite link."
                                        return@Button
                                    }
                                    val (kind, code) = parsed
                                    if (kind == RoomKind.SCOREKEEPER) {
                                        onOpenScore(code)
                                    } else {
                                        scope.launch {
                                            error = null
                                            runCatching { env.onlineClient.joinRoom(code) }
                                                .onSuccess { onOpenRoom(it.code) }
                                                .onFailure { error = it.message ?: "Could not join room." }
                                        }
                                    }
                                },
                            ) { Text("Join") }
                        }
                    }
                }

                // Create room
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Host a Private Room", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Box {
                            OutlinedButton(
                                onClick = { gamePickerOpen = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val title = GameCatalog.byId(selectedGameId)?.title ?: selectedGameId
                                Text("Game: $title")
                            }
                            DropdownMenu(expanded = gamePickerOpen, onDismissRequest = { gamePickerOpen = false }) {
                                playableGames.forEach { game ->
                                    DropdownMenuItem(
                                        text = { Text(game.title) },
                                        onClick = {
                                            selectedGameId = game.id
                                            gamePickerOpen = false
                                        },
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AiDifficulty.entries.forEach { diff ->
                                val selected = diff == selectedDifficulty
                                if (selected) {
                                    Button(onClick = { selectedDifficulty = diff }, modifier = Modifier.weight(1f)) {
                                        Text(diff.name.lowercase().replaceFirstChar { it.uppercase() })
                                    }
                                } else {
                                    OutlinedButton(onClick = { selectedDifficulty = diff }, modifier = Modifier.weight(1f)) {
                                        Text(diff.name.lowercase().replaceFirstChar { it.uppercase() })
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        error = null
                                        runCatching {
                                            env.onlineClient.createRoom(selectedGameId, "{}", selectedDifficulty)
                                        }.onSuccess { onOpenRoom(it.code) }
                                            .onFailure { error = it.message ?: "Could not create room." }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Create Game Room") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        error = null
                                        runCatching { env.onlineClient.createScoreRoom() }
                                            .onSuccess { onOpenScore(it.code) }
                                            .onFailure { error = it.message ?: "Could not create scorekeeper." }
                                    }
                                },
                            ) { Text("Scorekeeper") }
                        }
                    }
                }

                // My rooms list
                Text("My Rooms", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (rooms.isEmpty()) {
                    Text(
                        "No active rooms yet. Create one or join with a friend's room code.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    rooms.forEach { room ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (room.kind == RoomKind.SCOREKEEPER) onOpenScore(room.code)
                                else onOpenRoom(room.code)
                            },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val title = if (room.kind == RoomKind.SCOREKEEPER) {
                                        "Scorekeeper"
                                    } else {
                                        GameCatalog.byId(room.gameId)?.title ?: room.gameId
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(title, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            room.code,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                    Text(
                                        "${room.status.name} • Host: ${room.hostName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (room.summary.isNotBlank()) {
                                        Text(
                                            room.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (room.hostUserId == signedIn.id || signedIn.role == org.prolibertate.games.net.online.UserRole.ADMIN) {
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    runCatching { env.onlineClient.deleteRoom(room.code) }
                                                    refreshAll()
                                                }
                                            },
                                        ) {
                                            Icon(
                                                painter = painterResource(Res.drawable.ic_ui_delete),
                                                contentDescription = "Delete room",
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (room.kind == RoomKind.SCOREKEEPER) onOpenScore(room.code)
                                            else onOpenRoom(room.code)
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(Res.drawable.ic_ui_play),
                                            contentDescription = "Open room",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Online game room lobby that transitions seamlessly into [PlayScreen] when the
 * game starts (or immediately on reconnect/page refresh for an in-progress room).
 */
@Composable
fun OnlineRoomScreen(
    env: AppEnv,
    settings: Settings,
    roomCode: String,
    onBack: () -> Unit,
    onStartGame: (TableConfig, Int, Connection, String) -> Unit,
) {
    val code = normalizeRoomCode(roomCode)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val shareText = rememberShareText()

    var room by remember { mutableStateOf<RoomSummary?>(null) }
    var me by remember { mutableStateOf<AuthUser?>(null) }
    var seats by remember { mutableStateOf<List<PlayerSlot>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf("Connecting…") }
    var copied by remember { mutableStateOf(false) }
    var launched by remember(code) { mutableStateOf(false) }

    val baseOrigin = remember(settings.onlineServerUrl) {
        settings.onlineServerUrl.trim().trimEnd('/').ifEmpty { platformOriginUrl().trimEnd('/') }
    }
    val inviteUrl = if (baseOrigin.isNotEmpty()) "$baseOrigin/room/$code" else code

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000L)
            copied = false
        }
    }

    var activeConn by remember { mutableStateOf<Connection?>(null) }

    DisposableEffect(code) {
        onDispose {
            // Only close the socket if we didn't hand it off to PlayScreen.
            if (!launched) {
                runCatching { activeConn?.close() }
            }
        }
    }

    LaunchedEffect(code) {
        while (isActive && !launched) {
            runCatching {
                val st = env.onlineClient.authStatus()
                val currentUser = st.user ?: run {
                    error = "Please sign in from the Online menu first."
                    return@LaunchedEffect
                }
                me = currentUser
                val loaded = env.onlineClient.joinRoom(code)
                room = loaded
                statusText = if (loaded.status == RoomStatus.LOBBY) "Connected — waiting in lobby" else "Entering match…"

                val conn = env.onlineClient.openRoomSocket(code, env.peerId, scope)
                activeConn = conn
                conn.incoming.collect { msg ->
                    when (msg) {
                        is LobbyUpdate -> seats = msg.seats
                        is StartGame -> {
                            val mySeat = msg.config.seats.firstOrNull { it.deviceId == currentUser.id }?.seat
                                ?: loaded.mySeat
                                ?: 0
                            launched = true
                            onStartGame(msg.config, mySeat, conn, code)
                        }
                        is Bye -> {
                            statusText = "Reconnecting…"
                            error = null
                        }
                        else -> Unit
                    }
                }
            }.onFailure { err ->
                error = err.message ?: "Connection lost."
                statusText = "Reconnecting…"
            }
            if (!launched) delay(2_500L)
        }
    }

    ScreenScaffold(
        title = "Room $code",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    val ok = shareText("Join room $code", "Join my Pro Libertate Games room ($code): $inviteUrl")
                    if (ok) copied = true
                },
            ) {
                Icon(painter = painterResource(Res.drawable.ic_ui_share), contentDescription = "Share invite")
            }
        },
    ) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val gameTitle = room?.gameId?.let { GameCatalog.byId(it)?.title ?: it } ?: "Loading…"
                    Text(gameTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = code,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(inviteUrl))
                                copied = true
                            },
                        ) {
                            Icon(painter = painterResource(Res.drawable.ic_ui_copy), contentDescription = "Copy link")
                        }
                        if (copied) Text("Copied!", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            error?.let { msg ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                }
            }

            if (seats.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Seats", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        seats.forEach { slot ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val dotColor = when {
                                        slot.kind == PlayerKind.AI -> MaterialTheme.colorScheme.outline
                                        slot.peerId != null -> Color(0xFF2E7D32)
                                        else -> Color(0xFFEF6C00)
                                    }
                                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dotColor))
                                    Text("Seat ${slot.seat + 1}: ${slot.name}")
                                }
                                Text(
                                    if (slot.kind == PlayerKind.AI) "AI" else "Player",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }

            val isHost = room?.hostUserId != null && room?.hostUserId == me?.id
            if (isHost && room?.status == RoomStatus.LOBBY) {
                Button(
                    onClick = {
                        scope.launch {
                            error = null
                            runCatching { env.onlineClient.startRoom(code) }
                                .onFailure { error = it.message ?: "Could not start game." }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Start Game")
                }
            }
        }
    }
}

/** Shared Scorekeeper synchronized across web & native devices via WebSocket. */
@Composable
fun OnlineScoreScreen(
    env: AppEnv,
    settings: Settings,
    roomCode: String,
    onBack: () -> Unit,
) {
    val code = normalizeRoomCode(roomCode)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    val replica = remember(code) { SheetReplica() }
    var sheet by remember { mutableStateOf(ScoreSheet()) }
    var statusText by remember { mutableStateOf("Connecting…") }
    var error by remember { mutableStateOf<String?>(null) }
    var activeConn by remember { mutableStateOf<Connection?>(null) }
    var copied by remember { mutableStateOf(false) }

    val sendOp: (SheetOp) -> Unit = { op ->
        val seq = replica.local(op)
        sheet = replica.view
        scope.launch { activeConn?.send(SheetEdit(seq = seq, op = op)) }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000L)
            copied = false
        }
    }

    DisposableEffect(code) {
        onDispose { runCatching { activeConn?.close() } }
    }

    LaunchedEffect(code) {
        while (isActive) {
            runCatching {
                val conn = env.onlineClient.openScoreSocket(code, env.peerId, scope)
                activeConn = conn
                statusText = "Connected"
                conn.send(Resync)
                conn.incoming.collect { msg ->
                    when (msg) {
                        is SheetState -> {
                            replica.receive(msg.sheet, msg.revision, msg.acknowledged)
                            sheet = replica.view
                            error = null
                        }
                        is Bye -> statusText = "Reconnecting…"
                        else -> Unit
                    }
                }
            }.onFailure { err ->
                error = err.message ?: "Connection lost."
                statusText = "Reconnecting…"
            }
            delay(2_500L)
        }
    }

    ScreenScaffold(
        title = "Online Scorekeeper • $code",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    val base = settings.onlineServerUrl.trim().trimEnd('/').ifEmpty { platformOriginUrl().trimEnd('/') }
                    clipboard.setText(AnnotatedString(if (base.isNotEmpty()) "$base/score/$code" else code))
                    copied = true
                },
            ) {
                Icon(painter = painterResource(Res.drawable.ic_ui_copy), contentDescription = "Copy invite")
            }
        },
    ) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (copied) Text("Copied link!", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        sheet.players.forEach { p ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(sheet.displayName(p), fontWeight = FontWeight.SemiBold)
                                Text(
                                    sheet.total(p.id).toString(),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { sendOp(AddPlayer) }, modifier = Modifier.weight(1f)) {
                            Text("Add Player")
                        }
                        OutlinedButton(
                            onClick = {
                                val zeros = sheet.players.associate { it.id to 0 }
                                sendOp(AddRound(zeros))
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Add Round") }
                    }
                }
            }
            sheet.rounds.forEachIndexed { idx, round ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("#${idx + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp))
                        sheet.players.forEach { p ->
                            val value = round.delta(p.id)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                TextButton(
                                    onClick = { sendOp(EditRound(idx, round.deltas + (p.id to value - 1))) },
                                ) { Text("−") }
                                Text(value.toString(), fontWeight = FontWeight.Medium)
                                TextButton(
                                    onClick = { sendOp(EditRound(idx, round.deltas + (p.id to value + 1))) },
                                ) { Text("+") }
                            }
                        }
                    }
                }
            }
        }
    }
}
