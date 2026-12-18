# Titan's Void Spear: sigil augments (addendum to PLAN-TITAN-SPEAR-2)

Paths are under `src/me/lovkar/wakingworld/` unless noted. Read against titan-spear 81fe33c (W1 merged). Colours are `Rites.color`.
Numbers are first-pass targets, pure-tested, not playtested; each lives in config (section 6) or in the pure table
`titanspear/sigil/ElementTable`. Choices that change feel or look carry **[Q#]** (section 10). Q1-Q16 were answered on 17 Dec 2026
(section 13); Q17-Q20 are new with the Sigil Altar. Q18 (moving elements) and Q20 (the lane cap) go to the owner now and are answered
before W10 starts; Q17 and Q19 use their recommendation until he answers.

**Owner answers to Q17-Q20 (17 Dec 2026, binding):** Q17 (a) the six runes round a Void Sigil over two obsidian; Q18 (a) elements
move only at an altar, free when calm, no ritual, no key and no `SigilRequest`; Q19 (a) any holder may use any altar; Q20 (a) the
spear lane cap is 25 % of the week (own usage), no cuts.

## 1. Owner decisions (17 Dec 2026, binding)

1. The six colossus sigils (Earth, Ice, Grove, Sea, Sand, Stone) all fit at once, one socket per kind; not the Void Sigil **[Q1]**.
2. A socketed sigil gives its **element**; the player picks the ability. One element on only **one** ability; at most **two** elements
   per ability; movable later **[Q3]**.
3. A sigil is **consumed** when socketed; a Titan Key then needs new sigils.
4. **Our own screen with a ritual and cool effects** (never a smithing table or anvil): a short ritual in the world from our own
   textures, seen by nearby players. Later assigning uses the screen without a ritual.
5. Round-2 rules stand (five abilities, one spear per player, five per server, ledger is truth, hand-over keeps sigils and raises the
   price, own textures, server decides, one `SpearFx` per phase).
6. (17 Dec answer, section 13) The screen and the socketing ritual happen at a **Sigil Altar** block, not by sneak + use on any block.

## 2. The six elements

Bit order is fixed on disk and follows `Rites.LANDS`. Every look names its file in section 7.

| Bit | Element | Colour | Rule | Look (own textures) |
|---|---|---|---|---|
| 0 | Stone | `D8CFC0` | **BREAK**: 30 % of each hit ignores armour; target **Cracked**: +12 % from your spear damage types only | chip motes, `crack` decal ring; heavy knock |
| 1 | Earth | `B8843C` | **HOLD**: roots the target | `root` decal, crumb motes; dull thud |
| 2 | Sand | `F2D27A` | **DUST**: enemies **Dusted** (follow range 3); you get Speed I 3 s if anyone was | `dust_sheet` low on the ground, grain motes with a glint frame; dry rasp |
| 3 | Ice | `A6E6FF` | **CHILL**: Chill stacks (15 % slow each, 5 s), 3 freeze for 1.5 s; a later spear hit on a frozen target **Shatters** | `frost` decal, flake motes, `shatter_ring`; cracking glass |
| 4 | Sea | `62D8C8` | **TIDE**: splash to neighbours, target **Soaked** 5 s | `spiral_ribbon` arcs between targets, droplet and bubble motes, `ripple` decal; surge |
| 5 | Grove | `8CE664` | **BLOOM**: the cast heals you, allies get Regeneration I | leaf motes spiralling from target to you, `vine` decal; soft chime |

Global rules:
1. **Gate**: a rider applies only where the ability's own `hurt` returned true and `SpearTargets.spared` is false, on targets from
   `SpearTargets.roleOf` (plan 2.3): claims, colonies and `spear_safe` stay protected.
2. **No extra `hurt` on a hit target.** Stone's share, Shatter and Strain are added into the ability's own single `hurt` for that hit, so
   `invulnerableTime`, `lastHurt` and knockback behave exactly as without elements. Stone's armour piercing: `ElementHooks` puts
   (target, tick, pierce) in a one-tick map just before the `hurt`; a `LivingIncomingDamageEvent` hook scales the `DamageContainer` ARMOR
   reduction by `base / (base + pierce)`. If a builder ever needs a second `hurt`, he saves and restores `invulnerableTime` and `lastHurt`
   around it; the probe checks both are unchanged after a rider.
3. **One rider rule**: riders are per landed hit, capped per target per cast. Each element at most 40 % of the base damage that target
   took from this cast (`H`), both elements together at most 60 % of `H`. Cracked's x1.12 multiplies a later whole spear hit, outside
   the caps. Statuses refresh, never stack; only Chill stacks.
4. **Targets with no base hit** (Sea splash, Slam's Sea band) take exactly one `hurt` per cast, type `wakingworld:spear_element`: normal
   cooldown (not in `bypasses_cooldown`), in `minecraft:no_knockback`, worth at most 40 % of the hit that splashed, never on a target this
   cast already hit, never on a BURST_ONLY role.
5. **Chill**: at most 2 stacks per target per cast, +1 on a Soaked target (the only coupling), so Ice alone never freezes in one cast. A
   cast cannot Shatter a freeze it made. Shatter adds 30 % of that hit's base and consumes the freeze.
6. **Hold immunity**: after a root or freeze ends, the target ignores the next one for 4 s; Chill waits at 2.
7. **Root** = movement-speed modifier -100 % plus horizontal velocity zeroed every tick, flyers included, so knockback cannot move it.
8. **Allies** (Grove) = players on the holder's scoreboard team or players he cannot hurt (PvP off), plus his tamed animals; never a
   `PULL`-role entity, never a target of this cast.

## 3. Element x ability table

`h` = base damage: Rift hit 9, burst 14 to 7; Dash 8 per path mob, snap 4; Volley 4 per shard (max 3 per target); Chain 4; Slam 14 to 7.

| | Rift Throw | Void Dash | Shard Volley | Void Chain | Sky Slam |
|---|---|---|---|---|---|
| **Stone** (+30 % of each hit, unarmoured; Cracked) | hit +2.7, burst +2.1-4.2; Cracked 5 s | +2.4 per mob, snap +1.2; Cracked 3 s | +1.2 per shard (max 3.6); Cracked 4 s | +1.2; Cracked 5 s | +30 % of the distance hit; Cracked 6 s |
| **Earth** (root, s) | hit and burst victims 2.0 | path mobs 1.0, snap 1.5 | 0.5 per shard, max 1.0 | pulled target 1.5 at your feet (replaces Slowness II) | 2.5 within 3 blocks, 1.5 to 6 |
| **Sand** (Dusted, s) | cloud r3 for 3 s at the burst, 4 | trail 1.5 wide for 3 s, 3 | 2 on the first shard | 4 on the pulled target | ring r6, 5 |
| **Ice** (Chill stacks per cast, max 2) | hit 1, burst 1 | path mob 1, snap 1 | 1 per shard, max 2 | 2 on the pulled target | 2 within 3, 1 to 6 |
| **Sea** (Soaked; splash to others) | hit splashes 40 % (3.6) to 2 others; burst victims Soaked | each path mob 40 % (3.2) to 1 other, max 2 per dash | each shard 30 % (1.2) to 1 other, max 2 per cast | 40 % (1.6) to 2 enemies within 3 of the line | ring 6 to 8; the 6-8 band takes 40 % of the edge hit (2.8) and 0.6 knockback by hand (not rooted, not BURST_ONLY); all Soaked |
| **Grove** (heal you; allies Regen I) | 1 HP per target, cap 3; allies within 6 Regen 3 s | 1 HP per path mob, cap 3 | 0.5 per shard, cap 2 | 2 HP once | 1 HP per target, cap 4; allies Regen 4 s |

Budget: Stone +30 % on the hit target, Shatter +30 % once; Earth, Sand, Grove add control or healing. Sea is widest (Rift's splashes
+80 % of one hit over two mobs, Slam ring +78 % area) and is retuned first.

- **Two elements on one ability**: both apply; cooldown **+2 s** (Rift 10, Dash 8, Volley 9, Chain 10, Slam 14) **[Q4]**. Sea + Ice
  freezes in one cast; Stone + Ice hits the 60 % pair cap.
- **Players** (`spearPvpScale` 0.7) **[Q7]**: root = Slowness IV, half time, cap 1.0 s; freeze = 0.75 s Slowness IV; Chill 10 % per
  stack; Cracked +8 %; Dusted = Blindness 10 ticks once per 8 s; Grove heal from player targets x0.5.
- **Bosses, colossi, Titan (BURST_ONLY)** **[Q8]**: no statuses, no movement, no splash. **Strain** instead, inside the ability's own
  `hurt` on the main entity, so the Dragon keeps R1's head routing (`ThrownTitanSpear:424`); any element-only `hurt` on the Dragon also
  uses `dragon.hurt(dragon.head, ...)`. Stone 30 % of `h`, Ice, Earth, Sea 20 %, Sand 10 %, Grove 0. Titan x0.5, once per 20 ticks,
  under the core floor. Grove still heals (cap 2 HP, Titan 1); Sand still gives Speed I. Worst case Stone + Ice on Slam: +7 (Titan 3.5).

## 4. Assigning rules and how they are enforced

Data: `SpearSigils(int socketed, int assign)`. `socketed` = 6 bits. `assign` = 18 bits, 3 per element: 0 = none, 1-5 = ability + 1.

| Rule | Enforced by |
|---|---|
| One element on at most one ability | structure: one 3-bit slot per element |
| At most two elements per ability; only socketed elements; only unlocked abilities **[Q6]** | `SpearSigils.assign(el, ability, bump, unlocked)` returns `Result` (ok or reason) |
| Every change (first assign, move, unassign, bump) only when **calm**: not busy, 100 ticks since the holder was hurt or used an ability **[Q3]** | `TitanSpears.assignSigil`, the one entry point |
| Corrupt or stale data | `sanitize(unlocked)` on load and in `setLevel`: drops assignments without a socket or on a locked ability, clips a third |

`bump` names the element a full ability gives up; it goes to the dragged element's old ability or to none, and the result must pass the
same invariants, so a swap is one atomic write. The client sends only indices. Pure `titanspear/sigil/SpearSigils` is shared by server
and screen; the server reads the ledger copy behind the token, never the stack mirror.

## 5. The Sigil Altar, the screen and the ritual

The owner chose **(b)** for Q2: the screen and every binding happen at a **Sigil Altar** the holder crafts and places. There is no
sneak + use on other blocks and no `TitanSpearItem.useOn` change.

### 5.1 The block (`ritual/SigilAltarBlock`, `ritual/SigilAltarBlockEntity`, registered in `WakingRitual`)
- **Name and place in the lore**: "Sigil Altar", id `wakingworld:sigil_altar`, tooltip "Lay a Titan's Void Spear on it and give it the
  lands." It lives in `ritual/` beside the shrine `AltarBlock` and speaks its language: six lands round the void, as the arena's six
  lesser altars stand round the great one (`TitanArenaPiece.lesserOffset`, `Rites.LANDS` order, 30, 90, ... 330 degrees).
- **Recipe [Q17]** (`resources/data/wakingworld/recipe/sigil_altar.json`, shaped, category misc):
  ```
  S E A     S, E, A, I, P, M = Rune of Stone, Earth, Sandstone, Ice, Prismarine, Moss (Rites.runeFor)
  I V P     V = Void Sigil
  O M O     O = obsidian
  ```
  Why this cost: every rune comes from a shrine vault and the Void Sigil from an End reliquary; whoever won the spear from the Titan has
  done both, so the altar costs one more round of the lands and one reliquary, not a fight. It mirrors the Titan Key (six colossus sigils
  round a Heart over obsidian) one step down: runes instead of sigils, because the sigils are what the altar takes later. One altar
  serves for good; the sigils stay the real price. Two limits, put to the owner in Q17: a holder who got the spear through W7's
  hand-over may never have opened a vault or a reliquary; and each reliquary holds one Void Sigil (`loot_table/chests/reliquary.json`)
  while every Titan summon consumes one (`Rites.java:83`, `titanNeedsSigil`), so on a shared server altars compete with Titan fights
  for reliquaries.
  Recipe book: `resources/data/wakingworld/advancement/recipes/sigil_altar.json` (the `titan_key.json` pattern) unlocks the recipe on
  having the Void Sigil or any of the six runes, so it shows in the recipe book.
- **Look** (model in the shrine altar's style: `minecraft:block/block` parent, plain cuboids, 16 px per block): a 16x3 base, a 10x7
  waist, a 14x3 top slab. On the top, six socket cups (2x1x2) on a ring in `Rites.LANDS` order, and in the middle a low cradle of two
  prongs (2x2x2) on which the spear lies. Blockstate `facing` (horizontal, opposite the placer), so the spear lies across the player's
  view. Light 4, `noOcclusion`, `SoundType.DEEPSLATE_BRICKS`, `MapColor.COLOR_BLACK`. `SigilAltarBlock` overrides `codec()` and
  `getRenderShape` -> `RenderShape.MODEL` (`BaseEntityBlock` defaults to INVISIBLE; `AltarBlock:39-46` does the same).
  **Glyphs**: the six element glyphs are one shared source, `tools/textures/sigil_glyphs.py` (created by W10a): each shape as vectors
  (polygons in a unit square, grown from the chest-tattoo diamond, section 7), rasterised to any size, with the glyph IoU assert (below
  0.6). `sigilaltar.py` (W10a) and `sigil_fx.py` (W11) both import it, so the altar's carved glyphs and the screen's glyphs are the same.
  Textures from `tools/textures/sigilaltar.py` (`python -P`, seeded, the `askingstone.py` method: 16x16 cut deepslate with grain, a
  chamfered lip and a carved band): `sigil_altar_top` (the cup seats and, between the prongs, the chest-sigil diamond with its falling
  line), four waist faces `sigil_altar_side_n|e|s|w` (model space, facing north before the blockstate turn; carved band with brass inlay
  and the six unlit glyphs at 4x4 px, each exactly once: every glyph sits on the face its land's angle (30, 90, ... 330 degrees, the
  `lesserOffset` convention) points at, so the two faces a land faces head-on carry one glyph each and the other two faces two each,
  2+2+1+1; the generator writes the table to `tools/out/sigil_altar_layout.txt`), `sigil_altar_base`, `sigil_altar_cup` (a plain dark
  cup, **no glyph**: a cup is 2x1x2 px, too small to carry one). Palette: the Asking Stone's stone ramp (`38,36,46` / `24,22,30` /
  `58,55,70`) and brass, the spear's `RIM`, `OBS`, `VEIN`, `VIOLET`, and the six `Rites.color` values only at 35 % value for the unlit
  glyph inlays. Asserts as `titan_spear.py`: palette only, alpha 0 or 255, sizes, each glyph once across the four side faces and none on
  the cup, cup UVs inside the model's faces. Lit glyphs are not textures: the renderer draws the lit `glyphs_16` glyph as a quad of about
  4 px floating above each cup, turned with `facing` (5.4, 7).
- **Block entity**: needed for the renderer and to show who kneels there. It **stores nothing on disk**: `saveAdditional` writes no key.
  Its one field, `occupant` (UUID, transient), is set and cleared only through `showOccupant(UUID or null)`, called by `SigilSessions`
  (W10) and, as a test seam, by the probes (W10a's `sigilaltar` before sessions exist); it is sent only in `getUpdateTag` and the
  update packet (`sendBlockUpdated` on every change), so a reloaded or freshly loaded altar is always empty. On a client the block
  entity keeps a client-side index occupant -> altar pos, updated in `handleUpdateTag` / `onDataPacket` and cleared in `setRemoved` and
  `onChunkUnloaded`; the hand hiding of 5.4 reads only that index. No copy number, mask, sigil or stack: the ghost spear and the lit
  cups are drawn from the occupant's own main-hand stack and its `titan_spear_sigils` mirror, which every tracking client already has.
  The spear's ledger stays the only truth. Not a `Container`, no item capability: hoppers and pipes see nothing. A server ticker every
  20 ticks clears an `occupant` that has no live session at this altar (self-heal).
- **Breaking**: pickaxe (`mineable/pickaxe`, `needs_iron_tool`, `requiresCorrectToolForDrops()`), hardness 25, blast resistance
  1,200, `PushReaction.BLOCK`; the loot table drops the altar itself (`survives_explosion`). Altars will often stand in the End: the
  Ender Dragon's block clearing removes blocks without drops unless they are in `minecraft:dragon_immune`, so the altar goes into
  `resources/data/minecraft/tags/block/dragon_immune.json`, and into `wither_immune.json` too (the Wither's own breaking does drop
  blocks, but a dangerous skull lowers resistance to 0.8 for anything not wither-immune, and an altar standing through a Wither fight
  keeps a rite from breaking). It holds no items, so nothing else can fall out of it.
- **Where**: anywhere it can be placed. The rite needs the two blocks above the top free of motion-blocking blocks (`altar_blocked` at
  Begin). Any holder may use any altar **[Q19]**; claim and protection mods guard the right-click as for any block. Any number of altars
  in a world, one kneeling holder per altar.

### 5.2 Laying the spear down: who and how
- **Open**: the holder, not sneaking, right-clicks the altar with the spear in the main hand (`SigilAltarBlock.useItemOn`). Vanilla asks
  the block first, so a click on an altar never starts a throw: whether a throw starts depends on the client's answer (a client PASS
  sends a UseItem packet and `TitanSpearItem.use` starts the wind-up), so `useItemOn` returns `ItemInteractionResult.sidedSuccess(
  level.isClientSide)` for **every** main-hand stack, empty included, whenever the player is not sneaking: the client SUCCESS, the
  server CONSUME after its checks, refused or not. The main hand is asked first and consumes the click, so an off-hand spear never gets
  an item use through the altar either (an empty main hand reaches `useItemOn` with an empty stack in 1.21.1, never `useWithoutItem`).
  Sneaking skips the block (vanilla) and the spear works as anywhere else. An empty hand or another item gets an action-bar line:
  `block.wakingworld.sigil_altar.idle` "Lay a Titan's Void Spear here." or `.busy` "%1$s kneels at this altar."
- **Server**: the 5.6 guards, plus: no one else occupies the altar (`altar_busy`, nothing changes; no queue, he tries again when it is
  free); the player is within min(5, `sigilAltarReach`) blocks of the altar centre (`too_far`), so a session never opens already out of
  reach; a session he has at another altar closes first. Then
  `SigilSessions.open(player, dimension, altarPos, token)`, the block entity's `occupant` = player, `sigil_open` at the altar,
  `SigilState(open)`.
- **Only the holder**: the W2 holder of the copy, current token, main hand. A non-holder never keeps a spear long enough to get here
  (round 2, 8.4); a second holder with another copy is refused while the altar is busy.
- **The spear stays in his inventory** the whole time; the altar shows a ghost of it (5.4). Nothing is put into the block, so nothing
  can be left in it, fall out of it or be copied by it.
- **Session end** (`SigilState(close)` and `occupant` cleared, every time): screen closed (`SigilCancel`) outside a rite; more than
  `sigilAltarReach` (6) blocks from the altar centre; damage; the spear leaving the main hand or its token changing; an ability use;
  death, logout, dimension change; the altar removed, unloaded or no longer ticking (5.5); a session opened at another altar. While a
  rite runs, the session belongs to the rite and ends or continues with it (5.5).
- **Ticking**: `SigilSessions` and the rite tick from `ServerTickEvent.Post`, never from a player tick, and find their players through
  `TitanSpears`' player lookup (the `playersForTest` seam first, `:183-186`), because FakePlayers neither tick nor move (round 2, 12.1).
  Every distance, ground and fluid check reads the player's current position each server tick, so a probe that teleports or flags a
  FakePlayer is seen on the next tick.
- **Moving elements later [Q18, asked before W10]**: recommended only at an altar too, free when calm (owner's Q3 answer), no ritual. The unbound key
  `key.wakingworld.spear_sigils`, `SigilRequest` and `openedBy` are dropped. The wheel's inner arc and the tooltip still show what is
  bound, anywhere.

### 5.3 The screen (`client/spear/SigilScreen`)
Own non-pausing `Screen`, opened via `ClientHooks.openSigils` (the `OpenTrade` pattern), 352x224, scaled on small windows. **Left**: the
spear at 4x on a turning `spear_plinth` (drawn as the altar's top), six sockets in a hexagon in the altar's cup order: empty, carried
(half-lit, "x2", pulsing), bound (lit), focused.
**Right**: five ability rows with two element slots each; locked rows show a padlock and "Awakening II". **Bottom**: a narrated status
line. `vignette_void`, motes in the bound colours, a spark thread per assignment. Carried counts come from the client's inventory each
frame.

- **Bind**: click a carried socket; `confirm`: "Give the Sigil of Ice to the spear for good? A Titan Key will need a new one." [Begin the
  Binding] is **held 20 ticks** (Q5 answered: 1 s hold, then the 5 s rite), then `SigilBegin`; the screen fades to the world in 8 ticks.
  After the settle (t100) the server sends `SigilState(open)` on the same session, so the new element can be assigned at once.
- **Assign**: click or drag to a slot (`SigilAssign`), right-click unassigns. Every action gets a fresh `SigilState`; optimistic moves
  roll back. Refusals in grey with `wheel_locked`.
- **Lang**: `gui.wakingworld.titan_spear.sigil.*`; the 30 effect lines `...sigil.fx.<element>_<ability>` are a literal key table, never
  concatenated.
- **Accessibility**: keyboard grid, narrated widgets, a distinct glyph and place per element.
- Closing sends `SigilCancel` (outside a rite; the screen is already closed during one); the server sends `SigilState(close)` on every
  session end.

### 5.4 The ritual at the altar (100 ticks, fixed)
The length is the owner's 5 s (Q5) and is **not** in config: `SigilRite.TICKS = 100`, `SigilRite.COMMIT = TICKS - 20` (80), phase
starts 0 / 12 / 40 / 80 as constants in `SigilRite`, shared by the server's commit and the client timeline (`SOCKET_START`'s
`ticks[0]` carries `TICKS`, so an old client and a new server cannot disagree silently). HeadlessCheck asserts `0 < 12 < 40 < COMMIT <
TICKS`, `COMMIT == TICKS - 20` and that the client timeline's commit beat equals the server's.
Centre `c` = the altar's top centre (`pos + (0.5, 1.0, 0.5)`), never the holder. Clients play a seeded timeline from `SOCKET_START` (the
holder's at once); the only other packet is `SOCKET_END` or `SOCKET_ABORT`. Everyone within 96 blocks of the altar sees it.

| Ticks | Phase | What happens |
|---|---|---|
| 0-12 | Call | `sigil_ring` (5-block decal) fades in on the ground round the altar (at its base, centred on it) in the element tint. **The circle lights the bound elements** (Q12 answered: yes): the ring has six glyph stations in `Rites.LANDS` order, turned with the altar's `facing` so each lines up with its cup; the bound stations light in their `Rites.color` from `SOCKET_START`'s `ids[1]` mask, drawn with `glyphs_32` (`FX_ADDITIVE`), and the incoming element's station pulses. The altar's cups light the same way (bound lit, incoming pulsing). `sigil_call` at the altar. No camera move. |
| 12-40 | Rise | The ghost spear lifts off the cradle to 1.8 blocks over the altar, spinning 4 degrees per tick, in a tinted `column` rising from the cradle; the element's motes orbit it. |
| 40-80 | Draw | The sigil sprite leaves the holder's chest along a 3-point `spiral_ribbon` into the ghost over the altar, shrinking, 12 motes trailing; the incoming cup throws a thin thread up to the ghost. `sigil_draw` at the altar. Holder: FOV -4 %, faint rumble (Q11 answered: own view, slight zoom, rumble). |
| 80 (`COMMIT`) | Bind (server commit) | `SOCKET_END`: `flash` at the ghost (white core, element rim), `shock_ring` from the altar out to 6 blocks, `sigil_bind` + `element_<kind>` at the altar; the new cup and its ring station stay lit; shake 0.1 holder, 0.05 for players within 24 of the altar. |
| 80-100 | Settle (client) | The ghost lowers back onto the cradle, the ring collapses in 10 ticks, 20 sparks drift up from the cups. Action bar "The spear carries Ice." Then the screen reopens (5.3). |

`ElementFx` tints one engine per element with the section 7 motes and decals. **The spear lies on the altar**: from session open to
close the occupant's held spear is not drawn (first person `RenderHandEvent`, third person `RenderPlayerEvent` on every client that sees
the altar's `occupant`), and the altar's renderer draws the ghost from that same stack on the cradle, so the ghost reads as the spear laid
down. The hiding is tied to the block entity's `occupant` only, on every client the holder's own included (5.1's client index): a
player's held spear is hidden exactly while a loaded altar on that client names him. It clears when the update packet says no occupant
(the server sends one on every change), when the block entity is removed or its chunk unloads on that client, or when the occupant
stops being tracked; the holder's client also clears on `SigilState(close)`. No timer: `SigilState` goes to the holder alone and is
not sent periodically, so a refresh timeout would show the hand and the ghost together on an idle screen or on onlookers' screens.
Option `sigilRiteCamera` (off by default, Q11 (b)): a slow orbit round the altar at 4 blocks instead of the own view. Advancement
`titan_spear_sealed`, no chat line (Q10 answered: (a)).

### 5.5 Breaks, and why a sigil is never lost or doubled
The sigil stays in the holder's inventory until the commit tick, and the ledger write and `shrink(1)` happen in that one tick (5.6). Every
break below is one `SOCKET_ABORT`: the circle shatters in reverse with `sigil_break` at the altar, nothing is consumed, a 40-tick gap.

| Mid-rite | Caught by | Result |
|---|---|---|
| Holder moves over `sigilRiteMaxMove` (1.5) from where he stood at Begin, leaves the ground, enters fluid, is hurt | rite tick | abort; the session goes on only if every 5.2 session guard still holds, else it ends |
| Walks away | the same 1.5 during the rite; `sigilAltarReach` (6) outside it | abort, then session end |
| Altar broken, replaced, pushed or blown up | `SigilAltarBlock.onRemove` -> `SigilAltars.removed(level, pos)` -> `SigilSessions.altarGone`; the rite tick also re-checks the block | abort and session end; the block drops only itself |
| Altar's chunk unloads or stops ticking | `SigilAltarBlockEntity.onChunkUnloaded` -> `altarGone`; the rite tick checks `level.isLoaded(pos)` and `level.shouldTickBlocksAt(pos)` (round 2, 8.2: loaded is not ticking) | abort and session end |
| Holder dies, logs out, changes dimension; server stops | the existing hooks; rites and sessions are never saved and the block entity saves no occupant | abort or dropped; after a load the altar is empty |
| The spear leaves the main hand, its token changes (remint, hand-over), an ability or the global lock | rite tick | abort |
| The sigil leaves the inventory | rite tick and the commit's re-find | abort |
| A second player right-clicks the altar | `SigilAltarBlock.useItemOn` | `altar_busy`; the rite does not notice |

The commit runs only on a tick where every guard holds, including "the altar is there, loaded and ticking, and its occupant is this
holder". The server thread is single: a break handled before the commit tick aborts it; one handled after finds the sigil already bound.
Never both, never neither. The altar holds no item and no spear data, so breaking it cannot drop, keep or copy either.

### 5.6 Network and server checks
Payloads next to `SetSpearAbility` (`WakingNet.java:70`, registered near `:341`): `SigilBegin` C2S (element 0-5); `SigilAssign` C2S
(element 0-5, ability -1..4, bump -1..5); `SigilCancel` C2S; `SigilState` S2C (mode open/refresh/close, socketed, assign, unlocked,
calmLeft, altar pos). There is no `SigilRequest`: opening is the block's use (5.2).

**Every handler** follows `TitanSpears.setAbility`'s list (`:509-538`) with one change: main-hand spear with the current token; not
hollow; the holder from W2's ledger copy behind the token, never `power.holder()` (`:523` passes an empty holder, and on 81fe33c
`powerOf` always returns one), and an empty or other holder is refused (`foreign`); copy not PENDING or LOST; a ledger copy exists (else `unbound`, e.g. creative stacks); not busy; `sigilsEnabled`; 4-tick gap;
bad values dropped. Begin and Assign need a live session with a matching token at an altar that is loaded and names this player as its
occupant, within `sigilAltarReach`. **`SigilBegin` also** needs: element 0-5 (else dropped as a bad value); element not socketed; the sigil in inventory or offhand; on ground;
calm; the two blocks above the altar free; no rite or hand-over (one `SpearRite` registry with W7). No sneak state is read anywhere.

**Commit (`SigilRite.COMMIT`, t80, one tick)**: drop the rite; re-run every guard, the altar's included; re-find the sigil; ledger `socket(el)` + `sigLog`
+ `saveNow`; `shrink(1)`; `server.getPlayerList().saveAll()` (rare, once per binding); `refreshState`; send `SOCKET_END` and
`SigilState`. A failed ledger write consumes nothing. Refusals `chat.wakingworld.titan_spear.sigil.<hollow|foreign|unbound|busy|
no_sigil|already_socketed|element_full|not_socketed|locked|restless|rite_active|disabled|too_far|altar_busy|altar_blocked|altar_gone>`;
the block's own lines `block.wakingworld.sigil_altar.<idle|busy>`.

`SpearFx` kinds: `SOCKET_START` 11 (`a` = the altar's top centre, `ids[0]` = element, `ids[1]` = socketed mask, `ticks[0]` = duration),
`SOCKET_END` 12, `ELEMENT_APPLY` 13 (section 7), `SOCKET_ABORT` 14 (never the ability `ABORT`, which the holder's motion prediction
reacts to). Who kneels at an altar travels in the block entity's update packet, not in `SpearFx`.

## 6. Data, ledger, migration and hand-over price

- **Element**: the six in bit order, `color()` from `Rites.color`, `sigilItem()` via `WakingItems.sigilFor`.
- **Ledger** (`TitanSpearLedger.Copy`, `:78-81`): `sigSocketed`, `sigAssign`, `sigLog` (last 16); NBT `SigMask`/`SigAssign`/`SigLog`,
  tolerant load then `sanitize`. `TitanSpears.setSigils` calls `saveNow` (as `setLevel`, `:549`).
- **Mirror**: synced component `titan_spear_sigils` (`WakingComponents.java:42`), written only by `refreshState` and `makeStack`
  (model `powerOf`, `:469`). Missing reads `NONE`: no migration.
- **Snapshots never carry sigils**: W2's writer strips the component, `makeStack` rewrites it from the ledger; remint and hand-over keep
  them.
- **The Sigil Altar holds no spear data** (5.1): no NBT key on disk; `occupant` lives only in the update packet. Sessions
  (`titanspear/sigil/SigilSessions`: player -> dimension, altar pos, token, rite) and the altar -> player index are server memory, never
  saved. Data files (all under `resources/data/`): `wakingworld/recipe/sigil_altar.json`,
  `wakingworld/advancement/recipes/sigil_altar.json`, `wakingworld/loot_table/blocks/sigil_altar.json`, the altar added to
  `minecraft/tags/block/mineable/pickaxe.json`, `needs_iron_tool.json`, `dragon_immune.json` and `wither_immune.json`.
- **Price** (Q13 answered: 0.20): `SpearPrice` gains `x (1 + sigilPriceStep x s)`, `s` = socketed count. Old signatures delegate with `s = 0`, so
  W7's 800 / 1,000 / 1,350 / 2,500 / 3,500 hold. New asserts: V/5 at I with 3 sigils 1,280 -> **1,300**; with 6 1,760 -> **1,750**;
  clamp 0-100,000. The hand-over screen shows six 16-px glyphs and "Sigils: N".
- **Config** (`[titan]`, `WakingConfig.java:207-236`, a ConfigCheck assert each): `sigilsEnabled` true (kill switch, keeps sockets);
  no rite length (fixed 100 ticks, 5.4); `sigilRiteMaxMove` 1.5 (0.5-4); `sigilAltarReach` 6 (3-16; opening uses min(5, reach), 5.2);
  `sigilCalmTicks` 100 (0-600);
  `sigilPriceStep` 0.20 (0-1);
  `spearElementPower` 1.0 (0-3, 0 = cosmetic); `spearElementPvpControlScale` 0.5 (0-1); `spearElementStrainScale` 1.0 (0-2);
  `spearDualCooldownSeconds` 2 (0-10); `spearElementHoldImmunitySeconds` 4 (0-20). In `ElementTable`, not config: the table of section
  3, the caps (40 / 60 %), Titan Strain x0.5 and its 20-tick gap, Grove caps. Client: `sigilScreenMotes`, `spearElementGlyphs` (true),
  `sigilRiteCamera` (false; the orbit round the altar); `spearScreenEffects`/`spearScreenDistortion` also switch off the rite's FOV,
  shake and screen motes. The rite never turns the player's view (Q11: own view, slight zoom, rumble).
- **Damage type**: `wakingworld:spear_element` with `death.attack.wakingworld.spear_element` and `.item`; in
  `data/minecraft/tags/damage_type/no_knockback.json`. `bypasses_cooldown.json` stays exactly `[void_shard]`.

## 7. Effects

- **Element layer** (`ElementHooks`, by W10): `resolve` reads the mask once at ability start; `amount` gives a hit's folded rider and
  pierce; `afterHit` applies statuses, splash and heals on landed hits only. `ElementStatuses`: Root and Chill as fixed-id transient
  modifiers, cleared on death, dimension change and logout.
- **Packets** (round-2 2.4, "at most two per use", unchanged): Chain and Slam carry their status targets in `CHAIN_END` /
  `SLAM_IMPACT`; Rift, Dash and Volley send at most one aggregated `ELEMENT_APPLY` (13) after the use's last hit, only if a status
  landed (`ids` = up to 5 targets, `ticks` = durations).
- **Seed tag**: `SpearFx.tag(seed, mask)` clears the top 6 bits of `seed`, then sets the mask; **every** `SpearFx` send goes through it
  (mask 0 without elements), and W10 routes the existing senders through it. W11 adds `SpearFx.elementsOf(seed)` reading to W8's
  renderer.
- **Shown** (Q9 answered: both, with the toggle): element as the outer rim of the violet core (two-tone for two); a `glyphs_8` glyph and
  rim tint over status targets; six inlay layers on the spear lit by `ItemColor`; `glyphs_16` and an inner arc on the wheel; `glyphs_8`
  on the hotbar.
- **At the altar** (`client/spear/SigilAltarRenderer`, a `BlockEntityRenderer` on W8's `SpearRenderTypes`): with an occupant, the ghost
  spear (that player's main-hand stack, item model, 1.0x, lying on the cradle along `facing`, vein pulse every 40 ticks) and the six
  cups: bound = `glow_soft` on the cup plus that element's `glyphs_16` glyph as a quad of about 4 px floating above the cup, turned with
  `facing`, in the element tint (`FX_ADDITIVE`); empty = dark. Carried but unbound = a faint flicker, **on the occupant's own client
  only** (other clients have his equipment, not his inventory; no inventory sync is added), so onlookers see bound cups and dark cups.
  Without an occupant the cups stay dark and the altar breathes like the shrine altars (a rune mote every few seconds,
  `AltarBlockEntity.clientTick`'s idle pattern at `:304`, with `WakingParticles` motes, never vanilla `ParticleTypes`; W11). If the
  occupant is not tracked on that client, a plain spear stack with dark cups stands in. The rite's ring, column, ribbon, flash and
  shock ring are centred on the altar (5.4).
- **Textures** (`tools/textures/sigil_fx.py`, `python -P`, fixed seeds, glyphs imported from W10a's `tools/textures/sigil_glyphs.py`):
  8-step ramp per element from void `#0B0612` to near white; world FX greyscale, tinted additively. Asserts: hue within 8 degrees of
  Rites; colours 25 delta E apart (Sea greener than Dash teal); glyph IoU below 0.6 (in `sigil_glyphs.py`); the 16 px glyphs equal
  `sigil_glyphs.py`'s raster at 16; sizes, frames, tiling, alpha.

  | File (`assets/wakingworld/textures/...`) | Size | Used for |
  |---|---|---|
  | `gui/sigil/frame`, `confirm` | 352x224, 160x64 | screen, bind panel |
  | `gui/sigil/socket`, `slot` (4 cells each) | 96x24, 72x18 | socket and slot states |
  | `gui/sigil/spear_plinth`, `thread` (V-tiling), `hold_bar` | 64x64, 4x16, 80x6 | screen |
  | `gui/sigil/glyphs_8`, `glyphs_16`, `glyphs_32` | 48x8, 96x16, 192x32 | status, hotbar; wheel, hand-over; screen |
  | `fx/spear/sigil/sigil_ring` | 256x256 | rite circle with six empty glyph stations in `Rites.LANDS` order (the glyphs are drawn on them from `glyphs_32`, 5.4) |
  | `fx/spear/sigil/spiral_ribbon` (U-tiling) | 64x16 | draw path, Sea arcs |
  | `fx/spear/sigil/motes` (rows: chip, crumb, grain + glint, flake, droplet + bubble, leaf; 4 frames) | 64x96 | all element motes |
  | `fx/spear/sigil/decals` (root, frost, crack, ripple, dust, vine) | 192x32 | ground and target decals |
  | `fx/spear/sigil/dust_sheet` (2 frames), `shatter_ring` | 64x32, 64x64 | Sand sheet, Shatter |
  | `block/sigil_altar_top`, `_side_n`, `_side_e`, `_side_s`, `_side_w`, `_base`, `_cup` (W10a, `tools/textures/sigilaltar.py`, 5.1) | 16x16 each | the altar's model |

  Glyphs grow from the chest-tattoo diamond (Stone cut hexagon, Earth rooted circle, Sand crowned diamond, Ice six-point shard, Sea
  spiral shell, Grove antler), defined once as vectors in `tools/textures/sigil_glyphs.py` (W10a); the altar's carved glyphs are the
  same six at 4 px on the side band, the cups carry none. Reused from W5: `flash`, `glow_soft`, `column`, `shock_ring`, `vignette_void`.
- **Sounds** (Q16 answered: his ElevenLabs plan) (`wakingworld:item.titan_spear.`): `sigil_open` (the spear laid on the altar),
  `sigil_hold` (the screen's hold, holder only), `sigil_call`, `sigil_draw`, `sigil_bind`, `sigil_break`, `element_<kind>` x6 (bind
  accent and combat stinger). 12 ids, the same count as before: the altar needs no new one (placing and breaking use the block's own
  `DEEPSLATE_BRICKS` sounds). Every rite sound plays at the altar. 12 sounds x 3 takes cost **about 60 credits (round 2: 61 for 37
  takes, about 1.65 a take)**. Round 2's own plan estimated about 100 credits for 20 files, and the earlier 3,600 may be the same work
  counted in ElevenLabs' per-generation credits rather than a mistake; before W11 the orchestrator checks the figure and its unit against
  the real round-2 usage and his ElevenLabs balance, and asks him with that number. Every sound needs the owner's ear.

## 8. Chunks

Common rules 12.1 hold. W10 creates `ElementHooks` and adds the one-line calls (`resolve`, `amount`, `afterHit`, `tag`) to whatever W3/W4
left; no committed round-2 brief changes. Order: W10a (the altar block), then W10 (server), then W11 (client). Every chunk from W10a on
adds the new probe `sigilaltar` to the green chain.
**Parallel running**: W10a may run beside W8 and W9: it touches only new `ritual/SigilAltar*` files plus append-only lines in
`WakingRitual`, `WakingItems`, `en_us.json`, `AlmanacScreen` and HeadlessCheck, and rebases on whatever of W8/W9 merged before its
verify. W10 waits for W9 (`dependsOn: [W10a, W9]`): W8 and W9 edit `WakingConfig` (client config), lang, `client/fx/*` and may add
`SpearFx` senders (W8's `/spearfx`), and W10 must route **every** `SpearFx` send through `tag`, so it starts on a base where all of
them exist; its done-when greps that no `SpearFx` send bypasses `tag`.

### W10a. The Sigil Altar block
```yaml
id: W10a, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W7]
builderReason: n/a (Sonnet); rigor normal: a block with no spear state and no saved data; the risky part (sessions) is W10's
weight: normal   # one block, its block entity with one transient field, model, seven textures, the shared glyph source and the altar generator, recipe, loot, a probe
```
- **Goal**: 5.1 without sessions. The block (`codec()`, `getRenderShape` MODEL, `requiresCorrectToolForDrops()`), its item (creative
  tab next to the shrine altar), the block entity (`occupant` transient through `showOccupant`, update packet only, the client
  occupant index of 5.1, the 20-tick self-heal against a stub that always says "no session"), blockstate with `facing`, model, item
  model, `sigil_glyphs.py`, `sigilaltar.py` and its seven PNGs, recipe, recipe advancement, loot table, tags, lang (name, tooltip,
  `block.wakingworld.sigil_altar.idle|busy`), an Almanac line beside the shrine altar's. `ritual/SigilAltars` holds the two server hooks
  the block calls, `use(...)` and `removed(level, pos)`, no-ops until W10 (the block answers `idle` to every click and, per 5.2, consumes
  every non-sneaking click on both sides so it never starts a throw). No idle motes (W11).
- **Files**: new `src/me/lovkar/wakingworld/ritual/{SigilAltarBlock,SigilAltarBlockEntity,SigilAltars}`; `WakingRitual`,
  `WakingItems` (tab), `resources/assets/wakingworld/blockstates/sigil_altar.json`,
  `resources/assets/wakingworld/models/block/sigil_altar.json`, `resources/assets/wakingworld/models/item/sigil_altar.json`,
  `resources/assets/wakingworld/textures/block/sigil_altar_{top,side_n,side_e,side_s,side_w,base,cup}.png`,
  `tools/textures/sigil_glyphs.py` (new, shared with W11), `tools/textures/sigilaltar.py`,
  `resources/data/wakingworld/recipe/sigil_altar.json`, `resources/data/wakingworld/advancement/recipes/sigil_altar.json`,
  `resources/data/wakingworld/loot_table/blocks/sigil_altar.json`,
  `resources/data/minecraft/tags/block/{mineable/pickaxe,needs_iron_tool,dragon_immune,wither_immune}.json`,
  `resources/assets/wakingworld/lang/en_us.json`, `client/gui/AlmanacScreen`, HeadlessCheck, `tools/sigilaltar/` (probe).
- **Tests**: `python -P tools/textures/sigil_glyphs.py` (glyph IoU below 0.6) and `python -P tools/textures/sigilaltar.py` pass their
  asserts (each glyph exactly once across the four side faces, none on the cup texture, layout table written) and write
  `tools/out/sigil_altar_sheet.png` and `tools/out/sigil_altar_layout.txt`; HeadlessCheck: the recipe names the six runes, the Void Sigil
  and two obsidian and every id exists; the recipe advancement unlocks `wakingworld:sigil_altar` on the Void Sigil or any rune; the loot
  table names only `wakingworld:sigil_altar`; the altar is in `dragon_immune` and `wither_immune`.
  New probe **`sigilaltar`**: a placed altar's `saveWithoutMetadata` has no key after `showOccupant(uuid)`, its update tag has
  `Occupant`, a save-and-load round trip has none; breaking it drops exactly one `sigil_altar` and nothing else; a hopper under it moves
  nothing and it is not a `Container`; a piston does not move it; its state is in `BlockTags.DRAGON_IMMUNE` and `WITHER_IMMUNE` and its
  render shape is MODEL; a non-sneaking click with a spear stack, with another item and with an empty main hand each returns a
  consuming result and leaves the stack's `readyAt` and use state untouched.
- **Done when**: `build-ww.ps1` succeeds; `test-ww.ps1` prints `TESTS PASSED: 2 of 2`; `run-rigtest.ps1 -Name <probe> -TimeoutSec 540`
  prints `RIGTEST PASS: <probe>` for `titanspear`, `spearguard`, `spearthrow`, `spearabilities`, `spearbound`, `spearskills`, `spearrite`,
  `sigilaltar`; the client-import grep prints nothing; look check in a "... TEST" world (the rig is a dedicated server and cannot see the
  client's answer, so these are in-game): a right-click on the altar with the spear in the main hand, and with the spear in the
  off-hand and an empty main hand, gives no wind-up and no throw; a sneak + right-click on the altar throws as normal; crafted from the
  recipe book (unlocked by picking up a rune), placed in the four facings, broken with an iron pickaxe, one screenshot by day and one at
  night; the textures stay `draft` until the owner's look review.
- **Out of scope**: sessions, the rite, the ghost spear, lit cups and glyphs, idle motes (W10, W11).

### W10. Sigils and elements, server
```yaml
id: W10, builderModel: sonnet, rigor: high, visible: false, dependsOn: [W10a, W9]
builderReason: Sonnet builds on W2/W7 primitives (socket a bit, consume one item at one commit tick), unlike W2 which made them; rigor high: a sigil is consumed and the ledger is truth (dup-and-loss class)
reviewModel: opus   # required: an Opus review of SigilSessions, SigilRite, the commit and every handler before merge (round 2 put its dup-and-loss chunk W2 on Opus)
weight: heavy   # ledger, component, four payloads, altar sessions, rite state machine, riders folded into every ability, statuses, price, a probe
```
- **Goal**: everything server-side in sections 2-7, sessions bound to a Sigil Altar (5.2, 5.5, 5.6) included; `SigilState` and `SpearFx`
  go out with nothing drawing them (no-op `ClientHooks`).
- **Files**: new `titanspear/sigil/{Element,ElementTable,SpearSigils,SigilRite,SigilSessions,ElementHooks,ElementStatuses}`;
  `ritual/SigilAltars` (the hooks filled), `ritual/SigilAltarBlockEntity` (self-heal on `SigilSessions`, `onChunkUnloaded`);
  `TitanSpearLedger`, `TitanSpears`, `entity/ThrownTitanSpear`, `skill/*`, `SpearFx`, `SpearPrice`, `SpearDamage`, `SpearRite`,
  `WakingComponents`, `WakingNet` (with a test seam `static List<SpearFx> sentForTest`, like `playersForTest`), `ClientHooks`,
  `WakingConfig`, `data/wakingworld/damage_type/spear_element.json`, `data/minecraft/tags/damage_type/no_knockback.json`, advancement,
  `en_us.json`, HeadlessCheck, ConfigCheck, `tools/spearsigils/`; `tools/spearabilities/SpearAbilities.java` only if the round-2
  `void_shard` decision (section 11) changes the tag.
- **Tests**: HeadlessCheck: `Element` mapping and colours; `SpearSigils` rules incl. bump swaps and `sanitize(unlocked)`; 10,000 seeded
  random sequences keep every invariant; codec round trips; the rider rule (per element at most 40 % of `H`, pair at most 60 %, splash at
  most 40 % of its source hit, at most 2 Chill per cast, no Shatter of the cast's own freeze), Strain at most 30 % of `h`; dual cooldown
  and immunity arithmetic; price s-term; kinds 11-14 under 100 bytes; `tag` with mask 0 on a random seed decodes to 0 and keeps the low
  58 bits; the `SigilRite` phase constants (5.4: `COMMIT == TICKS - 20`, phases in order, the client timeline's commit beat equal).
- **Probe `spearsigils`** (players through `playersForTest`; sessions and rites tick from the server tick; each FakePlayer gets
  `setOnGround(true)` before Begin, which reads `onGround()`): missing component reads `NONE`; every Begin refusal leaves the inventory
  unchanged; Begin on a PENDING or LOST copy, on an unbound stack and from a copy whose ledger holder is empty refused; `SigilBegin` with
  element -1 or 6 refused; **at the altar**: the holder's click opens a session and sets `occupant`, a non-holder's click and a click
  from 6 blocks are refused, with `sigilAltarReach` set to 3 a click from 4 blocks is refused and one from 2.5 opens, a second holder
  at an occupied altar gets `altar_busy` with both inventories and the first session unchanged, opening at altar B closes the session
  at altar A and clears A's `occupant`, a FakePlayer teleported 7 blocks away ends the session on the next server tick, removing the
  FakePlayer from the seam (logout) mid-session clears `occupant`, a solid block over the altar refuses Begin with `altar_blocked`,
  `SigilAssign` with no altar session is refused;
  **mid-rite at t40**: breaking the altar, `SigilAltars.removed`, `onChunkUnloaded` and a removed block entity each give exactly 1
  `SOCKET_ABORT` with count and ledger unchanged and the session gone (the break drops one `sigil_altar` and nothing else); a rite whose altar is removed at
  t79 never commits at t80; after a full rite the altar's saved NBT is still empty; a full rite drops the count by 1,
  sets the bit, mirrors, survives a ledger reload, `sentForTest` holds exactly 2; each break (incl. death and remint mid-rite) leaves
  count and ledger unchanged with exactly 1 `SOCKET_ABORT`; server stop mid-rite drops the rite; two Begins in one tick start one rite;
  `SigilAssign` with no session, from a non-holder holding the spear, after a hand-over with the old session, and crafted (element 6,
  ability 5, bump 7) are refused; 2+2+2 layout, a third refused, a move; op `level` lowered drops now-locked assignments; remint,
  hand-over and snapshot keep the sigils, the snapshot never holds the component; on an armourless dummy a `LivingDamageEvent.Post` spy
  sees Rift + Stone's hit at exactly `1.3 h` (Cracked set after it) and the burst at `1.3 x 1.12`; on an armoured dummy the Stone share
  is unreduced; `invulnerableTime` and `lastHurt` after an element hit equal those without elements; a boss's velocity is unchanged by
  Strain; `SpearFx` per use at most 2; nothing applies unassigned, in `spear_safe`, with `hurt` false or disabled; Grove regen reaches a
  team mate, never an enemy player or a `PULL` target; no status on a colossus part; the Titan floor holds a 10,000 hit with Stone + Ice;
  Chill and Root clear on death and logout.
- **Done when**: `build-ww.ps1` succeeds; `test-ww.ps1` prints `TESTS PASSED: 2 of 2`; `run-rigtest.ps1 -Name <probe> -TimeoutSec 540`
  prints `RIGTEST PASS: <probe>` for `titanspear`, `spearguard`, `spearthrow`, `spearabilities`, `spearbound`, `spearskills`, `spearrite`,
  `sigilaltar`, `spearsigils`; the client-import grep prints nothing; `grep -rE "isShiftKeyDown|isCrouching"` over `titanspear/sigil/`
  prints nothing; every `SpearFx` send in `src/` goes through `SpearFx.tag` (grep); `power.holder()` appears nowhere in
  `titanspear/sigil/` (grep); the Opus review of the sigil code has no open blocking finding.
- **Out of scope**: screen, textures, sounds, world FX, ghost, lit cups, inlays (W11); un-socketing (never); the key (dropped if Q18 is
  (a); with (b) W10 adds `SigilRequest` back, so Q18 is answered before W10 starts).

### W11. Sigil screen, ritual and element effects
```yaml
id: W11, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W9, W10]
weight: heavy   # a new screen, ~16 textures, 12 sounds, the altar's renderer, a world ritual and combat tints, all client-only on W8's engine
```
- **Goal and files**: everything client-side: new `client/spear/{SigilScreen,SigilRiteFx,ElementFx,SigilAltarRenderer}`;
  `WakingWorldClient` (the renderer's registration), the hand and held-item hiding for an altar's occupant tied to the block entity's
  client occupant index (5.4), the ring's six glyph stations (5.4), the floating cup glyphs (7), the altar's idle motes
  (`SigilAltarBlockEntity` client ticker with `WakingParticles`, the `AltarBlockEntity:304` pattern), `SpearFxClient` (`elementsOf`),
  `SpearWheelScreen`, `SpearDecorator`, `HandoverScreen`, item models (inlays on W9's model), `sigil_fx.py` (importing
  `sigil_glyphs.py`), `titan_spear.py`, PNGs, OGGs, `WakingSounds`, `sounds.json`, lang, client config. `SpearKeys` gains nothing (Q18
  (a)); with Q18 (b) it gets the key and W10 the `SigilRequest` payload back.
- **Done when**: `python -P tools/textures/sigil_fx.py` passes and writes the preview sheet; `sounds.json` parses and every OGG exists;
  a grep for `ParticleTypes.` in `client/spear/Sigil*`, `ElementFx` and `ritual/SigilAltar*` prints nothing; `build-ww.ps1` succeeds;
  `test-ww.ps1` prints `TESTS PASSED: 2 of 2`; `run-rigtest.ps1 -Name <probe> -TimeoutSec 540` prints `RIGTEST PASS: <probe>` for all
  nine probes of W10; the client-import grep prints nothing; look check in a "... TEST" world: the screen empty, with two bound and with
  a refusal; the spear laid on the altar (hand empty in first and third person, ghost and lit cups seen by a second player, and still
  hidden on the second player's screen after 10 s of an idle open screen); a full rite at the altar seen by the second player for two
  colours, with the ring stations lit for the two bound elements and the incoming one pulsing; the second player refused at the busy
  altar; the altar broken mid-rite (the ring shatters, the sigil stays, the hand shows the spear again at once on both screens); the
  idle altar's motes; Rift with two elements; then the owner's look and sound review, assets `draft` until approved.

## 9. Budget (share of the week, estimates by kind as in plan 12.2)

| Chunk | Model | Rigor | Weight | Clean |
|---|---|---|---|---|
| W10a | Sonnet | normal | normal | 0.4 % |
| W10 | Sonnet, Opus review | high | heavy | 1.9 % + 0.3 % review |
| W11 | Sonnet | normal | heavy | 0.9 % |

Clean **about 3.5 %** (the altar review added the Opus review of W10, +0.3, and the ring stations, floating cup glyphs and idle motes
in W11, +0.1); with one fix round on W10 (+2.0), W11 (+0.4) and W10a (+0.2) **about 6.1 %**; orchestration and in-game checks 0.5-1 %:
**about 4.0-7.1 %**, rescaled by the W1 factor as plan 12.2 says. The altar adds about 0.6 % clean (W10a 0.4, altar sessions and their
probe lines in W10 +0.1, the renderer and the hiding in W11 +0.1; the dropped sneak path and key give a little back), with its fix
round about 0.8 %, the figure Q2 (b) named. The shared meter read 32 % on 17 Dec (reset 23 Dec); caps count only this work's own use.
**Cap** (Q15 answered): the owner set the spear lane's cap at **22 % of the week, own usage**, and it covers this addendum; no
separate cap.
**Measured before W10a (18 Dec 2026, own usage):** the sigil planning and altar review cost 0.90 % (0.50 + 0.40); round 2 W1-W9 with
its planning cost about 12.9 % in workflows, about 15 % with orchestration, so about 10 % of the 25 % cap is left for W10a, W10 and W11.
**Combined lane forecast** (own usage): round 2 forecast itself at about 16-17 % including its planning (PLAN-TITAN-SPEAR-2 12.2);
this addendum adds 4.0-7.1 % plus its own planning and review rounds (about 1 %; the orchestrator writes its measured figure here
before W10a). Together **about 21-25 %, midpoint about 23 %**: the midpoint is already over the 22 % cap and the 20 % ask threshold
before W10a starts, so waiting for a re-forecast after W10a is too late. Therefore:
1. **Ask the owner now** (Q20, with Q18 in the same message): propose a lane cap of **25 %**.
2. **Re-forecast before W10a** from the real W1-W7 meter movement (plan 12.2's factor), not after it.
3. **Until he answers, build within 22 %** with these cuts, in order: round 2's cut list items 1-3 (afterimages, the ripple shader,
   model Awakening variants; about -1.5 %, plan 12.2) and this addendum's cut list below (about -0.3 %). That brings the midpoint to
   about 21 %; the upper end (about 23 %) still passes 22 %, so his answer is needed before the lane reaches 20 % own usage.
4. Read own usage before each chunk as before; near the cap keep work running with the cuts and ask early (his standing rule: ask,
   do not stop).
Sounds are not week share: his ElevenLabs plan, about 60 credits (round 2: 61 for 37 takes; section 7, checked before W11). Cut first:
status glyphs, combat decals, spear inlays, screen motes and thread animation, the altar's idle motes. Never cut: ledger, guards,
consume-at-commit, the altar's break and unload aborts, the ghost on the altar, the ring and its lit stations, rise, draw and flash.

## 10. Owner questions

Q1-Q16 were answered on 17 Dec 2026 (section 13, binding). Q17-Q20 are new: Q18 and Q20 go to him now and are answered before W10;
Q17 and Q19 use their recommendation until he answers.

1. **Void Sigil**: (a) not an element; (b) a seventh. **Answered (a)**: no colossus, it is the Titan altar's ingredient.
2. **Opening**: (a) sneak + use on a block, plus an unbound key; (b) a Sigil Altar block (+0.8 %); (c) a wheel button.
   **Answered (b), the Sigil Altar** (section 5).
3. **Moving an element**: (a) free any time; (b) free when calm (5 s after damage or an ability); (c) both abilities start 10 s
   cooldown; (d) an Ink fee. **Answered (b)**; where it happens is Q18.
4. **Two elements on one ability**: (a) no cost; (b) numbers x0.85; (c) +2 s cooldown. **Answered (c)**.
5. **Ritual**: (a) 5 s with a 1 s hold; (b) 8 s; (c) instant. **Answered (a)**.
6. **Locked ability**: (a) no element; (b) it waits. **Answered (a)**. At Awakening I only 4 of 6 fit; the rest idle until II.
7. **Against players**: (a) full root and freeze; (b) soft; (c) damage only. **Answered (b)**.
8. **Bosses**: (a) statuses at half duration; (b) Strain only. **Answered (b)**: bosses, colossi and the Titan take Strain only.
9. **Shows elements**: inlays and status glyphs (toggle). **Answered: both**, with the toggle.
10. **Announcement**: (a) advancement only; (b) a server line at six; (c) a line per binding. **Answered (a)**.
11. **Camera**: (a) own view, FOV pull, rumble; (b) a cinematic orbit. **Answered (a)**: own view, slight zoom and rumble; the orbit
    (now round the altar) as an off-by-default option. The view is never turned toward the altar (an earlier draft eased it; dropped
    as beyond his answer).
12. **Circle lights bound elements**: **Answered: yes**: the ritual circle's six glyph stations light the bound elements (5.4), and the
    altar's cups light with them.
13. **Price per sigil**: 0.15, 0.20, 0.30. **Answered 0.20** (six = 2.2x).
14. **Grove ally Regeneration** (team mates, PvP-off players, pets): (a) holder only; (b) plus allies on Rift and Slam.
    **Answered (b)**.
15. **Budget**: (a) own 6 % cap, start when W7 merges; (b) wait for the 23 Dec reset. **Answered (a), superseded**: the spear lane's cap
    is now 22 % of the week (own usage) and covers this addendum (section 9).
16. **Sounds**: (a) his ElevenLabs plan as in round 2; (b) own synthesis and remixes. **Answered (a)**: 12 sounds x 3 takes, **about
    60 credits (round 2: 61 for 37 takes)**; the unit and the earlier 3,600 figure are checked against round 2's real usage and his
    balance before W11 (section 7).
17. **Sigil Altar recipe** (new): (a) the six runes round a Void Sigil over two obsidian (5.1); (b) the six runes round crying obsidian
    over two obsidian (no reliquary trip); (c) not craftable: only the Titan's great altar in the End arena works as one (no new block
    to craft; every binding is a trip to the End). **(a)**: whoever won the spear from the Titan has seen vaults and reliquaries, it
    echoes the Titan Key, and the sigils stay the real price. Weigh against (b): a holder who got the spear by hand-over (W7) may never
    have opened a vault or a reliquary; and each reliquary holds one Void Sigil while every Titan summon consumes one (`Rites.java:83`,
    `titanNeedsSigil`), so on a shared server each altar takes a reliquary that a Titan fight could have used.
18. **Moving elements later** (new, **asked now, answered before W10**: (b) puts `SigilRequest` back into W10): (a) only at an altar,
    free when calm, no ritual; (b) anywhere through the unbound key, binding only at the altar (+0.1 %). **(a)**: one place and one
    session type, so the altar matters and the code has one path; the wheel and the tooltip still show what is bound anywhere. His
    'free when calm' answer stands either way.
19. **Whose altar** (new): (a) any holder may use any altar, claim mods guard it like any block; (b) only the player who placed it (the
    block entity would save the placer). **(a)**: the block entity stays free of saved data and a shared base altar works for
    friends; (b) is the fix if kneeling at someone else's altar turns into griefing.
20. **Spear lane cap** (new, **asked now** with Q18): the combined forecast is about 21-25 % of the week (own usage, section 9), over
    the 22 % cap. (a) raise the lane cap to 25 %; (b) keep 22 % and cut round 2's items 1-3 (afterimages, ripple shader, model
    Awakening variants) and this addendum's cut list, with W11's polish at risk if W10 needs a second fix round; (c) keep 22 % and move
    W11 after the 23 Dec reset. **(a)**: it keeps the look he asked for (cool effects, the ritual) and the never-cut list intact; until
    he answers the build follows (b).

## 11. Risks and defaults

| Risk | Default |
|---|---|
| Crash between the ledger `saveNow` and `saveAll` at commit | Window of milliseconds; at most one sigil duplicated, never lost; `sigLog` shows it. Accepted. |
| Riders weakening hurt-immunity or knocking bosses | Folded into the ability's one `hurt`; `spear_element` not cooldown-bypassing, no knockback; probe. |
| **Round 2, `void_shard`** (for the round-2 owner) | Its `bypasses_cooldown` tag resets `lastHurt` to the shard's 4, weakening a boss's immunity for the team. Recommend: save and restore `invulnerableTime` and `lastHurt` around each shard `hurt`; a W3 probe line. |
| Status modifiers stuck | Fixed ids, cleared on death, dimension, logout, expiry; probe. |
| Altar broken, pushed, blown up, unloaded or left unticked mid-rite | `onRemove` and `onChunkUnloaded` hooks plus a per-tick `isLoaded` / `shouldTickBlocksAt` check; abort, nothing consumed; the commit re-checks the altar; probe lines in `spearsigils`. |
| A sigil lost or doubled through the altar | Impossible by design: the altar holds no item and no spear data, the sigil stays in the inventory until the one-tick commit. Only the crash window above remains. |
| `occupant` left set after a crash or reload | Never saved; a 20-tick self-heal clears it without a live session; probe `sigilaltar`. |
| The held spear stays hidden on a client, or shows in the hand and on the altar at once | Hiding tied only to the block entity's `occupant` on every client (5.1 client index): cleared by the update packet with no occupant (sent on every change), by the block entity's removal or chunk unload, by the occupant leaving tracking, and on the holder's client by `SigilState(close)`; no timer, so onlookers never time out mid-session; W11 look check. |
| A claim or protection mod cancels the click on an altar | Nothing opens and nothing changes; the holder uses his own altar. Accepted. |
| Someone kneels at a shared altar to block it | Only a holder can occupy it; the session ends at 6 blocks, on damage or on closing. Q19 (b) is the fix if it happens. |
| A click on an altar starting a throw or wind-up | The block consumes every non-sneaking main-hand click on both sides (spear, other item or empty), so neither hand reaches an item `use`; probe `sigilaltar` checks the server's answer, W10a's in-game check the client (main hand, off-hand with an empty main hand, and sneak + click still throwing). |
| The Ender Dragon or the Wither removing an altar in the End | In `dragon_immune` and `wither_immune`; blast resistance 1,200; probe `sigilaltar`. |
| Look and sound unverifiable by me | Owner review; assets, the altar's textures included, stay `draft`. |

## 12. Review notes

All 32 findings hold against titan-spear and are applied; none rejected. Adapted: **1** riders folded into the ability's one `hurt`
(Stone via the armour hook), so no rider resets immunity; `void_shard` raised in section 11. **2** `spear_element` in `no_knockback`;
`spear_break` dropped, Stone has no own `hurt`. **4** `bypasses_cooldown` stays `[void_shard]`, so the W1 check holds. **8** Shatter
lowered to 30 % and the Slam band to 2.8 to fit the caps. **10** no amendment of 2.4: Chain and Slam use their second packet, the rest
one aggregated `ELEMENT_APPLY`. **16** `saveAll` at commit. As asked: 3 `openedBy`; 5 Volley `h` 4; 6 Chill stacks; 7 one rule; 9, 12,
13 probe and seam; 11 tag; 14 allies; 15 files and grep; 17-27 as listed; 28 W10 owns `ElementHooks`; 29 Q6 note; 30 meter; 31 Q16;
32 ranges and `ElementTable`.

**Altar review** (18 findings on the Sigil Altar sections, checked against titan-spear 81fe33c; 15 applied as asked, 3 (4, 10, 12)
applied with a changed premise or remedy, none rejected):
1. Applied. The ring has six glyph stations in `Rites.LANDS` order, turned with `facing`, lit from `ids[1]` with `glyphs_32`
   (`FX_ADDITIVE`), the incoming one pulsing; the cups stay; Q12, the 7 table and W11's look check updated.
2. Applied. About 60 credits (61 for 37 takes) in sections 7, 9 and Q16; section 13's number marked as the orchestrator's arithmetic;
   unit and balance checked before W11 (round 2's own plan said about 100 for 20 files).
3. Applied. Section 9 states the combined forecast (about 21-25 %), re-forecasts before W10a, asks now with a proposed 25 % cap (new
   Q20) and names the cuts that keep the midpoint under 22 %.
4. Applied, remedy widened. The hiding is tied to the block entity's `occupant` on every client, the holder's own included, with no
   timer at all: `SigilState` is not sent periodically either, so the suggested 40-tick fallback for the holder would also show the hand
   during an idle open screen. A client occupant index (5.1) is cleared by the update packet, `setRemoved` and chunk unload.
5. Applied. 5.2 consumes every non-sneaking main-hand click (empty and other items included) on both sides; W10a's in-game check covers
   main hand, off-hand with an empty main hand, and sneak + click throwing; the probe covers the server answer for all three stacks.
6. Applied (the second remedy). `sigilRiteTicks` dropped: the rite is the owner's fixed 5 s, `SigilRite.TICKS` 100 and `COMMIT =
   TICKS - 20`, shared constants for server and client; HeadlessCheck asserts the phase order and the commit beat.
7. Applied. W10a creates `tools/textures/sigil_glyphs.py` (vector shapes, IoU assert) imported by `sigilaltar.py` and W11's
   `sigil_fx.py`; cups carry no glyph; the six unlit glyphs sit on four side textures (2+2+1+1 by land angle, layout table written);
   the lit glyph is a floating ~4 px `glyphs_16` quad above each cup turned with `facing`; asserts updated.
8. Applied. W10a may run beside W8/W9 (new files and append-only lines, rebase before verify); W10 `dependsOn: [W10a, W9]` so every
   `SpearFx` sender exists when it routes them through `tag`, with a grep in its done-when.
9. Applied. The carried-cup flicker is drawn on the occupant's own client only; no inventory sync.
10. Applied with a corrected premise: on 81fe33c `power.holder()` comes from `powerOf`, which reads the ledger copy, not the stack
    mirror, but it is always empty there and `:523` lets an empty holder pass. 5.6 now names W2's ledger holder, refuses an empty one,
    and W10 greps that `power.holder()` is unused in `titanspear/sigil/`.
11. Applied. `resources/data/wakingworld/advancement/recipes/sigil_altar.json` (the `titan_key.json` pattern; Void Sigil or any rune);
    asset and data paths written in full in W10a.
12. Applied, reason adjusted for the Wither: the Dragon's clearing does remove blocks without drops, so `dragon_immune` is needed; the
    Wither's own breaking uses `destroyBlock(pos, true)` and drops, and its skull explosion (radius 1) passes `survives_explosion`, so
    `wither_immune` is kept for standing through a Wither fight rather than to avoid a loss. `requiresCorrectToolForDrops()`, `codec()`
    and `getRenderShape` MODEL added (`AltarBlock:39-46`).
13. Applied. Both points (hand-over holders, reliquaries shared with Titan summons, `Rites.java:83`) are in 5.1 and Q17.
14. Applied. The view ease is dropped; no camera move beyond the owner's zoom and rumble; config line and cut list cleaned.
15. Applied. Sessions and the rite tick from the server tick and find players through the `playersForTest` seam (5.2); the probe sets
    `setOnGround(true)` before Begin; new lines for element -1/6, logout by seam removal, and `sigilAltarReach` 3 with opening at
    min(5, reach); `showOccupant` named as the test seam in 5.1.
16. Applied. W11 owns the idle motes (`WakingParticles`, `AltarBlockEntity:304` pattern); its `ParticleTypes.` grep covers
    `ritual/SigilAltar*`; W10a's out-of-scope says so.
17. Applied (the second option): W10 stays Sonnet with a required Opus review before merge in its yaml (`reviewModel: opus`), +0.3 %
    in section 9.
18. Applied. Q18 is asked now with Q20 and answered before W10 starts.


## 13 Owner answers (17 Dec 2026)

- **How the screen opens: (b) a Sigil Altar block.** The owner chose the altar over sneak + use. Section 5 and the chunks must be reworked for it (see the revision below).
- **Moving an element: (b) free when calm** (5 s after damage or an ability).
- **The six elements and the element x ability table: accepted as written**; numbers are tuned in the in-game test.
- **All other recommendations accepted:** 1 (a) the Void Sigil is not an element; 4 (c) two elements on one ability add 2 s cooldown; 5 (a) 1 s hold, then a 5 s ritual; 6 (a) a locked ability takes no element; 7 (b) soft versions against players; 8 (b) bosses, colossi and the Titan take Strain only; 9 both, inlays on the spear and glyphs over targets with a toggle; 10 (a) only the advancement; 11 (a) own view with a slight zoom and rumble, the orbit as an off-by-default option; 12 yes, the circle lights the bound elements; 13 0.20 per sigil; 14 (b) Grove heals allies on Rift Throw and Sky Slam; 15 the spear lane cap is now 22 % of the week (own usage) and covers this; 16 (a) his ElevenLabs plan. Correction: round 2 made 37 takes for 61 credits, so 12 sounds x 3 takes cost about 30-40 credits, not 3,600. *(Note, altar review: the "30-40" is the orchestrator's estimate, not the owner's words, and the arithmetic gives about 60 (61 / 37 x 36); sections 7, 9 and Q16 use about 60 and check the unit before W11.)*
- **Round-2 hand-off (for W3, not this addendum):** `void_shard` in `bypasses_cooldown` lowers `lastHurt` and resets `invulnerableTime` on each shard hit. W3 saves and restores both around each shard `hurt` and adds a probe line that they are unchanged.

- **Altar answers (17 Dec 2026, afternoon):** Q17 (a) the recipe of six runes round a Void Sigil on obsidian; Q18 (a) elements are moved only at an altar, free when calm, no ritual; Q19 (a) any spear holder may use any altar; Q20 (a) the spear lane cap is raised to 25 % of the week (own usage), so nothing is cut. The sound estimate is about 60 ElevenLabs credits.
