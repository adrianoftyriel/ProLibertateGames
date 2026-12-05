package org.prolibertate.games.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import org.prolibertate.games.settings.AppLanguage

/**
 * Applies [language] to everything below it, immediately and without restarting
 * the activity: `stringResource` reads `LocalContext.current.resources`, so
 * swapping the context swaps every string, and the new configuration carries
 * the locale to anything that formats numbers or dates. Works on API 24 and up
 * because it does not depend on the per-app language API (API 33).
 */
@Composable
fun LocalizedApp(language: AppLanguage, content: @Composable () -> Unit) {
    val base = LocalContext.current
    // Keyed on the phone's own configuration too, so a SYSTEM choice follows
    // the phone if its language changes while the app is open.
    val system = LocalConfiguration.current
    val localized = remember(base, system, language) { base.localizedFor(language) }
    val configuration = remember(localized) { localized.resources.configuration }
    // Installed during composition, before anything below reads it. remember
    // must return a value, so it hands back the source it installed.
    remember(localized) {
        ResourcesStringSource(localized.resources, language.locale()).also(AppText::install)
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides configuration,
    ) {
        content()
    }
}
