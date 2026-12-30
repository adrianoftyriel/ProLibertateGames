# Starfarers of Katan — Official Rules Reference

> **Naming note:** To avoid trademark issues, this repository uses **Katan** in place of the trademarked game title. The catalogue id is `starfarers` and this document serves as the authoritative rules reference for **Starfarers of Katan**.
>
> **Edition baseline:** Rules follow the **2019 revised edition** (*CATAN: Starfarers*), preferring it wherever it differs from the 1999 original (*The Starfarers of Catan*). Differences from the 1999 edition and deliberate digital adaptations are explicitly called out.

---

## 1. Overview & Win Condition

- **Players:** 3 or 4 players.
- **Victory target:** **15 Victory Points (VP)**, checked immediately during the active player's turn.
- **Starting score:** Every player begins at **4 VP** (2 Colonies at 1 VP each + 1 Spaceport at 2 VP).
- **Turn order:** Fixed 3-phase sequence on each player's turn:
  1. **Production Phase** (roll 2d6, resolve planetary production or a 7, collect Supplies from Earth)
  2. **Trade & Build Phase** (domestic & supply trading, build ships/spaceports/mothership upgrades)
  3. **Flight Phase** (mothership ball draw, optional Encounter Card, move all active ships, explore/resolve/land)

### Victory Point Sources

| Source | VP Value | Can Be Lost? |
| :--- | :---: | :--- |
| Colony | **1 VP** | No |
| Spaceport (upgrades a Colony) | **2 VP** (+1 net) | No |
| Alien Friendship Marker (1 per civilization) | **2 VP** | Yes — stolen if another player builds **strictly more** Trade Stations at that outpost |
| Pirate Base Token (defeated) | **1 VP** (full Fame Medal) | No (permanent) |
| Ice Planet Token (terraformed) | **1 VP** (full Fame Medal) | No (permanent) |
| Loose Fame Medal Pieces (from Encounters) | **2 pieces = 1 VP** | Yes — certain negative Encounter Cards remove loose pieces |
| Trade Station (placed at Alien Outpost) | **0 VP directly** | Grants 1 Friendship Card & competes for the 2 VP Friendship Marker |

---

## 2. Board & Galaxy Topology

### Home Systems ("Catanian Colonies")
- **4 starting planetary systems** along the bottom edge of the board.
- Their number discs carry Greek letters (**α, β, γ, δ**) on the back for standard vs. variable setup.
- Discs in the home systems start **face-up** so production begins on turn 1.

### Deep Space Sectors (Variable in 2019 Edition)
- **16 modular space sectors** in the box (**15** placed face-up into the frame slots in standard setup; the 1999 edition used a fixed board).
- Sectors contain:
  - **Planetary systems** (typically 3-planet clusters with face-down exploration number discs)
  - **4 Alien Civilization Outposts** (one per base-game civilization; each has up to **5** Trade Station docking slots)
  - **Empty space / flight lanes** connecting intersections across the galaxy
- **Colony cap per planetary system:**
  - **4 players:** up to **3 colonies** per planetary system.
  - **3 players:** up to **2 colonies** per planetary system (once 2 colonies exist, the 3rd site is permanently blocked).

### Number Discs & Special Tokens
- **36 Number Discs** total in the box:
  - Home system face-up discs (α, β, γ, δ)
  - Deep-space face-down exploration discs (including hidden Pirate Base & Ice Planet triggers)
  - **5 reserve number discs** placed beside the board to replace cleared Pirate Bases and Ice Planets so those planets can begin producing resources
- **5 Special Planetary Tokens** placed face-up beside the board during setup:
  - **3 Pirate Base tokens** (reverse side = permanent 1 VP Fame Medal; require **Cannons**)
  - **2 Ice Planet tokens** (reverse side = permanent 1 VP Fame Medal; require **Freight Pods**)
  - Typical challenge thresholds: Pirate Bases **3–5 Cannons**, Ice Planets **2–4 Freight Pods**.
  - A colony **cannot** be built adjacent to an uncleared Pirate Base or Ice Planet.
- **Wormholes:** Present in the base game as **Encounter Cards #25–27** (*"You approach a wormhole"*), which reposition ships across space. (If modeled as optional map nodes in the digital engine, treat them as a documented scenario/adaptation — see §10.)

### Alien Civilizations (Base Game: 4)
1. **Green Folk**
2. **Merchants**
3. **Scientists**
4. **Diplomats**

> *Note:* The 5th civilization (**The Travelers**) was introduced in the **5–6 Player Extension** and is out of scope for the 3–4 player base game.

---

## 3. Resources, Bank Supply & Catch-Up Rule

### Resource Deck — 100 Cards Total
Five resources, **20 cards each**:

| Resource | Total | Open Supply Tray | Reserve Pile (`?`) |
| :--- | :---: | :---: | :---: |
| **Fuel** | 20 | 12 | 8 |
| **Food** | 20 | 12 | 8 |
| **Ore** | 20 | 12 | 8 |
| **Carbon** | 20 | 12 | 8 |
| **Trade Goods** (*Goods*) | 20 | 12 | 8 |
| **Total** | **100** | **60** | **40** |

During setup, shuffle **8 cards of each resource** (40 cards total) face-down to form the **Reserve Pile (`?`)**. The remaining **12 of each** form the open Supply trays.

### Production Phase
1. Roll **2d6**.
2. If the sum is **not 7**:
   - Every planet with a matching face-up number disc produces **1 matching resource** for each adjacent **Colony** and **2** for each adjacent **Spaceport** (plus applicable **Green Folk** Friendship Card bonuses).
   - If the open Supply for a resource cannot satisfy all players simultaneously, distribute fairly or none if insufficient for all.
3. **Supplies from Earth (2019 Catch-Up / Anti-Frustration Rule):**
   - On **your own turn**, during the Production Phase, draw random resource cards face-down from the **Reserve Pile (`?`)** based on your current VP total:
     - **4–7 VP:** **2** cards
     - **8–9 VP:** **1** card
     - **10+ VP:** **0** cards
   - This applies **even if** your planets produced 0 resources on the roll, and **even if a 7 was rolled**.

### Rolling a 7 (**NO Robber!**)
*Starfarers* has **no robber token** and does not block planetary production hexes. When **7** is rolled:
1. **No planetary production** occurs.
2. **Discard:** Every player holding **more than 7 resource cards** (8+) chooses **half rounded down** (`floor(handSize / 2)`) and returns them to the open Supply trays.
3. **Steal:** The active player chooses **any opponent** holding at least 1 resource card and takes **1 random card** from their hand.
4. **Supplies from Earth:** The active player still receives their VP-based draw (0–2 cards) from the Reserve Pile as normal.

---

## 4. Pieces, Building Costs & Caps

### Player Pieces — 92 Total (23 per color × 4 colors)

| Piece | Per Player | Purpose |
| :--- | :---: | :--- |
| **Colony** | **9** | Worth **1 VP** on a planet site; combines with a Transporter to form a Colony Ship |
| **Spaceport Ring** | **3** | Upgrades an existing Colony into a Spaceport (**2 VP total**); launchpad for new ships |
| **Trade Station** | **7** | Docked at Alien Outposts via Trade Ships; grants a Friendship Card & competes for the 2 VP Friendship Marker |
| **Transporter** | **3** | Reusable hull combined with a Colony or Trade Station module (max **3 active ships** in space simultaneously); returns to player supply when the ship lands |
| **VP Marker** | **1** | Tracks victory points on the 15-space track |

### Mothership Upgrades (Box Supply & Per-Player Caps)

| Upgrade | Box Total | Max Per Player | Cost | Effect |
| :--- | :---: | :---: | :--- | :--- |
| **Booster** | 24 | **6** | **2 Fuel** | **+1** Flight Speed (applies to every ship) |
| **Cannon** | 24 | **6** | **2 Carbon** | **+1** Combat Strength (Pirate Bases & Encounters) |
| **Freight Pod** | 20 | **5** | **2 Ore** | Required for Ice Planets & docking Trade Stations |

### Construction Costs

| Item | Cost | Total Cards | Placement / Notes |
| :--- | :--- | :---: | :--- |
| **Colony Ship** | 1 Ore + 1 Fuel + 1 Carbon + 1 Food | 4 | Requires 1 free Transporter + 1 free Colony; placed on an open intersection adjacent to one of your **Spaceports** |
| **Trade Ship** | 1 Ore + 1 Fuel + 2 Trade Goods | 4 | Requires 1 free Transporter + 1 free Trade Station; placed on an open intersection adjacent to one of your **Spaceports** |
| **Spaceport** | 3 Carbon + 2 Food | 5 | Upgrades an existing **Colony** (requires 1 free Spaceport ring); **2 VP total** |
| **Booster** | 2 Fuel | 2 | Attached to Mothership (max **6**) |
| **Cannon** | 2 Carbon | 2 | Attached to Mothership (max **6**) |
| **Freight Pod** | 2 Ore | 2 | Attached to Mothership (max **5**) |

---

## 5. Mothership & Flight Phase

### Mothership Ball Composition (Exact Probabilities)
The box contains **28 balls** (20 active + 8 spares). Each player's mothership holds **5 active balls**:
- **2 Yellow** (value **2** each)
- **1 Red** (value **3**)
- **1 Blue** (value **1**)
- **1 Black** (triggers an **Encounter**; value **0** for combat checks)

Each shake draws **2 balls without replacement** — there are $\binom{5}{2} = \mathbf{10}$ equally likely unordered pairs:

| Outcome | Matching Pairs | Count | Probability | Base Speed |
| :--- | :--- | :---: | :---: | :---: |
| **Encounter** (Black present) | `(B,K), (Y1,K), (Y2,K), (R,K)` | **4 / 10** | **40%** | **3** (fixed, after resolving encounter) |
| **No Encounter — Speed 3** | `(B,Y1), (B,Y2)` | **2 / 10** | **20%** | **3** (`1 + 2`) |
| **No Encounter — Speed 4** | `(B,R), (Y1,Y2)` | **2 / 10** | **20%** | **4** (`1 + 3` or `2 + 2`) |
| **No Encounter — Speed 5** | `(Y1,R), (Y2,R)` | **2 / 10** | **20%** | **5** (`2 + 3`) |

- **Expected base speed:** $0.4(3) + 0.2(3) + 0.2(4) + 0.2(5) = \mathbf{3.6}$.
- **Encounter timing:** When a Black ball appears, resolve the drawn **Encounter Card first**; then **your ships still move** using **base speed = 3** (the second ball is ignored for speed).
- **Combat checks:** When an Encounter Card asks for a mothership shake to test strength, sum the 2 drawn balls (**Black = 0**, Blue = 1, Yellow = 2, Red = 3) + your **Cannons** + applicable **Scientist** bonuses.

### Movement & Landing Rules
- **Total Flight Speed** = `Base Speed + Mothership Boosters + Scientist Speed Bonuses`.
- **Full speed per ship (NOT split):** **Each** active ship in space receives the **full** Total Flight Speed and moves independently along space lanes.
- **Exploration:** Moving a ship adjacent to an unexplored planetary system reveals its face-down number disc(s). If a Pirate Base or Ice Planet symbol appears, replace the disc with the corresponding large token from beside the board.
- **Defeating a Pirate Base (3 tokens):** While adjacent with a ship, if `Cannons + Scientist combat bonuses >= Pirate Base strength`, claim the Pirate Base token (flipped to a **permanent 1 VP Fame Medal**) and replace it with a reserve number disc.
- **Terraforming an Ice Planet (2 tokens):** While adjacent with a ship, if `Freight Pods >= Ice Planet requirement`, claim the Ice Planet token (flipped to a **permanent 1 VP Fame Medal**) and replace it with a reserve number disc.
- **Founding a Colony:** A **Colony Ship** landing on an open planet site converts into a **Colony** (1 VP), provided:
  - the planet has a normal face-up number disc (no uncleared Pirate Base or Ice Planet), and
  - the system has fewer than **3 colonies** (4-player) or **2 colonies** (3-player).
  - The **Transporter** returns immediately to your supply (free to build a new ship later).
- **Establishing a Trade Station:** A **Trade Ship** docking at an Alien Outpost converts into a **Trade Station**, provided:
  - your **Freight Pods** count is **strictly greater than** the number of Trade Stations **already** at that outpost (all players combined):
    - 1st station → **≥ 1** Freight Pod
    - 2nd station → **≥ 2** Freight Pods
    - 3rd station → **≥ 3** Freight Pods
    - 4th station → **≥ 4** Freight Pods
    - 5th station → **≥ 5** Freight Pods
  - The **Transporter** returns immediately to your supply.
  - Choose **1 available Friendship Card** from that civilization's stack.
  - Claim or steal the civilization's **Friendship Marker (2 VP)** if you are the first player there or now have **strictly more** Trade Stations at that outpost than the current holder.

---

## 6. Encounter Card Deck (32 Cards)

- Base game includes **32 Encounter Cards**, numbered **1–32** (shuffled face-down; reshuffled when exhausted).
- Drawn whenever a **Black ball** appears during the mothership shake at the start of the Flight Phase.
- In tabletop play, the player to the left reads the card aloud so the active player cannot see outcomes beforehand.

### Choice Structure
Nearly every card uses one of two interactive decision structures:
1. **Yes / No decision** (e.g., assist a distressed vessel, fight or pay tribute to pirates, enter a risky anomaly).
2. **Choose a number** (typically **0–3** resources offered to a merchant, pirate, or council representative).

### Thematic Categories
1. **Space Pirates:** Demand tribute or trigger a mothership combat check (`2-ball sum (Black = 0) + Cannons + Scientist bonus`); victory yields Fame Medal pieces / resources, defeat costs resources or Fame Medal pieces.
2. **Merchants / Traders:** Offer speculative exchanges or bulk discounts for resource cards.
3. **Lost People / Distress Calls:** Rescue/supply choices that typically reward **Fame Medal pieces** (2 pieces = 1 VP).
4. **Diplomats / Intergalactic Council:** Galactic reputation tests granting fame bonuses, resource gifts, or tribute penalties.
5. **Wormholes (Cards #25–27):** Spatial anomalies that can teleport or reposition ships.
6. **Hazards / Anomalies:** Solar flares, engine wear, fuel leaks, or salvage opportunities.

> **Important rule:** Encounter Cards reward/penalize **resources, Fame Medal pieces, or ship/movement effects** — they do **not** grant Alien Friendship Cards. **Friendship Cards** are earned exclusively by establishing a **Trade Station** at an Alien Civilization's outpost.

---

## 7. Alien Civilizations, Friendship Cards & Markers

There are **20 Friendship Cards** (**5 per civilization**) and **4 Friendship Markers** (1 per civilization, **2 VP** each).

- Cards take effect immediately, are permanent, cannot be traded, and cannot be lost.
- Cards stack additively with physical mothership modules (allowing virtual bonuses beyond the physical caps of 6 Boosters / 6 Cannons).

| Civilization | Theme & Card Effects (5 cards each) |
| :--- | :--- |
| **Green Folk** | **Resource production bonuses** — gain **+1 extra** resource of the specified type (Fuel, Food, Ore, Carbon, etc.) whenever any of your colonies/spaceports produce that resource on a non-7 roll. |
| **Merchants** | **Supply trade ratio upgrades** — improve bank exchange rates (e.g. **2:1** for specific standard resources, **1:1** for Trade Goods). |
| **Scientists** | **Starship technology** — permanent virtual **+Speed** (booster-equivalent) and **+Combat Strength** (cannon-equivalent) bonuses that bypass physical mothership slot caps. |
| **Diplomats** | **Galactic politics & aid** — resource assistance, fame bonuses, and reduced tribute/penalty effects (e.g. protection on rolls of 7 or encounter tribute mitigation). |

### Friendship Marker Ownership (2 VP Each)
- **First player** to establish a Trade Station at a civilization's outpost takes its **Friendship Marker** (**+2 VP**).
- Ownership transfers (**+2 VP** to challenger, **−2 VP** to former holder) **only** when another player has **strictly more** Trade Stations at that outpost than the current holder. Ties do **not** transfer ownership.

---

## 8. Trading Rules

Available only during the active player's **Trade & Build Phase** (no trading during Flight or Production):

### Supply (Bank) Trade — Unlimited Per Turn
- **Standard resources (Fuel, Food, Ore, Carbon):** **3:1** default (return 3 identical cards → receive 1 of choice).
- **Trade Goods:** **2:1** default (return 2 Trade Goods → receive 1 of any other resource).
- **With Merchant Friendship Cards:** Improved rates as stated on the card (e.g. **2:1** for specified standard resources, **1:1** for Trade Goods).
- *Note:* Unlike base *Katan*, there are **no coastal harbors** and no 4:1 default ratio.

### Domestic Trade (Player-to-Player)
- Only the **active player** may initiate or be party to a trade.
- Players may negotiate any bundle of resource cards (no pure 0-for-X gifting, no trading identical types for net zero, no trading Friendship Cards or Fame Medals).
- Unlimited trades per turn, subject to hand contents and digital UI/AI offer limits.

---

## 9. Setup Order (3 & 4 Players)

### Standard (First Game) Setup
1. Place the **4 Catanian Colony** home systems with their designated face-up Greek-letter discs (`α, β, γ, δ`).
2. Populate the **15 modular space sectors** face-up in the frame slots. Place face-down exploration discs on all deep-space planets.
3. Place the **3 Pirate Base tokens**, **2 Ice Planet tokens**, and **5 reserve number discs** beside the board.
4. Place the **4 Alien Friendship Markers** and **4 stacks of 5 Friendship Cards** beside their respective outposts.
5. Build the **Reserve Pile (`?`)**: shuffle **8 of each resource** (40 cards). Place remaining **12 of each** (60 cards) in open Supply trays.
6. Shuffle the **32 Encounter Cards** face-down.
7. Each player takes 1 color set (**9 Colonies, 3 Spaceport Rings, 7 Trade Stations, 3 Transporters, 1 VP Marker**), **0 starting resource cards**, and their mothership loaded with **2 Yellow, 1 Red, 1 Blue, 1 Black** balls.
8. Place each player's preset starting pieces on the Catanian Colonies: **2 Colonies + 1 Spaceport (= 4 VP)** and **1 Colony Ship** adjacent to the Spaceport.
9. **3-Player adjustment:** Place a dummy **4th player's** 2 Colonies + 1 Spaceport on the remaining preset home sites to block them, and enforce the **2-colony cap per deep-space planetary system**.

### Variable Setup (Experienced Players)
- Randomize the modular deep-space sectors and Greek-letter home discs (within α/β/γ/δ groups).
- Conduct a **4-round starting placement** (place 3 colonies, upgrade 1 to a spaceport + launch a starting ship, select initial mothership upgrades/resources/fame medal per Almanac rules).

---

## 10. Notable Differences (1999 vs. 2019) & Digital Adaptations

### Key 2019 Revised Edition Changes (vs. 1999 Original)
- **Variable modular board** (16 sectors) replacing the 1999 fixed board.
- **Supplies from Earth** catch-up rule (2/1/0 Reserve cards for 4–7 / 8–9 / 10+ VP) codified on the VP track.
- **Streamlined Supply trading:** 3:1 standard, 2:1 Trade Goods directly with the bank.
- **Simplified Friendship Markers:** moved off the fixed board edge into clean player-area tokens alongside 5-card stacks per outpost.
- **Uniform Transporters** replacing 1/2/3-ringed molds; streamlined mothership slots (6 Boosters / 6 Cannons / 5 Freight Pods).
- **Color swap:** White replaced Green in the base 4-player box.

### Deliberate Digital Adaptations
- **Exact-probability mothership RNG:** Replaces the physical plastic ball-shaker with an exact uniform draw of 2 balls without replacement from `{Y, Y, R, B, K}` (40% Encounter with fixed base speed 3; 20% each for base speeds 3, 4, 5; combat checks sum 2 drawn balls with `K = 0`). Uses the match's deterministic seeded RNG so games are reproducible and save/round-trip safe.
- **Hidden-info Encounter UI:** In tabletop play another player reads the card; digitally, the prompt and choices are presented cleanly while hiding future branch outcomes until chosen.
- **Graph-based galaxy map:** Hex/sector positions, planet sites, space lanes, and Alien Outposts are represented as an exact integer coordinate graph (no floating-point hit-testing), with wormholes (#25–27) acting as Encounter-triggered jumps.
- **Explicit resource/piece caps:** Engine enforces exact bank supplies, Reserve Pile reshuffling, per-player piece caps (9/3/7/3), and mothership upgrade caps (6/6/5).
- **Trade UX:** Supports instant Supply trades (3:1 / 2:1 / Merchant ratios) and structured player-to-player offers with AI evaluation.
- **3-player balance:** Blocks the unused 4th home-system sites and caps deep-space planetary systems at 2 colonies.
- **Optional starting-speed/short-target toggle:** Setup screen may expose a shorter VP target (e.g. 10 / 12 / **15** VP default) and Fixed vs. Variable galaxy layout, matching the repo's `catan` convention.
