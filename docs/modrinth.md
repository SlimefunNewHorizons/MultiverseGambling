> **Credits & license.** Port and maintenance by [JackStar6677-1](https://github.com/JackStar6677-1) and [DrakesCraft Labs](https://github.com/SlimefunNewHorizons). Original authors: [Chagui68](https://github.com/Chagui68). License: **GNU General Public License v3.0**. Details: [UPSTREAM_ATTRIBUTION.md](https://github.com/SlimefunNewHorizons/MultiverseGambling/blob/main/docs/UPSTREAM_ATTRIBUTION.md) · Policy: [Rights & Attribution](https://github.com/SlimefunNewHorizons/.github/blob/main/RIGHTS_AND_ATTRIBUTION.md). Independent community project, not affiliated with or endorsed by the official Slimefun team.

<p align="center">
  <img src="https://img.shields.io/badge/Paper-1.21.11%20%C2%B7%2026.1%20%C2%B7%2026.2-1E293B?style=for-the-badge&labelColor=8B5CF6" alt="Paper 1.21.11, 26.1 and 26.2"/>
  <img src="https://img.shields.io/badge/Java-21-1E293B?style=for-the-badge&labelColor=8B5CF6" alt="Java 21"/>
  <img src="https://img.shields.io/badge/Games-22-1E293B?style=for-the-badge&labelColor=C084FC" alt="22 games"/>
  <img src="https://img.shields.io/badge/Provably-fair-1E293B?style=for-the-badge&labelColor=16A34A" alt="Provably fair"/>
</p>

**MultiverseGambling** is a chance and betting engine for **Paper 1.21.11, 26.1 and 26.2** with
**22 minigames**: 12 solo games against the house and 10 group games with automatic rounds,
every one of them also playable **against the house** when nobody else is around. They all live
in a dedicated **casino world** where every round is staged with display entities, and every
message reads in **English or Spanish**.

Everything is played with the server's **in-game currency or items**. No real money is involved.

| | |
|---|---|
| 🎰 **22 games** | Roulette, slots, crash, mines, towers, blackjack, plinko, horse race, jackpot, poker... |
| 🏛️ **Casino world** | A 500 × 500 world built by the plugin: plaza, boulevards and one pavilion per game |
| ✨ **Live shows** | Spinning wheels, falling balls, rockets and cards built with block and item displays |
| 🔘 **Hologram buttons** | Cash out, hit, stand or pick a side by clicking floating buttons in the arena |
| 💎 **Item bets** | Stake diamonds or any custom item and win copies of the very same item |
| 🔐 **Provably fair** | HMAC-SHA256 rolls anybody can recompute with `/mvgam verify` |
| 🌍 **Two languages** | Every player picks English or Spanish for themselves |

## Installation

**Requirements:** Paper (or Purpur) 1.21.11, 26.1 or 26.2. One jar works on all three. Java 21;
26.x servers run on Java 25. Vault is optional but recommended.

1. Drop the jar in `plugins/` and start the server.
2. Without Vault the plugin keeps its own wallet in `balances.json`, with a configurable welcome
   balance. With Vault it uses the server economy. [sBank](https://modrinth.com/plugin/sbank) bank
   accounts are supported too. Pick one with `economy.provider: auto | sbank | vault | internal`.
3. Players run `/mvgam` to open the casino menu, or `/mvgam world` to walk into the casino.

## The casino world

The plugin builds and looks after a **separate flat world** (`mvgam_casino`), so nothing has to
be pasted by hand and the playable world stays clean:

- a **marble plaza** with a lit fountain and a giant golden coin spinning over it;
- **one walled pavilion per game**, each one with its own stage, stained glass in the colour of
  the game and its name floating over the gate;
- **boulevards** with lamp posts and avenues of trees between the pavilions.

It is a **safe zone**: always noon, no creatures, no damage and no hunger, and only
administrators can change its blocks. It is built in the background, a few chunks per tick, and
rebuilt on its own whenever its design changes. The plugin refuses to build in the server's main
world.

**Shows.** Every result is staged on its pavilion: a roulette ball spiralling into its pocket,
three slot drums stopping on the payline, a crash rocket climbing its curve, real horses racing
on a track, a giant revolver spinning its cylinder. The result is drawn by the provably fair
generator before the show starts, so what the pavilion shows and what the wallet pays always
match.

**Boards.** Mines, Towers, Scratch card and Bomb board are played **on the blocks of their
stage**: click a tile to reveal it, with chasing lights, flipping tiles and a show for every
ending. Every tile is put back when the round ends.

## Games

**Solo (12):** Classic Roulette, Slots, Crash, Mines, Towers, Blackjack, High-Low, Dice, Plinko,
Scratch, Lucky Wheel and Coin Flip.

**Group (10):** Color Roulette, Jackpot, Hot Bomb, Bomb Board, Russian Roulette, Horse Race,
Duel 1v1, Raffle, Dice Poker and Texas hold'em Poker. They run in automatic rounds: whoever
wants joins and bets during the window, and the next round starts on its own.

**Poker** is played at a big oval table for up to 8 players, with private cards only you can see,
your own hologram buttons, side pots and a dealer who shuffles with the provably fair generator.
Alone at the table, the house sits down and plays you.

**Item bets.** Six solo games (Classic Roulette, Slots, Dice, Plinko, Lucky Wheel and Coin Flip)
accept **items** as the stake: one kind of item, any amount. The payout is made of copies of the
staked item, so names, lore, enchantments and plugin tags are kept. Poker chips can be bought
with vanilla, Slimefun and Slimefun addon items, each one worth its value in `item-values.yml`.

## Real returns

These numbers come out of the formulas and are pinned by the test suite on every build.

| Game | Return |
|---|---|
| Classic Roulette (European) | **97.30%** |
| Color Roulette | **97.30%** |
| Slots | **94.75%** |
| Crash, Mines, Towers, Dice, Plinko, Coin Flip, Horse Race | **98.00%** |
| High-Low | **~98.15%** |
| Scratch | **92.15%** |
| Lucky Wheel | **95.00%** |
| Player against player games | **100% − commission** (no commission by default) |

## Provably fair

On start the plugin generates a secret and publishes its hash with `/mvgam verify`. Every roll
is `HMAC-SHA256(secret, playerSeed:nonce:cursor)`. The secret rotates every 24 hours, on restart
or with `/mvgam verify rotate`, and the old one is revealed, so anybody can recompute every roll
with `/mvgam verify history`. Players can set their own seed with `/mvgam verify <text>`.

## Commands

| Command | What it does |
|---|---|
| `/mvgam` | Opens the casino menu |
| `/mvgam play <id>` | Plays a game by its id (`/mvgam play <id> house` against the house) |
| `/mvgam world` | Teleports to the casino world |
| `/mvgam balance`, `/mvgam stats`, `/mvgam top` | Balance, statistics and server ranking |
| `/mvgam language <code>` | Switches the language this player reads |
| `/mvgam verify` | Fairness audit |
| `/mvgam world build`, `/mvgam reload`, `/mvgam give \| take \| set`, `/mvgam cancel` | Administration |

| Permission | Default | Allows |
|---|---|---|
| `mvgam_play` | everyone | Entering the casino and playing |
| `mvgam_top` | everyone | Viewing the server ranking |
| `mvgam_admin` | operators | Reload, world build, balance administration, cancelling games |

## Configuration and documentation

Everything lives in `plugins/MultiverseGambling/config.yml`, commented: economy, house edge,
bet limits, fairness, languages, the casino world and one entry per game.

- Wiki: [English](https://github.com/SlimefunNewHorizons/MultiverseGambling/blob/main/wiki/en/Home.md) · [Español](https://github.com/SlimefunNewHorizons/MultiverseGambling/blob/main/wiki/es/Home-es.md)
- [Configuration reference](https://github.com/SlimefunNewHorizons/MultiverseGambling/blob/main/wiki/en/Configuration.md)
- [Source code](https://github.com/SlimefunNewHorizons/MultiverseGambling) · [Issues](https://github.com/SlimefunNewHorizons/MultiverseGambling/issues)
