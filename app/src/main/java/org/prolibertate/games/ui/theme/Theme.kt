package org.prolibertate.games.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import org.prolibertate.games.BuildConfig

/** Card-table green, which the board and table surfaces are drawn on. */
val FeltGreen = Color(0xFF1B5E20)
val FeltGreenDark = Color(0xFF0B3D12)
val Parchment = Color(0xFFF4EFE4)
val CardRed = Color(0xFFB3261E)
val CardBlack = Color(0xFF1C1B1F)

/**
 * The brand palette for Pilgrims of Katan — original and neutral, shared by
 * every game in the catalogue. Slate blue on production, deep green on dev, so
 * the two installs are told apart at a glance; both must stay in step with the
 * resValues in app/build.gradle.kts or the icon and the splash it opens on
 * would be different brands.
 *
 * The upstream shipped a clan tartan here. This project carries no clan or
 * third-party trade dress (WALA-118).
 */
val BrandField: Color = if (BuildConfig.DEV_BUILD) Color(0xFF2A6B54) else Color(0xFF2B4A78)
val BrandDeep: Color = if (BuildConfig.DEV_BUILD) Color(0xFF153B2F) else Color(0xFF182A44)

/** The parchment accent: the emblem on the icon, the second line of the splash. */
val BrandAccent: Color = Color(0xFFEFD9A4)

/**
 * Accents used *inside* a game table — a highlight, a held die, a danger mark.
 * Deliberately channel-free: what a game shows must not change with which
 * install it is running in. Values unchanged from the upstream, so the games
 * themselves look exactly as they did.
 */
val AccentRed = Color(0xFFE01B24)
val AccentGold = Color(0xFFF2C518)

val TeamColours: List<Color> = listOf(
    Color(0xFF1565C0), // blue
    Color(0xFFC62828), // red
    Color(0xFF2E7D32), // green, only used with three teams
)

private val DarkColours = darkColorScheme(
    primary = Color(0xFF7BC67E),
    onPrimary = Color(0xFF00390A),
    secondary = Color(0xFFB9CCB4),
    background = Color(0xFF10140F),
    surface = Color(0xFF1A1F18),
    surfaceVariant = Color(0xFF2A2F27),
)

private val LightColours = lightColorScheme(
    primary = FeltGreen,
    onPrimary = Color.White,
    secondary = Color(0xFF52634F),
    background = Parchment,
    surface = Color(0xFFFBF8F1),
    surfaceVariant = Color(0xFFE0E4D8),
)

@Composable
fun PilgrimsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColours else LightColours,
        content = content,
    )
}
