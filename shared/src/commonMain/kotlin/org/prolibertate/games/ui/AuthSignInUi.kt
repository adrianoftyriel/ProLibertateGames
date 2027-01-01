package org.prolibertate.games.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.prolibertate.games.PlgBuildInfo
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.LoginResponse
import org.prolibertate.games.net.online.MfaSetupResponse
import org.prolibertate.games.ui.theme.TartanAccentBar
import org.prolibertate.games.ui.theme.celticFontFamily

private sealed interface PendingMfaStep {
    data class Verify(val challengeToken: String) : PendingMfaStep
    data class Enroll(
        val challengeToken: String,
        val secret: String,
        val otpauthUri: String,
    ) : PendingMfaStep
}

/**
 * Reusable sign-in card supporting username/password (with Android autofill hints),
 * TOTP MFA verification, and forced MFA enrollment when required by server policy.
 */
@Composable
fun AuthSignInCard(
    env: AppEnv,
    setupRequired: Boolean,
    onSignedIn: (AuthUser) -> Unit,
    onError: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingMfa by remember { mutableStateOf<PendingMfaStep?>(null) }
    var copiedSecret by remember { mutableStateOf(false) }

    val handleLoginResponse: suspend (LoginResponse) -> Unit = { res ->
        when {
            res.mfaRequired && !res.challengeToken.isNullOrBlank() -> {
                otpCode = ""
                pendingMfa = PendingMfaStep.Verify(res.challengeToken)
            }
            res.mfaEnrollmentRequired && !res.challengeToken.isNullOrBlank() -> {
                otpCode = ""
                copiedSecret = false
                pendingMfa = PendingMfaStep.Enroll(
                    challengeToken = res.challengeToken,
                    secret = res.totpSecret.orEmpty(),
                    otpauthUri = res.otpauthUri.orEmpty(),
                )
            }
            res.user != null -> {
                if (!env.isWeb && !res.token.isNullOrBlank()) {
                    env.settingsRepository.setOnlineAuthToken(res.token)
                }
                pendingMfa = null
                password = ""
                otpCode = ""
                onSignedIn(res.user)
            }
            else -> onError("Unexpected sign-in response from server.")
        }
    }

    val submitCredentials: () -> Unit = {
        if (!busy && username.isNotBlank() && password.isNotBlank()) {
            scope.launch {
                busy = true
                onError(null)
                runCatching {
                    val res = env.onlineClient.login(username, password)
                    handleLoginResponse(res)
                }.onFailure { err ->
                    onError(err.message ?: "Sign-in failed.")
                }
                busy = false
            }
        }
    }

    val submitMfa: () -> Unit = {
        val step = pendingMfa
        if (!busy && step != null && otpCode.isNotBlank()) {
            scope.launch {
                busy = true
                onError(null)
                runCatching {
                    val res = when (step) {
                        is PendingMfaStep.Verify -> env.onlineClient.verifyMfa(step.challengeToken, otpCode)
                        is PendingMfaStep.Enroll -> env.onlineClient.enrollMfaDuringLogin(step.challengeToken, otpCode)
                    }
                    handleLoginResponse(res)
                }.onFailure { err ->
                    onError(err.message ?: "Invalid authenticator code.")
                }
                busy = false
            }
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (val step = pendingMfa) {
                null -> {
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .credentialAutofill(CredentialFieldType.USERNAME) { username = it },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .credentialAutofill(CredentialFieldType.PASSWORD) { password = it },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitCredentials() }),
                    )
                    Button(
                        enabled = username.isNotBlank() && password.isNotBlank() && !busy,
                        onClick = submitCredentials,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (busy) "Signing in…" else "Sign In")
                    }
                }

                is PendingMfaStep.Verify -> {
                    Text(
                        text = "Authenticator Code",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Enter the 6-digit OTP code from your authenticator app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { raw -> otpCode = raw.filter { it.isDigit() }.take(6) },
                        label = { Text("6-digit code") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .credentialAutofill(CredentialFieldType.OTP) { otpCode = it.filter { c -> c.isDigit() }.take(6) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitMfa() }),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { pendingMfa = null; otpCode = ""; onError(null) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Back") }
                        Button(
                            enabled = otpCode.length == 6 && !busy,
                            onClick = submitMfa,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (busy) "Verifying…" else "Verify") }
                    }
                }

                is PendingMfaStep.Enroll -> {
                    Text(
                        text = "Set Up MFA",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Server policy requires two-factor authentication. Add this setup key to your authenticator app, then enter the 6-digit code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Setup key (Base32):", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = step.secret,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            clipboard.setText(AnnotatedString(step.secret))
                            copiedSecret = true
                        }) {
                            Text(if (copiedSecret) "Copied Key" else "Copy Key")
                        }
                        if (step.otpauthUri.isNotBlank()) {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(step.otpauthUri)) }) {
                                Text("Copy URI")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = otpCode,
                        onValueChange = { raw -> otpCode = raw.filter { it.isDigit() }.take(6) },
                        label = { Text("6-digit confirmation code") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .credentialAutofill(CredentialFieldType.OTP) { otpCode = it.filter { c -> c.isDigit() }.take(6) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitMfa() }),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { pendingMfa = null; otpCode = ""; onError(null) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Back") }
                        Button(
                            enabled = otpCode.length == 6 && !busy,
                            onClick = submitMfa,
                            modifier = Modifier.weight(1f),
                        ) { Text(if (busy) "Enabling…" else "Enable & Sign In") }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen login gate shown on web builds so no part of the web application
 * (solo games, menus, scorekeeper, settings, or multiplayer) is accessible unauthenticated.
 */
@Composable
fun WebAuthGateScreen(
    env: AppEnv,
    loading: Boolean,
    setupRequired: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onSignedIn: (AuthUser) -> Unit,
    onError: (String?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TartanAccentBar()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = PlgBuildInfo.APP_NAME,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = celticFontFamily()),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                error?.let { msg ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = msg,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                } else {
                    AuthSignInCard(
                        env = env,
                        setupRequired = setupRequired,
                        onSignedIn = onSignedIn,
                        onError = onError,
                    )
                }
                WebAppMenuButtons(compact = true)
            }
        }
    }
}

/** Lets a signed-in user opt into or disable TOTP MFA (subject to server policy). */
@Composable
fun MfaManagementCard(
    env: AppEnv,
    user: AuthUser,
    onUserUpdated: (AuthUser) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var setupData by remember { mutableStateOf<MfaSetupResponse?>(null) }
    var code by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var currentTotpCode by remember { mutableStateOf("") }
    var disablePassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Two-Factor Authentication (MFA)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = when {
                    user.mfaEnabled && user.mfaRequiredByPolicy -> "Enabled (required by server policy)."
                    user.mfaEnabled -> "Enabled for your account."
                    user.mfaRequiredByPolicy -> "Required by server policy — set up an authenticator app."
                    else -> "Optional — add an authenticator app (TOTP) for extra security."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }

            val activeSetup = setupData
            if (activeSetup != null) {
                Text(activeSetup.secret, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(activeSetup.secret)) }) {
                        Text("Copy Key")
                    }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(activeSetup.otpauthUri)) }) {
                        Text("Copy URI")
                    }
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { raw -> code = raw.filter { it.isDigit() }.take(6) },
                    label = { Text("New 6-digit authenticator code") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .credentialAutofill(CredentialFieldType.OTP) { code = it.filter { c -> c.isDigit() }.take(6) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { setupData = null; code = "" }) {
                        Text("Cancel")
                    }
                    Button(
                        enabled = code.length == 6 && !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                runCatching {
                                    env.onlineClient.confirmMfa(
                                        code = code,
                                        currentPassword = if (user.mfaEnabled) currentPassword else "",
                                        currentTotpCode = if (user.mfaEnabled) currentTotpCode else "",
                                    )
                                }
                                    .onSuccess {
                                        val replaced = user.mfaEnabled
                                        setupData = null
                                        code = ""
                                        currentPassword = ""
                                        currentTotpCode = ""
                                        isError = false
                                        message = if (replaced) "MFA rotated. Other sessions signed out." else "MFA enabled."
                                        onUserUpdated(it)
                                    }
                                    .onFailure {
                                        isError = true
                                        message = it.message ?: "Invalid code."
                                    }
                                busy = false
                            }
                        },
                    ) { Text("Confirm") }
                }
            } else if (!user.mfaEnabled) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { env.onlineClient.setupMfa() }
                                .onSuccess { setupData = it; code = "" }
                                .onFailure { isError = true; message = it.message ?: "Could not start MFA setup." }
                            busy = false
                        }
                    },
                ) { Text("Enable MFA") }
            } else {
                Text(
                    "To replace your authenticator app, verify your current password and code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it },
                    label = { Text("Current password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .credentialAutofill(CredentialFieldType.PASSWORD) { currentPassword = it },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                )
                OutlinedTextField(
                    value = currentTotpCode,
                    onValueChange = { raw -> currentTotpCode = raw.filter { it.isDigit() }.take(6) },
                    label = { Text("Current 6-digit code") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .credentialAutofill(CredentialFieldType.OTP) { currentTotpCode = it.filter { c -> c.isDigit() }.take(6) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
                )
                OutlinedButton(
                    enabled = currentPassword.isNotBlank() && currentTotpCode.length == 6 && !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching {
                                env.onlineClient.setupMfa(
                                    currentPassword = currentPassword,
                                    currentTotpCode = currentTotpCode,
                                )
                            }
                                .onSuccess { setupData = it; code = "" }
                                .onFailure { isError = true; message = it.message ?: "Could not start MFA replacement." }
                            busy = false
                        }
                    },
                ) { Text("Replace Authenticator") }

                if (!user.mfaRequiredByPolicy) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    OutlinedTextField(
                        value = disablePassword,
                        onValueChange = { disablePassword = it },
                        label = { Text("Password to disable MFA") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .credentialAutofill(CredentialFieldType.PASSWORD) { disablePassword = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    )
                    OutlinedButton(
                        enabled = disablePassword.isNotBlank() && !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                runCatching { env.onlineClient.disableMfa(disablePassword) }
                                    .onSuccess {
                                        disablePassword = ""
                                        isError = false
                                        message = "MFA disabled."
                                        onUserUpdated(it)
                                    }
                                    .onFailure {
                                        isError = true
                                        message = it.message ?: "Could not disable MFA."
                                    }
                                busy = false
                            }
                        },
                    ) { Text("Disable MFA") }
                }
            }
        }
    }
}
