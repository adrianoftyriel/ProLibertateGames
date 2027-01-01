package org.prolibertate.games.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.PlatformTextStyle
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun Modifier.credentialAutofill(
    type: CredentialFieldType,
    onFill: (String) -> Unit,
): Modifier {
    val currentOnFill by rememberUpdatedState(onFill)
    val autofillTypes = remember(type) {
        when (type) {
            CredentialFieldType.USERNAME -> listOf(AutofillType.Username)
            CredentialFieldType.PASSWORD -> listOf(AutofillType.Password)
            CredentialFieldType.NEW_PASSWORD -> listOf(AutofillType.NewPassword)
            CredentialFieldType.OTP -> listOf(AutofillType.SmsOtpCode)
        }
    }
    val autofillNode = remember(autofillTypes) {
        AutofillNode(
            autofillTypes = autofillTypes,
            onFill = { value -> currentOnFill(value) },
        )
    }
    val autofill = LocalAutofill.current
    val autofillTree = LocalAutofillTree.current
    DisposableEffect(autofillTree, autofillNode) {
        autofillTree += autofillNode
        onDispose { autofillTree.children.remove(autofillNode.id) }
    }
    return this
        .onGloballyPositioned { coords ->
            autofillNode.boundingBox = coords.boundsInWindow()
        }
        .onFocusChanged { focusState ->
            if (focusState.isFocused) {
                autofill?.requestAutofillForNode(autofillNode)
            } else {
                autofill?.cancelAutofillForNode(autofillNode)
            }
        }
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun PlatformLifecycleEffect(onStart: () -> Unit, onStop: () -> Unit) {
    val currentOnStart by rememberUpdatedState(onStart)
    val currentOnStop by rememberUpdatedState(onStop)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> currentOnStart()
                Lifecycle.Event.ON_STOP -> currentOnStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
actual fun KeepScreenOnEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
actual fun ConfigureSystemBars(
    darkTheme: Boolean,
    statusBarColor: Color,
    navigationBarColor: Color,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = statusBarColor.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = navigationBarColor.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
}

actual fun tightPlatformTextStyle(): PlatformTextStyle? =
    PlatformTextStyle(includeFontPadding = false)

actual val supportsSystemShareSheet: Boolean = true

@Composable
actual fun rememberShareText(): (subject: String, text: String) -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        { subject, text ->
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(send, subject.ifBlank { null }).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(chooser) }.isSuccess
        }
    }
}

@Composable
actual fun rememberWebInstallController(): Pair<WebInstallState, () -> Boolean> =
    remember { WebInstallState() to { false } }
