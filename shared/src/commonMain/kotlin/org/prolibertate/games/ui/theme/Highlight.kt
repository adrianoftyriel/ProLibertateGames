package org.prolibertate.games.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import org.prolibertate.games.settings.HighlightColor

fun HighlightColor.toColor(): Color = Color(argb)

/**
 * The user's highlight colour. Every outline, ring or tint that says "you can
 * play or tap this" reads it from here, so the Settings choice reaches every
 * game without being threaded through each screen.
 */
val LocalHighlightColor = staticCompositionLocalOf { HighlightColor.DEFAULT.toColor() }

/** Marks a chip a one-eyed jack would remove. Fixed, so a removal never looks like a placement. */
val HighlightRemoveColor = Color(HighlightColor.REMOVE_ARGB)
