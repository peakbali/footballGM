# FootballGM: Game Design Document

> Status: **Draft v0.3** (2026-11-24). Captures the concept agreed in project chat, plus proposals needed to make it buildable.
> Sections marked **[Agreed]** reflect decisions already made. Sections marked **[Proposal]** are starting points for tuning and review. Anything unresolved lives in [Open questions](#15-open-questions).

## Contents

1. [Vision and pillars](#1-vision-and-pillars)
2. [Platform and tech stack](#2-platform-and-tech-stack)
3. [World and data](#3-world-and-data)
4. [Ratings and player model](#4-ratings-and-player-model)
5. [Time, calendar and game loop](#5-time-calendar-and-game-loop)
6. [Match and league simulation](#6-match-and-league-simulation)
7. [Squad, contracts and transfers](#7-squad-contracts-and-transfers)
8. [Scouting](#8-scouting)
9. [Staff, facilities and academy](#9-staff-facilities-and-academy)
10. [Progression, personality and morale](#10-progression-personality-and-morale)
11. [Finance and economy](#11-finance-and-economy)
12. [Board, inbox and end-of-season reel](#12-board-inbox-and-end-of-season-reel)
13. [UI, art and audio](#13-ui-art-and-audio)
14. [Data schema](#14-data-schema)
15. [Open questions](#15-open-questions)
16. [Roadmap](#16-roadmap)

---

## 1. Vision and pillars

**[Agreed]** A mobile, offline, single-player **soccer** GM/franchise game played over many seasons. Personal project, not commercial.

You are the **General Manager** of a club starting in division 9 of the English pyramid. You never coach: you build the club (money, players, staff, facilities) and pick a formation, then watch the results come in.

| Pillar | What it means in practice |
|---|---|
| **GM, not coach** | Finance, transfers, contracts, staff, facilities, formation choice. No tactics, no training focus, no team talks. |
| **Light and fast** | A season should take a focused evening, not a week. Every screen is one or two taps from the hub. |
| **Decisions, not busywork** | The Continue button stops only when something needs you. Batch the noise into the inbox. |
| **A long climb** | Nine promotions from division 9 to the top. The reward is watching the club and its history grow. |
| **Feels alive** | Real clubs, real players where data exists, an evolving pixel stadium, and a season-end reel that celebrates progress. |

**Non-goals for v1:** online play, multiple saves, tactics/coaching, international football, cup competitions (later), monetisation.

---

## 2. Platform and tech stack

**[Agreed]**

| Layer | Choice |
|---|---|
| Language | TypeScript |
| App shell | Capacitor 9 (Android app on Google Play, 13.2zb); the web version is a PWA on GitHub Pages |
| Storage | SQLite via sql.js/wasm, persisted to IndexedDB (browser and the app's WebView) |
| UI | SVG-based components (crisp scaling for pixel chrome, badges, graphs) |
| Match view | HTML Canvas (2D pixel pitch) |
| Audio | Web Audio API, chiptune, with a mute option |

**[Proposal] Architecture notes**

- **Pure simulation core.** All game logic (sim, progression, AI, finance) lives in a UI-free `core/` module with a seeded RNG, so it can be unit-tested and run headless in Node for balance testing ("sim 50 seasons, print the stats").
- **Deterministic per week.** Each week's advance uses `seed = hash(saveSeed, seasonId, week)`. Makes bugs reproducible.
- **Web Worker for the advance.** The weekly sim runs off the UI thread; the hub shows a short progress animation.
- **Performance budget:** one weekly advance under 300 ms on a mid-range phone; end-of-season rollover (all yearly updates for ~27k players) under 5 s.
- **Save size budget:** under 50 MB after 30 seasons. Old match events are pruned (keep scores/stats, drop event streams older than 1 season).

---

## 3. World and data

> **Update 2026-11-25 (Google Play release):** every club, stadium and league is now fictional (generated names in `src/core/data/pyramid.ts` and `foreign.ts`; the league structure is unchanged), the FA Cup is the National Cup, and the local EA FC import was removed. Where this section mentions real clubs, leagues or players, read it as the historical plan. Monetisation (free first season, one-time Full game unlock, no ads) is described in [PLAY_STORE.md](PLAY_STORE.md).

### 3.1 The pyramid **[Agreed + Proposal]**

The English pyramid, Steps 1 to 6 of the National League System, gives 10 divisions in play. The player starts in **division 9**.

Only **one league per tier is simulated**: the single leagues at divisions 1 to 5, plus the player's **regional chain** at divisions 6 to 10 (the one regional league per tier that the club's region feeds into). **[Agreed]**

**Every simulated league has exactly 20 teams** (38 rounds, home and away). **[Agreed]**

| Div | Real level | Real leagues at this tier | Real clubs (all) | Simulated league | Unsimulated pool at start | Sim depth |
|---|---|---|---|---|---|---|
| 1 | Premier League | 1 | 20 | 20 | 0 | Bulk |
| 2 | Championship | 1 | 24 | 20 | 4 | Bulk |
| 3 | League One | 1 | 24 | 20 | 4 | Bulk |
| 4 | League Two | 1 | 24 | 20 | 4 | Bulk |
| 5 | National League | 1 | 24 | 20 | 4 | Bulk |
| 6 | National League North / South | 2 | 48 | 20 (chain) | ~28 | Bulk |
| 7 | Step 3 (NPL Premier, Isthmian Premier, Southern Premier Central/South) | 4 | ~88 | 20 (chain) | ~68 | Bulk |
| 8 | Step 4 (8 regional leagues) | 8 | ~170 | 20 (chain) | ~150 | Bulk |
| 9 | Step 5 (~16 regional leagues) | ~16 | ~320 | 20 (chain) | ~300 | **Own league: full sim** |
| 10 | Step 6 (~17 regional leagues) | ~17 | ~340 | 20 (chain) | ~320 | Bulk |

That is **10 simulated leagues and exactly 200 clubs with fixtures**, out of roughly **1,100 clubs** in the world.

**Which real clubs make up each 20-team league [Proposal]**

- **Division 1:** the 20 real 2025/26 Premier League clubs.
- **Divisions 2 to 5** (real leagues have 24): the 20 clubs with the **highest squad strength** at the start form the league. The 4 weakest go into that tier's unsimulated pool. They are not relegated, they just sit out of the fixture list until the yearly reshuffle pulls them back in (see below).
- **Divisions 6 to 10 (chain):** start from the real chain league's clubs (real sizes vary from 18 to 24). If it has more than 20, keep the 20 strongest and send the rest to the pool. If it has fewer, top up with the strongest pool clubs nearest the league's region.
- **The user's club is always included** in its starting league, whatever its strength.
- Unsimulated pool clubs at divisions 2 to 5 behave exactly like off-chain clubs (below): names + strength only, players fully in the database.

**Promotion and relegation (same rule in every league) [Proposal]**

| Places | Outcome |
|---|---|
| 1st and 2nd | Promoted automatically |
| 3rd to 6th | Playoffs (single-match semis, 3v6 and 4v5, then a final) for the 3rd promotion place |
| 18th to 20th | Relegated |

So 3 up and 3 down between every pair of tiers. Division 1 has no promotion; division 10's relegated clubs drop into the feeder pool below.

- **Full sim** = event-stream match engine for every match in the player's current league.
- **Bulk sim** = fast strength-based score generation for the other 9 simulated leagues (see [6.4](#64-bulk-sim-for-other-leagues)).
- **Off-chain clubs** (the other regional leagues at divisions 6 to 10, plus the unsimulated pool at divisions 2 to 5) exist as **name, region, division and a strength rating only**. They have no fixtures, tables or match stats. **Their players are fully real in the database**: they can be scouted, bought, loaned, and they develop yearly like everyone else. The goal is an immersive transfer market while keeping the simulation small and fast.
- **Off-chain strength** is a single number recalculated yearly from the club's best 14 players, plus small random drift. It drives AI transfer behaviour and who moves between tiers.

**The regional chain [Proposal]**

- The chain is fixed when the player picks a club: for each of divisions 6 to 10, the regional league that the club's own league feeds into (by the real feeder structure, falling back to nearest league centroid).
- When the player is promoted or relegated, the chain does not change; the club just moves to the chain league at the new tier.
- **Promotion and relegation across the chain boundary** keep every simulated league at a fixed size:
  - Clubs relegated out of a chain league drop into the off-chain pool of the tier below (assigned to their nearest regional league).
  - Their replacements come up from that tier's pool: the off-chain clubs with the highest strength rating, weighted toward clubs nearest the chain league's region.
  - Clubs promoted out of division 6 into division 5 come from the chain league as normal; division 5 relegations into division 6 go to the chain league if the club is in its region, otherwise to the off-chain pool and a pool club is pulled into the chain to keep the size.
  - Every league ends the rollover at exactly 20 clubs: 3 out, 3 in, at each boundary.
- Off-chain clubs reshuffle between tiers once a year by strength (a light "virtual" promotion/relegation), so the world doesn't stagnate.
- **Pool swap at divisions 2 to 5:** once a year, if a tier's strongest pool club is stronger than the weakest of the 3 clubs just relegated into that tier, the two swap (the relegated club waits in the pool). Promoted clubs and the user's club are never swapped out.
- Below division 10 is a virtual "feeder" pool: relegated div 10 clubs drop out of play and are replaced by generated or real Step 7 clubs.

### 3.2 Clubs **[Agreed]**

- Real club names for all 10 divisions (2025/26 season membership).
- Each club has: name, short name, colours (primary/secondary for kits and badge), region, stadium name and capacity, a reputation value, and an AI personality (buyer / developer / seller, see [7.6](#76-ai-clubs)).
- No real crests. Badges are generated pixel shields from club colours.

### 3.3 Players **[Agreed]**

- **Real players** for the 2025/26 season where data exists (realistically Premier League to National League North/South). Generated players everywhere else.
- **Generated players** use English name lists weighted by region, with a small share of other nationalities in higher divisions.
- **Country field from day 1** on every player, so foreign pools can be added later.
- **Foreign pools (later, stage 5):** players only, no match simulation. They exist as transfer targets and as buyers/sellers via a simple "abroad" pseudo-club per country.
- **Target total:** 24,000 to 30,000 players (about 1,100 clubs x ~22 contracted players, plus free agents and later foreign pools).

### 3.4 Data pipeline **[Proposal]**

1. Build-time script (Node, not in the app) assembles `seed.db` from: club list CSV, real player CSV (name, DOB, nationality, positions, club), and a rating-estimation step.
2. Real players get ratings **estimated** from their league level, age, minutes played and market-value tier, then normalised into the division OVR bands in [4.4](#44-division-rating-bands).
3. Any club with fewer than 20 real players is topped up with generated players.
4. `seed.db` ships inside the app. A new game copies it and applies a randomisation pass (small rating jitter, hidden POT rolls) so each save differs.

Data source and licensing questions are in [Open questions](#15-open-questions).

---

## 4. Ratings and player model

### 4.1 Scale **[Agreed]**

All ratings are integers **1 to 100**: OVR, POT and every attribute.

| OVR | Meaning |
|---|---|
| 100 | Effectively impossible. Maybe once in a very long save. |
| 95+ | Generational (one or two in the world at a time) |
| 90+ | Superstar |
| 75 to 85 | Typical Premier League starter |
| 35 to 45 | Typical division 9 to 10 player |

### 4.2 Attributes **[Proposal]**

FM-style groups. Outfield players have 24 attributes, goalkeepers have 6 GK attributes plus the mental and physical groups.

| Group | Attributes |
|---|---|
| **Technical** | Finishing, Long Shots, Passing, Crossing, Dribbling, First Touch, Heading, Tackling, Marking, Set Pieces |
| **Mental** | Vision, Decisions, Composure, Positioning, Off the Ball, Anticipation, Work Rate, Aggression, Leadership |
| **Physical** | Pace, Acceleration, Stamina, Strength, Agility, Jumping |
| **Goalkeeping** | Reflexes, Handling, One-on-Ones, Aerial Command, Kicking, GK Positioning |

Hidden attributes (not shown as numbers): **Personality** (1 to 100), **Injury proneness**, **Consistency**, **Development type** (see [10.1](#101-development)).

### 4.3 Positions and position OVR **[Agreed approach, Proposal weights]**

Positions: `GK, CB, LB, RB, LWB, RWB, DM, CM, AM, LM, RM, LW, RW, ST`.

**Position OVR** is a weighted average of attributes, then rescaled so that the formula output matches the 1 to 100 scale:

```
raw(pos)   = Σ attr_i × w_i(pos) / Σ w_i(pos)
posOVR     = clamp(round(a(pos) × raw(pos) + b(pos)), 1, 100)
playerOVR  = max over natural positions of posOVR
```

`a` and `b` per position are calibrated once against the seed data so a "typical" player at each position lands on the same OVR (stops strikers looking better than defenders just because of the weights).

Starting weights (only non-zero weights shown; 3 = key, 2 = important, 1 = minor):

| Pos | Weights |
|---|---|
| GK | Reflexes 3, Handling 3, One-on-Ones 2, Aerial Command 2, GK Positioning 3, Kicking 1, Decisions 1, Composure 1 |
| CB | Tackling 3, Marking 3, Heading 3, Positioning 3, Strength 2, Jumping 2, Anticipation 2, Decisions 1, Composure 1, Pace 1, Passing 1 |
| LB/RB | Tackling 2, Marking 2, Positioning 2, Pace 3, Stamina 2, Crossing 2, Acceleration 2, Work Rate 1, Passing 1, Anticipation 1 |
| LWB/RWB | Pace 3, Stamina 3, Crossing 3, Dribbling 2, Tackling 2, Acceleration 2, Work Rate 2, Marking 1, Passing 1 |
| DM | Tackling 3, Positioning 3, Passing 2, Anticipation 2, Marking 2, Decisions 2, Strength 1, Work Rate 2, Stamina 1, Composure 1 |
| CM | Passing 3, Vision 2, Decisions 3, First Touch 2, Stamina 2, Work Rate 2, Tackling 1, Composure 2, Long Shots 1, Off the Ball 1 |
| AM | Passing 3, Vision 3, Dribbling 2, First Touch 3, Off the Ball 2, Long Shots 2, Composure 2, Decisions 2, Finishing 1, Agility 1 |
| LM/RM | Crossing 3, Pace 2, Stamina 2, Dribbling 2, Passing 2, Work Rate 2, First Touch 1, Acceleration 1, Off the Ball 1 |
| LW/RW | Dribbling 3, Pace 3, Acceleration 3, Crossing 2, First Touch 2, Off the Ball 2, Finishing 2, Agility 2, Long Shots 1 |
| ST | Finishing 3, Off the Ball 3, Composure 2, First Touch 2, Heading 2, Pace 2, Acceleration 2, Strength 1, Dribbling 1, Anticipation 2 |

Weights live in a data file (`core/data/positionWeights.json`) so they can be tuned without code changes.

**Familiarity and out-of-position penalty.** Each player has a familiarity per position: `natural`, `accomplished`, `unfamiliar`. When playing a position, effective OVR is:

| Familiarity | Multiplier | Shown as |
|---|---|---|
| Natural | 1.00 | Green |
| Accomplished | 0.95 | Yellow |
| Unfamiliar but adjacent (e.g. CB → DM, LB → LWB) | 0.85 | Orange |
| Unfamiliar | 0.70 | Red |

Adjacency is a fixed graph over the position list. Familiarity can grow with minutes played in a position (accomplished after ~20 matches).

### 4.4 Division rating bands **[Proposal, Claude's pick]**

Neighbouring divisions overlap: a good div 9 player is an average div 8 player.

| Div | Avg starter OVR | Typical range (10th to 90th pct) | Best in division |
|---|---|---|---|
| 1 | 80 | 72 to 87 | 92 to 95 |
| 2 | 72 | 65 to 78 | 82 |
| 3 | 66 | 60 to 72 | 76 |
| 4 | 61 | 55 to 67 | 71 |
| 5 | 56 | 50 to 62 | 66 |
| 6 | 52 | 46 to 58 | 62 |
| 7 | 48 | 42 to 54 | 58 |
| 8 | 44 | 38 to 50 | 55 |
| 9 | 40 | 34 to 46 | 51 |
| 10 | 36 | 30 to 42 | 47 |

### 4.5 POT and unscouted values **[Agreed]**

- **POT** is the hidden ceiling the player can reach. Shown to the user only through scouting (or, for your own players, your coaches).
- OVR and POT are always shown as **one number, never a range**: either the correct value or `?` (reference game style). Unscouted values show as `?`. (Changed 2026-11-24 after playtesting: ranges felt clunky.)

---

## 5. Time, calendar and game loop

### 5.1 Calendar **[Agreed + Proposal]**

The game advances in **weeks**. A season runs from **1 July to 30 June**.

| Period | Weeks (approx) | What happens |
|---|---|---|
| Pre-season | July (4) | Summer window open, sponsor choice, season goals set, friendlies skipped (auto) |
| League season | August to early May (38) | 38 rounds, one league match per week in every division. No midweek rounds. |
| Summer window | 1 June to 31 August | Transfers and loans |
| Winter window | January (4) | Transfers and loans; half-season sponsor review |
| End of season | Mid May | Playoffs (2 weeks), then promotion/relegation, awards, **season reel**, contracts expire 30 June |
| Off-season | Late May to June | Yearly progression for non-squad players, retirements, academy intake, new fixtures |

Free agents and loans are allowed **any time**.

### 5.2 Core loop **[Agreed]**

1. Hub screen shows next match, league position, money, alerts, and the evolving stadium.
2. Player makes decisions (optional).
3. Tap **Continue**. The game advances week by week and **stops at events**: offers received, contract expiring, scout report ready, facility finished, window opening/closing, board message, end of season.
   When the week includes your match, its report opens with a second **Continue** button in the same bottom-right spot, which takes you back to the hub.
4. Inbox batches minor items (results of other leagues, small news).
5. **Autosave every week** into the active save slot (5 slots, see 13.2h; this replaces the original single slot).

No quick-season mode. Fast, but the player still makes the decisions.

### 5.3 Update cadence **[Agreed]**

| Who | Progression | Morale |
|---|---|---|
| Own squad | Monthly | Weekly |
| All other players | Yearly (off-season) | Not tracked |

---

## 6. Match and league simulation

### 6.1 Player inputs **[Agreed]**

- Choose a **formation** (4-4-2, 4-3-3, 4-2-3-1, 3-5-2, 5-3-2, 4-1-4-1, 3-4-3 to start).
- **Auto-pick XI**: best effective OVR per slot, adjusted for morale. A "lock" toggle per player is an open question.
- Match = one tap for the result, then a **match report** (score, scorers, player ratings, events, stats). The 2D watch mode was dropped on 2026-11-24 (Khen: not needed).

### 6.2 Event-stream engine (own league) **[Proposal]**

The match is a sequence of ~90 to 110 "possessions". Each possession runs:

```
1. Who has the ball:   P(home) = midStrength_home / (midStrength_home + midStrength_away)
2. Progression:        does the attack reach the final third?  attackStrength vs defenseStrength
3. Chance:             chance quality xG ∈ [0.02, 0.6] sampled from attacker vs defender ratings
4. Shot outcome:       goal / saved / off target, from xG, finisher OVR, GK OVR
5. Side events:        fouls, cards, injuries, corners (light-weight probabilities)
```

Unit strengths are computed from the XI's effective position OVRs:

| Unit | Positions (weight) |
|---|---|
| Attack | ST, LW, RW, AM (1.0); LM, RM (0.7); CM (0.3) |
| Midfield | CM, DM, AM (1.0); LM, RM, LWB, RWB (0.6) |
| Defence | CB, LB, RB (1.0); DM, LWB, RWB (0.6); GK (0.4) |
| Goalkeeper | GK |

**Modifiers:**

| Modifier | Effect on team strength |
|---|---|
| Home advantage | +3% (mild) |
| Morale | -5% (very low) to +4% (very high) |
| Consistency (hidden) | Per-match random swing per player, ±0 to ±4 OVR |

**Calibration targets** (checked by headless sim runs): about 2.6 to 2.9 goals per game, home win ~44%, draw ~26%, away win ~30%, champions usually 80 to 95 points.

The engine emits an **event stream** (`{minute, type, team, playerIds, x, y}`), which feeds the event list and the stats panel. Result-only mode skips rendering but runs the same engine.

### 6.2a Attributes in the match **[Agreed, built 2026-11-24]**

Khen: results must depend on individual attributes, not only on position ratings. The built engine (`src/core/match.ts`, `src/core/traits.ts`) keeps the position-rating strength difference and blends in **attribute traits** (40% of the strength difference). Traits are team aggregates over the XI, weighted by role:

| Trait | Attributes | Used against |
|---|---|---|
| Pace (attack) | pace, acceleration of the attackers | back line: pace, acceleration, positioning, anticipation |
| Creativity | passing, vision, first touch, dribbling, off the ball (midfield and attack) | defensive work: tackling, marking, anticipation, positioning, work rate (defence and midfield) |
| Aerial attack | heading, jumping, strength (attackers and centre-backs) | aerial defence: heading, jumping, marking, strength, plus the keeper's aerial command |
| Stamina | stamina, work rate | the other side's stamina: the more tired side loses up to 20% of chance quality late in the game |

Each shot is one of four kinds, with probabilities moved by the traits: a **run in behind** (more likely with a pace edge), a **header** from a cross or corner (aerial edge), a **long shot**, or **open play**. The kind decides who takes it (headers go to strong, tall players, long shots to midfielders with long-shot ability, runs to quick forwards) and which finishing attributes count: finishing, composure, heading, jumping, long shots, pace. The keeper's quality (reflexes, handling, one-on-ones, positioning; aerial command and handling for headers) is set against the shooter's finishing quality. Aggression still drives fouls and cards, stamina drives fatigue after the game, and proneness drives injuries.

Trait differences are centred (`TUNE.off*`, `TUNE.finC`) so two equal teams stay equal, and `k` was lowered from 0.085 to 0.07 because the traits add their own strength signal. Checked by `scripts/simulate.ts` (3 seasons, two seeds): 2.6 to 2.7 goals per game, home/draw/away about 44/23/33, strength-to-points correlation 0.70 to 0.75 (0.67 before), champions 67 to 91 points. A controlled test (`tests/matchTraits.test.ts`, +20 on one attribute group, same team, 3,000 matches): forward pace +0.3 goals per game, passing and vision +0.25, heading and jumping +0.25, finishing and composure +0.34, a better keeper cuts goals conceded by a third, a better back line (pace, positioning, anticipation) cuts them by 0.2.

The match report shows a **Key matchups** card (up to three of the biggest edges, for example "Pace · HAM quick forwards against a slower back line (71 v 58)") and tags goals as header, run in behind or long shot.

### 6.3 Injuries, suspensions **[Agreed]**

- **There is no fitness stat.** Khen (2026-11-24): the game is casual, so players are never tired between matches and nobody has to be rotated. Stamina and work rate still matter inside a match (6.2a). Saves from before this change simply ignore the old value.
- Injury chance per match per player ≈ 0.5% × proneness factor. Doctor and physio levels (and some training facilities) shorten injuries.
- 5 yellow cards = 1-match ban; red = 1 to 3 matches.

### 6.4 Bulk sim for other leagues **[Proposal]**

For the other 9 simulated leagues, each match uses a Poisson model:

```
λ_home = baseGoals × (attack_home / defence_away)^k × 1.03
λ_away = baseGoals × (attack_away / defence_home)^k
```

`attack` and `defence` are club-level numbers recalculated monthly from the top 14 players. Goals are then assigned to players weighted by position and finishing, so the top scorer charts in every simulated league stay believable. No events are stored.

**Off-chain clubs play no matches.** For yearly progression, their players get an estimated playing-time share from their rank in the club's squad (top 11 by OVR = regular starter, next 5 = rotation, rest = backup). Their season stats stay empty, and scouting reports show "regional league" instead of numbers.

---

## 7. Squad, contracts and transfers

### 7.1 Squad rules **[Agreed]**

- First-team squad: **20 to 30 players**.
- Players **aged 18 and under** and **academy players** do not count toward the limit.
- The game blocks deals that would push the squad above 30, and warns when it falls below 20 (the auto-picker can promote academy players to fill the bench).

### 7.2 Contract types **[Agreed]**

| Type | Notes |
|---|---|
| Permanent | 1 to 5 years, weekly wage |
| Loan | Fee (optional), wage split %, duration (half or full season) |
| Loan + option to buy | Fixed fee the buying club may pay at the end |
| Loan + obligation to buy | Fee is paid automatically at the end (can be conditional on appearances) |

**Clauses:** sell-on % (seller gets a share of the next sale profit), release clause (any club paying it triggers a forced negotiation with the player), appearance bonus, goal bonus, promotion bonus, yearly wage rise %.

**No agent fees.**

### 7.3 Negotiation **[Proposal]**

- Player asks for a wage based on `OVR`, `age`, `division`, `reputation of club` and **personality**.
  - High personality: calm, loyal, accepts up to 20% under market.
  - Low personality: demands up to 40% over market, and may refuse to renew.
- The user offers wage, length and bonuses. Each offer is accepted, countered (once or twice), or rejected. Keep it to at most three rounds so it stays fast.

### 7.4 Transfer windows **[Agreed]**

- Permanent transfers only during the **summer** and **winter** windows.
- **Free agents and loans any time.**
- **No stealing targets:** once a club has an accepted bid for a player, other clubs (including AI) cannot bid for that player.

### 7.5 Selling **[Proposal]**

- AI clubs send offers for listed players and occasionally for unlisted ones.
- The user can accept, reject or counter. Sell-on clauses from earlier deals are applied automatically.

### 7.6 AI clubs **[Agreed + Proposal]**

Each AI club has a type that drives its behaviour:

| Type | Buys | Sells | Wages |
|---|---|---|---|
| **Buyer** | Prime age (24 to 29), high OVR | Rarely | Pays above market |
| **Developer** | Young (17 to 22), high POT, loans in | Sells once players peak | Pays market |
| **Seller** | Cheap, free agents | Sells whenever offered fair value | Pays below market |

AI transfer logic runs in the windows: each club checks its weakest position against its budget and makes 0 to 3 moves. Only simulated-league clubs in divisions 1 to 8 run full logic. Divisions 9 to 10 mostly use free agents. Off-chain clubs run a light version once per window: they sell to whoever bids fair value and backfill from free agents, so their squads stay around 20 players.

### 7.7 News feed **[Agreed]**

Minimal: notable transfers in your division and the top division, record fees, your own deals.

---

## 8. Scouting

**Scouts only look at positions the current formation uses** (Khen, 2026-11-24): with 4-3-3 there is no point scouting a left wing-back. The shortlist is limited to those positions whatever the scout's own position setting says, the position chips on the Scouts page show only the formation's positions, and the Scouted list hides older recommendations that no longer fit after a formation change.

**[Agreed]**

- Scouts produce a **shortlist of recommended players** that fit your needs (position, age, max fee, max wage), not a raw database search.
- **Coverage** (how many players they can find, and from which divisions/regions) depends on **number of scouts** and their **level**.
- **Accuracy** of reported ratings depends on scout level. Hidden POT and traits are revealed by higher scout levels.

**[Proposal] Mechanics**

A scout report always shows the player's **true OVR**. POT is either the **true number** or `?`. Scout level decides how many players' POT the scout can read: a good scout gives the correct POT for most players, a poor one leaves most as `?`. Which players a scout can read is stable, so a better scout always sees at least what a worse one sees.

| Scout level | POT read for | Divisions covered |
|---|---|---|
| 1 to 20 | about 25 to 40% of players | Own division ±1 |
| 21 to 40 | about 40 to 55% | ±2 |
| 41 to 60 | about 55 to 65% | ±3 |
| 61 to 80 | about 70 to 80% | ±5 |
| 81 to 100 | about 80 to 95%, traits visible | All (and foreign pools later) |

- Scouts only recommend players who are **open to joining your club**. Interest (0 to 100, needs 50) rises when the move is up the pyramid, when he would start, with better training and stadium facilities, a calm personality, low morale or no playing time at his club, being a free agent, or being 30+; it falls for a step down or a bench role. The player screen shows "Open to a move" or "Not interested" for scouted players, and the existing willingness rules for offers still apply.
- Each scout delivers **one shortlist (3 to 6 players) every 2 weeks**. More scouts = more lists.
- Once a player is scouted, the report is stored and stays current for this season and the next. Your own squad's OVR is always known; whether you see a player's POT uses your best coach's level the same way. Players in your own league show their OVR (you watch them every week) and `?` for POT until scouted.

---

## 9. Staff, facilities and academy

### 9.1 Staff **[Agreed]**

| Role | Count | Effect |
|---|---|---|
| Scout | 1 to N (N set by facilities) | Shortlists, coverage, accuracy |
| Attacking coach | 1 | Development of attacking attributes |
| Midfield coach | 1 | Development of midfield attributes |
| Defensive coach | 1 | Development of defensive attributes |
| Goalkeeping coach | 1 | Development of GK attributes |
| Physio | 1 | Injury duration (together with the doctor) |
| Doctor | 1 | Major injury duration, injury prevention |
| Youth coach | 1 | Academy intake quality and youth development |
| Commercial manager | 1 | Sponsor offers, merch income |

- Staff have a **level 1 to 100**, a wage and a contract length.
- **Staff level is capped by facilities**: e.g. a coach above the training ground's cap works at the cap level.
- Staff are hired from a generated pool that refreshes every month.
- The Staff screen has filter chips by type (All, Coaches, Medical, then each role) and every role carries a small pixel tag: `S` scout, `AC`/`MC`/`DC`/`GC` attacking/midfield/defensive/goalkeeping coach, `P` physio, `+` doctor, `Y` youth coach, `£` commercial manager.

### 9.2 Facilities **[Agreed, reworked in 13.2i]**

> Superseded by 13.2i: each branch is now five sub-facilities with five levels each, priced by division. The table below is the original idea.

Four branches, each with tiers and **choices** (some upgrades are either/or). Every upgrade has a **cost**, **build time** (weeks), **upkeep** (per week) and **effects**.

| Branch | Example upgrades | Effects |
|---|---|---|
| **Stadium** | Extra stand (choose: seated or terrace), roof, floodlights, hospitality boxes, big screen | Capacity, ticket price ceiling, attendance, hub visuals |
| **Training** | Pitches, gym, medical centre, analysis room, GK area | Coach caps, development speed, injury/recovery |
| **Academy** | Youth pitches, dorms, school partnership, scouting network | Youth coach cap, intake size and quality |
| **Commercial** | Club shop, online store, bar, conference rooms, car park | Merch income, matchday income, commercial manager cap |

Each facility has a **level 1 to 10**. The **staff cap** for a related role is `facilityLevel × 10`.

**[Proposal] Example either/or choices:**

- New stand: **Terrace** (cheaper, +capacity, +atmosphere/home morale) vs **Seated** (more expensive, +ticket price, required for division 5+ ground grading).
- Training level 6: **Sports science lab** (−injuries) vs **Analysis suite** (+development for 21 to 26 year olds).

Ground grading: promotion to divisions 5 and up requires minimum capacity/seating. Promotion still happens (sandbox), but you must upgrade within a season or pay a fine.

Build times range from 2 weeks (small items) to 30+ weeks (new stand). Stadium works may reduce capacity while building.

### 9.3 Academy **[Agreed + Proposal]**

- **Yearly intake** in March: 3 to 8 players aged 15 to 16.
- Count and quality scale with **academy facility level** and **youth coach level**.
- Intake POT: mostly near your division's band, with a small chance of a big outlier ("golden generation" event, rare).
- Academy players do not count toward squad size and can be promoted at any time.

---

## 10. Progression, personality and morale

### 10.1 Development **[Agreed]**

Each player has a development type rolled at creation:

| Type | Share | Behaviour |
|---|---|---|
| Standard | 70% | Follows the age curve toward POT |
| Off-curve | 20% | Early bloomer, late bloomer, or early decliner (curve shifted by 2 to 4 years) |
| Fully random | 10% | Random swings each update, can exceed or fall short of POT |

**No manual training focus.** Influences on development: age, POT gap, **playing time**, **coach levels** (by attribute group), **training facilities**.

### 10.2 Age curve **[Proposal]**

Monthly change toward POT for the own squad (yearly change for others is the sum of 12 months, computed at once):

| Age | Expected OVR change per season (standard type) |
|---|---|
| 19 and under | +4.5 |
| 20 to 24 | +2.4 (strong growth up to 24) |
| 25 to 28 | +0.3 (slight growth) |
| 29 to 30 | 0 (flat) |
| 31 to 32 | −3.5 (decline starts at 31) |
| 33 to 34 | −5 |
| 35+ | −6 (physical attributes drop fastest) |

Growth is multiplied by the POT gap factor (it stops at POT) and the factors below. Decline is not. The values were tuned with `npm run sim` so the division XI averages stay within about 1 to 4 OVR of their bands over eight seasons, as before the change. Off-curve types shift the age by 2 to 4 years (early bloomers peak and decline sooner, late bloomers later, decliners start falling from 24). Player value follows the same shape: young premium to 24, peak 25 to 28, falling from 29 (0.9, 0.8, 0.65, 0.5, 0.4 at 29 to 33, 0.3 from 34). The Analysis suite bonus still covers ages 21 to 26.

```
monthlyGain = curve(age) × gapFactor(POT − OVR) × playtime(minutesShare) × coachFactor × facilityFactor × noise
playtime:       0.6 (no minutes) to 1.2 (regular starter)
coachFactor:    0.85 (level 1) to 1.25 (level 100)
facilityFactor: 0.9 (level 1) to 1.15 (level 10)
```

Gains are distributed across attributes weighted by the player's main position, then OVR is recomputed.

Retirement: probability rises from age 33, near certain at 40 (GKs +2 years).

### 10.4 Rating balance over many seasons **[Agreed, 2026-11-25]**

Khen found that after a few seasons the world filled with 85 to 97 OVR players, many of them free agents. A 25-season
audit (`npx tsx scripts/pot-audit.ts 25`) traced it to three things, now fixed:

- **POT for young players was far too high.** A 17-year-old got about +22 POT on top of an OVR that was already at the
  division's level, so every young player became a star. Now generation treats the division band as the player's
  *prime* level: young players start below it by the growth still ahead (`youthDeficit(age)` = 2.1 × (24.5 − age),
  × 0.85), and POT = OVR + that growth + spread (sd 1.5 + 0.25 × growth). Academy intake and youth trials pass their
  current OVR (`current: true`). Fully random development types swing with sd 2 a season instead of 3.
- **Top players were released and never re-signed.** Starters (top 11) now re-sign 95% of the time instead of 80%,
  clubs sign a free agent up to 8 OVR better than they need, and top-division clubs take anyone better.
- **A thermostat keeps each division on its band.** At each rollover `ratingDrift` measures how far each simulated
  league's XI average sits from its band. AI players in a division that runs hot grow a little slower (and faster
  when it runs cold, growth factor −45% to +30%), and new players made to fill squads or the free agent pool are
  made weaker or stronger by up to 6 to 12 OVR. The user's own squad is never touched.

Result with seed 12345 (start, then after 25 seasons): division XI averages stay within about 0 to +2 of their bands
(they used to climb without limit). The whole spread stays put: the 10th percentile is 26 then 23, the median 37
then 38, the 90th percentile 64 then 62, and the 99th percentile 77 then 80. There are 1,540 then 1,359 players at
70+. The top settles within about 5 seasons at roughly 100 players at 85+ and 15 to 25 at 90+, which matches the
division 1 band (best 92 to 95) plus the foreign top leagues. Free agents at 80+ went from 77 after 6 seasons to
0 to 5.

### 10.3 Personality **[Agreed]**

A hidden 1 to 100 value, shown as a label (Volatile / Demanding / Balanced / Professional / Model Pro).

- **High:** calm, loyal, accepts lower pay, morale falls slowly.
- **Low:** angry, demands more money, unsettles when not playing, may push for a transfer.

### 10.4 Morale **[Agreed + Proposal]**

Per player, 0 to 100, updated weekly. Drivers:

| Driver | Effect |
|---|---|
| Playing time vs expectation (star/starter/rotation/backup) | Biggest driver |
| Team results (last 5) | ± |
| Contract status (wage vs value, expiring soon) | − if underpaid |
| Rejected transfer request or bid | Big one-off − |
| Promotion, trophies | Big one-off + |
| Personality | Scales how much each driver moves morale |

Team morale (average of XI) feeds the match modifier in [6.2](#62-event-stream-engine-own-league).

---

## 11. Finance and economy

### 11.1 Rules **[Agreed]**

- **Sandbox:** no failure state, no administration, no points deductions. Money can go negative (shown in red) but nothing breaks. Debt only limits spending: you cannot start transfers or builds with negative cash.
- **Projections** are always visible: projected season-end balance, wage bill vs income, effect of a deal before you confirm it.

### 11.2 Income and costs **[Agreed]**

| Income | Cost |
|---|---|
| Gate receipts (home matches) | Player wages |
| TV and prize money (central distribution, by division and finish) | Staff wages |
| Sponsors (chosen each season or half season) | Stadium/facility upkeep |
| Merchandise and shop | Facility construction |
| Player sales (incl. sell-on income) | Transfer fees and loan fees |

### 11.3 Starting numbers per division **[Proposal, for tuning]**

All money in GBP. These are starting points tuned to feel right, not real accounts.

| Div | Avg wage / week (starter) | Stadium capacity (typical) | Avg attendance | Avg ticket | TV + central / season | Main sponsor / season | Merch / season | Avg transfer fee (avg player) |
|---|---|---|---|---|---|---|---|---|
| 1 | £60,000 | 40,000 | 38,000 | £50 | £110m (+£2m/place) | £15m | £20m | £25m |
| 2 | £12,000 | 25,000 | 17,000 | £28 | £9m | £1.5m | £2m | £2.5m |
| 3 | £3,500 | 12,000 | 8,000 | £24 | £1.5m | £350k | £500k | £300k |
| 4 | £1,800 | 8,000 | 4,500 | £20 | £1m | £150k | £200k | £80k |
| 5 | £800 | 5,000 | 2,000 | £18 | £120k | £60k | £60k | £20k |
| 6 | £350 | 3,000 | 700 | £14 | £40k | £25k | £20k | £5k |
| 7 | £180 | 2,000 | 350 | £12 | £10k | £12k | £8k | £1k |
| 8 | £100 | 1,500 | 200 | £10 | £5k | £6k | £4k | Free or nominal |
| 9 | £50 | 1,000 | 110 | £7 | £2.5k | £3k | £1.5k | Free |
| 10 | £25 | 600 | 60 | £5 | £1k | £1.5k | £500 | Free |

**Starting the game in division 9:** cash £40,000 (enough for a few wages and a first small facility). Facilities all level 1, staff level 5 to 15, squad of ~22 players OVR 34 to 46.

**Season shape for money:** every club plays **19 home matches** a season (plus a home playoff tie if drawn), so season gate ≈ 19 × attendance × ticket.

**Prize money by finish:** `prize = base(div) × (1.5 − (position − 1) / 19)`, so 1st gets 1.5× base, last gets 0.5×. Promotion bonus = 25% of the next division's central payment.

**Attendance model:**

```
attendance = min(capacity,
  baseAttendance(div)
  × reputationFactor   (0.7 to 1.5, grows with success over seasons)
  × formFactor         (0.85 to 1.15, last 5 home results)
  × priceFactor        (lower ticket price → more fans, elasticity ~ −0.6)
  × facilityFactor     (stadium comfort, 1.0 to 1.2))
```

Ticket price is set by the user within a range allowed by stadium tier.

### 11.4 Sponsors **[Agreed + Proposal, slots in 13.2j]**

> Since 13.2j the club has 3 to 6 sponsor slots at once, each with its own offers.

- At the start of each season (and optionally at the half-season point) the commercial manager brings **2 to 4 offers**.
- Offer shapes: **Safe** (fixed amount), **Performance** (lower base + bonus per win / for promotion), **Long-term** (2 to 3 seasons fixed, slightly lower per year).
- Commercial manager level raises the amounts and the number of offers.

### 11.5 Facility costs **[Superseded by 13.2i]**

Cost scales with level, not with division, so early levels are affordable in division 9:

| Facility level | Build cost | Build time | Upkeep / week |
|---|---|---|---|
| 1 → 2 | £10k | 4 weeks | £50 |
| 2 → 3 | £30k | 6 weeks | £150 |
| 3 → 4 | £100k | 8 weeks | £400 |
| 4 → 5 | £300k | 12 weeks | £1k |
| 5 → 6 | £1m | 16 weeks | £3k |
| 6 → 7 | £3m | 20 weeks | £8k |
| 7 → 8 | £10m | 26 weeks | £20k |
| 8 → 9 | £30m | 36 weeks | £50k |
| 9 → 10 | £80m | 52 weeks | £120k |

Stadium stands are priced per seat instead (about £300 per terrace place, £1,200 per seat at low tiers, scaling up).

### 11.6 Player value **[Proposal]**

```
value = baseValue(OVR) × ageFactor × potFactor × contractFactor × divisionFactor
baseValue(OVR) ≈ £1k × 1.12^(OVR − 35)       (≈ £1k at 35, ≈ £30k at 65, ≈ £14m at 90+)
ageFactor:      1.4 at 18 → 1.0 at 25 → 0.3 at 33
contractFactor: 1.0 with 3+ years, down to 0.3 with < 6 months left
```

---

## 12. Board, inbox and end-of-season reel

### 12.1 Board **[Agreed]**

- An **approval meter** (0 to 100), informational only. **No sacking.**
- Each season the board sets **soft goals**: e.g. "Finish top half", "Promotion", "Keep wages under 70% of income", "Give academy players minutes".
- Feedback messages through the season.
- **Small rewards** for meeting goals: a bonus cash injection, or a discount on the next facility build.

### 12.2 Inbox **[Agreed]**

- Batched messages grouped by category (Transfers, Squad, Staff, Finance, Board, League).
- Only messages that need a decision stop the Continue button.

### 12.2a Decision events and the inbox look **[Agreed]**

**Decision events** are short popups with 2 or 3 choices. Each choice shows its consequences as chips (green good, red bad, grey neutral) and, after you pick, an outcome screen says what happened. They stop Continue: while one is undecided, Continue shows the popup again instead of playing the week ("Decide later" hides it until the next one). The chosen option and outcome stay in the inbox history.

| When | Rate | Types |
|---|---|---|
| Pre-season (weeks 1 to 5) | about 3 to 5, first one in week 1 | pre-season tour, training-kit sponsor, star contract talks, youth trial, board stretch target |
| Transfer windows | about one every 3 weeks, plus the last week of each window | rival bid, swap offer, loan request, player wants to leave, veteran offers an extension, deadline-day bargain (last week only) |
| In season | rare, about one every 8 weeks | dressing-room row, injury gamble, supporters' ticket offer, local radio interview, star contract talks, player wants to leave |

At most one new decision a week (two in the last week of a window), at most two undecided at a time, and the same type waits at least 20 weeks. Personality shapes the reactions (a hot-headed star sulks if refused, a loyal veteran takes a pay cut, a low-personality player is harder to talk round). Stakes are low: small cash, morale, board approval, one player. Rival bids and loan requests reuse the real transfer offers, so accepting really sells or loans the player. Code: `src/core/systems/decisions.ts` (a message with `action.kind = 'decision'`; choices are rebuilt from the type each time, so saves stay plain JSON and old saves load).

**Inbox look:** every message has a sender: a player portrait, a club badge, or a pixel icon on a colour tile (board, sponsor, scouting, club, medical, supporters, press, transfers, finance, league). Messages are cards with a colour strip, a sender tag, NEW and DECISION badges, a one-line preview (the outcome for decisions) and the chosen option as a green tag. Undecided decisions sit on top as cards with their choice buttons. The filter chips are by sender. The Hub inbox card uses the same compact rows, and tapping an undecided decision there opens the popup.

### 12.3 End-of-season reel **[Agreed, an important reward]**

A swipeable sequence of full-screen cards:

1. **The result:** final position, promotion/relegation moment, final table.
2. **By the numbers:** goals, points, clean sheets, attendance, biggest win.
3. **Stars:** player of the season, top scorer, young player, breakthrough.
4. **Money:** income vs costs, biggest sale, biggest signing, balance change.
5. **Board verdict:** goals hit/missed, approval change, reward.
6. **History graphs:** league level, finish position, points, attendance, revenue, squad avg OVR across **all previous seasons**.
7. **Records:** new club records (most points, record signing, record sale, record attendance, top scorer all-time).
8. **Next season preview:** new division, predicted finish, board goals, contracts expiring.

---

## 13. UI, art and audio

### 13.1 Style **[Agreed]**

- **Modern pixel, "night match day" mood.** Palette: navy and charcoal backgrounds, pitch green, gold highlights, floodlight white, with a red/amber/green set for status.
- **Pixel chrome** (frames, buttons, icons, badges) plus a **clean compact font** for data and tables.
- **Not** Kairosoft or cartoon.
- Reference game: an American-football GM app. Borrow: hub screen with a big **Advance/Continue** button, **hexagon OVR badges**, **bottom tab bar**, `?` for unscouted values.
- **Feature card backdrops**: cards for distinct features, mostly on the Club tab, carry a faded pixel scene in the top-right corner (stadium stands for Stadium, goal and cones for Training, school building for Academy, shop front for Commercial, bank and coins for Finances, ticket for Tickets, billboard for Sponsors, clipboard for Staff, boardroom for Board, trophy for History). Lists and data-heavy cards stay plain.

### 13.2 Screens **[Proposal]**

Bottom tabs: **Hub · Squad · Transfers · Club · League**.

| Tab | Contents |
|---|---|
| Hub | One screen, no scrolling: starting XI OVR (focal point) and next match over the pixel stadium, league table, money, inbox, Continue button. See 13.2a |
| Squad | Squad list (OVR hex, position, age, morale, contract), formation picker, player detail, academy |
| Transfers | Scout shortlists, offers in/out, loan market, free agents, news feed |
| Club | Finances & projections, facilities builder, staff, sponsors, board goals |
| League | Table, fixtures/results, stats leaders, other divisions, club history |

### 13.2a Hub layout **[Agreed]**

Redone 2026-11-24 on Khen's feedback. The hub must fit one phone screen with no scrolling. Top to bottom:

1. **Hero** over the evolving pixel stadium (13.3): on the left the **starting XI OVR** as a large hexagon (average effective rating of the auto-picked XI, with its rank in the league and the attack/midfield/defence/keeper unit ratings); on the right the **next match** (opponent, home/away, week and date, opponent's league position, playoff tag) and the last result as a coloured chip.
2. **League table**: five rows around your club with form, played, goal difference and points, promotion/playoff/relegation colour bars, a link to the full table, and the cup status line when a cup run is active.
3. **Money**: cash, projected balance at 30 June and a small cash sparkline.
4. **Inbox**: decisions waiting for you first, then the newest messages, as many as fit; a gold Season review button shows when a review is unseen.
5. **Continue** stays bottom right.

Board, building projects and the cup card moved off the hub (Board and Facilities live in the Club tab, the cup in its overlay from the table card). On short screens (under 720px high) the hero shrinks and the inbox shows two items.

### 13.2b Install as an app **[Agreed]**

The web build is an installable PWA: web app manifest, pixel icons (a ball under floodlights), and a service worker that precaches the whole game so it loads and plays offline, under any base path (it is hosted at /footballGM/). An **Install app** button appears on the title screen and in Settings (Chrome/Edge/Android use the install prompt; iPhone/iPad show the Share, Add to Home Screen steps). Each deploy stamps a new cache version, so updates arrive on the next online launch. The single-file artifact build has no service worker.

### 13.2c Back button **[Agreed]**

The browser and phone back button must never leave the game (that showed a blank page). Browser history is kept in step with the screens: one entry for the hub, one more while a tab other than the hub is open, one more per overlay on top. Back closes the top overlay, then returns to the hub, and stays on the hub. Entries are only added from a tap (Chrome skips entries added without a user gesture, which was the cause of the blank page), the first one on the first touch rather than on load, and never from inside a back event. **Third pass (real phones):** on a phone a touch `pointerdown` is not a user activation in Chrome (only pointerup, click and keydown are), so the guard entry that was added on pointerdown was skipped. Entries are now added on pointerup, click or keydown. The logic is also defensive: each back press closes exactly one level (overlay, then tab) whichever entry the browser landed on, and the guard entries are pushed again straight away, so back can never reach the page's first entry for good. The guard is re-checked on `pageshow` and when the tab becomes visible again (bfcache, installed-app resume). Non-hub tabs also show a visible **‹ Hub** button in the top bar as a safety net (iOS standalone has no back button). The service worker falls back to the cached shell for any navigation when offline. Not verifiable here: Chrome's real skipping rule on a physical phone (tests model it, the headless browser does not apply it).

Logic lives in `src/ui/backNav.ts` with a test (`tests/back.test.ts`) that models Chrome's skipping and opens every kind of screen; `scripts/e2e-back.cjs` repeats the check in a real browser, including the installed-app mode.

### 13.2f Hub order and Transfers spreadsheet **[Agreed]**

**Hub:** top to bottom: Starting XI / next match hero, Money, Inbox, then the small league table last (the table only shows four rows and keeps room at the bottom for the Continue button). The Inbox card takes all the spare height and its message list scrolls inside the card (up to 40 messages), so the hub still fits one screen.

**Transfers lists:** Scouted, ★ List and Free agents are spreadsheet-style tables: portrait, name, position tag and club on the left, then columns Age, POT, Value, Pers and the OVR badge on the right, with vertical lines between the columns. The header row is a row of sort buttons: tap a column to sort by it (best first, youngest first for Age), tap again to flip; unknown values ("?") always sort last. The columns have fixed widths shared by the header and every row (so the vertical lines line up), rows are one line high, and the club name is not shown (only its badge). Personality is shown as a pixel face (`src/ui/personalityFace.tsx`): dark green big smile (model pro, 85+), green smile (professional, 65+), yellow neutral (balanced, 40+), orange sad (demanding, 20+), red angry (volatile). It sits in its own Pers column on the Transfers lists (sort is best face first) and beside the age on all three Squad sub-pages and on the player screen. It is shown only when the scouts can read the player (his POT is visible) or he is your own player, otherwise "?", so sorting by it cannot leak hidden information.

All three lists have a second chip row with one sub-page per position (ANY plus every position; Scouted only the positions in the current formation), each chip showing how many players it holds. Swiping goes through the positions one by one and then on to the next list.

**Shortlist and own POT:** the ★ List rows have a ✕ button column to remove a player from the shortlist, with an Undo line under the table. Your own squad (and your loanees) always show their true POT: the Attributes sub-page has a POT column left of OVR, and the player screen shows it.

**Bench row:** under the Squad pitch the explanatory text is gone; instead a Bench row of the substitutes (portrait, OVR badge, short name, position tag; gold outline if locked) one single row of equal-width columns (small portrait, OVR badge, short name, position tag) so all 7 fit across a 360 px phone with no scrolling or wrapping. Tap a player to open his screen.

### 13.2e Squad list sub-pages **[Agreed]**

> Since 13.2j this list is the middle of the Squad tab's three sub-pages (Formation, Squad, Staff).

The squad box on the Squad tab has no sort buttons any more. It has three swipeable sub-pages with chips (Contract, Form, Attributes), in the same swipe-anywhere style as the other pages. The left of every row is the same on all three: portrait, name, position tag, age (plus injury, ban and loan notes). The players are listed by position (keepers, defenders, midfielders, forwards), best OVR first within a position. The OVR badge stays fixed on the right of every row. Rows are compact (32 px portrait, 28 px OVR badge, 13 px name, narrow columns) so names such as "D. Henderson" show in full on a 360 px phone. A small header row names the columns. Tapping a row opens the player screen, which has the full attribute detail.

| Sub-page | Columns |
|---|---|
| Contract | weekly wage, expiry (June of the contract's end year), value, with a vertical line between the three columns (the other two sub-pages have none) |
| Form | appearances, goals, assists, average rating, clean sheets (defenders and keepers) |
| Attributes | technical, mental, physical and goalkeeping averages, coloured like OVR (goalkeeping is dimmed for outfield players) |

**Styling note:** Preact 11 does not add "px" to numeric style values, so `style={{ marginTop: 6 }}` had no effect anywhere in the app. `src/ui/styleUnits.ts` now converts numeric style values to pixels (except unitless properties like flex, opacity, zIndex and lineHeight), which restores the spacing that was intended everywhere.

### 13.2d Swipe between sub-pages **[Agreed]**

Every screen with sub-pages (Transfers: Scouted, List, Free agents, Offers, Scouts, News; Squad: Formation, Squad, Staff; Club: Money, Facilities, Academy, Board, History; League: Table, Fixtures, Stats, History) can be swiped left and right to move to the next or previous sub-page, as well as tapped. The page slides in from the side (about 0.2 s, off with reduced motion) and follows the finger a little while dragging. The active chip scrolls into view in its bar. The swipe works from anywhere on the page area, including the empty space between and below the cards, not just on the cards. A swipe is only taken when it is clearly horizontal (vertical scrolling is untouched), it is ignored when it starts inside a horizontally scrollable row such as the chip bar, or within 24 px of the screen edge (the phone's own back gesture), and it stops at the first and last sub-page. Pagers can nest (the Squad list's Contract/Form/Attributes sit inside the Squad tab's Squad sub-page): the innermost pager under the finger moves first, and once it is on its first or last page the swipe passes to the pager around it, so swiping left from Attributes goes to Staff and swiping right from Contract goes to Formation. Component: `src/ui/swipe.tsx`; browser check: `scripts/e2e-swipe.cjs`.

### 13.3 Evolving stadium hub **[Agreed]**

The hub scene is built from layered pixel sprites that reflect facility upgrades: a lone rail and a portacabin in division 9, stands and floodlights later, a full bowl in division 1. Crowd density reflects last home attendance. Day/night tint follows match day.

### 13.4 Match report **[Agreed]**

Opens after Continue (with its own Continue back to the hub). Top card: a pixel stadium backdrop tinted in the two clubs' colours, a big pixel-font score, and each side's goal scorers centred under its badge and name (minutes beside each scorer). Below, in order: **Player ratings** (man of the match banner, then both XIs with coloured rating chips), **Match events**, **Stats**. Cards carry the same faded pixel art as the Club tab (scoreboard, whistle, pitch). There is no watch mode (removed 2026-11-24).

### 13.5 Audio **[Agreed]**

All sound is synthesised in the browser with Web Audio, so there are no audio files and it works offline. Settings has a global **mute** and separate **Music** and **Effects** sliders (saved with the game). Audio pauses when the app is in the background.

**Music (changed 2026-11-24 from chiptune to lo-fi jazz).** A generated lo-fi jazz loop. It has electric piano chords (rootless 7th, 9th and 13th voicings) with a lazy swing, an upright-style bass (root, fifth and approach notes), and clean percussion (a soft sine kick, a tuned rim click and a quiet ride ting, with no noise sources). Over that sits a sparse vibraphone melody, a gentle wobbling low-pass filter and a small, warm room reverb. Khen found the first version too noisy, so the vinyl crackle, hiss and noise drums were removed on 2026-11-24. The mix peaks at about -10 dBFS. The hub loop is F major at 74 bpm, choosing from three progressions (ii-V-I-vi and others). One loop plays continuously everywhere: the title screen, popups, the match report and the season reel. It never stops or restarts. Notes are scheduled 4 seconds ahead on the audio thread, so a busy main thread (simulating a week, saving) does not cause gaps. Popup and reel sounds duck it gently for about a second. It only pauses when the app goes to the background (and is silent when muted). An earlier separate match loop was dropped because switching restarted the music. Chord pushes, fills and melody notes vary every bar, so it never repeats exactly. AI-generated music cannot be made from the build environment, and bundled tracks would add megabytes and need licences, so the loop is procedural.

**Effects.** All effects are short and soft, in the same jazzy palette:

| When | Sound |
|---|---|
| Any button or chip | soft click |
| List rows, bench players, slots | softer tap |
| Decision choice | two-note piano confirm |
| Decision popup appears | by type: offers chime like coins, contract reminders rustle paper, the board plays a low chord, everything else a rising three-note pop |
| Achievement unlocked | piano arpeggio with a vibraphone sparkle |
| Facility built | thud, knock and chord |
| Match result | win or loss phrase |
| Season reel | page whoosh on every page change. Page 1 plays a fanfare and sparkle for promotion or a title, a sad chord and rain for relegation, or a win phrase. Each later page has its own sound: reveal, sparkles for stars and records, coins for money, a stamp for the board verdict (followed by a sad or happy chord), and a rising phrase for next season. Counters tick while they count up. |

### 13.6 Player portraits **[Agreed]**

Every player has a unique **pixel portrait** (16 by 18 grid), drawn from his id so it never changes: 6 skin tones, 7 hair colours (grey for veterans), 7 hair styles, 3 eye styles, 5 mouth and facial hair options (beards only from 21), and an extra (headband, glasses, earring, freckles, scar). The shirt uses his club's colours (neutral for free agents). The backdrop colour shows the position group (keeper amber, defence blue, midfield green, attack red).

Portraits appear on squad rows, club squad lists, scout recommendations, the starred shortlist, free agents, and large on the player screen. Each position group has its own idle animation: **keepers** bounce their gloves, **defenders** shake their head ("no way past"), **midfielders** scan left and right with their eyes, **forwards** do a quick sprint bounce with speed streaks. Animations stop with the system's reduced-motion setting.

**Formation pitch** (Squad tab): each starter on the pitch is shown with his portrait, an OVR chip at the top right, his last name, and a coloured tag under it with the **slot position** he fills (GK, LB, CB, RB, LWB, RWB, CM, LM, RM, ST and so on; tag colour is the position group). An amber outline on the tag means he is playing out of his main position, and a gold frame on the portrait means he is locked into the XI. Tapping a player opens his screen. The pitch is compact (about half the screen height) so more of the squad list fits below it: formation slots are grouped into rows by depth and the rows spread evenly from the keeper to the forwards, so labels never overlap, even in 5-row formations.

---

## 14. Data schema

**[Proposal]** SQLite, one file per save. Integer primary keys. Money stored as integer pounds. Dates stored as `season` + `week` integers (game time), not wall-clock dates.

### 14.1 World

```sql
CREATE TABLE save_meta (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  version INTEGER NOT NULL,           -- schema version for migrations
  seed INTEGER NOT NULL,
  user_club_id INTEGER NOT NULL,
  chain_json TEXT NOT NULL,           -- league id per division 6..10 for the user's regional chain
  current_season INTEGER NOT NULL,    -- e.g. 2025 = 2025/26
  current_week INTEGER NOT NULL,      -- 1..52 (week 1 = first week of July)
  settings_json TEXT                  -- mute, speed, etc.
);

CREATE TABLE country (
  id INTEGER PRIMARY KEY,
  code TEXT NOT NULL UNIQUE,          -- ISO 3166 alpha-3
  name TEXT NOT NULL,
  has_league_sim INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE region (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL,
  lat REAL, lon REAL
);

CREATE TABLE league (
  id INTEGER PRIMARY KEY,
  country_id INTEGER NOT NULL REFERENCES country(id),
  division INTEGER NOT NULL,          -- 1..10
  name TEXT NOT NULL,
  short_name TEXT,
  num_teams INTEGER NOT NULL DEFAULT 20 CHECK (num_teams = 20 OR is_simulated = 0),
  promo_spots INTEGER NOT NULL DEFAULT 2,     -- automatic
  playoff_spots INTEGER NOT NULL DEFAULT 4,   -- 3rd-6th, one extra promotion place
  releg_spots INTEGER NOT NULL DEFAULT 3,
  is_simulated INTEGER NOT NULL DEFAULT 0, -- 1 = divisions 1-5 + the user's regional chain
  center_lat REAL, center_lon REAL         -- for regional assignment
);

CREATE TABLE club (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL,
  short_name TEXT NOT NULL,
  abbrev TEXT NOT NULL,               -- 3 letters
  country_id INTEGER NOT NULL REFERENCES country(id),
  region_id INTEGER REFERENCES region(id),
  color_primary TEXT NOT NULL,
  color_secondary TEXT NOT NULL,
  stadium_name TEXT,
  capacity INTEGER NOT NULL,
  seats INTEGER NOT NULL,
  reputation INTEGER NOT NULL,        -- 1..100
  ai_type TEXT CHECK (ai_type IN ('buyer','developer','seller')),
  cash INTEGER NOT NULL DEFAULT 0,
  ticket_price INTEGER NOT NULL,
  formation TEXT NOT NULL DEFAULT '4-4-2',
  strength REAL                       -- off-chain clubs: yearly strength rating (top 14 players)
);

CREATE TABLE club_season (           -- membership per season; standings only for simulated leagues
  club_id INTEGER NOT NULL REFERENCES club(id),
  season INTEGER NOT NULL,
  league_id INTEGER NOT NULL REFERENCES league(id),
  played INTEGER DEFAULT 0, won INTEGER DEFAULT 0, drawn INTEGER DEFAULT 0, lost INTEGER DEFAULT 0,
  goals_for INTEGER DEFAULT 0, goals_against INTEGER DEFAULT 0, points INTEGER DEFAULT 0,
  final_position INTEGER,
  outcome TEXT,                       -- 'promoted','relegated','champion', etc.
  attack_rating REAL, defence_rating REAL,  -- cached for bulk sim
  avg_attendance INTEGER,
  PRIMARY KEY (club_id, season)
);
```

### 14.2 People

```sql
CREATE TABLE player (
  id INTEGER PRIMARY KEY,
  first_name TEXT NOT NULL,
  last_name TEXT NOT NULL,
  birth_date INTEGER NOT NULL,        -- game-days or YYYYMMDD
  country_id INTEGER NOT NULL REFERENCES country(id),
  is_real INTEGER NOT NULL DEFAULT 0,
  club_id INTEGER REFERENCES club(id),        -- NULL = free agent
  is_academy INTEGER NOT NULL DEFAULT 0,
  preferred_foot TEXT CHECK (preferred_foot IN ('L','R','B')),
  ovr INTEGER NOT NULL,               -- cached best position OVR
  pot INTEGER NOT NULL,               -- hidden
  main_position TEXT NOT NULL,
  personality INTEGER NOT NULL,       -- hidden 1..100
  dev_type TEXT NOT NULL,             -- 'standard','early','late','decliner','random'
  injury_proneness INTEGER NOT NULL,
  consistency INTEGER NOT NULL,
  morale INTEGER NOT NULL DEFAULT 60,
  value INTEGER NOT NULL,
  retired INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_player_club ON player(club_id);

CREATE TABLE player_attributes (     -- one row per player, wide table for speed
  player_id INTEGER PRIMARY KEY REFERENCES player(id),
  finishing INTEGER, long_shots INTEGER, passing INTEGER, crossing INTEGER, dribbling INTEGER,
  first_touch INTEGER, heading INTEGER, tackling INTEGER, marking INTEGER, set_pieces INTEGER,
  vision INTEGER, decisions INTEGER, composure INTEGER, positioning INTEGER, off_the_ball INTEGER,
  anticipation INTEGER, work_rate INTEGER, aggression INTEGER, leadership INTEGER,
  pace INTEGER, acceleration INTEGER, stamina INTEGER, strength INTEGER, agility INTEGER, jumping INTEGER,
  reflexes INTEGER, handling INTEGER, one_on_ones INTEGER, aerial_command INTEGER, kicking INTEGER, gk_positioning INTEGER
);

CREATE TABLE player_position (
  player_id INTEGER NOT NULL REFERENCES player(id),
  position TEXT NOT NULL,
  familiarity TEXT NOT NULL CHECK (familiarity IN ('natural','accomplished')),
  apps_in_position INTEGER DEFAULT 0,
  PRIMARY KEY (player_id, position)
);

CREATE TABLE player_rating_history ( -- for graphs; own squad monthly, others yearly
  player_id INTEGER NOT NULL REFERENCES player(id),
  season INTEGER NOT NULL,
  week INTEGER NOT NULL,
  ovr INTEGER NOT NULL,
  PRIMARY KEY (player_id, season, week)
);

CREATE TABLE injury (
  id INTEGER PRIMARY KEY,
  player_id INTEGER NOT NULL REFERENCES player(id),
  type TEXT NOT NULL,
  start_season INTEGER, start_week INTEGER,
  weeks_out INTEGER NOT NULL
);

CREATE TABLE staff (
  id INTEGER PRIMARY KEY,
  first_name TEXT, last_name TEXT,
  birth_date INTEGER,
  role TEXT NOT NULL CHECK (role IN ('scout','coach_att','coach_mid','coach_def','coach_gk',
                                     'physio','doctor','youth_coach','commercial')),
  level INTEGER NOT NULL,             -- 1..100
  club_id INTEGER REFERENCES club(id),       -- NULL = available to hire
  wage_weekly INTEGER NOT NULL,
  contract_end_season INTEGER
);
```

### 14.3 Contracts and transfers

```sql
CREATE TABLE contract (
  id INTEGER PRIMARY KEY,
  player_id INTEGER NOT NULL REFERENCES player(id),
  club_id INTEGER NOT NULL REFERENCES club(id),
  type TEXT NOT NULL CHECK (type IN ('permanent','loan','loan_option','loan_obligation')),
  parent_club_id INTEGER REFERENCES club(id), -- for loans
  start_season INTEGER NOT NULL, start_week INTEGER NOT NULL,
  end_season INTEGER NOT NULL, end_week INTEGER NOT NULL,
  wage_weekly INTEGER NOT NULL,
  wage_share_pct INTEGER,             -- loans: % paid by loaning club
  squad_role TEXT CHECK (squad_role IN ('star','starter','rotation','backup','youth')),
  option_fee INTEGER,                 -- loan_option / loan_obligation
  obligation_condition TEXT,          -- e.g. 'apps>=20' or NULL
  active INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX idx_contract_player ON contract(player_id, active);

CREATE TABLE contract_clause (
  id INTEGER PRIMARY KEY,
  contract_id INTEGER NOT NULL REFERENCES contract(id),
  kind TEXT NOT NULL CHECK (kind IN ('sell_on','release','appearance_bonus','goal_bonus',
                                     'promotion_bonus','yearly_rise')),
  value INTEGER NOT NULL,             -- £ or % depending on kind
  beneficiary_club_id INTEGER REFERENCES club(id)  -- for sell_on
);

CREATE TABLE transfer_offer (
  id INTEGER PRIMARY KEY,
  player_id INTEGER NOT NULL REFERENCES player(id),
  from_club_id INTEGER REFERENCES club(id),   -- selling club
  to_club_id INTEGER NOT NULL REFERENCES club(id),
  type TEXT NOT NULL,                 -- same enum as contract.type
  fee INTEGER NOT NULL DEFAULT 0,
  terms_json TEXT,                    -- proposed clauses, loan details
  status TEXT NOT NULL CHECK (status IN ('pending','countered','accepted','rejected','completed','expired')),
  round INTEGER NOT NULL DEFAULT 1,
  created_season INTEGER, created_week INTEGER
);

CREATE TABLE transfer_history (
  id INTEGER PRIMARY KEY,
  player_id INTEGER NOT NULL REFERENCES player(id),
  from_club_id INTEGER, to_club_id INTEGER,
  type TEXT NOT NULL,
  fee INTEGER NOT NULL,
  season INTEGER NOT NULL, week INTEGER NOT NULL
);
```

### 14.4 Matches

```sql
CREATE TABLE fixture (
  id INTEGER PRIMARY KEY,
  league_id INTEGER NOT NULL REFERENCES league(id),
  season INTEGER NOT NULL,
  week INTEGER NOT NULL,
  home_club_id INTEGER NOT NULL REFERENCES club(id),
  away_club_id INTEGER NOT NULL REFERENCES club(id),
  home_goals INTEGER, away_goals INTEGER,     -- NULL until played
  attendance INTEGER,
  is_full_sim INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_fixture_week ON fixture(season, week);

CREATE TABLE match_event (           -- only full-sim matches; pruned after 1 season
  fixture_id INTEGER NOT NULL REFERENCES fixture(id),
  seq INTEGER NOT NULL,
  minute INTEGER NOT NULL,
  type TEXT NOT NULL,                 -- 'shot','goal','save','foul','yellow','red','injury','sub',...
  club_id INTEGER,
  player_id INTEGER, player2_id INTEGER,
  x INTEGER, y INTEGER,
  xg REAL,
  PRIMARY KEY (fixture_id, seq)
);

CREATE TABLE player_match_stats (    -- own league only
  fixture_id INTEGER NOT NULL REFERENCES fixture(id),
  player_id INTEGER NOT NULL REFERENCES player(id),
  club_id INTEGER NOT NULL,
  position TEXT, minutes INTEGER, goals INTEGER, assists INTEGER,
  rating REAL,                        -- 1.0..10.0 match rating
  PRIMARY KEY (fixture_id, player_id)
);

CREATE TABLE player_season_stats (   -- all players, all leagues
  player_id INTEGER NOT NULL REFERENCES player(id),
  season INTEGER NOT NULL,
  club_id INTEGER NOT NULL,
  apps INTEGER DEFAULT 0, minutes INTEGER DEFAULT 0,
  goals INTEGER DEFAULT 0, assists INTEGER DEFAULT 0,
  clean_sheets INTEGER DEFAULT 0, yellow INTEGER DEFAULT 0, red INTEGER DEFAULT 0,
  avg_rating REAL,
  PRIMARY KEY (player_id, season, club_id)
);
```

### 14.5 Club management

```sql
CREATE TABLE facility (
  club_id INTEGER NOT NULL REFERENCES club(id),
  branch TEXT NOT NULL CHECK (branch IN ('stadium','training','academy','commercial')),
  level INTEGER NOT NULL DEFAULT 1,
  choices_json TEXT,                  -- either/or picks taken so far
  PRIMARY KEY (club_id, branch)
);

CREATE TABLE facility_project (
  id INTEGER PRIMARY KEY,
  club_id INTEGER NOT NULL REFERENCES club(id),
  branch TEXT NOT NULL,
  upgrade_key TEXT NOT NULL,          -- id from facilities data file
  cost INTEGER NOT NULL,
  start_season INTEGER, start_week INTEGER,
  weeks_total INTEGER NOT NULL,
  weeks_left INTEGER NOT NULL,
  status TEXT NOT NULL CHECK (status IN ('building','done','cancelled'))
);

CREATE TABLE sponsor_deal (
  id INTEGER PRIMARY KEY,
  club_id INTEGER NOT NULL REFERENCES club(id),
  sponsor_name TEXT NOT NULL,
  shape TEXT NOT NULL CHECK (shape IN ('safe','performance','long_term')),
  base_amount INTEGER NOT NULL,
  bonus_json TEXT,
  start_season INTEGER, end_season INTEGER,
  status TEXT NOT NULL CHECK (status IN ('offered','active','expired','declined'))
);

CREATE TABLE finance_txn (           -- ledger; aggregated per week for older seasons
  id INTEGER PRIMARY KEY,
  club_id INTEGER NOT NULL REFERENCES club(id),
  season INTEGER NOT NULL, week INTEGER NOT NULL,
  category TEXT NOT NULL,             -- 'gate','tv','prize','sponsor','merch','sale','wages','staff','upkeep','build','purchase',...
  amount INTEGER NOT NULL,            -- + income, - cost
  ref_id INTEGER, note TEXT
);
CREATE INDEX idx_fin_club_season ON finance_txn(club_id, season);
```

AI clubs do not get a full ledger: their cash is updated with a single weekly net figure.

### 14.6 Scouting, board, inbox, history

```sql
CREATE TABLE scout_assignment (
  id INTEGER PRIMARY KEY,
  staff_id INTEGER NOT NULL REFERENCES staff(id),
  position TEXT, min_age INTEGER, max_age INTEGER,
  max_fee INTEGER, max_wage INTEGER,
  next_report_week INTEGER
);

CREATE TABLE scout_report (          -- what the user knows about a player
  player_id INTEGER PRIMARY KEY REFERENCES player(id),
  ovr_low INTEGER, ovr_high INTEGER,
  pot_low INTEGER, pot_high INTEGER, -- NULL = '?'
  traits_known INTEGER NOT NULL DEFAULT 0,
  scout_level INTEGER NOT NULL,
  season INTEGER, week INTEGER
);

CREATE TABLE shortlist_entry (
  player_id INTEGER NOT NULL REFERENCES player(id),
  source TEXT NOT NULL,               -- 'scout','user'
  added_season INTEGER, added_week INTEGER,
  PRIMARY KEY (player_id)
);

CREATE TABLE board_goal (
  id INTEGER PRIMARY KEY,
  season INTEGER NOT NULL,
  kind TEXT NOT NULL,                 -- 'finish_position','promotion','wage_ratio','youth_minutes',...
  target INTEGER,
  achieved INTEGER,                   -- NULL until evaluated
  reward_json TEXT
);

CREATE TABLE board_state (
  season INTEGER PRIMARY KEY,
  approval INTEGER NOT NULL
);

CREATE TABLE inbox_message (
  id INTEGER PRIMARY KEY,
  season INTEGER, week INTEGER,
  category TEXT NOT NULL,
  title TEXT NOT NULL,
  body TEXT,
  action_json TEXT,                   -- buttons and their targets, NULL = info only
  blocks_continue INTEGER NOT NULL DEFAULT 0,
  read INTEGER NOT NULL DEFAULT 0,
  resolved INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE news_item (
  id INTEGER PRIMARY KEY,
  season INTEGER, week INTEGER,
  kind TEXT, text TEXT
);

CREATE TABLE season_summary (        -- one row per season for the user club, feeds reel + graphs
  season INTEGER PRIMARY KEY,
  division INTEGER, league_id INTEGER,
  position INTEGER, points INTEGER, goals_for INTEGER, goals_against INTEGER,
  avg_attendance INTEGER, revenue INTEGER, costs INTEGER, cash_end INTEGER,
  squad_avg_ovr REAL, approval_end INTEGER,
  player_of_season_id INTEGER, top_scorer_id INTEGER, young_player_id INTEGER,
  data_json TEXT                      -- anything extra the reel needs
);

CREATE TABLE club_record (
  key TEXT PRIMARY KEY,               -- 'most_points','record_signing','record_sale','record_attendance',...
  value INTEGER NOT NULL,
  player_id INTEGER, season INTEGER, note TEXT
);
```

### 14.7 Static data files (not in the save)

| File | Contents |
|---|---|
| `positionWeights.json` | Attribute weights and `a`, `b` scale per position |
| `positionAdjacency.json` | Which positions count as adjacent |
| `formations.json` | Slots and coordinates per formation |
| `economy.json` | Per-division table from [11.3](#113-starting-numbers-per-division) |
| `facilities.json` | Upgrade tree, costs, times, upkeep, effects, either/or groups |
| `names/*.json` | Name lists per country/region |
| `seed.db` | Initial world (clubs, leagues, players) |

---

## 15. Open questions

| # | Question | Default if not decided |
|---|---|---|
| 1 | **Real player data source and licensing.** Which dataset for 2025/26 squads, and is scraping acceptable for a personal, non-commercial app? | Build the pipeline against a CSV so the source can be swapped; ship generated-only until decided. |
| 2 | How to **estimate ratings for real players** without copying another game's ratings? | Estimate from league level, minutes, age and market-value tier (see [3.4](#34-data-pipeline)). |
| 3 | ~~Parallel league reallocation~~ **Decided:** simulate only the player's regional chain; off-chain clubs are names + strength, players still in the database (see [3.1](#31-the-pyramid-agreed--proposal)). Remaining question: should the chain ever change (e.g. if the user wants to start somewhere else in a new save)? | Chain fixed per save. |
| 4 | Does the user **pick any club** in division 9, or from a curated list? | Any club in any div 9 league. |
| 5 | ~~Playoffs~~ **Decided with the 20-team rule:** 2 automatic + 1 via playoffs (3rd to 6th), 3 relegated, in every league. Remaining question: neutral-venue final or higher seed at home? | Higher seed at home. |
| 6 | Can the user **lock players** into the XI, or is auto-pick final? | Auto-pick plus a "lock" toggle per player. |
| 7 | Should **ground grading** block promotion, fine the club, or be cosmetic? | Fine + one season grace (sandbox friendly). |
| 8 | **Board rewards**: cash only, or also unlocks? | Cash or facility discount. |
| 9 | **Cups** (FA Cup, FA Trophy, FA Vase): which, and when? | Later stage (5); schema leaves room via `league`-like `competition` rows. |
| 10 | How many **seasons** should a save support before performance degrades? | Target 50 seasons; prune events and ledgers older than 1 to 2 seasons. |
| 11 | **Name generation** for generated players: English only, or mix by region/diaspora? | Weighted mix by region. |
| 12 | Do **AI clubs** in divisions 9 to 10 develop facilities over time? | Light: reputation and capacity drift with success. |
| 13 | Is there any **difficulty** setting (e.g. starting cash, AI aggressiveness)? | No difficulty in v1. |
| 14 | ~~Watch mode length~~ | Dropped: the 2D watch mode was removed. |
| 15 | **Pool swap at divisions 2 to 5**: is swapping a relegated club for a stronger pool club fair, or should pool clubs just drift down a tier each year? | One swap per tier per year (see [3.1](#31-the-pyramid-agreed--proposal)). |

---

## 16. Roadmap

**[Proposed, pending Khen's OK]**

| Stage | Goal | Main deliverables | Done when |
|---|---|---|---|
| **1. Foundation** | A world that plays itself | SQLite schema + migrations, seed pipeline (generated players first), pyramid with promotion/relegation, match engine (event + bulk), fixtures, tables, headless sim runner | 20 seasons sim headless with believable tables and goal totals |
| **2. Management core** | Be a GM | Squad screen, formation + auto-pick, contracts & negotiation, transfers & loans & clauses, scouting shortlists, AI club behaviour, finances & projections, inbox, Continue flow, autosave | A full season can be played with signings and sales |
| **3. Club building** | Grow the club | Facilities tree, staff hiring + caps, academy intake, progression & age curve, personality & morale, injuries | Club visibly improves over 5 seasons from div 9 |
| **4. Reward & polish** | Make it feel great | End-of-season reel, history graphs & records, board goals, pixel art pass, evolving stadium hub, chiptune audio | The reel is something you look forward to |
| **5. Extras** | Depth | Cups, foreign player pools, real player data | As prioritised |

Each stage ends with a playable build on device (Capacitor) and a balance pass using the headless sim.

### 13.2g Season reel and offer portraits **[Agreed]**
- The end-of-season reel gives every page its own mood: a sunburst and confetti (or rain after relegation) result page, an LED scoreboard with counting numbers, a spotlight "stars" page with portraits (tap to open the player), a money page with animated income/cost bars and falling coins, a board verdict with a dial and stamped goals, a blueprint-style history page, a gold hall of records, and a sunrise next-season page. All pixel art, CSS-only particles, skippable by swipe, tap on the dots or Next, and reduced-motion safe.
- Any inbox message about a player (rival bid, swap, loan request, wants to leave, plus old offers, loan options and transfer requests) shows his portrait, with the rival club badge on its corner. Tapping it opens his page from the inbox, hub and popup. The decision popup hides while any page is open over it and returns when it closes; back pops one level as usual.

### 13.2h Save slots and achievements **[Agreed]**
- **Slots:** 5 save slots, each its own SQLite file in IndexedDB (`slot1.sqlite` .. `slot5.sqlite`). The title screen lists every slot as a card (club, division, season/week, last played) with Continue, and an empty slot is a "New career" button. Delete is two taps ("Sure?"). A small `slots.meta` record holds the card info so listing never opens a database; the app resumes the slot played last. A save from before slots existed already is slot 1: its card info is filled in the first time the list is shown, so nothing is lost. Settings shows the active slot and has "Switch slot / title screen" and "Delete this career".
- **Achievements:** exactly 100, in 8 categories (career, league, matches, FA Cup, transfers, finance, club, squad) and 4 tiers (26 bronze, 30 silver, 28 gold, 16 platinum for the very hard ones), 4 of them hidden until earned. They never depend on which club you pick: they are milestones such as seasons played, promotions and titles, win streaks, transfers, cash, facilities, academy graduates and squad quality. Every achievement is a counter that reaches a goal, which gives the progress bars.
- **Global, not per slot:** unlocked achievements are one record (`achievements.v1`) shared by all slots, so a second career does not start from zero and nothing is lost when a slot is deleted. Progress bars show the career you are currently playing. A career-wide counter set (streaks, buys and sells, academy graduates) is kept in `s.ext.stats` by the `stats` system.
- **Popup:** checked after every save. A banner slides in from the top for about 4 seconds (queued one after another, "+N" when several are waiting, tap to open the page). It never covers or delays a match report: it waits while a match is open or the game is advancing. Achievements are opened from Settings.

### 13.2i Facility sub-upgrades, Skills lab and contract reminders **[Agreed]**

**Facilities are the main long-term progression.** Each of the four main branches is made of five sub-facilities, each with five levels (20 tracks, 100 levels in all). Any number of tracks can be under construction at once (one level per track at a time). The main branch level (1 to 10) is derived from its tracks (`1 + floor(levels built × 9 / 25)`) and still sets staff caps, academy size and the stadium art.

| Branch | Sub-facilities (reward per level) |
|---|---|
| Stadium | Seats & stands (+15% seats, louder home end) · Lighting (+5% attendance) · Pitch (−4% injury weeks, +0.8% development, home edge) · Scoreboard & screens (+6% sponsor money, +2% attendance) · Hospitality & lounges (+6% ticket ceiling, matchday spend 4% of the ticket) |
| Training ground | Training pitches (+2.5% development) · Gym & conditioning (+1.2% development, −3% injury weeks) · Medical centre (−7% injury weeks) · Analysis suite (+8% development ages 21 to 26) · **Skills lab** (training items, below) |
| Academy | Youth pitches (+0.5 intake) · Youth scouting (+1.2 prospect quality) · Youth coaching (+6% academy development, +0.6 quality) · Dorms & school (+0.4 intake, +0.5 quality) · First-team pathway (graduates join +1 OVR and POT per level) |
| Commercial | Club shop (+30% merchandise) · Matchday catering (fans spend 8% of the ticket price on top) · Sponsorship office (+7% sponsor money) · Conference & events (rentals worth 12% of a division sponsor deal a year) · Media & brand (+10% merchandise, +2% attendance, +2% sponsors) |

**Prices follow the division.** A level costs a share of what a typical club of the current division earns in a season (gate, TV, sponsor, merchandise from the economy table): 8%, 16%, 30%, 50% and 80% for levels 1 to 5, times a track factor of 0.5 to 1.0. Build times are 3, 5, 8, 12 and 18 weeks (stands take 1.5×). Upkeep is 0.15% of the build cost per week. In division 9 a first level costs about £1k to £2k and a level 5 about £8k to £17k; in division 1 the same levels cost millions. Every row shows its cost, build time, upkeep and reward.

**Balance check** (`npx tsx scripts/facility-sim.ts 6 777`, same career twice): building whenever affordable spent about £57k in the first two seasons and gave roughly a third more income per season, a stronger academy and a best XI about 10 OVR higher after six seasons (59 vs 49), with two titles. Rewarding but not runaway: upkeep stays small and wages, not facilities, are what drain the cash.

**Old saves:** each old branch level becomes the same share of track levels (round robin across the five tracks), building work in progress is refunded, and an inbox message explains the change.

**Skills lab (training items).** The lab makes one item of each kind every 16 weeks at level 1 down to every 6 weeks at level 5, and holds 1 to 3 of each. Used from a player's page (own players only, one session per player every 13 weeks):
- **Position coaching:** a new natural position. Levels 1 and 2 teach positions next to one he already plays (or one he is accomplished at); level 3 and up teach any outfield position. Keepers cannot retrain.
- **Skill boost:** +2 to +5 to one attribute (by lab level). OVR is recalculated and POT rises if OVR passes it.
- **Mind coaching:** +6 to +15 personality and a small morale lift.

**Contract reminders.** For the 18 best players in the first team, a decision popup arrives when 1 year, 6 months, 3 months and 1 month are left on a permanent contract. Choices: a 3-year deal at his asking wage (personality sets the ask, low morale adds 15%, high morale takes 5% off; an unhappy, difficult player refuses), 2 years at 15% less (accepted with a chance shown on the chip), wait for the next reminder, and transfer-list him (or, at 1 month, let him go). A newer reminder replaces an unanswered older one, at most two new reminders a week, and they do not hold back the other decision events. A contract first seen (new game, old save, new signing) counts from that moment, so nobody gets a pile of reminders at once.

### 13.2j Facilities grid, sponsor slots, Staff on the Squad tab **[Agreed]**

**Facilities grid.** The Club tab's Facilities page shows the four branches (Stadium, Training ground, Academy, Commercial) as a 2x2 grid of boxes. Each box has its pixel scene, the branch level badge, a progress bar of levels built (out of 25), and either what is being built or the cheapest next upgrade. Tapping a box opens the branch's full page (its five sub-facilities with build buttons) as an overlay; the back button returns to the grid.

**Sponsor slots.** The club holds several sponsor deals at once, one per slot. Each slot pays a share of the division's sponsor money:

| Slot | Share | Opens |
|---|---|---|
| Shirt sponsor | 0.70 | always |
| Sleeve sponsor | 0.35 | always |
| Training kit | 0.30 | always |
| Stadium naming | 0.35 | Sponsorship office level 2 |
| Official partner | 0.20 | Sponsorship office level 4 |
| Digital partner | 0.15 | Sponsorship office level 5 |

So 3 slots pay about 1.35x the old single shirt deal's base, and all 6 about 2.05x (before the facility sponsor bonus). Offers come as one inbox decision with 2 to 3 offers per empty slot (Safe, Performance, Long-term; no Long-term late in the season): sign one per slot, skip a slot, or decline all. Offers come at the start of the season, at mid-season for empty slots, and when a new slot opens. The Money page lists every slot (deal, empty, or locked with the office level needed) with the season total. Old saves: a season deal becomes the shirt and a half-season deal the sleeve.

**Staff on the Squad tab.** The Squad tab has three swipeable sub-pages: Formation (pitch, formation chips, bench, academy link), Squad (the list with its Contract/Form/Attributes sub-pages) and Staff (hire and dismiss, moved from the Club tab). The tab remembers its sub-page while the game is open.

### 13.2k Club identity: name, colours and crest **[Agreed]**

The player can rebrand their club at any time, per save slot. The editor opens from the club header at the top of the Club tab (crest, name, code and stadium, with an Edit button) and from Settings > Club.

- **Name:** club name (3 to 32 characters, not already used by another club), short name (up to 16), three-letter code (2 to 4 letters or digits) and stadium name. The short name and code follow the club name automatically until they are edited by hand.
- **Colours:** main and second colour from a 16-colour palette or any custom colour, with a swap button. The colours are the club's `colors`, so they flow everywhere the club appears: the crest, player shirts on portraits, the crowd and screens in the hub stadium, and every badge in tables, fixtures and match reports.
- **Crest:** 5 shapes (shield, round, square, diamond, heater), 10 patterns in the second colour (centre stripe, band, halves, top bar, plain, chevron, quarters, stripes, hoops, sash), and 8 emblems (none, star, ball, crown, tower, cross, anchor, tree). The emblem colour is automatic (white, or black on light colours), or white, gold, black or the second colour. Clubs without a design keep the original generated shield, so old saves look the same.
- A live preview shows the crest, names and three players in the new kit. Save is disabled while anything is invalid.

Code: `src/core/clubIdentity.ts`, `src/ui/features/clubIdentityUI.tsx`, `Badge` in `src/ui/components.tsx`. Tests: `tests/clubIdentity.test.ts`, `scripts/e2e-identity.cjs`.

### 13.2l Pick best XI **[Agreed]**

The Formation page shows the **Team OVR** (the average rating of the starting XI in their slots, the same number as "Starting XI" on the hub) and a **Pick best XI** button. The user's line-up is solved as a whole with the assignment (Hungarian) algorithm, which gives the highest total rating across the XI. This is better than filling one slot at a time, which can use a player in one spot who was needed more elsewhere. The score is effective OVR in the slot, adjusted slightly for morale. Locked players stay in the XI. The button clears any locks and re-picks, then says the new Team OVR (and the old one if it changed). If another formation would give a higher Team OVR with the same squad, a hint offers to switch to it. AI clubs keep the quick greedy pick, so league balance is unchanged. Tests: `tests/bestXI.test.ts` (matches brute force, never worse than greedy, keeps locks).

### 13.2m Contract reminders, free negotiation and pay rises **[Agreed]** (supersedes the 1 year / 3 months reminders of 13.2i)

- **Reminders:** only at **6 months** and **1 month** before a key player's contract ends. The title gives the months actually left. Old saves start counting again from the current state.
- **Free negotiation in the popup:** the reminder shows a contract form instead of fixed offers. You pick any length from 1 to 5 years; each length shows what he asks per week. You set any wage with the stepper or slider. You can also set the squad role and an optional release clause. A live line says how he will react: he signs (within 3% of his ask), he will ask for more, or "too low: he walks away" (under 60%). A "Match his ask" shortcut is included. You get up to 3 rounds, and his ask drops 3% each round. Signing closes the reminder. If talks break down, morale drops by 4 and the 1-month reminder still comes. "Wait for now" (6-month reminder only) and "Transfer-list him" or "Let him go" remain. The same form is used for transfers and for renewals from the player page.
- **Length and wage:** 3 in 4 players (fixed per player) take less for a longer deal: +12% for 1 year, +6% for 2, the 3-year price, −6% for 4 and −12% for 5. The other quarter prefer short deals: −10% for 1 year up to +10% for 5. This replaces the old age-based length tweaks. Renewals still add the mood factor (unhappy +15%, happy −5%) and the floor of 90% of the current wage.
- **Pay-rise requests** (star talks): at most once every 2 years per player, and only 2+ seasons after he signed.

### 13.2n Clear deal results and crowd reactions **[Agreed]**

- **Result stamp:** when a popup decision or deal ends, the result shows as a big banner. A stamp slams in: green **✓ Success**, red **✗ Failed**, or a neutral **Done**. The choice and outcome follow in large text, the popup border and glow take the result colour, and a sound plays (a stamp thud, then a happy or sad phrase). The tone is set exactly for contract renewals and otherwise read from the outcome text (`outcomeTone`, failure words win). The same banner is used in:
  - the transfer screen: bid accepted, rejected, signed, no deal
  - contract talks: agreed or no deal
  - the inbox: a smaller, quiet version on resolved decisions
- **Match result sounds:** when Continue plays your match, the crowd reacts. A win gets cheers (open "ah" voices rising, applause and whistles), a loss gets boos (low "oo" voices sliding down), and a draw gets a doubtful "hmm" murmur (closed-mouth voices that dip and lift). All are synthesised from voices only: sawtooth voices through vowel formant filters and a low-pass, with no noise bed and no noise claps. Khen found the first version noisy and loud, so on 2026-11-25 these were removed and the peaks lowered to about -15 dB (from -11). The music keeps playing underneath.


### 13.2o Squad progress sub-page and transfer-bid results **[Agreed]**

- The Squad list has a fourth sub-page, **Progress**, between Contract and Form. Columns: OVR at the end of each of the
  last two seasons (headed like 23/24 and 24/25, read from the player's career log), the change since last season as a
  green ▲ or red ▼ chip (0 when unchanged), POT in gold, then the current OVR hexagon. Missing history shows "-".
- Incoming transfer bids in the inbox (Accept / Ask for more) end with the same big Success / Failed stamp as contract
  talks. The answered card stays in place until the inbox is closed, and the result stays on the message afterwards.
  The sell decision popup words its outcomes so they also get a Success or Failed stamp.

### 13.2p Popup changes, life events and league prize money **[Agreed]**

- Removed decision popups: the player swap offer and the deadline-day bargain.
- **Transfer window popups:** a short "Got it" popup when the summer window opens (week 49) and shuts (after week 9),
  and when the January window opens (week 27) and shuts (after week 30). It shows on the first week of the new state,
  with no result stamp and no "Decide later". The "Deadline week" inbox note now comes in the last week of the window.
- **Life events:** two a season (one in each half, on weeks fixed when the season starts). A first-team player is
  getting married, becomes a father, has a birthday, buys a house, finishes a degree, runs a charity marathon, passes
  his driving test, has his family move over, or marks ten years as a pro. Choices: send a gift (costs a few weeks of a
  typical wage for the division; his morale +6 to +12 and squad +1), send a card (about a third of the boost), or do
  nothing (morale −2).
- **League prize money:** paid to every club at season end. The champions get about a season of a typical squad's
  wages for the division (22 × weekly wage × 52), falling steeply to a tenth of that for the bottom club
  (0.1 + 0.9 × x^1.6, where x runs from 1 for first to 0 for last). In division 9 that is about £18k for the title
  against £40k starting cash. The season reel shows it as a gold prize cheque on the first page, and the Money page
  lists it.

### 13.2q Sortable squad list **[Agreed]**

- Every column on each Squad list sub-page (Contract, Progress, Form, Attributes) and OVR sorts when its header is
  tapped, like the Transfers lists. The first tap sorts high to low (Exp: soonest first), and a second tap flips it.
  "Pos" at the left puts the list back in position order, which is the default. "-" values always go last. The sort
  is remembered per sub-page while the game is open.

### 13.2r Key attributes on the player page **[Agreed]**

- In the Technical, Mental and Physical (and Goalkeeping) cards, attributes that count for the player's natural
  position are highlighted from the OVR weights in 4.3. Key attributes (weight 3) get a gold bar and bold gold name.
  Important ones (weight 2) get a softer gold bar and a light gold name. A small legend under the cards explains it.

### 13.2s Position colours and cash on facility pages **[Agreed]**

- Player page, Positions card: natural positions get a green bar and green text, and accomplished positions a blue
  bar and blue text. Unfamiliar positions stay plain. A legend sits under the grid.
- Facility branch pages (Stadium, Training ground, Academy, Commercial) show the club's current cash at the top
  right of the top bar, where it stays visible while scrolling the upgrades.

### 13.2t Interested free agents and a 30-player scouted list **[Agreed]**

- The Free agents list shows only players open to joining you, using the same check as scout recommendations
  (`isInterested`). A player refuses outright if he thinks he belongs more than 2 divisions above you, unless he is
  33 or older. Otherwise his interest score must reach 50. The score starts at 50, gets +15 for being a free agent, and
  ±10 for whether he would start ahead of your best player in his position. Your training ground and stadium
  levels add to it, he leans towards you with a good personality or low morale, players aged 30+ get +5, and a
  seasonal random swing of ±10 is added. In a new division 9 career, about 280 of 400 free agents qualify.
- Scout recommendations keep the 30 newest reports (`SCOUTED_MAX`). Each new report goes on top and pushes the
  oldest off the list.

### 13.2u Bid refusals and when to say FAILED **[Agreed]**

- Turning down a bid for one of your players (inbox Reject, the "Refuse" choice in the bid popup, or "Keep him"
  on a loan request) no longer changes his morale.
- The red FAILED stamp is kept for a transfer or a negotiation that falls through: bids, loan requests, pay-rise
  talks, extensions, contract renewals, youth trials, signings and deals. Any other event whose outcome reads badly
  (a row that drags on, an injury gamble that goes wrong) now shows the neutral DONE stamp (`decisionTone`). Old
  saves are shown the same way.

### 13.2v Gentler wage curve and a tighter free agent pool **[Agreed]**
- Wages: the same player's market wage rises by an even 1.4x per division up the pyramid (anchored on division 9 at OVR 40), so a division 1 club pays about 15x what a division 9 club pays for the same player (was about 46x, with uneven steps). Within a division, wage still rises about 11% per OVR point. Prize money is scaled from the new average starter wage.
- Free agents: an unattached player won't join you if his OVR is more than your division's average plus 4 (plus 6 for players aged 31 and over); he waits for a bigger club. Veterans (33+) will drop at most 4 divisions below their natural level (others 2). In division 9 the best signable free agents are now about 44-46 OVR at the start and 41-45 later, against good starters at 42-45 (before: 58-64).

### 13.2w League power ranking **[Agreed]**
- League page has a Power tab between Table and Fixtures: every club in the chosen division sorted by team OVR (best available XI in its own formation, the same number the Formation page shows for your club), with a strength bar, your club highlighted in gold, and each club's current league position. Tap a row to open the club.

### 13.2x Club names with an authentic football feel **[Agreed]**
- Every club name, stadium and capacity in the pyramid was regenerated (new careers only; existing saves keep their names). Top two divisions are hand-written big-city style names (Northport United, Kingsmouth City); the rest are English-style place names with football suffixes weighted like a real pyramid (Town, United, FC, Athletic, AFC ...; Harriers, Corinthians, Colliery etc. mostly in non-league), plus a few "North / Market / Great X" places.
- Safety rules: no real club's name, nickname or deliberate lookalike spelling; a blocklist of real club towns is checked when generating; hand-picked kit colours that matched real clubs (English and foreign) are gone, so colours now come from the name; stadium capacities were shifted so they no longer match real grounds. Script kept outside the repo; rerun only with the same rules.
- Short names drop the suffix (and a leading AFC) when the full name is over 14 letters.

### 13.2y Two editions: real names on the web, fictional on Google Play **[Agreed]**
- Khen plays the web version with the real English pyramid (2025/26 clubs, stadiums, capacities, kits, league names, FA Cup, "Wembley Dreams", familiar short names like Man Utd / Spurs). This is `npm run build`, served from the site root.
- The Google Play app uses the fictional world from 13.2x (National Cup, generated kits): `npm run build:play` -> dist-play/, deployed to /play/ by the Pages workflow; the TWA's start URL and scope point there. Vite's `__REAL_WORLD__` define drops the other edition's data, so the Play bundle contains no real names.
- Switch lives in src/core/edition.ts (REAL_WORLD, CUP_NAME); data in data/pyramid.real.ts and data/foreign.real.ts. Scripts and tests default to real; set VITE_WORLD=fictional for the other. The e2e scripts use fictional clubs, so run them against the play build.
- A save keeps the names it was created with, whichever edition opens it.

### 13.2z Pixel art for every facility upgrade **[Agreed]**
- Each upgrade row on the Stadium, Training ground, Academy and Commercial pages has its own small pixel picture (src/ui/facilityArt.tsx, 32x20 grid) next to the name, with the current level's name under it. The picture grows with the level, for example floodlight masts that light up, then LED lights, concourse and roof lights and finally a light show; stands gain tiers, a roof and a bowl; shirts fill the shop rail; coin stacks grow in the sponsorship office. Not-built upgrades are shown dimmed.

### 13.2za Four-week pre-season **[Agreed]**
- Weeks 1 to 4 of every season are pre-season: no matches, just business (src/core/systems/preseason.ts). Continue stops when pre-season starts (after the last off-season week) and after each pre-season week, and the button reads "Pre-season week N ›". After week 4 it reads "Start the season ›" and plays on to the opening match in week 6.
- Each week brings one update in a pixel window (and the inbox):
  1. Welcome back: the board's new targets, sponsor offers waiting, staff in the last year of contract.
  2. Transfer targets: the top of the scouts' shortlist with OVR/POT, bids for your players, and the squad size.
  3. Staff market: the staff pool is refreshed, and any candidate 5+ levels better than yours is listed.
  4. Ready for kick-off: the opening match, the squad strength rank, injuries and contracts ending this season.
- The Hub shows a PRE-SEASON N/4 chip. The window has an "Inbox · N to decide" button when decisions are waiting.

### 13.2zb The Play app is a Capacitor app **[Agreed]**
- Khen asked (2026-12-14) to redo the game with Capacitor. The Google Play app (Peak Football, `com.peakbali.footballgm`) is a native Capacitor 9 Android app (`android/`) instead of a Trusted Web Activity. Game logic and UI are unchanged.
- The Play build (dist-play, fictional world, season-1 lock) ships inside the APK: offline from the first launch, no dependency on GitHub Pages or Chrome. Game updates for Play players now need a new app bundle.
- Native Play Billing through an app-local plugin (`PlayBillingPlugin.java`, Billing Library 9), which also acknowledges purchases on the device; the ack worker is a backup.
- Android back button: closes the top screen or goes to the hub; on the hub it sends the app to the background. Edge to edge, insets from `--safe-area-inset-*`; portrait only. Launcher icons and splash drawn from public/icons by scripts/android-icons.py.
- Same upload key and package id, so Play treats it as an update (version 2.0.0, code 4+). Old TWA careers do not carry over (different storage); the purchase does.
- The web version (real names, full game, PWA) is unchanged. No iOS project yet.

### 13.3a Hall of Fame **[Agreed]**
- Club > History has a "Hall of Fame" button at the top. The page has a narrow one-column list of the 12 categories on the left (all the same size) and the selected ranking on the right (swipe also works). It ranks the top 10 of everyone who has played for your club: appearances, goals (with goals per game), assists, clean sheets (keepers), longest serving, highest OVR, best season (average rating, 8+ apps), goals in a season, trophies (league titles and cups while he was at the club), highest wage, record signings and record sales. Each row shows the years at the club and where he is now (at the club / now at X / free agent / retired); tapping opens the player while he is still in the database.
- Ledger: src/core/systems/hof.ts, stored in the save (ext.hof), synced weekly after the weekly systems so a player's last games before a transfer or retirement count. Players who left or retired keep their records.
- Older saves: backfilled on the first sync from the players' career logs (appearances, goals, highest OVR per season at the club, for players still in the database). Assists, clean sheets, wages and best-season ratings start counting from now; players who already retired before the update are not in the ledger.

### 13.3b Welcome window and the manager's name **[Agreed]**
- A pixel-art welcome window (a dusk stadium in the club colours with bunting and floodlights, a season ribbon, the crest, stat tiles with pixel icons, the board goals on a clipboard and the guide on a striped pitch) opens by itself every time a save is opened (app start or slot load), at the start of a new career and of every new season (after the season review, once nothing else is on screen). It shows the season, "Welcome, <name>!", the club and its division, last season's finish, the squad's strength rank in the league (team OVR), the board's mood and goals, the key dates (summer window, first match, winter window) and a six-line guide to playing.
- The manager types their name there. It is stored per save (ext.manager), greets them in the window and shows on the save slot cards. The window counts as seen for the season as soon as it opens, so closing it any way (button, tap outside, back) never brings it back.
- A [?] button in the top bar, next to Settings, reopens it any time.

### 13.5a Clean music and calmer result sounds **[Agreed]**
- Nothing in the game uses noise any more. The noise-based convolution reverb is replaced by three filtered feedback echoes, the ride-cymbal tings are gone, the electric piano and vibes are at most two sines per note, all noise bursts in effects (page, swipe, contract, build, goal, fanfare, reveal, stamp, rain, rise) are replaced by tones or removed, and a limiter on the master stops peaks from clipping. A rendered 40 s of music has no measurable energy above 5 kHz. The music is generated beat by beat, so it has no loop seam.
- Match results are calmer: win is a warm "aah" swell (9 voices, no whistles) with a soft rising major arpeggio, draw a short doubtful "hmm" with two neutral notes, loss a low sinking "ohh" with a soft falling pair; all shorter (about 1-1.6 s) and softer than before. Deal stamps (win/loss) are softer three-note figures.
- `renderPreview()` in ui/audio.ts and scripts/audio-samples.cjs render the music and result sounds to WAV for listening.

### 13.5b Whistle, hum and boo for match results **[Agreed]**
- Win: fans whistling (a two-note wolf whistle plus two shorter whistles, pure sine tones with a little vibrato) over a soft happy murmur. Draw: a neutral, level "hmm". Loss: a real low boo with a sagging pitch, calmer and shorter than a stadium boo. No musical notes on top, and no noise, as in 13.5a.

### 13.5c Recorded result sounds from Khen **[Agreed]**
- Win: a police whistle (0.56 s). Draw: a man's thinking "hmm" (1.7 s). Loss: a disappointed crowd (2.6 s). Khen supplied all three; each is trimmed, mono, peak-normalized and played at about -27 LUFS so the three sit at the same level (src/ui/sfx, src/ui/sfxClips.ts).
- Web build only. They are third-party clips, so the Google Play build (`__CLIPS__` false) leaves them out and keeps the synthesized sounds of 13.5b until Khen confirms the rights. The synth also plays if a clip has not decoded yet.

### 13.5d Lo-fi background music from Khen **[Agreed]**
- Khen's lo-fi track replaces the generated music in the web build. It is cut into one seamless 93-second loop (3.55 s to 96.46 s of the original, with the joins lined up by waveform and a 1.5 s crossfade at the seam) and encoded as a 96 kbps stereo mp3 of 1.1 MB (src/ui/music/lofi-loop.mp3).
- The file has a second of padding on each side, and the player loops between `LOOP_START` and `LOOP_END`, so the seam stays clean even if a decoder shifts the audio slightly. It plays through the Music slider (musicGain) at about the level of the old synth, keeps going across screens and popups, ducks under effects, pauses in the background and is silent when muted, as before.
- Like 13.5c it is third-party, so the Play build leaves it out and keeps the synthesized music. The synth is also the fallback if the track cannot load.
