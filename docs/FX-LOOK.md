# Titan's Void Spear: the look of the effects (round 2)

Every asset here is painted by `tools/textures/spear_fx.py` (numpy + Pillow, fixed seeds, `python -P`), never by hand; a change goes
through the generator. `python -P tools/spear_fx_preview.py` writes the review sheet `tools/out/spear_fx_sheet.png` (every frame on black,
over night grass and over lit stone, drawn additively or translucently the way the client will) and one GIF per sheet or sprite group
into `tools/out/` (git-ignored). A copy of the sheet from 17 Dec 2026 is `docs/screenshots/spear-fx-sheet-2026-12-17.png`.

Palette (asserted by the generator): void `#0B0612`, indigo `#2A1060`, violet `#6B2FD8`, Titan violet `#B266FF`, lilac `#E6D4FF`, an 8-step
ramp (the halves between neighbours included), white for cores and impacts only, teal `#5CE1E6` (a 4-step ramp, Dash and chain only).

Status: **draft** until the owner approves it at gate R1 (this sheet) or in-game at R2 and R3 (`/spearfx`, plan 6.5).

## The glow question (plan Q16)

`flash`, `glow_soft` and `ribbon_void` come in two flavours, same palette. Pixel quantises colour and alpha to the ramp, so they band like
the rest of the mod's art; smooth keeps the ramp but fades continuously. The sheet shows both side by side (pixel left, smooth right).

Both ship (plan 2 W8): `python -P tools/textures/spear_fx.py` (`--glow both`, the default) writes the pixel set under the plain names and
the smooth twins beside them (`flash_smooth_0..5`, `glow_soft_smooth`, `ribbon_void_smooth`, same sizes). The client key `spearSmoothGlow`
in the `[spear]` section of `wakingworld-client.toml` picks one at draw time: off (the default) draws the pixel glow, on the smooth one.
**Owner item:** which one should be the default; nothing else changes when it flips. `--glow pixel` or `--glow smooth` still write one set
only, for a look at one flavour alone.

## Assets

Paths are under `resources/assets/wakingworld/textures/`. "Add" assets are drawn with additive blending, "dark" ones translucent.

| Asset | Size / frames | Drawn | Status |
|---|---|---|---|
| `particle/void_mote_0..7` | 16x16, 8 sprites (born, swell, dissolve) | add | draft |
| `particle/spark_0..3` | 16x16, 4 sprites (lilac; the client tints it teal for the Dash) | add | draft |
| `particle/flash_0..5` | 64x64, 6 sprites (core, rays, ring), glow switch | add | draft |
| `particle/shard_0..2` | 16x32, base and 2 variants, point up | add | draft |
| `fx/spear/ribbon_void` | 64x16, tiles in U, scrolls; glow switch | dark core pass + add edge pass | draft |
| `fx/spear/beam_bolt` | 256x128 = 4 frames of 256x32 stacked, both ends on the middle row | add | draft |
| `fx/spear/rift_tear` | 512x128 = 8 frames of 64x128: open 0-2, hold 3-5 (loops), close 6-7 | dark | draft |
| `fx/spear/shock_ring` | 512x128 = 4 frames of 128x128 | add (decal) | draft |
| `fx/spear/fissure_0..3` | 128x128, crack runs left to right from the middle of the left edge | dark (decal) | draft |
| `fx/spear/fissure_glow_0..3` | 128x128, the same cracks glowing | add (decal) | draft |
| `fx/spear/column` | 32x128, tiles in V, scrolls | add | draft |
| `fx/spear/chain_link`, `chain_link_e` | 16x32, face-on link, then its emissive edge (same silhouette) | dark, add | draft |
| `fx/spear/hook` | 32x32, grapple head | dark | draft |
| `fx/spear/glow_soft` | 64x64, glow switch | add | draft |
| `fx/spear/rite_circle` | 128x128 | add (decal) | draft |
| `gui/spear/wheel_ring` | 256x256, inner radius 51, outer 126, 24 runes in the outer band | dark | draft |
| `gui/spear/slice_glow` | 128x128, one colour (lilac) with stepped alpha, tinted by the client | add | draft |
| `gui/spear/icon_0..4` | 32x32: Rift Throw, Void Dash, Shard Volley, Void Chain, Sky Slam | dark | draft |
| `gui/spear/lock` | 16x16 padlock | dark | draft |
| `gui/spear/vignette_void` | 256x256, closes in from the edges | dark | draft |
| `gui/spear/speedlines` | 256x256, streaks from a clear middle | add | draft |

49 files, and the 8 smooth twins of the glow switch. Sprite groups (`void_mote_0..7`, `spark_0..3`, `flash_0..5`, `shard_0..2`) are one
PNG per frame, like `rune_0..7`; their sprite lists are `assets/wakingworld/particles/void_mote.json` (8), `spark.json` (4), `flash.json`
(12: the six pixel frames, then the six smooth ones; the particle picks its half from `spearSmoothGlow`) and `shard.json` (3), registered
with the particle types `wakingworld:void_mote`, `spark`, `flash` and `shard` (plan 2 W8).

## In game (plan 2 W8)

The FX engine (`client/fx/`) draws them: `SpearRenderTypes` (additive, dark and decal types over vanilla shaders), `FxRenderer` (one
buffer after the particles, three passes), `ScreenFx` (flash, vignette, speed lines and the burst's ripple through the core shader
`wakingworld:spear_ripple`), and one class per effect in `client/fx/effects/`. Budgets, at most: the rift 14 particles a tick, 120 in its
burst, the dash 40, the volley 20 and 6 a hit; half at Decreased, no motes or sparks at Minimal (geometry, flashes and shards still draw).
`/spearfx <rift|dash|volley|chain|slam|awaken|rite|all> [loop]` plays one on this client only, at the crosshair. Every look here stays
**draft** until gate R2 (W9 added the chain, the slam, the afterimages and the model variants below, which wait for gate R3).

## Chain, Slam, afterimages and model variants (plan 2 W9)

All **draft** until gate R3. Same assets as above, new users: `ChainFx` (`chain_link` dark and `chain_link_e` added, `hook`, `rift_tear` at the
contact), `SlamFx` (`column` for the lift, `ribbon_void` for the dive's streak), `SlamImpactFx` (`shock_ring`, `fissure_0..3` dark and
`fissure_glow_0..3` added, laid on the ground's top faces read once when it lands) and `Afterimages` (four ghosts of the dasher's own model,
teal, alpha 0.5 / 0.37 / 0.23 / 0.1, nothing to paint). Budgets, at most: chain 2 particles a tick, slam in the air 8 a tick, the impact 120 motes,
40 sparks and the debris of 4 blocks (half at Decreased; none of those at Minimal, the geometry still draws).

| Asset | What | Status |
|---|---|---|
| `item/titan_spear_model_a2..a4` | the 64x64 atlas with more vein lit for Awakening II, III, IV (`python -P tools/textures/titan_spear.py`; I keeps `titan_spear_model`), picked by the item property `wakingworld:awakening` (0.25 x level) in `models/item/titan_spear.json` | draft |
| vein tint (no new texture) | the held models' `vein` faces carry tint index 1 and the item colour `SpearPoses.veinTint` multiplies them: in a player's main hand a breath every 40 ticks from the vein as painted to 60 % of the selected power's accent; while drawn the accent rises with the draw and, once full, pulses every 8 ticks between 35 % and all of it. A multiply can only darken, so the accent is taken at full brightness and the vein is 20 % darker at its depth; the round-1 embers stay. Other spears (thrown, lying, dropped, the inventory icon) keep the painted vein | draft |

The sheet `tools/out/titan_spear_variants.png` (git-ignored; a copy is `docs/screenshots/spear-awakening-variants-2026-12-18.png`) shows the four atlases at
8x on black. Level IV's rib is a flat lilac-white column: the hot-core look the plan asks for, and the first thing to judge.
`docs/screenshots/spear-awakening-models-2026-12-18.png` shows the held model itself at each level (front and side views from
`python -P tools/model_preview.py models/item/titan_spear_3d_a<N>.json`, on grey and on near-black).

## Known weak spots to judge

- The pixel glow differs from the smooth one only in banding; at 1x in game it may be hard to tell them apart.
- The shard's left facet reads close to white; the fissures' lip is dark indigo, so on dark ground only the glow layer shows them.
- Icons are 32x32 hand-built pixel drawings from primitives: the Shard Volley icon reads like a crown, which is for the owner to judge.
- `vignette_void` and `slice_glow` are stepped (8 alpha levels) by design.

## Sounds (plan section 11)

18 ids, 20 files in `resources/assets/wakingworld/sounds/item/titan_spear/`, converted by `python -I tools/sfx/titan_spear.py --round2
D:/Claude/ww-ideas/titan-spear-sfx-2` from the owner's ElevenLabs takes (`CREDITS.txt` there names the chosen take of each). Nobody on the
build side can listen: they are unreviewed.

- The converter normalises every file's peak to -1 dBFS, so the take-to-take level differences live in `sounds.json` (volume per sound):
  `wheel_tick` 0.35, `wheel_open` 0.45, `wheel_locked` 0.45 (the take is hot for a muted buzz), `wheel_select` 0.6, `chain_pull` and
  `chain_release` 0.6, `shard_fire` 0.7, `rite` and `dash_rift` and `dash_snap` and `chain_throw` and `slam_lift` 0.8, the rest 0.9-1.0.
  `shard_hit` was the quietest raw take and now sits at 0.9 after normalising.
- `wheel_tick` is a click in a 0.48 s file; its trailing silence is cut, leaving 0.28 s.
- `slam_impact`'s tail dies at about 1.25 s of its 1.76 s; `awaken` and `rite` were not checked for the choir by ear.
- `chain_pull` is a WAV loop (never trimmed); `wheel_tick` has no subtitle on purpose (every hover would flood the list).
- `python -I tools/sfx/titan_spear.py --check` verifies that the OGGs, `sounds.json`, `en_us.json` subtitles and `WakingSounds` agree.
