# Titan's Void Spear, round 3: charge, combos, relics

Version 2 (18 Dec 2026, evening): every finding of the two critics is answered in section 7. Version 1 is kept beside this file as
`PLAN-TITAN-SPEAR-3.v1.md` for the record; this file replaces it.

## 0. Header

This plan is an addendum to `docs/PLAN-TITAN-SPEAR-2.md` (R2) and `docs/PLAN-SPEAR-SIGILS.md` (SIG). It was read against branch
`titan-spear` at 46ab2c0. The rules of rounds 1 and 2 and of the sigils still bind. Where this plan changes one, it names it:

- **R2 2.1, "every ability adds a 10-tick global lock".** Kept, except that a *different* ability used inside the combo window skips it (3.3).
- **R2 2.3, targets.** Replaced by section 3.5. R2's "movement follows damage" gets stricter: a mob that is hittable only since round 3
  (not an `Enemy` and not targeting the holder) is never moved before a hurt on it lands (3.5).
- **R2 2.4, "at most 2 per use".** Now at most 2 `SpearFx` per use, except: the Volley sends one per volley (at most 4) plus
  `ELEMENT_APPLY`, the overcharged Chain adds one `CHAIN_GROUP`, and `SOUL` is batched (3.8).
- **R2 2.4, "Peak 2.2 blocks/tick and <= 50 airborne ticks stay under vanilla's checks".** Now the peak is 4.0 blocks/tick, and the sag
  rule (3.1) keeps vanilla's floating counter under 80.
- **R2 3, the wheel key.** The grave accent is replaced by V, under a new key id (3.4).
- **SIG Q1, "the Void Sigil is not socketable".** It now binds as a *relic*, not as an element. The six element sockets, their rims, inlays,
  glyphs, the rite of elements 0-5 and the 12 sigil sounds stay exactly as approved at the TEST5 look (3.7).
- **SIG Q16 (sounds on the owner's ElevenLabs plan).** It covered the sigil sounds only. Round 3's sounds are an open question (3.13).

The owner's public name is Lovkar. All files are in English. Paths are given from `src/me/lovkar/wakingworld/` unless they start with
`tools/`, `resources/` or `docs/`. Chunk R3a1 copies this file into the branch as `docs/PLAN-TITAN-SPEAR-3.md`.

## 1. Owner decisions (18 Dec 2026, binding)

These come from `titan-spear-test/FEEDBACK-TEST5.md`, "Owner answers (18 Dec 2026, about 19:08, binding for round 3)":

1. **Charge.** Full charge is at 3 s, longer than today. At full charge: Void Dash 8 -> 40 blocks, Void Chain 20 -> 64 blocks, Shard Volley
   1 -> 4 volleys, Rift Throw about 25 -> 150 blocks (less gravity on a full throw). Values scale with the charge between the minimum
   charge and full.
2. **Combos.** There is a combo window. For 1.5 s after an ability, the next (different) ability fires at once: no 10-tick global lock, a
   shorter charge, and it may cut short a move (Sky Slam's lift -> Void Dash). Wheel key V: tap = next ability, hold = wheel. Each ability
   keeps its own cooldown.
3. **Void Sigil: overcharge.** It is given to the spear at a Sigil Altar. After that, holding past full charge gives a stronger version of
   each ability, with a longer cooldown: Dash leaves a rift behind it, Chain grabs a group, Volley fires in a ring, a bigger Rift, a bigger
   Slam crater.
4. **Heart of the End** (the Titan's heart). It is given to the spear instead of eaten, and gives BOTH of these:
   - shorter cooldowns (all abilities -25 %);
   - life steal (10 % of the spear's damage comes back as health), with a cool animation: as if you steal someone's soul and it flies to you.
5. **Targets.** The spear hits all mobs, also animals, neutral mobs and golems. Still left alone: your own and tamed pets, villagers and
   traders, MineColonies citizens and visitors, the kingdom's people, players without PvP, armour stands, the spear_safe tag.
6. **Budget and timing.** Build now, overnight beside the hub. Spear lane cap 36 % (was 28 %), session cap 92 % (was 86 %).
7. **Release.** Round 3 goes into WW beta.10, one release with the whole spear. The pack waits for TEST6 and his look.
8. **Charge pose** (19:09, with the screenshot `feedback-charge-pose-2026-12-18.png`). His words: "Pa obrni spear da gleda v drugo smer ko
   chargaš" = turn the spear round while charging. In the third-person shot the violet blade points BACK over the shoulder and the grey
   butt cap points forward. The blade must point forward, where he looks. Check first person too.
9. **Shard Volley range** (19:12, "Pa da shard voley tudi ima daljši range"). The volley also reaches further with the charge. Default
   20 -> 60 blocks at full charge, and shards keep flying until their live range, scaled the same way. It is a config key, tuned at TEST6.

TEST5 look (19:49): the sigil screen, the rite at the altar, the element rims (also Void Dash's), `spearElementHalos`, the inlays and slot
glyphs and the 12 sigil sounds are approved as built. Round 3 keeps them unchanged.

## 2. Numbers

`f` is the charge fraction, from 0 at the minimum charge to 1 at full (3.1). `lerp(a, b, f) = a + (b - a) f`. Every value at f = 0 equals
today's, so a release at the minimum charge plays exactly as in TEST5 (except the Dash's fall protection, which now lasts until landing).

| Thing | Today (46ab2c0) | Round 3: formula | At f = 1 | Kind |
|---|---|---|---|---|
| Full charge | none (min only, `Ability.java:12-20`) | ticks held | 60 ticks | config `spearFullChargeTicks` 60 (20-200) |
| Min charge | Rift 10, Dash 6, Volley 8, Chain 6, Slam 12 | unchanged; 2 in a combo | - | constants (`Ability`, `SpearCharge.COMBO_MIN_CHARGE` 2) |
| Charge move speed | vanilla x0.2 | x `spearChargeMoveSpeed` while charging a Titan spear | 0.5 | config `spearChargeMoveSpeed` 0.5 (0.2-1.0) |
| Dash range | 8 (`SpearMotion.java:20`) | lerp(8, R, f) | 40 | config `spearDashRangeFull` 40.0 (8-64) |
| Dash speed | 1.6 b/t (`:22`) | lerp(1.6, 4.0, f) | 4.0 | constant `DASH_SPEED_FULL` 4.0 |
| Dash ticks | 5 (`:24`) | ceil(range / speed) | 10 | derived |
| Dash no-fall | until tick 26 (`:46`) | until 2 ticks after the first ground or fluid contact once the motion ended; at most 120 ticks after it | landing | constant `NO_FALL_CAP` 120 |
| Dash snap | tick 20, 4 dmg, r 2.5 (`:41`) | unchanged | 20 | constant |
| Chain range | 20 (`:193`) | lerp(20, R, f) | 64 | config `spearChainRangeFull` 64.0 (20-96) |
| Chain head speed | 2.5 (`:193`) | lerp(2.5, 4.0, f) | 4.0 | constant |
| Pull speed cap | 1.1 (`:202`) | lerp(1.1, 2.0, f) | 2.0 | constant |
| Pull ticks | 12 (`:204`) | round(lerp(12, 34, f)) | 34 | constant |
| Grapple speed | 1.2 (`:210`) | lerp(1.2, 2.0, f) | 2.0 | constant |
| Grapple ticks | 24 (`:211`) | round(lerp(24, 36, f)) | 36 | constant |
| Volleys | 1 | 1 + floor((N - 1) f) | 4 | config `spearVolleysFull` 4 (1-6) |
| Volley range | 20 (`:121`) | lerp(20, R, f) | 60 | config `spearVolleyRangeFull` 60.0 (20-96) |
| Shard live range | 30 (`:129`) | 1.5 x volley range | 90 | derived |
| Shard speed | 1.6 (`:127`) | lerp(1.6, 3.2, f) | 3.2 | constant |
| Volley spacing | - | volley v starts at tick 12 v | 0/12/24/36 | constant `VOLLEY_GAP` 12 |
| Rift speed | 2.5 (`ThrownTitanSpear.java:108`) | lerp(2.5, 4.0, f) | 4.0 | constant |
| Rift path limit | 30 ticks, about 65 blocks (`:111`) | max(65, lerp(65, R, f)) blocks as ticks | 150 (47 ticks) | config `spearRiftRangeFull` 150.0 (25-160) |
| Rift gravity | 0.05 (`:109`) | solved so a level throw lands at lerp(20.2, R, f) | about 0.00164 | derived (3.1) |
| Rift return | `clamp(d/1.4, 10, 36)` (`:653`) | `clamp(d/1.4, 10, 60)` | 60 | constant `RETURN_MAX` 60 |
| Frozen flight | - | a thrown copy whose entity has not ticked for this long is sent home | 100 ticks | constant `SpearBinding.STALE_THROWN` 100 |
| Thrown spear tracking | 8 chunks (`WakingWorld.java:92`) | 11 chunks | 176 blocks | constant |
| Combo window | - | from each use | 1.5 s | config `spearComboSeconds` 1.5 (0-5; 0 = off) |
| Combo grace | - | the server accepts a client's combo claim this late | 4 ticks | constant `SpearReady.COMBO_GRACE` 4 |
| Combo pose blend | - | blend from the live pose | 6 ticks | constant `SpearPoses.COMBO_BLEND` 6 |
| Overcharge hold | - | ticks past full | 20 | config `spearOverchargeTicks` 20 (10-100) |
| Overcharge cooldown | - | x scale | x1.5 | config `spearOverchargeCooldownScale` 1.5 (1.0-3.0) |
| Heart cooldown cut | - | x (1 - cut) | -25 % | config `spearHeartCooldownCut` 0.25 (0-0.5) |
| Life steal | - | share of health actually lost | 10 % | config `spearLifeSteal` 0.10 (0-0.5) |
| Life steal cap | - | HP per holder per 40 ticks | none | config `spearLifeStealCap` 0.0 (0-40; 0 = none, his answer) |

**Overcharge numbers** (pure constants in `SpearMotion` / `RiftMath`; they apply only at f = 1):

| Ability | Normal at f = 1 | Overcharged |
|---|---|---|
| Rift | pull r 7, burst r 5, burst 14 dmg, rift 50 ticks, pull cap 0.6 | pull r 10, burst r 8, burst 18, rift 60 ticks, pull cap 0.8 |
| Dash | 40 blocks, snap at tick 20 | 40 blocks; no snap; a rift at the start point pulls r 6 from tick 4 to 39, then bursts r 4.5 at tick 40 for 12 at the centre down to 6 at the edge |
| Chain | one target | the primary plus up to 4 more targets within 4 blocks of the hook |
| Volley | 4 volleys in a 60 degree cone | 4 volleys in a 360 degree ring, 5 shards 72 degrees apart |
| Slam | r 6 (water 3), `14 - 7d/6 + bonus` | r 9 (water 4.5), `18 - 9d/9 + bonus`, knockback x1.2 |

**Cooldown effects**, applied in this order by the pure `titanspear/SpearCooldowns.total(ability, mask, over, heart, miss)`:

1. base config seconds x 20, plus the dual-element surcharge (today `ElementHooks.cooldownTicks`, `ElementHooks.java:194`);
2. x `spearOverchargeCooldownScale` if overcharged;
3. x (1 - `spearHeartCooldownCut`) if the Heart is bound;
4. a Chain miss takes `min(Ability.CHAIN_MISS_COOLDOWN_TICKS = 40, result)`;
5. clamp to `SpearReady.MAX_COOLDOWN_TICKS` (`SpearReady.java:33`).

Example: Rift 8 s overcharged with the Heart = 160 x 1.5 x 0.75 = 180 ticks.

## 3. Features

### 3.1 Charge scaling

**Pure `titanspear/SpearCharge`** (no Minecraft classes):

- `int minCharge(Ability a, boolean combo)` returns `combo ? COMBO_MIN_CHARGE (2) : a.minCharge()`.
- `float fraction(int held, Ability a, boolean combo, int full)`:
  - returns -1 if `held < minCharge(a, combo)` (no release);
  - else `clamp((held - minCharge) / (float) (full' - a.minCharge()), 0, 1)`, where `full' = max(full, a.minCharge() + 1)`.
  - So in a combo the fraction starts at 2 ticks and reaches 1 that many ticks sooner.
- `boolean overcharged(int held, Ability a, boolean combo, int full, int over, boolean voidBound)` returns
  `voidBound && held >= full' - (a.minCharge() - minCharge) + over`.
- `int reconcile(Integer report, int reportAge, int serverHeld)` returns `serverHeld` when there is no report or `reportAge > 5`, else
  `clamp(report, serverHeld - 3, serverHeld + 3)` (`CHARGE_TOLERANCE` 3, `REPORT_MAX_AGE` 5).
- `float moveScale(double speed)` returns `(float) (clamp(speed, 0.2, 1.0) / 0.2)`, the factor applied to the movement input before
  vanilla's x0.2 (3.4).
- `double lerp(double a, double b, float f)`.

**Charge report.** The client and the server count use ticks separately, so on a long charge they can differ by a tick or two. A 40-block
dash would then end about 1.3 blocks apart on the two sides. To stop that:

- New C2S `SpearChargeReport(int held)` (varint).
- The client sends it from `ClientTickEvent.Pre` when the local player is using a Titan spear and `options.keyUse.isDown()` is false, with
  `held = player.getTicksUsingItem()`.
- It must go in Pre. Vanilla's `MultiPlayerGameMode.releaseUsingItem` sends `RELEASE_USE_ITEM` before the client's own `releaseUsing`,
  and `handleKeybinds` runs after Pre. One connection keeps the order, so the server reads the report before the release.
- **Report store.** A server class `titanspear/SpearChargeReports` holds `(held, gameTime)` per player UUID: `put(UUID, int held, long now)`
  and `Integer take(UUID, long now)` (returns the report only if its age is <= `REPORT_MAX_AGE`, and removes it). The payload handler and
  the probe both call `put`; `releaseUsing` calls `take` once. It clears on logout, death and server stop.
- The server's held count is `SpearCharge.reconcile(take(...), age, serverHeld)`.
- `TitanSpearItem.java:307` and `:403` then use `SpearCharge.minCharge(ability, combo)` in place of `ability.minCharge()`.
- If the report says the client fired (report >= min) but the reconciled count is below min, and the ability moves the player, the server
  sends `ABORT` (today it returns silently at `:307`).
- The client uses its own count. The server uses the reconciled one, which equals the report unless it was more than 3 ticks off.

**Rift Throw** (`entity/ThrownTitanSpear`):

- **At the throw.** `releaseThrow` passes `f`. Speed is `lerp(2.5, 4.0, f)` in place of `SPEED` (`:108`). Drag stays 0.99.
- **Path limit.** Turn `max(65, lerp(65, spearRiftRangeFull, f))` blocks into a tick count `n` with `speed (1 - 0.99^n) / 0.01 >= path`.
  That gives 30 ticks at f = 0 and 47 at f = 1 for 150. The `max` keeps a full charge from opening sooner than a tap when the key is set
  below 65. `maxFlight` replaces `MAX_FLIGHT` (`:111`) in `tickFlying` (`:450`).
- **Gravity.** `SpearMotion.riftGravity(f, rangeFull)` returns exactly 0.05 at f = 0. Otherwise it bisects (30 steps, gravity in
  [0.0005, 0.05]) for the gravity at which a level throw from 1.52 blocks above flat ground lands at `lerp(20.2, rangeFull, f)`. It uses
  the same per-tick step as the entity (move, then drag, then gravity). About 0.0192 at f = 0.1, 0.00377 at 0.5 and 0.00164 at 1.0.
  `getDefaultGravity()` returns the stored value.
- **Synced data.** New `DATA_GRAVITY` (float) and `DATA_OVER` (bool), so the client's interpolation and the rift size match.
- **NBT.** Keys "Gravity", "MaxFlight", "Over" (R3b, R3e) and "Relics" (R3a1). Missing keys load as 0.05, 30, false and 0, so old saved
  spears fly as before.
- **Loaded area (150 blocks).** Before each flight tick, if `!level.isPositionEntityTicking(BlockPos.containing(pos + motion))`, open the
  rift at the current position, as at the path limit. The ticking area is loaded, and the step is at most 4 blocks, so the move's
  `clip` never loads or generates a chunk. The rift's pull and burst work on entities in ticking chunks only, which is what we want.
- **Frozen flight.** A rift opened near the edge of the ticking area lives 50-60 ticks and returns for up to 60 more. If the holder moves
  away meanwhile, the spear's chunk can drop from entity-ticking to loaded-only: the entity simply stops ticking, no
  `EntityLeaveLevelEvent` fires, and `parkInFlight` never runs. So:
  - `SpearBinding` gets a second map, `FLIGHT`: copy key -> (thrown entity, server tick of its last own tick), touched every tick by a
    non-LYING thrown spear and removed when it is caught, lies down or leaves the level.
  - The ledger tick (every `LEDGER_INTERVAL` 20) sends home every copy whose `FLIGHT` entry is older than `STALE_THROWN` (100) ticks:
    it sets the entity's stack to EMPTY first (so `SpearGuard.onLeave` counts no loss), discards the entity, and reminting through
    `TitanSpears.remint` gives the copy to its holder if he is online and alive. If he is not, the copy is parked as a lying copy at the
    entity's position (`SpearGuard.parkInFlight`), and the existing lying rules take over.
  - No ticket is added and no chunk is loaded: decision 7.
- **Tracking.** `clientTrackingRange(8)` becomes 11 (176 blocks). The effective range is still capped by the server's view distance: with
  view distance 8 the holder stops seeing a rift beyond 128 blocks, and nothing breaks.
- **Return.** `RETURN_MAX` 36 -> 60. `canReturn` (`:639`) on a thrown spear uses `THROWN_GONE = max(96, spearRiftRangeFull + 26)`. The
  lying-spear recall keeps `GONE_DISTANCE` 96 (`:127`), so `spearbound` does not change.
- **Far cue.** When the burst happens more than 64 blocks from the holder, the server sends the holder the existing `burst` sound, placed
  16 blocks from him towards the rift, at volume 0.6. Without it a far rift would be silent (a sound carries 16 blocks per volume).
- **Client draw.** `FxRenderer.GONE` (96, `client/fx/FxRenderer.java:39`) gets `GONE_OWN` 176 for effects whose owner is the local player.

**Void Dash** (`skill/Dash`, `SpearMotion`):

- The f = 0 functions stay. New overloads: `dashDistance(f)`, `dashSpeed(f)`, `dashTicks(f) = ceil(range / speed)` and
  `dashVelocity(dir, tick, length, speed, ticks)`. The exit tick still gives `DASH_EXIT_SPEED` 0.3 when the planned length reaches the full
  range (`:73`).
- `Dash.plan(level, player, f)` walks `CLIP_STEP`s to the range (`Dash.java:66-76`). It stops at a wall, as today, and also at the first
  step where `SpearReach.loaded(level, pos)` is false. That helper is new, in `titanspear/SpearReach`: `level.isLoaded(pos)` on both sides,
  plus `isPositionEntityTicking` on the server.
- **Fall protection until landing.** A full dash runs 40 blocks along a pitch clamped to 30 degrees, and `Dash.plan` flattens only a
  downward look on the ground, so looking up from flat ground climbs about 20 blocks; the player lands near tick 37, after R2's fixed
  tick 26 window. So:
  - pure `SpearMotion.noFall(int t, int motionEnd, int landedAt)`: true while `landedAt < 0 && t <= motionEnd + NO_FALL_CAP (120)`, or
    while `landedAt >= 0 && t <= landedAt + 2`;
  - `Dash.Run` records `landedAt`, the first tick after `dashTicks` at which the server sees the player `onGround()`, in water or lava, on
    a ladder or gliding; `noFall(now)` asks the pure rule with `motionEnd = dashTicks`; `over(t)` is true once that rule is false and the
    snap is done, so `Run` stays in `RUNNING` until the landing and `SpearSkills.onFall` still cancels;
  - the same rule protects a cut skill (3.3), with `motionEnd` = the cut tick.
- `Dash.Run`:
  - sweeps on ticks 1..`dashTicks`;
  - the snap stays at `SNAP_TICK` (`:157`) at the planned end;
  - `moving()` is true while `t <= dashTicks`. Today it is not overridden; it is needed for cuts (3.3).
- **Fx.** The `DASH` fx gains `ticks = {dashTicks, round(1000 f)}`. `client/fx/effects/Afterimages` takes its ghost count
  `clamp(round(length / 1.6), 4, 12)` and spacing `length / ghosts` from the fx (today `GHOSTS` 4 x `DASH_SPEED`, `:31`, `:110-115`), and
  `SpearPoses`' DASH beat lasts `dashTicks + 6` (today `DASH_TICKS`, `:319`, `:399`). The holder's own client uses its own planned values.
- **Anti-cheat.** Vanilla's "moved too quickly" check allows about 100 blocks squared per move packet. 4.0 b/t is 16, and the elytra and
  Riptide go faster. Vanilla's floating kick: `aboveGroundTickCount` > 80 (scaled by the gravity attribute) while each move packet has
  dy >= -0.03125, no blocks round the player, and flight not allowed; any tick on the ground or with dy < -0.03125 resets it.
  - **Sag rule.** `SpearMotionClient` mirrors vanilla's counter: it counts every client tick that is airborne with
    `dy >= -0.03125`, whatever the mode, and resets on the ground or on any tick with `dy < -0.03125`. It acts only while a spear mode or
    its fall-protection tail is active.
  - From a count of 60 on, it sets the next tick's y velocity to -0.0625 at the first tick whose planned y velocity is below 0.1 (a hang,
    a coast, a charge gap or a mode's end), so no rising tick is pulled down. At a count of 76 it does so whatever the plan (a forced sag;
    the HeadlessCheck below proves it never triggers with the defaults).
  - Pure `SpearMotion.sagCounter(int count, boolean airborne, double dy, double plannedVy, boolean spearActive)` returns the next count and
    whether to sag, so the rule is tested headless.
  - The worst combo chain (Slam lift and hang 16 + a 2-tick charge + Dash 10 + a 2-tick charge + Chain grapple 36, plus the grapple's exit
    hop of up to about 15 rising ticks) gives sag points in the hang, the dash's coast and the charge gaps.

**Void Chain** (`skill/Chain`):

- **Plan.** `plan(level, player, f)` clips `lerp(20, spearChainRangeFull, f)` (`Chain.java:81`, `:84`, `:125`). The clip runs in 16-block
  segments and ends at the first segment whose end is not `SpearReach.loaded`. Entities are searched only up to the last entity-ticking
  point.
- **Timings.** `chainHookTick(d, speed)` overload with speed `lerp(2.5, 4.0, f)`: 16 ticks at 64 blocks. Pull cap `lerp(1.1, 2.0, f)`,
  pull ticks `lerp(12, 34, f)`, grapple speed `lerp(1.2, 2.0, f)`, grapple ticks `lerp(24, 36, f)`. A 64-block grapple at 2.0 b/t takes
  32 ticks, inside 36.
- **Fx.** `CHAIN_THROW` ticks gain a second value: `round(1000 f)`. The holder's client, which predicts the grapple, uses the server's f
  and not its own. `client/fx/effects/ChainFx` raises `MAX_LINKS` from 64 to 192 (`:36`), so links keep their 0.35 spacing up to 64 blocks
  (a 96-block chain set by config stretches them 1.4x).

**Shard Volley** (`skill/Volley`):

- **Count.** `volleys = 1 + floor((spearVolleysFull - 1) f)`. With the default 4: 1 below f = 1/3, 2 below 2/3, 3 below 1, and 4 at 1.
- **Ranges.** Range `lerp(20, spearVolleyRangeFull, f)`. Live range 1.5 x range (`Volley.java:197`). Shard speed `lerp(1.6, 3.2, f)`,
  so `hitTick` gains a speed argument.
- **Timing.** Volley `v` starts at tick `12 v`. Its shards fire at `12 v + waveTick(s)` (`SpearMotion.java:160`: 0, 0, 4, 4, 8).
- **Targets.** `pick` (`Volley.java:105-118`) runs again at each volley's start, from the holder's eye and look *at that tick*, so he can
  sweep his aim between volleys. Dead and spared targets drop out.
- **Priority.** Hitting all mobs puts herds in the cone. `pick` sorts candidates by tier, then by distance:
  - tier 0: the entity under the crosshair (the first hittable entity the holder's look ray meets within the volley range);
  - tier 1: an `Enemy`, a mob whose target is the holder, or a player with PvP on;
  - tier 2: every other hittable mob.
  - The pure part, `SpearMotion.volleyOrder(tiers[], distances[])`, is tested headless.
- **Caps.** `MAX_PER_TARGET` 3 holds per volley (`SpearMotion.java:123`). There is no cap across volleys: four volleys on one boss are the
  reward for a full charge.
- **Cost.** `pick` runs the `clear()` line-of-sight test on at most 24 candidates (`LOS_CHECKS`), in the priority order.
- **Fx and finish.** One `VOLLEY` fx per volley, sent at its start tick. Sounds play at 0/4/8 of each volley. `ElementHooks.finish`
  (`:184`) runs once, at the last shard of the last volley.

**Fx reach.** New `WakingNet.sendSpearFxSpan(level, fx, a, b, mask, over)` sends to every player within 96 blocks of `a` or of `b`, using
the pure `SpearFx.spanReaches(Vec3 p, Vec3 a, Vec3 b, double r)`. `DASH`, `CHAIN_THROW`, `CHAIN_GROUP` and `VOLLEY` use it, with `b` set
to the far end. Without it, a 64-block chain seen from its target end would be missed.

### 3.2 Charge feedback

Today the cues come at the minimum charge (`client/TitanSpearClient.java:68`, `:297-311`, `:341-346`). Round 3 adds stages up to full and
an overcharge stage. All of it is client-only and reads the local count.

- **HUD charge ring.**
  - A new GUI layer `wakingworld:spear_charge`, registered above `VanillaGuiLayers.CROSSHAIR` (`RegisterGuiLayersEvent`).
  - A 24-segment ring of radius 9 px round the crosshair, filled with f in the ability's colour (`Ability`), with three pips at 1/3, 2/3
    and 1. The thirds are the Volley's thresholds and the same stops for the others.
  - With the Void Sigil bound, an outer 12-segment ring of radius 12 fills over the overcharge ticks after full and turns white-violet
    when ready.
  - **No rotated sprites.** The rings are baked as axis-aligned frames (`charge_ring.png`: 25 frames, 0-24 lit segments, pips included;
    `charge_ring_over.png`: 14 frames, 0-12 lit plus a "ready" frame). Each frame is drawn unrotated at integer GUI pixels, tinted with the
    ability colour, so the pixel art stays on its grid. The pure `client/spear/ChargeRing.lit(f)` = round(24 f) and
    `overLit(ticksPastFull, over)` choose the frame.
  - It is hidden with F1, in spectator, and when the client key `spearChargeRing` is false.
- **Sounds.** `charge_hum` (a loop) starts at the minimum charge, with pitch `0.8 + 0.5 f`. `charge_stage` plays at 1/3 and 2/3,
  `charge_full` at 1. With the Void Sigil bound, `overcharge_hum` replaces the hum after full, and `overcharge_ready` plays when over. The
  existing `charge` and `ready` cues stay.
- **Body.**
  - Charge embers grow from x1 at the minimum to x2.5 at full, for every viewer. Remote players' `getTicksUsingItem()` counts on the client.
  - The vein pulse (`SpearPoses.veinTint`) speeds up from 1 Hz to `1 + 2 f` Hz.
  - The FOV push grows from 8 % to `8 + 6 f` %, under `spearScreenEffects` and vanilla's FOV-effects slider.
- **Markers** (holder only, client key `spearChargeMarkers`), drawn with `FxRenderer` pieces each tick while charging:
  - **Dash:** a ring decal at `Dash.plan(f)`'s end and a faint line to it.
  - **Chain:** a hook glyph where the client-side ray (same range and loaded-area limits) meets a block or entity. The server's plan
    decides; the marker is a guide.
  - **Rift:** the trajectory is simulated with `riftGravity(f)` and the throw speed (at most 47 steps, one clip each). A ring is drawn where
    it lands, or a small rift glyph where the path limit ends it in mid-air.
  - The Volley and the Slam get no marker.

### 3.3 Combo window

**Data.** `SpearReady` (`titanspear/SpearReady.java`) becomes a record with these fields:

- `List<Long> readyAt` and `long lockUntil` (as today);
- `int lastAbility` (-1);
- `long comboUntil` (0; 0 means no window);
- `List<Integer> spans`, the cooldown total each ability got, for the client's wipe.

The two-argument constructor stays and delegates with the defaults. Codecs are covered in 3.9. `SpearReady` reads no config: everything
config-dependent is passed in.

**Rules (pure, in `SpearReady`).**

- `used(ability, now, total, comboTicks)` writes `readyAt`, `lockUntil = now + LOCK_TICKS`, `lastAbility`,
  `comboUntil = comboTicks > 0 ? now + comboTicks : 0` and `spans[ability] = total`. The three-argument `used(ability, now, total)`
  stays and means `comboTicks` 0.
- `boolean comboWindow(Ability ability, long start, int grace)` is true when `comboUntil > 0`, `ability.ordinal() != lastAbility` and
  `start <= comboUntil + grace`. `start` is the tick the use began (`now - held`), so the window is judged at the *start* of the use and a
  combo ability may still be charged to full.
- `check(ability, now, boolean combo)`: `combo` skips BUSY; COOLING always applies; the same ability as `lastAbility` is BUSY inside the
  lock whatever `combo` says. The two-argument `check(ability, now)` stays and means `combo` false, so the pin at
  `HeadlessCheck.java:904` (Dash 5 ticks after a Rift is BUSY) stays true as written.

**Who decides that a use is a combo.** The client and the server see each other's state about one round trip late, so the client
decides and the server checks:

- The client keeps its own record of its last accepted release: `client/spear/SpearComboClient.lastUse(ability, gameTime)`, written in
  `clientRelease`. Its combo is open for a use of `ability` starting at `start` when `spearComboSeconds > 0`, the ability differs from
  the recorded one and `start <= recorded + comboTicks`. It does not wait for the stack's synced `SpearReady`.
- Every use of a Titan spear in the main hand sends a new C2S **`SpearUseIntent(byte ability, boolean combo)`** from the client's
  `TitanSpearItem.use`, before vanilla's use packet (the client's `use()` runs inside `MultiPlayerGameMode.useItem`'s prediction lambda,
  before the packet is sent; the builder confirms this in the 1.21.1 sources). `ability` is the one the client fires (below).
- The server stores the intent per player with its game time (`TitanSpears.INTENTS`, age <= 5 ticks counts) and uses it at `use()` and
  at `releaseUsing`:
  - **Ability.** If the intent's ability differs from the stack's selection, `TitanSpears.applyUseIntent(player, stack, ability)` writes
    it onto the stack in hand after the same checks as `setAbility` (a working spear of this holder, not hollow, unlocked by the ledger),
    without `SET_GAP` and without the lock check (the use's own refusal checks the lock). A refused intent leaves the selection alone.
  - **Combo.** `combo = intent.combo && spearComboSeconds > 0 && ready.comboWindow(ability, start, COMBO_GRACE 4)`. The server's grace
    of 4 ticks covers jitter, so a client's honest claim is always accepted. A claim the server does not accept makes the use BUSY, and a
    moving one is answered with `ABORT` after the server has cut its own running moving skills (the client already cut its own).
  - No intent (an old client cannot connect: registrar "2") means no combo and the stack's selection.
- **The client fires what it shows.** On the client, the main hand's ability is `SpearKeys.displayed(stack)` (the pending pick first),
  through `WakingWorld.hooks.spearUseAbility(stack)` (a new default method of `ClientHooks`, implemented in `client/WakingWorldClient`): in `use()`, `refusal`, `clientRelease` and `SpearAnim`'s charge pose
  (`SpearAnim.java:239`, `:291`). The pure `WheelMath.useAbility(Ability pending, Ability selected)` returns `pending != null ? pending :
  selected` and is tested. So "Slam, V, V, click" fires the second pick on both sides even when the server dropped the second
  `SetSpearAbility` by `SET_GAP`.

**Switching during the lock.** `TitanSpears.setAbility` (`:766`) allows a change while `lockLeft > 0` when `comboUntil > now`.
`SpearKeys.pick` allows it while the client's own combo record is open. A V press while the item is in use cancels the charge (3.4).

**Shorter charge.** In a combo the minimum charge is 2 ticks (`SpearCharge.COMBO_MIN_CHARGE`).

**Cut.** One rule on both sides, known at release: **every combo release of a moving ability (Dash, Chain, Slam) cuts every running
moving skill of that player first**, whatever the chain then hooks (PULL, REEL, GRAPPLE or MISS).

- Server: `SpearSkills.cut(player, now)` calls `cut(t)` on each running skill whose `moving()` is true:
  - **Slam** (`skill/Slam`): no dive and no impact. `SLAM_IMPACT` is never sent.
  - **Chain** (`skill/Chain`): the existing private `end(t)` (`:347`) sends `CHAIN_END`, then the run stops pulling or grappling.
  - **Dash:** the travel stops. The snap still fires at `SNAP_TICK`, at the point reached.
  - A cut skill keeps fall protection by the landing rule (3.1), with `motionEnd` = the cut tick.
- Client: `clientRelease` of a moving ability with the combo open calls `SpearMotionClient.cut()` (`endGrapple()` if grappling, mode
  NONE) before the new motion starts. `busy()` (`:105-107`) does not block a combo release; outside a combo it blocks as today.
- Volley and Rift move nothing, so they cut nothing. A Volley during a Dash simply fires.

**Refusals.** The "a moving skill is refused while another is moving" rule (`TitanSpearItem.refusal`, `:194-217`) applies only outside a
combo. The Slam still needs ground.

**Feedback.** A small arc under the crosshair shrinks over the window, in the colour of the selected ability if it differs from the last
(R3f). `combo_chime` plays when a combo use starts and `combo_cut` when a move is cut. Action-bar hint "Combo!" once per session.

**Rift ends a chain.** The thrown spear leaves the hand, so no further ability fires until it is back.

**Combo pose.** In a combo the charge pose blends from the pose the hand shows when the use starts (the live beat), not from REST, over
`COMBO_BLEND` 6 ticks, while the release gate stays at 2 ticks. A release before the blend ends starts its beat from the pose the blend
reached (3.6, `from`).

### 3.4 Wheel key V and charge handling

- `SpearKeys.WHEEL` (`client/spear/SpearKeys.java:53`) becomes
  `new KeyMapping("key.wakingworld.spear_power_wheel", KEYSYM, GLFW_KEY_V, CATEGORY)`.
  - A new id is needed. Every existing `options.txt` already stores the old id with the grave accent (the owner's instances and the
    pack's list, R2 line 113), and a default only reaches a mapping that has no stored value.
  - The old id `key.wakingworld.spear_wheel` is removed with its lang line (`en_us.json:598`). The behaviour does not change: tap = next,
    hold = wheel; sneak + scroll stays under `spearSneakScroll`.
- **Conflict context.** `SPEAR_IN_HAND.conflicts(other)` returns `other == this` only (today `other == this || other == IN_GAME`). The
  Controls screen then shows no red conflict with Ars Nouveau's and Occultism's V, which are `IN_GAME`.
  - NeoForge clicks every mapping whose context is active, so with the spear in hand their V is clicked too. Ars's and Occultism's V
    are expected to act only with their own items in hand; nothing in this repo can prove it. TEST6 look item.
- **Pack note** for the orchestrator to pass to the pack session: the pack's `options.txt` line for `key_key.wakingworld.spear_wheel` is
  now dead. The new id defaults to V, and nothing needs to be set.
- **Charge move speed.** While the local player charges a Titan spear (and is not a passenger), `MovementInputUpdateEvent` multiplies
  `leftImpulse` and `forwardImpulse` by `SpearCharge.moveScale(spearChargeMoveSpeed)`. The event fires before vanilla's x0.2 in
  `LocalPlayer.aiStep`, so the net speed is `spearChargeMoveSpeed` of walking (default 0.5). Movement is the client's; the server checks
  nothing new. Sprinting stays off while using, as in vanilla.
- **Charge cancel.** A V press while charging a Titan spear cancels the charge: no release, no cooldown, no lock.
  - Client: send C2S `SpearChargeCancel`, then `player.stopUsingItem()` (no release packet is sent), then `options.keyUse.setDown(false)`
    so a still-held right button does not restart the charge until it is pressed again. The wheel `select` sound plays at pitch 0.7; no
    action-bar line.
  - Server: if the player is using a Titan spear, `player.stopUsingItem()`. A release packet that follows finds no use and does nothing.
    `SpearChargeReports` drops the player's report.
  - Holding V while charging opens nothing.

### 3.5 Targets

`SpearTargets.roleOf` (`titanspear/SpearTargets.java:60-84`) becomes:

1. Line 61 is unchanged (self, dead, spectator). New: the holder's vehicle and his passengers -> NONE.
2. Line 62 is unchanged: `spear_safe` -> NONE.
3. Lines 63-66 are unchanged: bosses -> BURST_ONLY.
4. Lines 69-70: remove `(e instanceof AbstractGolem && !(e instanceof Enemy))` and the bare `e instanceof Allay`. Keep `AbstractVillager`
   (villagers and wandering traders), `ArmorStand`, `GuardEntity`, `KingEntity` and `TownsfolkEntity`. Add an `Allay` whose brain has
   `LIKED_PLAYER` -> NONE (it is someone's pet). A wild allay is hit.
5. Lines 71-72 are unchanged (tamed and owned pets; tamed horses are `OwnableEntity`).
6. Line 73 is unchanged (MineColonies citizens and visitors).
7. New: a mob carrying a player passenger takes that rider's role when the rider is NONE (no hitting a PvP-off player's mount).
8. New, behind `spearSparesNamedMobs` (default false): a non-`Enemy` mob with a custom name or on a lead -> NONE.
9. Lines 74-79 are unchanged (players).
10. Lines 80-83 become: `if (e instanceof Mob mob) return WakingConfig.spearHitsAllMobs() || e instanceof Enemy ||
    mob.getTarget() == thrower ? Role.PULL : Role.NONE; return Role.NONE;`. Non-mob living entities stay NONE.

So pigs, cows, fish, bats, wild wolves, endermen, piglins, iron and snow golems (player-built included) and wild allays become PULL. Neutral
mobs will turn on the holder, as in vanilla. `spared` (`:93-98`) follows `roleOf` and needs no change. `spearHitsAllMobs` (default true) is
the kill switch back to the old rule.

**No pull before a hurt for the newly hittable.** Claim and colony protections often refuse damage only in `LivingIncomingDamageEvent`,
which a pull cannot see. R2 accepted the rift's pre-damage pull for hostiles only. So:

- New `SpearTargets.pullableBeforeHurt(LivingEntity e, Entity owner, DamageSource source, int refusedId)`, the one filter for every pull
  that happens before damage: role PULL, `e.getId() != refusedId`, `!e.isInvulnerableTo(source)`, `!HubZone.refusesDamage(e, source)`,
  and the target is a player (PvP on), an `Enemy`, or a mob whose target is the holder.
- `ThrownTitanSpear.pull` (`:553-575`) uses it in place of its inline filter (R3a2). The overcharged Dash's rift uses it (R3e).
- Animals, golems and neutral mobs that are not targeting the holder take the rift's burst and are pushed only by a hurt that landed.
- The overcharged Chain group hurts each extra first and pulls only on a hurt that landed (3.7).

### 3.6 Charge pose flip

**Cause.** The javelin pose sets `ARM_X = -2.9` (`client/spear/SpearPoses.java:170`; Slam `-3.05` at `:194-195`). `SpearRig.mainArm`
applies it as `xRot` (`client/spear/SpearRig.java:41`).

- A ModelPart rotates Z * Y * X, so X is applied first, about the shoulder's side axis. An arm raised by about pi about X turns its whole
  frame over.
- The item's long axis is perpendicular to the arm and pointed forward at rest, so after the turn it points back. The blade angle above
  forward is roughly `-ARM_X`, and at -2.9 the blade points backwards and a little up, as in his screenshot.

**Fix.** Raise the arm by abduction (`ARM_Z`), which turns about the forward axis and keeps the item's long axis forward. This is the
evoker's raised arm (`zRot` 2.356).

- Javelin settled pose (all abilities except Slam): `ARM_X +0.35` (the hand a little behind the shoulder), `ARM_Z 2.4`, `ARM_Y 0`. The
  other arm keeps `OFF_X -1.2`, `OFF_Y 0.55`, `LEAN -6`.
  - Worked through the rig, the blade is then about 17 degrees from straight ahead, tip up and slightly outward.
  - The builder may tune within `ARM_X` 0.2-0.5 and `ARM_Z` 2.2-2.6 to meet the test.
- Slam settled pose: main arm `ARM_X +0.2`, `ARM_Z 2.6` (about 11 degrees from forward). The other arm stays raised (`OFF_X -3.05`); it
  holds nothing.
- `charge()` (`:208-212`) blends `ARM_Z` with the rest. `SpearRig.mainArm` already applies `side * ARM_Z` (`:45`), mirrored for the left
  hand. The normal charge blend keeps its length `max(4, min)` ticks; with `ARM_Z` 0 -> 2.4 over at least 6 ticks of easeOutCubic it moves
  under 3.5 degrees per 0.05-tick step, inside the jump rule (every charge in `Ability` has a min of 6 or more).
- **Beats start from the pose at release.** `SpearPoses.beat` gains a `Pose from`, the pose the hand showed when the beat began
  (`SpearAnim` snapshots it). Each beat's t = 0 keys read `from` instead of `REST` or a constant, so no release jumps. For a normal
  release `from` is the settled pose (plus the tremble).
- **Release beats.** THROW, DASH, VOLLEY and CHAIN key `ARM_Z` from `from` down to 0 by tick 3. The throw becomes an overarm swing from
  up-and-out to forward, with no flip.
- **The Slam beat is separate.** It holds the settled arm through the lift and hang (`slamHeld`, `:524`): `ARM_Z` follows the existing
  `ARM_X` track, held at the settled value until `SLAM_DIVE_START` and down to 0 by `SLAM_DIVE_START + 3`, together with `ARM_X` -> -1.0
  (the chop). The spear stays overhead through the leap.
- **Pure check helper.** `SpearPoses.bladeDir(armX, armY, armZ)` applies Rx, then Ry, then Rz to the rest blade vector `(0, 0, -1)` in
  model space (forward is -Z, down is +Y) and returns it. HeadlessCheck tests it (section 4).
- **Rejected.**
  - `ARM_Y = pi` flips the blade too, but the throw must then spin the arm 180 degrees about the vertical in 2 ticks.
  - A `throwing` item-model override, as the vanilla trident uses, swaps at once while the arm is still blending, so the blade points back
    for the first half of the blend.
- **First person.** The settled first-person keys (`TX..RZ`, `:165-169`) sit on top of vanilla's `UseAnim.SPEAR` hand transform
  (`TitanSpearItem.java:163-164`) and the item's first-person display (rotation 0, -90, 25), which vanilla keeps blade-forward for the
  trident. The screenshot does not show first person.
  - The orchestrator checks first person on the TEST5 jar before or during R3p (one screenshot per ability while charging).
  - If the blade points forward there, first person is not touched.
  - If it points at the camera, the fix changes the first-person display rotation or the first-person REST and settled keys so that no
    blend crosses 90 degrees in any channel, and the jump rule (4 degrees per 0.05 tick) pins the first-person charge blend. A spin of the
    model by 180 degrees inside a blend is not allowed.

### 3.7 Void Sigil overcharge

**Relic storage.** Relics are kept out of every derived sigil value.

- `SpearSigils` (`titanspear/sigil/SpearSigils.java`) does **not** change. Its two-argument constructor builds every derived value
  (`socket`, `withSlot`, `sanitize`, `NONE`, `Copy.sigils()`, the ledger load at `:547`, `SigilScreen:192`); a third field would be reset to
  0 by each of them.
- The ledger copy (`titanspear/TitanSpearLedger.Copy`) gains its own field and key **"Relics"** (int: bit 0 = Void Sigil, bit 1 = Heart of
  the End), added to `fields()`; a missing key loads as 0. `Copy.relics()` reads it; `TitanSpearLedger.setRelics(c, relics)` writes it,
  and `TitanSpears.bindRelic` is its only caller. `setSigils`, `sanitizeSigils`, `socketSigil` and `assignSigil` never touch it.
- The stack mirrors it through a separate data component **`TITAN_SPEAR_RELICS`** (`Integer`, `Codec.INT`, `ByteBufCodecs.VAR_INT`),
  written by `TitanSpears.makeStack` and `refreshState` only when it differs, removed when 0 (the same pattern as the sigils' mirror at
  `TitanSpears.java:589-590`, `:681-684`). The ledger stays the truth (R2 2.2).
- The thrown spear carries its own "Relics" (NBT and a getter), set at the throw from the ledger copy.
- `SigEntry(time, element, holder)` (`TitanSpearLedger.java:99-110`) logs a relic with element 6 (Void) or 7 (Heart), and its comment says
  so.
- Relics travel with the copy through a hand-over, like sigils. The suggested price does not change.

**Binding at the Sigil Altar.**

- New C2S `RelicBegin(byte relic)`. `SigilSessions.tryBeginRelic(p, relic)` is `tryBegin` (`SigilSessions.java:311-335`) with an
  offering in place of an element:
  - the same gate, session, reach, `rite_active`, `restless` and `altar_blocked` checks;
  - `already_socketed` when the bit is set;
  - a new refusal `no_relic` when the player carries no `VOID_SIGIL` / `HEART_OF_THE_END`.
- `SigilRite.State` keeps one `int` offering: 0-5 elements, 6-7 relics. `commit` (`:541-567`) branches at the top:
  - for 6-7, `TitanSpears.bindRelic(server, copy, relic, p)` writes the ledger first (set bit, log, `saveNow`; on a failed save it puts
    the bit and the log back and rethrows, as `socketSigil` does);
  - then one item is consumed, then players are saved, the state refreshed, the fx sent and the advancement awarded, exactly as for a
    sigil;
  - a failed write consumes nothing.
- **Fx.** `SOCKET_START` / `SOCKET_END` / `SOCKET_ABORT` with `ids = {6 + relic, socketed, relics}` and element mask 0. Every client index
  that clamps to 0-5 (`SigilRiteFx`, `SigilScreen`, `ElementFx` lookups) handles 6-7 with relic colours: Void deep violet `0x7A3CFF`,
  Heart pale lilac `0xF0DCFF` with a white core. Indices 0-5 draw exactly as today.
- **State.** `SigilState` (`network/WakingNet.java:124`) gains `int relics`.
- **Screen** (`client/spear/SigilScreen`):
  - the six element sockets, their rims, inlays, slot glyphs, tooltips and the element rite stay exactly as approved at the TEST5 look;
  - two relic sockets are added, centres at (26, 26) and (118, 26), the stage's top corners (`STAGE_X/Y` 12, `STAGE_W` 120, `:71`), 24 px
    like the others (`:84`);
  - a glyph from the new `relic_glyphs` strip; empty, filled or "carried" states like the element sockets;
  - a click sends `RelicBegin`;
  - the tooltips use the new lang lines.
- **Sources.** The Void Sigil comes from the `chests/reliquary` loot table, and one goes into the Sigil Altar's recipe. The Titan's rite
  also takes one when `titanNeedsSigil` is on (`ritual/Rites.java:83`). A spear's Void Sigil is one more found in a reliquary.

**Overcharge.**

- When the Void bit is set and `spearRelics` is true, `SpearCharge.overcharged` decides at release with the reconciled count.
- **The over flag is part of tagging.** `SpearFx.tag(seed, mask, over)` keeps the low 57 bits of the seed, sets bit 57
  (`SpearFx.OVER_BIT`) when `over`, and puts the mask in the top 6 bits (`MASK_SHIFT` 58, unchanged). `tag(seed, mask)` stays and means
  `over` false. `SpearFx.isOver(seed)` reads it. Every send method of `WakingNet` (`sendSpearFx`, `sendSpearFxTo`, `sendSpearFxSpan`)
  takes `over` (old signatures delegate with false) and tags inside, so no send can set the bit afterwards. On the thrown spear the flag
  rides in `DATA_OVER`.
- Overcharge needs f = 1, so every overcharged version is also at full scale. Its cooldown is x1.5 (section 2).
- **Rift.** The pull and burst math of `ThrownTitanSpear.pull` and `burst` (`:553`, `:578`) moves into pure `titanspear/RiftMath`:
  - `pullStrength(d, R, resist, isPlayer, cap)`, with today's
    `(0.06 + 0.10 (1 - d/R)) (1 - resist) (player ? 0.5 : 1)`, capped;
  - `burstDamage(d, base, R)`, with `base max(0.5, 1 - 0.5 d/R)`;
  - `burstPush(d, R)`, with `1.3 (0.6 + 0.4 (1 - d/R))` and up 0.45.
  - The thrown spear calls it with R 7 / 5 / 14 / cap 0.6, or overcharged R 10 / 8 / 18 / cap 0.8, and the rift lasts 60 ticks in place
    of `RIFT_TICKS` 50 (`:114`).
  - **Client timings follow.** `ThrownTitanSpear.riftTicks(boolean over)`, `burstRadius(over)` and `pullRadius(over)` replace every use of
    `RIFT_TICKS` and `BURST_RADIUS` on the client, read with `DATA_OVER`: `RiftFx` (`:132`, `:136`, `:198`, `:217`, `:226`),
    `ThrownTitanSpearRenderer` (`:100-103`), `TitanSpearClient` (`:432`, `:542`), the pure `SpearFxMath` frame index (`:44-47`, which
    gains a `riftTicks` argument) and `SpearFxCommand` (`:204`). The burst, ring, rise and hum fade then match the server at 60. The rift
    fx scales by `radius / 7`.
- **Dash.** No snap. `Dash.Run` keeps running to tick 40 (and on to the landing, 3.1) and owns a small rift at the start point:
  - each tick from 4 to 39 it pulls the targets within 6 blocks that pass `SpearTargets.pullableBeforeHurt` towards the point
    (`RiftMath.pullStrength`, cap 0.6);
  - at tick 40 it bursts in radius 4.5 for `RiftMath.burstDamage(d, 12, 4.5)` (12 at the centre, 6 at the edge), at site
    `Site.DASH_SNAP` for the element riders; a burst pushes only a target it hurt;
  - the `DASH` fx carries the over bit. Other clients draw a rift at `a` for 40 ticks and its burst, with the existing `dash_rift` and
    `burst` sounds, using `rift_small.png`.
  - **The holder sees it too.** His client ignores his own `DASH` packets because it played its prediction at release. In
    `TitanSpearClient.fx` (`:98-103`), an own `DASH` whose seed has the over bit plays only the rift part (the rift at `a`, its 40 ticks,
    the burst and the sounds), not the dash trail again.
- **Chain group.** After the primary hook lands, the server picks up to 4 more targets within 4 blocks of the hook point with a clear
  line to it, tier 1 (`Enemy`, targeting the holder, PvP player) before tier 2, nearest first within a tier.
  - Each extra is hurt with `VOID_CHAIN` damage (`SpearMotion.CHAIN_DAMAGE` x `damageScale`, through `SpearSkills.hurt` and the element
    hooks at site `Site.CHAIN`). Only an extra whose hurt landed, whose role is PULL and that still lives is moved.
  - A PULL primary: those extras are pulled to the holder on the same pull timeline.
  - A REEL or GRAPPLE primary (heavy target or block): those extras are pulled to the hook point instead, so the holder arrives in the group.
  - New fx kind `CHAIN_GROUP` (16) with ids = the extras and ticks = {hookTick}, sent with `sendSpearFxSpan`. Clients draw a thinner chain
    from the hook to each extra.
- **Volley.** The ring: `pick` skips the cone test and takes targets all round, tier 1 before tier 2 (no crosshair tier). Shards leave 72
  degrees apart in yaw round the holder, then home. Same volley count (4 at full).
- **Slam.** Radius 9 (water 4.5); damage `18 - 9 d / 9 + bonus` (a new `SpearMotion.slamDamageOver`); knockback x1.2.
  - `SLAM_IMPACT` keeps `b = (radius, bonus, apex - land)` and gains `ids[0] = water ? 1 : 0`.
  - `SlamImpactFx` reads the water flag from ids when present and falls back to `radius < 4.5`. Without this an overcharged water slam
    (4.5) would draw land fissures.

### 3.8 Heart of the End

- **Binding.** Relic bit 1 at the altar (3.7). One `HEART_OF_THE_END` is consumed; the others can still be eaten
  (`item/HeartOfTheEndItem.java`). `spearRelics` false turns both relics' effects off without touching the ledger.
- **Cooldowns.** `SpearCooldowns` multiplies by 0.75 (section 2). The total is stored in `SpearReady.spans`, so the wheel and hotbar wipe
  starts full. `SpearKeys`' `cooldownTotal = max(ability.cooldownTicks(), left)` becomes `spans[ability]` when it is above 0 (R3a1 lands
  this line).
- **Life steal**, in a new server class `titanspear/SpearLifeSteal`. It hangs on the damage events, so it covers every path (abilities,
  element riders, splashes, bands and melee) with no per-skill code.
  - **Spear damage.** One of:
    - the source's type is one of `SpearDamage` `VOID_RIFT`, `VOID_DASH`, `VOID_SHARD`, `VOID_CHAIN`, `VOID_SLAM` or `SPEAR_ELEMENT`
      (`titanspear/SpearDamage.java:22-33`; never `VOID_RIFT_WILD`), with a `ServerPlayer` as the causing entity;
    - the source is vanilla's trident type and its direct entity is a `ThrownTitanSpear` (the Rift Throw's direct blow,
      `ThrownTitanSpear.java:485`), with its owner a `ServerPlayer`;
    - a player melee hit whose attacker holds a Titan spear in the main hand.
  - **Which relics.** A thrown spear (direct entity) uses its own saved "Relics". Otherwise `SpearSkills.relicsFor(player)` answers: the
    relics resolved into the running cast's `ElementHooks.Cast`, which gains a `relics` field set in `resolve` from the ledger copy, or
    those of the last cast within 60 ticks. Melee uses the main-hand stack's copy.
  - **Pre.** In `LivingDamageEvent.Pre` (as `ColossusEntity.java:1062` already listens), record `health + absorption` of the target, keyed
    by entity id, for spear damage with the Heart bound.
  - **Post.** In `LivingDamageEvent.Post`, `lost = max(0, before - (health + absorption))`, so overkill and armour count correctly. Then
    `heal = lost x spearLifeSteal`. When `spearLifeStealCap` > 0, the holder gets at most that many HP per 40 ticks; the default 0 means
    no cap, as the owner said.
  - **Heal.** The heals of a batch are queued and land 12 ticks after its `SOUL` is sent, with the wisp, then `player.heal(heal)` if he is
    alive. The queue clears on death, logout and dimension change. Spared roles are never hurt, so they give nothing.
- **Soul animation.** New fx kind `SOUL` (15), with `a` = holder, ids = up to 5 victims and ticks = 0 for a hit or 1 for a kill each.
  - **Batching.** The first stolen hit of a holder opens a 4-tick window; victims hit inside it join the batch (at most 5; more are healed
    but not drawn); at the window's end one `SOUL` is sent. So 5 hits in 4 ticks send one `SOUL` with 5 ids.
  - The client draws a soul wisp from each victim's chest to the holder's chest over 12 ticks. It is a Bezier ribbon (as
    `SigilRiteFx.path`) with a bright head and a fading tail, lilac and white (teal belongs to Sea).
  - A kill draws a wisp twice the size with a pale face-like smear at the head (two dark pixels in the sprite) and plays `soul_steal`.
  - On arrival there is a small flash ring at the holder's chest and `soul_take`.
  - The FX budget is 8 sprites + 1 ribbon per wisp. It obeys `MAX_FX` and the particle setting.

### 3.9 Save format and compatibility

| Data | Change | Old data loads as |
|---|---|---|
| `SpearReady` component | + `lastAbility` (`optionalFieldOf` -1), `comboUntil` (0L), `spans` (empty list); `STREAM_CODEC` adds the three | -1, 0, empty |
| `SpearSigils` component | no change | - |
| `TITAN_SPEAR_RELICS` component | new (int) | absent = 0 |
| Ledger copy | + "Relics" int, in `fields()` | 0 |
| `SigEntry` | element 6-7 = relics | unchanged |
| `ThrownTitanSpear` NBT | + "Gravity", "MaxFlight", "Over", "Relics" | 0.05, 30, false, 0 |
| `SpearFx` | kinds 15 `SOUL`, 16 `CHAIN_GROUP`; seed bit 57 = over; the random part is the low 57 bits (was 58) | - |
| Config | new keys, corrected to defaults by the spec | defaults |

Older jars ignore unknown fields inside a component record (`RecordCodecBuilder` skips extra keys), but not an unknown component type:
downgrades are not supported, as for every component added in R2 and SIG. The ledger keeps "Relics" whatever the stack says.

### 3.10 Network

- `registrar("1")` becomes `registrar("2")` (`WakingNet.register`, about `:418-441`). Old clients are refused at login with NeoForge's
  version message, not halfway in.
- New C2S `SpearChargeReport(int held)`. The handler calls `SpearChargeReports.put`.
- New C2S `SpearUseIntent(byte ability, boolean combo)`. The handler checks `ability` in 0..4 and stores it in `TitanSpears.INTENTS` (3.3).
- New C2S `SpearChargeCancel()`. The handler stops a Titan spear use (3.4).
- New C2S `RelicBegin(byte relic)`. Its handler checks `relic` in 0..1.
- `SigilState` + `int relics`.
- `SpearFx` kinds 15-16, `OVER_BIT`, `tag(seed, mask, over)`, `isOver`, `spanReaches`, `CHAIN_THROW` ticks[1] = f x 1000, `DASH` ticks
  = {dashTicks, f x 1000}, `SLAM_IMPACT` ids[0] = water. `MAX_LIST` stays 5 (`:41`).
- `sendSpearFx`, `sendSpearFxTo` and the new `sendSpearFxSpan`, each with an `over` overload, all tagging inside.
- R3a1 lands every record, codec, registration, constant and send method above at once, with handlers that store (report, intent) or
  only log (cancel, relic) until their chunk fills them. The parallel chunks then do not fight over `WakingNet.java`.

### 3.11 Client

- **`SpearMotionClient`:**
  - `startDash(player, start, dir, blocks, speed, ticks)` and a per-dash tick limit (today `DASH_TICKS + 1`, at about `:264-271`);
  - the grapple uses the speed and ticks from `CHAIN_THROW`'s f;
  - `cut()`;
  - the sag counter (3.1);
  - overcharged motion is the same as full.
- **`TitanSpearItem.clientRelease`** (`:400-418`) computes f with the client's own count and `combo` from `SpearComboClient`, cuts on a
  combo release of a moving ability, and passes the scaled plan.
- **`TitanSpearItem.use` (client)** sends `SpearUseIntent` with the ability `WakingWorld.hooks.spearUseAbility(stack)` and the combo flag.
- **`ClientTickEvent.Pre`** sends the charge report.
- **`MovementInputUpdateEvent`** scales the input while charging (3.4).
- Also: the GUI layer (3.2), the markers (3.2), the pose (3.6), the key and the cancel (3.4), the screen sockets (3.7) and the wisp (3.8).
- **Client config** (`[titan]` client section, `WakingConfig.java:486-503`): `spearChargeRing` (true), `spearChargeMarkers` (true). R3a1
  adds both; no other chunk edits the client spec.

### 3.12 FX and textures

These follow R2 6.1 and SIG: our own textures, nearest filtering by default, a `_smooth` twin of each glow for `spearSmoothGlow`
(`WakingConfig.java:491`), and every new PNG listed as **draft** in the texture sheet until the owner's look review. They are made by a
new `tools/textures/relic_fx.py` (Pillow and numpy, run with `python -P`), and its output is committed:

| Texture | Size | Use | Chunk |
|---|---|---|---|
| `textures/gui/spear/relic_glyphs.png` | 48x24 (2 glyphs x empty/filled/carried) | altar sockets | R3d (creates `relic_fx.py`) |
| `textures/fx/spear/rift_small.png` + `_smooth` | 32x32 | the over Dash's rift (a smaller twin of the rift disc); `DashFx` draws it | R3e |
| `textures/fx/spear/soul_wisp.png` + `_smooth` | 16x64 (4 frames) | wisp head | R3f |
| `textures/fx/spear/soul_kill.png` + `_smooth` | 16x64 | kill wisp head with the face smear | R3f |
| `textures/fx/spear/soul_ribbon.png` | 32x8 | wisp tail | R3f |
| `textures/gui/spear/charge_ring.png` | 500x20 (25 frames of 20x20) | HUD ring, 0-24 lit, pips baked in | R3f |
| `textures/gui/spear/charge_ring_over.png` | 364x26 (14 frames of 26x26) | overcharge ring, 0-12 lit + ready | R3f |

The chain group, the ring volley and the big slam reuse round-2 textures at other scales.

### 3.13 Sounds

- Round 3 needs 12 new sounds. The owner's ElevenLabs plan is used only when he asks for it, and his round-3 answers say nothing about
  sounds (SIG Q16 covered the sigil sounds only). So the takes are an **open question** (section 8): 12 sounds x 3 takes, about 1.65
  credits a take, about 60 credits.
- **Until he says yes, R3f makes its own placeholders** with a numpy synth (`tools/sfx`), marked draft in `CREDITS.txt`, mono OGG, with a
  seamless loop cut for the two hums. Builds never call a paid service.
- If he says yes, the orchestrator makes the takes into `titan-spear-sfx-3/` (the chosen take named in `CREDITS.txt`) and a short swap
  step replaces the placeholders; the ids never change.
- Ids are `wakingworld:item.titan_spear.<name>`, registered in `WakingSounds` and `sounds.json`, each with a subtitle.

| Name | Length | Prompt / synth target (one line) |
|---|---|---|
| `charge_hum` | 2.0 s loop | low dark resonant hum of a crystal spear gathering void energy, steady, seamless loop, no melody |
| `charge_stage` | 0.4 s | short rising glassy chime with a soft void whoosh, single hit |
| `charge_full` | 0.8 s | deep resonant crystal ring that locks into place, power fully charged, slight reverb tail |
| `overcharge_hum` | 2.0 s loop | unstable crackling violet energy hum, deeper and rougher than a charge hum, seamless loop |
| `overcharge_ready` | 1.0 s | sharp crystalline snap then a low distorted swell, dangerous power ready |
| `overcharge_release` | 1.5 s | heavy void energy discharge, deep boom with tearing glassy crackle, short tail |
| `soul_steal` | 1.2 s | ghostly breathy whoosh pulled out of a body, faint airy wail, dark and eerie |
| `soul_take` | 0.6 s | soft warm absorbing shimmer, a spirit sinking into a chest, gentle |
| `heart_bind` | 3.0 s | slow heavy heartbeat merging with a crystal resonance, rising then sealing, mystical |
| `void_bind` | 3.0 s | deep void drone pulled into crystal, rising pitch, ends in a clean glassy seal |
| `combo_chime` | 0.4 s | quick bright double tick, metallic and crisp, game combo cue |
| `combo_cut` | 0.5 s | short sharp air cut with a reversed whoosh, movement cancelled |

### 3.14 Config keys

New SERVER keys in `[titan]` (after `spearChainCooldown`, `WakingConfig.java:237-238`; the spec at `WakingWorld.java:183` syncs them to
clients), each with a comment and `wakingworld.configuration.<key>` + `.tooltip` lang lines:

| Key | Default | Range | Chunk |
|---|---|---|---|
| `spearFullChargeTicks` | 60 | 20-200 | R3a1 |
| `spearChargeMoveSpeed` | 0.5 | 0.2-1.0 | R3a1 |
| `spearDashRangeFull` | 40.0 | 8.0-64.0 | R3a1 |
| `spearChainRangeFull` | 64.0 | 20.0-96.0 | R3a1 |
| `spearVolleysFull` | 4 | 1-6 | R3a1 |
| `spearVolleyRangeFull` | 60.0 | 20.0-96.0 | R3a1 |
| `spearRiftRangeFull` | 150.0 | 25.0-160.0 | R3a1 |
| `spearComboSeconds` | 1.5 | 0.0-5.0 | R3a1 |
| `spearOverchargeTicks` | 20 | 10-100 | R3a1 |
| `spearOverchargeCooldownScale` | 1.5 | 1.0-3.0 | R3a1 |
| `spearHeartCooldownCut` | 0.25 | 0.0-0.5 | R3a1 |
| `spearLifeSteal` | 0.10 | 0.0-0.5 | R3a1 |
| `spearLifeStealCap` | 0.0 | 0.0-40.0 | R3a1 |
| `spearRelics` | true | - | R3a1 |
| `spearHitsAllMobs` | true | - | R3a2 |
| `spearSparesNamedMobs` | false | - | R3a2 |

New CLIENT keys (R3a1 only): `spearChargeRing` true and `spearChargeMarkers` true.

Accessors with no config loaded return the defaults, except the two switches `spearHitsAllMobs` and `spearRelics`, which return false
(ConfigCheck's rule, `tools/java/ConfigCheck.java:36-41`).

### 3.15 Lang lines (en_us)

R3a1 lands every line below (literal keys), except the key line and the two target config keys, which R3a2 lands. No later chunk edits
`en_us.json` except to fix a line.

- **Key** (R3a2). `key.wakingworld.spear_power_wheel`: "Spear power wheel (tap: next, hold: wheel, while charging: cancel)". The old
  `key.wakingworld.spear_wheel` is removed.
- **Wheel** (`en_us.json:398-409`):
  - `gui.wakingworld.spear_wheel.reach`: "Reach %1$s-%2$s blocks"
  - `gui.wakingworld.spear_wheel.volleys`: "1-%1$s volleys"
  - `gui.wakingworld.spear_wheel.relic.void`: "Overcharge: hold past full"
  - `gui.wakingworld.spear_wheel.relic.heart`: "Heart: cooldowns -%1$s%%, life steal %2$s%%"
  - `gui.wakingworld.spear_wheel.damage.shard_volley` becomes "5 x 4 per volley"
- **Tooltips.**
  - `item.wakingworld.titan_spear.charge`: "Hold to charge: 3 s for full reach"
  - `item.wakingworld.titan_spear.relic.void`: "Void Sigil bound: hold past full charge to overcharge"
  - `item.wakingworld.titan_spear.relic.heart`: "Heart of the End bound: shorter cooldowns, life steal"
- **Altar.**
  - `gui.wakingworld.sigil_altar.relic.void`: "Void Sigil"
  - `gui.wakingworld.sigil_altar.relic.heart`: "Heart of the End"
  - `gui.wakingworld.sigil_altar.relic.hint`: "Binds for good. Gives the spear: %s"
  - the refusal `chat.wakingworld.sigil.no_relic`: "You carry no %s."
- **Hint.** `chat.wakingworld.titan_spear.combo`: "Combo!", shown in the action bar once per session, only the first time.
- **Subtitles.** `subtitles.wakingworld.item.titan_spear.<name>` for the 12 sounds:
  - "Spear hums with void", "Charge builds", "Spear fully charged", "Void power strains", "Overcharge ready";
  - "Overcharged release", "A soul is torn away", "A soul returns", "The Heart binds", "The Void Sigil binds";
  - "Combo", "Move cut short".
- **Config.** `wakingworld.configuration.<key>` and `.tooltip` for the 18 new keys (16 server, 2 client).
- **Almanac.** The spear page gains lines for the charge, combos, the cancel and both relics, with the same wording as the tooltips.

## 4. Tests

### 4.1 HeadlessCheck (`tools/java/HeadlessCheck.java`) new cases

R3a1 adds empty stub methods `round3b()`, `round3c()`, `round3d()`, `round3e()`, `round3f()` and `round3g()`, each called from `main`. A
later chunk fills only its own stub. R3a2 and R3p (which run beside R3a1) add their own methods `round3a2()` and `round3p()`.

1. **SpearCharge** (R3a1). -1 below min; 0 at min; 1 at full and beyond; combo min 2 and the shifted full; `full <= min` guarded;
   `overcharged` true only with the Void bit and `held >= full + over`; `moveScale(0.5)` = 2.5, clamped at 0.2 and 1.0.
2. **reconcile** (R3a1). A report within ±3 is used; a far report is clamped; a stale report (age 6) or none falls back to the server's
   count.
3. **Scaling at f = 0** (R3b) equals today's constants. Dash 8 / 1.6 / 5; Chain 20 / 2.5, pull 1.1 / 12, grapple 1.2 / 24; Volley 1 /
   20 / 30 / 1.6; Rift 2.5 / 0.05 / 30 ticks. **At f = 1** the plan's: 40 / 4.0 / 10; 64 / 4.0 / 2.0 / 34 / 2.0 / 36; 4 / 60 / 90 /
   3.2; 4.0 / 47 ticks. The path limit with `spearRiftRangeFull` 30 is never below the f = 0 limit for any f.
4. **riftGravity** (R3b). Exactly 0.05 at f = 0; strictly decreasing for f = 0, 0.05, ..., 1; a simulated level throw lands within 0.5
   blocks of `lerp(20.2, 150, f)` for f = 0, 0.1, ..., 1; at f = 1 the path limit is reached within 150 ± 1 blocks in 47 ticks.
5. **Dash timeline** (R3b). For f in {0, 0.5, 1}: the per-tick displacements sum to the range ± 0.01; the peak is <= 4.0; the exit tick
   gives 0.3 only at full range.
6. **Anti-cheat simulation** (R3b). The worst combo (Slam lift and hang, a 2-tick charge gap under vanilla physics, Dash f = 1 pitched
   30 degrees up, its 0.3 coast, a 2-tick gap, Chain grapple f = 1 for 36 ticks straight up, then the exit hop and the fall), run tick by
   tick through `SpearMotion` and `sagCounter`, gaps and hop ticks included. The counter never passes 79, the forced sag (76) never
   triggers, no sag lands on a tick whose planned y velocity is 0.1 or more, and no tick moves more than 4.0 blocks.
7. **Volley** (R3b). `volleys(f)` = 1, 2, 3, 4 at f = 0, 0.34, 0.67, 1; volley starts at 0 / 12 / 24 / 36; `assign` still caps 3 per target
   per volley; `hitTick(d, speed)` at both speeds; `volleyOrder` puts tier 0 before 1 before 2 and the nearer first within a tier.
8. **SpearReady.**
   - R3a1: the two-argument constructor still works (`HeadlessCheck.java:933-934` stay); the pin at `:904` stays as written; a codec
     round trip with the new fields, and an old-shape tag decoding to -1 / 0 / empty; `used(.., comboTicks)` writes `comboUntil`, and
     `comboTicks` 0 writes 0.
   - R3c: `comboWindow` true for a different ability at `start <= comboUntil + grace` and false after; false for the same ability;
     false when `comboUntil` is 0; `check(.., true)` is not BUSY for a different ability, is BUSY for the same one inside the lock, and is
     COOLING when cooling.
9. **SpearCooldowns** (R3a1). A table: base, dual, over x1.5, Heart x0.75, both, the Chain miss min 40, the clamp. Proves the order in
   section 2.
10. **Relics** (R3a1). The new component's codec round trip; `SpearSigils`' `socket`, `withSlot`, `sanitize` and `assign` are unchanged
    (the existing pins stay).
11. **SpearFx** (R3a1). `tag(seed, mask, true)` sets bit 57 and `isOver` reads it; `tag(seed, mask)` leaves it clear; `tag` keeps the low
    57 bits (the pins at `:1837`, `:1841` and `:2132` change from 58 to 57); `elementsOf` ignores the over bit; kinds 15 and 16 encode and
    decode; `MAX_LIST` still throws above 5; with `WakingNet.sentForTest` set, a payload sent through `sendSpearFx(level, fx, mask, true)`
    is recorded with bit 57 set (if the send needs a level, this part moves to the `spearcharge` probe); `spanReaches` is true within 96 of
    either end and false beyond both.
12. **RiftMath** (R3e). At R 7 / 5 / 14 and cap 0.6 it equals the old inline formulas at d = 0, 2, 4.9, 6.9 (a regression check); the
    overcharged values at the same samples. `riftTicks(false)` 50, `riftTicks(true)` 60; `SpearFxMath`'s frame index at 50 and 60.
13. **Life steal, pure part** (R3d). `SpearLifeSteal.allow(lost, rate, usedInWindow, cap)`: 10 % of the loss; cap 0 = none (the
    default); with cap 6 the cap per 40 ticks holds; the window rolls over. `SoulBatch`: 5 hits in 4 ticks make one batch of 5; a sixth in
    the window is healed but not drawn.
14. **Blade direction** (R3p; R3c adds the combo part).
    - At REST, `bladeDir` points forward by at least 0.9.
    - For every ability, `charge(ability, t)` for t = 0..min+40 in the normal blend: forward component >= cos 35 degrees from the blend's
      end on, and never pointing back (forward > 0) during it.
    - Every release beat sampled each tick turns the blade no more than 60 degrees per tick, and starts exactly at its `from` pose.
    - The Slam beat keeps `ARM_Z >= 2.0` until `SLAM_DIVE_START`, and its blade never points back (forward > 0) from t = 0 to the impact.
    - The jump rule (4 degrees per 0.05 tick) holds for every normal charge and beat.
    - R3c: the combo blend from a mid-Slam-lift pose, a mid-Dash pose and a mid-Chain pose to each other ability's settled pose over
      `COMBO_BLEND` passes the jump rule and never points the blade back.
15. **Charge ring** (R3f). `ChargeRing.lit(f)` = round(24 f); the pips at 8 / 16 / 24; `overLit(ticksPastFull, over)`; frame indices stay
    inside 0-24 and 0-13.
16. **Use intent** (R3c). `WheelMath.useAbility(pending, selected)`: the pending pick wins; null falls back to the selection.
17. **Dash fall** (R3b). `SpearMotion.noFall` follows its rule (before and after a landing, the cap). A simulated full dash at f = 1, pitch
    -30 from flat ground (dash, 0.3 coast, then gravity 0.08 and drag 0.98 a tick) lands before `NO_FALL_CAP`; so does a full upward dash
    from the Slam's apex (lift 12 ticks at 0.55).
18. **Charge move** (R3g). `moveScale` at 0.2, 0.5 and 1.0 gives 1.0, 2.5 and 5.0; with impulse 1 the net is 0.2, 0.5 and 1.0 after
    vanilla's 0.2.

### 4.2 ConfigCheck (`tools/java/ConfigCheck.java`)

- R3a1: its 14 server keys exist under `titan.` and the 2 client keys under the client `titan.` section; R3a2: its 2 server keys. Each
  default is inside its range.
- `spearFullChargeTicks` default > 12 (the largest min charge). `spearLifeStealCap` default is 0.
- An empty config corrects to the defaults.
- With no config loaded, `spearHitsAllMobs()` (R3a2) and `spearRelics()` (R3a1) answer false and the numbers answer their defaults.
- Every new key has `wakingworld.configuration.<key>` and `.tooltip` in `resources/assets/wakingworld/lang/en_us.json`. ConfigCheck reads
  the file.

### 4.3 Rig probes

Each probe prints `[<name>] CHECK ... OK|FAIL` and ends with `[<name>] RESULT <name>: PASS|FAIL`. `run-rigtest.ps1` turns that into
`RIGTEST PASS: <name>`. Probes use FakePlayers on the rig's port 25667 and never a real world. FakePlayers load no chunks: a probe that
needs ground far away force-loads it with `level.setChunkForced(cx, cz, true)` and unforces it at the end.

**`spearcharge`** (new in R3a1; R3b and R3g add scenes; `tools/spearcharge/` with its `rigconfig` at the defaults written out):

- *R3a1:*
  - Through `SpearChargeReports.put`: a report of 50 with a server count of 49 releases at 50; a report of 58 with 49 releases at 52; a
    report older than 5 ticks is ignored.
  - `SpearReady` with the new fields, `TITAN_SPEAR_RELICS`, and the ledger "Relics" survive the player's save and reload and a ledger
    save.
  - With `sentForTest` set, an fx sent with `over` true arrives with bit 57 (if case 11 cannot do it headless).
- *R3b:*
  - Dash at f = 1 on a clear 50-block floor plans 40 and sweeps zombies at 10, 25 and 38 blocks. A wall at 20 stops it at the wall. With
    the strip forced only up to chunk 2, a plan towards chunk 3 (loaded but not entity-ticking, see below) stops at its edge.
  - **Fall protection:** a full dash pitched 30 degrees up: at tick 37 with no ground contact, a `causeFallDamage(17, 1, fall)` on the
    holder is cancelled; after `setOnGround(true)` at tick 38 the run has left `RUNNING` by tick 41, and the same call then deals damage.
  - Chain at f = 1 hooks a zombie at 60 and misses one at 66. `CHAIN_THROW` ticks[1] = 1000.
  - Volley at f = 1 sends four `VOLLEY` fx (`WakingNet.sentForTest`) at ticks 0 / 12 / 24 / 36. A zombie at 55 is hit; at 65 it is not.
    Each `VOLLEY` fx's `b` is the far end. `spanReaches` is true for a point on the line 110 blocks from the holder (50 past the far end),
    which a send round `a` alone would miss, and false for a point 110 blocks behind the holder. Five sheep at 5 blocks and one zombie at 15 in the cone: the zombie gets 3 shards (the per-target cap) in the first volley.
  - **Rift at range.** Force a strip of 12 chunks along +X from the probe's origin. A level throw at f = 1 from a 3-block tower opens
    within 150 ± 3. With only chunks 0-4 forced, the throw opens at the edge of chunk 4 (chunk 5 is loaded at level 32, not
    entity-ticking), and `level.getChunkSource().getLoadedChunksCount()` is the same before and after.
  - **Frozen flight.** Force chunks 0-2; a throw at f = 0 opens its rift in chunk 1; then unforce chunk 1 while 0 and 2 stay forced
    (chunk 1 drops to level 32: loaded, not entity-ticking). Within `STALE_THROWN` + 2 x `LEDGER_INTERVAL` ticks the copy is back in the
    holder's inventory (seam `TitanSpears.playersForTest`), the entity is gone, and the ledger names no loss.
  - A release at f = 0 gives today's numbers.
- *R3g:*
  - A charge, then `SpearChargeCancel`, then a release: nothing fires, no cooldown, no lock, the report store is empty.

**`spearcombo`** (new in R3c, at defaults):

- Dash, then Chain 4 ticks later (inside the 10-tick lock) with an intent `combo = true`: not BUSY, both cooldowns set.
- Dash, then Dash with `combo = true`: BUSY.
- The same Chain with `combo = false`: BUSY (no claim, no combo).
- The window's edge. The lock (10 ticks) always ends inside the window (30), so only the min charge shows it: a Chain whose use starts 29
  ticks after the Dash fires with a 2-tick charge; one starting at 35 ticks with `combo = true` is refused (the claim is outside
  `comboUntil + 4`).
- `setAbility` inside the lock is accepted while the window is open, and refused with `spearComboSeconds` 0.
- **Intent wins.** `SetSpearAbility(Rift)`, then `SetSpearAbility(Dash)` in the same tick (dropped by `SET_GAP`), then an intent for Dash
  and a use: the Dash fires, and no spear is thrown.
- Slam, then Dash at lift tick 6 (combo): the slam is cut (no `SLAM_IMPACT` sent, no slam damage to a zombie at the landing), and fall
  protection holds until the landing (the 3.1 rule with `motionEnd` = the cut tick).
- Slam, then Chain within the lift (combo), aimed at a zombie (a PULL chain): the slam is cut at the release tick; `SLAM_IMPACT` is never
  sent; `CHAIN_THROW` is sent.
- Chain grapple, then Dash (combo): `CHAIN_END` at the cut tick.
- Dash, then Volley mid-dash: nothing cut.
- With `spearComboSeconds` 0 set at runtime: Dash, then Chain 4 ticks later with `combo = true`, is BUSY.

**`spearrelics`** (new in R3d, extended in R3e):

- *R3d:*
  - At a Sigil Altar the Void Sigil binds: the rite runs, one item is consumed, the ledger "Relics" bit 0 is set and survives a reload,
    the stack's `TITAN_SPEAR_RELICS` is 1, `SigilState.relics` = 1.
  - **Relics survive the sigil maths.** With the Void bound, socket an element, assign it to an ability, move it to another ability and
    sanitize: the ledger's "Relics" and the stack's `TITAN_SPEAR_RELICS` are still 1.
  - The Heart binds the same way (bit 1).
  - A second bind gives `already_socketed`; no item gives `no_relic`; a failed ledger write (test seam) consumes nothing.
  - With the Heart: cooldown totals in `spans` are x0.75.
  - **Life steal** at the default (no cap): a zombie at 40 HP that loses 14 heals the hurt holder by 1.4, 12 ticks after the `SOUL` is
    sent. Ten such hits within 40 ticks heal 14. With `spearLifeStealCap` set to 6 at runtime, the same ten heal 6.
  - Five hits within 4 ticks send exactly one `SOUL`, with 5 ids.
  - A melee hit steals too. The Rift Throw's direct hit (the trident-type source of a Heart-bound thrown spear) heals the holder; so does
    its burst. Without the Heart, nothing.
- *R3e:* overcharged releases (held = full + 20, Void bound):
  - Rift: a zombie at 9.5 is pulled; the burst reaches 8; the cooldown is x1.5; the thrown spear's `DATA_OVER` is true.
  - Dash: a zombie at 5 from the start point is pulled, then burst at tick 40; there is no snap. The `DASH` fx in `sentForTest` has bit 57.
  - Chain: the primary plus 4 of 6 zombies within 4 blocks are hurt and pulled; one at 5 blocks is not.
  - **Protection:** a pig within 4 blocks of the hook whose damage a test listener cancels (`LivingIncomingDamageEvent`) is not moved by
    the chain group, and a pig within 6 blocks of the over Dash's rift with the same listener is not moved by its pull.
  - Volley: a zombie behind the holder is hit; the `VOLLEY` fx carry bit 57.
  - Slam: a zombie at 8.5 is hit with `slamDamageOver`.
  - Without the Void Sigil, the same hold gives the normal versions.

**Existing probes:**

- `spearskills` and `spearabilities` get `spearComboSeconds = 0.0` in their `rigconfig/wakingworld-server.toml` (R3c). Their lock asserts
  (`SpearSkillsProbe.java:897-910`, "while a reel runs another moving ability is refused (busy)") then stand as written. Their constant
  asserts (`:1440-1445`) stand because the f = 0 constants are kept.
- `spearskills` check 11 (`SpearSkillsProbe.java:847-866`) puts an iron golem 5 blocks in front of a zombie and asserts the chain passes
  it. Golems are PULL from R3a2, so R3a2 replaces the golem with a villager (a spared bystander), keeping the assert's meaning ("a spared
  mob 5 blocks in front does not stop the chain; it takes nothing").
- `spearthrow`'s `roles()` (about `:360-397`) flips pig, wild allay, golems and wild wolf to PULL and adds the round-3 role table (R3a2):
  - PULL: pig, cow, cod, bat, wild wolf, enderman, piglin, iron golem (player-made too), snow golem, wild allay;
  - NONE: tamed wolf, owned horse, allay with a liked player, villager, wandering trader, armour stand, Guard, King, Townsfolk, a player
    with PvP off, a pig carrying that player, the holder's own mount;
  - BURST_ONLY: bosses;
  - `spearSparesNamedMobs` set true at runtime makes a named pig NONE; `spearHitsAllMobs` false makes the pig NONE again;
  - `pullableBeforeHurt`: a zombie yes, a pig no, an iron golem no, a wolf targeting the holder yes.
- `spearthrow`'s rift scene: a pig 4 blocks from the rift centre is not pulled before the burst, and is hurt by it (R3a2).
- `spearabilities` checks 3 and 4b (`SpearAbilities.java:512-517`, `:698-702`) stand: the husk in spear_safe and the villager are spared,
  and the zombie is PULL.
- `titanspear`, `spearguard`, `spearbound`, `spearrite`, `sigilaltar` and `spearsigils` do not change. `spearbound` relies on the lying
  spear's 96, which stays.

At the end of round 3 there are twelve probes: the nine of TEST5 plus `spearcharge`, `spearcombo` and `spearrelics`.

## 5. Chunks

**Common rules.**

- R2 12.1 holds: branch only; never push, deploy or touch a live server; no version bump (beta.10 is the orchestrator's release step after
  TEST6); `python -P` for Pillow and numpy; literal lang keys; the probe layout; the FakePlayer facts.
- **Parallel chunks.** Whichever of two parallel chunks merges second rebases on the first before its done check and resolves the expected
  small conflicts (HeadlessCheck's `main` call list, `WakingConfig`, `ConfigCheck`, `en_us.json`). File ownership below keeps the rest
  apart.
- **Done when**, every chunk:
  - `build-ww.ps1` succeeds;
  - `test-ww.ps1` prints `TESTS PASSED: 2 of 2`;
  - `run-rigtest.ps1 -Name <probe> -TimeoutSec 540` prints `RIGTEST PASS: <probe>` for every probe that exists at the chunk's end;
  - the client-import grep prints nothing:
    `! grep -rlE "import (net\.minecraft\.client|com\.mojang\.blaze3d|net\.neoforged\.neoforge\.client)" "<work tree>/src" | grep -v "/client/"`
  - the fx-tag rule (replaces the SIG grep): no file but `WakingNet` sends a spear fx, and every `sendSpearFx*` method tags:
    `! grep -rn "PacketDistributor\.send[A-Za-z]*(" src --include=*.java | grep -v "network/WakingNet.java" | grep -i "fx"` and
    `[ "$(grep -c 'SpearFx.tag(' src/me/lovkar/wakingworld/network/WakingNet.java)" -ge "$(grep -c 'public static void sendSpearFx' src/me/lovkar/wakingworld/network/WakingNet.java)" ]`.
- **Visible chunks** end with the orchestrator's look check in a world named "... TEST" with the TEST jar, never a real world or the live
  server, with the named screenshots. New textures stay draft.

**Order.**

1. Wave 1, in parallel: **R3a1** (charge core, data, network, config), **R3a2** (targets, key V, probe updates) and **R3p** (the pose
   flip, the owner's newest request; nothing waits for it).
2. Wave 2, after R3a1 and R3a2, in parallel: **R3b** (scaled abilities), **R3d** (relics and the Heart), **R3g** (charge move speed and
   cancel).
3. Wave 3: **R3c** (combos) after R3b, R3p and R3g.
4. Wave 4: **R3e** (overcharge) after R3c and R3d.
5. Wave 5: **R3f** (feedback, wisp, art, sounds, docs) after R3e.

Critical path a1 - b - c - e - f, about 10 hours. R3p's look result (third and first person) is ready after wave 1.

**File ownership** (beyond each chunk's own new files):

| File | Owners, in order |
|---|---|
| `network/WakingNet` | R3a1 (everything); R3g, R3d fill handler bodies only |
| `en_us.json` | R3a1 (all of 3.15 but three lines), R3a2 (key line, two target keys) |
| `WakingConfig` | R3a1 (14 server + 2 client keys), R3a2 (two target keys) |
| `client/spear/SpearKeys` | R3a1 (`cooldownTotal` from `spans`), R3a2 (key V, conflict context), R3g (V while charging), R3c (pick during the lock, `spearUseAbility` hook) |
| `client/spear/SpearWheelScreen` | R3b (reach, volley and relic lines) |
| `client/spear/SpearPoses`, `SpearRig` | R3p, then R3b (DASH beat length), R3c (combo blend), R3f (`veinTint`) |
| `entity/ThrownTitanSpear` | R3a1 ("Relics"), R3a2 (pull filter), R3b (scaling, gravity, frozen flight), R3e (`RiftMath`, over) |
| `titanspear/TitanSpears` | R3a1 (relic mirror, `INTENTS`), R3d (`bindRelic`), R3c (`setAbility`, `applyUseIntent`) |
| `titanspear/SpearSkills` | R3d (`relicsFor`), R3c (`cut`) |
| `tools/spearcharge/` | R3a1 (creates), R3b, R3g (own scene methods) |
| `tools/java/HeadlessCheck` | R3a1 (stubs), every chunk its own stub |

### R3a1. Charge core, data, network, config

```yaml
id: R3a1, builderModel: opus, rigor: high, visible: false, dependsOn: []
builderReason: data formats and saves - SpearReady and a new relic component change the stack's shape, the ledger copy gains a key, and the payload set changes (registrar 2); old data must load
weight: heavy   # SpearCharge, the report store, SpearCooldowns, two codecs, the ledger key, every payload and fx constant, 16 config keys with all lang, a new probe
```

- **Goal:**
  - 3.1's `SpearCharge` (all functions, `moveScale` included) and the charge report with `SpearChargeReports`, used for the release gate
    and the combo-aware min charge (combo false until R3c), with no scaling yet;
  - `SpearCooldowns` (all factors; the Heart and over inputs wired but false until R3d and R3e) used by `spend()`;
  - `SpearReady` new fields and codecs, `used(.., comboTicks)` writing them from `spearComboSeconds`, `comboWindow` and
    `check(ability, now, combo)` (callers pass false until R3c); `SpearKeys.cooldownTotal` from `spans`;
  - relic storage (3.7): the ledger "Relics" with `setRelics`, the `TITAN_SPEAR_RELICS` component mirrored in `makeStack` and
    `refreshState`, the thrown spear's "Relics" set at the throw, `SigilState.relics`;
  - every payload, record, registration and constant of 3.10 (registrar "2"), the `SpearFx` changes (`OVER_BIT`, `tag(seed, mask, over)`,
    `isOver`, `spanReaches`, kinds 15-16), the send methods with `over` and `sendSpearFxSpan` (body included); handlers that store
    (report, intent into `TitanSpears.INTENTS`) or only log (cancel, relic);
  - the 14 server and 2 client config keys of 3.14 marked R3a1, with all of 3.15's lang lines but the three R3a2 lines;
  - HeadlessCheck stubs and cases 1, 2, 8 (R3a1 part), 9, 10, 11; ConfigCheck 4.2 (R3a1 part); the `spearcharge` probe (R3a1 part);
  - this plan copied to `docs/PLAN-TITAN-SPEAR-3.md`.
- **Files:** new `titanspear/{SpearCharge,SpearChargeReports,SpearCooldowns,SpearReach}`; `titanspear/{SpearReady,TitanSpears,SpearFx}`,
  `titanspear/TitanSpearLedger`, `titanspear/WakingComponents` (the relic component), `entity/ThrownTitanSpear` ("Relics" only), `item/TitanSpearItem`,
  `network/WakingNet`, `WakingConfig`, `client/spear/SpearKeys` (`cooldownTotal` only), a client tick hook for the report, `en_us.json`,
  `tools/java/{HeadlessCheck,ConfigCheck}`, new `tools/spearcharge/`, `docs/PLAN-TITAN-SPEAR-3.md`.
- **Done when:** the common lines, with probes `titanspear spearguard spearthrow spearabilities spearbound spearskills spearrite sigilaltar
  spearsigils spearcharge`. Also:
  - `grep -n "registrar(\"2\")" src/me/lovkar/wakingworld/network/WakingNet.java` prints one line;
  - `grep -c "public static boolean isOver" src/me/lovkar/wakingworld/titanspear/SpearFx.java` prints 1;
  - `[ -z "$(git diff --stat 46ab2c0 -- src/me/lovkar/wakingworld/titanspear/sigil/SpearSigils.java)" ]` (relics stay out of it).
- **Out of scope:** roleOf and key V (R3a2), the pose (R3p), any scaled number (R3b), combos opening (R3c), relic binding (R3d),
  overcharge (R3e), feedback (R3f), the move speed and cancel behaviour (R3g).

### R3a2. Targets, key V, probe updates

```yaml
id: R3a2, builderModel: sonnet, rigor: normal, visible: true, dependsOn: []
weight: normal   # roleOf, one shared pre-damage pull filter, the key and its context, two config keys, three probe updates
```

- **Goal:** 3.5 (roleOf, `pullableBeforeHurt` used by `ThrownTitanSpear.pull`), 3.4's key V with the narrowed conflict context, the two
  target config keys with their lang and ConfigCheck lines, the `spearthrow` role table and rift-scene pig, and `spearskills` check 11
  with a villager in place of the golem.
- **Files:** `titanspear/SpearTargets`, `entity/ThrownTitanSpear` (`pull` filter only), `client/spear/SpearKeys` (mapping, context),
  `WakingConfig` (two keys), `en_us.json` (three lines), `tools/java/{HeadlessCheck (round3a2),ConfigCheck}`,
  `tools/spearthrow/SpearThrow.java`, `tools/spearskills/SpearSkillsProbe.java`.
- **Done when:** the common lines with the nine probes (`spearcharge` too if R3a1 merged first). Also:
  - `grep -rn "key.wakingworld.spear_wheel\"" src resources` prints nothing;
  - `grep -c "GLFW_KEY_V" src/me/lovkar/wakingworld/client/spear/SpearKeys.java` prints 1.
  - Look check: in the TEST world's Controls, "Spear power wheel" shows V with no red; V cycles and holding V opens the wheel with the
    spear in hand; a pig and an iron golem take Rift burst damage, and a pig near a rift is not pulled before the burst.
- **Out of scope:** everything else.

### R3p. Charge pose flip

```yaml
id: R3p, builderModel: sonnet, rigor: normal, visible: true, dependsOn: []
weight: normal   # settled keys, beats from the pose at release, the Slam rule, bladeDir and its HeadlessCheck
```

- **Goal:** 3.6 in full except the combo blend: the settled `ARM_X`/`ARM_Z` for the javelin and the Slam, `charge()` blending `ARM_Z`,
  `beat` with a `from` pose (snapshotted by `SpearAnim`), THROW/DASH/VOLLEY/CHAIN keying `ARM_Z` to 0 by tick 3, the Slam's separate
  `ARM_Z` track, `bladeDir`, and HeadlessCheck 14 (normal part) in `round3p()`. First person follows 3.6's rule.
- **Files:** `client/spear/{SpearPoses,SpearRig,SpearAnim}`, `tools/java/HeadlessCheck` (`round3p` and the existing pose checks if a
  `from` argument changes their calls).
- **Done when:** the common lines with the nine probes. Look check:
  - third-person screenshots (F5, from the side and from the front) of the charge for each of the five abilities: the violet blade
    points forward and the grey butt cap back;
  - the same five in first person: the blade points away from the camera (if not, 3.6's first-person rule applies in a fix round);
  - a video of a Rift throw's swing with no flip, and of a Slam (the spear overhead through the leap, then the chop).
- **Out of scope:** the combo blend (R3c), the DASH beat length (R3b), `veinTint` (R3f).

### R3b. Scaled abilities

```yaml
id: R3b, builderModel: sonnet, rigor: high, visible: true, dependsOn: [R3a1, R3a2]
builderReason: n/a (Sonnet); rigor high: client-predicted motion at 4 blocks/tick against vanilla's movement checks, fall protection until landing, and a projectile that must not load chunks or freeze
weight: heavy   # four abilities on both sides, the rift's gravity solve, loaded-area guard and frozen-flight recovery, the sag, fx spans, volley priority, a probe extension
```

- **Goal:** 3.1 in full: Rift, Dash, Chain and Volley scale with f on server and client; `SpearReach` in use; the Dash's fall protection
  until landing; the sag counter; the frozen-flight recovery; tracking 11; the far burst cue; `GONE_OWN`; the volley priority; `DASH` fx
  ticks, `Afterimages` and the DASH beat length; `ChainFx` `MAX_LINKS` 192; the wheel's reach, volley and relic lines.
- **Files:** `titanspear/SpearMotion`, `titanspear/skill/{Dash,Chain,Volley}`, `entity/ThrownTitanSpear`, `titanspear/SpearBinding`,
  `titanspear/TitanSpears` (remint path only if needed), `item/TitanSpearItem`, `client/spear/SpearMotionClient`, `client/fx/FxRenderer`,
  `client/fx/effects/{ChainFx,DashFx,Afterimages}`, `client/spear/SpearPoses` (DASH beat length), `client/spear/SpearWheelScreen`,
  `WakingWorld` (tracking), `tools/java/HeadlessCheck` (`round3b`), `tools/spearcharge/`.
- **Tests:** HeadlessCheck 3, 4, 5, 6, 7, 17; `spearcharge` R3b part.
- **Done when:** the common lines with the ten probes. Look check in the TEST world:
  - a full 3 s Dash crosses about 40 blocks of flat ground in half a second, its afterimages fill the path, and a full Dash looking up
    lands with no fall damage;
  - a full Chain hooks a zombie about 60 blocks away and drags it in, with even links;
  - a full Volley sends four volleys and hits a target about 55 blocks out, the zombie before the sheep;
  - a full level Rift opens about 150 blocks out and is seen and heard (the far cue);
  - a minimum-charge release of each looks as in TEST5;
  - a short video of the four.
- **Out of scope:** combos, overcharge, the HUD ring and markers.

### R3g. Charge move speed and cancel

```yaml
id: R3g, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [R3a1, R3a2]
weight: light   # one input hook, V while charging, one handler body, a probe scene, one HeadlessCheck case
```

- **Goal:** 3.4's charge move speed (`MovementInputUpdateEvent`, `SpearCharge.moveScale`) and charge cancel (V while charging, client
  and server, report dropped).
- **Files:** `client/TitanSpearClient` (or a new `client/spear/SpearChargeInput`), `client/spear/SpearKeys` (V while using),
  `network/WakingNet` (the `SpearChargeCancel` handler body), `titanspear/SpearChargeReports` (drop), `tools/java/HeadlessCheck`
  (`round3g`: case 18), `tools/spearcharge/` (a cancel scene).
- **Done when:** the common lines with the ten probes. Look check: charging walks at about half speed; V while charging stops the charge
  with no cooldown and no throw; holding right-click after the cancel does not restart the charge until pressed again.
- **Out of scope:** everything else.

### R3c. Combo window, use intent and cuts

```yaml
id: R3c, builderModel: sonnet, rigor: high, visible: true, dependsOn: [R3b, R3p, R3g]
builderReason: n/a (Sonnet); rigor high: the client decides a combo and the server checks it a round trip later, and per-player skill state is cut mid-run on both sides
weight: heavy   # SpearReady's window in use, the use intent, client combo record, cuts in three skills and the client, the combo pose blend, a probe
```

- **Goal:** 3.3 in full: the window opens (`comboWindow`, `check(.., combo)`), the lock is skipped, `SpearComboClient`, the use intent
  (ability and combo) on both sides with `WheelMath.useAbility`, switching during the lock, the one cut rule on both sides, fall protection
  after a cut, the "Combo!" hint, `combo_chime`/`combo_cut` calls (with the existing sounds as stand-ins until R3f registers the new ids),
  and the combo pose blend (3.3, 3.6).
- **Files:** `titanspear/{SpearReady,SpearSkills,TitanSpears,WheelMath}`, `titanspear/skill/{Skill,Dash,Chain,Slam}`, `item/TitanSpearItem`,
  `client/spear/{SpearMotionClient,SpearKeys,SpearPoses,SpearAnim}`, new `client/spear/SpearComboClient`, `ClientHooks` and its
  implementation in `client/WakingWorldClient` (`spearUseAbility`), `tools/java/HeadlessCheck` (`round3c`: 8 combo part, 14 combo part, 16),
  new `tools/spearcombo/`, `tools/spearskills/rigconfig/wakingworld-server.toml`, `tools/spearabilities/rigconfig/wakingworld-server.toml`.
- **Done when:** the common lines with probes `titanspear spearguard spearthrow spearabilities spearbound spearskills spearrite sigilaltar
  spearsigils spearcharge spearcombo`, plus `spearrelics` if R3d has merged. Look check:
  - Slam, tap V, Dash within the lift: the dash leaves from the air, the slam does not land, no fall damage on landing;
  - Slam, then V and right-click pressed together (within 0.2 s): the Dash fires on both sides with no rubber-band;
  - Chain grapple cut by a Dash; Dash, then Volley mid-dash;
  - a combo charge blends from the previous beat with no snap (video, third person).
- **Out of scope:** the combo arc and the new sound ids (R3f), overcharge.

### R3d. Relics at the altar and the Heart of the End

```yaml
id: R3d, builderModel: opus, rigor: high, visible: true, dependsOn: [R3a1, R3a2]
builderReason: data formats and saves - a relic is consumed against a ledger write at one commit tick (the SIG W10 dup-and-loss class), and life steal hooks every damage path
reviewModel: opus   # SigilSessions' relic path, the commit, bindRelic and RelicBegin's handler, as SIG W10
weight: heavy   # the rite generalised, two screen sockets, bindRelic, the Heart's cooldowns, life steal with batching and queue, SOUL sends, a glyph strip, a probe
```

- **Goal:**
  - 3.7's binding: `RelicBegin`'s handler, `tryBeginRelic`, the commit branch, `TitanSpears.bindRelic` (the only writer of "Relics"),
    fx ids 6-7 on every client index, two sockets, the glyph strip from a new `relic_fx.py`;
  - 3.8 (Heart cooldown cut through `SpearCooldowns`, `SpearLifeSteal` with Pre/Post, the trident-type direct hit, the batch, the queue,
    the optional cap, `SOUL` sends, `ElementHooks.Cast.relics`, `SpearSkills.relicsFor`);
  - the client wisp as a simple placeholder ribbon; R3f makes the real one.
- **Files:** `titanspear/sigil/{SigilSessions,SigilRite,ElementHooks}`, `titanspear/{TitanSpears,TitanSpearLedger,SpearSkills}`, new
  `titanspear/SpearLifeSteal`, `network/WakingNet` (the `RelicBegin` handler body), `client/spear/{SigilScreen,SigilRiteFx,ElementFx}`,
  `client/fx/SpearFxClient`, new `tools/textures/relic_fx.py` (glyph strip), the glyph PNG, `tools/java/HeadlessCheck` (`round3d`: 13),
  new `tools/spearrelics/`.
- **Done when:** the common lines with probes `titanspear spearguard spearthrow spearabilities spearbound spearskills spearrite sigilaltar
  spearsigils spearcharge spearrelics` (plus `spearcombo` if R3c has merged). Also:
  - `grep -c "tryBeginRelic" src/me/lovkar/wakingworld/titanspear/sigil/SigilSessions.java` prints 1 or more;
  - `! grep -rn "setRelics(" src --include=*.java | grep -v "TitanSpearLedger.java" | grep -v "TitanSpears.java"` (only the ledger and
    `TitanSpears.bindRelic` touch it);
  - the Opus review's verdict, written by the orchestrator to `D:/Claude/ww-ideas/round3/R3d-review.md`, has no open blocking finding.
  - Look check: the altar screen with both relic sockets empty, then filled, beside the TEST5 sheet (the element sockets, rims and rite
    unchanged); the binding ritual of each relic (screenshot mid-rite); the wheel showing the relic lines; a zombie hit with the Heart
    bound heals the holder.
- **Out of scope:** overcharged versions (R3e), the final wisp art and sounds (R3f).

### R3e. Overcharge

```yaml
id: R3e, builderModel: sonnet, rigor: high, visible: true, dependsOn: [R3c, R3d]
builderReason: n/a (Sonnet); rigor high: five stronger server versions, a rift extracted into shared math with client timings that must match, protection filters on new pulls, and the over flag through tagging
weight: heavy   # RiftMath extraction, five overcharged versions on both sides, CHAIN_GROUP, client rift timings, the own over-Dash rift, the slam's water flag, rift_small, the probe extension
```

- **Goal:** 3.7's overcharge: `overcharged` at release, the over flag through `tag` and `DATA_OVER`, the x1.5 cooldown; `RiftMath`
  extracted with the thrown spear on it; `riftTicks`/`burstRadius`/`pullRadius` on the client; the big rift, the Dash's rift (with the
  holder's own view), the Chain group (hurt first, `CHAIN_GROUP`), the ring volley, the big slam with its explicit water flag;
  `rift_small` added to `relic_fx.py` and drawn by `DashFx`.
- **Files:** new `titanspear/RiftMath`; `entity/ThrownTitanSpear`, `titanspear/skill/{Dash,Chain,Volley,Slam}`, `titanspear/SpearMotion`,
  `titanspear/SpearFxMath`, `titanspear/SpearTargets` (only if the filter needs a helper), `item/TitanSpearItem`,
  `client/fx/effects/{RiftFx,DashFx,ChainFx,VolleyFx,SlamImpactFx}`, `client/fx/SpearFxClient`, `client/fx/SpearFxCommand`,
  `client/ThrownTitanSpearRenderer`, `client/TitanSpearClient`, `tools/textures/relic_fx.py`, the `rift_small` PNGs,
  `tools/java/HeadlessCheck` (`round3e`: 12), `tools/spearrelics/`.
- **Done when:** the common lines with all twelve probes:
  `titanspear spearguard spearthrow spearabilities spearbound spearskills spearrite sigilaltar spearsigils spearcharge spearcombo spearrelics`.
  Also `! grep -rn "RIFT_TICKS\|BURST_RADIUS" src/me/lovkar/wakingworld/client --include=*.java` (every client use goes through the
  `over`-aware getters). Look check, with the Void Sigil bound: each of the five overcharged abilities against a pen of zombies
  (screenshot or short video of each); the holder's own over-Dash rift seen in first person; the overcharged rift's burst drawn when the
  damage lands; an overcharged water slam shows no fissures.
- **Out of scope:** the overcharge ring and hums (R3f).

### R3f. Charge feedback, soul wisp, textures, sounds and docs

```yaml
id: R3f, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [R3e]
weight: heavy   # a GUI layer with baked frames, markers, the wisp, the textures with twins, 12 sounds wired (placeholders), ember/vein/FOV scaling, README and CHANGELOG
```

- **Goal:**
  - 3.2 (ring, overcharge ring, combo arc, sounds, embers, vein, FOV, markers);
  - 3.8's wisp at full quality;
  - 3.12's R3f textures from `relic_fx.py` (rings as axis-aligned frames);
  - 3.13's 12 sounds: numpy-synth placeholders marked draft in `CREDITS.txt`, unless the owner approved paid takes and they are in
    `titan-spear-sfx-3/` when R3f starts; `combo_chime`/`combo_cut` replace R3c's stand-ins;
  - the README spear paragraph (V, charge, cancel, combos, relics) and the CHANGELOG lines under the unreleased beta.10 heading.
- **Files:** `client/TitanSpearClient`, new `client/spear/ChargeRing` and its GUI layer registration, `client/spear/SpearPoses`
  (`veinTint`), new `client/fx/effects/SoulWispFx`, `client/fx/SpearFxClient`, `WakingSounds`, `resources/assets/wakingworld/sounds.json`
  and `sounds/`, the textures, `tools/textures/relic_fx.py`, `tools/sfx` (placeholder synth), `README.md`, `CHANGELOG.md`,
  `tools/java/HeadlessCheck` (`round3f`: 15).
- **Done when:** the common lines with all twelve probes. Also:
  - `grep -cE '^  "item\.titan_spear\.(charge_hum|charge_stage|charge_full|overcharge_hum|overcharge_ready|overcharge_release|soul_steal|soul_take|heart_bind|void_bind|combo_chime|combo_cut)": \{' resources/assets/wakingworld/sounds.json`
    prints 12;
  - every new PNG is listed draft in the sheet.
  - Look check:
    - the ring at 0, 1/3, 2/3, full and overcharge-ready (five crops, pixels on the grid);
    - the three markers;
    - the soul wisp on a hit and on a kill (video);
    - the combo arc;
    - a 30-second sound capture of a full charge to overcharge and release (placeholders say so).
- **Out of scope:** any gameplay number.

### Budget (share of the week, own usage)

| Chunk | Model | Rigor | Weight | Clean |
|---|---|---|---|---|
| R3a1 Charge core, data, network, config | **Opus** | **high** | heavy | 2.2 % |
| R3a2 Targets, key V | Sonnet | normal | normal | 0.6 % |
| R3p Pose flip | Sonnet | normal | normal | 0.6 % |
| R3b Scaled abilities | Sonnet | **high** | heavy | 1.8 % |
| R3g Move speed, cancel | Sonnet | normal | light | 0.4 % |
| R3d Relics, Heart | **Opus** | **high** | heavy | 2.4 % |
| R3c Combos, intent, cuts | Sonnet | **high** | heavy | 1.6 % |
| R3e Overcharge | Sonnet | **high** | heavy | 1.8 % |
| R3f Feedback, wisp, art, sounds | Sonnet | normal | heavy | 0.6 % |

- **Forecast.** Estimates by kind, in round 2's scale, not measured. Clean about 12.0 %. With one fix round on an Opus chunk (+1.9) and
  two on Sonnet ones (+1.2) about 15.1 %. Orchestration and look checks add 2-3 %: **about 16-18 %**. Paid sound takes are not in it.
- **Lane so far.** Known: about 15.9 % before W10a (`PLAN-SPEAR-SIGILS.md` section 9: round 2 with its planning about 15 %, sigil planning
  0.9 %). W10a, W10, W11 and W11R were forecast at 4.0-7.1 % and are not recorded in the plan files; this round's planning and critics
  add about 1 %. So the lane likely stands at about 21-24 %, leaving 12-15 % under the 36 % cap against a forecast of 16-18 %: **short**.
- **Rule before R3a1.** The orchestrator reads the lane's own use to date with its meter and writes one line here:
  `Lane before R3a1: used X %, headroom (36 - X) %, forecast 16-18 %`. If the headroom is under 18 %, it asks the owner at once (the vault's
  `Za Lovkarja.md` and the session) with a proposed cap of `X + 19 %` rounded up, and keeps working meanwhile (his standing rule: ask early,
  do not stop). It reads the meter before each chunk and after R3a1 scales the remaining forecast by R3a1's real cost / 2.2 %.
- **Cut first, in order:**
  1. the charge markers;
  2. the Chain group's gather-to-hook for REEL/GRAPPLE (PULL group only);
  3. the combo arc (keep the chime);
  4. the kill-wisp variant;
  5. the relic glyph strip (use the items' own icons in the sockets);
  6. the overcharge outer ring (keep the sound cue).
- **Never cut:** the pose flip, scaling, the charge report, the use intent, combos and cuts, fall protection until landing, the
  frozen-flight recovery, targets and the pre-damage pull filter, key V, the charge move speed and cancel, relic binding, the Heart's two
  effects, the five overcharged versions, or the sag.

## 6. Decision log

1. **f runs from the minimum charge to 60 ticks.** The owner said "between the minimum charge and full". f = 0 at the minimum makes every
   round-2 number, probe assert and constant (`SpearSkillsProbe.java:1440-1445`) still true for a short tap.
2. **Overloads, not replaced constants.** `DASH_RANGE` etc. stay as the f = 0 values, and the scaled functions take f, so both the old
   asserts and the new numbers can be pinned.
3. **The client reports its charge count.** Both sides already count, but long charges amplify a 1-2 tick skew into metres. The
   ±3 clamp keeps a cheater from reporting 3 s of charge on a tap. The report is sent in `ClientTickEvent.Pre` because vanilla sends the
   release packet before the client's own `releaseUsing`. A named store (`SpearChargeReports`) is the seam both the handler and the probe use.
4. **Dash speed rises to 4.0 b/t; it does not stretch over more ticks.** 40 blocks at 1.6 would take 25 ticks, a slow glide. 10 ticks
   keeps it a dash, and 16 blocks squared per packet is far under vanilla's 100.
5. **The sag rule, not server flight permission.** The server never sets the holder's velocity (R2 2.4) and cannot grant flight without
   side effects. The client mirrors vanilla's own counter and dips only on ticks that are not rising fast, so no climb is pulled down.
6. **Rift gravity is solved, not tabled.** The owner asked for "less gravity on a full throw" and a 150-block reach. Solving for the
   landing distance gives a predictable reach at every f and keeps f = 0 exactly 0.05. Bisection is about 1800 cheap steps per throw.
7. **The rift opens at the edge of the entity-ticking area, and a frozen flight is sent home.** A clip into an unloaded chunk would load
   or generate it on the main thread, so the flight stops at the edge. A chunk that later drops to loaded-only freezes the entity with no
   event; the ledger tick sees the stale `FLIGHT` entry and sends the copy home. A chunk ticket would keep it ticking but raise chunk
   levels round it, and possibly generate chunks at the edge of the view distance; the recovery loads nothing.
8. **Tracking goes to 11 chunks, and the far cue is sent as a sound.** At 150 blocks the holder must still see and hear his rift. The
   view-distance cap remains the server's choice, and the sound cue works even past it.
9. **The thrown return limit scales; the lying recall does not.** `spearbound` tests 96 for lying spears (R2 8.2). Only a thrown spear
   legitimately ends 150 blocks away.
10. **Volleys repeat every 12 ticks and re-pick targets.** 12 ticks leaves one volley's 8-tick fan and a 4-tick gap, so four volleys end
    near 2 s. Re-picking follows the holder's aim and skips the dead. Per-volley caps keep R2's spread.
11. **Aimed abilities prefer what he aims at.** With every animal hittable, nearest-first would send shards into the sheep in front of the
    zombie he is fighting. Tiers (crosshair, hostile or targeting him, the rest) keep the owner's "hit all mobs" without feeling broken.
    The line-of-sight tests stay capped at 24, in that order.
12. **Fx span sends.** A 64-block chain or 60-block volley must reach viewers at the far end. Two distance checks per send cost nothing.
13. **The combo is judged at the use's start, and the same ability is still BUSY.** "The next (different) ability" in his words. Judging at
    the start lets a combo ability be charged fully. Keeping same-ability BUSY keeps round 2's lock assert true.
14. **Cuts belong to skills, and one rule decides them.** Each skill knows how to stop cleanly (Chain already has `end(t)`). Every combo
    release of a moving ability cuts, whatever the chain hooks, because both sides know that at release; a rule that waits for the hook
    would make the client and the server disagree for up to 16 ticks.
15. **Old probes run with combos off.** Their lock and busy asserts describe the non-combo rules, which still exist. `spearcombo` tests the
    combo rules on their own.
16. **A new key id for V.** A changed default never reaches an `options.txt` that already stores the old id, and the owner's instances
    and the pack all store it. Narrowing the conflict context removes the red mark.
17. **Targets: everything that is a `Mob`, minus his list.** The kill switch `spearHitsAllMobs` restores the old rule for servers that
    want it. The holder's own mount and a spared rider's mount are additions that follow from "your own pets" and "players without PvP".
    Named and leashed animals stay hittable by default, because his list does not spare them; the switch is there for servers.
18. **The pose is raised by abduction.** `ARM_Z` turns about the forward axis, so the blade stays forward through the whole blend and the
    throw. `ARM_Y = pi` and an item-model override both flip it during a transition (3.6). A pure `bladeDir` test makes "points forward"
    a headless assert. The Slam keeps its overhead hold until the dive, because that is its look.
19. **Relics are their own ledger field and stack component, not part of `SpearSigils`.** Every derived sigil value is built with the
    two-argument constructor, so a third field would be wiped by the next socket, assign or sanitize. A separate field written by one
    method cannot be.
20. **Binding reuses the sigil rite.** It is the same altar, gate, commit order and refusals. One offering int (0-7) avoids a second state
    machine where items could be lost.
21. **The price does not change.** The suggested-price step is per sigil (`sigilPriceStep`). The relics' value is shown in the tooltip,
    and the giver sets any price anyway.
22. **The over flag is seed bit 57, set inside tagging.** The six element bits stay where every client reads them, and one bit is free
    under them. Every send already tags, and tagging clears the high bits, so the flag must be an argument of `tag` itself.
23. **The Dash's rift lives in `Dash.Run`, not a new entity.** It needs no saving (40 ticks), and it shares `RiftMath` with the thrown
    spear. That avoids a second rift entity and its tracking.
24. **Life steal hangs on damage events.** Every spear damage path, splashes, bands, melee and the throw's direct trident-type blow
    included, is covered without touching each skill. Measuring `health + absorption` before and after counts armour and overkill
    correctly, and a probe pins 10 % of the actual loss.
25. **No heal cap by default.** He said 10 % of the spear's damage, with no cap. The key `spearLifeStealCap` (0 = none) is there for
    servers; the crowd numbers (an overcharged slam on 10 mobs heals about 18 HP) are a TEST6 look item.
26. **The heal is delayed until the wisp arrives.** The health arrives when the wisp does. That is the animation he asked for.
27. **Cooldown factors multiply, and the Chain miss caps last.** Over x1.5 and Heart x0.75 are both "of the cooldown", and multiplying
    keeps each one's meaning. A miss should never cost more than 2 s, whatever the multipliers.
28. **The cooldown totals are stored in `spans`.** The client cannot derive the Heart and overcharge totals from config, and a wipe that
    starts at 75 % looks broken.
29. **One combo min charge for all abilities (2 ticks).** "A shorter charge" in his words. Two ticks still need a deliberate press. The
    pose blend is separate (6 ticks) so the arm never snaps.
30. **The registrar version goes to "2".** New payloads and changed records make old clients unsafe. A clean refusal at login is better
    than a codec error mid-game.
31. **The client decides the ability and the combo of a use; the server checks.** The client's stack and synced `SpearReady` lag one round
    trip, and the server drops quick double picks by `SET_GAP`. An intent sent just before the use packet, on the same ordered connection,
    makes both sides fire the same ability with the same combo verdict. The server's 4-tick grace makes an honest claim always pass.
32. **No pull before a hurt for the newly hittable.** Claim mods refuse damage where a pull cannot see it, and the owner's animals and
    golems are exactly what claims protect. Hostiles keep R1's pull; everything else is moved only by a hurt that landed.
33. **The Dash's fall protection lasts until landing.** A 40-block dash at 30 degrees climbs about 20 blocks, so any fixed window is wrong
    for some pitch. "Until the first ground or fluid contact, at most 120 ticks" is right for every pitch and for cut moves.
34. **Charging moves at half speed, and V cancels.** A 3 s charge at vanilla's 20 % walking speed pins him in place in a fight. Half speed
    (a config key) and a free cancel keep the long charge usable. Both are TEST6 look items and open questions with these defaults.
35. **Round 3's sounds wait for his yes.** His ElevenLabs plan is used only when he asks; placeholders are the default.

**Owner look check (TEST6).** Each item has a config key or a single constant to tune.

1. The charge pose in third and first person: the blade forward for all five abilities, the Slam overhead (3.6; `ARM_X`/`ARM_Z`).
2. Full charge at 3 s and the ranges 40 / 64 / 60 / 150 and 4 volleys (`spearFullChargeTicks`, the `...Full` keys).
3. The Rift's flight at middle charges: a half charge lands about 85 blocks out on a level throw (the gravity solve).
4. Charging at half walking speed, and V to cancel a charge (`spearChargeMoveSpeed`).
5. The combo: 1.5 s window, 2-tick charge, the slam-to-dash cut, tap-V-and-click at once (`spearComboSeconds`, `COMBO_MIN_CHARGE`).
6. Life steal with no cap: an overcharged slam on 10 mobs heals about 18 HP (`spearLifeStealCap`, 0 = none).
7. Animals and golems: hit by every ability, but not pulled into a rift before its burst; the Volley prefers the mob under the crosshair
   and hostiles over a herd.
8. Named or leashed animals: hit by default as his list says. Should a server spare them (`spearSparesNamedMobs`)?
9. The overcharge: 1 s past full, x1.5 cooldown, and the five stronger versions' size (`spearOverchargeTicks`, the scale, `RiftMath`
   constants).
10. The soul wisp, the HUD ring and the markers (`spearChargeRing`, `spearChargeMarkers`).
11. The 12 new sounds (placeholders unless he approved takes).
12. V in the real pack: nothing of Ars Nouveau or Occultism reacts with the spear in hand.
13. Shard speed 3.2 at full: do the far volleys feel quick enough?
14. The relic sockets beside the approved element sockets on the altar screen.

## 7. Critic answers (version 2)

| Id | Status | What changed |
|---|---|---|
| B1 | fixed | Relics leave `SpearSigils`: their own ledger field "Relics" written only by `bindRelic`, a separate `TITAN_SPEAR_RELICS` component, a probe step that sockets, assigns and sanitizes after a bind (3.7, 3.9, 4.3). |
| B2 | fixed | Dash fall protection lasts until 2 ticks after landing, capped at 120 ticks; `Run` stays alive; cut moves use the same rule; HeadlessCheck 17 and a probe step (3.1, 4). |
| B3 | fixed | `tag(seed, mask, over)`; every send method takes `over` and tags inside; tests read bit 57 from `sentForTest` (3.7, 3.10, 4). |
| M1 | fixed | `SpearUseIntent(ability, combo)` before the use packet; the client fires `displayed()` through a hook; `WheelMath.useAbility`; probe and look items (3.3). |
| M2 | fixed | `SpearTargets.pullableBeforeHurt` for every pre-damage pull; newly hittable mobs are never pulled before a hurt; the Chain group hurts first; probe step with a cancelling listener (3.5, 3.7, 4.3). |
| M3 | fixed | Frozen-flight recovery through a `FLIGHT` map and the ledger tick (no ticket); probe step that drops the rift's chunk to level 32 (3.1, 4.3, decision 7). |
| M4 | fixed | One cut rule known at release on both sides: every combo release of a moving ability cuts, whatever the chain hooks; probe step Slam then Chain (3.3). |
| M5 | fixed | The holder's client plays the rift part of its own over-`DASH` packet (3.7); R3e look item. |
| M6 | fixed | `riftTicks(over)`, `burstRadius(over)`, `pullRadius(over)` replace every client use, listed by file; a grep in R3e's done-when (3.7). |
| M7 | fixed | Sounds are an open question; placeholders by default (3.13, section 8). |
| M8 | fixed | The trident-type direct hit of a Titan spear counts for life steal; probe step (3.8). |
| N1 | fixed | The sag counter mirrors vanilla's (every airborne tick, reset on descent), dips only on ticks not rising fast, forced at 76; HeadlessCheck 6 includes gaps and hops (3.1). |
| N2 | fixed | `SpearReady` reads no config; `check(ability, now, combo)`, `used(.., comboTicks)`; the 2-argument `check` keeps the `:904` pin (3.3). |
| N3 | fixed | R3a1 lands the thrown spear's "Relics", all lang and the wheel's `cooldownTotal`; file ownership table; R3b owns the wheel lines (5). |
| N4 | fixed | `Afterimages` and the DASH beat take length and ticks from the fx; `ChainFx` `MAX_LINKS` 192 (`HARD_CAP` is an age, not a link count) (3.1). |
| N5 | fixed | `SpearChargeReports` seam; probes force-load strips with `setChunkForced` and make a level-32 chunk by unforcing one between two forced (4.3). |
| N6 | fixed | Path limit `max(65, lerp(65, R, f))`; HeadlessCheck 3 checks it at R 30 (2, 3.1). |
| F1 | fixed | R3a2 swaps the golem in `spearskills` check 11 for a villager; the golem joins the role table (4.3). |
| F2 | fixed | As B2, with the probe step on a 30-degree dash (3.1, 4.3). |
| F3 | fixed | The Slam beat keeps `ARM_Z` with `ARM_X` until the dive; HeadlessCheck 14 checks `ARM_Z >= 2.0` and a forward blade (3.6). |
| F4 | fixed | Beats start from the pose at release (`from`); the combo blend starts from the live pose over 6 ticks while the gate stays 2; HeadlessCheck 14's combo part (3.3, 3.6). |
| F5 | fixed | The pose flip is its own chunk R3p in wave 1, beside R3a1 (5). |
| F6 | fixed | Fixed by the use intent rather than by dropping `SET_GAP` (decision 31); probe step with two picks in one tick (3.3). |
| F7 | fixed | Tiered picking (crosshair, hostile, the rest) for the Volley, the ring and the Chain group; probe step with sheep and a zombie (3.1, 3.7). |
| F8 | fixed | `spearChargeMoveSpeed` (0.5) and a V cancel, in chunk R3g; open question with these defaults (3.4, section 8). |
| F9 | fixed | R3a split into R3a1 (Opus) and R3a2 (Sonnet), in parallel (5). |
| F10 | fixed | Lang and payloads all land in R3a1/R3a2; HeadlessCheck stubs; a file ownership table; R3c's done-when adds `spearrelics` (5). |
| F11 | fixed | The lane so far is estimated from the recorded figures (about 21-24 %, short), and the orchestrator must measure and, if short, ask now with a proposed cap before R3a1 (5). |
| F12 | fixed | `spearLifeStealCap` default 0 (none), as he said (2, 3.8). |
| F13 | fixed | As M7. |
| F14 | fixed | No 180-degree spin; first person checked on the TEST5 jar, fixed only by display or keys with no blend over 90 degrees, pinned by the jump rule (3.6). |
| F15 | fixed | The sounds grep matches only the event lines and prints 12 (R3f). |
| F16 | fixed | 3.7 states the approved parts stay unchanged; R3d's look compares them with the TEST5 sheet (3.7, R3d). |
| F17 | fixed | The rings are baked axis-aligned frames, drawn unrotated at integer pixels (3.2, 3.12). |
| F18 | fixed | `rift_small` and `DashFx` both in R3e; client keys only in R3a1 (3.12, 3.14). |
| F19 | fixed | Pass/fail commands for R3d; the review verdict in a file; new probe steps for the SOUL batch, the thrown spear's heal and the span reach (4.3, 5). |

## 8. Open for the owner (with the default used until he answers)

1. **Round 3's 12 sounds on his ElevenLabs plan** (12 x 3 takes, about 60 credits)? Default: our own synth placeholders marked draft; the
   ids stay, so takes can replace them later.
2. **Charging speed**: walk at 50 % of normal while charging (vanilla gives 20 %)? Default 50 % (`spearChargeMoveSpeed` 0.5).
3. **Cancel a charge with V** (no throw, no cooldown)? Default on.
4. **Lane cap**, only if the measured headroom is under 18 %: raise the cap to the measured use + 19 %. Default: keep working and ask at
   once.
