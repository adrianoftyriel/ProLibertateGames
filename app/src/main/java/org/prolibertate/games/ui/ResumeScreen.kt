package org.prolibertate.games.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.SavedMatch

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

    ScreenScaffold(title = "Resume game", onBack = onBack) { modifier ->
        if (saved.isEmpty()) {
            Text("No games to resume.", modifier = modifier)
        } else {
            val now = System.currentTimeMillis()
            LazyColumn(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(saved, key = { it.gameId }) { match ->
                    val title = GameCatalog.byId(match.gameId)?.title ?: match.gameId
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(title, fontWeight = FontWeight.Bold)
                            Text(
                                buildString {
                                    append("Saved ${agoText(now, match.savedAtMillis)}")
                                    if (match.summary.isNotBlank()) append(" · ${match.summary}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { onResume(match) }) { Text("Resume") }
                                TextButton(onClick = { deleting = match }) { Text("Delete") }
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
            title = { Text("Delete this game?") },
            text = { Text("Your saved game of $title will be removed and cannot be resumed.") },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDelete(match) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep it") } },
        )
    }
}
