package org.prolibertate.games.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.PlgBuildInfo
import org.prolibertate.games.resources.Res
import org.prolibertate.games.resources.ic_ui_update

/** Public download page hosting the Android APK, Linux AppImage, Windows ZIP, and iOS IPA. */
const val PLG_DOWNLOADS_URL: String = PlgBuildInfo.BASE_URL

/**
 * Web-only actions allowing visitors to install the PWA locally in their browser
 * or jump to the native app downloads page (Android, Linux, Windows, iOS).
 */
@Composable
fun WebAppMenuButtons(
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val (installState, triggerInstall) = rememberWebInstallController()
    var showInstallHelp by remember { mutableStateOf(false) }

    val onInstallClick = {
        if (!triggerInstall()) {
            showInstallHelp = true
        }
    }
    val onDownloadClick = {
        runCatching { uriHandler.openUri(PLG_DOWNLOADS_URL) }
        Unit
    }

    if (compact) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!installState.isStandalone) {
                TextButton(onClick = onInstallClick) {
                    Text("Install web app")
                }
            }
            TextButton(onClick = onDownloadClick) {
                Text("Download apps")
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!installState.isStandalone) {
                OutlinedButton(
                    onClick = onInstallClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_ui_update),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Install Web App")
                }
            }
            OutlinedButton(
                onClick = onDownloadClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_ui_update),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download Apps")
            }
        }
    }

    if (showInstallHelp) {
        WebInstallHelpDialog(onDismiss = { showInstallHelp = false })
    }
}

/** Web-only section inside Settings for PWA install and native app downloads. */
@Composable
fun WebAppSettingsSection() {
    val uriHandler = LocalUriHandler.current
    val (installState, triggerInstall) = rememberWebInstallController()
    var showInstallHelp by remember { mutableStateOf(false) }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

    if (!installState.isStandalone) {
        OutlinedButton(
            onClick = {
                if (!triggerInstall()) {
                    showInstallHelp = true
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_ui_update),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Install Web App")
        }
    } else {
        Text(
            text = "Web app is installed on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    OutlinedButton(
        onClick = { runCatching { uriHandler.openUri(PLG_DOWNLOADS_URL) } },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_ui_update),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text("Download Apps (Android, Linux, Windows, iOS)")
    }

    if (showInstallHelp) {
        WebInstallHelpDialog(onDismiss = { showInstallHelp = false })
    }
}

@Composable
private fun WebInstallHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Install Pro Libertate Games") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "To install this web app for quick launch in its own window:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Chrome / Edge (desktop & Android): click the install icon in the address bar, or open the menu and choose \"Install app\" / \"Add to Home screen\".",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Safari (iPhone / iPad): tap Share, then \"Add to Home Screen\".",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Safari (Mac): choose File > \"Add to Dock\".",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK")
            }
        },
    )
}
