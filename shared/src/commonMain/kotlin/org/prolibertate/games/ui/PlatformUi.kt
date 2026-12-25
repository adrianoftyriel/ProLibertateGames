package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle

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
