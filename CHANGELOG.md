# Changelog

All notable changes to The Waking World. The format follows [Keep a Changelog](https://keepachangelog.com/);
versions follow [Semantic Versioning](https://semver.org/) with `-beta.N` pre-releases.

## [Unreleased]

### Added
- **The Titan's Void Spear.** The player who did the most damage to the Titan now wins a void-blade
  spear: it reaches further than a sword (4.5 blocks), hits for 10 at speed 1.2 and sweeps the mobs
  next to its target for 6 with violet sparks. Hold right-click and let go to throw it: where it lands
  a void rift pulls hostile mobs in for two and a half seconds and bursts (14 at the centre, half at the
  edge of its 5 blocks; colossi, the Wither and the Dragon are burst but not pulled), then the spear
  flies back to the slot it left on an arc, with an echo. A throw has a cooldown (`spearCooldown`, 8 s).
  It has its own model in hand and in flight, its own sounds, and it cannot burn, despawn or wear out;
  one that falls into the void is set back on the island it fell from.
  Sharpness, Smite, Bane of Arthropods, Fire Aspect, Looting and Knockback work on it.
- **At most five on a dedicated server, each one numbered.** Copies are numbered I/5 to V/5 and engraved
  with the winner's name; one per player. When the top player already has one it passes down to the next
  player who did at least a tenth of the damage. After the fifth, chat says all are claimed and the Titan
  gives no more; a lost copy does not give its number back. In singleplayer and on a LAN world every win
  gives one, with no limit (a copy won there is hollow on a limited server). Each copy is kept in the
  world's own ledger, with a token that is drawn anew on every move, so clones and crash duplicates turn
  hollow and only one stack per number works.
- **A claim ceremony.** About twenty-four seconds after the Titan falls, as the pillar of light rises, a column
  of void falls on the winner, a violet ring and embers spread at their feet, and the claim sound plays;
  everyone is told in chat who claimed which copy.
- **A new advancement, "One of Five"**, under *Titan of the End*: win the Titan's Void Spear.
- **Operator commands** `/wakingworld titanspear count`, `list` (number, owner, state, last seen holder, a
  `!` for a copy seen in two places, the place and time of a lost one) and `reissue [free] <n> [player]`,
  which makes a fresh stack of the same number with a new token and hollows the old ones. Permission 2.
- **Seven new `[titan]` config keys:** `spear`, `spearMaxCopies`, `spearLimitOn`, `spearPassDown`,
  `spearMinShare`, `spearCooldown` and `spearRiftHitsPlayers`.
- **The spear's ability frame.** Five abilities (Rift Throw, Void Dash, Shard Volley, Void Chain, Sky Slam) with an
  Awakening level (I-IV) that unlocks them in that order. Each ability has its own cooldown and every use adds a 10-tick lock; both
  are kept on the spear itself and follow it through a throw, a drop and a catch. Operators can set a copy's level
  and pick an ability with `/wakingworld titanspear level [free] <n> <level>` and `ability <i>`. New `[titan]` keys:
  `spearDashCooldown`, `spearVolleyCooldown`, `spearChainCooldown`, `spearSlamCooldown`, `spearPvpScale`,
  `spearRecallDistance`, `spearPriceBase` and `spearTransferCooldown`; new client keys `spearScreenEffects`,
  `spearScreenDistortion` and `spearSneakScroll`. The entity tag `wakingworld:spear_safe` (empty) lists entities no
  spear ability may touch, and the spear is listed in `lovkar_hub:unsellable` for a hub that honours it.
- **Awakening.** Every copy has an Awakening level (I-IV). The holder's next Titan wins after the first do not give a new copy:
  they wake his spear one level, about twenty-four seconds after the Titan falls (a column of void, a title for him and a
  line for everyone in chat). Awakening II unlocks Shard Volley, III Void Chain and IV Sky Slam. A holder at IV takes no
  more and passes the win on; the number count and the cap of five do not move, and awakenings go on after all five are
  claimed. In singleplayer and on a LAN world the top player's lowest free copy below IV wakes, or he gets a new one at I.
  The tooltip shows `Copy II/5 - Awakening III`, who it is bound to and what comes next.
- **A spear only its holder can take.** A copy is now bound to its holder. Dropped, it is not an item on the ground: it
  lies planted where it fell, and only its holder picks it up (after two seconds when he threw it away himself, or at once
  with a right-click). Hoppers, minecarts, mobs, other players, explosions and pistons leave it alone, and capture and
  teleport magic of other mods skips it (`c:capturing_not_supported`, `c:teleporting_not_supported`, Ars Nouveau's bubble
  and rewind blacklists). Left behind more than `spearRecallDistance` blocks away for five seconds, it flies home to him
  (straight into his inventory beyond 96 blocks or in another dimension, or when its chunk is unloaded). His death sends
  it back to him after the respawn, with its enchantments and name; it never drops, so no grave, killer or mob gets it.
  In anyone else's inventory it slips back to him. Chests, item frames and the ender chest keep it, and with keepInventory
  on a death leaves it where it was.
- **More operator commands:** `/wakingworld titanspear history [free] <n>` (claim, Awakening, holder and the last 16
  hand-overs) and `awaken [free] <n>` (one Awakening level, landing when the holder is here); `list` shows each copy's
  Awakening, its holder, levels on their way and where a spear lies.
- **Void Dash and Shard Volley.** Select them with the spear's ability and hold right-click, as for the throw. *Void Dash*
  (Awakening I, 6 s): hold 6 ticks and let go to lunge up to 8 blocks along your look (the pitch is held within 30 degrees);
  a wall stops it, a step does not. Every hostile mob within a block of the path takes 8 as you pass and is pushed aside;
  at the end of a second the rift you left behind snaps shut for 4 within 2.5 blocks of where you started, and no fall
  damage hurts you for 1.3 seconds. *Shard Volley* (Awakening II, 7 s): hold 8 ticks and let go to loose five shards in three
  waves at up to five mobs in front of you (20 blocks, 60 degrees, in sight, nearest first), 4 each and at most three to
  one; with nothing to aim at they fizzle after 16 blocks and the cooldown is spent anyway. Shards land through a mob's
  hurt-immunity and leave that immunity as it was. Neither moves or hurts villagers, golems, pets, the kingdom's people or
  anything in `wakingworld:spear_safe`; a colossus is hurt through its main body only, never a core, and is not moved.
  Your own client does the moving (the server never sets your velocity) and the server runs the same clock for the
  hits; a refused dash tells your client to stop. Refused while riding or gliding, and with a wall right in front.
- **Void Chain and Sky Slam.** *Void Chain* (Awakening III, 8 s): hold 6 ticks and let go to throw a chain 20 blocks along
  your look; it flies 2.5 blocks a tick, passes through villagers, golems, pets and the rest the spear never hits, and does
  what it meets. A mob of up to 60 health takes 4 and is pulled to two blocks before you (a player at half strength and at
  most three blocks), then slowed. Heavier mobs, bosses and a colossus' parts take 4 through the main body, are not moved,
  and you are reeled to three blocks from them. A block is a grapple: you are carried to it at 1.2 blocks a tick for at most
  24 ticks, ending within two blocks, on sneak, or when something gets in the line. A miss retracts in 6 ticks and costs 2
  seconds instead of 8; no fall damage hurts you until 2 seconds after the chain lets go. *Sky Slam* (Awakening IV, 12 s):
  hold 12 ticks and let go to leap, hang, and dive straight down; the landing hits everything within 6 blocks (3 in water)
  for 14 at your feet falling to 7 at the edge, plus up to 6 more for a leap from high up, throws it outward and slows it.
  Colossi and the like are only hurt. It needs ground (or water) within 40 blocks below and is refused in water or lava,
  while riding, gliding or flying; no fall damage from the leap until 2 seconds after the landing. Your own client does the
  moving, as for the dash; a grapple or a slam still going on keeps the next moving ability waiting ("settling").
- **The ability wheel.** With a working spear in your main hand, tap V (rebindable in Controls under
  The Waking World) to pick the next unlocked power, or hold it to open the wheel: five slices, the Rift Throw on top and the rest
  clockwise, drawn in our own art. Move the mouse to a slice and let go of the key to choose it; a left click chooses and closes,
  Esc or a right click closes without a change, and a power that has not awakened yet is greyed with its padlock and answers with
  its own sound. The game does not pause and WASD keeps working. Each slice shows its cooldown as a clock-wipe with the seconds
  left; the middle shows the name, a line, the damage and the cooldown. Sneak and scroll the mouse wheel changes the power too
  (`spearSneakScroll`), and there is a "Next spear power" key, unbound until you bind it. The spear's slot in the hotbar and the
  inventory shows a small glyph of the chosen power and its cooldown as a sweep in the power's colour.
- **Handing a spear over.** A spear is bound to its holder and moves only by a rite: sneak and right-click another player with the
  spear in your main hand, name a price in Ink (0 to 100,000; the game suggests one from the copy's number, its powers and its
  enchantments, for example 800 for copy V/5 at Awakening I and 1,350 for copy III/5 at II) or hand it over free, and the other player
  gets a title and two chat buttons, "Accept for ... Ink" and "Decline" (`/spear accept <id>`, `/spear decline <id>`; `/spear offer
  <player> [price]` and `/spear cancel` do the rest, for anybody). After the accept both stay within 8 blocks of each other for three
  seconds with the spear in the giver's inventory and no power in use; then, in one tick, the Ink moves (the receiver pays the giver
  through Lovkar Hub's `Ink.pay`, no fee) and the very same spear changes holders, keeping its Awakening level, its power and its
  enchantments, its engraving, and a new token. Any break - a step too far, a dropped or thrown spear, a Titan claim that lands on the
  receiver, too little Ink - changes nothing. The receiver must hold no other limited copy, an awakening on its way waits, and a spear
  rests `spearTransferCooldown` (600 s) after each hand-over. Without Ink on the server (no hub, or singleplayer and LAN) only free
  hand-overs work. Offers live 60 seconds, one per giver and one for a receiver at a time; their ids are random; only the named receiver
  can answer. Every step is logged and the copy remembers its last 16 hand-overs (`/wakingworld titanspear history`).
- **The spear's own effects.** A thrown spear leaves a void ribbon, its rift opens as a tear over a turning disc with three arms of
  motes and bursts in a flash, a ring and (with `spearScreenDistortion`) a short ripple on the screen; Void Dash draws a jittering
  teal bolt between a tear that snaps shut; Shard Volley's shards fly as real shards with lilac trails and flash where they hit; an
  awakening raises a column and a ring with its own sound; a spear coming home opens a small tear by its holder; the hand-over rite
  draws circles under both players, a thread between them and a ghost of the spear along it. A spear on the ground leans less, its
  vein glows every two seconds and only its holder sees a faint beam over it. All of it follows the particle setting (half at
  Decreased; no motes or sparks at Minimal). `/spearfx <rift|dash|volley|chain|slam|awaken|rite|all> [loop]` and `/spearfx stop`
  preview the effects on your own screen only. New client key `spearSmoothGlow` (off): smooth flashes and glows instead of pixel steps.
- **Void Chain and Sky Slam have their final look.** The chain is a sagging line of twisted, glowing links that tightens as it takes the
  strain, with a hook at its head, teal sparks, a small tear where it bites and a flash and motes when it lets go. Sky Slam rises in a
  scrolling column of light, gathers motes at the spear's tip in the hang, dives as a white-to-violet streak, and lands with a white
  flash, a shock ring on the ground, eight to twelve glowing fissures that fade over fifty ticks, flying debris and a ripple on the screen.
  Void Dash leaves four teal afterimages of you along its path (not at Minimal particles). The dash's bolt and rift now stand on the
  dasher instead of a block above him.
- **Animations of its own.** First person: the spear idles low with a slow breath and sway, rises with a roll when you equip it, thrusts and
  sweeps in its own way (the sweep when your hit really sweeps), is drawn back and trembles while you charge, and has its own throw,
  catch and one beat for each ability (a stab for the Dash, three thrusts for the Volley, a whip and a braced pull for the Chain, a
  wound-up overhead chop for the Slam). Third person: other players' arms and bodies do the same (the javelin draw, a lean into the
  dash, a dip forward at the slam's landing). Your camera kicks with them (up for a dash and a volley, down for a catch and a slam, scaled by
  `cameraShake`), a grappling chain shakes the screen and the dash and the grapple draw speed lines. New client key `spearCustomPoses` (on):
  off puts the plain pull-back and vanilla's raised arm back. The spear's model in hand lights more of its vein at each Awakening level,
  and the vein breathes in the colour of the chosen power (every two seconds) and, once the draw has its minimum, pulses in that colour, from once a second at first to three times a second at full charge.

- **Charge, combos and two relics (beta.10).** The spear's powers now scale with how long you hold right-click, up to a full
  charge at 3 seconds (`spearFullChargeTicks`): the Void Dash goes from 8 to 40 blocks (faster the longer it is held), the Void Chain
  from 20 to 64, the Shard Volley from one volley to four (and its shards fly 20 to 60 blocks), the Rift Throw from about 25 to 150
  blocks (it flies on less gravity the harder it is thrown). You walk at half speed while charging (`spearChargeMoveSpeed`), the blade
  points forward in your hand, and pressing V while charging cancels it (no throw, no cooldown). For 1.5 seconds after a power
  (`spearComboSeconds`) a different one fires at once: no half-second lock, from 2 ticks of charge, and it may cut a move short (the Slam's
  lift into a Dash). The spear now hits every mob except your own and tamed pets, villagers and traders, MineColonies people, the
  kingdom's people, players without PvP and armour stands (`spearHitsAllMobs`).
- **The Void Sigil and the Heart of the End bind to the spear.** At a Sigil Altar each has a socket of its own in the altar screen's top
  corners, and a short rite like an element's binds it to the copy for good (`spearRelics`). The Void Sigil lets you hold past full charge
  by `spearOverchargeTicks` (20): the next release is an overcharge, a stronger version with a longer cooldown (x1.5): the Dash leaves
  a rift behind it, the Chain takes a group, the Volley fires a ring, the Rift Throw and the Slam are bigger. The Heart of the End
  is given to the spear instead of being eaten: every cooldown is a quarter shorter and a tenth of the damage the spear does comes
  back to you as health, as souls that fly from the victims to your chest (a kill's wisp is twice the size and has a face).
- **Charge feedback.** A ring round the crosshair fills while you charge, in the colour of the power, with a pip at a third, two thirds and
  full (`spearChargeRing`); with the Void Sigil an outer ring fills over the overcharge ticks and turns white-violet when it is ready.
  Markers show where the Dash will end, what the Chain will hook and where the Rift Throw will land or open (`spearChargeMarkers`); a small
  arc under the crosshair shrinks over a combo window. The charge hums (higher the fuller it is), chimes at a third and two thirds
  and rings at full; the overcharge has its own hum, a ready cue and a release; the embers grow, the vein pulses faster and the view
  narrows a little further as the charge fills. Twelve new sounds (`item.titan_spear.charge_hum`, `charge_stage`, `charge_full`,
  `overcharge_hum`, `overcharge_ready`, `overcharge_release`, `soul_steal`, `soul_take`, `heart_bind`, `void_bind`, `combo_chime`,
  `combo_cut`) and new art for the rings and the soul wisps are drafts until the owner's review.

### Changed
- The Titan now keeps a record of who hurt it, saved with it, so a chunk unload in the middle of the fight
  loses nothing. Creative and spectator players are not counted where the limit applies, so an operator
  trying the Titan out takes no copy.
- **The cores' floor now holds.** While more than two of a colossus' cores still beat, its health cannot fall below
  a tenth of its maximum for each core beyond two (the Titan's five cores: 30 %). The old clamp never took effect
  on NeoForge 21.1, so a strong enough hit could take a colossus past the floor before its cores were broken; every
  colossus with three or more intact cores is now held at the designed floor, which makes the fight harder.
- A rift's death message now names the thrower ("... was torn apart by Name's void rift"); a rift whose thrower is
  gone says "a void rift". Against another player (with PvP and `spearRiftHitsPlayers`) the spear's damage is scaled
  by `spearPvpScale` (0.7).
- A thrown spear now flies through what the rift already left alone (villagers and traders, golems, the kingdom's
  people, passive animals, armour stands, anything in `wakingworld:spear_safe`, and players unless PvP and
  `spearRiftHitsPlayers` are both on), as it already flew through its thrower and his pets; its direct hit lands on
  the next thing behind them.
- `reissue` now hands the copy to the named player as its new holder and keeps its Awakening, unlocked abilities,
  enchantments and name; it refuses a player who already holds another limited copy. A reissued spear for a player with
  full hands lies at his feet. Round-1 copies load at Awakening I, held by their owner (or by the player they were
  reissued to).

Checked headless (`tools/titanspear`, `tools/spearguard`, `tools/spearthrow`) on a dedicated test server:
the Titan's death gave copy I/5 to the top player once, delivered 489 ticks later; five copies were
numbered I/5 to V/5 exactly once each and the sixth win got none; the ledger read back from disk equalled
the live one field by field; a throw rotated the token and the old stack went hollow; the claim ceremony
ended with its sound, sent once; `count` printed 5/5 and `list` seven rows (five limited
and two free); a held spear measured reach 4.5, damage 10 and speed 1.2, and its sweep took 10 from the
target and 6 from a zombie one block away (0 at 3 blocks); a throw flew at 2.5 with a 160-tick cooldown;
the rift pulled four zombies from 6 blocks to within 1.2 blocks of its centre in 49 ticks, and its burst took
14.0 at the centre and 8.5 at 3.9 blocks, and nothing from a villager or the thrower's wolf; the spear came
home to its slot 13 ticks after the burst, and 120 ticks in lava, cactus and TNT did not harm a dropped one.

Checked headless for Awakening and the bound spear (`tools/titanspear`, `tools/spearbound`): a second Titan won by the
holder of I/5 queued one level for 489 ticks later with no new number, landed then (Shard Volley unlocked, one awakening,
no claim ceremony) and nothing landed a tick earlier; a round-1 ledger loaded at Awakening I with its holder; a Q drop left
no item but one planted spear with Sharpness III and the selected ability, which its holder standing on it got after 40
ticks; for 60 ticks another player touching, right-clicking and hitting it, a hopper under it, a hopper minecart and a
zombie that picks up loot beside it took nothing; it flew home from 40 blocks (rising after 101 ticks) and came straight
in from 120 blocks and from the Nether; sent home from an unloaded chunk it kept Sharpness III and the ability, and the
saved entity loaded again went without a trace; after a death it was not in the drops and came back at the respawn with
an enchantment given five ticks before; a power-4 blast and a real piston did not move it; with a full inventory it
stayed, one entity, until a slot was free.

## [0.3.0-beta.9] - 2026-12-05

### Added
- **The spawn shelter: no world event at the world spawn.** Within `spawnShelterRadius` blocks of
  the world spawn (new key in the `cataclysms` section, default 64, 0 = off) nothing of the mod
  happens any more. Everything that already spared a colony's land spares it too - cataclysm sites,
  craters, scars, ash, blight, the colossi's treading, the rite stone, the signal horn, the
  kingdoms' building, expanding, repairing and sieges - and on top of that: tornadoes form well away
  from it and turn away at its edge, or blow themselves out where they stand, and lift nothing and
  throw nobody inside it; a volcano's whole foot, cone or shield, stays outside it, its bombs are not
  thrown across it and burst in the air short of it, and lava that runs towards it from outside does
  not run in; a quake is centred well off it and, as before for the beds, is felt inside it but opens
  no ground and shoves nobody there; the Blood Moon does not besiege anybody inside it, its monsters
  cannot take somebody standing in it for a target, and one that walks in goes out like a candle; a
  colossus lets go of a target who has got inside. Sounds, light, omens and the shaking of a far
  event still carry in. The default of 64 applies to every server and world, old ones included;
  set it to 0 for the old behaviour. It is separate from `meteorSafeRadius` and
  `earthquakeSafeRadius`, which also keep the players' beds safe.
- **Lovkar Hub's spawn town is sheltered by itself.** When the mod Lovkar Hub is installed on
  the server, its protected zone is sheltered exactly like the ground round the spawn, with the
  colony buffer (`colonyBuffer`) round it, out to its far corners. The Waking World does not depend
  on it: the zone is read by name when the server starts and again after `/hub reload`; without the
  mod nothing changes and nothing is logged. `/wakingworld colony` shows the spawn shelter and the
  hub's zone as well.

### Changed
- The mod's own creatures that turn up on their own (Stone Thralls, Ember Wraiths, Drowned Keepers)
  keep `spawnColonyMargin` off the shelter as they do off a colony.
- A cone volcano now keeps its whole ridged foot, not only its configured radius, off a colony's land.
- Operator commands still do what they are told at the spot they are given (`/wakingworld volcano`
  is refused on a colony's land and now in the shelter, as before), but what they set going is
  guarded block by block and tick by tick inside it like everything else.

Checked headless (`tools/spawnshelter`) on a flat world with the spawn moved well away from its own
and from Lovkar Hub's zone: the sites of 40 stars, cones, shields, quakes and tornadoes asked for a
player standing on the spawn all lay outside the shelter by their own reach; a real tornado sent
straight at the spawn turned away 28 blocks out and was still blowing 15 seconds later, with no
block changed and nobody moved inside, while it carried off a villager beside it; one called up
inside blew out on the spot and took nobody; molten bombs aimed 12 blocks in burst short of it and
hurt nobody under them, while one thrown the other way poured lava; lava on the flat two blocks out
and down a stair into it never got in; a real quake 4 blocks out opened no ground and shoved none of
three villagers inside, and all four outside; and the Blood Moon besieged nobody inside, could not
set a target there, and lost a monster walked in within a second. With Lovkar Hub 0.1.8 on the
server its zone was read as it stands, and its four far corners and the buffer round them were
sheltered.

## [0.3.0-beta.8] - 2026-11-16

### Added
- **Shield volcanoes: low, broad mountains you can walk up and build on.** A player on CurseForge
  asked for the gentle Hawaiian kind instead of a tall spire: slopes he could walk up and build a
  colony on, and a summit crater to cut lava channels from once it had cooled. A shield grows half
  as tall as the cone the same `volcanoHeight` makes (14 blocks at the default 28, never more than
  20 however high the setting goes, so a shield stays a hill and not a small country), and its flank
  climbs in broad treads, about one block up for every four or five out and never more than one
  block at a step, so its foot spreads some 60 blocks past its rim; `volcanoRadius` does not cap
  it. On top is a shallow caldera 13 to 15 blocks across holding a lake of lava, and two or three
  flows lie in grooves down the treads while it erupts. When it cools, the lake and the flows set
  into basalt and blackstone you can walk and build on, all but a small glowing heart in the middle
  of the caldera. The rest is as for a cone - the omen, the warning, the ash, the cooling, the
  hourglass, and the bombs, thrown past its wider foot, whose lava still sets - and the world keeps
  every new vent and every colony clear of a shield's whole foot, and keeps its toe as far from the
  world spawn and the beds as `meteorSafeRadius` keeps a cone's vent. New key in the `cataclysms`
  section: `volcanoShape` = `cone`, `shield` or `mixed` (default `mixed`: about one in three
  volcanoes is a shield, decided when each one opens). `/wakingworld volcano` takes `cone` or
  `shield` after any of its other arguments; without one, `volcanoShape` decides.

Checked headless (`tools/shieldvolcano`) on a flat world: a shield opened with the command at height
28 stood 14 blocks above the grass, and along 16 radial lines no tread between two steps up was
shorter than 4 blocks; its foot lay 54 to 65 blocks past its rim, 67 to 74 from its vent, against
a `volcanoRadius` of 48. At its crown the caldera was 14 to 15 blocks across and full of lava, and
three flows ran from its rim nearly to its foot. Once it had cooled, every one of the 464 blocks
they had lain in was basalt or blackstone, the caldera was black rock round 9 glowing blocks, and no
other lava was left on the mountain. A save kept its shape, and a save from before shapes loads as
a cone; mixed made 988 shields in 3000 rolls; and the world's choice of a site, asked 150 times for
a cone and 150 for another shield from beside it, never put a new foot on it. Its courses go down a
strip every tick, and no tick of its work took more than about 26 ms on the test server.

### Changed
- **`/wakingworld volcano` without a position keeps off older cones too.** Since beta.7 the world
  never opens a vent on or against an older mountain, but the command, run with no position, still
  looked only for dry ground 60 to 100 blocks away - so a second call from the same spot could open
  its vent on the summit of the first cone. It now keeps the new foot clear of the remembered vents
  and the old volcanic rock exactly as the world does, and when none of the 48 spots it looks at is
  clear, nothing opens and it says there is no room for a vent near you. `/wakingworld volcano
  <x y z>` still opens one exactly where it is asked.

### Fixed
- **Volcanoes now open on superflat worlds and on worlds whose ground lies low.** The world's choice
  of a site took the sea level from Minecraft's own answer, which is 63 on every world in 1.21.1
  whatever the world was generated with, and refused anything below 65 as sea. A superflat world, or
  one whose generator puts its sea and its ground lower down, never had a natural volcano, and
  `/wakingworld volcano` with no position said there was no dry ground. Both now ask the world's
  generator for its own sea level (a superflat world's is -63, under the whole of its surface).

Checked headless (`tools/volcanosite`) on a flat world whose grass lies at y=-1: the world's site
choice found ground on 100 of 100 tries, and none with the old sea level. From 70 blocks off a
finished cone the command opened 50 vents out of 50 tries and none put its foot on the cone; with
the vent list wiped, the rock test alone kept every one of 50 vents off it; a named spot on the
cone's flank opened exactly there; and a caller ringed by remembered vents got the message and
nothing opened.

## [0.3.0-beta.7] - 2026-11-16

The first round of ideas from the Discord server: thank you to everyone who posted them.

### Added
- **Earthquakes leave people's homes alone.** A player on Discord, building towns near volcanoes in a
  TerraFirmaCraft pack with no MineColonies in it, asked for protection from earthquakes. Within
  `earthquakeSafeRadius` blocks (default 48) of the world spawn and of every online player's bed or
  respawn point, a quake no longer opens its fault, heaves up a bank, throws the ground up in its
  wave or blights the fields, and nobody standing there is thrown about. The shaking, the dust and
  the noise still reach you at home; only the ground and the shove are held back. A colony's land
  was already spared the fault and the blight, and is now spared the wave and the shove as well.
  The world also never centres a quake on any of that ground: when nothing near the player will do,
  it looks further out, and failing that the quake waits for another day. `/wakingworld earthquake`
  still goes where it is sent, but leaves the same ground alone. New key in the `cataclysms`
  section: `earthquakeSafeRadius` (0-512, 0 = off).

Checked headless (`tools/quakeguard`): with the world spawn 30 blocks from the epicentre and the
fault aimed straight through it, not one block within 48 blocks of the spawn changed, a wheat field
there included, while some 150 to 200 columns of ground outside were opened (the fault wanders
differently every run) and a field outside was blighted. Villagers inside were never shoved and
those outside were, the wave threw none of its 13 blocks inside, a bed counted as a home only in
its own dimension, and none of 200 quake sites chosen for a player standing on the spawn was inside
the radius. With MineColonies on the same server, a quake 20 blocks from a colony's land changed
nothing on it, threw none of its wave onto it and left the villager standing there where he stood.

### Changed
- **A volcano's molten bombs no longer leave lava for good.** A player building a town in sight of a
  volcano asked for it: every eruption left a ring of small burning pools round the mountain, and
  nobody could live near one without fire resistance. Each source of lava a bomb pours is now
  remembered, and after `volcanoBombCoolSeconds` (default 90) it sets into basalt or blackstone
  with a hiss; the little flow it fed dries up by itself. A source in an unloaded chunk sets when
  its chunk is loaded again. The crater pool still glows for good, and so does lava that was there
  before a bomb came down in it: a lava lake or a player's pit is not the bomb's to cool. Two new
  keys in the `cataclysms` section: `volcanoBombsCool` (default on; off is the old behaviour) and
  `volcanoBombCoolSeconds` (10-3600).

Checked headless (`tools/bombcool`): six real bombs thrown with the volcano's own `hurl`; their 19
sources were remembered once each, were still molten before their time, and had all set after it,
with no flowing lava left and no warnings from the mod.

### Fixed
- **A volcano no longer opens on top of an older one, so `volcanoHeight` holds.** A player on
  CurseForge set `volcanoHeight` to 24 and `volcanoRadius` to 48 and watched the volcano keep
  building up past it. One eruption was always exact; the next one was the trouble. The world only
  remembered the mountain going up, so a new vent knew nothing about the last: the summit of a wide
  cone, crater and all, is level enough to pass the site test, and a vent opened there counted its
  height from the summit - two eruptions stood 46 blocks above the plain, and every one after that
  added the whole height again. Every vent is now remembered with its foot (the last 64), and a new
  one keeps its own foot, and 8 blocks of open ground, clear of all of them. Cones from before this
  version are not in that list, so a vent is also kept off the volcano's own rock (basalt, tuff,
  blackstone, gilded blackstone, magma, obsidian) under it or under its new foot. `/wakingworld
  volcano` still opens one exactly where it is asked, and old saves load as they are. The height is a
  server setting: it lives
  in `config/wakingworld-server.toml` with the other config files, not in a world's `serverconfig`
  folder, which only holds a readme on NeoForge 21.1.

Checked headless (`tools/volcanoheight`): a volcano of height 24 and foot 48 on flat ground tops
out exactly 24 blocks above the grass, crater, bombs and cooling included. Before the fix, 21 of 300
sites the world chose for the next vent were on that cone, and a second eruption on one stood 46
blocks high; now none of 300 puts its foot on the cone, the rock test alone keeps every vent off it,
and the list survives a save.

Also played in a full MineColonies pack of 238 mods, in a new world and in an old world with a
colony of 54: the bombs' lava set into rock after a minute and a half, three volcanoes rose exactly
`volcanoHeight` above their ground, a quake 30 blocks from a bed changed nothing within 48 blocks of
it, and quakes and a volcano right next to the colony changed nothing on its land.

## [0.3.0-beta.6] - 2026-10-04

### Changed
- **The supporter perks are back.** They were switched off in 0.2.0, while the Patreon was down; the Patreon
  is live again at https://www.patreon.com/cw/Lovkar and so is everything that hangs off it:
  - `/wwpatreon` links a Minecraft account to a pledge (Mojang confirms the account is yours, then
    Patreon asks you to log in), and `/wwpatreon aura`, `colossus`, `credits on|off`, `status` and
    `refresh` work again.
  - The tiers' auras (Waker, Colossus, Titan), the looks for the colossi a supporter wakes, and the
    Hall of Wakers in the Almanac.
- Everything is cosmetic, as before: nothing changes the game for anyone else, and the mod stays free.

## [0.3.0-beta.5] - 2026-09-23

### Added
- **A switch for the mod's own creatures turning up on their own.** Matchu Centric reported Drowned
  Keepers spawning in the ponds inside a MineColonies colony and drowning the colonists, and the
  only thing to turn off was `features.ruins` - the whole dead world, dungeons, Dead Letters and
  all. There is now a `spawns` section in the server config:
  - `naturalSpawns` (default on) - all three wanderers turning up by themselves. Off, and they are
    only ever found where the world put them: the dungeon spawners, eggs and commands still work,
    and everything already alive stays alive (`/kill @e[type=wakingworld:drowned_keeper]` clears the
    ones that are).
  - `spawnStoneThralls`, `spawnEmberWraiths`, `spawnDrownedKeepers` - one line each, for turning off
    just the one that is a nuisance.
  - `spawnColonyMargin` (default 64 blocks) - how far outside a colony's claimed chunks and its
    `colonyBuffer` a natural spawn is pushed. A colony's pond often sits in a chunk the colony never
    claimed, which is exactly how a Keeper ends up in the middle of a town; the rest of the mod's
    keep-off (32 blocks) was not enough for something that then walks in.

### Fixed
- **None of the three spawns near a colony any more, not just inside it.** They already kept off
  claimed chunks; now the whole `spawnColonyMargin` ring is theirs to stay out of.

Checked headless against a real colony on a dedicated server (`wwspawngate`): the switch on, a
Keeper may stand in a dark pond out in the country and never in the colony's own; the switch off,
neither - while a spawner, an egg or a command is bound by none of it. Eight checks, twice, and no
warnings from the mod.

## [0.3.0-beta.4] - 2026-09-12

### Changed
- **A star that comes down on a colony tears no crater, but still leaves what it was carrying.**
  The hole, the glassed floor, the scorch and the blight were already refused there; the Starstone
  went with them, so a strike on a town was all noise and no prize. The core is now LEFT on the
  ground instead of set in the floor of a crater that does not exist - a few blocks of Starstone
  lying where it landed, placed into air and nothing else, so it costs the town nothing. If there
  is no room for even that (it came down through a roof) its Star Iron is dropped instead.
- `Scars.gift` is the one write allowed on a colony's land, for exactly that reason: it takes
  nothing away, goes into air or something replaceable only, and is remembered like any other, so
  an Hourglass takes the meteorite back with the rest of the strike.

## [0.3.0-beta.3] - 2026-09-12

### Fixed
- **A volcano that cannot grow no longer erupts anyway.** With a colony under it the mountain laid
  no rock - correctly - but went on smoking, banging and shaking the screen for its whole rise, so
  a colony got the whole eruption and none of the mountain. A volcano now refuses to open on a
  colony's land at all (the command says so; the Asking Stone already did), the world never sites
  one whose foot would fall there, and a course that lays not one block is silent: no smoke, no
  bang, no shaking, no bombs. Three such courses and the eruption is called off and its record
  closed - which is also what happens if a colony is founded on top of one while it rises.
- Where a cataclysm or a kingdom *decides* something - a volcano's site, a chosen spot - the colony
  question now loads the chunk it is asking about instead of treating "not in memory" as "nobody
  lives there". Those decisions are made once, often a hundred blocks out, past what is loaded.

## [0.3.0-beta.2] - 2026-09-12

Colonies are somebody's land.

### Added
- **MineColonies colonies are left alone.** With MineColonies installed, everything this mod does to
  the world on its own now stops at a colony's border: a falling star, a volcano, a tornado, an
  earthquake and the blight choose somewhere else and change nothing there; a blood moon spawns
  nothing inside it; a kingdom sites no work, house, road, lane or march wall on it and its masons
  lay no course there; a kingdom's repairs and its dressing stop at the line; the engines refuse to
  fire on it, whoever blows the horn; the Asking Stone will not send a rite onto it; a colossus
  breaks, tramples, throws and heaps nothing there, and rubble that would land on it comes down as
  dust; and the mod's own wanderers do not spawn there. A colony's claimed chunks and a buffer of
  open country round them are the border. `[compat]` in the server config: `protectColonies`
  (default on) and `colonyBuffer` (default 32 blocks).
- `/wakingworld colony [at]` says whether a spot is a colony's land and whether the mod keeps off it.

### Note
- The mod does not depend on MineColonies and nothing changes without it: the one class that names
  a MineColonies type is loaded only when the mod is there.
- What was already built stands. A kingdom that generated before a colony was founded keeps every
  block it had; it simply grows no further into it.

## [0.3.0-beta.1] - 2026-09-12 "Crown and Tower"

The first public build of the 0.3 line: the dark mage and the kingdoms that grow. It is the
alpha.15 build under a release name - everything in the alpha entries below is in it, and nothing
else. Play-tested in the author's worlds (the suburb, the doors, the terraces, the engines and their
volleys) and on a headless server; a beta because the growing kingdoms are a big new system meeting
other people's worlds for the first time.

### Known
- The works (farm, mill, tower, market, catapult) still want fairly level ground - a plot with more
  than a few blocks of rise is passed over; the houses take up to twelve. Cliff-side plots are
  refused. A town in the mountains grows more slowly than one on a plain.
- A suburb raised by an earlier alpha gets its doors with `/wakingworld kingdom houses redo`.

## [0.3.0-alpha.15] - 2026-09-11 (unreleased)

The suburb takes the ground as it finds it: trees felled, hillsides cut and terraced.

### Added
- **Trees round a plot are felled.** Every log within four blocks of the plot comes down with the
  house, the road and the back lanes take down what stands over them, and when the masons finish a
  sweep takes the leaves that have no tree left (`Tidy`, round the house and along a newly laid
  road). The kingdom's own trees and hedges are persistent and are never touched.
- **A house stands on any hillside up to twelve blocks of rise.** The floor is set at the level of
  the road's (or the back lane's) edge in front of the door, so the door always meets the street;
  uphill the plot is cut to that level and the cut is faced with the plinth stone - a low wall on top
  where the face is tall; downhill the house stands on its plinth. The apron round the house is grass
  again after the cut, the garden and the trees stand on the cut ground, the path to the road is
  level with the floor. Plots used to be refused past four blocks of rise.
- Ores at the surface (a mountainside is full of them) no longer count as "something built on the
  plot" - they are natural ground for every plot and site test, and for the masons.

### Fixed
- A drawing (a house plan) is now cut first, from the top down, and built after, from the ground up.
  Before, the farmland of a garden dug into a hillside would not stand under the stone that was
  still to be cleared above it, and the crop above it had no farmland: hillside gardens came out as
  bare stone. The masons also take the ground off a block that will not stand under it.

## [0.3.0-alpha.14] - 2026-09-11 (unreleased)

The suburb gets its doors.

### Fixed
- **The houses outside the walls had no doors** - and no window panes, no plinth course, a stone
  floor where planks were drawn, and a flue that stopped at the roof. A house plan is a drawing:
  the walls are drawn first and the door is drawn into them. But the masons lay every course in
  turn and only into air or natural ground, so the wall went up and the door, arriving at a wall,
  was refused. The previews never showed it because they draw last-course-wins. A house plan is
  now exactly that (`KingdomBuild.Plan(true)`): a later course at a position replaces the earlier
  one. The works and the march wall keep the old plan, where an air course before a block course
  clears the ground for it.
- `/wakingworld kingdom [at] houses redo` raises every standing house again over itself with the
  design as it is drawn today - the way a suburb built by alpha.12 or alpha.13 gets its doors.
  The masons lay every course this time (anything a player changed inside a house is lost); the
  people already living there stay. `kingdom build` lays it all at once.

## [0.3.0-alpha.13] - 2026-09-11 (unreleased)

The engines: a city gets its catapult, and the stones it throws arrive.

### Fixed
- **A city could grow to its full tier and never raise a catapult.** The works were sited from
  fourteen fixed spots round the town; on rough ground, once the roads and houses and the other
  works had taken their share, every one of them was refused - and the same fourteen were tried at
  every review, so the town went on building march wall for ever with three works and no engine
  (Greyhaven on 11 Sep stopped at 3/6; Sarnmark on 9 Sep at 0/6). The plot search now walks five
  rings from a random angle (up to 180 spots, the ground survey on the first sixty that pass the
  cheap tests) and takes a rougher plot when no flat one is left; works keep 40 blocks between
  their centres rather than 48.
- A city (tier 4) with no engine raises its catapult before any other work, whatever the cycle
  says. A city that grew the ordinary way gets the same order as before: farm, mill, tower, market,
  catapult, farm.
- Siege stones are thrown from 58 blocks back towards the town and 74 up - past the edge of what a
  player 160 blocks off (the Signal Horn's reach) keeps ticking, so a volley could hang in the air
  and never land. The chunks the stone starts in and lands on are now held open for the throw, the
  way a falling star's are.

### Changed
- The kingdom report says `engines N`; a review that finds no ground for a work says so in the log.

## [0.3.0-alpha.12] - 2026-09-11 (unreleased)

The suburb: a kingdom that grows now grows outward.

### Added
- **Houses outside the walls.** A town (tier 2) keeps six houses along the roads out of its gates, a
  walled town thirteen, a city twenty-two - raised a few at a time as the town is reviewed, so the
  growth is watched rather than found. Six designs, each drawn once and turned to face its lane:
  the cottage, the longhouse, the jettied townhouse, the smithy, the tavern with its sign, and the
  chapel with a bell in an open belfry (a city's only). Five timber-and-roof palettes, chosen by the
  plot. Every house is footed to the ground, floored, furnished and lit; every one has a garden, a
  tree, a hedge or a yard wall; the lanes get their lamps, a well at the head of each back lane, and
  the road is paved out to the march wall. The people move in when the masons finish: townsfolk of
  the trade the house suggests, kept to the lane they live on.
- `/wakingworld kingdom [at] houses [n]` raises n houses at once; `houses forget` gives refused plots
  another look. The report now says `houses 6/13`.
- `/wakingworld kingdomscan` prints the exact `/place structure` line for every cell that would take
  a kingdom - the way to put one down on a headless server without a four-minute `/locate`.
- Tools: `tools/java/HousePreview.java` + `tools/plan_iso.py` draw every design on flat ground with
  stairs, panes, fences and shutters as the shapes they are; `tools/world_iso.py` does the same for a
  box of a real world out of its region files; `tools/region_read.py` has `state_grid` back.

### Changed
- The works (farm, mill, tower, market, catapult) keep out of the four road corridors now; they are
  the suburb's.
- `KingdomBuild` jobs can carry something to do when the last course is laid.
- Built with `javac -g` from now on (see `docs/RECOVERY-0.3.md`).

### Fixed
- The 0.3 source, recovered from the alpha.11 jar after the workspace that held it was lost.

## [0.3.0-alpha.1 - alpha.11] - 2026-09-08 to 2026-09-09 (unreleased)

The dark mage and the kingdoms that grow. Written up from the jar and `STATUS.md` after the source was
recovered (the alphas' own notes went with the workspace); the detail is in `STATUS.md`.

### Added
- **The dark mage**: his tower on a crag, the Asking Stone and the five rites (aimed down the
  player's bearing), a four-stage boss with seven attacks, a ward per stage, four forms that come
  apart rather than grow, his own boss bar and window, four battle tracks that turn over with his
  stage. The last blow folds him into a jar: the **Pocket Mage**, a companion with orders and
  stances (MEEK / DEFEND / GUARD), Mend, Light and Gather - or a prisoner for a king, who digs a cell
  under the bailey. Ward stones, rune sentinels in the fight, the Mage's Mirror.
- **Kingdoms that grow**: standing (-100..100) moved by trade, a Colossus Heart given to the king, a
  giant put down in the country, or an offence; tiers 1-4 with hysteresis, reviewed once a game day
  with a player near; the Named Lands as the border, one land per tier. Dressing per tier (lanterns
  on the wall walk, the town's colours, flower boxes), works outside the moat two per tier (farm,
  mill, watchtower, market, catapult), a march wall at radius 118 in 24 arcs from tier 3, the king's
  charge (a levy of goods or a contract against the mage), `KingdomRepair` (the masons rebuild
  damage from the hourglass's own record, and fight fires and lava), `KingdomBuild` raising
  everything course by course, catapults that answer a horn blown at a giant, the **Signal Horn**.
- `/wakingworld kingdom [at] [standing n | repair | build | engine]`, `/wakingworld bombard`.

### Fixed
- `Ruin.mark` feeds whichever record is open (a lone meteor's crater was written down nowhere).
- Every heightmap counts leaves: `KingdomExpansion.groundY` walks down to real ground.
- Guards no longer freeze at their post (`PostAttackGoal` leashes from the post, not the restriction).
- The mage folds on any death, is immune to drowning and falling, walks as well as blinks, and his
  sentinels no longer shoot him.
- The 10-tick mercy window no longer eats a siege volley (`siegeStruck`).

## [0.2.0] - 2026-09-08 "Falling Sky"

The Cataclysms: five things that can happen to a world that is waking up. Also the Named Lands, and
the supporter perks switched off.

### Added
- **The Falling Sky** - a meteor shower. Starstone in the crater, star iron out of it under a pickaxe.
- **The Rising Mountain** - a volcano grows out of the ground in stages, basalt and tuff over a plugged
  throat so the crater holds its lava instead of pouring it down the slope.
- **The Blood Moon** - a red sky the client fades into over four seconds, and a siege that places
  monsters on ground that is genuinely dark, 20 to 46 blocks out. Dawn clears them, including the ones
  that were sitting in a chunk nobody had loaded.
- **The Wandering Column** - a tornado that walks the country and lifts what is loose and under open
  sky. There is no funnel model: what you see is the debris, ninety blocks on a helix.
- **The Turning Ground** - an earthquake: the camera shakes, faults open along the heightmap, and
  nothing with a block entity or a light in it is touched.
- **The Named Lands** - the world is divided into 384-block squares and each one is named the first
  time somebody walks into it, from the ground itself. Written by Gemini when the server has a key and
  from the templates when it does not; a name is written once and then kept.
- `/wakingworld volcano | bloodmoon | tornado | earthquake | lands`, and a config section for each
  cataclysm's odds.
- **Camera scenes for the cataclysms**: `/wakingworld cine lands | tornado | earthquake | volcano |
  meteor | bloodmoon`, and `cataclysms` for all six in trailer order - about three minutes, the light
  running from first light to midnight across the cut. Each one finds its own open ground, so they
  play in any world without a structure to stand on. `/wakingworld site` reports the spot the camera
  would pick, and `/wakingworld volcano <x y z> <height> <foot> <seconds>` forces the pace of a rise.
- Nothing the world drives can start while the camera is rolling. A meteor shower or a blood moon
  landing on top of a scene is a ruined take that gives no sign in the footage of what went wrong.
- **The Named Lands get a card of their own** instead of a vanilla title: the name over a rule that
  opens out of the middle, the lore wrapped to a readable measure under it, and the land's kind above.
  A vanilla subtitle is drawn as one line and never wrapped, so the lore used to run off both edges of
  the screen and only its middle was ever legible.
- **A waypoint on your map** when you walk into a named land, for JourneyMap and Xaero's. Neither is a
  dependency - without a map mod nothing happens - and the client config can turn it off.
- **The volcano runs.** Lava comes over a notch in the rim and down one flank in a walled channel from
  the crater to the ground, where it spreads into a burnt fan; the rim is ridged rather than round, so
  the thing is a mountain and not a stack of discs; the plume stands eight stations up the sky with
  embers at the throat and ash falling on anyone under it; and the default rise is halved to two
  minutes.
- **The tornado has a body**: the column wound as a helix instead of a haze, a skirt of the ground it
  is standing on, debris thrown clear, and lightning that starts no fires.
- **The earthquake can be watched, not only felt**: dust off the faults for the whole of it, and a deep
  note under it every second.
- **A star landing is an event**: the flash, a ring of embers going out from the crater, and a column
  of smoke standing over it afterwards so the strike is still findable.
- **The blood moon's monsters are outlined**, so a night siege reads as more than a few pairs of eyes.
- The camera lifts the brightness for night scenes and puts it back at the cut, keeps the boss bar for
  fights only, and clears what the player is looking at on the tick rather than on the frame - too late
  for tooltip mods, which drew over the take.
- **The cataclysms have their own voices** instead of borrowing the explosion sound: a volcanic
  rumble, a tornado that roars like a freight train, the ground's own note under an earthquake, and
  the falling whistle of a star. All synthesized (`tools/sfx/cataclysms.py`); the four that run under
  an event are seamless loops.
- **They leave a mark.** Ash comes down downwind of a vent and dresses the ground it lands on, the
  country round a strike is scorched and its sand fused to glass, and a tornado leaves a swathe of
  snapped trees and scoured ground you can still find days later.
- **Omens.** Every cataclysm now opens with a warning: a low note out of the ground, the light going
  wrong at the edges of vision, the animals bolting, and a line that says what is wrong without
  saying what is coming. `omens` and `omenSeconds` in the config.
- **The Atlas**, a chapter at the back of the Almanac: every named land you have walked, drawn where
  it actually lies rather than as a list, with the square you are standing in edged in gold.
- **Starstone and Star Iron are worth crossing a crater for.** Three star iron and two amethyst hold a
  Sleeper's Ember, which is the rite's own fuel - so a meteor is now a way to wake another colossus.
  A blast furnace gets two star iron out of a Starstone block, so a silk-touched one is worth carrying
  home.
- **The volcano throws its own rock.** Bombs are fired out of the throat and arc over the rim to land
  forty to ninety blocks out, instead of being spawned in the sky beside the mountain like meteors -
  which is what they were, and it showed.
- **The earthquake opens while you watch it.** The fault used to be cut in a single tick, so a camera
  on the ground saw a field that had already finished cracking and then twenty-six seconds of nothing.
  It walks now, a few blocks a second, throwing the surface up as it goes.
- The volcano's plume is much heavier, its warning is 22 s instead of 40, and a world-driven one takes
  a minute rather than two.
- The blood moon breathes: the wash is stronger and has a slow pulse in it, and there are embers in the
  air all night, so it is a thing happening in the world and not a colour on the glass.

- **`[features]`: the parts of the mod, one switch each.** `colossi`, `titan`, `cataclysms`, `kingdoms`,
  `ruins`, `namedLands`, at the top of `wakingworld-server.toml`. A part switched off is not there:
  its structures never find a spot, its rolls never come up, an altar of a switched-off part answers
  but does not open, and its wanderers do not spawn on their own. Only the giants, only the cataclysms,
  or everything but the kingdoms - and the rest of the mod carries on without it. The `/wakingworld`
  commands still work either way, so an operator can still show somebody a volcano on a world that
  never rolls one.

### Changed
- **`namedLands` moved** from `[lands]` to `[features]`, and `greeting` from `[cataclysms]` (where it
  never belonged) to a new `[story]`. A config from an earlier alpha loses those two settings and
  takes their defaults; nothing else moved.
- **The supporter perks are switched off.** Every class is still here and nothing about them changed,
  but `SupporterList.ENABLED` is false: `/wwpatreon` is not registered, no list is fetched, no account
  is looked up, and the Hall of Wakers page does not render. The mod now talks to no outside service.
- `/wwpatreon status` shows the date a membership runs to (while the perks are on).
- Shrines also read the conventional biome tags (`#c:is_*`, marked optional), so they generate in other
  mods' biomes as well.

### Fixed
- The greeting sat in the `[cataclysms]` section of the config, which is not what it is.
- A land could be given a name a neighbour already had; clashes are re-rolled now.
- A meteor could fall into a chunk that was not ticking and never land.
- The volcano switch turned off a cone that was already going up, not just the opening of new ones -
  so a volcano forced from the command stood half-built for ever, though the config promises the
  command still works.
- A forced volcano's rise took longer than it was told to: the pulse clock only wakes every twenty
  ticks and any pace that was not a whole number of seconds quietly rounded up.
- **The camera hopped over every ridge it crossed**, and the server-side smoothing could not help,
  because the cause was on the client: each frame it checked the one column under the camera and, if
  the camera was below it, snapped it on top - sixty times a second, across broken country. It rides
  an envelope now, up at once and down slowly, taken over a few points rather than one.
- The Almanac's Atlas chapter showed its own translation keys: they were written without the modid
  segment the screen looks them up under.
- **Nothing a cataclysm drew was visible from more than 32 blocks away.** `sendParticles` without a
  force flag only reaches players inside that radius, and everything here - the volcano's plume, the
  tornado's column, the dust off an earthquake, the ring a star throws out - is meant to be seen from
  much further. That is why two takes came back with no smoke and a dull tornado. It all goes through
  one forced send now.
- The blood moon never turned the sky red for anybody running shaders. A shader pack draws its own
  sky and its own fog and never asks the game what colour they should be, so the fog tint did
  nothing; there is a red wash over the finished frame as well now, which nothing can override.
- The volcano was framed from a hundred and twenty blocks out at a height of fifty-eight, looking
  down: the cone came out as a bump at the bottom of the frame and then left it. A mountain has to be
  looked up at.
- The camera hopped over ridges instead of flying: every key was lifted clear of the ground under it
  on its own, so the curve through them was a flight of steps. The climb between keys is bounded now.
- The camera picked its sites with a fallback that had no ground under it at all, which put the
  tornado, the meteor and the blood moon over open water; and it shot the volcano into the setting
  sun, which came back as a silhouette in a white frame.
- Laying the volcano's foot was thousands of blocks inside one tick - a two-second freeze in the
  middle of the shot. It goes down in strips under the warning smoke now.
- A battle theme the sound engine declined to start left the whole fight silent. The director
  measured the track's age in ticks of the track itself, which stand still in exactly that case, so
  it went on believing the music was still starting and never retried. It reads the clock now, and a
  fight that loses its theme picks it back up within a second.

## [0.1.0-beta.5] - 2026-09-06

The supporter update: cosmetic perks for the mod's Patreon supporters, a music disc from every giant, and
the small fixes found since the first beta. Nothing here changes the gameplay - the fights, the drops and
the rites are the same for everyone.

### Added
- **Supporter perks** (Patreon, cosmetic only). Link a Minecraft account in the game with `/wwpatreon`;
  the page that opens lets you pick your look, and `/wwpatreon aura <name>`, `/wwpatreon colossus <name>`,
  `/wwpatreon credits on|off`, `/wwpatreon status` and `/wwpatreon refresh` do the same without leaving
  the game. Perks come from a small supporter service; the mod only draws what it is told. The service
  publishes no names - a salted hash per account and the chosen look - and asks Mojang to confirm the
  account before it links or changes anything.
- **Auras**, drawn with the mod's own rune, ring and ember particles: the Waker's Runes; the Colossus
  Sigil (glyphs orbiting your feet and a ring of light every few seconds) in ember orange or the colours
  of the six lands; the Titan's Void (twin pulse and embers) and the Waking Crown (a halo of gold glyphs).
  Client config `supporters.showAuras` hides them on your own screen.
- **Colossus styles**: the giants a supporter's rite wakes rise dressed as the Sentinel (blackstone and
  iron, glowing seams, a visor), the Eldest (deepslate with gold-lit carvings and moss) or the Seraph
  (white plating, violet light along the edges, a visor, lit horns). Same silhouette, same hit boxes -
  every style is checked against the plain giant of every land - other stone. The Titan is never dressed.
- **Music discs**: every colossus leaves its own theme behind when it falls, the Titan too - seven discs
  for the jukebox (Jukebox/Note Blocks volume slider).
- **The Hall of Wakers** at the back of the Almanac's first chapter: the supporters who chose to be named.
- The kingdom greets its wakers: the king's audience, a word at the traders' stalls (same prices for all),
  a salute from the guards.
- A supporter's Horn of Waking sounds in the colour of their aura.
- A colossus remembers who woke it (`Waker` in its data).

### Changed
- The glowing veins are drawn from their own random stream, so a styled giant weathers exactly like the
  plain one. Giants saved by beta.1 may show a different pattern of veins after the update; nothing else.
- The music themes are also registered as `record.colossus.<kind>` sound events for the discs.

## [0.1.0-beta.1] - 2026-09-05

The first public build, for NeoForge 1.21.1. Everything below is new.

### Colossi
- Six kinds of giant - Stone, Earth, Sand, Ice, the Sea, the Grove - each with its own body shape, glowing
  rune veins, two or three signature moves, a battle theme and a victory theme. A colossus is built from
  the blocks round the shrine that wakes it.
- Twenty attacks - the shared ten (stomp, swipe, slam, boulder, roar, uproot-and-throw, charge, leap,
  rubble rain, grab and hurl) and the signature moves (frost breath, ice spikes, sandstorm, sand geyser,
  tidal wave, water jet, grasping roots, spore cloud, rockfall, quake) - three phases, terrain-tearing
  craters, trampling, wading through water, climbing out of holes and off the edge of the End islands.
- Cores as weak points: loud and bright when hit, more damage taken there, the giant cannot die until
  enough of them are broken. Health floor while cores stand.
- Awakening: the giant rises out of the ground shedding earth. Death: half a minute of collapse, limb by
  limb, into a mound of its own blocks, with the crack echoing across the land.
- Custom boss bar carved in stone, filled with runes in the kind's colour, one glowing socket per core;
  the Titan has its own void-river bar with a crown.
- Camera shake, footsteps, dust and rune particles (all in-mod, no particle library).

### Rites, shrines and items
- Six shrines (Standing Stones, Barrow, Sand Tomb, Frost Cairn, Sunken Shrine, Overgrown Sanctum), each
  with an Altar of the Sleeper on a dais.
- Rite: Sleeper's Ember + Rune of the land + the land's gift, then the Horn of Waking. A 220-tick
  ceremony unique to every kind, then the giant rises 36 blocks past the altar.
- Items: Colossus Heart, six Sigils, Colossus Hammer (3D model, dive slam, half fall damage), Horn of
  Waking (found in vaults), six Runes, Sleeper's Ember, Key of the Titan, Void Sigil, Hourglass of
  Restoration, Heart of the End, Dead Letter, Waker's Almanac, four spawn eggs.
- Hourglass of Restoration: the whole fight is recorded block by block and put back exactly.
- Heart of the End: eat one for two more hearts, up to five; kept across deaths.

### Dungeons and mobs
- Sleeper's Vault (embers, runes, the Horn, arrow traps, thrall spawners), Drowned Cistern, Ember Forge
  (a Rune Sentinel guards the master's vault) and the Void Reliquary in the End (the Void Sigil).
- Custom mobs with their own skins, garb and synthesized sounds: Stone Thrall (and the Hollow Thrall of
  the End), Ember Wraith, Rune Sentinel, Drowned Keeper. Rare natural spawns by night: thralls in
  ruins, wraiths in deserts and badlands, keepers in swamp, mangrove and river water.

### Story and world
- Dead Letters: found in ruin and vault chests, written for the place they were found - the nearest
  shrine, vault, dungeon or kingdom, with paces, winds, the exact offerings and a compass on the page.
  Five writers. Optionally written by Gemini about your world's real places and events (`[letters]`
  config; key stays on the server; template fallback).
- Letters read aloud: with the key, every new letter gets a voice in its writer's own manner (Gemini
  TTS - a weary miner, a quiet walker, an old monk, an excited child, a gruff sergeant), stored in the
  world so it is only made once. The letter reads itself when opened (client `readLettersAloud`), the
  words light up as they are spoken, a horn on the page plays, pauses and stops; a letter stays shut
  for the minute its voice is still being made. `voicedLetters`, `voiceModel`.
- The Waker's Almanac: a tabbed guide book given on first join (or crafted: book + amethyst shard).
- Ruins (cottage, watchtower, well, graveyard with crypt, camp, chapel, market, farm, palisade) with
  procedural weathering, and whole abandoned hamlets.
- Kingdoms: walled towns with moat, eight towers, barbicans, market, chapel, farms and a keep (great hall,
  throne, donjon, treasury). Guards (archer, knight, spearman), townsfolk with a custom trading screen
  (surveyor maps to shrines, vaults and the next kingdom; relics, tools, food, candles, books), a king
  who grants an audience with news of your world. Anger for theft and violence; succession when the
  king dies.
- The Titan: an End arena with the great altar and six lesser altars (two runes of each land), the
  Titan (800 HP, harder phases) that leaps from island to island after you, the Dragon Egg as the third
  offering (given back with the loot), the Titan's Gate that opens on the rim when it falls and carries
  you to your bed; a new rite closes it. Dragon Egg safety (indestructible, a new one per dragon;
  toggles).
- 24 advancements in their own tab; creative tab.
- Config: `[colossi]`, `[letters]`, `[rites]` (cost per offering type, multipliers, Titan toggles),
  `[titan]`; client: camera shake, boss music.
- `/wakingworld` operator commands, including `cine` (the trailer camera: loads the stage first, then
  flies you through a scene as a spectator).
- Recommended shader settings for Complementary Reimagined r5.9 + Euphoria Patches 1.10.0 in
  `docs/shaders/`.
