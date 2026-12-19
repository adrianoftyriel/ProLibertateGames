package org.prolibertate.games.ui.game

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.prolibertate.games.ui.common.CARD_ASPECT
import org.prolibertate.games.ui.common.HAND_DEFAULT_GAP
import org.prolibertate.games.ui.common.HAND_MIN_CARD_WIDTH
import org.prolibertate.games.ui.common.HAND_MIN_STEP
import org.prolibertate.games.ui.common.computeHandLayout

/**
 * A hand of cards that is never cut off by the screen.
 *
 * Measures the space it is actually given and lets [computeHandLayout] pick the
 * card size and overlap: cards shrink with both the width and the height on
 * offer, overlap once they no longer fit side by side, and only scroll as a
 * last resort, with padding at each end that keeps the first and last card (and
 * a lifted or tilted one) fully inside the scrolled content.
 *
 * [preferredCardWidth] is the size on a roomy screen. [cardContent] draws one
 * card at the width it is handed; apply any tilt in it, and set the matching
 * [tiltDegrees] so room is reserved for the overhang.
 */
@Composable
fun <T> CardHand(
    cards: List<T>,
    preferredCardWidth: Dp,
    modifier: Modifier = Modifier,
    liftFraction: Float = 0f,
    tiltDegrees: Float = 0f,
    gap: Dp = HAND_DEFAULT_GAP.dp,
    minCardWidth: Dp = HAND_MIN_CARD_WIDTH.dp,
    minStep: Dp = HAND_MIN_STEP.dp,
    isSelected: (T) -> Boolean = { false },
    cardContent: @Composable (card: T, width: Dp) -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val layout = computeHandLayout(
            availableWidth = maxWidth.value,
            availableHeight = maxHeight.value,
            count = cards.size,
            preferredCardWidth = preferredCardWidth.value,
            aspect = CARD_ASPECT,
            minCardWidth = minCardWidth.value,
            minStep = minStep.value,
            liftFraction = liftFraction,
            tiltDegrees = tiltDegrees,
            gap = gap.value,
        )
        val scroll = rememberScrollState()
        val outer = if (layout.scrolls) Modifier.fillMaxWidth().horizontalScroll(scroll) else Modifier.fillMaxWidth()
        Box(modifier = outer, contentAlignment = Alignment.TopStart) {
            Box(
                modifier = Modifier
                    .width(layout.contentWidth.dp)
                    .height(layout.contentHeight.dp),
            ) {
                cards.forEachIndexed { index, card ->
                    val selected = isSelected(card)
                    Box(
                        modifier = Modifier
                            .offset(x = layout.cardLeft(index).dp, y = layout.cardTop(selected && liftFraction > 0f).dp)
                            .zIndex(if (selected) 100f else index.toFloat()),
                    ) {
                        cardContent(card, layout.cardWidth.dp)
                    }
                }
            }
        }
    }
}
