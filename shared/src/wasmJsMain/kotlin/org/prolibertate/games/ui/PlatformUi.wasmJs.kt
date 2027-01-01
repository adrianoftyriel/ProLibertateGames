package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.events.Event

@Composable
actual fun Modifier.credentialAutofill(
    type: CredentialFieldType,
    onFill: (String) -> Unit,
): Modifier = this

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    DisposableEffect(enabled, onBack) {
        if (!enabled) return@DisposableEffect onDispose {}
        val listener: (Event) -> Unit = { onBack() }
        window.addEventListener("popstate", listener)
        onDispose { window.removeEventListener("popstate", listener) }
    }
}

@Composable
actual fun PlatformLifecycleEffect(onStart: () -> Unit, onStop: () -> Unit) {
    DisposableEffect(onStart, onStop) {
        val listener: (Event) -> Unit = {
            if (isDocumentHidden()) onStop() else onStart()
        }
        document.addEventListener("visibilitychange", listener)
        onDispose { document.removeEventListener("visibilitychange", listener) }
    }
}

private fun isDocumentHidden(): Boolean = js("Boolean(document.hidden)")

@Composable
actual fun KeepScreenOnEffect(enabled: Boolean) {
    // No-op on browsers without explicit user gesture Wake Lock support.
}

@Composable
actual fun ConfigureSystemBars(
    darkTheme: Boolean,
    statusBarColor: Color,
    navigationBarColor: Color,
) = Unit

actual fun tightPlatformTextStyle(): PlatformTextStyle? = null

actual val supportsSystemShareSheet: Boolean = false

@Composable
actual fun rememberShareText(): (subject: String, text: String) -> Boolean {
    val clipboard = LocalClipboardManager.current
    return remember(clipboard) {
        { _, text ->
            runCatching {
                clipboard.setText(AnnotatedString(text))
                true
            }.getOrDefault(false)
        }
    }
}

private fun plgCanInstallPrompt(): Boolean =
    js("Boolean(window.__plgCanInstallPrompt && window.__plgCanInstallPrompt())")

private fun plgIsStandalone(): Boolean =
    js("Boolean(window.__plgIsStandalone && window.__plgIsStandalone())")

private fun plgTriggerInstall(): Boolean =
    js("Boolean(window.__plgTriggerInstall && window.__plgTriggerInstall())")

@Composable
actual fun rememberWebInstallController(): Pair<WebInstallState, () -> Boolean> {
    var state by remember {
        mutableStateOf(
            WebInstallState(
                canPrompt = runCatching { plgCanInstallPrompt() }.getOrDefault(false),
                isStandalone = runCatching { plgIsStandalone() }.getOrDefault(false),
            ),
        )
    }
    DisposableEffect(Unit) {
        val listener: (Event) -> Unit = {
            state = WebInstallState(
                canPrompt = runCatching { plgCanInstallPrompt() }.getOrDefault(false),
                isStandalone = runCatching { plgIsStandalone() }.getOrDefault(false),
            )
        }
        window.addEventListener("plg-install-state", listener)
        window.addEventListener("appinstalled", listener)
        onDispose {
            window.removeEventListener("plg-install-state", listener)
            window.removeEventListener("appinstalled", listener)
        }
    }
    val trigger: () -> Boolean = remember {
        { runCatching { plgTriggerInstall() }.getOrDefault(false) }
    }
    return state to trigger
}
