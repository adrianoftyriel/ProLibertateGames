package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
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
