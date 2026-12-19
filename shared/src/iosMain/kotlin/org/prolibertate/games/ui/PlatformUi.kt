package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillEnterForegroundNotification

/** iOS has no back button; every screen that needs one draws its own. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

/**
 * Foreground and background, as Android's ON_START and ON_STOP: [onStart] runs
 * at once when the app is already in front, as a freshly added Android
 * lifecycle observer does.
 */
@Composable
actual fun PlatformLifecycleEffect(onStart: () -> Unit, onStop: () -> Unit) {
    val currentOnStart by rememberUpdatedState(onStart)
    val currentOnStop by rememberUpdatedState(onStop)
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val foreground = center.addObserverForName(
            name = UIApplicationWillEnterForegroundNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> currentOnStart() }
        val background = center.addObserverForName(
            name = UIApplicationDidEnterBackgroundNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ -> currentOnStop() }
        if (UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground) {
            currentOnStart()
        }
        onDispose {
            center.removeObserver(foreground)
            center.removeObserver(background)
        }
    }
}

@Composable
actual fun KeepScreenOnEffect(enabled: Boolean) {
    DisposableEffect(enabled) {
        UIApplication.sharedApplication.idleTimerDisabled = enabled
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}

/**
 * Nothing to do: the status bar and home indicator float over the Compose
 * content, which keeps clear of them through its window insets.
 */
@Composable
actual fun ConfigureSystemBars(
    darkTheme: Boolean,
    statusBarColor: Color,
    navigationBarColor: Color,
) = Unit

actual fun tightPlatformTextStyle(): PlatformTextStyle? = null
