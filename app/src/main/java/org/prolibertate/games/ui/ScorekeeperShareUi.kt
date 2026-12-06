package org.prolibertate.games.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.prolibertate.games.R
import org.prolibertate.games.net.ScorekeeperSession
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.ScorePositiveDark
import org.prolibertate.games.ui.theme.ScorePositiveLight

/*
 * The parts of the Scorekeeper that only exist while a sheet is being shared:
 * finding one to join, waiting to be let in, and — on the host — letting people
 * in and seeing who is there.
 */

/** Guest: the sheets nearby, and a way in by address when they cannot be found. */
@Composable
internal fun JoinPane(
    modifier: Modifier,
    session: ScorekeeperSession,
    shared: ScorekeeperSession.State,
    playerName: String,
) {
    LaunchedEffect(Unit) { session.startDiscovery() }

    var typed by remember { mutableStateOf("") }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.score_join_intro),
            style = MaterialTheme.typography.bodyMedium,
        )
        shared.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        if (shared.discovered.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_wifi),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.score_searching),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = stringResource(R.string.score_make_sure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            shared.discovered.forEach { host ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { session.join(host, playerName) },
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
                            iconRes = R.drawable.ic_ui_wifi,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            size = 38.dp,
                            iconSize = 20.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(host.name, fontWeight = FontWeight.Bold)
                            Text(
                                text = stringResource(R.string.score_over_transport, host.kind.label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_ui_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        HorizontalDivider()

        // Always offered, for the same reason the game lobby always offers it:
        // over a phone's hotspot nothing is found, and a list that only says
        // "no sheets" leaves nowhere to go.
        Text(stringResource(R.string.score_join_by_address), fontWeight = FontWeight.Bold)
        Text(
            text = stringResource(R.string.score_join_by_address_hint),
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
                onClick = { session.joinAt(typed, playerName) },
                enabled = typed.isNotBlank(),
            ) { Text(stringResource(R.string.score_connect)) }
        }
    }
}

/** Guest: asked to join, and nobody has answered yet — or somebody has said no. */
@Composable
internal fun WaitingPane(
    modifier: Modifier,
    shared: ScorekeeperSession.State,
    onLeave: () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!shared.refused) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.5.dp,
            )
        }
        Text(
            text = when {
                shared.refused -> shared.message ?: stringResource(R.string.score_r_declined)
                shared.awaiting -> stringResource(R.string.score_waiting_let_in, shared.hostName)
                else -> stringResource(R.string.score_waiting_setup, shared.hostName)
            },
            style = MaterialTheme.typography.titleMedium,
        )
        if (shared.awaiting) {
            Text(
                text = stringResource(R.string.score_waiting_they_see),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onLeave) { Text(stringResource(if (shared.refused) R.string.score_back else R.string.score_cancel)) }
    }
}

/** Guest: the link is down, or was never up. Shown over a sheet that can still be read. */
@Composable
internal fun ConnectionBanner(shared: ScorekeeperSession.State, onSync: () -> Unit) {
    if (shared.connected) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = shared.message ?: stringResource(R.string.score_not_connected),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onSync) {
                Icon(
                    painter = painterResource(R.drawable.ic_ui_sync),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.score_reconnect))
            }
        }
    }
}

/**
 * Host: somebody is asking to join.
 *
 * Not dismissible by tapping outside it. A request that goes away on a stray
 * touch is a guest told nothing, and a request answered by accident is a stranger
 * with a pencil; either way it should take a button.
 */
@Composable
internal fun JoinRequestDialog(
    request: ScorekeeperSession.Request,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.score_join_request_title, request.name)) },
        text = { Text(stringResource(R.string.score_join_request_body)) },
        confirmButton = { TextButton(onClick = onAllow) { Text(stringResource(R.string.score_allow)) } },
        dismissButton = { TextButton(onClick = onDeny) { Text(stringResource(R.string.score_deny)) } },
    )
}

/** Host: where this phone is, who is on the sheet, and the way to stop sharing it. */
@Composable
internal fun ShareDialog(
    shared: ScorekeeperSession.State,
    onRemove: (String) -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800L)
            copied = false
        }
    }
    val dark = isSystemInDarkTheme()
    val onlineColor = if (dark) ScorePositiveDark else ScorePositiveLight

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.score_share_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.score_share_find),
                    style = MaterialTheme.typography.bodySmall,
                )
                shared.endpoint?.primary?.let { where ->
                    Text(stringResource(R.string.score_share_phone_at), style = MaterialTheme.typography.labelSmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (copied) stringResource(R.string.score_share_copied, where) else where,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(where))
                            copied = true
                        }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ui_copy),
                                contentDescription = stringResource(R.string.score_cd_copy_address),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.score_share_hotspot_hint),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = stringResource(R.string.score_share_links, shared.connections, shared.hellos),
                    style = MaterialTheme.typography.labelSmall,
                )
                HorizontalDivider()
                Text(stringResource(R.string.score_on_sheet), fontWeight = FontWeight.Bold)
                if (shared.guests.isEmpty()) {
                    Text(stringResource(R.string.score_nobody_yet), style = MaterialTheme.typography.bodySmall)
                }
                shared.guests.forEach { guest ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(guest.name)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (guest.online) onlineColor else MaterialTheme.colorScheme.error,
                                        ),
                                )
                                Text(
                                    text = stringResource(if (guest.online) R.string.score_guest_connected else R.string.score_guest_lost),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        TextButton(onClick = { onRemove(guest.id) }) { Text(stringResource(R.string.score_remove)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.score_done)) } },
        dismissButton = { TextButton(onClick = onStop) { Text(stringResource(R.string.score_stop_sharing)) } },
    )
}
