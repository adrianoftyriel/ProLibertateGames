package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.catan.CaravanBid
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.CatanTbRules
import org.prolibertate.games.game.catan.DiscardKnightForTokens
import org.prolibertate.games.game.catan.EventCardType
import org.prolibertate.games.game.catan.FishAction
import org.prolibertate.games.game.catan.GiveForcedTradeCards
import org.prolibertate.games.game.catan.MoveBarbarianSeven
import org.prolibertate.games.game.catan.PassOldBoot
import org.prolibertate.games.game.catan.PlayTbDevCard
import org.prolibertate.games.game.catan.ResolveEventChoice
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.SpendFish
import org.prolibertate.games.game.catan.TbDevCardType
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.game.catan.TradeGoldForResource
import org.prolibertate.games.game.catan.UpgradeBaggageTrain
import org.prolibertate.games.game.catan.UseTradeTokenForcedTrade
import org.prolibertate.games.game.catan.UseTradeTokenRobber

/**
 * Hub dialog for Traders & Barbarians turn actions: Fishermen fish spending & Old Boot,
 * Gold trading, Katan for Two Trade Tokens, Baggage Train upgrades, and Barbarian Attack cards.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanTbActionsDialog(
    state: CatanState,
    localSeat: Int,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onDo: (CatanMove) -> Unit,
    onCancel: () -> Unit,
) {
    val tb = state.tb ?: return
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(
                if (tb.scenario != TbScenario.NONE) tb.scenario.title else "Traders & Barbarians",
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Fishermen of Katan
                if (tb.scenario == TbScenario.FISHERMEN) {
                    val fishTotal = tb.fishTotal(localSeat)
                    val fishCount = tb.fishHandCounts.getOrElse(localSeat) { 0 }
                    Text(
                        "Fish held: $fishTotal fish ($fishCount / ${CatanTbRules.MAX_FISH_TOKENS} tokens)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val spendMoves = legal.filterIsInstance<SpendFish>()
                    spendMoves.firstOrNull { it.action == FishAction.MOVE_ROBBER }?.let { move ->
                        Button(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text(FishAction.MOVE_ROBBER.title)
                        }
                    }
                    val steals = spendMoves.filter { it.action == FishAction.STEAL_CARD }
                    if (steals.isNotEmpty()) {
                        Text("Steal random card (3 fish):", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            steals.forEach { move ->
                                OutlinedButton(onClick = { onDo(move); onCancel() }) {
                                    Text(seats.label(move.targetSeat!!))
                                }
                            }
                        }
                    }
                    val takes = spendMoves.filter { it.action == FishAction.TAKE_RESOURCE }
                    if (takes.isNotEmpty()) {
                        Text("Take 1 resource (4 fish):", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            takes.forEach { move ->
                                OutlinedButton(onClick = { onDo(move); onCancel() }) {
                                    Text(CatanText.resource(move.resource!!))
                                }
                            }
                        }
                    }
                    spendMoves.firstOrNull { it.action == FishAction.FREE_ROAD }?.let { move ->
                        OutlinedButton(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Build 1 free road at edge ${move.edge} (5 fish)")
                        }
                    }
                    spendMoves.firstOrNull { it.action == FishAction.BUY_DEV_CARD }?.let { move ->
                        Button(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text(FishAction.BUY_DEV_CARD.title)
                        }
                    }
                    val bootPasses = legal.filterIsInstance<PassOldBoot>()
                    if (tb.oldBootOwner == localSeat) {
                        HorizontalDivider()
                        Text(
                            "You hold the Old Boot (+1 VP needed to win).",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (bootPasses.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                bootPasses.forEach { pass ->
                                    Button(onClick = { onDo(pass); onCancel() }) {
                                        Text("Pass to ${seats.label(pass.toSeat)}")
                                    }
                                }
                            }
                        } else {
                            Text("No opponent has at least as many visible VP yet.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Gold trading
                if (tb.scenario in setOf(TbScenario.RIVERS, TbScenario.BARBARIAN_ATTACK, TbScenario.TRADERS_AND_BARBARIANS)) {
                    val myGold = tb.gold.getOrElse(localSeat) { 0 }
                    val goldTrades = legal.filterIsInstance<TradeGoldForResource>()
                    Text(
                        "Gold coins: $myGold (trades this turn: ${tb.goldTradesThisTurn}/${CatanTbRules.MAX_GOLD_TRADES_PER_TURN})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    if (goldTrades.isNotEmpty()) {
                        Text("Trade 2 gold for 1 resource:", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            goldTrades.forEach { move ->
                                OutlinedButton(onClick = { onDo(move); onCancel() }) {
                                    Text(CatanText.resource(move.resource))
                                }
                            }
                        }
                    } else {
                        Text("Need 2 gold (and < 2 trades this turn) to buy a resource.", style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Katan for Two Trade Tokens
                if (TbVariant.TWO_PLAYER in tb.variants) {
                    HorizontalDivider()
                    val tokens = tb.tradeTokens.getOrElse(localSeat) { 0 }
                    Text("Trade Tokens: $tokens", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    legal.filterIsInstance<UseTradeTokenForcedTrade>().firstOrNull()?.let { move ->
                        Button(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Forced Trade (draw up to 2 cards)")
                        }
                    }
                    legal.filterIsInstance<UseTradeTokenRobber>().firstOrNull()?.let { move ->
                        OutlinedButton(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Return robber to desert")
                        }
                    }
                    legal.filterIsInstance<DiscardKnightForTokens>().firstOrNull()?.let { move ->
                        OutlinedButton(onClick = { onDo(move); onCancel() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Discard 1 played knight (+2 tokens)")
                        }
                    }
                }

                // Flagship T&B: Baggage Train
                if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS) {
                    val wagon = tb.wagons.getOrNull(localSeat)
                    if (wagon != null) {
                        HorizontalDivider()
                        Text("Baggage Train — Level ${wagon.level}/5", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "MP: ${CatanTbRules.wagonMpForLevel(wagon.level)} · Delivery gold: ${CatanTbRules.deliveryGoldForLevel(wagon.level)} · Deliveries: ${wagon.deliveries}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            if (wagon.cargo != null) "Carrying ${wagon.cargo.title} → ${CatanText.terrain(wagon.destination!!)}"
                            else "Empty — drive to Castle, Glassworks, or Quarry to load cargo.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        val upg = legal.filterIsInstance<UpgradeBaggageTrain>().firstOrNull()
                        val cost = CatanTbRules.upgradeCost(wagon.level)
                        if (cost != null) {
                            Button(
                                onClick = { upg?.let { onDo(it); onCancel() } },
                                enabled = upg != null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Upgrade to Level ${wagon.level + 1} (${CatanText.cost(cost)})")
                            }
                        } else {
                            Text("Maximum Baggage Train level reached (+1 VP).", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Barbarian Attack: Scenario Dev Cards
                if (tb.scenario == TbScenario.BARBARIAN_ATTACK) {
                    HorizontalDivider()
                    Text("Scenario Cards", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    val hand = CatanInteraction.tbDevHand(state, localSeat, legal)
                    if (hand.isEmpty()) {
                        Text("No scenario cards in hand.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        hand.forEach { (card, plays) ->
                            val desc = when (card.type) {
                                TbDevCardType.KNIGHTHOOD -> "Place 1 knight on a Castle edge"
                                TbDevCardType.SWIFT_KNIGHT -> "Place 1 knight on any open land edge"
                                TbDevCardType.TREASON -> "+2 gold and redirect 2 barbarians"
                                TbDevCardType.VICTORY_POINT -> "+1 Victory Point (hidden until win)"
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(card.type.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text(desc, style = MaterialTheme.typography.bodySmall)
                                }
                                if (card.type != TbDevCardType.VICTORY_POINT) {
                                    FilledTonalButton(
                                        onClick = { plays.firstOrNull()?.let { onDo(it); onCancel() } },
                                        enabled = plays.isNotEmpty(),
                                    ) {
                                        Text("Play")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text("Close") }
        },
    )
}

/** Bid 0 or more Wool / Grain cards during The Caravans auction. */
@Composable
fun CatanCaravanBidDialog(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onSubmit: (CatanMove) -> Unit,
) {
    val tb = state.tb ?: return
    val woolAvail = state.resources[seat][Resource.WOOL] ?: 0
    val grainAvail = state.resources[seat][Resource.GRAIN] ?: 0
    var woolPick by remember(state.rngStep, tb.caravanBids.size) { mutableStateOf(0) }
    var grainPick by remember(state.rngStep, tb.caravanBids.size) { mutableStateOf(0) }
    val pickedCards = List(woolPick) { Resource.WOOL } + List(grainPick) { Resource.GRAIN }
    val currentMax = tb.caravanBids.values.maxOfOrNull { it.size } ?: 0

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Caravan Auction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (tb.caravanBids.isEmpty()) "No bids yet."
                    else "Highest bid so far: $currentMax card(s).",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (tb.caravanBids.isNotEmpty()) {
                    Text(
                        tb.caravanBids.entries.joinToString(", ") { (s, c) -> "${seats.label(s)}: ${c.size}" },
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ResourceTile(
                        resource = Resource.WOOL,
                        count = woolPick,
                        enabled = woolAvail > 0,
                        onClick = { woolPick = if (woolPick < woolAvail) woolPick + 1 else 0 },
                    )
                    ResourceTile(
                        resource = Resource.GRAIN,
                        count = grainPick,
                        enabled = grainAvail > 0,
                        onClick = { grainPick = if (grainPick < grainAvail) grainPick + 1 else 0 },
                    )
                }
                Text("Tap a tile to add (wraps to 0). Held: $woolAvail Wool, $grainAvail Grain.", style = MaterialTheme.typography.bodySmall)
            }
        },
        dismissButton = {
            TextButton(onClick = { onSubmit(CaravanBid(emptyList())) }) { Text("Pass (0)") }
        },
        confirmButton = {
            val bidMove = CaravanBid(pickedCards)
            Button(
                onClick = { onSubmit(bidMove) },
                enabled = CatanRules.isLegalMove(state, seat, bidMove),
            ) {
                Text("Bid ${pickedCards.size}")
            }
        },
    )
}

/** Choose exact cards to return after Forced Trade in Katan for Two. */
@Composable
fun CatanForcedTradeDialog(
    state: CatanState,
    seat: Int,
    onSubmit: (CatanMove) -> Unit,
) {
    val need = state.tb?.forcedTradeGiveCount ?: 0
    val held = state.resources[seat]
    var picked by remember(state.rngStep, need) { mutableStateOf<List<Resource>>(emptyList()) }
    val counts = picked.groupingBy { it }.eachCount()

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Forced Trade — Return $need card(s)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tap cards from your hand to return (${picked.size}/$need selected):", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Resource.entries.forEach { res ->
                        val avail = (held[res] ?: 0) - (counts[res] ?: 0)
                        ResourceTile(
                            resource = res,
                            count = avail,
                            enabled = avail > 0 && picked.size < need,
                            onClick = { picked = picked + res },
                        )
                    }
                }
                if (picked.isNotEmpty()) {
                    OutlinedButton(onClick = { picked = emptyList() }) { Text("Clear selection") }
                }
            }
        },
        confirmButton = {
            val move = GiveForcedTradeCards(picked)
            Button(
                onClick = { onSubmit(move) },
                enabled = picked.size == need && CatanRules.isLegalMove(state, seat, move),
            ) {
                Text("Confirm")
            }
        },
    )
}

/** Resolve an Event Card choice (bank resource, card to give neighbor, or target opponent). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanEventChoiceDialog(
    state: CatanState,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onSubmit: (CatanMove) -> Unit,
) {
    val pending = state.tb?.pendingEventChoice ?: return
    val choices = legal.filterIsInstance<ResolveEventChoice>()
    val title = pending.type.title
    val body = when (pending.type) {
        EventCardType.GOOD_NEIGHBORS -> "Choose 1 resource from your hand to give to the next player."
        EventCardType.NEIGHBORLY_ASSISTANCE -> "Choose a leader to take 1 random resource from."
        EventCardType.CONFLICT -> "Choose another player to steal 1 random resource from."
        else -> "Choose 1 resource from the bank (${pending.type.summary})."
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Event: $title") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { choice ->
                        val label = when {
                            choice.targetSeat != null -> seats.label(choice.targetSeat)
                            choice.resource != null -> CatanText.resource(choice.resource)
                            else -> "Continue"
                        }
                        Button(onClick = { onSubmit(choice) }) {
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** Flagship T&B: choose which adjacent player to steal from after moving a barbarian on a 7. */
@Composable
fun CatanBarbarianVictimDialog(
    fromEdge: Int,
    toEdge: Int,
    victims: List<Int>,
    seats: CatanSeats,
    onPick: (CatanMove) -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Steal a card") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose whom the barbarian steals from:")
                victims.forEach { v ->
                    Button(
                        onClick = { onPick(MoveBarbarianSeven(fromEdge, toEdge, v)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(seats.label(v))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        },
    )
}
