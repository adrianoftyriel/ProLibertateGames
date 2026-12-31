package org.prolibertate.games.ui

import org.prolibertate.games.ui.common.teamLabelText
import org.prolibertate.games.ui.common.seatNameText
import org.prolibertate.games.ui.common.nameText
import org.prolibertate.games.ui.common.ColourDot
import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.game.engine.defaultSeatName
import org.prolibertate.games.game.engine.isUnnamedSeat
import org.prolibertate.games.game.engine.seatColourFor
import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.stringResource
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.net.GameInvite
import org.prolibertate.games.net.LobbyController
import org.prolibertate.games.net.formatInviteShareText
import org.prolibertate.games.net.formatInviteSubject
import org.prolibertate.games.net.seatForDevice
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.iconRes
import org.prolibertate.games.platform.currentTimeMillis

/**
 * Hosting or joining a table.
 *
 * A host advertises on every available transport, and the seat list does not
 * care which one a given player arrived on.
 */
@Composable
fun LobbyScreen(
    env: AppEnv,
    route: Route.Lobby,
    playerName: String,
    onBack: () -> Unit,
    onStart: (TableConfig, Boolean, Int) -> Unit,
) {
    val state by env.lobby.state.collectAsState()
    val shareText = rememberShareText()
    var inviteCopied by remember { mutableStateOf(false) }
    LaunchedEffect(inviteCopied) {
        if (inviteCopied) {
            delay(2_000L)
            inviteCopied = false
        }
    }

    LaunchedEffect(route) {
        if (route.hosting) {
            // Seat the table the host actually set up, not the catalogue
            // minimum: the rules engine rejects a table of the wrong size.
            val seatCount = seatCountFor(route.gameId, route.optionsJson)
            env.lobby.startHosting(
                gameId = route.gameId,
                optionsJson = route.optionsJson,
                hostName = playerName,
                seatCount = seatCount,
                teamOf = { seat -> teamForSeat(route.gameId, seat, seatCount) },
                aiDifficulty = route.aiDifficulty,
            )
        } else {
            env.lobby.startDiscovery()
            route.invite?.let { invite ->
                env.lobby.joinInvite(invite, playerName, env.peerId)
            }
        }
    }

    // Both roles leave for the table the moment the host commits.
    LaunchedEffect(state.started) {
        val config = state.started ?: return@LaunchedEffect
        val seat = if (route.hosting) {
            0
        } else {
            state.mySeat ?: seatForDevice(config, env.peerId)
        }
        env.lobby.clearStarted()
        onStart(config, route.hosting, seat)
    }

    val hostGameTitle = remember(route.gameId) { GameCatalog.byId(route.gameId)?.title }
    val hostInvite = if (route.hosting) {
        state.endpoint?.let { ep ->
            ep.addresses.firstOrNull()?.let { addr ->
                GameInvite(
                    address = addr,
                    port = ep.port,
                    gameId = route.gameId.takeIf { it.isNotBlank() },
                    hostName = state.hostName.ifBlank { playerName },
                )
            }
        }
    } else {
        null
    }
    val onShareInvite: () -> Unit = {
        hostInvite?.let { invite ->
            val subject = formatInviteSubject(hostGameTitle)
            val body = formatInviteShareText(invite, hostGameTitle)
            if (shareText(subject, body) && !supportsSystemShareSheet) {
                inviteCopied = true
            }
        }
    }

    val title = stringResource(if (route.hosting) Str.lobby_title_hosting else Str.lobby_title_join)

    ScreenScaffold(
        title = title,
        onBack = onBack,
        actions = {
            if (route.hosting && hostInvite != null) {
                IconButton(onClick = onShareInvite) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_share),
                        contentDescription = stringResource(
                            if (supportsSystemShareSheet) Str.lobby_share_invite else Str.lobby_copy_invite,
                        ),
                    )
                }
            }
        },
    ) { modifier ->
        // Scrolls rather than filling: a lazy list here took the whole screen
        // and pushed the Start button — and now the address to type in — off
        // the bottom of it. There are never more than a handful of rows.
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val available = env.lobby.availableTransports()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_ui_wifi),
                    contentDescription = null,
                    tint = if (available.isEmpty()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (available.isEmpty()) {
                        stringResource(Str.lobby_no_wifi)
                    } else {
                        stringResource(
                            if (route.hosting) Str.lobby_visible_over else Str.lobby_searching_over,
                            available.joinToString(stringResource(Str.lobby_and_join)) { it.kind.label },
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            HorizontalDivider()

            if (route.hosting) {
                val teamBased = GameCatalog.byId(route.gameId)?.teamBased == true
                HostingBody(
                    lobby = env.lobby,
                    state = state,
                    teamBased = teamBased,
                    invite = hostInvite,
                    inviteCopied = inviteCopied,
                    onShareInvite = onShareInvite,
                )
            } else {
                JoiningBody(env, state, playerName, route.invite)
            }
        }
    }
}

@Composable
private fun HostingBody(
    lobby: LobbyController,
    state: LobbyController.State,
    teamBased: Boolean,
    invite: GameInvite?,
    inviteCopied: Boolean,
    onShareInvite: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800L)
            copied = false
        }
    }

    // Where to find this phone, for when the other one cannot find it by
    // itself. Over a phone's own hotspot that is the normal case rather than
    // the exception, so this is stated plainly rather than tucked away.
    state.endpoint?.primary?.let { where ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconBadge(
                        iconRes = Res.drawable.ic_ui_wifi,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        size = 38.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(Str.lobby_this_phone_at), style = MaterialTheme.typography.labelSmall)
                        Text(
                            text = if (copied) stringResource(Str.lobby_address_copied, where) else where,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(where))
                        copied = true
                    }) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_ui_copy),
                            contentDescription = stringResource(Str.lobby_copy_address),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (invite != null) {
                    FilledTonalButton(
                        onClick = onShareInvite,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_ui_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(
                                when {
                                    inviteCopied -> Str.lobby_invite_copied
                                    supportsSystemShareSheet -> Str.lobby_share_invite
                                    else -> Str.lobby_copy_invite
                                },
                            ),
                        )
                    }
                }
                Text(
                    text = stringResource(Str.lobby_hotspot_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Text(stringResource(Str.lobby_seats), fontWeight = FontWeight.Bold)
    state.seats.forEach { slot ->
        val (roleIcon, badgeBg, badgeFg) = when (slot.kind) {
            PlayerKind.HUMAN_LOCAL -> Triple(
                Res.drawable.ic_ui_crown,
                MaterialTheme.colorScheme.tertiaryContainer,
                MaterialTheme.colorScheme.onTertiaryContainer,
            )
            PlayerKind.HUMAN_REMOTE -> Triple(
                Res.drawable.ic_ui_person,
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
            PlayerKind.AI -> Triple(
                Res.drawable.ic_ui_bot,
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconBadge(
                    iconRes = roleIcon,
                    containerColor = badgeBg,
                    contentColor = badgeFg,
                    size = 38.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    val colour = seatColourFor(state.gameId.orEmpty(), slot.seat, slot.team)
                    val named = !isUnnamedSeat(slot.name)
                    if (teamBased) {
                        Text(seatNameText(slot.name, colour), fontWeight = FontWeight.SemiBold)
                    } else {
                        ColourChip(
                            colour = colour,
                            text = seatNameText(slot.name, colour),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = when (slot.kind) {
                                PlayerKind.HUMAN_LOCAL -> stringResource(Str.lobby_kind_you)
                                PlayerKind.HUMAN_REMOTE -> stringResource(Str.lobby_kind_joined)
                                PlayerKind.AI -> stringResource(Str.lobby_kind_computer)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (teamBased) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ColourDot(colour, size = 10.dp)
                            Text(
                                text = colour.teamLabelText(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (named) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = colour.nameText(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (slot.kind == PlayerKind.HUMAN_REMOTE) {
                    val computerName = defaultSeatName(state.gameId.orEmpty(), slot.seat, slot.team)
                    TextButton(onClick = {
                        lobby.setSeatKind(slot.seat, PlayerKind.AI, computerName)
                    }) { Text(stringResource(Str.lobby_drop)) }
                }
            }
        }
    }

    PrimaryAction(
        text = stringResource(Str.lobby_start_game),
        enabled = state.seats.isNotEmpty(),
        iconRes = Res.drawable.ic_ui_play,
    ) {
        lobby.startMatch(seed = currentTimeMillis())
    }
    Text(
        text = stringResource(Str.lobby_ai_fill_hint),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun JoiningBody(
    env: AppEnv,
    state: LobbyController.State,
    playerName: String,
    invite: GameInvite?,
) {
    if (invite != null) {
        val resolvedGame = (state.gameId?.takeIf { it.isNotBlank() } ?: invite.gameId)
            ?.let { GameCatalog.byId(it) }
        val resolvedHost = state.hostName.takeIf { it.isNotBlank() } ?: invite.hostName
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        iconRes = resolvedGame?.iconRes() ?: Res.drawable.ic_ui_wifi,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (resolvedGame != null) {
                                stringResource(Str.lobby_invite_banner_title, resolvedGame.title)
                            } else {
                                stringResource(Str.lobby_invite_banner_generic)
                            },
                            fontWeight = FontWeight.Bold,
                        )
                        val detail = listOfNotNull(
                            resolvedHost?.let { stringResource(Str.lobby_invite_hosted_by, it) },
                            invite.addressText(),
                        ).joinToString(" · ")
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                if (!state.connecting && !state.connected) {
                    OutlinedButton(
                        onClick = { env.lobby.joinInvite(invite, playerName, env.peerId) },
                    ) {
                        Text(stringResource(Str.lobby_invite_retry))
                    }
                }
            }
        }
    }

    if (state.connected && state.seats.isNotEmpty()) {
        val teamBased = state.gameId?.let { GameCatalog.byId(it)?.teamBased } == true
        Text(stringResource(Str.lobby_seats), fontWeight = FontWeight.Bold)
        state.seats.forEach { slot ->
            val isSelf = if (state.mySeat != null) slot.seat == state.mySeat else slot.deviceId == env.peerId
            val (roleIcon, badgeBg, badgeFg) = when {
                slot.seat == 0 -> Triple(
                    Res.drawable.ic_ui_crown,
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                )
                slot.kind == PlayerKind.HUMAN_REMOTE -> Triple(
                    Res.drawable.ic_ui_person,
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                )
                else -> Triple(
                    Res.drawable.ic_ui_bot,
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        iconRes = roleIcon,
                        containerColor = badgeBg,
                        contentColor = badgeFg,
                        size = 38.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        val colour = seatColourFor(state.gameId.orEmpty(), slot.seat, slot.team)
                        val named = !isUnnamedSeat(slot.name)
                        if (teamBased) {
                            Text(seatNameText(slot.name, colour), fontWeight = FontWeight.SemiBold)
                        } else {
                            ColourChip(
                                colour = colour,
                                text = seatNameText(slot.name, colour),
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = when {
                                    isSelf -> stringResource(Str.lobby_kind_you)
                                    slot.seat == 0 || slot.kind == PlayerKind.HUMAN_REMOTE ->
                                        stringResource(Str.lobby_kind_joined)
                                    else -> stringResource(Str.lobby_kind_computer)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (teamBased) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                ColourDot(colour, size = 10.dp)
                                Text(
                                    text = colour.teamLabelText(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else if (named) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = colour.nameText(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val discovered = state.discovered

    if (discovered.isEmpty()) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(Str.lobby_searching_nearby),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(Str.lobby_searching_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        discovered.forEach { host ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { env.lobby.join(host, playerName, env.peerId) },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(
                        iconRes = Res.drawable.ic_ui_wifi,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        size = 40.dp,
                        iconSize = 20.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(host.name, fontWeight = FontWeight.Bold)
                        Text(
                            text = stringResource(Str.lobby_over_kind, host.kind.label),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }

    HorizontalDivider()
    ManualJoin(env, playerName, invite)
}

/**
 * Joining by address or pasted invite link.
 *
 * Always offered rather than kept for when discovery has failed, because over a
 * phone's hotspot discovery does not fail loudly — it just never finds
 * anything, and a screen that only says "no games found" gives no way forward.
 */
@Composable
private fun ManualJoin(env: AppEnv, playerName: String, invite: GameInvite?) {
    var typed by remember(invite) { mutableStateOf(invite?.addressText().orEmpty()) }

    Text(stringResource(Str.lobby_join_by_address_or_invite), fontWeight = FontWeight.Bold)
    Text(
        text = stringResource(Str.lobby_join_by_address_or_invite_hint),
        style = MaterialTheme.typography.bodySmall,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            singleLine = true,
            label = { Text("192.168.43.1") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = { env.lobby.joinAt(typed, playerName, env.peerId) },
            enabled = typed.isNotBlank(),
        ) { Text(stringResource(Str.lobby_connect)) }
    }
}
