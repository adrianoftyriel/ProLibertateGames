package org.prolibertate.games.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import org.prolibertate.games.settings.AppLanguage

/**
 * Applies [language] to everything below it, immediately and without restarting
 * the app: [stringResource] and [pluralStringResource] read [LocalAppStrings], and
 * non-composable code reads [AppText]. Works identically on Android and Desktop.
 */
@Composable
fun LocalizedApp(language: AppLanguage, content: @Composable () -> Unit) {
    val effective = language.effective()
    val source = remember(effective) {
        XmlStringSource.forLanguage(effective).also(AppText::install)
    }
    CompositionLocalProvider(LocalAppStrings provides source) {
        content()
    }
}
