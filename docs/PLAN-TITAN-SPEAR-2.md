# Titan's Void Spear, round 2: five abilities, the wheel, Awakening and the hand-over

Binding build plan for the ekipa-agentov team on branch `titan-spear` of `D:/Claude/ww-ideas/repo` (tip 92a81b6), plus one Lovkar Hub chunk.
Round 1's `docs/PLAN-TITAN-SPEAR.md` ("R1") stays in force where this plan is silent. Java paths are below `src/me/lovkar/wakingworld/`.
Judge's synthesis of three designs and four scout reports, 17 Dec 2026.

Terms: **copy number** `I/5`..`V/5` (R1, never changes); **Awakening** = the spear's level I-IV (new); **holder** = the player the copy is
bound to now (new). The engraved owner (R1 2.6) never changes.

---

## 1. Owner decisions (Lovkar, 17 Dec 2026)

1. Custom, very cool animations and effects, not the vanilla trident pose (4, 5).
2. Abilities chosen on a radial wheel like Ars Nouveau's; Ars is a behaviour reference only, no code or art (3).
3. Really cool visual effects (6).
4. **Rift Throw stays first**, plus **Void Dash**, **Sky Slam**, **Shard Volley**, **Void Chain** (4).
5. On a server **max 1 spear per player**; a Titan win by a holder **upgrades** his spear; **no sale** on the market or stalls; it moves only
   by a **ritual** where the giver sets the Ink price and the game suggests one (copy number, unlocked abilities and so on); abilities
   unlock with upgrades: 2 at first, +1 per further win (7, 9).
6. Sweep sound only on a sweep (built); the rift's death message names the thrower; fix the core floor now (10).
7. Kept: max 5 per server, unlimited in singleplayer, the flight loop sound.
8. Out of scope: hub price suggestions for sellers (13).
9. A dropped spear is picked up **only by its holder**: no players, mobs, hoppers, hopper minecarts or mod collectors (8.1).
10. A forgotten spear returns once its holder is more than N blocks away (8.2).
11. Effects from **our own textures**, custom render types and shaders where they help, reviewed by the owner in-game (6).

Cap: **18 %** of the weekly plan (12.2).

---

## 2. Shared rules

### 2.1 The five abilities

| # | Ability | Unlocks | Min charge | Cooldown (config, s) | Damage | Accent |
|---|---|---|---|---|---|---|
| 0 | Rift Throw | Awakening I | 10 t | `spearCooldown` 8 | hit 9; burst 14 -> 7 (R1) | `#B266FF` |
| 1 | Void Dash | I | 6 t | `spearDashCooldown` 6 | 8 per mob on the path; snap 4 | teal `#5CE1E6`, white core |
| 2 | Shard Volley | II | 8 t | `spearVolleyCooldown` 7 | 5 x 4, max 3 per target | `#E6D4FF` |
| 3 | Void Chain | III | 6 t | `spearChainCooldown` 8 (2 on a miss) | 4 | `#6B2FD8`, teal spark |
| 4 | Sky Slam | IV | 12 t | `spearSlamCooldown` 12 | 14 -> 7 in 6 blocks, + fall bonus <= 6 | white -> `#B266FF` |

- Hold right-click for the min charge, release (R1 feel). Main hand only; an off-hand spear only throws. Melee unchanged.
- Cooldowns are per ability, on the stack (2.2), shown on the wheel and hotbar (3); every ability adds a **10-tick global lock**.
  `ItemCooldowns` is no longer used (the `spearthrow` asserts move with it).
- A refused use (locked, cooling, hollow, foreign, mid-ability, riding, fall-flying) shows an action-bar line; the client reads the same
  synced components and plays no wind-up.
- Players are hit only with server PvP and `spearRiftHitsPlayers` (R1 key, now all abilities), at x `spearPvpScale` 0.7; the chain pulls
  players at half strength, at most 3 blocks.

### 2.2 Stack components, truth in the ledger

New persistent, synced, optional components (round-1 stacks load; `SpearMark` unchanged):
- `titan_spear_ability`: int 0-4, the selection.
- `titan_spear_ready`: `SpearReady(List<Long> readyAt[5], long lockUntil)`, overworld game times.
- `titan_spear_power`: `SpearPower(level, unlocked, Optional<UUID> holder, holderName)`, a ledger mirror written only by
  `TitanSpears.refreshState`. Defaults: marked stack I with RIFT|DASH; **unmarked** stack (creative, unlimited scope) IV with all five.

The server checks unlocks **in the ledger**, never on the stack, and writes to **the same stack object** (R1 identity rule).
`shouldCauseReequipAnimation` is false between stacks of one copy.

### 2.3 Targets and protection

- `titanspear/SpearTargets`, extracted from `ThrownTitanSpear.roleOf`, roles unchanged: candidates are `Enemy` mobs and mobs targeting the
  holder; BURST_ONLY (damaged, never moved): colossi, Ender Dragon, Wither, mage, `c:bosses`.
- **Never hit**: the holder and his pets, villagers, traders, golems, kingdom humans, MineColonies citizens and visitors, allays, armour
  stands, passive animals, players without PvP, team mates the holder cannot harm (friendly fire off), the new empty entity tag
  `wakingworld:spear_safe` (any entity type in it, alive or not: an item frame, a cart).
- The Rift Throw's direct hit fires NeoForge's `ProjectileImpactEvent` like any projectile; a cancelled hit on an entity opens the rift
  there with no blow (V1).
- **Movement follows damage**: an ability moves an entity only if its `hurt` returned true that tick, so claims, colonies and the hub's
  safe zone stop pulls too; the burst's push too (V1). The R1 rift pull is kept, but it skips an entity the burst could not hurt at all
  (`isInvulnerableTo`, NeoForge's `EntityInvulnerabilityCheckEvent`), the one this throw's direct hit was refused on, and one Lovkar
  Hub's safe zone would keep from harm (the hub's own `Protection.blocksDamage`, asked by reflection without a blow). Another mod's
  refusal that only shows when the blow lands (`LivingIncomingDamageEvent`) cannot be asked without firing every mod's damage
  reactions: such a target is pulled as in R1 but never pushed.
- All damage goes through `hurt` with the holder as causing entity. Colossi are hurt **through the main entity only**, never a core.
  **No block is changed**; fissures, debris and tears are client-only.
- **Colossus parts**: a `PartEntity` hit (a `ColossusPart` met first by the dash path, the chain ray or the slam box) counts as its parent,
  treated as BURST_ONLY. Damage only through `parent.hurt` (never `part.hurt`/`hurtPart`, which feeds `coreDamage`; like R1's burst this
  skips `ARMOR_FACTOR`). A part is never moved; the chain reels the holder to the part's box. One parent is hit at most once per use.

### 2.4 Server decides, client performs

- One S2C payload `SpearFx(byte kind, int entityId, Vec3 a, Vec3 b, int[] ids, int[] ticks, long seed)` (< 100 bytes), sent by
  `PacketDistributor.sendToPlayersNear(level, null, a.x, a.y, a.z, 96, fx)` (21.1.249 takes doubles, no `Vec3`), at most 2 per use, routed through `ClientHooks`. Kinds: `DASH, VOLLEY,
  CHAIN_THROW, CHAIN_END, SLAM_START, SLAM_IMPACT, AWAKEN, ARRIVE, RITE_START, RITE_END, ABORT`.
- **Player motion is client-predicted, like vanilla Riptide**: pure `titanspear/SpearMotion` gives each tick's velocity for Dash, Slam and
  the grapple; the holder's client applies it from `releaseUsing` (runs on both sides); the server runs the same timeline for damage, fall
  protection and cleanup, **never sets the holder's velocity**, and sends `ABORT` when it refuses. The holder's client ignores its own
  start kinds except `CHAIN_THROW`, `SLAM_IMPACT`, `ABORT`. Peak 2.2 blocks/tick and <= 50 airborne ticks stay under vanilla's checks.
- Per-player state in `titanspear/SpearSkills`, cleared on logout, death, dimension change, mounting, or 60 ticks past its plan.
- Server cost per use: one AABB query, <= 5 pending hits. Client budgets at "All" particles (half at "Decreased"; "Minimal": only ribbons,
  decals, sprites): rift 14/tick + burst 120, dash 40, volley 20 + 6/hit, chain 2/tick, slam 160 + 12 decals; max 64 FX objects.

### 2.5 Config (`[titan]`)

| Key | Default | Range |
|---|---|---|
| `spearDashCooldown` / `Volley` / `Chain` / `Slam` (s) | 6 / 7 / 8 / 12 | 1-120 |
| `spearPvpScale` | 0.7 | 0-2 |
| `spearRecallDistance` (0 = off) | 32 | 0-256 |
| `spearPriceBase` | 800 | 0-100000 |
| `spearTransferCooldown` (s) | 600 | 0-86400 |

Client: `spearScreenEffects`, `spearScreenDistortion`, `spearSneakScroll` (true). ConfigCheck asserts all.

---

## 3. The ability wheel

- **Key** `key.wakingworld.spear_wheel`, default **grave accent** (left of 1; GLFW keys are positional, so the same key on a Slovenian
  layout), free in the pack's `options.txt` (Ars V C X Z G, Occultism V, Essential R, Create Left Alt, Voice Chat `'` M N mouse 4).
  Rebindable; its `IKeyConflictContext` is active only with a working spear in the main hand. Plus an unbound "Next spear ability".
- **Tap** (< 5 ticks): next unlocked ability. **Hold** 5 ticks: `SpearWheelScreen` opens. Sneak + scroll also cycles.
- **Behaviour**: non-pausing; cursor centred; the screen polls the physical key every frame and calls `KeyMapping.setAll()` each tick so
  WASD keeps working (verify; else movement pauses). Pure `titanspear/WheelMath`: 5 slices of 72 degrees, slice 0 on top, clockwise in
  unlock order, 14 px dead zone. **Release** selects the hovered slice (dead zone keeps the current); left click selects and closes; Esc or
  right click closes unchanged; a locked slice plays `wheel_locked`.
- **Look** (our art): ring radius 38-96 GUI px, 3-degree gaps, textured quad arcs from `wheel_ring.png`; no vanilla blur, `vignette_void`
  at 35 %. Hovered: out 6 px, +35 % brightness, accent glow, `wheel_tick`. Current: 2 px accent rim. Locked: 45 % alpha, grey, padlock,
  centre "Awakening III". Cooldown: a clock-wipe with seconds left. Centre: name in its accent, one line, damage, cooldown. Opens in 4
  ticks (scale 0.85 -> 1, fade), rim runes turn 0.6 degrees/tick, `wheel_open`; a pick plays `wheel_select` and shows the name.
- **Server**: C2S `SetSpearAbility(int)` beside `Buy`: a working spear of its holder in the main hand, no active ability, the index unlocked
  in the ledger, max one per 4 ticks.
- **Hotbar**: an `IItemDecorator` (`RegisterItemDecorationsEvent`) draws the ability glyph (8x8) and its cooldown as an accent sweep.

---

## 4. The abilities

t = ticks after release; FP/TP = first/third person (section 5). Start FX play at once on the holder's client, from `SpearFx` elsewhere.

### 4.1 Rift Throw
R1 numbers and flight loop unchanged; beats in 5. **FX**: the ink trail becomes a two-layer ribbon (dark `#0B0612` core, additive violet
edge, 0.35 wide, 12-tick history); the rift is a 2.5-block vertical `rift_tear` (open, looping hold, close at the burst) over a turning
`shock_ring` disc; arms use `void_mote`; the burst adds a 128 px `flash`, a ring to radius 5 and the screen ripple within 20 blocks.

### 4.2 Void Dash
- **Mechanics**: look direction, pitch clamped +/-30; plan 8 blocks, clipped by sweeping the player box in 0.25 steps; 1.6 blocks/tick
  t1-t5, 0.3 at t6. Candidates within 1.2 blocks of the path take **8** (`void_dash`) once as the plan passes them, + 0.4 sideways, 0.2 up.
  **The rift behind** snaps shut at **t20**: 4 damage and a 0.3 tug inward within 2.5 blocks of the start. No fall damage until t26.
  Refused riding or fall-flying.
- **Beats**: charge: FP crouch-coil (y -0.06, z +0.12, X -10), teal sparks up the blade. t0-t2 FP stab z -0.5, held with a tremble to t5,
  recover t5-t11; TP arm straight (xRot -1.5), body leans 25 degrees forward by t1, back by t9. Camera: FOV +10 % (t0-t3 up, back by t12),
  pitch -2, speed lines t0-t6. Afterimages: 4 teal emissive ghosts, alpha 0.5 -> 0.1, 8 ticks.
- **FX**: lightning ribbon from `beam_bolt` (4 frames, 8 segments jittered +/-0.25 every 2 ticks, core 0.5 + glow 1.2, fades in 10);
  `rift_tear` at the start (open t0-t3, snap t20-t22 with a `flash`); flashes at both ends; 16 `spark`; per hit a flash + 6 motes.
- **Sounds**: `dash` (t0), `dash_rift` (start point), `dash_snap` (t20).

### 4.3 Shard Volley
- **Mechanics**: up to 5 candidates within 20 blocks and 60 degrees of the look, in line of sight, nearest first; shard s -> target `s mod
  k`, max 3 per target (extras fizzle). Waves: shards 0-1 at t0, 2-3 at t4, 4 at t8, from the tip in a +/-25 degree fan. Hit tick = wave
  + 2 + ceil(distance / 1.6); if the target lives within 30 blocks: **4** (`void_shard`), knockback 0.15; `void_shard` is in
  `minecraft:bypasses_cooldown` (W1 tag file), so shards land through hurt-immunity and **`invulnerableTime` is never reset** (that would
  open a Titan or the Wither to everyone else's hits). No
  target: 16 blocks straight, fizzle.
- **Beats**: thrusts at t0, t4, t8 (FP z -0.25 in 1 tick, back over 3, recoil X +4, the tip flares; TP arm pulses, body recoil 3); pitch
  kick -0.8 per wave.
- **FX**: `shard` sprites stretched along velocity, homing on a quadratic curve to the target's interpolated position, arriving on the hit
  tick, with a 10-tick lilac ribbon; hit: 32 px `flash` + 4 sparks; fizzle: fade + 3 motes.
- **Sounds**: `shard_fire` per wave (3 takes, pitch 0.9-1.2), `shard_hit`.

### 4.4 Void Chain
- **Mechanics**: a 20-block ray from the eye, entities first (never-hit ones do not stop it), then blocks; flight 2.5 blocks/tick, hook
  tick th = max(1, ceil(d / 2.5)).
  - Candidate, not BURST_ONLY, max health <= 60: **4** (`void_chain`), pulled to 2 blocks before the holder (`v = dir x min(1.1, dist x
    0.5) x (1 - kbRes)`, vertical <= 0.6, until within 1.0 or 12 ticks), then Slowness II 30 ticks.
  - Heavier or BURST_ONLY (a colossus part counts as its parent, 2.3): 4 through the parent's `hurt`, not moved; the holder is reeled to
    3 blocks from the box it hit (the part's box for a part).
  - Block: **grapple** at 1.2 blocks/tick, max 24 ticks, ending within 2 blocks, on sneak, or when the server's line-of-sight check (every
    4 ticks) fails; then velocity x 0.5, +0.25 up if the hook is above the eyes.
  - Miss: retracts in 6 ticks, cooldown 2 s. No fall damage until 40 ticks after the end.
- **Beats**: charge: spear drawn back (FP z +0.18, X -12); t0-t2 whip thrust (FP z -0.3, TP xRot -1.6); pulling: FP braced X -20, 4 Hz
  tremble; TP leans back 10 (mob) or forward 15 (grapple); release snaps back in 4. Camera: shake 0.15 while taut; grapple FOV +6 %, speed
  lines.
- **FX**: a sagging chain of twisted `chain_link` quads (0.35 each, sag 0.08 x length, tightening to 0) with an emissive edge; `hook` with
  2 teal sparks/tick; a small `rift_tear` ripple at the contact (10 ticks); release: flash + 8 motes.
- **Sounds**: `chain_throw`, `chain_hook` (th), `chain_pull` loop while pulling (3-tick fade), `chain_release`.

### 4.5 Sky Slam
- **Mechanics**: refused, no cooldown spent, without ground within 40 blocks below, in water or lava, riding, fall-flying or flying. LIFT
  t1-t12: up 0.55/tick, horizontal x 0.6. HANG t13-t16: 0, x 0.5. DIVE from t17: -2.2, horizontal look x 0.4, until the server sees ground
  or water, or t46. Impact radius 6 (3 in water), box distance d: **`14 - 7 x d/6`** + bonus `min(6, floor(max(0, apexY - landY - 6) /
  2))` (`void_slam`), knockback `1.1 x (1 - 0.5 x d/6) x (1 - kbRes)` out + 0.5 up, Slowness II 40 ticks; BURST_ONLY damage only. No fall
  damage from t1 to 40 ticks after impact.
- **Beats**: charge: FP spear overhead (y +0.25, X -60), tremble growing; TP arms up. HANG: wound back X -80, TP leans back 15. t17-t19: FP
  chop to X +30, held point-down; TP pitches forward 35. Impact: FP dip y -0.12 (2 ticks), recover (8); TP crouch 6 ticks. Camera: pitch
  kick +6 (decays in 10), `ScreenShake.impact` within 16 blocks by distance, FOV -6 % back over 8, white flash 2 ticks (alpha 0.55),
  violet vignette 12, ripple 10.
- **FX**: LIFT: V-scrolling `column` (radius 0.7), rising motes. HANG: 30 motes converge on the tip. DIVE: white-to-violet streak. Impact:
  128 px `flash`, `shock_ring` decal 0 -> 7 blocks over 10 ticks, 8-12 `fissure` decals (2.5-5 blocks) radiating over the ground's top
  faces, glowing twice, fading over 50 ticks; `addDestroyBlockEffect` debris; 120 motes, 40 sparks.
- **Sounds**: `slam_lift` (t1), `slam_impact` + R1 `burst` at 0.6.

---

## 5. Custom animations for the existing actions

- **FP**: `applyForgeHandTransform` returns **true** and re-applies vanilla's base arm position (x +/-0.56, y -0.52 - 0.6 x equip, z -0.72).
  **TP**: an `ArmPose` enum extension (`META-INF/enumextensions.json`, `net/minecraft/client/model/HumanoidModel$ArmPose`, constructor
  `(ZLnet/neoforged/neoforge/client/IArmPoseTransformer;)V`, names `WAKINGWORLD_SPEAR_*`, linked by `enumExtensions` in
  `neoforge.mods.toml`) from `IClientItemExtensions.getArmPose`; it sets arm angles and zeroes `model.attackTime`. Body motion from
  `RenderPlayerEvent.Pre/Post`; camera kicks in `ViewportEvent.ComputeCameraAngles`, FOV pulses in `ComputeFov` (scaled by the FOV-effects
  option). Fallback: vanilla `THROW_SPEAR`/`ITEM` + body motion.
- `client/spear/SpearAnim` keeps `entityId -> {anim, startTick}`; curves use `(gameTime - start) + partialTick`.

| Action | First person | Third person |
|---|---|---|
| Idle | low right, Z +4, X -8; breathing y 0.006 (80 t), sway 1.2 degrees (120 t); tip glow in the selected accent, pulse 40 t | arm xRot -0.35, spear up |
| Equip | rises with equip, roll 25 -> 0 (ease-out-back) | vanilla |
| Melee thrust (partial charge) | swing p 0-0.2 z +0.10; 0.2-0.5 z -0.38, y +0.04, yaw -6; ease back | arm xRot -1.4 -> -1.9 -> back |
| Melee sweep (full charge, on ground, not sprinting) | p 0-0.15 yaw +40, x +0.15; 0.15-0.55 slash to yaw -55, roll 25, x -0.25; return | arm yRot +0.9 -> -0.9, body yRot +0.25 -> -0.35 |
| Charge | t0-10: z +0.15 -> +0.28, y +0.05 -> +0.14, X -6 -> -14, yaw -8; then R1 tremble, fast vein pulse, FOV -8 % | javelin: arm behind head (xRot -2.9), off arm points, body back 6 |
| Throw | t0-2: z -> -0.45 (ease-in), X -> +10, roll kick +2 decaying over 6 | body forward 10 in 3 t, back over 8 |
| Catch | t0-4: y -0.25 -> 0 (ease-out-back), roll -25 -> 0, `flash` at the hand, pitch dip 1.5 | arm xRot -1.7, idle by t8 |

---

## 6. The look: our textures, render types and screen effects

### 6.1 Rules
- Vanilla particle sprites are small accents only; every main effect uses a 6.3 texture. No AI-generated or copied art.
- **Palette**, asserted: void `#0B0612`, indigo `#2A1060`, violet `#6B2FD8`, Titan violet `#B266FF`, lilac `#E6D4FF`, white (cores and
  impacts only), teal `#5CE1E6` (Dash and chain spark only), 8-step ramps between. Dark body, hot core, one pale flash.

### 6.2 Render pieces (client only)
- `client/fx/SpearRenderTypes extends RenderType` (reaches the protected shards), vanilla shader states only, which Iris maps to its own
  programs: `FX_ADDITIVE(tex)` (lightning blend, no depth write, full-bright, no cull), `FX_DARK(tex)` (translucent), `FX_DECAL(tex)`
  (additive + polygon offset).
- Particles `void_mote`, `spark`, `flash`, `shard` (registered like `ember`) on an additive `ParticleRenderType`; `shard` stretches along
  its velocity.
- `client/fx/FxRenderer` (`RenderLevelStageEvent` `AFTER_PARTICLES`, camera-relative) draws ribbons, bolts, chains, decals, rings, columns
  and tears from FX objects seeded by `SpearFx`. Glow: `neoforge_data` light 15 on the model's vein and shards; additive halos.
- `client/fx/ScreenFx` (`RenderGuiEvent.Pre`): white flash, `vignette_void`, `speedlines`. **Distortion**: our one GLSL, core shader
  `wakingworld:spear_ripple`, redraws a copy of the finished frame through a radial ripple (UV offset <= 0.012, radius 0 -> 0.6 screen in
  10 ticks, at the projected impact). It runs after the world, so shader packs leave it alone; option `spearScreenDistortion`; off by itself
  if it fails to load. No world shaders and no `PostChain`: Iris with Complementary drops them.
- Lying spear: planted point-down, tilted 12 degrees, vein pulse every 40 ticks; only its holder sees a faint 16-block beam (128 blocks).

### 6.3 Textures (PNG, nearest filtering)

| Asset | Size | Frames |
|---|---|---|
| `particle/void_mote`, `particle/spark` | 16x16 | 8, 4 |
| `particle/flash` | 64x64 | 6 |
| `particle/shard` | 16x32 | 1 + 2 variants |
| `fx/spear/ribbon_void` (trails, beam) | 64x16, tiles in U | scrolls |
| `fx/spear/beam_bolt` | sheet 256x128 | 4 |
| `fx/spear/rift_tear` | sheet 512x128 (64x128 each) | 8: open 0-2, hold 3-5, close 6-7 |
| `fx/spear/shock_ring` | sheet 512x128 | 4 |
| `fx/spear/fissure_0..3` + `fissure_glow_0..3` | 128x128 | 1 |
| `fx/spear/column` | 32x128, tiles in V | scrolls |
| `fx/spear/chain_link` + emissive `chain_link_e`; `hook` | 16x32; 32x32 | 1 |
| `fx/spear/glow_soft`; `rite_circle` | 64x64; 128x128 | 1 |
| `gui/spear/wheel_ring`; `slice_glow` | 256x256; 128x128 | 1 |
| `gui/spear/icon_0..4`; `lock` | 32x32; 16x16 | 1 |
| `gui/spear/vignette_void`, `speedlines` | 256x256 | 1 |

About 30 files. Cut item 3: four Awakening variants of the 64x64 spear atlas with more lit vein (`tools/textures/titan_spear.py`).

### 6.4 How they are made
`tools/textures/spear_fx.py` (numpy + Pillow, `python -P`, fixed seeds) asserts palette ramps, sizes, frames, alpha coverage and equal
tiling edges. Methods: domain-warped fBm (void glass, column), midpoint-displaced polylines (lightning), a 3-level branching walk with a
distance glow (fissures), polar noise (rings), a jagged lens moved by noise phase (tear). Opaque and dark assets (tear body, fissures,
chain, GUI) are quantised to the ramps with hard pixel edges at the mod's 16 pixels per block. **The additive glows are not decided**: the
generator has a `--glow pixel|smooth` switch for `flash`, `glow_soft` and `ribbon_void` (same palette; pixel = ramp-quantised alpha, smooth =
continuous alpha), and both go to gate R1 (Q16). Default until he answers: pixel. Blender only renders a still of the model variants.

### 6.5 Owner look review
- **R1 (after W5)**: `tools/spear_fx_preview.py` writes `tools/out/spear_fx_sheet.png` (every frame on black and over night grass and lit
  stone, additive) and a GIF per sheet, with `flash`, `glow_soft` and `ribbon_void` shown twice side by side (pixel and smooth, Q16); the
  orchestrator sends them; `docs/FX-LOOK.md` marks each asset `draft` or `approved`.
- **R2 (after W8), R3 (after W9)**: client command `/spearfx <rift|dash|volley|chain|slam|awaken|rite|all> [loop]` plays any effect at the
  crosshair (loop every 3 s, fixed seed). About 5 s per ability, night cave and day, his shader pack on and off, both views (NVIDIA overlay
  capture while he plays, or his own). Assets stay `draft` until approved; changes go through the generator, never hand-painting.

---

## 7. Awakening and ownership

| Awakening | Abilities | Reached by |
|---|---|---|
| I | Rift Throw, Void Dash | the claim |
| II | + Shard Volley | the holder's 2nd Titan win |
| III | + Void Chain | 3rd |
| IV (max) | + Sky Slam | 4th |

The ledger stores an unlock **bitmask** besides the level, so "the holder picks" (Q1) needs no data change. Tooltip: `Copy II/5 -
Awakening III`, `Engraved: <owner>`, `Bound to: <holder>` (if different), unlocked names, `Next: ...`.

**Titan death** (`SpearRules.pick`, pure). Ranking and eligibility as R1 2.4. Limited scope, walking the ranking (top only if
`spearPassDown = false`):
- holds a copy below IV (level + pending) -> **UPGRADE** (TOP_UPGRADE/PASSED_UPGRADE): no new number, `count()` and cap untouched;
- holds none and `count() < cap` -> **NEW** copy (TOP/PASSED);
- holds none at the cap, or holds IV -> skip; nobody left -> ALL_CLAIMED (cap reached) or NOBODY.
"Holds" = is the holder of a limited copy (PENDING and LOST count). Upgrades go on after all 5 are claimed; a maxed holder never blocks.

**Delivery**: the decision saves `pendingLevels += 1`, `levelAfter = now + 489` with `decidedTitans`. The R1 delivery tick applies it to a
live, online holder: level +1, the next bit, save, the **awakening ceremony** (`AWAKEN`: 10-tick column in the new accent, ring, `awaken`),
broadcast `awakened` "%1$s's spear awakens: copy %2$s reaches Awakening %3$s (%4$s).", a title for him. The stack follows on its next tick.
`titan_spear_won` fires only for new copies. No hand-over while an awakening is pending.

**Singleplayer and LAN** (Q2): the top player's lowest free copy below IV that he holds is upgraded (tie: lowest number); if none, a new
free copy at I.

**Ledger** (`Copy`, new mutable fields): `Level`, `Unlocked`, `PendingLevels`/`LevelAfter`, `Holder`/`HolderName`, `PendingKind` (CLAIM,
RETURN), `Snapshot` (the last full stack: enchantments, name, ability, cooldowns; refreshed at each rotation and when the scan sees a
change), `LyingPos`/`LyingDim`/`LyingSince`, `Transfers` (last 16: names, ids, price, time, day), `LastTransfer`; all in `fields()`.
`hasLimitedCopy` becomes "is the holder of a limited copy"; `dropProtected`, `onEquipmentChange`, `deliver` and `reissue` use the holder;
`reissue` keeps level, unlocks and snapshot and refuses a target holding another limited copy.

**Remint** (`TitanSpears.remint(server, copy, @Nullable ItemStack live)`): when a live current-token stack is at hand (death, wrong hands,
the lying entity's own stack) the snapshot is first refreshed **from it**, so an anvil enchant or rename seconds before is kept; only an
unloaded lying spear (no stack at hand) uses the stored snapshot, which every move into LYING refreshes. Then PENDING RETURN to the holder,
`deliverAfter = now`, rotate, `saveNow`; delivery rebuilds the stack from the snapshot, no ceremony (action bar `returned`, `ARRIVE`, R1 `catch`). Older stacks and entities are stale from then on.

**Migration**: only TEST worlds hold round-1 spears. Missing keys load as I, RIFT|DASH, holder = `DeliverTo` else owner; snapshots fill on
first sight; stacks get components on their first tick; R1 item drops become lying spears when their chunk loads.

---

## 8. A spear nobody else can take

### 8.1 The lying spear (decision 9)
- A dropped spear is **not an `ItemEntity`**: hoppers read item entities without checking `target` or delay, and mobs and mod collectors
  all work on them. `ThrownTitanSpear` gets a state **LYING** that reuses R1's save/load, stale-on-load, `safeGround`, `onBelowWorld`,
  portal and pick-block refusal, fire immunity and LOST tracking.
- `dropProtected` spawns it, and `SpearGuard.onJoin` cancels every **marked current-token** spear joining as an `ItemEntity` (Q, broken
  frame or chest, dispenser, overflow, old chunk) and puts a lying spear there: at once when fresh, end of tick when loaded from disk.
  Unmarked or stale stacks stay R1 items.
- It falls to the ground, ignores fluids, and only its **holder** (alive, not spectator) takes it: within 1.0 block after 40 ticks (Q drop;
  else 0) or by right-click, through `giveBack`. Full inventory: it stays (action bar `full`, at most every 5 s). A stale one discards itself
  on load. `SpearBinding.LIVE` maps copy -> loaded entity **and its `lastTick`** (server tick of its last own tick).
- **Hardening**: in LYING it ignores explosions (`ignoreExplosion` true, no damage), returns `PushReaction.IGNORE` for pistons, and only its
  holder can hit or pick it (everyone else's attack and interact do nothing). W2 ships `data/c/tags/entity_type/capturing_not_supported.json`
  and `teleporting_not_supported.json` naming `wakingworld:thrown_titan_spear` (both `Tags.EntityTypes` keys exist in 21.1.249; Ars Nouveau's
  `jar_blacklist` already includes `#c:capturing_not_supported`), plus `data/ars_nouveau/tags/entity_type/bubble_blacklist.json` and
  `rewind_blacklist.json` (`"replace": false`, the id with `"required": false`; both tags exist in the pack's Ars 5.14.0).

### 8.2 The forgotten spear (decision 10)
Every 20 ticks a loaded lying spear checks its holder (online, alive, not spectator):
- same dimension, more than **N = 32** blocks for 100 ticks running and 100+ ticks after the drop: within 96 blocks it **flies home** on the
  R1 return arc (R1 catch rules); farther, straight into the inventory with `ARRIVE`;
- other dimension: straight in. Offline or dead: waits (until login or respawn). Full inventory: lying at his feet.
- Chunk unloaded **or not ticking**: the ledger tick sees lying fields, no `LIVE` entity **or a `LIVE` entity whose `lastTick` is more than
  40 ticks old** (chunks between simulation and view distance keep entities loaded but untick them; modded servers often run simulation 4-6),
  and a far, online, live holder -> **remint** (from the stored snapshot); the old entity is stale and discards itself on its next tick or load.
- A thrown spear still in the air (flying, in its rift, on its way home) whose chunk unloads is **parked** as a lying copy where it stopped
  (snapshot, lying fields, saved at once; token kept), so the same remint applies; the saved entity is stale then and turns into a hollow
  item when it loads. One whose chunk comes back first carries on and clears the lying fields (V1). One in a loaded chunk that stops
  ticking waits: it carries on when its holder comes near, and is parked when its chunk unloads (nobody can take a spear frozen in
  the air, and a freeze ends on its own; covering it would need every throw tracked each tick, for the minor case the verify graded).
- Containers, item frames and ender chests keep it, so it can be stored at home (Q5); with keepInventory on, death leaves it in place (8.3).
  Automation never takes a working copy out of a vanilla container: hoppers, hopper minecarts and pipes reading NeoForge's item handler
  find its slot empty-handed; by hand it goes in and out as any item, menus built on the handler too (its direct slot writes pass) (V1).
  Hub stall containers are the one exception: H1 drops the spear at the stall instead of clearing it, and it becomes a lying spear (9.6).

### 8.3 Death
`LivingDeathEvent` at **HIGHEST** (keepInventory off) takes every marked current-token spear out of the dead player's slots and remints it
to its holder **from that live stack** (7): back **after the respawn**. This runs before Tombstone (LOWEST) and any drop, so no grave, killer or mob holds it; if another
mod cancels the death, the delivery tick returns it within 20 ticks.

### 8.4 Wrong hands
On every server `inventoryTick` and in the R1 scan, a marked current-token spear in a non-holder's inventory leaves it: to the online holder
(`giveBack`, else at his feet, `ARRIVE`), or by remint from that live stack. The carrier reads `bound_elsewhere` "This spear is bound to %1$s. It slips back to
them." Theft, PvP loot and smuggled sales end here.

---

## 9. The hand-over ritual, Ink and the market ban

### 9.1 Ritual
1. The holder, sneaking, right-clicks another player with a working spear in the main hand (`interactLivingEntity`; no ability fires).
2. Server: (limited) receiver holds no limited copy; no pending awakening; `lastTransfer` older than `spearTransferCooldown`; both alive,
   same dimension; no open offers -> S2C `HandoverOpen(target, suggested, boolean inkAvailable)` (`inkAvailable` = "Ink exists here";
   the receiver's balance is **never** sent to the giver).
3. Giver's `HandoverScreen`: copy, Awakening, abilities, enchantments; price prefilled with the suggestion; -100/-10/+10/+100/Suggested/
   Free; 0-100,000 (the stall maximum). Without Ink the price is 0 ("No Ink here: a free hand-over"). Offer sends `HandoverOffer`.
   **One path**: the `HandoverOffer` handler and `/spear offer` both call the same `SpearRite.offer`, which runs every check of step 2; the
   server rejects a price below 0 or above 100,000 whatever the client sent.
4. Receiver: a 3-s title and chat `[Accept for 1,250 Ink]` (`/spear accept <id>`) `[Decline]`, with his own balance (shown only to him).
   Offer ids are **random longs** (`RandomSource`, never a counter). Offers live 60 s; one per giver, one incoming per receiver, one new per
   giver per 10 s. **Who may act**: accept and decline only from the receiver named in the offer, cancel only from its giver; anyone else
   gets `rite_not_yours` and nothing changes.
5. **Channel**, 60 ticks: accept moves the offer to **CHANNELING**; a second accept, or a new offer from the same giver, is refused while it
   channels. Both alive, online, same dimension, within 8 blocks; the giver's current-token stack still in his inventory (a Q drop, which
   makes it a lying spear, breaks it); no ability used. FX: a `rite_circle` under each, a thread from the spear to the receiver, a ghost
   spear drifting along it, `rite`. Any break: `ABORT`, `rite_broken` to both, offer removed, nothing changed.
6. **Commit** (9.2), `rite_seal`, a flash at the receiver, broadcast `handed` "%1$s handed the Titan's Void Spear (copy %2$s) to %3$s." (no
   price), private lines with the price.

Player commands under a new root, free of the op tree's permission: `/spear offer <player> <price>`, `accept <id>`, `decline <id>`,
`cancel`. Screen and chat run only these; the probe calls the same `SpearRite` methods.

### 9.2 Commit (one tick)
The offer is **removed first** (so no second commit can start from it). Re-check 9.1, including `holdsLimited(receiver)` with PENDING and
LOST copies counted (a Titan claim that landed mid-channel refuses it). Price > 0: `HubInk.pay(receiver, giver, price)`; any result but OK
(`NOT_ENOUGH` included) aborts with `rite_broken` and nothing changes; on OK the goods follow at once. 0: the goods directly. **Goods**
(never throws; checks done first): remove the giver's stack object; holder = receiver, `lastTransfer`, record; rotate the token into **the same stack** with its power; snapshot; into the receiver's
inventory, else lying at his feet; `saveNow`.

### 9.3 Suggested price (pure `titanspear/SpearPrice`)
`round50(base x (1 + 0.5 x (a - 2)) x (1 + 0.25 x (cap - n) / max(1, cap - 1)) x (1 + min(0.4, 0.04 x e)))`: base `spearPriceBase` 800,
`a` unlocked abilities, `n` copy number (unlimited copies: factor 1), `e` total enchantment levels; clamped 0-100,000.
V/5 at I: **800**; I/5 at I: **1,000**; III/5 at II: **1,350**; I/5 at IV: **2,500**; with 10 enchantment levels: **3,500** (the server buyer
pays at most 200 Ink a day). The giver may ask anything; no fee.

### 9.4 Ink by reflection (`compat/HubInk`, the `HubZone` pattern)
Ink exists only if `lovkar_hub` is loaded and `me.lovkar.hub.LovkarHub.active()` is true. Cached methods, `Throwable` logged once, server
thread, results by `name()`. Call **`Ink.pay(ServerPlayer from, ServerPlayer to, long n)`**: public in 0.4.2, 0.4.3 and `ekipa-tide-t1`;
books `PAID`, no fee, tide-neutral; refuses `BAD_AMOUNT`, `SELF`, `NOT_ENOUGH`, `TOO_MUCH` before writing anything; `/hub pay` adds no
other limit. Both players are online for the rite anyway. It takes no goods callback, so `HubInk` calls it after every check and runs the
goods (which cannot throw) right behind an OK. **Never `Ink.trade`** (it books a market sale and counts in the tide). Method missing, hub
off, singleplayer or LAN: priced offers refused ("Ink is not available here"), free ones work. No H1 dependency for Ink.

### 9.5 Logging and abuse
Each offer, accept, decline, abort and commit logs `titan spear <label>: <from> -> <to> for <price> Ink (offer <id>, <result>)`; the ledger
keeps 16; op `/wakingworld titanspear history <n>`; `list` adds level, holder, lying place.

| Case | Rule |
|---|---|
| Duplicate | exact token, one-tick commit, the same object moves; offer removed before Ink; R1 scan |
| Pay, get nothing | all checks before `pay`; `pay` refuses before writing; goods cannot throw |
| Price switched | stored in the offer; accept names its random id |
| A third player accepts, or a double accept | only the named receiver; CHANNELING refuses a second accept |
| Forged `HandoverOffer` | same `SpearRite.offer` checks; price 0-100,000 on the server |
| Giver leaves, dies, throws; receiver holds one | abort / refused at offer and commit |
| Flipping | 10-min cooldown, full log |
| Stall sale, theft, loot | tag ban (9.6), wrong hands (8.4) |

### 9.6 Market and stall ban
- W1 ships `data/lovkar_hub/tags/item/unsellable.json` (`"replace": false`, `{"id": "wakingworld:titan_spear", "required": false}`).
- **H1** honours it **in code, independent of `marketRefuse`** (live `hub.json` files keep their explicit list, so a new `REFUSE` default
  would never reach them): `Market.refused`, `Market.carryOut` (web orders), `Stalls.price`, `StallMenus.openPrice` + the `PriceMenu` save,
  `SetupMenu.refresh` ("not for sale") and `StallShop.buyInner` (`NOT_FOR_SALE`). The server buyer already refuses components.
- **Stall clearing**: `Stalls.empty` (operator frees a stall, `stallInactiveDays`) takes items with `removeItemNoUpdate` and, with `to = null`
  in both callers, deletes them. H1 drops items in `lovkar_hub:unsellable` at the stall as item entities instead; WW's `SpearGuard.onJoin`
  turns the drop into a lying spear and recall brings it home. Otherwise its holder "holds" a vanished copy forever.
- **Release rule**: the spear goes live only with a hub that honours the tag; otherwise a holder could sell it on a stall and it would slip
  back to him. 0.5.0 counts: after the tide workflow ends, `hub-unsellable` must be merged into `release-050` (H1 hand-off).

---

## 10. The three earlier answers

1. **Sweep sound**: built (`postHurtEnemy` + `SpearGuard.takeSweep`), no change; W9's sweep animation uses the same conditions.
2. **Death message** (W1): `death.attack.wakingworld.void_rift` = "%1$s was torn apart by %2$s's void rift", `.item` adds " (%3$s)", dead
   `.player` removed. `void_rift_wild` for an ownerless burst: "%1$s was torn apart by a void rift" (`.player` "... while fighting %2$s").
   `void_dash` "run through by %2$s's void lunge", `void_shard` "pierced by %2$s's void shards", `void_chain` "dragged down by %2$s's void
   chain", `void_slam` "flattened by %2$s's sky slam", each with `.item`; copies of `void_rift.json`, none in `is_projectile`.
3. **Core floor** (W1): a `LivingDamageEvent.Pre` listener for `ColossusEntity` replaces the `actuallyHurt` clamp, which patched NeoForge
   21.1 ignores (it reads the damage container). Skip `GENERIC_KILL`/`FELL_OUT_OF_WORLD`; with `extra = intactCores() - 2 > 0`: `floor =
   max x 0.10 x extra`, `allowed = max(0, health - floor)`; if `getNewDamage() > allowed`: `setNewDamage(allowed)` and `shielded(...)`
   (package-visible). The dead clamp goes, the credit stays. All colossi with 3+ intact cores get the designed floor (CHANGELOG line).

---

## 11. New sounds

R1 pipeline (mono OGG, `tools/sfx/titan_spear.py`, `wakingworld:item.titan_spear.<id>`, players, subtitles), R1 prompt style:

| Id | Length | Sound |
|---|---|---|
| `wheel_open` / `wheel_tick` | 0.4 / 0.1 s | soft crystalline whoosh / tiny glassy tick |
| `wheel_select` / `wheel_locked` | 0.5 / 0.4 s | resolved dark chime / muted denied buzz |
| `dash` / `dash_rift` / `dash_snap` | 0.6 / 0.8 / 0.5 s | void lightning zip / space tearing behind / a tear snapping shut |
| `shard_fire` (3 takes) / `shard_hit` | 0.3 / 0.3 s | glass shard launch / small crystal impact |
| `chain_throw` / `chain_hook` | 0.8 / 0.5 s | chain unspooling / hook bites, clank and crack |
| `chain_pull` (loop) / `chain_release` | 1.5 / 0.4 s | links groaning under strain / taut chain snapping loose |
| `slam_lift` / `slam_impact` | 0.9 / 1.8 s | rising air, gathering energy / massive slam, cracking stone, long tail |
| `awaken` | 3 s | dark choir swell, bell, crystal: a weapon growing |
| `rite` / `rite_seal` | 3 / 1 s | rising binding hum / deep chord with a glassy seal |

18 ids, 20 files, about 100 credits. **Generating them on the owner's ElevenLabs plan needs his yes** (asked before W5). Fallback:
`tools/sfx/spear_remix.py` builds each from the round-1 files with ffmpeg (pitch, reverse, layers, filters) plus numpy synthesis for the
wheel ticks; no third-party samples. Pickup and recall reuse R1 `catch` and `return`.

---

## 12. Chunks

### 12.1 Common rules
- R1 section 5's common rules hold (branch only; never push, deploy or touch a live server; no version bump; `python -P` for Pillow/numpy;
  literal lang keys; probe layout; FakePlayer facts).
- **Done when**, every chunk: the green chain passes (`build-ww.ps1`; `test-ww.ps1` -> `TESTS PASSED: 2 of 2`; `run-rigtest.ps1 -Name <probe>
  -TimeoutSec 540` -> `RIGTEST PASS: <probe>` for **every spear probe existing at its end**: `titanspear`, `spearguard`, `spearthrow`, then
  `spearabilities` (W1), `spearbound` (W2), `spearskills` (W3), `spearrite` (W7)), and the client-import grep prints nothing.
- Seam `TitanSpears.playersForTest` (UUID -> ServerPlayer; added by W1, used by W2, W3 and W7): the player list never finds FakePlayers. FakePlayers neither move nor tick:
  probes assert timelines, damage, states and ledger; feel is checked in-game. Pure classes (`SpearRules`, `SpearMotion`, `WheelMath`,
  `SpearPrice`) are tested in HeadlessCheck.
- **Visible chunks** end with the orchestrator's look check in a world named "... TEST" with the TEST jar (never a real world or the live
  server), with the named screenshots or captures.

### 12.2 Budget (share of the week)

| Chunk | Model | Rigor | Weight | Clean |
|---|---|---|---|---|
| W1 Fixes, ability frame | Sonnet | normal | heavy | 0.4 % |
| W2 Awakening, holder, lying spear | **Opus** | **high** | heavy | 2.4 % |
| W3 Dash, Volley | Sonnet | normal | heavy | 0.4 % |
| W4 Chain, Slam | Sonnet | normal | heavy | 0.4 % |
| W5 Textures, sounds, sheet | Sonnet | normal | normal | 0.3 % |
| W6 Wheel, hotbar | Sonnet | normal | normal | 0.4 % |
| W7 Hand-over, Ink | Sonnet | normal | heavy | 0.5 % |
| W8 FX engine | **Opus** | **high** | heavy | 2.4 % |
| W9 Animations, slam and chain FX | Sonnet | **high** | heavy | 1.6 % |
| H1 Hub tag, stall drop | Sonnet | normal | normal | 0.3 % |

**These per-chunk figures are estimates by kind, not measured**: round 1's meter movement over C1-C5 is not written anywhere this plan
could read, so they are not tied to it. Clean **about 9.1 %**; with one fix round on a rigor-high chunk (+1.9) and one on a normal one
(+0.4) **about 11.4 %**; orchestration and in-game sessions 2-3 %: **about 13.5-14.5 %**.
**Planning counts against the 18 %**: `get_usage` read during this review (17 Dec 2026): weekly all-models **26 %**, resets 23 Dec. The
orchestrator charges this planning workflow (three designs, four scouts, the judge, the review) as 26 % minus its own reading from before
the workflow started, and writes that number here before W1 (if it has no reading: assume 2.5 %). With planning about 2-3 %, the forecast
is **about 16-17 % of 18 %**: tight. Because it already touches 16 % before W1, the orchestrator tells the owner with the plan and proposes
**20 %** (or the cut list items 1-3, about -1.5 %), and builds within 18 % until he answers.
**Re-forecast after W1** from its real meter movement: if W1 cost more than 0.8 %, scale every Sonnet chunk by (W1 cost / 0.4 %) and the Opus
ones by half that factor. **Ask the owner before W3** (with a proposed new cap) if the forecast then passes 16 %; near the cap keep work
running and ask early (his standing rule), using the cut list below. `get_usage` before each chunk.

**Cut first, in order**: (1) afterimages; (2) the ripple shader; (3) model Awakening variants; (4) tap-cycle and sneak-scroll; (5) the TP
`ArmPose` extension; (6) fissure decals (crack particles); (7) `HandoverScreen` (chat `SUGGEST_COMMAND`). Never cut W1, W2, H1, the wheel,
the abilities' server side, 8.1-8.4.

### W1. Fixes and the ability frame
```yaml
id: W1, builderModel: sonnet, rigor: normal, visible: false, dependsOn: []
weight: heavy   # item, entity, network, config, data and three probes
```
- **Goal**: 10.2, 10.3; the 2.1 frame with only the Rift firing (others "locked"); 2.2 components; `SetSpearAbility`, `SpearFx` with no-op
  hooks; per-ability cooldowns; `SpearTargets` + `spear_safe`; the hub tag file; 2.5 config; op `/wakingworld titanspear ability <i>` and
  `level <n> <level>`.
- **Files**: new `titanspear/{Ability,SpearPower,SpearReady,SpearTargets}`; `TitanSpearItem`, `WakingComponents`, `WakingNet`, `ClientHooks`,
  `ColossusEntity`, `ThrownTitanSpear`, `WakingConfig`, `TitanSpearCommands`, `TitanSpears` (the `playersForTest` seam, 12.1), damage types,
  tags (incl. `data/minecraft/tags/damage_type/bypasses_cooldown.json` with `wakingworld:void_shard`), `en_us.json`, HeadlessCheck, ConfigCheck.
- **Tests**: HeadlessCheck (ability table, `SpearReady`, `SpearFx` encodes under 100 bytes for the largest volley: 5 ids, 5 ticks), ConfigCheck. New probe `spearabilities`: an R1 stack gets defaults;
  `SetSpearAbility` refuses a locked index, a hollow spear, a repeat within 4 ticks, and sets the same object; a throw writes `readyAt[0] =
  now + 160`, `lockUntil = now + 10`, a second use is refused; burst deaths use `void_rift` with the thrower as argument 2, ownerless
  `void_rift_wild`; a husk in the probe's own `spear_safe` tag is untouched. `titanspear`: CHECK a 10,000 hit on a 5-core Titan leaves
  health >= max x 0.30 - 0.01, the floor also holds on the `hurtPart` path (a 10,000 hit on an armour part, and on a core part at x1.5),
  and step 3's kill still works. `spearthrow`: cooldown asserts on `readyAt`.
- **Out of scope**: abilities 1-4, wheel, ledger, visuals.

### W2. Awakening, the holder and the lying spear
```yaml
id: W2, builderModel: opus, rigor: high, visible: true, dependsOn: [W1]
builderReason: ledger format, tokens and saves; a new entity state replacing every drop; dup-safety across death, recall and remint
weight: heavy   # rigor high: the dup-and-loss chunk; visible: players see the planted spear, the recall arc and the awakening
```
- **Goal**: all of 7 and 8 (the lying look is the R1 item render, planted; art in W8).
- **Files**: `TitanSpearLedger`, `SpearRules`, `TitanSpears`, `SpearGuard`, new `SpearBinding` (`LIVE` with `lastTick`), `ThrownTitanSpear`
  (LYING, hardening 8.1) and its renderer, commands (`list`, `history`, reissue), lang, HeadlessCheck, the `c:` and Ars entity tag files (8.1).
- **Tests**: HeadlessCheck `pick`: top below IV -> TOP_UPGRADE; top at IV, #2 without -> PASSED; top at IV, #2 below IV -> PASSED_UPGRADE;
  cap reached with an upgradable #2 -> PASSED_UPGRADE, none -> ALL_CLAIMED; pass-down off; unlimited lowest-first. `titanspear`: an upgrade
  leaves `count()` alone, lands after 489 ticks with one ceremony and no advancement; pending counts toward IV; an R1 ledger tag migrates.
  New probe `spearbound`: (1) a Q drop leaves no `ItemEntity`, one LYING entity with the same stack; (2) for 60 ticks a non-holder on it, a
  hopper under it, a hopper minecart and a looting zombie beside it get nothing; (3) the holder picks it up after the delay, token rotated;
  (4) holder 40 blocks off: RETURNING within 120 ticks, then in his inventory; 120 blocks or another dimension: straight in; (5) removed
  `UNLOADED_TO_CHUNK` while he is away: remint keeps Sharpness III and the ability, the old entity tag discards itself on reload; (6) death:
  not in the drops, PENDING RETURN, back when alive; (7) in B's inventory and ticked: back with the holder; holder absent from the seam:
  PENDING RETURN; (8) not ticking: the LIVE entity's `lastTick` aged past 40 ticks with the holder far -> remint, and the old entity is
  stale on its next tick; (9) Sharpness added to the live stack, then death within 20 ticks: the returned spear has it; (10) a spear in an
  ender chest is not recalled, and with keepInventory on a death leaves it in place; (11) an explosion and a piston leave the lying spear
  where it was, and a non-holder's attack does nothing.
- **In-game** (TEST world): Q drop lands planted and nobody else picks it, the holder picks it up, a 40-block walk brings it home on the arc,
  one awakening (column, title, broadcast): 1 capture, 1 screenshot.
- **Out of scope**: abilities, wheel, ritual, art.

### W3. Void Dash and Shard Volley
```yaml
id: W3, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W2]
weight: heavy   # the first client-predicted motion and new damage paths
```
- **Goal**: 4.2, 4.3 mechanics; `SpearMotion`, `SpearSkills`, `client/spear/SpearMotionClient`; fallback FX from R1 `ember`/`ring`, R1 sounds
  as placeholders. **Files**: those, `titanspear/skill/{Dash,Volley}`, `TitanSpearItem`, `TitanSpearClient`, lang, HeadlessCheck.
- **Tests**: HeadlessCheck: 8.0 blocks in 5 ticks; pitch clamp 30; volley assignment k = 1..5. New probe `spearskills`: zombies on the line
  at 3 and 6 go 20 -> 12, one 2.5 to the side untouched; a wall at 5 ends the plan <= 4.7 out, the zombie behind untouched; a villager on
  the line untouched; snap 4 at t20 within 1.5 of the start; a Titan on the path keeps its cores (its parts' path hits leave
  `coreDamage` unchanged); volley at 5, 8, 12 blocks deals 8, 8, 4,
  one behind untouched, a target dead before its tick is harmless, no target still costs the cooldown; logout mid-dash clears the state.
- **In-game**: dash on flat ground and into a wall, volley at three zombies: 2 clips.

### W4. Void Chain and Sky Slam
```yaml
id: W4, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W3]
weight: heavy   # two player-moving state machines with cleanup
```
- **Goal**: 4.4, 4.5 mechanics, prediction, fallback FX. **Files**: `skill/{Chain,Slam}`, `SpearMotion`, `SpearSkills`, `SpearMotionClient`,
  a `LivingFallEvent` guard.
- **Tests** (`spearskills`): a zombie 12 away takes 4 and is within 2.5 of the holder by th + 12; a ravager is not moved (state REEL); an
  iron golem in front does not stop the chain reaching the zombie behind; a chain aimed at a colossus part gives REEL to the part's box
  and leaves `coreDamage` unchanged; a block gives GRAPPLE at the hook point; a miss costs 40 ticks;
  `causeFallDamage` in the window deals 0. Slam: no ground within 40 -> refused, no cooldown; impact at d = 0, 3, 5.5 deals 14, 10.5, 7.6,
  nothing at 7; knockback outward; villager untouched; Titan floor and cores kept; radius 3 in water; death mid-slam clears.
- **In-game**: grapple to a wall, pull a zombie, slam from a hill: 3 clips.

### W5. Textures, sounds and the look sheet
```yaml
id: W5, builderModel: sonnet, rigor: normal, weight: normal, visible: true, dependsOn: [W1]
```
- **Before**: the orchestrator asks about the credits (11); takes go to `D:/Claude/ww-ideas/titan-spear-sfx/round2/`.
- **Goal**: 6.3, 6.4, 11. **Files**: `tools/textures/spear_fx.py`, `tools/spear_fx_preview.py`, PNGs, `tools/sfx/titan_spear.py` (or
  `spear_remix.py`), OGGs, `WakingSounds`, `sounds.json`, subtitles, `docs/FX-LOOK.md`.
- **Tests**: `python -P tools/textures/spear_fx.py` passes its asserts; `python -P tools/spear_fx_preview.py` writes the sheet and GIFs; the
  sfx converter runs; `sounds.json` parses. **Gate R1.**

### W6. The wheel and the hotbar
```yaml
id: W6, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W4, W5]
weight: normal  # no game state at risk; feel and look are checked in-game by the orchestrator's look check
```
- **Goal**: section 3. **Files**: new `titanspear/WheelMath`, `client/spear/{SpearKeys,SpearWheelScreen,SpearDecorator}`, scroll handler,
  client config, lang, `WakingWorldClient`.
- **Tests**: HeadlessCheck `WheelMath` (angles to slices, dead zone, slice 0 on top, clockwise).
- **In-game**: no conflict in Controls; tap cycles; hold opens; WASD works; release selects; locked refuses; cooldown wipes in wheel and
  hotbar: 2 screenshots (one with locked slices), a 5-s capture.

### W7. The hand-over ritual and Ink
```yaml
id: W7, builderModel: sonnet, rigor: normal, visible: true, dependsOn: [W6]
weight: heavy   # money and ownership; uses W2's primitives only
```
- **Goal**: section 9 (H1 not required: `Ink.pay` exists in every hub). **Files**: new `titanspear/{SpearRite,SpearPrice}`, `compat/HubInk`,
  `client/spear/HandoverScreen`, `WakingNet` (`HandoverOpen`, `HandoverOffer`), `/spear`, `interactLivingEntity`, lang.
- **Tests**: HeadlessCheck: the 9.3 prices. New probe `spearrite` (`HubInk` stub seam): free A -> B moves the holder, rotates the token,
  removes A's stack, keeps level, ability and enchantments, logs it; priced without Ink refused; stub `NOT_ENOUGH` changes nothing;
  B holding a limited copy refused; B 9 blocks away at tick 30 aborts; a repeat within 600 s, or a pending awakening, refused; a third player
  C accepting A's offer to B is refused; a double accept gives one commit; a `HandoverOffer` with price -1 or 100,001 is refused; A drops the
  spear with Q mid-channel and the rite aborts with nothing changed.
  **Second run against the real hub**: `run-rigtest.ps1 -Name spearrite -ExtraJars <lovkar_hub-0.4.3.jar>` with hub `enabled: true` in the
  rig's `hub.json`: a paid commit moves the price from B's to A's balance through reflection (`Ink.pay`, `ServerPlayer` arguments, `Result`
  names); a second case with the hub off gives "Ink is not available here".
- **In-game**: a **local dedicated server in offline mode** (never the live one) with the hub `enabled: true` and two local clients (no
  second paid account): priced, free, declined, walked away, short of Ink: 1 capture. Ask the owner only if he wants to play the second side.

### W8. The FX engine
```yaml
id: W8, builderModel: opus, rigor: high, visible: true, dependsOn: [W5, W7]
builderReason: the repo's first custom render types, particle sheet and screen shader, under Iris and Sodium; every later look sits on it
weight: heavy
```
- **Goal**: 6.2; final FX for 4.1-4.3, the lying spear, `AWAKEN`, `ARRIVE`, the rite; `/spearfx`. **Files**: new
  `client/fx/{SpearRenderTypes,FxRenderer,ScreenFx,SpearFxClient}`, `client/particle/{VoidMote,Spark,Flash,Shard}Particle`,
  `WakingParticles`, `particles/*.json`, `shaders/core/spear_ripple.*`, `TitanSpearClient`, `ThrownTitanSpearRenderer`, client config.
- **Tests**: compile, grep, JSON checks, the probes. **In-game, gate R2** (6.5).

### W9. Animations, camera, Slam and Chain effects
```yaml
id: W9, builderModel: sonnet, rigor: high, visible: true, dependsOn: [W8]
weight: heavy   # rigor high: the feel the owner asked for first
```
- **Goal**: section 5 and the beats of 4.2-4.5; afterimages; Slam and Chain FX; model Awakening variants; CHANGELOG `[Unreleased]` and README.
- **Files**: new `client/spear/{SpearAnim,SpearPoses,SpearCamera,Afterimages}`, `META-INF/enumextensions.json`, `neoforge.mods.toml`,
  `client/fx/*`, item models, `CHANGELOG.md`.
- **Tests**: compile, grep, the probes. **In-game, gate R3**: FP and TP for idle, equip, both swings, charge, throw, catch and every
  ability, with NotEnoughAnimations and BetterThirdPerson loaded.

### H1. Lovkar Hub: unsellable tag and stall drop
```yaml
id: H1, builderModel: sonnet, rigor: normal, weight: normal, visible: false, dependsOn: [W1]
repo: D:/Claude/lovkar-hub, new worktree D:/Claude/lovkar-hub-unsellable, branch hub-unsellable from release-043 (a9335a1)
timing: any time after W1, parallel to W2-W9; must be in the hub build that goes on a server with the spear
```
- **Goal**: 9.6 only (no Ink change: W7 uses the existing `Ink.pay`).
- **Files**: `resources/data/lovkar_hub/tags/item/unsellable.json` (empty), `Market` (`refused` checks the tag in code, independent of
  `marketRefuse`; `carryOut` web orders), `Stalls` (`empty`/`takeAll`: tagged items dropped at the stall, not cleared), `StallMenus`,
  `StallShop`, `SetupMenu`, `tools/hubprobe`, `docs/MARKET.md`, `docs/SHOPS.md`.
- **Tests**: the README build and `tools/hubprobe/run.ps1` (hub on and off): an item in the probe's own tag (`minecraft:debug_stick`) is
  refused at hand-in, pricing, `buyInner` and a web `sell` order through `carryOut`, **also with an explicit old `marketRefuse` list in
  `hub.json`**; a stall freed by an operator, and one released by `stallInactiveDays`, drops the tagged item as an item entity at the stall
  while other items are cleared as before; with `-ExtraJars` the Waking World jar, `Market.refused` is true for the spear.
- **Trial merge** (exact commands; `D:/Claude/lovkar-hub-050` has `ekipa-tide-t1` checked out and the tide workflow builds there, tip
  a578525 at this review and moving):
  `git -C D:/Claude/lovkar-hub worktree add --detach D:/Claude/lovkar-hub-h1trial ekipa-tide-t1`, then in that folder
  `git merge --no-commit --no-ff hub-unsellable`, record conflicts, `git merge --abort`, then
  `git -C D:/Claude/lovkar-hub worktree remove D:/Claude/lovkar-hub-h1trial`. `release-043` is not an ancestor of `ekipa-tide-t1`, so the
  merge is real. **Never** check out, commit to, force or `-f` onto `ekipa-tide-t1` or `release-050`, and never merge inside
  `lovkar-hub-050`. If `worktree add` fails, stop and report; do not retry with `-f`.
- **Hand-off**: after the tide workflow ends, the orchestrator merges `hub-unsellable` into `release-050` **with the owner's OK**;
  otherwise 0.5.0 ships without the ban and the release rule (9.6) blocks the spear again.
- **Out of scope**: version, release, push, the `D:/Claude/lovkar-hub-050` checkout.

After W9 the orchestrator writes `D:/Claude/ww-ideas/titan-spear-test/PREIZKUS-2.md` (Slovenian) with the TEST jar and runs one independent
verify of the branch.

---

## 13. Owner questions (the build uses the recommendation)

**Owner answers (17 Dec 2026):** every recommendation below is accepted. Unlock order: Awakening I = Rift Throw and Void Dash, II = Shard Volley, III = Void Chain, IV = Sky Slam. Wheel key: grave accent. The new sounds are made on the owner's ElevenLabs plan (yes given); the raw takes are in `D:/Claude/ww-ideas/titan-spear-sfx-2` with `CREDITS.txt` naming the chosen take of each id. Q17 (budget) needs no change: the orchestrator counts only this session's own use, and the forecast fits the 18 % cap.


1. **Unlock order**: fixed **Volley at II, Chain at III, Sky Slam at IV** (**rec.**: Sky Slam, your second pick, comes last because it is
   the biggest hit); or your own order **Dash, Slam, Volley, Chain** (Slam at II, Volley III, Chain IV); or the holder picks at each
   Awakening (bitmask ready, about +0.3 %).
2. **Singleplayer/LAN**: upgrade first, then new (**rec.**); always new at I (no unlocks there); new at the next level.
3. **After IV**: skip and pass down (**rec.**) or nothing.
4. **Wheel key**: grave accent (**rec.**); V like Ars (works by context, but Controls shows conflicts with Ars and Occultism); Y.
5. **Recall**: N = 32 (**rec.**); containers and frames keep it (**rec.**) or recall after hours unseen.
6. **Death**: back after the respawn (**rec.**) or lying at the death point for its holder, then recalled.
7. **Hand-over**: base 800, no fee (**rec.**) or a 5 % Ink sink; 10-min cooldown; public line without price (**rec.**), with it, or none.
8. **No hub** (singleplayer, LAN, hub off): free hand-overs (**rec.**) or none.
9. **Hub change**: ship **0.4.4** (**rec.**, 0.4.3 not delayed) or fold into 0.4.3; the spear goes live only with it.
10. **PvP**: only with PvP and `spearRiftHitsPlayers`, x0.7 (**rec.**, off by default) or never.
11. **Shaders**: one screen shader + vanilla states in the world (**rec.**, safe with Complementary) or custom world shaders (likely broken
    under his pack).
12. **Level word**: "Awakening" (**rec.**), "Rank", "Tier".
13. **Sounds**: about 100 of his ElevenLabs credits (**rec.**) or the remix fallback.
14. **Inactive holder**: keeps it (**rec.**) or an op may reissue after N days.
15. Later, out of scope: hub market and stalls suggesting a starting price and amount for what a player sells.
16. **Pixel or smooth glow** (gate R1 shows both): flashes, soft glows and ribbons with hard pixel steps like the mod's textures
    (**rec.**, matches the blocky world) or smooth alpha (softer, more "magic"); same palette either way.
17. **Budget**: the forecast is about 16-17 % of the 18 % cap with planning counted; raise the cap to 20 % (**rec.**) or cut afterimages,
    the ripple shader and the model variants (about -1.5 %).

---

## 14. Risks and defaults

| Risk | Default |
|---|---|
| Iris + Complementary alter additive blending or the ripple | vanilla states in the world; ripple optional, self-disabling; R2 with the pack on and off |
| NotEnoughAnimations / BetterThirdPerson fight poses and camera | W9 check with both; fallback vanilla poses + body motion |
| `ArmPose` extension or `KeyMapping.setAll()` fails | fallback poses; movement pauses in the wheel |
| Predicted motion rubber-bands | speeds far under the checks; `ABORT`; test on a server with real latency |
| Tombstone or another mod catches a dying spear | HIGHEST handler + delivery self-heal; in-game check |
| The lying state breaks R1 invariants | Opus builder; `spearbound` covers drop, recall, remint, death, wrong hands |
| Hub API drift (0.4.2-0.5.0) | `Ink.pay` (same signature in 0.4.2, 0.4.3, `ekipa-tide-t1`), else free only; logged once; W7 runs `spearrite` on the real 0.4.3 jar |
| Stall scam before H1 is live | release rule 9.6 |
| 21.1 render-type or shader names differ | builders confirm with javap on the rig's jars |
| Colossi harder with the real floor | as designed; CHANGELOG; colossus probes in W1 |
| Cap runs short | `get_usage` per chunk; cut list 12.2 |

---

## 15. Review notes (adversarial review, 17 Dec 2026)

All 20 findings were checked against the code and applied; none rejected. Checks made:
- 1: `git worktree list` shows `lovkar-hub-050` on `ekipa-tide-t1` (now a578525, it moves); `release-043` is not its ancestor.
- 3: `Ink.pay(ServerPlayer, ServerPlayer, long)` in 0.4.3 books `PAID`, refuses before writing; `Ink.trade` books `MARKET`; no `transfer`.
- 4: `Stalls.empty` is called with `to = null` from both the operator free and the inactive release, so `takeAll` deletes the items.
- 5: `HubConfig` keeps an explicit `marketRefuse` list (`null ? REFUSE : list`); `Market.refused` reads only that list.
- 8: `ColossusPart.hurt` goes to `hurtPart`, which feeds `coreDamage` (core x1.5, armour x0.3).
- 9, 16, 18: javap on the rig's jars: `DamageTypeTags.BYPASSES_COOLDOWN`; `sendToPlayersNear(ServerLevel, ServerPlayer, double, double,
  double, double, payload, payload...)`; `Tags.EntityTypes.CAPTURING_NOT_SUPPORTED` / `TELEPORTING_NOT_SUPPORTED`; the pack's Ars 5.14.0 has
  `bubble_blacklist` and `rewind_blacklist` entity tags.
- 12: round 1's meter movement is not recorded in the repo, the vault note or R1's plan, so the per-chunk figures stay estimates (12.2 says
  so) and the W1 re-forecast is the calibration point.
