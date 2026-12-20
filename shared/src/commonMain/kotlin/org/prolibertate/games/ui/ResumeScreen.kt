package org.prolibertate.games.ui

import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.ui.theme.IconBadge
import org.prolibertate.games.ui.theme.gameIconRes
import org.prolibertate.games.platform.currentTimeMillis

/**
 * Every game that can be carried on from, most recently played first, each with
 * a way to pick it up and a way to throw it away.
 */
@Composable
fun ResumeScreen(
    saved: List<SavedMatch>,
    onResume: (SavedMatch) -> Unit,
    onDelete: (SavedMatch) -> Unit,
    onBack: () -> Unit,
) {
    var deleting by remember { mutableStateOf<SavedMatch?>(null) }

    ScreenScaffold(title = stringResource(Str.shell_resume_title), onBack = onBack) { modifier ->
        if (saved.isEmpty()) {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    IconBadge(
                        iconRes = Res.drawable.ic_menu_cards,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 56.dp,
                        iconSize = 28.dp,
                    )
                    Text(
                        text = stringResource(Str.shell_resume_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(Str.shell_resume_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val now = currentTimeMillis()
            LazyColumn(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(saved, key = { it.gameId }) { match ->
                    val title = GameCatalog.byId(match.gameId)?.title ?: match.gameId
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                IconBadge(
                                    iconRes = gameIconRes(match.gameId),
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    size = 44.dp,
                                    iconSize = 22.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = if (match.summary.isNotBlank()) {
                                            stringResource(
                                                Str.shell_saved_ago_summary,
                                                agoText(now, match.savedAtMillis),
                                                match.displaySummary(),
                                            )
                                        } else {
                                            stringResource(Str.shell_saved_ago, agoText(now, match.savedAtMillis))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onResume(match) }) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_ui_play),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(Str.shell_resume_button))
                                }
                                TextButton(
                                    onClick = { deleting = match },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error,
                                    ),
                                ) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_ui_delete),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(Str.common_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { match ->
        val title = GameCatalog.byId(match.gameId)?.title ?: match.gameId
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(Str.shell_delete_game_title)) },
            text = { Text(stringResource(Str.shell_delete_game_body, title)) },
            confirmButton = {
                TextButton(
                    onClick = { deleting = null; onDelete(match) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text(stringResource(Str.common_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(Str.shell_keep_it)) } },
        )
    }
}
