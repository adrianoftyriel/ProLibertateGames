package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant

/**
 * In-app Rules Reference for Katan and all Traders & Barbarians variants & scenarios.
 * Accessible both from [GameSetupScreen] and from the in-game top bar.
 */
object CatanRulesGuide {

    enum class Topic(val title: String) {
        ACTIVE("This Game"),
        BASE("Base Rules"),
        VARIANTS("T&B Variants"),
        SCENARIOS("T&B Scenarios"),
        QUICK_REF("Quick Reference"),
    }

    data class Section(
        val heading: String,
        val bullets: List<String>,
    )

    fun sectionsFor(topic: Topic, options: CatanOptions?): List<Section> = when (topic) {
        Topic.ACTIVE -> activeSections(options)
        Topic.BASE -> baseSections()
        Topic.VARIANTS -> variantSections(null)
        Topic.SCENARIOS -> scenarioSections(null)
        Topic.QUICK_REF -> quickRefSections()
    }

    private fun activeSections(options: CatanOptions?): List<Section> {
        if (options == null || !options.tradersAndBarbarians) {
            return listOf(
                Section(
                    "Active Mode: Base Katan",
                    listOf(
                        "First player to reach ${options?.pointsToWin ?: 10} victory points on their turn wins.",
                        "Build roads, settlements (1 VP), cities (2 VP), and buy development cards.",
                        "Hold at least 5 connected roads for Longest Road (+5 VP) or play 3 knights for Largest Army (+5 VP).",
                    ),
                ),
            ) + baseSections()
        }

        val list = mutableListOf<Section>()
        list += Section(
            "Match Overview",
            listOf(
                "Target: ${options.pointsToWin} Victory Points (${options.playerCount} players).",
                if (options.tbScenario == TbScenario.NONE) {
                    "Scenario: Standard Island (variants only)."
                } else {
                    "Scenario: ${options.tbScenario.title}."
                },
                "Enabled Variants: " + if (options.tbVariants.isEmpty()) {
                    "None"
                } else {
                    options.tbVariants.joinToString(", ") { it.title }
                },
            ),
        )
        if (options.tbScenario != TbScenario.NONE) {
            list += scenarioSections(options.tbScenario)
        }
        if (options.tbVariants.isNotEmpty()) {
            list += variantSections(options.tbVariants)
        }
        return list
    }

    private fun baseSections(): List<Section> = listOf(
        Section(
            "Turn Sequence",
            listOf(
                "1. Roll the dice (or draw an Event Card). Every land hex matching the number pays 1 card per settlement and 2 per city.",
                "2. On a 7, players with more than 7 cards discard half; the active player moves the robber and steals 1 random card from an adjacent owner.",
                "3. Trade with other players, trade with the bank (4:1, or 3:1 / 2:1 at harbours), build pieces, and play up to 1 development card.",
            ),
        ),
        Section(
            "Winning",
            listOf(
                "Settlements = 1 VP, Cities = 2 VP, Victory Point cards = 1 VP (hidden until you win on your turn).",
                "Longest Road (5+ connected roads) and Largest Army (3+ played knights) grant bonus VP.",
            ),
        ),
    )

    private fun variantSections(only: Set<TbVariant>?): List<Section> {
        val all = mapOf(
            TbVariant.FRIENDLY_ROBBER to Section(
                "Variant: Friendly Robber",
                listOf(
                    "You may not place the robber on any hex bordering a player with 2 or fewer public VP.",
                    "You cannot steal from a player with 2 or fewer public VP.",
                    "If no legal hex exists, move the robber to the desert/lake without stealing.",
                ),
            ),
            TbVariant.EVENT_CARDS to Section(
                "Variant: Event Cards",
                listOf(
                    "Replaces the 2d6 dice roll with a 36-card deck matching exact 2d6 probabilities, plus a New Year reshuffle card near the bottom.",
                    "Each turn, flip the top card, resolve its event text, and then produce resources for its number.",
                    "Events include Calm Sea, Robber Flees!, Trade Advantage, Good Neighbors, Epidemic (cities pay 1), Earthquake (lose 1 open road), Plentiful Year, Tournament, Neighborly Assistance, and Conflict.",
                ),
            ),
            TbVariant.HARBORMASTER to Section(
                "Variant: The Harbormaster",
                listOf(
                    "Each settlement on a harbour counts 1 harbour point; each city counts 2.",
                    "The first player to reach 3 harbour points claims the Harbormaster title (+2 VP).",
                    "Another player steals it only by reaching strictly more harbour points than the current holder.",
                ),
            ),
            TbVariant.TWO_PLAYER to Section(
                "Variant: Katan for Two",
                listOf(
                    "Two neutral towns start on the island to preserve competition for space.",
                    "Neutral Building: Whenever you build a non-free road, place 1 neutral road. Whenever you build a settlement, place 1 neutral settlement and road.",
                    "Double Roll: You roll twice for production every turn; if the second roll matches the first number, it rerolls automatically.",
                    "Trade Tokens: Start with 5 tokens. Gain +1 for settling on the coast, +2 beside the desert, +3 for both. Once per turn, discard 1 played knight for +2 tokens.",
                    "Spend 1 token (if tied/trailing in VP) or 2 tokens (if leading) for Forced Trade (draw up to 2 random cards and give back the same count) or to send the robber back to the desert.",
                ),
            ),
        )
        val keys = only ?: TbVariant.entries.toSet()
        return TbVariant.entries.filter { it in keys }.map { all.getValue(it) }
    }

    private fun scenarioSections(only: TbScenario?): List<Section> {
        val all = mapOf(
            TbScenario.FISHERMEN to Section(
                "Scenario 1: The Fishermen of Katan (10 VP)",
                listOf(
                    "The desert becomes the Lake (produces fish tokens on 2, 3, 11, 12). Six coastal Fishing Grounds produce on 4, 5, 6, 8, 9, 10.",
                    "Fish tokens are worth 1, 2, or 3 fish. You may hold at most 7 fish tokens at a time.",
                    "Spend Fish on your turn: 2 = move robber off board; 3 = steal 1 random card; 4 = take 1 resource from bank; 5 = build 1 free road; 7 = draw 1 dev card.",
                    "The Old Boot: Does not count against your 7-token cap, but while holding it you need +1 extra VP to win! Pass it on your turn to any player with equal or greater visible VP.",
                ),
            ),
            TbScenario.RIVERS to Section(
                "Scenario 2: The Rivers of Katan (10 VP)",
                listOf(
                    "A 3-hex and a 4-hex river cross the island, ending in two non-producing Swamp hexes. Tokens 2 and 12 are combined (2/12).",
                    "Gold Income: Building a road or settlement bordering a river earns +1 gold. Building a Bridge (1 lumber + 2 brick, max 3 per player) across a river crossing earns +3 gold and counts as a road.",
                    "Gold Trade: Up to twice per turn, spend 2 gold for any 1 resource from the bank.",
                    "Wealthiest Settler (+1 VP): Held by the sole leader in gold (> 0).",
                    "Poor Settler (-2 VP): Imposed on every player tied for the fewest gold coins!",
                ),
            ),
            TbScenario.CARAVANS to Section(
                "Scenario 3: The Caravans (12 VP)",
                listOf(
                    "Three camel caravans begin at the central Oasis. Whenever any player builds a settlement or city, a Caravan Auction starts.",
                    "In turn order, each player bids Wool and/or Grain cards (or passes). The highest bidder pays their cards and places the next camel extending any caravan (no branching).",
                    "Longest Road: Any road sharing an edge with a camel counts as 2 road segments.",
                    "Town Bonus: Any settlement or city adjacent to 2 or more camel edges scores +1 bonus VP.",
                ),
            ),
            TbScenario.BARBARIAN_ATTACK to Section(
                "Scenario 4: Barbarian Attack (12 VP)",
                listOf(
                    "Castle sits in the center. Every time a settlement or city is built, 3 barbarians land on coastal hexes (3 rolls, rerolling 7; max 3 barbarians per hex).",
                    "Conquered Hexes: A coastal hex with 3 barbarians is conquered and produces nothing. Buildings touching only conquered hexes score 0 VP until liberated.",
                    "Scenario Cards: Knighthood (place knight at Castle), Swift Knight (place anywhere), Treason (+2 gold and move 2 barbarians), and Victory Point.",
                    "Knight Movement & Battles: At the end of your turn, move knights up to 3 edges (or 5 for 1 grain). If knights around a coastal hex outnumber barbarians, they capture all barbarians (2 prisoners = +1 VP, plus +1 gold each). Each participating knight rolls: 1–3 is lost, 4–6 survives.",
                ),
            ),
            TbScenario.TRADERS_AND_BARBARIANS to Section(
                "Scenario 5: Traders & Barbarians (13 VP)",
                listOf(
                    "Three trade hexes—Castle, Glassworks, and Quarry—sit on the island; 3 barbarians patrol roads. On a 7, move a barbarian to another edge and steal 1 card.",
                    "Baggage Train (Levels 1–5): Upgrade during your turn to gain more movement points (4/5/6/7/8 MP), higher gold payouts (1–5 gold per delivery), and better barbarian drive-off rolls (L2: 6, L3: 5+, L4: 4+, L5: 3+ and +1 VP).",
                    "Wagon Phase: At the end of your turn, drive along edges (own road: 1 MP, opponent road: 1 MP + 1 gold toll, no road: 2 MP, barbarian: +2 MP). Once per turn, spend 1 grain for +2 MP.",
                    "Deliveries: Entering your cargo's destination hex scores +1 VP, awards gold, and loads your next trade mission.",
                ),
            ),
        )
        return if (only != null) listOfNotNull(all[only]) else TbScenario.entries.mapNotNull { all[it] }
    }

    private fun quickRefSections(): List<Section> = listOf(
        Section(
            "Building & Upgrade Costs",
            listOf(
                "Road: 1 Lumber + 1 Brick",
                "Bridge (Rivers): 1 Lumber + 2 Brick (yields +3 gold, max 3)",
                "Settlement: 1 Lumber + 1 Brick + 1 Wool + 1 Grain",
                "City: 2 Grain + 3 Ore",
                "Dev / Scenario Card: 1 Wool + 1 Grain + 1 Ore",
                "Baggage Train L2 & L3: 1 Lumber + 1 Ore + 1 Wool",
                "Baggage Train L4 & L5: 2 Lumber + 1 Ore + 1 Wool",
            ),
        ),
        Section(
            "Fishermen Spending Table",
            listOf(
                "2 Fish: Move robber off the island",
                "3 Fish: Steal 1 random card from an opponent",
                "4 Fish: Take 1 resource of choice from the bank",
                "5 Fish: Build 1 free road",
                "7 Fish: Draw 1 development card",
            ),
        ),
        Section(
            "Default Victory Point Targets",
            listOf(
                "Base / Fishermen / Rivers: 10 VP",
                "Caravans / Barbarian Attack: 12 VP",
                "Traders & Barbarians (flagship): 13 VP",
            ),
        ),
    )
}

/** Tabbed Rules Reference dialog usable from setup and during play. */
@Composable
fun CatanRulesDialog(
    activeOptions: CatanOptions?,
    onDismiss: () -> Unit,
) {
    var selectedTopic by remember(activeOptions) {
        mutableStateOf(
            if (activeOptions != null) CatanRulesGuide.Topic.ACTIVE else CatanRulesGuide.Topic.BASE,
        )
    }
    val sections = remember(selectedTopic, activeOptions) {
        CatanRulesGuide.sectionsFor(selectedTopic, activeOptions)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Katan Rules Reference") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CatanRulesGuide.Topic.entries.forEach { topic ->
                        FilterChip(
                            selected = selectedTopic == topic,
                            onClick = { selectedTopic = topic },
                            label = { Text(topic.title) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sections.forEachIndexed { idx, section ->
                        if (idx > 0) HorizontalDivider()
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = section.heading,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                section.bullets.forEach { bullet ->
                                    Text(
                                        text = "• $bullet",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
