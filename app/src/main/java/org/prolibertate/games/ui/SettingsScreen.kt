package org.prolibertate.games.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.prolibertate.games.R
import org.prolibertate.games.settings.Settings
import org.prolibertate.games.ui.audio.LocalSoundPlayer
import org.prolibertate.games.ui.audio.SoundCue
import org.prolibertate.games.ui.theme.WallaceHuntingGreen
import org.prolibertate.games.ui.theme.WallaceRed
import org.prolibertate.games.update.Release
import org.prolibertate.games.update.UpdateChannel
import org.prolibertate.games.update.UpdateVerdict

@Composable
fun SettingsScreen(
    env: AppEnv,
    settings: Settings,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val soundPlayer = LocalSoundPlayer.current
    // Null until the user touches the field, at which point their text takes
    // over for good. Keying this off the stored name instead meant every
    // keystroke re-seeded the field from what had just been written, so the
    // caret jumped and a cleared field refilled itself.
    var editedName by remember { mutableStateOf<String?>(null) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    var pendingRelease by remember { mutableStateOf<Release?>(null) }

    ScreenScaffold(title = "Settings", onBack = onBack) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsGroup(title = "Gameplay & Display") {
                SettingRow(
                    iconRes = R.drawable.ic_ui_sound,
                    title = "Sound",
                    subtitle = "Card and chip effects",
                ) {
                    Switch(
                        checked = settings.soundEnabled,
                        onCheckedChange = { enabled ->
                            env.soundPlayer.enabled = enabled
                            if (enabled) soundPlayer.play(SoundCue.UI_TAP)
                            scope.launch { env.settingsRepository.setSoundEnabled(enabled) }
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                SettingRow(
                    iconRes = R.drawable.ic_ui_sun,
                    title = "Keep screen on in Scorekeeper",
                    subtitle = "Stops the display sleeping while you keep score",
                ) {
                    Switch(
                        checked = settings.keepScreenOnInScorekeeper,
                        onCheckedChange = { enabled ->
                            scope.launch { env.settingsRepository.setKeepScreenOnInScorekeeper(enabled) }
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingHeader(
                        iconRes = R.drawable.ic_ui_speed,
                        title = "Animation speed",
                        subtitle = "${"%.1f".format(settings.animationSpeed)}× — " +
                            "how quickly cards move and the computer takes its turn",
                    )
                    Slider(
                        value = settings.animationSpeed,
                        onValueChange = { speed ->
                            scope.launch { env.settingsRepository.setAnimationSpeed(speed) }
                        },
                        valueRange = Settings.MIN_SPEED..Settings.MAX_SPEED,
                        // Half-step increments across 0.5x-2.0x.
                        steps = 5,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SettingHeader(
                        iconRes = R.drawable.ic_ui_text_size,
                        title = "Text size",
                        subtitle = "${(settings.textScale * 100).roundToInt()}% — " +
                            "scales text throughout the app, on top of your phone's setting",
                    )
                    Slider(
                        value = settings.textScale,
                        onValueChange = { scale ->
                            scope.launch { env.settingsRepository.setTextScale(scale) }
                        },
                        valueRange = Settings.MIN_TEXT_SCALE..Settings.MAX_TEXT_SCALE,
                        // 10% increments across 80%-160%.
                        steps = 7,
                    )
                }
            }

            SettingsGroup(title = "Player Profile") {
                SettingHeader(
                    iconRes = R.drawable.ic_ui_person,
                    title = "Your name",
                    subtitle = "Shown to other players in a lobby",
                )
                OutlinedTextField(
                    value = editedName ?: settings.playerName,
                    onValueChange = { entered ->
                        editedName = entered
                        scope.launch { env.settingsRepository.setPlayerName(entered) }
                    },
                    placeholder = { Text(Settings.DEFAULT_PLAYER_NAME) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if ((editedName ?: settings.playerName).isBlank()) {
                    Text(
                        text = "Leave it empty and you'll show up as " +
                            "${Settings.DEFAULT_PLAYER_NAME}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingsGroup(title = "Updates") {
                // The channel is not a setting. It is read off the running APK, and
                // this build updates down its own line and no other — so it is
                // stated here rather than offered.
                val channel = env.updater.installedChannel()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (channel == UpdateChannel.DEV) WallaceHuntingGreen else WallaceRed,
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = channel.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    Text(
                        text = "v${env.updater.installedVersionName()}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${channel.blurb}. This build updates from the " +
                            "${channel.label} channel only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (channel == UpdateChannel.DEV) {
                            "The production app is a separate install with its own updates. " +
                                "Install it from the releases page if you want both."
                        } else {
                            "Dev builds are a separate install with their own updates, from " +
                                "the releases page."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                SettingRow(
                    iconRes = R.drawable.ic_ui_update,
                    title = "Check on launch",
                    subtitle = "Look for a newer release when the app starts",
                ) {
                    Switch(
                        checked = settings.checkForUpdatesOnLaunch,
                        onCheckedChange = { enabled ->
                            scope.launch { env.settingsRepository.setCheckForUpdatesOnLaunch(enabled) }
                        },
                    )
                }

                PrimaryAction(
                    text = "Check for updates now",
                    enabled = !updateBusy,
                    iconRes = R.drawable.ic_ui_sync,
                ) {
                    scope.launch {
                        updateBusy = true
                        updateStatus = "Checking the ${channel.label} channel…"
                        when (val verdict = env.updater.check()) {
                            is UpdateVerdict.UpToDate -> {
                                updateStatus = "You're on the latest ${channel.label} build."
                                pendingRelease = null
                            }

                            is UpdateVerdict.Install -> {
                                pendingRelease = verdict.release
                                updateStatus = "Version ${verdict.release.tag} is available."
                            }

                            is UpdateVerdict.Refused -> {
                                updateStatus = verdict.reason
                                pendingRelease = null
                            }
                        }
                        updateBusy = false
                    }
                }

                pendingRelease?.let { release ->
                    PrimaryAction(
                        text = "Download and install ${release.tag}",
                        enabled = !updateBusy,
                        iconRes = R.drawable.ic_ui_update,
                    ) {
                        scope.launch {
                            updateBusy = true
                            if (env.updater.needsInstallPermission()) {
                                updateStatus =
                                    "Allow installs from this app, then tap install again."
                                env.updater.requestInstallPermission()
                            } else {
                                updateStatus = "Downloading…"
                                val error = env.updater.downloadAndInstall(release)
                                updateStatus = error ?: "Handing over to the installer…"
                            }
                            updateBusy = false
                        }
                    }
                }

                updateStatus?.let { statusText ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (updateBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(statusText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingHeader(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    control: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingHeader(
            iconRes = iconRes,
            title = title,
            subtitle = subtitle,
            modifier = Modifier.weight(1f),
        )
        control()
    }
}
