package org.prolibertate.games.game.starfarers

import kotlin.random.Random

/**
 * The 32-card Encounter Deck for Starfarers of Katan (2019 edition).
 *
 * Cards are drawn when a Black ball appears in the Mothership shake at the start
 * of the Flight Phase. Nearly every card offers a Yes/No choice or a numeric offer
 * (0..3). Rewards/penalties involve resources, loose Fame Medal pieces (2 = 1 VP),
 * combat checks (2 balls + Cannons + Scientist bonus), or Wormhole ship relocation.
 * Per official rules, Encounter Cards NEVER grant Alien Friendship Cards.
 */
object StarfarersEncounters {

    data class CardDef(
        val id: Int,
        val title: String,
        val prompt: String,
        val category: EncounterCategory,
        val choices: List<String>,
    )

    data class Resolution(
        val state: StarfarersState,
        val message: String,
        val bonusMovement: Int = 0,
    )

    val DECK: List<CardDef> = listOf(
        // --- 1..6: Space Pirates ---
        CardDef(1, "Corsair Ambush", "A corsair frigate demands 1 resource card or a fight!", EncounterCategory.PIRATES, listOf("Fight them", "Pay 1 resource")),
        CardDef(2, "Black Nebula Raiders", "Raiders block the corridor. Brave their guns (DC 6)?", EncounterCategory.PIRATES, listOf("Attack raiders", "Retreat (lose 1 Fuel)")),
        CardDef(3, "Smuggler Toll", "A pirate toll booth offers safe passage for Fuel.", EncounterCategory.PIRATES, listOf("Pay 1 Fuel", "Run the blockade")),
        CardDef(4, "Crimson Fleet", "A pirate warlord challenges your mothership (DC 7).", EncounterCategory.PIRATES, listOf("Engage fleet", "Offer 2 resources")),
        CardDef(5, "Scrapyard Buccaneers", "Buccaneers eye your cargo. Pay Ore or fight (DC 5).", EncounterCategory.PIRATES, listOf("Fight (DC 5)", "Pay 1 Ore")),
        CardDef(6, "Outlaw Bounty", "Hunt a wanted raider for a Fame Medal piece (DC 6)?", EncounterCategory.PIRATES, listOf("Hunt raider", "Ignore signal")),

        // --- 7..13: Merchants / Traders ---
        CardDef(7, "Wandering Barge", "A trader offers 1 Trade Goods for your choice of Fuel.", EncounterCategory.MERCHANTS, listOf("Trade 1 Fuel for 1 Goods", "Decline")),
        CardDef(8, "Bulk Ore Broker", "How many resources do you invest in a deep-space syndicate (0–3)?", EncounterCategory.MERCHANTS, listOf("0", "1", "2", "3")),
        CardDef(9, "Carbon Speculator", "Swap 1 Carbon for 2 random resources from the Reserve?", EncounterCategory.MERCHANTS, listOf("Swap 1 Carbon", "Decline")),
        CardDef(10, "Provisions Auction", "Bid 0–3 Food to win a mystery cargo crate.", EncounterCategory.MERCHANTS, listOf("0", "1", "2", "3")),
        CardDef(11, "Luxury Broker", "Sell 1 Trade Goods for 2 Fuel from the Supply?", EncounterCategory.MERCHANTS, listOf("Sell 1 Goods", "Keep Goods")),
        CardDef(12, "Freeport Dividend", "A trading guild pays dividends on high Trade Goods holdings.", EncounterCategory.MERCHANTS, listOf("Claim Goods dividend", "Take 1 Reserve card")),
        CardDef(13, "Salvage Auction", "Pay 1 resource to bid on ancient alloy?", EncounterCategory.MERCHANTS, listOf("Pay 1 resource", "Pass")),

        // --- 14..19: Lost People / Distress Calls ---
        CardDef(14, "Stranded Colonists", "Send 1 Food to rescue stranded colonists for a Fame piece?", EncounterCategory.DISTRESS, listOf("Send 1 Food", "Sail past")),
        CardDef(15, "Adrift Survey Pod", "Tow the pod using 1 Fuel for 1 Fame piece?", EncounterCategory.DISTRESS, listOf("Tow pod (1 Fuel)", "Leave it")),
        CardDef(16, "Beacon in the Void", "Investigate a faint distress call? It may be a trap or survivors.", EncounterCategory.DISTRESS, listOf("Investigate", "Ignore")),
        CardDef(17, "Refugee Convoy", "Share 0–2 Food with refugees to earn galactic renown.", EncounterCategory.DISTRESS, listOf("0", "1", "2")),
        CardDef(18, "Disabled Freighter", "Donate 1 Carbon to patch a cracked hull for a Fame piece?", EncounterCategory.DISTRESS, listOf("Donate 1 Carbon", "Decline")),
        CardDef(19, "Lost Explorer", "Rescue an explorer capsule? Rewards Fame and intel.", EncounterCategory.DISTRESS, listOf("Rescue explorer", "Log coordinates")),

        // --- 20..24: Diplomats / Intergalactic Council ---
        CardDef(20, "Council Tribute", "The Galactic Council requests a contribution (0–3 resources).", EncounterCategory.COUNCIL, listOf("0", "1", "2", "3")),
        CardDef(21, "Border Mediation", "Mediate a dispute between neutral sectors?", EncounterCategory.COUNCIL, listOf("Mediate", "Stay neutral")),
        CardDef(22, "Science Symposium", "Share telemetry with neutral observers for supplies or fame?", EncounterCategory.COUNCIL, listOf("Take 2 Reserve cards", "Take 1 Fame piece")),
        CardDef(23, "Tariff Vote", "Vote in favor of open lanes or protectionist tariffs?", EncounterCategory.COUNCIL, listOf("Open lanes (+1 Goods)", "Protective (+1 Ore)")),
        CardDef(24, "Envoy Commendation", "An envoy offers praise and spare rations for your flagship.", EncounterCategory.COUNCIL, listOf("Accept commendation", "Request Fuel instead")),

        // --- 25..27: Wormholes ---
        CardDef(25, "Unstable Wormhole", "Enter the swirling rift to jump a ship toward deep space?", EncounterCategory.WORMHOLE, listOf("Jump forward", "Avoid rift")),
        CardDef(26, "Twin Singularity", "Ride the gravity slingshot (+2 flight speed this turn) or play safe?", EncounterCategory.WORMHOLE, listOf("Slingshot (+2 speed)", "Play safe (+1 Fuel)")),
        CardDef(27, "Ancient Fold-Gate", "Activate the alien gate to leap closer to an Alien Outpost?", EncounterCategory.WORMHOLE, listOf("Activate gate", "Bypass gate")),

        // --- 28..32: Hazards / Anomalies ---
        CardDef(28, "Solar Flare", "Shield systems with 1 Carbon or risk losing 1 loose Fame piece.", EncounterCategory.HAZARD, listOf("Use 1 Carbon", "Brace for impact")),
        CardDef(29, "Ion Storm", "Push through the storm for salvage (1 Ore + 1 Fuel) or detour?", EncounterCategory.HAZARD, listOf("Push through", "Detour safely")),
        CardDef(30, "Derelict Probe", "Crack open a silent probe? Risky but rewarding.", EncounterCategory.HAZARD, listOf("Crack probe", "Leave probe")),
        CardDef(31, "Micro-Meteor Swarm", "Expend 1 Fuel to dodge, or tank it with your Cannons.", EncounterCategory.HAZARD, listOf("Dodge (1 Fuel)", "Tank with Cannons")),
        CardDef(32, "Ancient Relay Cache", "A pristine supply buoy drifts ahead. Claim Fuel or Ore?", EncounterCategory.HAZARD, listOf("Claim 1 Fuel & 1 Food", "Claim 1 Ore & 1 Carbon")),
    )

    private val DECK_BY_ID: Map<Int, CardDef> = DECK.associateBy { it.id }

    fun cardById(id: Int): CardDef = DECK_BY_ID[id] ?: DECK.first()

    fun toActive(id: Int): ActiveEncounter {
        val c = cardById(id)
        return ActiveEncounter(
            cardId = c.id,
            title = c.title,
            prompt = c.prompt,
            category = c.category,
            choices = c.choices,
        )
    }

    /** Full shuffled card ID list (1..32). */
    fun shuffledDeck(rng: Random): List<Int> = (1..SF_ENCOUNTER_DECK_SIZE).shuffled(rng)

    /** Resolves an active encounter choice cleanly without ever deadlocking or throwing. */
    fun resolve(state: StarfarersState, seat: Int, cardId: Int, choiceIndex: Int, rng: Random): Resolution {
        var s = state
        val p = s.players[seat]
        val clampedChoice = choiceIndex.coerceIn(0, cardById(cardId).choices.lastIndex)
        val tributeDiscount = p.tributeReduction

        fun grant(res: SfResource, amount: Int): Int {
            val avail = s.supply[res] ?: 0
            val given = amount.coerceIn(0, avail)
            if (given <= 0) return 0
            val curPlayer = s.players[seat]
            val newHand = curPlayer.hand.toMutableMap()
            newHand[res] = (newHand[res] ?: 0) + given
            val updatedPlayer = curPlayer.copy(hand = newHand, handCount = newHand.values.sum())
            val newSupply = s.supply.toMutableMap()
            newSupply[res] = avail - given
            s = s.copy(
                players = s.players.map { if (it.seat == seat) updatedPlayer else it },
                supply = newSupply,
            )
            return given
        }

        fun drawReserve(count: Int): Int {
            var drawn = 0
            val reserve = s.reserveDeck.toMutableList()
            val curPlayer = s.players[seat]
            val newHand = curPlayer.hand.toMutableMap()
            repeat(count) {
                if (reserve.isEmpty()) return@repeat
                val card = reserve.removeAt(0)
                newHand[card] = (newHand[card] ?: 0) + 1
                drawn++
            }
            if (drawn > 0) {
                val updated = curPlayer.copy(hand = newHand, handCount = newHand.values.sum())
                s = s.copy(
                    players = s.players.map { if (it.seat == seat) updated else it },
                    reserveDeck = reserve,
                    reserveCount = reserve.size,
                )
            }
            return drawn
        }

        fun takeSpecific(res: SfResource, amount: Int, applyDiscount: Boolean = true): Int {
            val actualNeed = if (applyDiscount) (amount - tributeDiscount).coerceAtLeast(0) else amount
            if (actualNeed == 0 && amount > 0) return 0
            val curPlayer = s.players[seat]
            val have = curPlayer.countOf(res)
            val taken = actualNeed.coerceIn(0, have)
            if (taken <= 0) return 0
            val newHand = curPlayer.hand.toMutableMap()
            val rem = have - taken
            if (rem > 0) newHand[res] = rem else newHand.remove(res)
            val updated = curPlayer.copy(hand = newHand, handCount = newHand.values.sum())
            val newSupply = s.supply.toMutableMap()
            newSupply[res] = (newSupply[res] ?: 0) + taken
            s = s.copy(
                players = s.players.map { if (it.seat == seat) updated else it },
                supply = newSupply,
            )
            return taken
        }

        fun takeAny(amount: Int, applyDiscount: Boolean = true): Int {
            val need = if (applyDiscount) (amount - tributeDiscount).coerceAtLeast(0) else amount
            var taken = 0
            val curPlayer = s.players[seat]
            val newHand = curPlayer.hand.toMutableMap()
            val newSupply = s.supply.toMutableMap()
            repeat(need) {
                val available = newHand.entries.filter { it.value > 0 }.map { it.key }
                if (available.isEmpty()) return@repeat
                val pick = available[rng.nextInt(available.size)]
                val rem = (newHand[pick] ?: 0) - 1
                if (rem > 0) newHand[pick] = rem else newHand.remove(pick)
                newSupply[pick] = (newSupply[pick] ?: 0) + 1
                taken++
            }
            if (taken > 0) {
                val updated = curPlayer.copy(hand = newHand, handCount = newHand.values.sum())
                s = s.copy(
                    players = s.players.map { if (it.seat == seat) updated else it },
                    supply = newSupply,
                )
            }
            return taken
        }

        fun addFamePieces(amount: Int) {
            if (amount <= 0) return
            val curPlayer = s.players[seat]
            val updated = curPlayer.copy(famePieces = curPlayer.famePieces + amount)
            s = s.copy(players = s.players.map { if (it.seat == seat) updated else it })
        }

        fun removeFamePieces(amount: Int): Int {
            val curPlayer = s.players[seat]
            val loss = amount.coerceIn(0, curPlayer.famePieces)
            if (loss <= 0) return 0
            val updated = curPlayer.copy(famePieces = curPlayer.famePieces - loss)
            s = s.copy(players = s.players.map { if (it.seat == seat) updated else it })
            return loss
        }

        fun combatShake(): Pair<Int, List<SfBall>> {
            val bag = listOf(SfBall.YELLOW, SfBall.YELLOW, SfBall.RED, SfBall.BLUE, SfBall.BLACK).shuffled(rng)
            val drawn = bag.take(2)
            val total = drawn.sumOf { it.value } + s.players[seat].effectiveCombat
            return total to drawn
        }

        fun jumpShipToward(preferOutpost: Boolean): String {
            val ships = s.shipsOf(seat)
            if (ships.isEmpty()) {
                val g = grant(SfResource.FUEL, 1)
                return if (g > 0) "No ship in space; salvaged 1 Fuel." else "No ship in space; anomaly passes."
            }
            val ship = ships.maxByOrNull { it.nodeId } ?: ships.first()
            val targetPool = if (preferOutpost) {
                s.board.outposts.map { it.dockNodeId }
            } else {
                s.board.systems.filter { it.kind == SystemKind.DEEP_SPACE }
                    .flatMap { sys -> sys.planetIds.map { s.board.planets[it] } }
                    .filter { it.faceDown }
                    .flatMap { s.board.sitesForPlanet(it) }
                    .distinct()
                    .ifEmpty { s.board.outposts.map { it.dockNodeId } }
            }
            val reachableFree = targetPool
                .flatMap { t -> s.board.neighborsOf(t) + listOf(t) }
                .distinct()
                .filter { it != ship.nodeId && !s.hasShipAt(it) }
            if (reachableFree.isEmpty()) {
                val g = grant(SfResource.FUEL, 1)
                return if (g > 0) "Wormhole destination blocked; salvaged 1 Fuel." else "Wormhole fizzles harmlessly."
            }
            val dest = reachableFree[rng.nextInt(reachableFree.size)]
            val moved = s.ships.map { if (it.id == ship.id) it.copy(nodeId = dest) else it }
            s = s.copy(ships = moved)
            return "Ship #${ship.id} jumped through the wormhole!"
        }

        var bonusMp = 0
        val msg: String = when (cardId) {
            1 -> if (clampedChoice == 0) {
                val (pwr, _) = combatShake()
                if (pwr >= 5) {
                    addFamePieces(1)
                    val g = grant(SfResource.ORE, 1)
                    "Defeated corsairs (power $pwr)! +1 Fame piece, +$g Ore."
                } else {
                    val lost = takeAny(1)
                    "Corsairs overwhelmed you (power $pwr). Lost $lost resource(s)."
                }
            } else {
                val lost = takeAny(1)
                "Paid $lost resource(s) to the corsairs."
            }

            2 -> if (clampedChoice == 0) {
                val (pwr, _) = combatShake()
                if (pwr >= 6) {
                    addFamePieces(1)
                    val d = drawReserve(1)
                    "Cleared the nebula raiders (power $pwr)! +1 Fame piece, +$d Reserve card."
                } else {
                    val lost = takeAny(2)
                    "Raiders damaged your convoy (power $pwr). Lost $lost resource(s)."
                }
            } else {
                val lost = takeSpecific(SfResource.FUEL, 1)
                "Retreated safely, burning $lost Fuel."
            }

            3 -> if (clampedChoice == 0) {
                val lost = takeSpecific(SfResource.FUEL, 1)
                if (lost > 0 || tributeDiscount > 0) "Paid $lost Fuel for safe passage."
                else {
                    val d = takeAny(1)
                    "No Fuel on hand; pirates seized $d resource(s)."
                }
            } else {
                val (pwr, _) = combatShake()
                if (pwr >= 5) {
                    val g = grant(SfResource.GOODS, 1)
                    "Ran the blockade (power $pwr)! Seized $g Trade Goods."
                } else {
                    val lost = takeAny(1)
                    "Blockade clipped your hull (power $pwr). Lost $lost resource(s)."
                }
            }

            4 -> if (clampedChoice == 0) {
                val (pwr, _) = combatShake()
                if (pwr >= 7) {
                    addFamePieces(2)
                    "Crushed the Crimson Fleet (power $pwr)! +2 Fame pieces (+1 VP)."
                } else {
                    val lost = takeAny(2)
                    "Forced back by the Crimson Fleet (power $pwr). Lost $lost resource(s)."
                }
            } else {
                val lost = takeAny(2)
                "Paid $lost resource(s) in tribute."
            }

            5 -> if (clampedChoice == 0) {
                val (pwr, _) = combatShake()
                if (pwr >= 5) {
                    val g = grant(SfResource.ORE, 1)
                    "Drove off the buccaneers (power $pwr)! +$g Ore."
                } else {
                    val lost = takeAny(1)
                    "Buccaneers grabbed $lost resource(s) (power $pwr)."
                }
            } else {
                val lost = takeSpecific(SfResource.ORE, 1)
                "Paid $lost Ore to the buccaneers."
            }

            6 -> if (clampedChoice == 0) {
                val (pwr, _) = combatShake()
                if (pwr >= 6) {
                    addFamePieces(1)
                    "Claimed the outlaw bounty (power $pwr)! +1 Fame piece."
                } else {
                    val lost = takeAny(1)
                    "Outlaw escaped (power $pwr). Lost $lost resource(s)."
                }
            } else {
                "Ignored the bounty broadcast."
            }

            7 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.FUEL) >= 1) {
                takeSpecific(SfResource.FUEL, 1, applyDiscount = false)
                val g = grant(SfResource.GOODS, 1)
                "Traded 1 Fuel for $g Trade Goods."
            } else {
                "Declined the wandering barge's offer."
            }

            8 -> {
                val spend = clampedChoice.coerceIn(0, 3)
                if (spend == 0) "Declined the syndicate investment."
                else {
                    val paid = takeAny(spend, applyDiscount = false)
                    if (paid >= 2) {
                        val d = drawReserve(paid + 1)
                        "Syndicate paid off! Invested $paid, drew $d Reserve cards."
                    } else if (paid == 1) {
                        val g = grant(SfResource.GOODS, 1)
                        "Small return: invested 1, received $g Trade Goods."
                    } else "Nothing to invest."
                }
            }

            9 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.CARBON) >= 1) {
                takeSpecific(SfResource.CARBON, 1, applyDiscount = false)
                val d = drawReserve(2)
                "Swapped 1 Carbon for $d Reserve cards."
            } else {
                "Declined the Carbon speculator."
            }

            10 -> {
                val bid = clampedChoice.coerceIn(0, 3)
                if (bid == 0) "Passed on the provisions auction."
                else {
                    var paid = 0
                    repeat(bid) { if (takeSpecific(SfResource.FOOD, 1, applyDiscount = false) > 0) paid++ }
                    if (paid > 0) {
                        val d = drawReserve(paid)
                        addFamePieces(if (paid >= 2) 1 else 0)
                        "Won crate for $paid Food: +$d Reserve" + (if (paid >= 2) ", +1 Fame piece." else ".")
                    } else "No Food available to bid."
                }
            }

            11 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.GOODS) >= 1) {
                takeSpecific(SfResource.GOODS, 1, applyDiscount = false)
                val g = grant(SfResource.FUEL, 2)
                "Sold 1 Trade Goods for $g Fuel."
            } else {
                "Kept your Trade Goods."
            }

            12 -> if (clampedChoice == 0) {
                val goods = s.players[seat].countOf(SfResource.GOODS)
                val g = grant(SfResource.GOODS, if (goods >= 2) 2 else 1)
                "Freeport guild paid +$g Trade Goods."
            } else {
                val d = drawReserve(1)
                "Collected $d Reserve card from the freeport."
            }

            13 -> if (clampedChoice == 0 && s.players[seat].totalHand >= 1) {
                takeAny(1, applyDiscount = false)
                if (rng.nextBoolean()) {
                    val g = grant(SfResource.ORE, 2)
                    "Jackpot! Salvaged $g Ore."
                } else {
                    val g = grant(SfResource.CARBON, 1)
                    "Recovered $g Carbon."
                }
            } else {
                "Passed on the salvage auction."
            }

            14 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.FOOD) >= 1) {
                takeSpecific(SfResource.FOOD, 1, applyDiscount = false)
                addFamePieces(1)
                "Rescued stranded colonists! +1 Fame piece."
            } else if (clampedChoice == 0) {
                "No Food to spare; colonists waited for another ship."
            } else "Sailed past the stranded colonists."

            15 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.FUEL) >= 1) {
                takeSpecific(SfResource.FUEL, 1, applyDiscount = false)
                addFamePieces(1)
                "Towed the survey pod home! +1 Fame piece."
            } else "Left the survey pod adrift."

            16 -> if (clampedChoice == 0) {
                if (rng.nextInt(10) < 6) {
                    addFamePieces(1)
                    val g = grant(SfResource.FOOD, 1)
                    "Found survivors! +1 Fame piece, +$g Food."
                } else {
                    val lost = takeAny(1)
                    "It was a trap! Lost $lost resource(s)."
                }
            } else "Logged the beacon and moved on."

            17 -> {
                val give = clampedChoice.coerceIn(0, 2)
                if (give == 0) "Declined to share rations with the refugees."
                else {
                    var sent = 0
                    repeat(give) { if (takeSpecific(SfResource.FOOD, 1, applyDiscount = false) > 0) sent++ }
                    if (sent > 0) {
                        addFamePieces(sent)
                        "Shared $sent Food with refugees! +$sent Fame piece(s)."
                    } else "Had no Food to share."
                }
            }

            18 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.CARBON) >= 1) {
                takeSpecific(SfResource.CARBON, 1, applyDiscount = false)
                addFamePieces(1)
                "Patched the freighter's hull! +1 Fame piece."
            } else "Declined to donate Carbon."

            19 -> if (clampedChoice == 0) {
                addFamePieces(1)
                "Rescued the lost explorer! +1 Fame piece."
            } else {
                val d = drawReserve(1)
                "Logged explorer coordinates; gained $d Reserve card."
            }

            20 -> {
                val give = clampedChoice.coerceIn(0, 3)
                if (give == 0) {
                    val lost = removeFamePieces(1)
                    "Declined Council tribute." + if (lost > 0) " Lost $lost Fame piece." else ""
                } else {
                    val paid = takeAny(give, applyDiscount = false)
                    if (paid >= 2) {
                        addFamePieces(1)
                        "Council praised your $paid-card tribute! +1 Fame piece."
                    } else "Contributed $paid card(s) to the Council."
                }
            }

            21 -> if (clampedChoice == 0) {
                val dipCount = s.players[seat].friendshipCards.count { it.civ == AlienCiv.DIPLOMATS }
                if (dipCount > 0 || rng.nextInt(10) < 6) {
                    addFamePieces(1)
                    "Successful mediation! +1 Fame piece."
                } else {
                    val g = grant(SfResource.GOODS, 1)
                    "Talks stalled, received $g Trade Goods stipend."
                }
            } else "Remained neutral in the dispute."

            22 -> if (clampedChoice == 0) {
                val d = drawReserve(2)
                "Symposium rewarded you with $d Reserve card(s)."
            } else {
                addFamePieces(1)
                "Symposium honored you with +1 Fame piece."
            }

            23 -> if (clampedChoice == 0) {
                val g = grant(SfResource.GOODS, 1)
                "Open-lane vote passed! +$g Trade Goods."
            } else {
                val g = grant(SfResource.ORE, 1)
                "Tariff vote passed! +$g Ore."
            }

            24 -> if (clampedChoice == 0) {
                val g = grant(SfResource.FOOD, 1)
                addFamePieces(1)
                "Envoy commendation! +1 Fame piece, +$g Food."
            } else {
                val g = grant(SfResource.FUEL, 2)
                "Accepted +$g Fuel from the envoy."
            }

            25 -> if (clampedChoice == 0) {
                jumpShipToward(preferOutpost = false)
            } else {
                "Avoided the unstable wormhole."
            }

            26 -> if (clampedChoice == 0) {
                bonusMp = 2
                "Gravity slingshot engaged! +2 flight speed for every ship this turn."
            } else {
                val g = grant(SfResource.FUEL, 1)
                "Played safe and conserved +$g Fuel."
            }

            27 -> if (clampedChoice == 0) {
                jumpShipToward(preferOutpost = true)
            } else {
                "Bypassed the ancient fold-gate."
            }

            28 -> if (clampedChoice == 0 && s.players[seat].countOf(SfResource.CARBON) >= 1) {
                takeSpecific(SfResource.CARBON, 1, applyDiscount = false)
                "Shielded against the solar flare with 1 Carbon."
            } else {
                val lostFame = removeFamePieces(1)
                if (lostFame > 0) "Solar flare rattled morale! Lost $lostFame Fame piece."
                else {
                    val lost = takeAny(1)
                    "Solar flare singed your hold. Lost $lost resource(s)."
                }
            }

            29 -> if (clampedChoice == 0) {
                if (rng.nextInt(10) < 7) {
                    val g1 = grant(SfResource.ORE, 1)
                    val g2 = grant(SfResource.FUEL, 1)
                    "Braved the ion storm! Salvaged +$g1 Ore, +$g2 Fuel."
                } else {
                    val lost = takeAny(1)
                    "Ion storm knocked out a cargo bay. Lost $lost resource(s)."
                }
            } else "Detoured safely around the ion storm."

            30 -> if (clampedChoice == 0) {
                if (rng.nextBoolean()) {
                    val d = drawReserve(2)
                    "Probe held ancient charts! +$d Reserve cards."
                } else {
                    val lost = takeAny(1)
                    "Probe discharged an EMP! Lost $lost resource(s)."
                }
            } else "Left the derelict probe undisturbed."

            31 -> if (clampedChoice == 0) {
                val lost = takeSpecific(SfResource.FUEL, 1, applyDiscount = false)
                "Dodged the micro-meteor swarm, spending $lost Fuel."
            } else {
                val pwr = s.players[seat].effectiveCombat
                if (pwr >= 2) "Cannon defense vaporized the meteors!"
                else {
                    val lost = takeAny(1)
                    "Hull took a hit (combat $pwr). Lost $lost resource(s)."
                }
            }

            32 -> if (clampedChoice == 0) {
                val g1 = grant(SfResource.FUEL, 1)
                val g2 = grant(SfResource.FOOD, 1)
                "Claimed +$g1 Fuel and +$g2 Food from the cache."
            } else {
                val g1 = grant(SfResource.ORE, 1)
                val g2 = grant(SfResource.CARBON, 1)
                "Claimed +$g1 Ore and +$g2 Carbon from the cache."
            }

            else -> "The signal fades into deep space."
        }

        return Resolution(state = s, message = msg, bonusMovement = bonusMp)
    }
}
