package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant

/**
 * Pure, deterministic guided tutorial engine for players new to Traders & Barbarians
 * scenarios and variants. Provides both a pre-game walkthrough ([introSlides]) and
 * contextual one-time coach tips during live play ([contextualTip]).
 */
object CatanTutorial {

    data class Slide(
        val id: String,
        val title: String,
        val body: String,
    )

    data class Tip(
        val id: String,
        val title: String,
        val body: String,
    )

    fun introSlides(options: CatanOptions): List<Slide> {
        val slides = mutableListOf<Slide>()
        slides += Slide(
            id = "welcome",
            title = "Welcome to ${if (options.tradersAndBarbarians && options.tbScenario != TbScenario.NONE) options.tbScenario.title else "Katan"}",
            body = "Goal: reach ${options.pointsToWin} Victory Points on your turn. You can review the full rules anytime from the Rules button at the top.",
        )

        if (options.tradersAndBarbarians) {
            when (options.tbScenario) {
                TbScenario.NONE -> Unit
                TbScenario.FISHERMEN -> slides += Slide(
                    id = "intro_fishermen",
                    title = "Fishing Grounds & the Lake",
                    body = "The central Lake produces fish on 2, 3, 11, and 12, and coastal shoals produce on 4–10. Spend fish tokens for bonuses—and pass the Old Boot (+1 VP needed) if you hook it!",
                )
                TbScenario.RIVERS -> slides += Slide(
                    id = "intro_rivers",
                    title = "Rivers, Bridges & Gold",
                    body = "Settling or laying roads beside rivers earns gold, and building Bridges across rivers earns +3 gold. Keep your gold ahead of rivals: Wealthiest Settler scores +1 VP, while Poor Settlers suffer -2 VP!",
                )
                TbScenario.CARAVANS -> slides += Slide(
                    id = "intro_caravans",
                    title = "Camel Caravans",
                    body = "Whenever anyone builds a settlement or city, players bid Wool and Grain to steer the next camel from the Oasis. Camels double road length for Longest Road and give +1 VP to towns touching 2+ camels.",
                )
                TbScenario.BARBARIAN_ATTACK -> slides += Slide(
                    id = "intro_barbarian_attack",
                    title = "Defending the Coasts",
                    body = "Every new settlement or city triggers a landing of 3 barbarians on the coast. Buy scenario cards to deploy knights at the Castle, move them at turn end, and capture prisoners (2 prisoners = 1 VP).",
                )
                TbScenario.TRADERS_AND_BARBARIANS -> slides += Slide(
                    id = "intro_flagship",
                    title = "Baggage Train & Trade Hexes",
                    body = "Drive your wagon between the Castle, Glassworks, and Quarry to deliver commodities for +1 VP and gold. Upgrade your Baggage Train to move faster, earn more gold, and drive off barbarians.",
                )
            }

            if (TbVariant.TWO_PLAYER in options.tbVariants) {
                slides += Slide(
                    id = "intro_two_player",
                    title = "Katan for Two",
                    body = "Each turn has 2 production rolls (the second cannot repeat the first). Building roads or settlements also places neutral pieces, and Trade Tokens let you force trades or return the robber.",
                )
            }
            if (TbVariant.EVENT_CARDS in options.tbVariants) {
                slides += Slide(
                    id = "intro_events",
                    title = "Event Cards",
                    body = "Instead of rolling dice, each turn flips an Event Card from a balanced 36-card deck. Resolve the event text first, then collect resources for the card's number.",
                )
            }
            if (TbVariant.FRIENDLY_ROBBER in options.tbVariants) {
                slides += Slide(
                    id = "intro_friendly_robber",
                    title = "Friendly Robber",
                    body = "Players at 2 or fewer public VP are protected—the robber cannot be placed on hexes bordering their towns or steal from them.",
                )
            }
            if (TbVariant.HARBORMASTER in options.tbVariants) {
                slides += Slide(
                    id = "intro_harbormaster",
                    title = "The Harbormaster",
                    body = "Harbour settlements count 1 harbour point and cities count 2. First to 3 harbour points claims the +2 VP Harbormaster title.",
                )
            }
        }

        slides += Slide(
            id = "intro_controls",
            title = "How to Play",
            body = "Follow the prompt bar for your current step. Highlighted vertices, edges, or hexes show every legal spot—tap one to place or confirm.",
        )
        return slides
    }

    fun contextualTip(state: CatanState, localSeat: Int, seenIds: Set<String>): Tip? {
        val tb = state.tb
        val candidates = buildList {
            if (state.phase == CatanPhase.SETUP_FIRST && state.turn == localSeat) {
                add(
                    Tip(
                        "tip_setup",
                        "Initial Placement",
                        "Pick a highlighted corner with good numbers (6 and 8 are hottest), then tap an adjacent edge for your starting road." +
                            if (tb?.scenario == TbScenario.RIVERS) " Tip: starting beside a river grants +1 gold!"
                            else if (tb != null && TbVariant.TWO_PLAYER in tb.variants) " Tip: settling on the coast or desert grants Trade Tokens!"
                            else "",
                    ),
                )
            }

            if (tb != null) {
                if (state.phase == CatanPhase.TB_EVENT_CHOICE) {
                    add(
                        Tip(
                            "tip_event_choice",
                            "Event Card Choice",
                            "An Event Card requires a decision before production resolves. Choose a resource or target player in the dialog.",
                        ),
                    )
                }
                if (tb.lastEvent != null && state.phase == CatanPhase.PLAYING) {
                    add(
                        Tip(
                            "tip_event_cards",
                            "Event Card Drawn",
                            "The Event Card resolved its effect before producing for ${tb.lastEvent.number}. When the New Year card appears, the deck reshuffles.",
                        ),
                    )
                }
                if (tb.scenario == TbScenario.FISHERMEN && (tb.fishHandCounts.getOrElse(localSeat) { 0 } > 0 || tb.oldBootOwner == localSeat)) {
                    if (tb.oldBootOwner == localSeat) {
                        add(
                            Tip(
                                "tip_old_boot",
                                "You Hooked the Old Boot!",
                                "While you hold the Old Boot, you need +1 extra VP to win. Open the Fish menu to pass it to any player with at least as many visible VP as you.",
                            ),
                        )
                    } else {
                        add(
                            Tip(
                                "tip_fish_spend",
                                "Spending Fish Tokens",
                                "You caught fish! Open the Fish button in your action bar when you have 2+ fish to chase the robber, steal, take resources, or build a free road. Max 7 tokens held.",
                            ),
                        )
                    }
                }
                if (tb.scenario == TbScenario.RIVERS && state.phase == CatanPhase.PLAYING) {
                    add(
                        Tip(
                            "tip_rivers_gold",
                            "Gold & Bridges",
                            "Earn gold by building beside rivers (+1) or spanning a Bridge (+3). Trade 2 gold for any resource (max twice/turn), and stay out of last place (-2 VP Poor Settler)!",
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_CARAVAN_BID) {
                    add(
                        Tip(
                            "tip_caravan_bid",
                            "Caravan Auction",
                            "Bid Wool or Grain (or 0 to pass). The winner steers the next camel—camels double road length and add +1 VP to any town touching 2+ camels.",
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_CARAVAN_PLACE && tb.caravanWinner == localSeat) {
                    add(
                        Tip(
                            "tip_caravan_place",
                            "Steer the Caravan",
                            "You won the bid! Tap a highlighted edge at the tip of any caravan to extend it toward your roads and settlements.",
                        ),
                    )
                }
                if (tb.scenario == TbScenario.BARBARIAN_ATTACK && state.phase == CatanPhase.TB_KNIGHT_MOVE) {
                    add(
                        Tip(
                            "tip_barbarian_knights",
                            "Move Knights & Fight",
                            "Tap one of your knights and move it up to 3 edges (or 5 with 1 grain) to surround coastal barbarians. When you end movement, outnumbering knights capture them!",
                        ),
                    )
                }
                if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS && state.phase == CatanPhase.TB_WAGON_MOVE) {
                    add(
                        Tip(
                            "tip_wagon_move",
                            "Drive Your Baggage Train",
                            "Tap an adjacent glowing corner to move your wagon toward its destination. Own roads cost 1 MP; roadless paths cost 2 MP; barbarians add +2 MP.",
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_NEUTRAL_PLACE && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_neutral_place",
                            "Place Neutral Piece",
                            "In Katan for Two, building a road or settlement requires placing a free neutral piece on the board. Use it to block your opponent's expansion!",
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_FORCED_TRADE && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_forced_trade",
                            "Forced Trade",
                            "You drew random cards from your opponent. Pick the same number of cards from your hand to return.",
                        ),
                    )
                }
                if (TbVariant.TWO_PLAYER in tb.variants && state.phase == CatanPhase.AWAIT_ROLL && tb.twoPlayerRollsLeft == 1 && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_two_p_second_roll",
                            "Second Production Roll",
                            "Katan for Two gives a second production roll each turn (rerolled automatically if it repeats your first number).",
                        ),
                    )
                }
            }
        }
        return candidates.firstOrNull { it.id !in seenIds }
    }
}

/** Multi-slide pre-game tutorial carousel shown when Tutorial mode is enabled. */
@Composable
fun CatanTutorialIntroDialog(
    options: CatanOptions,
    onOpenRules: () -> Unit,
    onFinish: () -> Unit,
) {
    val slides = remember(options) { CatanTutorial.introSlides(options) }
    var index by remember { mutableIntStateOf(0) }
    val slide = slides[index.coerceIn(0, slides.lastIndex)]
    val isLast = index >= slides.lastIndex

    AlertDialog(
        onDismissRequest = onFinish,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(slide.title)
                LinearProgressIndicator(
                    progress = { (index + 1).toFloat() / slides.size.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(slide.body, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Step ${index + 1} of ${slides.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onFinish) { Text("Skip") }
                TextButton(onClick = onOpenRules) { Text("Rules") }
            }
        },
        confirmButton = {
            if (isLast) {
                TextButton(onClick = onFinish) { Text("Start Playing") }
            } else {
                TextButton(onClick = { index++ }) { Text("Next") }
            }
        },
    )
}

/** Floating coach tip anchored inside the board box so surrounding HUD heights never change. */
@Composable
fun CatanTutorialCoachOverlay(
    tip: CatanTutorial.Tip,
    onDismiss: () -> Unit,
    onOpenRules: () -> Unit,
    onDisableTutorial: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .widthIn(max = 380.dp)
            .padding(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Guide: ${tip.title}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                TextButton(onClick = onDisableTutorial) {
                    Text("Turn off", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                text = tip.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(onClick = onOpenRules) { Text("Rules") }
                Spacer(Modifier.widthIn(min = 8.dp))
                TextButton(onClick = onDismiss) { Text("Got it") }
            }
        }
    }
}
