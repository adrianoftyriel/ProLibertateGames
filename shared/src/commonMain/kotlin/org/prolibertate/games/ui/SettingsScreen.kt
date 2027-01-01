package org.prolibertate.games.ui

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.i18n.Str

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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.prolibertate.games.net.online.AuthUser
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.settings.AppLanguage
import org.prolibertate.games.settings.HighlightColor
import org.prolibertate.games.ui.theme.toColor
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import org.prolibertate.games.settings.Settings
import org.prolibertate.games.ui.audio.LocalSoundPlayer
import org.prolibertate.games.ui.audio.SoundCue
import org.prolibertate.games.ui.theme.WallaceHuntingGreen
import org.prolibertate.games.ui.theme.WallaceRed
import org.prolibertate.games.update.Release
import org.prolibertate.games.update.UpdateChannel
import org.prolibertate.games.update.UpdateVerdict
import org.prolibertate.games.i18n.formatText
import org.prolibertate.games.platform.systemLanguageTag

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

    ScreenScaffold(title = stringResource(Str.settings_title), onBack = onBack) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsGroup(title = stringResource(Str.settings_group_gameplay)) {
                SettingRow(
                    iconRes = Res.drawable.ic_ui_sound,
                    title = stringResource(Str.settings_sound),
                    subtitle = stringResource(Str.settings_sound_subtitle),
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
                    iconRes = Res.drawable.ic_ui_sun,
                    title = stringResource(Str.settings_keep_screen_on),
                    subtitle = stringResource(Str.settings_keep_screen_on_subtitle),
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
                        iconRes = Res.drawable.ic_ui_speed,
                        title = stringResource(Str.settings_animation_speed),
                        subtitle = stringResource(
                            Str.settings_animation_speed_subtitle,
                            formatText("%.1f", arrayOf(settings.animationSpeed), AppText.language),
                        ),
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
                        iconRes = Res.drawable.ic_ui_text_size,
                        title = stringResource(Str.settings_text_size),
                        subtitle = stringResource(
                            Str.settings_text_size_subtitle,
                            (settings.textScale * 100).roundToInt(),
                        ),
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

            SettingsGroup(title = stringResource(Str.settings_group_highlights)) {
                SettingHeader(
                    iconRes = Res.drawable.ic_ui_sun,
                    title = stringResource(Str.settings_highlight_title),
                    subtitle = stringResource(Str.settings_highlight_subtitle),
                )
                HighlightColorPicker(
                    selected = settings.highlightColor,
                    onSelect = { choice ->
                        scope.launch { env.settingsRepository.setHighlightColor(choice) }
                    },
                )
            }

            SettingsGroup(title = stringResource(Str.settings_group_language)) {
                SettingHeader(
                    iconRes = Res.drawable.ic_ui_language,
                    title = stringResource(Str.settings_language),
                    subtitle = stringResource(Str.settings_language_subtitle),
                )
                Column(modifier = Modifier.selectableGroup()) {
                    AppLanguage.entries.forEach { option ->
                        LanguageOption(
                            label = option.nativeName ?: stringResource(Str.settings_language_system),
                            detail = if (option == AppLanguage.SYSTEM) {
                                // Which language "System default" lands on today,
                                // in its own name so it is recognisable.
                                AppLanguage.resolveSystem(systemLanguageTag()).nativeName
                            } else {
                                null
                            },
                            selected = settings.language == option,
                            onSelect = {
                                scope.launch { env.settingsRepository.setLanguage(option) }
                            },
                        )
                    }
                }
            }

            SettingsGroup(title = stringResource(Str.settings_group_profile)) {
                SettingHeader(
                    iconRes = Res.drawable.ic_ui_person,
                    title = stringResource(Str.settings_your_name),
                    subtitle = stringResource(Str.settings_your_name_subtitle),
                )
                OutlinedTextField(
                    value = editedName ?: settings.playerName,
                    onValueChange = { entered ->
                        editedName = entered
                        scope.launch { env.settingsRepository.setPlayerName(entered) }
                    },
                    placeholder = { Text(stringResource(Str.default_player_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if ((editedName ?: settings.playerName).isBlank()) {
                    Text(
                        text = stringResource(
                            Str.settings_name_empty_hint,
                            stringResource(Str.default_player_name),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingsGroup(title = stringResource(Str.settings_group_updates)) {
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
                        text = stringResource(
                            Str.settings_channel_blurb,
                            channel.blurb,
                            channel.label,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(
                            if (channel == UpdateChannel.DEV) {
                                Str.settings_channel_note_dev
                            } else {
                                Str.settings_channel_note_production
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // iOS installs come from a sideloading tool, not from inside the
                // app, so there is nothing to check or install from here.
                if (env.updater.supportsInAppUpdate) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                    SettingRow(
                        iconRes = Res.drawable.ic_ui_update,
                        title = stringResource(Str.settings_check_on_launch),
                        subtitle = stringResource(Str.settings_check_on_launch_subtitle),
                    ) {
                        Switch(
                            checked = settings.checkForUpdatesOnLaunch,
                            onCheckedChange = { enabled ->
                                scope.launch { env.settingsRepository.setCheckForUpdatesOnLaunch(enabled) }
                            },
                        )
                    }

                    PrimaryAction(
                        text = stringResource(Str.settings_check_now),
                        enabled = !updateBusy,
                        iconRes = Res.drawable.ic_ui_sync,
                    ) {
                        scope.launch {
                            updateBusy = true
                            updateStatus = AppText.get(Str.settings_checking_channel, channel.label)
                            when (val verdict = env.updater.check()) {
                                is UpdateVerdict.UpToDate -> {
                                    updateStatus = AppText.get(Str.settings_up_to_date, channel.label)
                                    pendingRelease = null
                                }

                                is UpdateVerdict.Install -> {
                                    pendingRelease = verdict.release
                                    updateStatus = AppText.get(Str.settings_version_available, verdict.release.tag)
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
                            text = stringResource(Str.settings_download_install, release.tag),
                            enabled = !updateBusy,
                            iconRes = Res.drawable.ic_ui_update,
                        ) {
                            scope.launch {
                                updateBusy = true
                                if (env.updater.needsInstallPermission()) {
                                    updateStatus = AppText.get(Str.settings_allow_installs)
                                    env.updater.requestInstallPermission()
                                } else {
                                    updateStatus = AppText.get(Str.settings_downloading)
                                    updateStatus = env.updater.downloadAndInstall(release).message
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
                if (env.isWeb) {
                    WebAppSettingsSection()
                }
            }

            SettingsGroup(title = "AI Inspector (MCP)") {
                if (env.supportsLocalMcp) {
                    val mcpStatus by env.mcpServerStatus.collectAsState()
                    var portInput by remember(settings.mcpServerPort) {
                        mutableStateOf(settings.mcpServerPort.toString())
                    }
                    var revealToken by remember { mutableStateOf(false) }

                    SettingRow(
                        iconRes = Res.drawable.ic_ui_bot,
                        title = "Local MCP Server",
                        subtitle = "Read-only game state inspector on 127.0.0.1 (Bearer token required).",
                    ) {
                        Switch(
                            checked = settings.mcpServerEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    if (enabled && settings.mcpAuthToken.isBlank()) {
                                        val generated = env.mcpTokenGenerator()
                                        if (generated.isNotBlank()) {
                                            env.settingsRepository.setMcpAuthToken(generated)
                                        }
                                    }
                                    env.settingsRepository.setMcpServerEnabled(enabled)
                                }
                            },
                        )
                    }

                    Text(
                        text = if (mcpStatus.isNotBlank()) "Status: $mcpStatus" else "Status: Stopped",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { raw -> portInput = raw.filter { it.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                val parsed = portInput.toIntOrNull()
                                if (parsed != null && parsed in Settings.MIN_MCP_PORT..Settings.MAX_MCP_PORT) {
                                    scope.launch { env.settingsRepository.setMcpServerPort(parsed) }
                                }
                            },
                        ) {
                            Text("Apply")
                        }
                    }

                    if (settings.mcpAuthToken.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (revealToken) settings.mcpAuthToken else "Bearer token: ••••••••••••",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { revealToken = !revealToken }) {
                                Text(if (revealToken) "Hide" else "Show")
                            }
                            TextButton(
                                onClick = {
                                    val generated = env.mcpTokenGenerator()
                                    if (generated.isNotBlank()) {
                                        scope.launch { env.settingsRepository.setMcpAuthToken(generated) }
                                    }
                                },
                            ) {
                                Text("Regenerate")
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }

                Text(
                    text = "To inspect a solo game on web or mobile, tap the Share icon in the game's top bar while connected to your online server to upload a snapshot for /mcp.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (env.onlineClient.isConfigured()) {
                var signedInUser by remember { mutableStateOf<AuthUser?>(null) }
                LaunchedEffect(settings.onlineServerUrl, settings.onlineAuthToken) {
                    signedInUser = runCatching { env.onlineClient.authStatus().user }.getOrNull()
                }
                signedInUser?.let { activeUser ->
                    SettingsGroup(title = "Account Security") {
                        MfaManagementCard(
                            env = env,
                            user = activeUser,
                            onUserUpdated = { signedInUser = it },
                        )
                    }
                }
            }
        }
    }
}

/** A grid of colour swatches, each labelled, with the chosen one ringed and ticked. */
@Composable
private fun HighlightColorPicker(selected: HighlightColor, onSelect: (HighlightColor) -> Unit) {
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HighlightColor.entries.chunked(3).forEach { rowOptions ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowOptions.forEach { option ->
                    val label = stringResource(option.label)
                    val isSelected = option == selected
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(option) })
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(option.toColor())
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                // A dark dot with a light rim reads on every swatch, light or dark.
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1B1C18))
                                        .border(2.dp, Color.White, CircleShape),
                                )
                            }
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
                // Keep the last row's swatches the same width as the full rows'.
                repeat(3 - rowOptions.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun LanguageOption(
    label: String,
    detail: String?,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) {
            Text(
                text = "($detail)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    iconRes: DrawableResource,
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
    iconRes: DrawableResource,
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
