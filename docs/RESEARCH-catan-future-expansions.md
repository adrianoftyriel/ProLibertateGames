# Katan future expansions: research notes

Status: **research only, nothing implemented.** Sources are web summaries (catan.com, fan wikis, reddit). Numbers marked **(verify)** conflict with my memory of the rulebooks or came from a single non-official source. Check the official rulebook PDFs before writing a `RULES-*.md`.

Existing architecture to build on (see `CLAUDE.md`): `CatanOptions.expansions` toggles, optional state sub-objects (`CatanState.ck`, `.sea`), and `state.topo` (board geometry). New expansions should follow that pattern.

## Summary

| Expansion | Type | Fits current architecture? | Effort | Priority |
| --- | --- | --- | --- | --- |
| Traders & Barbarians | Add-on, modular: 4 variants + 5 scenarios | Yes. Each module is an independent toggle | Low to high, depending on module | **1st** |
| Explorers & Pirates | Add-on, near-total rule overhaul | Partly. Needs a new movement and cargo model, and a hidden-tile board | High | 2nd |
| Starfarers of Catan | Standalone game, different board and rules | No. It would be a separate catalogue game | Very high | 3rd |

---

## 1. Traders & Barbarians

Modular, so it can ship piece by piece. Each module is an independent toggle and can combine with the base game and, in some cases, with Seafarers or C&K.

### Variants, cheapest first
1. **Friendly Robber.** The robber cannot be placed on a hex of a player with 2 or fewer VP **(verify the exact threshold)**. Trivial rule filter.
2. **Catan for Two.** Base-game rules with neutral player pieces and a trade mechanic. The neutral players need simple scripted behaviour.
3. **Harbormaster.** A 2 VP card for the first player with 3 harbour-points. It transfers when someone passes the holder. Easy to add, with a scoring hook like Longest Road.
4. **Event Cards.** A deck replaces the dice, with an event and a production number on each card. Needs the deck, the events and a shuffle schedule. Many events interact with other modules **(verify the full list)**.

### Scenarios
| Scenario | Core mechanic | Notes for implementation |
| --- | --- | --- |
| Fishermen of Catan | Fish tokens from coast and lake hexes, spent on actions. The Old Boot is a -1 VP penalty | New resource type, a fish-token pool, a lake tile, the Old Boot hand-off. Fits `state.ext` style well |
| Rivers of Catan | Gold from river-adjacent buildings, bridges, a penalty for the fewest gold at the end | Edge-type "river" in the topology, bridge cost, an end-game check |
| Caravans | Camels placed by **player vote** (resource bids) on a desert route. Roads and buildings next to camels score bonuses | Simultaneous bidding is awkward for LAN play. It needs a "sealed bid" phase, and an AI bid heuristic |
| Barbarian Attack | Barbarians land on coast hexes. Players place knights to defend. Captured barbarians give gold or VP | Replaces the robber. Needs a barbarian spawn schedule and knight placement, much like the C&K barbarian track |
| Traders & Barbarians (flagship) | A wagon carries goods (glass, marble, tools) from source hexes to the castle, warehouse and similar. Deliveries pay gold and VP. Wagons can be upgraded | A route and graph-movement problem. A new piece with its own movement phase |

**Recommended order:** Friendly Robber, Harbormaster, Fishermen, Rivers, Event Cards, Barbarian Attack, Catan for Two, Caravans, flagship.

---

## 2. Explorers & Pirates

A near-total replacement of the building and movement game. The final scenario combines all missions. Intended as a campaign, with earlier scenarios teaching mechanics one at a time: Landfall, Fish for Catan, Spices for Catan, Pirate Lairs, and the full Explorers & Pirates.

### Key mechanics
- **Ships and settlers move.** Pieces have a movement allowance, which can be upgraded. Ships carry settlers, crews, fish, spices and gold.
- **No roads and no cities.** Harbor settlements take the place of cities, and the Longest Road card gives way to achievement tiles.
- **Exploration.** Hexes start hidden (face down) and are revealed when a ship ends its move beside them. Revealed tiles can be land, gold field, fish shoal, spice farm or pirate lair. A **hidden-information board**, which needs consistent reveal order across LAN clients.
- **Gold.** A wild currency, exchanged 2:1 for any resource. The anti-frustration mechanism.
- **Missions.** Fish and spice deliveries to the Council, and pirate lair conquest by crews. Each pays VP.
- **Victory.** A scenario-dependent VP target. **(verify the VP values: the sources disagreed on harbor settlement and lair VP.)**

### Implementation challenges
- A movement-point turn phase with undo, which the base game does not have.
- Pathfinding and legal-move generation for ships, settlers and crews, with cargo capacity.
- Hidden-tile reveal. The host must hold the tile deck and send tiles only when revealed, which fits the existing authoritative-host model.
- A much larger AI decision space (movement plus cargo plus missions). It needs a scripted mission planner rather than a heuristic like the base-game AI.
- The board is bigger and mostly water. It would reuse `Topology` and the Seafarers sea geometry.

**Suggested path:** the first two scenarios (Landfall, Fish for Catan) as a vertical slice, to prove the movement and cargo model before committing to the rest.

---

## 3. Starfarers of Catan

A standalone game, not an expansion. It shares the Catan name and the 5-resource theme but little else. Players fly spaceships over a grid of space lanes instead of building on hexes.

### Key mechanics
- **Mothership and ships.** The mothership holds boosters and cannons. Colony and trade ships are built from spaceports.
- **Flight.** The speed of a flight is chance-based, and range is the base speed plus boosters. Movement is along lanes.
- **Resources.** Fuel, food, ore, carbon and trade goods, produced by planetary systems on dice rolls. A colony yields 1 and a spaceport doubles it.
- **Colonies and spaceports.** A colony scores 1 VP and a spaceport 2 VP. Spaceports are shipyards.
- **Trade stations.** Placed at alien outposts. They give VP and friendship benefits.
- **Encounter cards.** Triggered when a flight result is the encounter symbol. They give narrative choices, challenges and rewards.
- **Fame medals.** Heroic deeds (pirate bases, ice planets, missions) earn medal pieces that score VP.
- **Victory.** One source says 15 VP; I recall 14. **(verify)**

### Implementation challenges
- A separate `GameRules`, `GameAi` and screen, and a separate catalogue entry.
- The physical-mothership flight mechanic (shaking a ball) has no direct digital analogue, so a replacement RNG must be designed.
- A lane-grid board, a card deck for encounters (many cards, with text), and a large ship-module system.
- It will not reuse the base-game or Seafarers rules, though the board rendering and networking layers are game-agnostic.

**Recommendation:** leave this one last, or skip it. It is a new game, not an add-on, and its cost is closer to adding a new title than another Katan option.

---

## Cross-cutting notes

- **Combinations.** The official rules allow some T&B scenarios with Seafarers or C&K. Each combination needs its own review, so plan the toggle matrix early.
- **Gold coins** show up in T&B (Rivers, Barbarians), E&P and Seafarers. The existing Seafarers gold field code should be reviewed for reuse.
- **Simultaneous input** (Caravans votes) and **hidden information** (E&P tiles, Starfarers encounter cards) both need protocol additions in the LAN layer.
- **Licensing:** Catan is a trademark of Catan GmbH. The in-repo naming ("Katan") already avoids it. Keep expansion names neutral too (for example, "Traders & Barbarians" would need a renamed title).

## Open questions
1. Which T&B modules should ship first: all four variants, or a few scenarios?
2. Is Explorers & Pirates a campaign (scenarios in order) or a single combined game?
3. Is Starfarers in scope, given it is a different game?
4. Should I fetch the official rulebook PDFs to replace the **(verify)** items?
