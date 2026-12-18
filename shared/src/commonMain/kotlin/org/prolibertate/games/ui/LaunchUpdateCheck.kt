package org.prolibertate.games.ui

import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.update.Release
import org.prolibertate.games.update.launchOffer

/**
 * The check on launch, and the only thing it is allowed to say.
 *
 * Runs once per start of the app, if the setting is on, and speaks only when
 * there is a build to install — see [launchOffer]. Everything else is silence:
 * an up-to-date app has nothing to report, and a phone with no network has
 * nothing to apologise for.
 *
 * It reads the setting straight out of the store rather than from the state the
 * screens are drawn with. That state starts life as the defaults and is
 * replaced a moment later by what is actually stored, so a check driven off it
 * would fire on the default — on — before ever learning the setting had been
 * turned off. This waits for the real value instead.
 */
@Composable
fun LaunchUpdateCheck(env: AppEnv, visible: Boolean) {
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<Release?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    // Kept apart from [status] on purpose. Inferring "still working" from there
    // being a message meant a failed download — which leaves its reason on
    // screen — disabled both buttons for good, and the dialog could not be shut.
    var working by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!env.updater.supportsInAppUpdate) return@LaunchedEffect
        val stored = env.settingsRepository.settings.first()
        if (!stored.checkForUpdatesOnLaunch) return@LaunchedEffect
        release = launchOffer(env.updater.check())
    }

    // Held back behind the splash, so an update prompt cannot appear over the
    // tartan before the app itself has.
    val pending = release
    if (pending == null || dismissed || !visible) return

    AlertDialog(
        onDismissRequest = { if (!working) dismissed = true },
        icon = {
            Icon(
                painter = painterResource(Res.drawable.ic_ui_update),
                contentDescription = null,
            )
        },
        title = { Text(stringResource(Str.update_dialog_title)) },
        text = {
            Column {
                Text(
                    text = status ?: stringResource(
                        Str.update_dialog_body,
                        pending.tag,
                        pending.channel.label.lowercase(),
                        env.updater.installedVersionName(),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (working) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !working,
                onClick = {
                    scope.launch {
                        working = true
                        if (env.updater.needsInstallPermission()) {
                            // Android has to be told this app may install one
                            // first. Say so and stand down: they will be looking
                            // at a system screen, not at this.
                            status = AppText.get(Str.update_allow_installs_settings)
                            env.updater.requestInstallPermission()
                        } else {
                            status = AppText.get(Str.update_downloading_tag, pending.tag)
                            status = env.updater.downloadAndInstall(pending).message
                        }
                        working = false
                    }
                },
            ) { Text(stringResource(Str.update_install)) }
        },
        dismissButton = {
            TextButton(
                enabled = !working,
                onClick = { dismissed = true },
            ) { Text(stringResource(Str.update_not_now)) }
        },
    )
}
