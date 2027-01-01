package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle

/** Hints platform password managers and autofill services about a credential input field. */
enum class CredentialFieldType { USERNAME, PASSWORD, NEW_PASSWORD, OTP }

@Composable
expect fun Modifier.credentialAutofill(
    type: CredentialFieldType,
    onFill: (String) -> Unit,
): Modifier

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
expect fun PlatformLifecycleEffect(onStart: () -> Unit = {}, onStop: () -> Unit = {})

@Composable
expect fun KeepScreenOnEffect(enabled: Boolean)

@Composable
expect fun ConfigureSystemBars(
    darkTheme: Boolean,
    statusBarColor: Color,
    navigationBarColor: Color,
)

expect fun tightPlatformTextStyle(): PlatformTextStyle?

/**
 * Whether [rememberShareText] opens a native system share sheet rather than
 * copying the text to the clipboard.
 */
expect val supportsSystemShareSheet: Boolean

/**
 * Returns an action that shares plain text via the platform share sheet
 * (Android chooser, iOS share sheet) or copies it to the clipboard on desktop.
 * Returns true if the share action succeeded.
 */
@Composable
expect fun rememberShareText(): (subject: String, text: String) -> Boolean

/** Browser PWA install state (always non-promptable off web). */
data class WebInstallState(
    val canPrompt: Boolean = false,
    val isStandalone: Boolean = false,
)

/**
 * Returns the browser's PWA install state and a callback that triggers the
 * native install prompt if available (returning true when the prompt fired).
 */
@Composable
expect fun rememberWebInstallController(): Pair<WebInstallState, () -> Boolean>
