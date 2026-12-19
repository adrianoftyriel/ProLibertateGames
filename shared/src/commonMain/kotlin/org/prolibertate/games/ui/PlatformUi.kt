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
