package org.prolibertate.games.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.engine.SeatColour
import org.prolibertate.games.game.engine.isUnnamedSeat
import org.prolibertate.games.i18n.stringResource

/** The colour as a Compose [Color]. */
val SeatColour.color: Color get() = Color(argb)

/** Text that reads on top of the colour, for a label drawn over a swatch. */
val SeatColour.onColor: Color
    get() = if (this == SeatColour.WHITE || this == SeatColour.GOLD) Color(0xFF1B1B1B) else Color.White

/** "Blue", read through the composition's language so a live language switch repaints it. */
@Composable
fun SeatColour.nameText(): String = stringResource(nameKey)

/** "blue team", lower case, for a sentence that supplies its own article. */
@Composable
fun SeatColour.teamPhraseText(): String = stringResource(teamKey)

/** "Blue team", capitalised, for a line of its own. */
@Composable
fun SeatColour.teamLabelText(): String = teamPhraseText().replaceFirstChar { it.uppercase() }

/** A seat's name: what was typed, or its colour when nothing was. */
@Composable
fun seatNameText(name: String, colour: SeatColour): String =
    if (isUnnamedSeat(name)) colour.nameText() else name.trim()

/**
 * A filled dot in a seat or team colour. Pale colours (White) get an outline so
 * the dot still shows on a light card. Pair it with the colour's name wherever
 * there is room: colour must not be the only cue.
 */
@Composable
fun ColourDot(colour: SeatColour, modifier: Modifier = Modifier, size: Dp = 12.dp) {
    Row(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(colour.color)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
    ) {}
}

/** A colour dot followed by [text] (usually the colour's own name, or a typed player name). */
@Composable
fun ColourChip(
    colour: SeatColour,
    text: String,
    modifier: Modifier = Modifier,
    dotSize: Dp = 12.dp,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ColourDot(colour, size = dotSize)
        Text(text = text, style = style, fontWeight = fontWeight, color = color)
        trailing()
    }
}
