# Katan: Traders & Barbarians

Traders & Barbarians is an expansion switched on at setup (`CatanOptions.expansions`),
made of **four modular variants** (`CatanOptions.tbVariants`) and **five scenarios**
(`CatanOptions.tbScenario`). Code lives in `game/catan/CatanTb*.kt`, state behind
`CatanState.tb` (null when the expansion is off).

## Variants (combinable with the base game and scenarios)

* **Friendly Robber.** The robber cannot be moved onto any hex adjacent to a building
  belonging to a player with 2 or fewer public victory points, and such players cannot
  be robbed. If every land hex borders a 2-VP player, the robber moves to a desert/return
  hex without stealing.
* **Event Cards.** Replaces the two dice with a 36-card probability deck (exact 2d6
  distribution) plus a *New Year* reshuffle card shuffled into the bottom six. Each
  card resolves its event before producing for its number:
  * *Calm Sea* — player(s) with the most harbour points take 1 resource from the bank.
  * *Robber Flees!* — the robber returns to the desert without stealing.
  * *Trade Advantage* — the holder of Longest Road takes 1 resource from the bank.
  * *Good Neighbors* — each player with cards gives 1 card of choice to the next seat.
  * *Epidemic* — cities produce 1 resource instead of 2 this turn.
  * *Earthquake* — each player with more than 2 roads loses 1 open-end road.
  * *Plentiful Year* — every player takes 1 resource of choice from the bank.
  * *Tournament* — player(s) with the most played knights take 1 resource from the bank.
  * *Neighborly Assistance* — player(s) with the fewest VP take 1 card from a leader.
  * *Conflict* — sole leader in played knights steals 1 random card from another player.
* **The Harbormaster.** 1 point per settlement and 2 per city on a harbour; first to 3
  takes the 2 VP Harbormaster title, stolen by strictly higher harbour points.
* **Katan for Two.** Enables 2-player games (`playerCount = 2`):
  * Two neutral towns and roads start on the island. Whenever you build a road (not free)
    you place 1 neutral road; whenever you build a settlement you place 1 neutral
    settlement and road.
  * Each turn has **two production rolls**; the second roll rerolls if it matches the first.
  * Each player starts with **5 trade tokens** and earns tokens for settling on the coast
    (+1), beside the desert (+2), or both (+3). Once per turn you may discard a played
    knight for +2 tokens.
  * Spend **1 token** (if trailing or tied in VP) or **2 tokens** (if leading) for:
    *Forced Trade* (draw up to 2 random cards from your opponent and return the same count)
    or *Move Robber* (return robber to desert).

## Scenarios

### 1. The Fishermen of Katan (default 10 VP)
* The desert becomes a **Lake** (produces fish on 2, 3, 11, 12). Six coastal **Fishing Grounds**
  carry numbers 4, 5, 6, 8, 9, 10.
* Pool of **29 fish tokens** (11×1, 10×2, 8×3) and **1 Old Boot**. Players hold at most 7
  fish tokens (Old Boot exempt).
* Spend fish on your turn: **2** move robber off the island, **3** steal a random card,
  **4** take any resource from the bank, **5** build 1 free road, **7** draw 1 dev card.
* **Old Boot:** Requires +1 extra VP to win while held; may be passed to any player with
  equal or higher visible VP.

### 2. The Rivers of Katan (default 10 VP)
* Two rivers (3-hex and 4-hex) cross the island, ending in two non-producing **Swamps**.
  Tokens 2 and 12 are combined (`2/12`).
* Roads and settlements touching a river hex earn **+1 gold**. Building a **Bridge**
  (1 lumber + 2 brick, max 3 per player) across a river crossing earns **+3 gold** and
  counts toward Longest Road.
* Up to twice per turn, trade **2 gold** to the bank for 1 resource of choice.
* **Wealthiest Settler (+1 VP):** strictly most gold (> 0). **Poor Settler (-2 VP):**
  all players tied for fewest gold.

### 3. The Caravans (default 12 VP)
* Central **Oasis** anchors 3 camel caravans. Whenever anyone builds a settlement or city,
  players bid Wool and/or Grain to steer the next camel onto an open, non-branching path.
* Any road sharing an edge with a camel counts as **2 segments** for Longest Road.
* Any settlement or city adjacent to **2 or more** camel edges scores **+1 VP**.

### 4. Barbarian Attack (default 12 VP)
* Central **Castle**. Whenever anyone builds a settlement or city, 3 barbarians land on
  coastal hexes (3 rolls, rerolling 7; max 3 barbarians per hex). A hex with 3 barbarians
  is **conquered** (no production; buildings touching only conquered hexes score 0 VP).
* Standard development cards are replaced by **25 scenario cards**: *Knighthood* (place
  knight on Castle edge), *Swift Knight* (place anywhere), *Treason* (+2 gold and move
  2 barbarians), and *Victory Point*.
* After trading/building, move knights up to 3 edges (or 5 for 1 grain). On coastal hexes
  where adjacent knights outnumber barbarians, the hex is liberated, barbarians become
  **prisoners** (2 prisoners = **+1 VP**, plus +1 gold each), and each participating knight
  rolls for casualties (1–3 removed, 4–6 survives).

### 5. Traders & Barbarians (flagship, default 13 VP)
* **Castle**, **Glassworks**, and **Quarry** trade hexes sit on the island; 3 barbarians
  patrol interior roads. On a 7, move a barbarian to another edge and steal 1 card.
* Each player commands a **Baggage Train** (Levels 1–5):
  * L1→L2 & L2→L3 cost 1 lumber + 1 ore + 1 wool; L3→L4 & L4→L5 cost 2 lumber + 1 ore + 1 wool.
  * Levels 1–5 grant 4/5/6/7/8 MP, pay 1/2/3/4/5 gold per delivery, drive off barbarians on
    a 1d6 roll of none/6+/5+/4+/3+, and Level 5 awards **+1 VP**.
* After trading/building, move your wagon along edges: own road = 1 MP, opponent road = 1 MP
  + 1 gold toll, no road = 2 MP, barbarian on edge = +2 MP. Once per turn, spend 1 grain
  for +2 MP. Delivering a commodity to its destination scores **+1 VP**, pays gold, and
  loads the next delivery.
