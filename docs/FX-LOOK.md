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
<folder with the sources>` from ElevenLabs sound effects made for this mod (the chosen take of each is noted beside the sources, outside the
repo). Nobody on the build side can listen: they are unreviewed.

- The converter normalises every file's peak to -1 dBFS, so the take-to-take level differences live in `sounds.json` (volume per sound):
  `wheel_tick` 0.35, `wheel_open` 0.45, `wheel_locked` 0.45 (the take is hot for a muted buzz), `wheel_select` 0.6, `chain_pull` and
  `chain_release` 0.6, `shard_fire` 0.7, `rite` and `dash_rift` and `dash_snap` and `chain_throw` and `slam_lift` 0.8, the rest 0.9-1.0.
  `shard_hit` was the quietest raw take and now sits at 0.9 after normalising.
- `wheel_tick` is a click in a 0.48 s file; its trailing silence is cut, leaving 0.28 s.
- `slam_impact`'s tail dies at about 1.25 s of its 1.76 s; `awaken` and `rite` were not checked for the choir by ear.
- `chain_pull` is a WAV loop (never trimmed); `wheel_tick` has no subtitle on purpose (every hover would flood the list).
- `python -I tools/sfx/titan_spear.py --check` verifies that the OGGs, `sounds.json`, `en_us.json` subtitles and `WakingSounds` agree.

## Sigil screen, ritual and element effects (sigil plan 5.3, 5.4 and 7, chunk W11)

Painted by `tools/textures/sigil_fx.py` (`python -P`, fixed seeds; the glyphs are `tools/textures/sigil_glyphs.py`'s, asserted equal to its raster).
Every asset is **draft** until the owner's look and sound review. **The glows are pixel** (owner answer of 18 Dec 2026): hard 16-px-style art, binary
alpha, ramp-quantised; the two soft textures (`spiral_ribbon`, `dust_sheet`) and the four rim textures (below) also have a `_smooth` twin that the client picks with `spearSmoothGlow` (off
by default), through `SpearRenderTypes.glow`, the way round 2's glows work. World effects are greyscale (r = g = b) and tinted additively with the
element's colour; the screen's glyphs, sockets and slots carry the element's own 8-step ramp (void to near white, step 5 = the `Rites.color`; hue within 8
degrees of it, the six colours 25 delta E apart, Sea greener than the Dash teal: all asserted).

`python -P tools/textures/sigil_fx.py` writes the textures and `tools/out/sigil_fx_sheet.png` (every asset on one sheet); `--shots <dir>` also writes the
look sheets that stand in for a look in the game: `docs/screenshots/sigils/` has the screen laid out from the numbers the client uses in its three
states (nothing bound, two bound with one carried, a refusal), the rite at six moments (a stand-in drawn from the same textures, not the renderer),
the elements' motes and decals as a GIF (`sigil-motes-*.gif`), the five round-2 effects with and without the element rims as another (`sigil-elements-*.gif`, see below), and the bind panel for all six elements (`sigil-confirm-*.png`). The screen's and the panel's text is drawn
in the game's own font (the vanilla glyph sheet read from the local `libs/mc-extra.jar`, measured and wrapped the way the game does), so a line that
would not fit shows there; Pillow's font hid a cut-off bind question once. HeadlessCheck splits the six bind questions with the same glyph widths.
Nobody has seen them in the game yet; the in-game look check is the orchestrator's, in a "... TEST" world.

| Asset (under `textures/`) | Size | What | Status |
|---|---|---|---|
| `gui/sigil/frame`, `confirm` | 352x224, 160x64 | the screen and the bind panel (layout numbers are in the generator's docstring) | draft |
| `gui/sigil/socket`, `slot` | 96x24, 72x18 | four 24x24 / 18x18 cells: empty, carried, bound, focused / empty, hover, filled, locked (the lit cells are grey, tinted by the client) | draft |
| `gui/sigil/spear_plinth`, `thread`, `hold_bar` | 64x64, 4x16, 80x6 | the altar's top at 4x (the same cups), the spark thread (tiles in V), the hold bar | draft |
| `gui/sigil/glyphs_8`, `glyphs_16`, `glyphs_32` | 48x8, 96x16, 192x32 | the six glyphs in a row, in `Rites.LANDS` order, in each element's ramp | draft |
| `fx/spear/sigil/sigil_ring` | 256x256 | the rite's circle: six empty glyph stations at the cups' angles (30, 90, ... degrees), turned with the altar's facing | draft |
| `fx/spear/sigil/spiral_ribbon` (+ `_smooth`) | 64x16 | the draw path and Sea's arcs (tiles in U) | draft |
| `fx/spear/sigil/motes` | 64x96 | rows: chip, crumb, grain + glint, flake, droplet + bubble, leaf; 4 frames of 16x16 | draft |
| `fx/spear/sigil/decals` | 192x32 | six ground decals in cell order root, frost, crack, ripple, dust, vine (`DECAL_CELL` in `ElementFx` and `sigil_fx.py` maps the elements in `Rites.LANDS` order, Stone crack, Earth root, Sand dust, Ice frost, Sea ripple, Grove vine, onto them) | draft |
| `fx/spear/sigil/dust_sheet` (+ `_smooth`), `shatter_ring` | 64x32 (2 frames), 64x64 | Sand's low dust cloud (look only: it dusts nobody), Ice's shatter ring | draft |
| `fx/spear/sigil/rim_ribbon` (+ `_smooth`) | 32x16 | the rim along a ribbon's two edges (tiles in U): a dim line outside, a hot one inside it, a few sparks, the middle clear | draft |
| `fx/spear/sigil/rim_tear` (+ `_smooth`) | 640x144 | the outline of `rift_tear`'s eight frames, each 64x128 on an 80x144 canvas (8 px all round) | draft |
| `fx/spear/sigil/rim_ring` (+ `_smooth`) | 608x152 | the outer outline of `shock_ring`'s four frames (128x128 on 152x152; the hole and the debris left out) | draft |
| `fx/spear/sigil/rim_hook` (+ `_smooth`) | 40x40 | the outline of `hook` (32x32 on 40x40) | draft |
| `item/titan_spear_inlay` | 8x8 | the grey chip the six inlays of the held spear model are made of (tint indices 2-7, dim when the element is not bound) | draft |
| `gui/spear/relic_glyphs` | 48x24 | six 16x12 cells: Void and Heart rows x empty, filled, carried columns (round 3 R3d, `tools/textures/relic_fx.py`: the Void Sigil a slit eye in #7A3CFF, the Heart of the End a faceted heart in #F0DCFF with a near-white core) | draft |
| `fx/spear/rift_small` (+ `_smooth`) | 32x32 | the overcharged Void Dash's rift, a smaller twin of the Rift Throw's turning disc: three spiral arms round a dark hollow and a lit rim, drawn flat at the dash's start for 40 ticks by `DashFx` (round 3 R3e, `tools/textures/relic_fx.py`, deterministic) | draft |
| `gui/spear/charge_ring` | 500x20 | the HUD charge ring: 25 frames of 20x20 (0-24 of 24 segments lit), a ring of radius 8-9.5 round the crosshair, three pips baked in (at 1/3, 2/3 and full, dim until reached); greyscale, tinted by the client with the ability's colour; axis-aligned frames, never rotated (round 3 R3f, `tools/textures/relic_fx.py`) | draft |
| `gui/spear/charge_ring_over` | 364x26 | the overcharge ring (Void Sigil): 14 frames of 26x26, 0-12 of 12 segments lit on a ring of radius 11-12.6, then a "ready" frame (every segment lit, a thin second ring inside); tinted violet, white-violet when ready (R3f) | draft |
| `fx/spear/soul_wisp` (+ `_smooth`) | 16x64 | the head of a life-steal wisp: 4 frames of 16x16, a lilac orb with a white core and a violet rim, its edge wobbling frame to frame; additive (R3f) | draft |
| `fx/spear/soul_kill` (+ `_smooth`) | 16x64 | a kill's wisp head: the same, larger, with a pale face-like smear (an oval) and two dark pixels for eyes (the void colour, opaque: drawn once blended so they are dark and once additive for the glow) (R3f) | draft |
| `fx/spear/soul_ribbon` | 32x8 | the wisp's tail: a bright lilac line along the middle, a violet haze either side, thin streaks; tiles in U (R3f) | draft |

Reused from round 2: `flash`, `glow_soft`, `column`, `shock_ring`, `vignette_void`, `lock` and the five ability icons. The chain group, the ring volley and the big slam of round 3 reuse round-2 textures at other scales.

### Element rims on round 2's violet cores (W11R)

Plan 7: "element as the outer rim of the violet core (two-tone for two)". The element layer of W11 laid its colours beside round 2's effects and left
the violet cores as they were; now each core also gets a **rim** in the element colour, drawn by `client/spear/ElementRim` as one more additive
layer on top of the core, read from the cast's elements (`SpearFx.elementsOf(seed)`; the holder's own predicted Dash and the thrown spear's Rift
read them from the stack). **One rule for all five effects:** one element = the whole rim in its colour (`Rites.color`); two = the rim is
**split in halves**, the lower element's colour on the first and the other on the second. A ribbon splits by its length (the head half, then the
tail half; the Dash from its start to its end), a tear, a hook and a ring by its texture (left half, right half; a ring turns, so its halves turn
with it). Mask 0 draws no rim layer at all: the round-2 draw path is untouched.

| Effect | Core | Rim |
|---|---|---|
| Rift Throw | the ribbon's violet edge (0.56 wide), the tear (1.12 x 1.04 glow copy), the burst ring (decal) | `rim_ribbon` 1.3x the violet's width; `rim_tear` round the glow copy; `rim_ring` on the burst ring |
| Void Dash | the bolt (core 0.5 wide in a 1.2 glow) and the tear at the start | `rim_ribbon` 1.3x the core's width (the beam's lightning is far narrower than its glow quad); `rim_tear` round the glow copy |
| Shard Volley | each shard's lilac trail (0.15 wide) | `rim_ribbon` 1.3x the trail's width |
| Void Chain | the hook's head (two crossed quads) and the contact tear | `rim_hook` on both quads; `rim_tear` round the glow copy |
| Sky Slam | the impact ring (decal) | `rim_ring` on the outer ring |

The outline textures are cut from the round-2 textures' own silhouettes on a canvas a little larger (the `RIM_*_PAD` constants in `sigil_fx.py`),
so `ElementRim` draws them with the core's own numbers times a fixed scale (80/64 and 144/128 for the tear, 152/128 for the ring, 40/32 for the
hook; the ribbon band needs no canvas). They go through `SpearRenderTypes.glow`: hard pixel art by default and the smooth twin with
`spearSmoothGlow`. Like the other second glow layers they are left out beyond 48 blocks.

**`spearElementHalos`** (client, default on): W11's extra Cast halos (a glow at the place, the first six ticks), the element-coloured rings at the
Rift's burst and the Slam's impact, Sand's low dust cloud and Ice's ring of shards. Off leaves only the rims, the ground decals (Sand then lays its
`dust` decal like the other elements), the motes and the marks over status targets, so the two looks can be compared in a "... TEST" world. The Cast
layer's other decals, its motes and the marks are the same either way.

`python -P tools/textures/sigil_fx.py --shots docs/screenshots/sigils --date <day>` also writes `sigil-elements-<day>.gif` (and `sigil-elements-frames-<day>.png`,
its fourth step): the five effects, one per row, with no element, with one (Grove) and with two (Sand, then Grove), the extra halos on and off, flat
stand-ins from the same textures and the client's numbers, not the renderer. The six elements' motes and decals as a GIF are `sigil-motes-<day>.gif`.

### Sigil sounds (W11)

Twelve ids, `item.titan_spear.<id>` in `sounds.json`, converted by `python -I tools/sfx/titan_spear.py --sigil <folder with the sources>` from
ElevenLabs sound effects made for this mod (one chosen take per id, noted beside the sources, outside the repo). Nobody on the build side can listen:
they are unreviewed. Credits: **ElevenLabs sound effects, made for this mod**, for all twelve.

- `sigil_open` (the spear laid on the altar), `sigil_hold` (the screen's hold, holder only), `sigil_call`, `sigil_draw`, `sigil_bind`, `sigil_break`
  and `element_stone`, `_earth`, `_sand`, `_ice`, `_sea`, `_grove` (the bind accent and the combat stinger). Every rite sound plays at the altar.
- **Level.** Round 2 peak-normalised every file to -1 dBFS and kept the differences in `sounds.json`; its OGGs measure -12 to -23 LUFS (median about
  -17). The sigil takes came in from -16 to -27 LUFS (the quiet ones: `element_sea` -26.6, `sigil_call` -26.3, `sigil_bind`), and a `sounds.json`
  volume above 1 does not make a sound louder in the game, so they are levelled in the file: each is brought towards **-17 LUFS** with a limiter at
  -1.4 dBFS (the mono mix of these stereo takes peaks above full scale, so the limiter does the levelling), the limiter never takes more than 8 dB off
  the loudest sample, and a take that is mostly one transient (a crack, a splash, a thump) gets the mildest of four compressors (none, 2:1, 3:1, 4:1) that
  lets it get there. The OGG that comes out is measured and corrected until its **true peak is at or below -1.0 dBTP**. `python -I
  tools/sfx/titan_spear.py --levels` prints loudness and true peak for every OGG. Result, integrated LUFS / true peak dBTP: `sigil_open` -17.2 / -1.3,
  `sigil_hold` -17.1 / -1.3, `sigil_call` -17.2 / -1.1 (4:1 compressor, +29 dB: the quietest source), `sigil_draw` -17.2 / -3.6, `sigil_bind` -17.2 / -1.4,
  `sigil_break` -17.4 / -1.1, `element_stone` -21.1 / -1.2, `element_earth` -23.6 / -2.1, `element_sand` -17.1 / -1.2, `element_ice` -19.2 / -1.4,
  `element_sea` -17.4 / -1.4 (4:1, +23 dB), `element_grove` -18.8 / -1.5 (4:1, +23 dB). The peaky ones (`element_stone`, `_earth`, `_ice`) stay below
  -17 because more limiting would only make them crunchy; `element_earth` is the quietest of the set and sits with round 2's quietest (`shard_fire1`
  -22.7). The compressed ones (`sigil_call`, `element_sea`, `element_grove`) are the ones to listen to first for hiss or pumping.
- Volumes in `sounds.json` (relative levels): `sigil_hold` 0.6, `sigil_call` 0.7, `sigil_open` and `sigil_draw` 0.8, `sigil_break` 0.9, `sigil_bind` 1.0;
  `element_earth` 1.0, `element_stone` 0.9, `element_ice` 0.85, `element_grove` 0.8, `element_sand` and `element_sea` 0.75.
- Leading silence over 20 ms is trimmed as in round 2 (the sources were already cut to 5 ms; `sigil_call` lost 141 ms more of the sub -50 dB lead-in).
- `python -I tools/sfx/titan_spear.py --check` verifies that the OGGs, `sounds.json`, `en_us.json` subtitles and `WakingSounds` agree, now for 43 ids.

### Round 3 sounds (R3f)

Twelve ids, `item.titan_spear.<id>` in `sounds.json`, converted by `python -I tools/sfx/titan_spear.py --round3 <folder with the sources>` from
ElevenLabs sound effects made for this mod on the owner's plan (model `eleven_text_to_sound_v3`, prompt influence 0.5, one chosen take per id;
99 credits in all, 18 Dec 2026). **Credits: ElevenLabs sound effects, made for this mod**, for all twelve. Nobody on the build side can listen:
they were chosen by measurement alone (loudness, true peak, lead silence, the loops' seams) and are **unreviewed and draft**. The ids never
change, so a better take can replace a file with no code change.

| Id | Length | Take | Source level | Notes |
|---|---|---|---|---|
| `charge_hum` | 2.000 s loop | `charge_hum-6` (second prompt) | -17.0 LUFS | the take swells and falls by about 20 dB once per 2 s, which in a loop is a pulse, not a hum: flattened (below) |
| `charge_stage` | 0.48 s | `charge_stage-1` | -26.3 | quiet; a rising glassy chime by prompt |
| `charge_full` | 0.80 s | `charge_full-2` | -28.8 | weak (quiet); the "struck bell" wording was quieter still |
| `overcharge_hum` | 2.000 s loop | `overcharge_hum-3` | -19.1 | steady (6 dB range), no seam click |
| `overcharge_ready` | 0.945 s | `overcharge_ready-2`, 60 ms lead trimmed | -26.1 | a snap, then a swell, by prompt |
| `overcharge_release` | 1.48 s | `overcharge_release-3` | -21.9 | a boom with a crackle by prompt |
| `soul_steal` | 1.20 s | `soul_steal-1` | -20.0 | whether it holds a voice-like sound is unchecked: the prompt asked for none |
| `soul_take` | 0.60 s | `soul_take-3` | -33.4 | weak (very quiet, 14 dB of peak headroom) |
| `heart_bind` | 2.815 s | `heart_bind-1`, 185 ms lead trimmed | -21.3 | starts as a very quiet swell, the first hit comes later |
| `void_bind` | 2.742 s | `void_bind-2`, 258 ms lead trimmed | -23.5 | rising pitch and a clean seal by prompt |
| `combo_chime` | 0.48 s | `combo_chime-2` | -22.5 | whether it is two ticks is unchecked |
| `combo_cut` | 0.48 s | `combo_cut-5` (second prompt) | -14.3 | at -1.5 dBTP: only ever attenuated |

- **Level.** Converted like the sigil sounds: each OGG is levelled by loudness to **-17 LUFS** with a limiter at -1.4 dBFS (never more than 8 dB off
  the loudest sample, the mildest of four compressors where a transient take needs it), and the encoded file is measured and corrected until its
  true peak is at or below -1.0 dBTP. Two differ on purpose: `soul_take` is levelled to -20 (a gentle shimmer with little headroom is not squeezed
  up to -17), and `combo_cut`, already at the peak limit, is brought down. `overcharge_ready` only reached -23 (its snap is a peak, the swell
  under it quiet; the medium compressor was the best of the four). Result, integrated LUFS / true peak dBTP: `charge_hum` -16.9 / -10.4,
  `charge_stage` -17.5 / -1.1, `charge_full` -17.2 / -1.1, `overcharge_hum` -17.1 / -4.9, `overcharge_ready` -23.0 / -1.4 (3:1), `overcharge_release`
  -17.2 / -1.2, `soul_steal` -17.1 / -1.3, `soul_take` -20.0 / -1.7, `heart_bind` -17.3 / -1.0, `void_bind` -16.9 / -6.0, `combo_chime` -17.4 / -1.1,
  `combo_cut` -17.2 / -1.9. (These are the mono mixes the game plays; the figures in the source notes are for the stereo takes.)
- **The loops.** Both are 88200 samples (2.000 s, 44.1 kHz, mono) before and after, and are never trimmed. Everything that carries state (the
  flattening, the limiter) runs on three copies of the loop in a row and keeps the middle one, so the file's end already flows into its start: the
  sample step across the seam is 0.013 for `charge_hum` (its steps inside average 0.0055, largest 0.057) and 0.116 for `overcharge_hum` (average
  0.053, largest 0.39); the level of the first and last 20 ms is -16.6 / -16.9 dB and -15.2 / -16.1 dB.
- **`charge_hum`'s envelope** goes through two compressors (a fast 20:1 at a threshold of 0.03, then a slow 6:1 at 0.015, `LOOP_SHAPE` in the
  converter): the per-100 ms level range is 3.3 dB afterwards (20 dB before). `overcharge_hum` is steady and is left as it is.
- Volumes in `sounds.json` (relative levels): `charge_hum` 0.5, `overcharge_hum` 0.55, `charge_stage` 0.7, `soul_steal` 0.7, `soul_take` 0.6,
  `combo_chime` 0.5, `combo_cut` 0.6, `charge_full` and `heart_bind` and `void_bind` 0.9, `overcharge_ready` and `overcharge_release` 1.0. The call
  sites multiply them again (the charge sounds play at the holder's own ear, the soul sounds at the wisp, the binds at the altar).
- Leading silence over 20 ms is trimmed as before; `heart_bind` lost 252 ms more (below -50 dB), `overcharge_ready` 29 ms, `overcharge_release` 23 ms, `combo_cut` 55 ms.
- `python -I tools/sfx/titan_spear.py --check` verifies that the OGGs, `sounds.json`, `en_us.json` subtitles and `WakingSounds` agree, now for 55 ids.
