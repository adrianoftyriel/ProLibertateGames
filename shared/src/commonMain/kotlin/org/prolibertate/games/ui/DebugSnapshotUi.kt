package org.prolibertate.games.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.prolibertate.games.mcp.ActiveMatchRegistry

/** Set by [PlayScreen] when an online server is configured so users can upload a snapshot of the active game. */
val LocalDebugSnapshotAction = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Dialog allowing a player to upload the active match state + recent move history for MCP inspection. */
@Composable
fun DebugSnapshotDialog(
    env: AppEnv,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var resultId by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Share Game Snapshot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Uploads the current game state and recent move history to your online server so an MCP inspector can explain what happened.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(400) },
                    label = { Text("Question or note (optional)") },
                    placeholder = { Text("e.g. Why can't I land a colony here?") },
                    enabled = !busy && resultId == null,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                resultId?.let { id ->
                    Text(
                        "Uploaded! Ask about:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "snapshot:$id",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
                errorMsg?.let { err ->
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            if (resultId == null) {
                Button(
                    enabled = !busy,
                    onClick = {
                        val req = ActiveMatchRegistry.buildUploadRequest(note)
                        if (req == null) {
                            errorMsg = "No active game state is ready yet."
                            return@Button
                        }
                        busy = true
                        errorMsg = null
                        scope.launch {
                            runCatching { env.onlineClient.uploadDebugSnapshot(req) }
                                .onSuccess { res -> resultId = res.id }
                                .onFailure { e -> errorMsg = e.message ?: "Upload failed. Make sure you are signed in online." }
                            busy = false
                        }
                    },
                ) {
                    Text(if (busy) "Uploading..." else "Upload")
                }
            } else {
                Button(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            if (resultId == null) {
                TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
