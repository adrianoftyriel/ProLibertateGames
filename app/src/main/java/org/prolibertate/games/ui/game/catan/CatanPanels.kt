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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
 * (not which), development cards, knights and their longest road.
 *
 * [points] is passed in rather than computed here because the local player's
 * own count includes hidden victory-point cards and everyone else's does not;
 * the screen decides which.
 */
@Composable
fun CatanPlayerCard(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    points: Int,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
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
            Text(
                text = seats.label(seat),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            text = "$points VP",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "${state.resourceCount(seat)} cards · ${state.devHandCounts[seat]} dev",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = "Knights ${state.knightsPlayed[seat]} · Road ${CatanRules.longestRoadFor(state, seat)}",
            style = MaterialTheme.typography.bodySmall,
        )
        val awards = buildList {
            if (state.longestRoadOwner == seat) add("Longest road")
            if (state.largestArmyOwner == seat) add("Largest army")
        }
        if (awards.isNotEmpty()) {
            Text(
                text = awards.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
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
        if (dice.size == 2) {
            Text(
                text = "= ${dice.sum()}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Actions
// ---------------------------------------------------------------------------

/** What the action bar offers right now. Built by the screen from [CatanInteraction]. */
data class CatanActions(
    val canRoll: Boolean = false,
    val showTurnActions: Boolean = false,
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

/** The buttons for whatever the player can do now. Pure display: every press is a lambda. */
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
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (actions.canRoll) Button(onClick = onRoll) { Text(CatanText.ROLL) }

        if (actions.canRepickSetup) {
            OutlinedButton(onClick = onRepickSetup) { Text(CatanText.CANCEL) }
        }

        if (actions.showTurnActions) {
            BuildButton(BuildKind.ROAD, CatanText.ROAD, CatanText.ROAD_COST, actions, onBuild)
            BuildButton(BuildKind.SETTLEMENT, CatanText.SETTLEMENT, CatanText.SETTLEMENT_COST, actions, onBuild)
            BuildButton(BuildKind.CITY, CatanText.CITY, CatanText.CITY_COST, actions, onBuild)
            OutlinedButton(onClick = onBuyCard, enabled = actions.canBuyCard) {
                LabelWithCost(CatanText.BUY_CARD, CatanText.DEV_COST)
            }
            OutlinedButton(onClick = onPlayCard, enabled = actions.canPlayCard) { Text(CatanText.PLAY_CARD) }
            OutlinedButton(onClick = onTrade, enabled = actions.canTrade) { Text(CatanText.TRADE) }
        }

        if (actions.canEndFreeRoads) Button(onClick = onEndFreeRoads) { Text(CatanText.STOP_ROADS) }
        if (actions.canEndTurn) Button(onClick = onEndTurn) { Text(CatanText.END_TURN) }
    }
}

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
