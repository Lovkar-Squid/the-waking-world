# 0.3.0-beta.9: no world event at the spawn town

The owner, 5 Dec 2026: on his community server no world event of The Waking World may happen around the spawn. The spawn there is a walled town
of the server-only mod Lovkar Hub (modid `lovkar_hub`): its protected zone is the box x -542..-426, z -50..72, bedrock to build limit, round the
world spawn -484 68 14, so its far corner is about 86 blocks from the spawn. Today the mod keeps meteors and volcano vents `meteorSafeRadius` (64)
off the world spawn and quakes `earthquakeSafeRadius` (48); tornadoes, volcano bombs, blight, Blood Moon spawns, kingdoms and the rest spare only
colonies. That is not enough for this town.

## What is sheltered

1. **The Lovkar Hub zone**, when that mod is loaded: a compat class of its own (as `compat.Colonies` is for MineColonies: no type of the other mod is
   named at compile time, it is looked up by reflection once, and when anything fails it logs one warning and shelters nothing more). Lovkar Hub
   0.1.8 has `me.lovkar.hub.Protection.inZone(Level, BlockPos)` (public static) and `me.lovkar.hub.HubConfig.layout()` (a record with
   `dimension()` and `zone()`, a BoundingBox); read the box, not one position at a time, so that a margin can be added, and read it again
   when that mod reloads its config (or every few minutes). No new dependency in neoforge.mods.toml beyond an optional ordering, if any.
2. **The world spawn** for every server: a new server setting `spawnShelterRadius` (default 64, 0 = off), separate from the beds'
   radius. Within it, as for a colony, nothing of the list below happens.

## What may not happen there (the same as a colony's land, plus what a colony does not have yet)

Everything that today asks `compat.Colonies.keepOff` (cataclysm sites, craters, scars, tornado lifting, blight, Blood Moon spawns, kingdom
building, expansion, repair and sieges, the Colossus, the rite stone, the signal horn, world generation tidy) asks one shelter check instead,
which says yes for a colony, the Lovkar Hub zone and the spawn shelter. It must stay as cheap as now, because it is asked for every block of a
crater. On top of that, for the shelter (spawn and town; colonies as they are, unless the same fix is clearly right for them too):

- no cataclysm is centred so that its reach comes in: a volcano's foot (cone and shield), a meteor's crater, a quake's faults, a tornado's path;
- a **tornado** that would come in turns away or dies out at the edge; it lifts nothing and throws nobody inside;
- **volcano bombs** and their lava land outside it, and lava that flows does not flow in;
- a **quake** neither opens ground nor shoves anybody inside it (the shaking may still be felt, as now);
- no **Blood Moon** or other cataclysm mob is spawned in it; mobs of the mod are not sent into it as a target (a siege of the town);
- **kingdoms** do not build, expand, repair or besiege in it;
- sounds, light and omens of an event far away may still be seen and heard; nothing else reaches in.

## Docs

README (config table), CHANGELOG (0.3.0-beta.9), the version in neoforge.mods.toml to 0.3.0-beta.9. One sentence in the README that a server's
spawn town of Lovkar Hub is sheltered by itself.

## How it is tried

- `build-ww.ps1` and `test-ww.ps1` (ConfigCheck knows the new setting).
- A new rig probe `tools/spawnshelter` (run with `run-rigtest.ps1 -Name spawnshelter`): with `spawnShelterRadius` set, every kind of event asked
  for at and round the world spawn is refused or kept out (sites, crater blocks, tornado path and lifting, bombs, flows, quake faults and shove,
  Blood Moon spawns, kingdom placement), the same just outside the radius still happens; with the real Lovkar Hub jar on the rig
  (`D:/Claude/lovkar-hub-work/install3/lovkar_hub-0.1.8.jar`, given to the rig from outside the repository, never committed) the hub's zone with
  its far corners is sheltered too; without that jar nothing fails and nothing is logged as an error.
- The old probes still pass: quakeguard, volcanosite, volcanoheight, shieldvolcano, bombcool.
