package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.Resource

/*
 * Stateless building blocks for the Katan screen.
 *
 * Every composable here takes plain values and reports events through lambdas;
 * none of them holds game state or touches the controller, so each can be
 * restyled, re-laid-out or replaced on its own. Colours and proportions come
 * from [CatanStyle] and wording from [CatanText].
 */

// ---------------------------------------------------------------------------
// Resource tile
// ---------------------------------------------------------------------------

/**
 * One resource as a coloured tile with its count. The hand, the discard picker
 * and the trade pickers all use this, so a resource looks the same everywhere.
 */
@Composable
fun ResourceTile(
    resource: Resource,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    style: CatanStyle = LocalCatanStyle.current,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp)
            .clip(shape)
            .background(style.resource.getValue(resource).copy(alpha = if (enabled) 1f else 0.4f))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color.White else Color(0x33000000),
                shape = shape,
            )
            .then(if (onClick != null && enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = count.toString(),
            color = style.resourceInk,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
        )
        Text(
            text = CatanText.resource(resource),
            color = style.resourceInk,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}

/** The local player's cards: one tile per resource, in a row that wraps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanHand(
    state: CatanState,
    seat: Int,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Resource.entries.forEach { resource ->
            ResourceTile(resource, state.resources[seat][resource] ?: 0)
        }
    }
}

// ---------------------------------------------------------------------------
// Players
// ---------------------------------------------------------------------------

/**
 * One player's public standing: colour, name, points, how many cards they hold
 * (not which), and — in the roomier layout — development cards, knights and
 * their longest road.
 *
 * **Fixed height.** Every line is always present (blank when there is nothing to
 * say) and never wraps, so the card is the same height whatever the game is
 * doing. The board is given whatever room is left, so anything that made this
 * card taller or shorter would rescale the island under the player's thumb.
 *
 * [points] is passed in rather than computed here because the local player's
 * own count includes hidden victory-point cards and everyone else's does not;
 * the screen decides which. [compact] is the narrow portrait strip (four cards
 * across a phone); the default has room for the detail lines.
 */
@Composable
fun CatanPlayerCard(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    points: Int,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
    compact: Boolean = false,
) {
    val onTurn = state.turn == seat && state.phase != CatanPhase.GAME_OVER
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(
                width = if (onTurn) 3.dp else 1.dp,
                color = if (onTurn) MaterialTheme.colorScheme.primary else Color(0x22000000),
                shape = shape,
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(style.seats[seat % style.seats.size])
                    .border(1.dp, style.pieceOutline, CircleShape),
            )
            CardLine(seats.label(seat), MaterialTheme.typography.labelLarge, FontWeight.Bold)
        }
        CardLine("$points VP", MaterialTheme.typography.titleMedium, FontWeight.Bold)
        if (compact) {
            CardLine("${state.resourceCount(seat)} cards", MaterialTheme.typography.bodySmall)
        } else {
            CardLine(
                "${state.resourceCount(seat)} cards · ${state.devHandCounts[seat]} dev",
                MaterialTheme.typography.bodySmall,
            )
            CardLine(
                "Knights ${state.knightsPlayed[seat]} · Road ${CatanRules.longestRoadFor(state, seat)}",
                MaterialTheme.typography.bodySmall,
            )
        }
        val awards = buildList {
            if (state.longestRoadOwner == seat) add(if (compact) "Road" else "Longest road")
            if (state.largestArmyOwner == seat) add(if (compact) "Army" else "Largest army")
        }
        // Always drawn, so the card does not grow when somebody takes an award.
        CardLine(
            text = awards.joinToString(" · ").ifEmpty { BLANK },
            style = MaterialTheme.typography.labelSmall,
            weight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** A non-breaking space: a line of text with nothing in it, still one line tall. */
private const val BLANK = "\u00A0"

/** One line of a player card: never wraps, so the card's height cannot change. */
@Composable
private fun CardLine(
    text: String,
    style: TextStyle,
    weight: FontWeight? = null,
    color: Color = Color.Unspecified,
) {
    Text(
        text = text,
        style = style,
        fontWeight = weight,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

// ---------------------------------------------------------------------------
// Dice
// ---------------------------------------------------------------------------

/** The two dice as last rolled, with their total. Blank until the first roll. */
@Composable
fun CatanDice(dice: List<Int>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shown = if (dice.size == 2) dice else listOf(null, null)
        shown.forEach { value ->
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0x55000000), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = value?.toString() ?: "–",
                    color = Color(0xFF1C1B1F),
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // Always drawn ("= –" before the first roll) so the row never changes width.
        Text(
            text = if (dice.size == 2) "= ${dice.sum()}" else "= –",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

// ---------------------------------------------------------------------------
// Actions
// ---------------------------------------------------------------------------

/** What the action bar offers right now. Built by the screen from [CatanInteraction]. */
data class CatanActions(
    val canRoll: Boolean = false,
    val canBuild: Set<BuildKind> = emptySet(),
    val building: BuildKind? = null,
    val canBuyCard: Boolean = false,
    val canPlayCard: Boolean = false,
    val canTrade: Boolean = false,
    val canEndTurn: Boolean = false,
    val canEndFreeRoads: Boolean = false,
    /** A setup settlement is chosen and a different one may still be picked. */
    val canRepickSetup: Boolean = false,
)

/**
 * The buttons for whatever the player can do now. Pure display: every press is a lambda.
 *
 * **The bar never changes size.** The top row holds the one "primary" action
 * (roll, end turn, done with roads, cancel) and keeps its height when it is
 * empty; the second row is always all six buttons, greyed out when they do not
 * apply. Buttons appearing and disappearing used to resize this area and, with
 * it, the board above — so nothing here may be conditionally *present*, only
 * conditionally *enabled*.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanActionBar(
    actions: CatanActions,
    onRoll: () -> Unit,
    onBuild: (BuildKind?) -> Unit,
    onBuyCard: () -> Unit,
    onPlayCard: () -> Unit,
    onTrade: () -> Unit,
    onEndTurn: () -> Unit,
    onEndFreeRoads: () -> Unit,
    onRepickSetup: () -> Unit,
    modifier: Modifier = Modifier,
    /** Small screens: fold Road / Settlement / City into one "Build" button with a menu. */
    compact: Boolean = false,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(PRIMARY_ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (actions.canRoll) Button(onClick = onRoll) { Text(CatanText.ROLL) }
            if (actions.canRepickSetup) OutlinedButton(onClick = onRepickSetup) { Text(CatanText.CANCEL) }
            if (actions.canEndFreeRoads) Button(onClick = onEndFreeRoads) { Text(CatanText.STOP_ROADS) }
            if (actions.canEndTurn) Button(onClick = onEndTurn) { Text(CatanText.END_TURN) }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (compact) {
                BuildMenuButton(actions, onBuild)
            } else {
                BuildButton(BuildKind.ROAD, CatanText.ROAD, CatanText.ROAD_COST, actions, onBuild)
                BuildButton(BuildKind.SETTLEMENT, CatanText.SETTLEMENT, CatanText.SETTLEMENT_COST, actions, onBuild)
                BuildButton(BuildKind.CITY, CatanText.CITY, CatanText.CITY_COST, actions, onBuild)
            }
            OutlinedButton(onClick = onBuyCard, enabled = actions.canBuyCard) {
                LabelWithCost(CatanText.BUY_CARD, CatanText.DEV_COST)
            }
            OutlinedButton(onClick = onPlayCard, enabled = actions.canPlayCard) {
                LabelWithCost(CatanText.PLAY_CARD, CatanText.NO_COST)
            }
            OutlinedButton(onClick = onTrade, enabled = actions.canTrade) {
                LabelWithCost(CatanText.TRADE, CatanText.NO_COST)
            }
        }
    }
}

/** Room for one button, held whether or not there is one to show. */
private val PRIMARY_ROW_HEIGHT = 48.dp

@Composable
private fun BuildButton(
    kind: BuildKind,
    label: String,
    cost: String,
    actions: CatanActions,
    onBuild: (BuildKind?) -> Unit,
) {
    val enabled = kind in actions.canBuild
    val active = actions.building == kind
    val onClick = { onBuild(if (active) null else kind) }
    if (active) {
        FilledTonalButton(onClick = onClick, enabled = enabled) { LabelWithCost(label, cost) }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled) { LabelWithCost(label, cost) }
    }
}

/**
 * The small-screen stand-in for the three build buttons: one "Build" button
 * whose menu lists Road, Settlement and City with their costs. While a build
 * mode is armed the button shows which, and choosing that entry again cancels it.
 */
@Composable
private fun BuildMenuButton(actions: CatanActions, onBuild: (BuildKind?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val armed = actions.building
    val anyEnabled = actions.canBuild.isNotEmpty() || armed != null
    val label: @Composable () -> Unit = {
        LabelWithCost(CatanText.BUILD, armed?.let { buildLabel(it) } ?: CatanText.NO_COST)
    }
    Box {
        if (armed != null) {
            FilledTonalButton(onClick = { open = true }, enabled = anyEnabled) { label() }
        } else {
            OutlinedButton(onClick = { open = true }, enabled = anyEnabled) { label() }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (kind in BuildKind.entries) {
                DropdownMenuItem(
                    text = { LabelWithCost(buildLabel(kind), buildCost(kind)) },
                    enabled = kind in actions.canBuild,
                    onClick = {
                        open = false
                        onBuild(if (armed == kind) null else kind)
                    },
                )
            }
        }
    }
}

private fun buildLabel(kind: BuildKind): String = when (kind) {
    BuildKind.ROAD -> CatanText.ROAD
    BuildKind.SETTLEMENT -> CatanText.SETTLEMENT
    BuildKind.CITY -> CatanText.CITY
}

private fun buildCost(kind: BuildKind): String = when (kind) {
    BuildKind.ROAD -> CatanText.ROAD_COST
    BuildKind.SETTLEMENT -> CatanText.SETTLEMENT_COST
    BuildKind.CITY -> CatanText.CITY_COST
}

@Composable
private fun LabelWithCost(label: String, cost: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label)
        Text(cost, fontSize = 9.sp, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// Log
// ---------------------------------------------------------------------------

/** The most recent happenings, newest last. Scrolls. */
@Composable
fun CatanLog(state: CatanState, modifier: Modifier = Modifier) {
    if (state.log.isEmpty()) {
        Text(CatanText.NO_LOG, style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        state.log.takeLast(40).forEach {
            Text(text = it, style = MaterialTheme.typography.bodySmall)
        }
    }
}
