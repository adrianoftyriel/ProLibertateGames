package org.prolibertate.games.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import org.prolibertate.games.R

/** Card-table green, which the board and table surfaces are drawn on. */
val FeltGreen = Color(0xFF1B5E20)
val FeltGreenDark = Color(0xFF0B3D12)
val Parchment = Color(0xFFF4EFE4)
val CardRed = Color(0xFFB3261E)
val CardBlack = Color(0xFF1C1B1F)

val AntiqueGold = Color(0xFF8C6914)
val ScorePositiveLight = Color(0xFF1B6E2A)
val ScorePositiveDark = Color(0xFF81C784)
val ScoreNegativeLight = Color(0xFFB3261E)
val ScoreNegativeDark = Color(0xFFEF9A9A)

/**
 * Uncial Antiqua — a Celtic uncial face, bundled under the SIL Open Font
 * License. See docs/licenses/UncialAntiqua-OFL.txt.
 */
val CelticFontFamily = FontFamily(Font(R.font.uncial_antiqua))

val TeamColours: List<Color> = listOf(
    Color(0xFF1565C0), // blue
    Color(0xFFC62828), // red
    Color(0xFF2E7D32), // green, only used with three teams
)

private val DarkColours = darkColorScheme(
    primary = Color(0xFF7BC67E),
    onPrimary = Color(0xFF00390A),
    primaryContainer = Color(0xFF1B4D21),
    onPrimaryContainer = Color(0xFFCDE7CC),
    secondary = Color(0xFFB9CCB4),
    onSecondary = Color(0xFF243423),
    secondaryContainer = Color(0xFF283226),
    onSecondaryContainer = Color(0xFFDCE7D8),
    tertiary = Color(0xFFE5C158),
    onTertiary = Color(0xFF3A2A00),
    tertiaryContainer = Color(0xFF553F00),
    onTertiaryContainer = Color(0xFFFCE29B),
    background = Color(0xFF10140F),
    onBackground = Color(0xFFE4E3DC),
    surface = Color(0xFF171C16),
    onSurface = Color(0xFFE4E3DC),
    surfaceVariant = Color(0xFF242B22),
    onSurfaceVariant = Color(0xFFC2C8BC),
    surfaceContainerLowest = Color(0xFF0C100B),
    surfaceContainerLow = Color(0xFF171C16),
    surfaceContainer = Color(0xFF1C221B),
    surfaceContainerHigh = Color(0xFF242B22),
    surfaceContainerHighest = Color(0xFF2D352B),
    outline = Color(0xFF8C9387),
    outlineVariant = Color(0xFF42493F),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

private val LightColours = lightColorScheme(
    primary = FeltGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDE7CC),
    onPrimaryContainer = Color(0xFF07210A),
    secondary = Color(0xFF52634F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E2D3),
    onSecondaryContainer = Color(0xFF1E261C),
    tertiary = AntiqueGold,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7E5B4),
    onTertiaryContainer = Color(0xFF2B1E00),
    background = Parchment,
    onBackground = Color(0xFF1B1C18),
    surface = Color(0xFFFBF8F1),
    onSurface = Color(0xFF1B1C18),
    surfaceVariant = Color(0xFFEAE4D6),
    onSurfaceVariant = Color(0xFF45483E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2E8),
    surfaceContainer = Color(0xFFF1ECE0),
    surfaceContainerHigh = Color(0xFFEBE5D8),
    surfaceContainerHighest = Color(0xFFE4DDD0),
    outline = Color(0xFF75796D),
    outlineVariant = Color(0xFFC8C2B4),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

val ProLibertateShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun ProLibertateTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColours else LightColours
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.surface.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = ProLibertateShapes,
        content = content,
    )
}
