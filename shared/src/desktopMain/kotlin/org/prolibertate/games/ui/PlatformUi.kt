package org.prolibertate.games.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle

@Composable
actual fun Modifier.credentialAutofill(
    type: CredentialFieldType,
    onFill: (String) -> Unit,
): Modifier = this

class DesktopBackDispatcher {
    private class Entry(val isEnabled: () -> Boolean, val onBack: () -> Unit)
    private val entries = mutableListOf<Entry>()

    internal fun register(isEnabled: () -> Boolean, onBack: () -> Unit): () -> Unit {
        val entry = Entry(isEnabled, onBack)
        entries += entry
        return { entries.remove(entry) }
    }

    fun dispatch(): Boolean {
        val target = entries.lastOrNull { it.isEnabled() } ?: return false
        target.onBack()
        return true
    }
}

class DesktopLifecycleCallbacks {
    private class Listener(val onStart: () -> Unit, val onStop: () -> Unit)
    private val listeners = mutableListOf<Listener>()

    internal fun register(onStart: () -> Unit, onStop: () -> Unit): () -> Unit {
        val listener = Listener(onStart, onStop)
        listeners += listener
        return { listeners.remove(listener) }
    }

    fun notifyStart() {
        listeners.toList().forEach { it.onStart() }
    }

    fun notifyStop() {
        listeners.toList().forEach { it.onStop() }
    }
}

val LocalDesktopBackDispatcher = staticCompositionLocalOf<DesktopBackDispatcher?> { null }
val LocalDesktopLifecycleCallbacks = staticCompositionLocalOf<DesktopLifecycleCallbacks?> { null }

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val dispatcher = LocalDesktopBackDispatcher.current ?: return
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnBack by rememberUpdatedState(onBack)
    DisposableEffect(dispatcher) {
        val unregister = dispatcher.register(
            isEnabled = { currentEnabled },
            onBack = { currentOnBack() },
        )
        onDispose { unregister() }
    }
}

@Composable
actual fun PlatformLifecycleEffect(onStart: () -> Unit, onStop: () -> Unit) {
    val callbacks = LocalDesktopLifecycleCallbacks.current
    val currentOnStart by rememberUpdatedState(onStart)
    val currentOnStop by rememberUpdatedState(onStop)
    val unregisterHolder = remember { arrayOfNulls<() -> Unit>(1) }
    DisposableEffect(callbacks) {
        unregisterHolder[0] = callbacks?.register(
            onStart = { currentOnStart() },
            onStop = { currentOnStop() },
        )
        onDispose {
            unregisterHolder[0]?.invoke()
            currentOnStop()
        }
    }
}

@Composable
actual fun KeepScreenOnEffect(enabled: Boolean) = Unit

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
            runCatching { clipboard.setText(AnnotatedString(text)) }.isSuccess
        }
    }
}

@Composable
actual fun rememberWebInstallController(): Pair<WebInstallState, () -> Boolean> =
    remember { WebInstallState() to { false } }
